package my.silentmode.pentana.core.push

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.yield
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import my.silentmode.pentana.shared.ApiClient
import my.silentmode.pentana.shared.DeviceTokensRepository
import my.silentmode.pentana.shared.InMemoryTokenStore
import my.silentmode.pentana.shared.model.UserDto
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class) // setMain / UnconfinedTestDispatcher
class PushRegistrarTest {

    // The repository hops to Dispatchers.Main (correct for the iOS app); install a test Main here.
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeEnv : PushEnvironment {
        override var enabled = true
        var allowed = true
        var token: String? = "t"
        var now = 1_000_000L
        override fun notificationsAllowed() = allowed
        override suspend fun currentToken(): String? {
            yield() // a real token fetch suspends; lets a second sync() overlap the first
            return token
        }
        override fun nowMillis() = now
    }

    private class Rig {
        val env = FakeEnv()
        var signedIn = true
        // The signed-in member as SessionManager holds it; each sign-in gives a new object.
        var user: UserDto? = member(1)
        val calls = mutableListOf<HttpRequestData>()
        var failWith: HttpStatusCode? = null
        var throwNetwork = false

        private val engine = MockEngine { request ->
            calls += request
            if (throwNetwork) throw IOException("network down")
            respond(content = "", status = failWith ?: HttpStatusCode.NoContent)
        }
        private val client = ApiClient("https://example.test/api/v1", InMemoryTokenStore("session"), engine)
        val registrar = PushRegistrar(env, DeviceTokensRepository(client), signedIn = { signedIn }, currentUser = { user })

        /** What SessionManager.logout() leaves behind. */
        fun signedOut() {
            signedIn = false
            user = null
        }

        val posts get() = calls.filter { it.method == HttpMethod.Post }
        val deletes get() = calls.filter { it.method == HttpMethod.Delete }
        fun bodyOf(call: HttpRequestData) = Json.parseToJsonElement((call.body as TextContent).text).jsonObject
        fun postedTokens() = posts.map { bodyOf(it).getValue("token").jsonPrimitive.content }
    }

    private fun HttpRequestData.deletedToken() = url.encodedPath.substringAfterLast('/')

    private companion object {
        fun member(id: Long) = UserDto(id = id, name = "Member $id", email = "member$id@example.test")
    }

    @Test
    fun syncRegistersTheTokenAsAndroid() = runTest {
        val rig = Rig()
        rig.registrar.sync()

        val post = rig.posts.single()
        assertTrue(post.url.encodedPath.endsWith("/device-tokens"), post.url.encodedPath)
        assertEquals("t", rig.bodyOf(post).getValue("token").jsonPrimitive.content)
        assertEquals("android", rig.bodyOf(post).getValue("platform").jsonPrimitive.content)
        assertEquals(1, rig.calls.size)
    }

    @Test
    fun syncDoesNothingWhenPushIsOff() = runTest {
        val rig = Rig()
        rig.env.enabled = false
        rig.registrar.sync()
        assertTrue(rig.calls.isEmpty())
    }

    @Test
    fun syncDoesNothingWhenSignedOut() = runTest {
        val rig = Rig()
        rig.signedIn = false
        rig.registrar.sync()
        assertTrue(rig.calls.isEmpty())
    }

    @Test
    fun syncUnregistersWhenNotificationsAreOff() = runTest {
        val rig = Rig()
        rig.env.allowed = false
        rig.registrar.sync()

        assertEquals(1, rig.calls.size)
        assertEquals("t", rig.deletes.single().deletedToken())
    }

    @Test
    fun syncDoesNotRepeatWithinTwelveHours() = runTest {
        val rig = Rig()
        rig.registrar.sync()
        rig.env.now += 60 * 60 * 1000L
        rig.registrar.sync()
        assertEquals(1, rig.posts.size)
    }

