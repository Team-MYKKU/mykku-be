package com.example.mykku.admin.dto.feed

import com.example.mykku.admin.exception.OfficialAccountProblem

data class OfficialAccountStatus(
    val configuredMemberPk: Long?,
    val configuredMemberId: String?,
    val memberId: String?,
    val nickname: String?,
    val problem: OfficialAccountProblem?
) {
    val ready: Boolean
        get() = problem == null

    val problemMessage: String?
        get() = problem?.message

    fun isAuthorOf(authorPk: Long?): Boolean = configuredMemberPk != null && configuredMemberPk == authorPk
}
