package com.notifocus.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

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
    entities = [FilterRuleEntity::class, ClearedLogEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(NotifocusConverters::class)
abstract class NotifocusDatabase : RoomDatabase() {
    abstract fun filterRuleDao(): FilterRuleDao
    abstract fun clearedLogDao(): ClearedLogDao

    companion object {
        @Volatile
        private var INSTANCE: NotifocusDatabase? = null

        fun getInstance(context: Context): NotifocusDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NotifocusDatabase::class.java,
                    "notifocus.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
