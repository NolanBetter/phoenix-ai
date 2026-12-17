package io.github.nolanbetter.phoenix.tasks

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.Locale

/**
 * Reads a due date out of a typed task, like "Call Sam friday at 5" or
 * "Return library books tomorrow", so a task can be added instantly
 * without the model. English only; anything it doesn't understand stays
 * in the title.
 */
object QuickParse {
    data class Parsed(val title: String, val due: Long?, val allDay: Boolean)

    private val R = RegexOption.IGNORE_CASE

    private val lead = Regex("""^\s*(?:hey phoenix,?\s*)?(?:please\s+)?(?:remind me (?:to|about)|(?:add|make|create|set) (?:a |an |me a )?(?:task|to-?do|reminder)(?: to| for| about)?:?|don'?t let me forget(?: to)?|i need to|i have to|to-?do:|task:)\s+""", R)
    private val relative = Regex("""\bin\s+(\d+|an?|one|two|three|four|five|ten|twenty|thirty|half an?)\s*(min(?:ute)?s?|h(?:ou)?rs?|hours?|days?|weeks?)\b""", R)
    private val dayWord = Regex("""\b(?:by\s+|on\s+)?(today|tonight|tomorrow|tmrw|tmr)\b""", R)
    private val weekday = Regex("""\b(?:(?:on|by|this|next)\s+)?(monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tues?|thu(?:rs?)?|fri)\b""", R)
    private val monthDay = Regex("""\b(?:on\s+|by\s+)?(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\.?\s+(\d{1,2})(?:st|nd|rd|th)?\b""", R)
    private val slashDate = Regex("""\b(?:on\s+|by\s+)?(\d{1,2})/(\d{1,2})\b""", R)
    private val ampm = Regex("""\b(?:at\s+|by\s+|@\s*)?(\d{1,2})(?::(\d{2}))?\s*(a\.?m\.?|p\.?m\.?)(?=\s|$|[.,!?])""", R)
    private val atTime = Regex("""\b(?:at|by|@)\s*(\d{1,2})(?::(\d{2}))?\b""", R)
    private val clock = Regex("""\b(\d{1,2}):(\d{2})\b""")
    private val named = Regex("""\b(?:(?:at|by|in the|this)\s+)?(noon|midnight|morning|afternoon|evening)\b""", R)

