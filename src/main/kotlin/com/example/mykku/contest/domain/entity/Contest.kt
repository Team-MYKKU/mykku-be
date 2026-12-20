package com.example.mykku.contest.domain.entity

import com.example.mykku.common.domain.TextColumnPolicy
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.time.DomainClock
import com.example.mykku.contest.domain.vo.ContestContent
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.exception.ContestException
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

class Contest private constructor(
    val id: ContestId,
    title: String,
    subTitle: String?,
    description: String?,
    startedAt: LocalDateTime,
    expiredAt: LocalDateTime,
    thumbnailUrl: String,
    private var _status: ContestStatusType,
    val createdAt: LocalDateTime,
    updatedAt: LocalDateTime,
    val visibility: ContentVisibility
) {
    var title: String = title
        private set

    var subTitle: String? = subTitle
        private set

    var description: String? = description
        private set

    var startedAt: LocalDateTime = startedAt
        private set

    var expiredAt: LocalDateTime = expiredAt
        private set

    var thumbnailUrl: String = thumbnailUrl
        private set

    var updatedAt: LocalDateTime = updatedAt
        private set

    val status: ContestStatusType
        get() = _status

    fun update(content: ContestContent, thumbnailUrl: String?, tagsChanged: Boolean) {
        validatePeriod(content.startedAt, content.expiredAt)
        validateEditable(content, tagsChanged)
        TextColumnPolicy.requireWithinMaxBytes(content.description, "설명")
        title = content.title
        subTitle = content.subTitle
        description = content.description
        startedAt = content.startedAt
        expiredAt = content.expiredAt
        thumbnailUrl?.let { this.thumbnailUrl = it }
        updatedAt = DomainClock.now()
    }

    private fun validateEditable(content: ContestContent, tagsChanged: Boolean) {
        if (_status != ContestStatusType.WINNER_SELECTED) return
        val periodChanged = !sameSecond(content.startedAt, startedAt) || !sameSecond(content.expiredAt, expiredAt)
        if (periodChanged || tagsChanged) {
            throw ContestException.periodOrTagsLockedAfterWinnerSelected()
        }
    }

    private fun sameSecond(a: LocalDateTime, b: LocalDateTime): Boolean {
        return a.truncatedTo(ChronoUnit.SECONDS) == b.truncatedTo(ChronoUnit.SECONDS)
    }

    fun markWinnerSelected() {
        _status = ContestStatusType.WINNER_SELECTED
    }

    fun resolveStatus(now: LocalDateTime): ContestStatusType {
        if (_status == ContestStatusType.WINNER_SELECTED) return ContestStatusType.WINNER_SELECTED
        if (isExpired(now)) return ContestStatusType.EXPIRED
        return ContestStatusType.ACTIVE
    }

    /** 마감 시각이 now보다 뒤가 아니면 종료다(expiredAt == now도 종료). status는 보지 않는다. */
    fun isExpired(now: LocalDateTime): Boolean = !expiredAt.isAfter(now)

    fun requireVisibleTo(scope: ViewerScope) {
        if (!scope.canSee(visibility)) throw ContestException.contestNotFound()
    }

    fun requireExpired(now: LocalDateTime) {
        if (!isExpired(now)) throw ContestException.contestNotExpired()
    }

    companion object {
        fun validatePeriod(startedAt: LocalDateTime, expiredAt: LocalDateTime) {
            if (startedAt.isAfter(expiredAt)) {
                throw ContestException.invalidContestPeriod()
            }
        }

        fun create(
            title: String,
            subTitle: String?,
            description: String?,
            startedAt: LocalDateTime,
            expiredAt: LocalDateTime,
            thumbnailUrl: String,
            visibility: ContentVisibility
        ): Contest {
            TextColumnPolicy.requireWithinMaxBytes(description, "설명")
            val now = DomainClock.now()
            return Contest(
                id = ContestId(0),
                title = title,
                subTitle = subTitle,
                description = description,
                startedAt = startedAt,
                expiredAt = expiredAt,
                thumbnailUrl = thumbnailUrl,
                _status = ContestStatusType.ACTIVE,
                createdAt = now,
                updatedAt = now,
                visibility = visibility
            )
        }

        fun reconstitute(
            id: ContestId,
            title: String,
            subTitle: String?,
            description: String?,
            startedAt: LocalDateTime,
            expiredAt: LocalDateTime,
            thumbnailUrl: String,
            status: ContestStatusType,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime,
            visibility: ContentVisibility
        ): Contest {
            return Contest(
                id = id,
                title = title,
                subTitle = subTitle,
                description = description,
                startedAt = startedAt,
                expiredAt = expiredAt,
                thumbnailUrl = thumbnailUrl,
                _status = status,
                createdAt = createdAt,
                updatedAt = updatedAt,
                visibility = visibility
            )
        }
    }
}
