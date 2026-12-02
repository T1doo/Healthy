package com.familyhealth.app.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Finds a day and a time in a short Chinese sentence, like 「明天下午三点去复查」 or 「周五 9:30 交材料」,
 * so a quick note can become a to-do with a date and a reminder. Anything it does not understand
 * is left in the title.
 */
object WhenParser {
    data class Result(val title: String, val date: LocalDate?, val minute: Int?)

    private const val NUM = "[0-9一二两三四五六七八九十]{1,3}"
    private val dayWords = Regex("(大后天|后天|明天|明早|明晚|今天|今早|今晚)")
    private val weekday = Regex("(下下|下个?|这个?|本)?(周|星期|礼拜)([一二三四五六日天])")
    private val monthDay = Regex("($NUM)月($NUM)[日号]?")
    private val dayOnly = Regex("(?<![月0-9])($NUM)[号日](?![0-9])")
    private val clock = Regex("(早上|上午|中午|下午|傍晚|晚上|凌晨|早|晚)?\\s*([0-9]{1,2})[:：]([0-9]{2})")
    private val hour = Regex("(早上|上午|中午|下午|傍晚|晚上|凌晨|早|晚)?\\s*($NUM)[点時时](半|一刻|三刻|($NUM)分?)?")
    private val filler = Regex("^(提醒我|记得)|(提醒我|的时候)$")

    fun parse(text: String, today: LocalDate = LocalDate.now()): Result {
        var t = text
        var date: LocalDate? = null
        var period: String? = null

        dayWords.find(t)?.let { m ->
            val w = m.value
            date = when {
                w.startsWith("大后天") -> today.plusDays(3)
                w.startsWith("后天") -> today.plusDays(2)
                w.startsWith("明") -> today.plusDays(1)
                else -> today
            }
            if (w.endsWith("早")) period = "早上"
            if (w.endsWith("晚")) period = "晚上"
            t = t.removeRange(m.range)
        }
        if (date == null) weekday.find(t)?.let { m ->
            val d = DayOfWeek.of("一二三四五六日".indexOf(m.groupValues[3].replace("天", "日")) + 1)
            val prefix = m.groupValues[1]
            var day = today.with(TemporalAdjusters.nextOrSame(d))
            if (prefix.startsWith("下下")) day = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).plusWeeks(1).with(TemporalAdjusters.nextOrSame(d))
            else if (prefix.startsWith("下")) day = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).with(TemporalAdjusters.nextOrSame(d))
            date = day
            t = t.removeRange(m.range)
        }
        if (date == null) monthDay.find(t)?.let { m ->
            val mo = num(m.groupValues[1]); val da = num(m.groupValues[2])
            if (mo != null && da != null && mo in 1..12 && da in 1..31) {
                var d = runCatching { LocalDate.of(today.year, mo, da) }.getOrNull()
                if (d != null && d.isBefore(today)) d = d.plusYears(1)
                date = d
                t = t.removeRange(m.range)
            }
        }
        if (date == null) dayOnly.find(t)?.let { m ->
            val da = num(m.groupValues[1])
            if (da != null && da in 1..31) {
                var d = runCatching { today.withDayOfMonth(da) }.getOrNull()
                if (d != null && d.isBefore(today)) d = runCatching { today.plusMonths(1).withDayOfMonth(da) }.getOrNull()
                date = d
                t = t.removeRange(m.range)
            }
        }

        var minute: Int? = null
        val cm = clock.find(t)
        if (cm != null) {
            val h = cm.groupValues[2].toInt(); val mi = cm.groupValues[3].toInt()
            if (h in 0..23 && mi in 0..59) {
                minute = adjust(h, cm.groupValues[1].ifEmpty { period }) * 60 + mi
                t = t.removeRange(cm.range)
            }
        } else hour.find(t)?.let { m ->
            val h = num(m.groupValues[2])
            if (h != null && h in 0..23) {
                val extra = when {
                    m.groupValues[3] == "半" -> 30
                    m.groupValues[3] == "一刻" -> 15
                    m.groupValues[3] == "三刻" -> 45
                    m.groupValues[4].isNotEmpty() -> num(m.groupValues[4])?.coerceIn(0, 59) ?: 0
                    else -> 0
                }
                minute = adjust(h, m.groupValues[1].ifEmpty { period }) * 60 + extra
                t = t.removeRange(m.range)
            }
        }
        if (minute == null && period != null) minute = if (period == "早上") 8 * 60 else 20 * 60
        if (minute != null && date == null) {
            // A time without a day: today if it is still ahead, otherwise tomorrow.
            val now = java.time.LocalTime.now()
            date = if (minute!! > now.hour * 60 + now.minute) today else today.plusDays(1)
        }
        val title = t.trim().trim('，', ',', '。', ' ').replace(filler, "").trim().ifEmpty { text.trim() }
        return Result(title, date, minute)
    }

    private fun adjust(h: Int, period: String?): Int = when (period) {
        "下午", "傍晚", "晚上", "晚" -> if (h in 1..11) h + 12 else h
        "中午" -> if (h in 1..4) h + 12 else h
        "凌晨" -> if (h == 12) 0 else h
        else -> h
    }

    /** "3", "十", "十二", "二十一", "两" → number. */
    fun num(s: String): Int? {
        s.toIntOrNull()?.let { return it }
        val digits = "零一二三四五六七八九"
        fun d(c: Char) = if (c == '两') 2 else digits.indexOf(c)
        return when {
            s == "十" -> 10
            s.length == 1 -> d(s[0]).takeIf { it >= 0 }
            s.length == 2 && s[0] == '十' -> d(s[1]).takeIf { it >= 0 }?.let { 10 + it }
            s.length == 2 && s[1] == '十' -> d(s[0]).takeIf { it > 0 }?.let { it * 10 }
            s.length == 3 && s[1] == '十' -> { val a = d(s[0]); val b = d(s[2]); if (a > 0 && b >= 0) a * 10 + b else null }
            else -> null
        }
    }
}