    @Test
    fun syncRepeatsAfterTwelveHours() = runTest {
        val rig = Rig()
        rig.registrar.sync()
        rig.env.now += 12 * 60 * 60 * 1000L
        rig.registrar.sync()
        assertEquals(2, rig.posts.size)
    }

    @Test
    fun syncRegistersAChangedTokenImmediately() = runTest {
        val rig = Rig()
        rig.registrar.sync()
        rig.env.token = "u"
        rig.env.now += 60 * 1000L
        rig.registrar.sync()

        assertEquals(listOf("t", "u"), rig.postedTokens())
    }

    @Test
    fun turningNotificationsBackOnRegistersAgain() = runTest {
        val rig = Rig()
        rig.registrar.sync()
        rig.env.allowed = false
        rig.env.now += 10 * 60 * 1000L
        rig.registrar.sync()
        rig.env.allowed = true
        rig.env.now += 10 * 60 * 1000L
        rig.registrar.sync()

        assertEquals(listOf(HttpMethod.Post, HttpMethod.Delete, HttpMethod.Post), rig.calls.map { it.method })
        assertEquals("t", rig.deletes.single().deletedToken())
    }

    @Test
    fun aFailedRegisterIsRetriedOnTheNextSync() = runTest {
        val rig = Rig()
        rig.failWith = HttpStatusCode.InternalServerError
        rig.registrar.sync()
        rig.failWith = null
        rig.env.now += 60 * 1000L
        rig.registrar.sync()

        assertEquals(2, rig.posts.size)
        // Now confirmed: a third sync inside the window does not POST again.
        rig.registrar.sync()
        assertEquals(2, rig.posts.size)
    }

    @Test
    fun signOutUnregistersTheLastRegisteredToken() = runTest {
        val rig = Rig()
        rig.registrar.sync()
        rig.registrar.unregisterForSignOut()

        assertEquals("t", rig.deletes.single().deletedToken())
    }

    @Test
    fun signOutWithNothingRegisteredByThisProcessWithdrawsTheCurrentToken() = runTest {
        // An earlier process registered it (or this process's POST failed): the server may hold it.
        val rig = Rig()
        rig.registrar.unregisterForSignOut()
        assertEquals(listOf("t"), rig.deletes.map { it.deletedToken() })
        assertTrue(rig.posts.isEmpty())
    }

    @Test
    fun signOutWithdrawsBothTheRegisteredAndTheCurrentTokenWhenTheyDiffer() = runTest {
        val rig = Rig()
        rig.registrar.sync()
        rig.env.token = "u" // rotated, not yet synced
        rig.registrar.unregisterForSignOut()
        assertEquals(setOf("t", "u"), rig.deletes.map { it.deletedToken() }.toSet())
        assertEquals(2, rig.deletes.size)
    }

    @Test
    fun signOutWithPushOffSendsNothing() = runTest {
        val rig = Rig()
        rig.env.enabled = false
        rig.registrar.unregisterForSignOut()
        assertTrue(rig.calls.isEmpty())
    }

    @Test
    fun aSyncDuringSignOutSendsNothing() = runTest {
        // Between the withdrawal and SessionManager.logout() finishing, the member is still loaded:
        // a resume or a rotated token in that window must not put the token back.
        val rig = Rig()
        rig.registrar.sync()
        rig.registrar.unregisterForSignOut()
        rig.env.token = "u"
        rig.env.now += 13 * 60 * 60 * 1000L
        rig.registrar.sync()
        assertEquals(listOf(HttpMethod.Post, HttpMethod.Delete), rig.calls.map { it.method })
    }

    @Test
    fun aSyncQueuedBehindSignOutSendsNothing() = runTest {
        val rig = Rig()
        rig.registrar.sync()
        val signOut = launch { rig.registrar.unregisterForSignOut() }
        val resume = launch { rig.registrar.sync() }
        signOut.join()
        resume.join()
        assertEquals(listOf(HttpMethod.Post, HttpMethod.Delete), rig.calls.map { it.method })
    }

