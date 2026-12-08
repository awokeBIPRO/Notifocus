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
        ChatUsageDailyEntity::class
    ],
    version = 2,
    exportSchema = false
)
@TypeConverters(NotifocusConverters::class)
abstract class NotifocusDatabase : RoomDatabase() {
    abstract fun filterRuleDao(): FilterRuleDao
    abstract fun clearedLogDao(): ClearedLogDao
    abstract fun chatUsageDao(): ChatUsageDao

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

        fun getInstance(context: Context): NotifocusDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NotifocusDatabase::class.java,
                    "notifocus.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
