package com.north_ner.ngo

data class TaggedUser(
    val id: String = "",
    val displayName: String = ""
)

data class Session(
    val id: String = "",
    val title: String = "",
    val description: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val status: String = "",
    val creatorId: String = "",
    val imageUrls: List<String> = emptyList(),
    val taggedUsers: List<TaggedUser> = emptyList()
)
