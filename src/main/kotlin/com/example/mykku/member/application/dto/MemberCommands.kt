package com.example.mykku.member.application.dto

import com.example.mykku.image.dto.UploadFile

data class UpdateProfileCommand(
    val nickname: String?,
    val profileImage: String?,
    val profileImageFile: UploadFile? = null
)

data class ChangePasswordCommand(
    val currentPassword: String,
    val newPassword: String
)

data class SetupProfileCommand(
    val memberId: String,
    val nickname: String
)

data class ChangeMemberIdCommand(
    val memberId: String
)

data class SearchMembersQuery(
    val keyword: String?,
    val page: Int,
    val size: Int
)

data class ChangeTesterCommand(
    val memberPk: Long,
    val isTester: Boolean
)

data class ListTestersQuery(
    val limit: Int
)