    @Test
    fun afterSignOutTheNextMemberToSignInIsRegistered() = runTest {
        val rig = Rig()
        rig.registrar.sync()
        rig.registrar.unregisterForSignOut()
        rig.signedOut()
        rig.registrar.sync() // signed out: nothing
        rig.signedIn = true
        rig.user = member(2)
        rig.registrar.sync()
        assertEquals(listOf(HttpMethod.Post, HttpMethod.Delete, HttpMethod.Post), rig.calls.map { it.method })
    }

    @Test
    fun theSameMemberSigningBackInIsRegisteredEvenWithNoSyncInBetween() = runTest {
        // The login screen runs no sync, so nothing may depend on one happening while signed out.
        val rig = Rig()
        rig.registrar.sync()
        rig.registrar.unregisterForSignOut()
        rig.signedOut()
        rig.signedIn = true
        rig.user = member(1) // a new sign-in, same member
        rig.env.now += 60 * 1000L
        rig.registrar.sync()
        assertEquals(listOf(HttpMethod.Post, HttpMethod.Delete, HttpMethod.Post), rig.calls.map { it.method })
        assertEquals(listOf("t", "t"), rig.postedTokens())
    }

    @Test
    fun aDifferentMemberWithinTwelveHoursIsRegistered() = runTest {
        // The session ended without sign-out (a failed bootstrap), so the registrar was not told.
        val rig = Rig()
        rig.registrar.sync()
        rig.user = member(2)
        rig.env.now += 5 * 60 * 1000L
        rig.registrar.sync()
        assertEquals(listOf("t", "t"), rig.postedTokens())
        // Now remembered for member 2: inside the window nothing more is sent.
        rig.registrar.sync()
        assertEquals(2, rig.posts.size)
    }

    @Test
    fun aTokenRegisteredBeforeTheSessionLoadedIsConfirmedOnceTheMemberIsKnown() = runTest {
        // A background process (a rotated token) registers on the stored session alone.
        val rig = Rig()
        rig.user = null
        rig.registrar.sync()
        rig.user = member(1)
        rig.registrar.sync()
        rig.registrar.sync()
        assertEquals(2, rig.posts.size)
    }

    @Test
    fun networkErrorsNeverThrowAndNothingIsRememberedAsDone() = runTest {
        val rig = Rig()
        rig.throwNetwork = true
        rig.registrar.sync() // register fails
        rig.throwNetwork = false
        rig.registrar.sync() // so this one retries at once
        assertEquals(2, rig.posts.size)

        rig.env.allowed = false
        rig.throwNetwork = true
        rig.registrar.sync() // withdrawal fails
        rig.throwNetwork = false
        rig.registrar.sync() // so this one retries
        assertEquals(2, rig.deletes.size)

        rig.env.allowed = true
        rig.registrar.sync()
        rig.throwNetwork = true
        rig.registrar.unregisterForSignOut() // does not throw
        assertEquals(3, rig.deletes.size)
    }

    @Test
    fun overlappingSyncsPostTheSameTokenOnce() = runTest {
        val rig = Rig()
        val a = launch { rig.registrar.sync() }
        val b = launch { rig.registrar.sync() }
        a.join()
        b.join()
        assertEquals(1, rig.posts.size)
    }

    @Test
    fun withNotificationsOffRepeatedSyncsDeleteOnce() = runTest {
        val rig = Rig()
        rig.env.allowed = false
        rig.registrar.sync()
        rig.registrar.sync()
        rig.registrar.sync()
        assertEquals(1, rig.deletes.size)
    }

    @Test
    fun aFailedDeleteIsRetriedOnTheNextSync() = runTest {
        val rig = Rig()
        rig.env.allowed = false
        rig.failWith = HttpStatusCode.InternalServerError
        rig.registrar.sync()
        rig.failWith = null
        rig.registrar.sync()
        rig.registrar.sync()
        assertEquals(2, rig.deletes.size)
    }
}
