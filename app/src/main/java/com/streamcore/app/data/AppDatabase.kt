package com.streamcore.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter
    fun fromBookmarkStatus(value: BookmarkStatus): String = value.name

    @TypeConverter
    fun toBookmarkStatus(value: String): BookmarkStatus =
        BookmarkStatus.entries.firstOrNull { it.name == value } ?: BookmarkStatus.PlanToWatch
}

@Database(
    entities = [
        WatchHistoryEntity::class,
        BookmarkEntity::class,
        RepoEntity::class,
        InstalledAddonEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun watchHistoryDao(): WatchHistoryDao

    abstract fun bookmarkDao(): BookmarkDao

    abstract fun repoDao(): RepoDao

    abstract fun installedAddonDao(): InstalledAddonDao

    companion object {
        @Volatile
        private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "streamcore.db",
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
