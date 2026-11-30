package com.familyhealth.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Current time, refreshed every 20 seconds so the day rolls over by itself. */
@Composable
fun rememberNow(): State<LocalDateTime> = produceState(LocalDateTime.now()) {
    while (true) {
        delay(20_000)
        value = LocalDateTime.now()
    }
}

private val hm = DateTimeFormatter.ofPattern("HH:mm")
private val weekdays = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")
private val shortWeek = listOf("一", "二", "三", "四", "五", "六", "日")

fun LocalTime.hm(): String = format(hm)
fun Long.clock(): String = Instant.ofEpochMilli(this).atZone(ZoneId.systemDefault()).toLocalTime().hm()
fun LocalDate.cnDate(): String = "${monthValue}月${dayOfMonth}日 · ${weekdays[dayOfWeek.value - 1]}"
fun LocalDate.weekChar(): String = shortWeek[dayOfWeek.value - 1]

fun greeting(now: LocalDateTime): String = when (now.hour) {
    in 5..10 -> "早上好"
    in 11..12 -> "中午好"
    in 13..17 -> "下午好"
    else -> "晚上好"
}
