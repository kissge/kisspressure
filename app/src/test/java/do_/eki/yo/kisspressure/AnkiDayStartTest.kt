package do_.eki.yo.kisspressure

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class AnkiDayStartTest {
    private fun at(
        day: Int,
        hour: Int,
        minute: Int = 0,
    ) = Calendar
        .getInstance()
        .apply {
            clear()
            set(2026, Calendar.DECEMBER, day, hour, minute)
        }.timeInMillis

    @Test
    fun afterRolloverStartsToday() {
        assertEquals(at(11, 4), ankiDayStart(at(11, 12, 30), 4))
    }

    @Test
    fun beforeRolloverStartsYesterday() {
        assertEquals(at(10, 4), ankiDayStart(at(11, 2), 4))
    }

    @Test
    fun exactlyAtRolloverStartsToday() {
        assertEquals(at(11, 4), ankiDayStart(at(11, 4), 4))
    }
}
