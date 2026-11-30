package com.klein.studentplanner.storage

data class LoadResult(
    val fileFound: Boolean,
    val loadedCount: Int,
    val skippedCount: Int,
    val duplicateCount: Int,
    val expiredCount: Int,
)
