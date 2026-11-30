package app.stash.wrapped

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

enum class WrappedKind { YEAR, SEASON, LIFE, BIRTHDAY }

enum class Season(val label: String) {
    WINTER("Winter"), SPRING("Spring"), SUMMER("Summer"), AUTUMN("Autumn");

    companion object {
        fun of(month: Int) = when (month) {
            12, 1, 2 -> WINTER
            3, 4, 5 -> SPRING
            6, 7, 8 -> SUMMER
            else -> AUTUMN
        }
    }
}

/**
 * one Stash Wrapped a person can open right now. [from]..[to) is the play window it counts, in
 * epoch millis; for [WrappedKind.LIFE] `from` is 0 and the screen starts it at the first ever play.
 * [accent] is an ARGB colour for the card and the screen.
 */
data class WrappedPeriod(
    val id: String,
    val kind: WrappedKind,
    val title: String,
    val tagline: String,
    val from: Long,
    val to: Long,
    val accent: Long,
) {
    val isLife get() = kind == WrappedKind.LIFE
}

/**
 * when each Wrapped is available and the window it covers.
 *  - Year: through all of December and January.
 *  - Season: the last week of the season through the first week of the next one.
 *  - End of summer: "The Music of Your Life" instead — an all-time soundtrack.
 *  - Birthday: the three days around the birthday you set.
 */
object Wrapped {
    private val zone: ZoneId get() = ZoneId.systemDefault()

    private fun startOfDay(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun ms(y: Int, m: Int, d: Int) = startOfDay(LocalDate.of(y, m, d))
    private fun dateOf(now: Long) = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    private fun seasonStart(s: Season, year: Int) = when (s) {
        Season.WINTER -> LocalDate.of(year, 12, 1)
        Season.SPRING -> LocalDate.of(year, 3, 1)
        Season.SUMMER -> LocalDate.of(year, 6, 1)
        Season.AUTUMN -> LocalDate.of(year, 9, 1)
    }

    /** the season's end == the next season's start */
    private fun seasonEnd(s: Season, year: Int) = when (s) {
        Season.WINTER -> LocalDate.of(year + 1, 3, 1)
        Season.SPRING -> LocalDate.of(year, 6, 1)
        Season.SUMMER -> LocalDate.of(year, 9, 1)
        Season.AUTUMN -> LocalDate.of(year, 12, 1)
    }

    private fun seasonAccent(s: Season) = when (s) {
        Season.WINTER -> 0xFF7CC8F8
        Season.SPRING -> 0xFF63C97A
        Season.SUMMER -> 0xFFFF9E4D
        Season.AUTUMN -> 0xFFE06A3B
    }

    fun year(y: Int) = WrappedPeriod(
        id = "year-$y", kind = WrappedKind.YEAR,
        title = "$y Wrapped", tagline = "Your year in music",
        from = ms(y, 1, 1), to = ms(y + 1, 1, 1), accent = 0xFFF2C14E,
    )

    fun season(s: Season, startYear: Int): WrappedPeriod {
        val label = s.label
        return WrappedPeriod(
            id = "season-${s.name.lowercase()}-$startYear", kind = WrappedKind.SEASON,
            title = "$label Wrapped", tagline = "The songs of your ${label.lowercase()}",
            from = startOfDay(seasonStart(s, startYear)), to = startOfDay(seasonEnd(s, startYear)),
            accent = seasonAccent(s),
        )
    }

    fun life(summerYear: Int) = WrappedPeriod(
        id = "life-$summerYear", kind = WrappedKind.LIFE,
        title = "The Music of Your Life", tagline = "The soundtrack to everything, so far",
        from = 0L, to = ms(summerYear, 9, 1), accent = 0xFFB069F8,
    )

    private fun parseBirthday(mmdd: String?, year: Int): LocalDate? {
        val parts = mmdd?.takeIf { it.isNotBlank() }?.split("-") ?: return null
        val mo = parts.getOrNull(0)?.toIntOrNull()?.takeIf { it in 1..12 } ?: return null
        val da = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..31 } ?: return null
        // Feb 29 on a common year, or any over-long day, lands on the last day of the month
        val dom = da.coerceAtMost(LocalDate.of(year, mo, 1).lengthOfMonth())
        return LocalDate.of(year, mo, dom)
    }

    fun birthday(mmdd: String?, year: Int): WrappedPeriod? {
        val bday = parseBirthday(mmdd, year) ?: return null
        return WrappedPeriod(
            id = "birthday-$year", kind = WrappedKind.BIRTHDAY,
            title = "Birthday Wrapped", tagline = "A year of music, just for you",
            from = startOfDay(bday.minusYears(1)), to = startOfDay(bday.plusDays(1)), accent = 0xFFF86FB0,
        )
    }

    fun available(now: Long, birthday: String?): List<WrappedPeriod> {
        val today = dateOf(now)
        val out = mutableListOf<WrappedPeriod>()

        when (today.monthValue) {
            12 -> out += year(today.year)
            1 -> out += year(today.year - 1)
        }

        for (startYear in (today.year - 1)..today.year) {
            for (s in Season.values()) {
                val end = seasonEnd(s, startYear)
                if (!today.isBefore(end.minusDays(7)) && today.isBefore(end.plusDays(7))) {
                    out += if (s == Season.SUMMER) life(startYear) else season(s, startYear)
                }
            }
        }

        // the birthday closest to today (handles a January birthday viewed in late December)
        for (y in (today.year - 1)..(today.year + 1)) {
            val b = parseBirthday(birthday, y) ?: break
            if (abs(today.toEpochDay() - b.toEpochDay()) <= 3) { birthday(birthday, y)?.let { out += it }; break }
        }

        return out.distinctBy { it.id }
    }

    /** rebuild a period from the id a card navigated with, so the screen can recompute its window */
    fun byId(id: String, birthday: String?): WrappedPeriod? {
        val parts = id.split("-")
        return when (parts.getOrNull(0)) {
            "year" -> parts.getOrNull(1)?.toIntOrNull()?.let { year(it) }
            "life" -> parts.getOrNull(1)?.toIntOrNull()?.let { life(it) }
            "birthday" -> parts.getOrNull(1)?.toIntOrNull()?.let { birthday(birthday, it) }
            "season" -> {
                val s = parts.getOrNull(1)?.let { n -> Season.values().firstOrNull { it.name.equals(n, true) } }
                val y = parts.getOrNull(2)?.toIntOrNull()
                if (s != null && y != null) season(s, y) else null
            }
            else -> null
        }
    }
}
