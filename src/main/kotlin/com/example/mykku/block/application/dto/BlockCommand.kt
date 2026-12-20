package com.example.mykku.block.application.dto

data class BlockMemberCommand(
    val blockerPk: Long,
    val blockedMemberId: String
)

data class UnblockMemberCommand(
    val blockerPk: Long,
    val blockedMemberId: String
)

data class BlockKeywordCommand(
    val memberPk: Long,
    val keyword: String
)

data class UnblockKeywordCommand(
    val memberPk: Long,
    val keyword: String
)
