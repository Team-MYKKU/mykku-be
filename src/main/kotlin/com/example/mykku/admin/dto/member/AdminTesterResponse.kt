package com.example.mykku.admin.dto.member

import com.example.mykku.member.application.dto.TesterResult

data class AdminTesterResponse(
    val memberId: String?,
    val nickname: String?,
    val isTester: Boolean
) {
    companion object {
        fun from(result: TesterResult): AdminTesterResponse {
            return AdminTesterResponse(
                memberId = result.memberId,
                nickname = result.nickname,
                isTester = result.isTester
            )
        }
    }
}
