package com.inkleaf.domain.model

/**
 * Reading progress of a book. [dirty] marks a locally changed, not yet
 * pushed-to-server state. [locator] holds the EPUB position or comic page index.
 */
data class ReadProgress(
    val bookId: Long,
    val page: Int,
    val totalPages: Int,
    val completed: Boolean = false,
    val locator: String? = null,
    val dirty: Boolean = false,
    val updatedAt: Long,
)
