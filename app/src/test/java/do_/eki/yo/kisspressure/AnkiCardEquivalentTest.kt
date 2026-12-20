package do_.eki.yo.kisspressure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AnkiCardEquivalentTest {
    @Test
    fun dividesByTimePerCard() {
        // Anki 10分で100枚 → 1枚6秒。30分なら300枚分
        assertEquals(300, ankiCardEquivalent(30 * 60_000L, 10 * 60_000L, 100))
    }

    @Test
    fun roundsToNearestCard() {
        // 1枚10秒、25秒 → 2.5枚 → 3枚
        assertEquals(3, ankiCardEquivalent(25_000L, 10_000L, 1))
        assertEquals(0, ankiCardEquivalent(4_000L, 10_000L, 1))
    }

    @Test
    fun unknownWithoutAnkiData() {
        assertNull(ankiCardEquivalent(60_000L, 60_000L, 0))
        assertNull(ankiCardEquivalent(60_000L, 0L, 10))
    }
}
