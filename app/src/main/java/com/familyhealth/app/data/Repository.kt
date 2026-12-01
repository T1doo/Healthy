package com.familyhealth.app.data

import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/**
 * All reads and writes of check-ins go through here, so a future version can
 * add family sync without touching the screens.
 */
class CheckInRepository(private val dao: CheckInDao) {

    fun day(date: LocalDate): Flow<List<CheckIn>> = dao.observeDay(date.toString())

    fun range(from: LocalDate, to: LocalDate): Flow<List<CheckIn>> =
        dao.observeRange(from.toString(), to.toString())

    fun activeDates(since: LocalDate): Flow<List<String>> = dao.observeActiveDates(since.toString())

    suspend fun isDone(date: LocalDate, itemId: String): Boolean =
        dao.getDay(date.toString()).any { it.itemId == itemId }

    suspend fun waterMl(date: LocalDate): Int =
        dao.getDay(date.toString()).filter { it.itemId == Habits.WATER }.sumOf { it.value }

    /** Marks a once-a-day item done, replacing any earlier entry for that day. */
    suspend fun checkIn(date: LocalDate, itemId: String, value: Int = 0) {
        dao.buryItem(date.toString(), itemId)
        dao.deleteItem(date.toString(), itemId)
        dao.insert(CheckIn(date = date.toString(), itemId = itemId, value = value))
    }

    /** Changes the detail of a done item (mood level, what was eaten) without moving its time. */
    suspend fun updateDetail(date: LocalDate, itemId: String, value: Int, note: String?) =
        dao.updateDetail(date.toString(), itemId, value, note)

    suspend fun undo(date: LocalDate, itemId: String) {
        dao.buryItem(date.toString(), itemId)
        dao.deleteItem(date.toString(), itemId)
    }

    suspend fun addWater(date: LocalDate, ml: Int) {
        dao.insert(CheckIn(date = date.toString(), itemId = Habits.WATER, value = ml))
    }

    /** One more of a several-times-a-day item. */
    suspend fun addOne(date: LocalDate, itemId: String, value: Int = 0) {
        dao.insert(CheckIn(date = date.toString(), itemId = itemId, value = value))
    }

    suspend fun undoLatest(date: LocalDate, itemId: String) {
        dao.buryLatest(date.toString(), itemId)
        dao.deleteLatest(date.toString(), itemId)
    }

    suspend fun countOn(date: LocalDate, itemId: String): Int =
        dao.getDay(date.toString()).count { it.itemId == itemId }

    suspend fun undoWater(date: LocalDate) = undoLatest(date, Habits.WATER)
}
