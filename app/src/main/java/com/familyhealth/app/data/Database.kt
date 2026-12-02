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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    indices = [Index("date"), Index(value = ["date", "itemId"]), Index(value = ["uid"], unique = true)],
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
    /** Id shared by every phone and the cloud. */
    val uid: String? = Sync.newUid(),
    /** Changed here and not yet uploaded. */
    @androidx.room.ColumnInfo(defaultValue = "1") val dirty: Boolean = true,
    /** When this phone last changed it (ms); the newest change wins across phones. */
    @androidx.room.ColumnInfo(defaultValue = "0") val updatedAt: Long = System.currentTimeMillis(),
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

    @Query("UPDATE check_ins SET value = :value, note = :note, syncedAt = NULL, dirty = 1, updatedAt = :now WHERE date = :date AND itemId = :itemId")
    suspend fun updateDetail(date: String, itemId: String, value: Int, note: String?, now: Long = System.currentTimeMillis())

    @Query("INSERT OR REPLACE INTO tombstones (tbl, uid, at) SELECT 'checkins', uid, :now FROM check_ins WHERE date = :date AND itemId = :itemId AND uid IS NOT NULL")
    suspend fun buryItem(date: String, itemId: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM check_ins WHERE date = :date AND itemId = :itemId")
    suspend fun deleteItem(date: String, itemId: String)

    @Query("SELECT * FROM check_ins WHERE date BETWEEN :from AND :to")
    suspend fun range(from: String, to: String): List<CheckIn>

    @Query("INSERT OR REPLACE INTO tombstones (tbl, uid, at) SELECT 'checkins', uid, :now FROM check_ins WHERE id = (SELECT id FROM check_ins WHERE date = :date AND itemId = :itemId ORDER BY createdAt DESC LIMIT 1) AND uid IS NOT NULL")
    suspend fun buryLatest(date: String, itemId: String, now: Long = System.currentTimeMillis())

    @Query("DELETE FROM check_ins WHERE id = (SELECT id FROM check_ins WHERE date = :date AND itemId = :itemId ORDER BY createdAt DESC LIMIT 1)")
    suspend fun deleteLatest(date: String, itemId: String)

    /* ---------- sync ---------- */

    @Query("SELECT * FROM check_ins WHERE dirty = 1 LIMIT :max")
    suspend fun dirty(max: Int = 300): List<CheckIn>

    @Query("UPDATE check_ins SET dirty = 0 WHERE uid = :uid AND updatedAt = :updatedAt")
    suspend fun markClean(uid: String, updatedAt: Long)

    @Query("SELECT * FROM check_ins WHERE uid = :uid")
    suspend fun byUid(uid: String): CheckIn?

    @Insert(onConflict = androidx.room.OnConflictStrategy.REPLACE)
    suspend fun put(row: CheckIn): Long

    @Query("DELETE FROM check_ins WHERE uid = :uid")
    suspend fun deleteUid(uid: String)

    @Query("DELETE FROM check_ins")
    suspend fun clear()
}

@Database(entities = [CheckIn::class, Habit::class, Entry::class, Tombstone::class, AssistantMessage::class, Memory::class], version = 5, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun checkIns(): CheckInDao
    abstract fun habits(): HabitDao
    abstract fun entries(): EntryDao
    abstract fun sync(): SyncDao

    companion object {
        /** v2 adds editable check-in items and the journal / to-do / event list; old check-ins are kept. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `habits` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `icon` TEXT NOT NULL, " +
                        "`color` TEXT NOT NULL, `detail` TEXT NOT NULL, `target` INTEGER NOT NULL, `days` INTEGER NOT NULL, " +
                        "`times` TEXT NOT NULL, `remind` INTEGER NOT NULL, `ringtone` TEXT, `prompt` TEXT NOT NULL, " +
                        "`builtIn` INTEGER NOT NULL, `enabled` INTEGER NOT NULL, `sort` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`kind` TEXT NOT NULL, `date` TEXT NOT NULL, `minute` INTEGER, `title` TEXT NOT NULL, " +
                        "`body` TEXT NOT NULL, `tag` TEXT NOT NULL, `done` INTEGER NOT NULL, `important` INTEGER NOT NULL, " +
                        "`remind` INTEGER NOT NULL, `lead` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `syncedAt` INTEGER)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_entries_date` ON `entries` (`date`)")
            }
        }

        /** v3 lets a to-do be shared with the family. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `entries` ADD COLUMN `shared` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v4 prepares every record for cloud sync and adds 豚豚's chat history and memories. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val uid = "lower(hex(randomblob(4))) || '-' || lower(hex(randomblob(2))) || '-4' || substr(lower(hex(randomblob(2))), 2) || '-' || substr('89ab', 1 + (abs(random()) % 4), 1) || substr(lower(hex(randomblob(2))), 2) || '-' || lower(hex(randomblob(6)))"
                for (t in listOf("check_ins", "entries")) {
                    db.execSQL("ALTER TABLE `$t` ADD COLUMN `uid` TEXT")
                    db.execSQL("ALTER TABLE `$t` ADD COLUMN `dirty` INTEGER NOT NULL DEFAULT 1")
                    db.execSQL("ALTER TABLE `$t` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                    db.execSQL("UPDATE `$t` SET uid = $uid, updatedAt = createdAt")
                    db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_${t}_uid` ON `$t` (`uid`)")
                }
                db.execSQL("ALTER TABLE `habits` ADD COLUMN `familyVisible` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `habits` ADD COLUMN `dirty` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `habits` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `habits` SET updatedAt = createdAt WHERE builtIn = 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS `tombstones` (`tbl` TEXT NOT NULL, `uid` TEXT NOT NULL, `at` INTEGER NOT NULL, PRIMARY KEY(`tbl`, `uid`))")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `assistant_messages` (`uid` TEXT NOT NULL, `role` TEXT NOT NULL, `content` TEXT NOT NULL, " +
                        "`actions` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `dirty` INTEGER NOT NULL DEFAULT 1, " +
                        "`updatedAt` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`uid`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_assistant_messages_createdAt` ON `assistant_messages` (`createdAt`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `memories` (`uid` TEXT NOT NULL, `text` TEXT NOT NULL, `category` TEXT NOT NULL, " +
                        "`source` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `dirty` INTEGER NOT NULL DEFAULT 1, " +
                        "`updatedAt` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`uid`))",
                )
            }
        }

        /** v5 adds "every N minutes" reminders; water keeps its old every-90-minutes plan. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `habits` ADD COLUMN `every` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `habits` ADD COLUMN `fromMin` INTEGER NOT NULL DEFAULT 480")
                db.execSQL("ALTER TABLE `habits` ADD COLUMN `toMin` INTEGER NOT NULL DEFAULT 1260")
                db.execSQL("UPDATE `habits` SET every = 90, fromMin = 510, toMin = 1260, dirty = 1 WHERE detail = 'water'")
            }
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "healthy.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .build()
    }
}
