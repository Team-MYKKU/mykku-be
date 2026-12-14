package com.example.mykku.event.exception

data class InvalidWinnerMemberIdsResponse(
    val code: String,
    val message: String,
    val invalidMemberIds: List<String>
)
