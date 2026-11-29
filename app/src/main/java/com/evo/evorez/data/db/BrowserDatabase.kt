package com.evo.evorez.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.evo.evorez.profiles.ProfileManager
import java.util.concurrent.ConcurrentHashMap

@Database(
    entities = [BookmarkEntity::class, HistoryEntity::class, DownloadEntity::class],
    version = 1,
    exportSchema = false
)
abstract class BrowserDatabase : RoomDatabase() {
    abstract fun browserDao(): BrowserDao

    companion object {
        private val instances = ConcurrentHashMap<String, BrowserDatabase>()

        fun dbNameForProfile(profileId: String): String {
            val clean = ProfileManager.sanitizeProfileId(profileId)
            return if (clean == ProfileManager.DEFAULT_PROFILE_ID) {
                "evo_browser.db"
            } else {
                "evo_browser_$clean.db"
            }
        }

        fun getInstance(
            context: Context,
            profileId: String = ProfileManager.getActiveProfileId(context)
        ): BrowserDatabase {
            val cleanId = ProfileManager.sanitizeProfileId(profileId)
            instances[cleanId]?.let { return it }
            return synchronized(this) {
                instances[cleanId] ?: Room.databaseBuilder(
                    context.applicationContext,
                    BrowserDatabase::class.java,
                    dbNameForProfile(cleanId)
                )
                    .build()
                    .also { instances[cleanId] = it }
            }
        }

        fun closeForProfile(profileId: String) {
            val cleanId = ProfileManager.sanitizeProfileId(profileId)
            synchronized(this) {
                instances.remove(cleanId)?.let { db ->
                    runCatching { db.close() }
                }
            }
        }
    }
}
