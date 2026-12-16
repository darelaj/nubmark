package id.my.chromazone.nubmark.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class GreetingTest {
    @Test
    fun hourBoundaries() {
        val expected = mapOf(
            0 to Greeting.EVENING, 3 to Greeting.EVENING,
            4 to Greeting.MORNING, 11 to Greeting.MORNING,
            12 to Greeting.MIDDAY, 14 to Greeting.MIDDAY,
            15 to Greeting.AFTERNOON, 17 to Greeting.AFTERNOON,
            18 to Greeting.EVENING, 23 to Greeting.EVENING,
        )
        expected.forEach { (hour, greeting) -> assertEquals("hour $hour", greeting, Greeting.at(hour)) }
    }
}
