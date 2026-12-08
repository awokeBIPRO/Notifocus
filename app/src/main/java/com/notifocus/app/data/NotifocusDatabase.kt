package com.notifocus.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

class NotifocusConverters {
    @TypeConverter
    fun fromMatchField(value: MatchField): String = value.name

    @TypeConverter
    fun toMatchField(value: String): MatchField =
        runCatching { MatchField.valueOf(value) }.getOrDefault(MatchField.TITLE_OR_SENDER)

    @TypeConverter
    fun fromMatchType(value: MatchType): String = value.name

    @TypeConverter
    fun toMatchType(value: String): MatchType =
        runCatching { MatchType.valueOf(value) }.getOrDefault(MatchType.CONTAINS)
}

@Database(
    entities = [
        FilterRuleEntity::class,
        ClearedLogEntity::class,
        ChatUsageDailyEntity::class,
        ChatSessionEntity::class,
        ChatActivityEventEntity::class,
        CallRecordEntity::class
    ],
    version = 3,
    exportSchema = false
)
@TypeConverters(NotifocusConverters::class)
abstract class NotifocusDatabase : RoomDatabase() {
    abstract fun filterRuleDao(): FilterRuleDao
    abstract fun clearedLogDao(): ClearedLogDao
    abstract fun chatUsageDao(): ChatUsageDao
    abstract fun chatSessionDao(): ChatSessionDao
    abstract fun chatActivityEventDao(): ChatActivityEventDao
    abstract fun callRecordDao(): CallRecordDao

    companion object {
        @Volatile
        private var INSTANCE: NotifocusDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_usage_daily` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `dateKey` TEXT NOT NULL,
                        `packageName` TEXT NOT NULL,
                        `appName` TEXT NOT NULL,
                        `chatName` TEXT NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `sessionCount` INTEGER NOT NULL,
                        `lastActiveAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_chat_usage_daily_dateKey_packageName_chatName`
                    ON `chat_usage_daily` (`dateKey`, `packageName`, `chatName`)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_chat_usage_daily_dateKey`
                    ON `chat_usage_daily` (`dateKey`)
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `dateKey` TEXT NOT NULL,
                        `packageName` TEXT NOT NULL,
                        `appName` TEXT NOT NULL,
                        `chatName` TEXT NOT NULL,
                        `openedAt` INTEGER NOT NULL,
                        `closedAt` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_sessions_dateKey` ON `chat_sessions` (`dateKey`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_sessions_packageName_chatName` ON `chat_sessions` (`packageName`, `chatName`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_sessions_openedAt` ON `chat_sessions` (`openedAt`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `chat_activity_events` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `dateKey` TEXT NOT NULL,
                        `packageName` TEXT NOT NULL,
                        `appName` TEXT NOT NULL,
                        `chatName` TEXT NOT NULL,
                        `eventType` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_activity_events_timestamp` ON `chat_activity_events` (`timestamp`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_activity_events_packageName_chatName` ON `chat_activity_events` (`packageName`, `chatName`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_chat_activity_events_eventType` ON `chat_activity_events` (`eventType`)"
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `call_records` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `source` TEXT NOT NULL,
                        `direction` TEXT NOT NULL,
                        `contactName` TEXT NOT NULL,
                        `phoneNumber` TEXT NOT NULL,
                        `startedAt` INTEGER NOT NULL,
                        `answeredAt` INTEGER NOT NULL,
                        `endedAt` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `recordingPath` TEXT,
                        `recordingSource` TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_call_records_startedAt` ON `call_records` (`startedAt`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_call_records_source` ON `call_records` (`source`)"
                )
            }
        }

        fun getInstance(context: Context): NotifocusDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NotifocusDatabase::class.java,
                    "notifocus.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
