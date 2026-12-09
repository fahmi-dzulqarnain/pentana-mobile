package my.silentmode.pentana.core.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PushConfigTest {
    @Test fun allFourValuesGiveAConfig() =
        assertEquals(FirebaseValues("p", "1:2:android:3", "k", "2"), firebaseValuesOrNull("p", "1:2:android:3", "k", "2"))

    @Test fun anyBlankValueMeansNoPush() {
        assertNull(firebaseValuesOrNull("", "a", "k", "s"))
        assertNull(firebaseValuesOrNull("p", " ", "k", "s"))
        assertNull(firebaseValuesOrNull("p", "a", "", "s"))
        assertNull(firebaseValuesOrNull("p", "a", "k", ""))
    }
}
