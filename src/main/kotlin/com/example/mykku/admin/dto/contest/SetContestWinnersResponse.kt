package com.example.mykku.admin.dto.contest

import com.example.mykku.contest.application.dto.SetContestWinnersResult
import com.example.mykku.contest.application.dto.WinnerInfoResult

data class SetContestWinnersResponse(
    val contestId: Long,
    val contestTitle: String,
    val winners: List<WinnerInfoResponse>
) {
    companion object {
        fun from(result: SetContestWinnersResult): SetContestWinnersResponse {
            return SetContestWinnersResponse(
                contestId = result.contestId,
                contestTitle = result.contestTitle,
                winners = result.winners.map { WinnerInfoResponse.from(it) }
            )
        }
    }
}

data class WinnerInfoResponse(
    val winnerId: Long,
    val winnerRank: Int,
    val feedId: Long,
    val feedTitle: String,
    val authorNickname: String
) {
    companion object {
        fun from(result: WinnerInfoResult): WinnerInfoResponse {
            return WinnerInfoResponse(
                winnerId = result.winnerId,
                winnerRank = result.winnerRank,
                feedId = result.feedId,
                feedTitle = result.feedTitle,
                authorNickname = result.authorNickname
            )
        }
    }
}
