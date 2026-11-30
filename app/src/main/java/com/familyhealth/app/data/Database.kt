package com.familyhealth.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/**
 * One check-in. Every habit uses this same shape, so adding a new habit
 * never needs a database change.
 *
 * @param date local date, `yyyy-MM-dd`
 * @param itemId a [DailyItem.id], or [Habits.WATER] for one cup of water
 * @param value water: millilitres; gut/mood: index of the chosen option; otherwise 0
 */
@Entity(
    tableName = "check_ins",
    indices = [Index("date"), Index(value = ["date", "itemId"])],
)
data class CheckIn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String,
    val itemId: String,
    val value: Int = 0,
    val note: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /** Set once the row has been uploaded to the family server (next version). */
    val syncedAt: Long? = null,
)

@Dao
interface CheckInDao {
    @Query("SELECT * FROM check_ins WHERE date = :date ORDER BY createdAt")
    fun observeDay(date: String): Flow<List<CheckIn>>

    @Query("SELECT * FROM check_ins WHERE date BETWEEN :from AND :to ORDER BY createdAt")
    fun observeRange(from: String, to: String): Flow<List<CheckIn>>

    @Query("SELECT DISTINCT date FROM check_ins WHERE date >= :from ORDER BY date DESC")
    fun observeActiveDates(from: String): Flow<List<String>>

    @Query("SELECT * FROM check_ins WHERE date = :date")
    suspend fun getDay(date: String): List<CheckIn>

    @Insert
    suspend fun insert(checkIn: CheckIn): Long

    @Query("UPDATE check_ins SET value = :value, note = :note, syncedAt = NULL WHERE date = :date AND itemId = :itemId")
    suspend fun updateDetail(date: String, itemId: String, value: Int, note: String?)

    @Query("DELETE FROM check_ins WHERE date = :date AND itemId = :itemId")
    suspend fun deleteItem(date: String, itemId: String)

    @Query("DELETE FROM check_ins WHERE id = (SELECT id FROM check_ins WHERE date = :date AND itemId = :itemId ORDER BY createdAt DESC LIMIT 1)")
    suspend fun deleteLatest(date: String, itemId: String)
}

@Database(entities = [CheckIn::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun checkIns(): CheckInDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "healthy.db").build()
    }
}
