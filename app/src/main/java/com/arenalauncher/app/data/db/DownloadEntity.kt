package com.arenalauncher.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val url: String,
    val fileName: String,
    val mimeType: String,
    val category: String,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val threadsUsed: Int = 1,
    val status: String = "QUEUED",
    val contentUri: String = "",
    val errorMessage: String = "",
    val retryCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)
