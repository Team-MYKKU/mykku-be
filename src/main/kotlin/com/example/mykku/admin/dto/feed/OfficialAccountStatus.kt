package com.example.mykku.admin.dto.feed

import com.example.mykku.admin.exception.OfficialAccountProblem

data class OfficialAccountStatus(
    val configuredMemberId: String?,
    val memberId: String?,
    val nickname: String?,
    val problem: OfficialAccountProblem?
) {
    val ready: Boolean
        get() = problem == null

    val problemMessage: String?
        get() = problem?.message

    fun isAuthorOf(authorMemberId: String?): Boolean = memberId != null && memberId == authorMemberId
}
