package com.example.mykku.auth.application.dto

import com.example.mykku.member.domain.entity.Member

data class FindOrCreateResult(
    val member: Member,
    val isExistingUser: Boolean
)