    private val numbers = mapOf("a" to 1, "an" to 1, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "ten" to 10, "twenty" to 20, "thirty" to 30)
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun parse(input: String, now: ZonedDateTime = ZonedDateTime.now()): Parsed {
        var text = input.trim().replace(lead, "")
        var date: LocalDate? = null
        var time: LocalTime? = null
        var exact: ZonedDateTime? = null
        var evening = false
        val today = now.toLocalDate()

        fun cut(m: MatchResult) {
            text = text.removeRange(m.range).let { it.substring(0, m.range.first) + " " + it.substring(m.range.first) }
        }

        relative.find(text)?.let { m ->
            val raw = m.groupValues[1].lowercase(Locale.ROOT)
            val unit = m.groupValues[2].lowercase(Locale.ROOT)
            if (raw.startsWith("half")) {
                if (unit.startsWith("h")) exact = now.plusMinutes(30)
            } else {
                val n = (raw.toIntOrNull() ?: numbers[raw] ?: 1).toLong()
                when {
                    unit.startsWith("m") -> exact = now.plusMinutes(n)
                    unit.startsWith("h") -> exact = now.plusHours(n)
                    unit.startsWith("d") -> date = today.plusDays(n)
                    unit.startsWith("w") -> date = today.plusWeeks(n)
                }
            }
            if (exact != null || date != null) cut(m)
        }

        if (date == null && exact == null) dayWord.find(text)?.let { m ->
            when (m.groupValues[1].lowercase(Locale.ROOT)) {
                "today" -> date = today
                "tonight" -> { date = today; time = LocalTime.of(20, 0); evening = true }
                else -> date = today.plusDays(1)
            }
            cut(m)
        }
        if (date == null && exact == null) monthDay.find(text)?.let { m ->
            val month = months.indexOf(m.groupValues[1].lowercase(Locale.ROOT).take(3)) + 1
            val day = m.groupValues[2].toInt()
            runCatching { LocalDate.of(today.year, month, day) }.getOrNull()?.let { d ->
                date = if (d.isBefore(today)) d.plusYears(1) else d
                cut(m)
            }
        }
        if (date == null && exact == null) slashDate.find(text)?.let { m ->
            runCatching { LocalDate.of(today.year, m.groupValues[1].toInt(), m.groupValues[2].toInt()) }.getOrNull()?.let { d ->
                date = if (d.isBefore(today)) d.plusYears(1) else d
                cut(m)
            }
        }
        if (date == null && exact == null) weekday.find(text)?.let { m ->
            val word = m.groupValues[1].lowercase(Locale.ROOT)
            val target = DayOfWeek.entries.first { it.name.lowercase(Locale.ROOT).startsWith(word.take(3)) }
            var ahead = (target.value - today.dayOfWeek.value + 7) % 7
            if (ahead == 0) ahead = 7
            date = today.plusDays(ahead.toLong())
            cut(m)
        }

        if (exact == null) {
            ampm.find(text)?.let { m ->
                val h = m.groupValues[1].toInt()
                val min = m.groupValues[2].ifEmpty { "0" }.toInt()
                val pm = m.groupValues[3].lowercase(Locale.ROOT).startsWith("p")
                if (h in 1..12 && min in 0..59) {
                    time = LocalTime.of(h % 12 + if (pm) 12 else 0, min)
                    cut(m)
                }
            } ?: clock.find(text)?.let { m ->
                val h = m.groupValues[1].toInt()
                val min = m.groupValues[2].toInt()
                if (h in 0..23 && min in 0..59) {
                    time = guess(h, min, date, now, evening)
                    cut(m)
                }
            } ?: atTime.find(text)?.let { m ->
                val h = m.groupValues[1].toInt()
                val min = m.groupValues[2].ifEmpty { "0" }.toInt()
                if (h in 0..23 && min in 0..59) {
                    time = guess(h, min, date, now, evening)
                    cut(m)
                }
            }
            if (time == null) named.find(text)?.let { m ->
                time = when (m.groupValues[1].lowercase(Locale.ROOT)) {
                    "noon" -> LocalTime.NOON
                    "midnight" -> LocalTime.of(23, 59)
                    "morning" -> LocalTime.of(9, 0)
                    "afternoon" -> LocalTime.of(15, 0)
                    else -> LocalTime.of(19, 0)
                }
                cut(m)
            }
        }

        val title = tidy(text).ifEmpty { tidy(input) }
        val zone = now.zone
        exact?.let { return Parsed(title, it.withSecond(0).withNano(0).toInstant().toEpochMilli(), false) }
        val t = time
        val d = date
        return when {
            t != null -> {
                val day = d ?: if (t.isAfter(now.toLocalTime())) today else today.plusDays(1)
                Parsed(title, day.atTime(t).atZone(zone).toInstant().toEpochMilli(), false)
            }
            d != null -> Parsed(title, d.atTime(Due.ALL_DAY_TIME).atZone(zone).toInstant().toEpochMilli(), true)
            else -> Parsed(title, null, false)
        }
    }

    /** "at 5" means 5 PM, "at 9" means 9 AM, unless that's already gone today. */
    private fun guess(h: Int, min: Int, date: LocalDate?, now: ZonedDateTime, evening: Boolean): LocalTime {
        if (h == 0 || h >= 13) return LocalTime.of(h % 24, min)
        if (h == 12) return LocalTime.of(12, min)
        if (evening) return LocalTime.of(h + 12, min)
        val pm = h <= 7 || (date == null && LocalTime.of(h, min).isBefore(now.toLocalTime()) && LocalTime.of(h + 12, min).isAfter(now.toLocalTime()))
        return LocalTime.of(if (pm) h + 12 else h, min)
    }

    private val dangling = Regex("""(?:\s+(?:on|at|by|due|for|this|next|in))+\s*$""", R)

    private fun tidy(s: String): String {
        var t = s.replace(Regex("\\s+"), " ").trim().replace(lead, "").trim(',', ';', '-', ' ').replace(dangling, "").trim().trim(',', ';', '-', ' ')
        t = t.replace(Regex("""\s+([,.!?])"""), "$1")
        return t.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }
}
