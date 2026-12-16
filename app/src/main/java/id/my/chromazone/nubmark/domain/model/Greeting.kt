package id.my.chromazone.nubmark.domain.model

internal enum class Greeting {
    MORNING, MIDDAY, AFTERNOON, EVENING;

    companion object {
        fun at(hour: Int): Greeting = when (hour) {
            in 4..11 -> MORNING
            in 12..14 -> MIDDAY
            in 15..17 -> AFTERNOON
            else -> EVENING
        }
    }
}
