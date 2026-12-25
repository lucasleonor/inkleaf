package com.inkleaf.domain.model

/** A collection/read list held by the server (within ONE source). */
data class RemoteCollection(
    val remoteId: String,
    val name: String,
    val memberRemoteIds: List<String>,
    val updatedAt: Long,   // UTC epoch millis (GMT), never timezone-affected
)
