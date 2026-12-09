package my.silentmode.pentana.shared

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DeviceTokensRepositoryTest {

    // The repos hop to Dispatchers.Main (correct for the iOS app); install a test Main here.
    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun recordingEngine(recorded: MutableList<HttpRequestData>) = MockEngine { request ->
        recorded += request
        respond(content = "", status = HttpStatusCode.NoContent)
    }

    @Test
    fun unregisterEncodesTheTokenInThePath() = runTest {
        val recorded = mutableListOf<HttpRequestData>()
        val client = ApiClient("https://example.test/api/v1", InMemoryTokenStore("tok"), recordingEngine(recorded))

        DeviceTokensRepository(client).unregister("abc:DEF_-123")

        val request = recorded.single()
        assertEquals(HttpMethod.Delete, request.method)
        assertTrue(request.url.encodedPath.endsWith("/device-tokens/abc%3ADEF_-123"), request.url.encodedPath)
    }

    @Test
    fun registerSendsThePlatform() = runTest {
        val recorded = mutableListOf<HttpRequestData>()
        val client = ApiClient("https://example.test/api/v1", InMemoryTokenStore("tok"), recordingEngine(recorded))

        DeviceTokensRepository(client).register("tok", platform = "android")

        val request = recorded.single()
        assertEquals(HttpMethod.Post, request.method)
        val json = Json.parseToJsonElement((request.body as TextContent).text).jsonObject
        assertEquals("tok", json.getValue("token").jsonPrimitive.content)
        assertEquals("android", json.getValue("platform").jsonPrimitive.content)
    }
}
