package com.streamcore.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchHistoryDao {
    @Query("SELECT * FROM watch_history ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<WatchHistoryEntity>>

    @Query(
        "SELECT * FROM watch_history WHERE url = :url AND addonId = :addonId " +
            "ORDER BY season ASC, episode ASC",
    )
    fun observeForMedia(url: String, addonId: String): Flow<List<WatchHistoryEntity>>

    @Query(
        "SELECT * FROM watch_history WHERE url = :url AND addonId = :addonId " +
            "AND season = :season AND episode = :episode LIMIT 1",
    )
    suspend fun get(url: String, addonId: String, season: Int, episode: Int): WatchHistoryEntity?

    @Query("SELECT * FROM watch_history ORDER BY updatedAt DESC")
    suspend fun getAll(): List<WatchHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: WatchHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<WatchHistoryEntity>)

    @Query(
        "DELETE FROM watch_history WHERE url = :url AND addonId = :addonId " +
            "AND season = :season AND episode = :episode",
    )
    suspend fun delete(url: String, addonId: String, season: Int, episode: Int)

    @Query("DELETE FROM watch_history")
    suspend fun clear()
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE url = :url AND addonId = :addonId LIMIT 1")
    fun observe(url: String, addonId: String): Flow<BookmarkEntity?>

    @Query("SELECT * FROM bookmarks WHERE url = :url AND addonId = :addonId LIMIT 1")
    suspend fun get(url: String, addonId: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks ORDER BY updatedAt DESC")
    suspend fun getAll(): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: BookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(bookmarks: List<BookmarkEntity>)

    @Query("DELETE FROM bookmarks WHERE url = :url AND addonId = :addonId")
    suspend fun deleteByKey(url: String, addonId: String)

    @Query("DELETE FROM bookmarks")
    suspend fun clear()
}

@Dao
interface RepoDao {
    @Query("SELECT * FROM repositories ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<RepoEntity>>

    @Query("SELECT * FROM repositories ORDER BY addedAt DESC")
    suspend fun getAll(): List<RepoEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(repo: RepoEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(repos: List<RepoEntity>)

    @Query("DELETE FROM repositories WHERE url = :url")
    suspend fun delete(url: String)

    @Query("DELETE FROM repositories")
    suspend fun clear()
}

@Dao
interface InstalledAddonDao {
    @Query("SELECT * FROM installed_addons ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<InstalledAddonEntity>>

    @Query("SELECT * FROM installed_addons WHERE isEnabled = 1 ORDER BY name COLLATE NOCASE ASC")
    fun observeEnabled(): Flow<List<InstalledAddonEntity>>

    @Query("SELECT * FROM installed_addons WHERE isEnabled = 1 ORDER BY name COLLATE NOCASE ASC")
    suspend fun getEnabled(): List<InstalledAddonEntity>

    @Query("SELECT * FROM installed_addons WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): InstalledAddonEntity?

    @Query("SELECT * FROM installed_addons ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<InstalledAddonEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(addon: InstalledAddonEntity)

    @Query("UPDATE installed_addons SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE installed_addons SET cachedScript = '' WHERE id = :id")
    suspend fun clearCachedScript(id: String)

    @Query("UPDATE installed_addons SET cachedScript = ''")
    suspend fun clearAllCachedScripts()

    @Query("DELETE FROM installed_addons WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM installed_addons WHERE repoUrl = :repoUrl")
    suspend fun deleteByRepoUrl(repoUrl: String)
}
