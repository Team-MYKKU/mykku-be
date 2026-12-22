package com.example.mykku.event.domain.entity

import com.example.mykku.common.domain.TextColumnPolicy
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.time.DomainClock
import com.example.mykku.event.domain.vo.AttendancePeriod
import com.example.mykku.event.domain.vo.EventContent
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventPhase
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.domain.vo.GoogleFormUrl
import com.example.mykku.event.exception.EventException
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

class Event private constructor(
    val id: EventId,
    val type: EventType,
    title: String,
    subTitle: String?,
    description: String?,
    startedAt: LocalDateTime,
    expiredAt: LocalDateTime,
    thumbnailUrl: String,
    googleFormUrl: String?,
    private var _status: EventStatusType,
    val createdAt: LocalDateTime,
    updatedAt: LocalDateTime = createdAt,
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

    var googleFormUrl: String? = googleFormUrl
        private set

    var updatedAt: LocalDateTime = updatedAt
        private set

    val status: EventStatusType
        get() = _status

    fun update(content: EventContent, thumbnailUrl: String?) {
        validatePeriod(content.startedAt, content.expiredAt)
        validatePeriodEditable(content.startedAt, content.expiredAt)
        validateTypeSetting(type, content.googleFormUrl)
        TextColumnPolicy.requireWithinMaxBytes(content.description, "설명")
        title = content.title
        subTitle = content.subTitle
        description = content.description
        startedAt = content.startedAt
        expiredAt = content.expiredAt
        googleFormUrl = content.googleFormUrl
        thumbnailUrl?.let { this.thumbnailUrl = it }
        updatedAt = DomainClock.now()
    }

    private fun validatePeriodEditable(newStartedAt: LocalDateTime, newExpiredAt: LocalDateTime) {
        if (_status != EventStatusType.WINNER_SELECTED) return
        if (!sameSecond(newStartedAt, startedAt) || !sameSecond(newExpiredAt, expiredAt)) {
            throw EventException.periodLockedAfterWinnerSelected()
        }
    }

    private fun sameSecond(a: LocalDateTime, b: LocalDateTime): Boolean {
        return a.truncatedTo(ChronoUnit.SECONDS) == b.truncatedTo(ChronoUnit.SECONDS)
    }

    fun markWinnerSelected() {
        _status = EventStatusType.WINNER_SELECTED
    }

    fun resolveStatus(now: LocalDateTime): EventStatusType {
        if (_status == EventStatusType.WINNER_SELECTED) return EventStatusType.WINNER_SELECTED
        if (isExpired(now)) return EventStatusType.EXPIRED
        return EventStatusType.ACTIVE
    }

    fun phaseAt(now: LocalDateTime): EventPhase {
        return when {
            now.isBefore(startedAt) -> EventPhase.BEFORE
            now.isBefore(expiredAt) -> EventPhase.IN_PROGRESS
            else -> EventPhase.ENDED
        }
    }

    fun isInProgress(now: LocalDateTime): Boolean = phaseAt(now) == EventPhase.IN_PROGRESS

    fun requireInProgress(now: LocalDateTime) {
        if (!isInProgress(now)) throw EventException.eventNotActive()
    }

    fun isVisibleTo(scope: ViewerScope): Boolean = scope.canSee(visibility)

    fun requireVisibleTo(scope: ViewerScope) {
        if (!isVisibleTo(scope)) throw EventException.eventNotFound()
    }

    fun requireType(expected: EventType) {
        if (type != expected) throw EventException.eventTypeMismatch()
    }

    /** 마감 시각이 now보다 뒤가 아니면 종료다(expiredAt == now도 종료). status는 보지 않는다. */
    fun isExpired(now: LocalDateTime): Boolean = !expiredAt.isAfter(now)

    fun requireExpired(now: LocalDateTime) {
        if (!isExpired(now)) throw EventException.eventNotExpired()
    }

    fun attendancePeriod(): AttendancePeriod = AttendancePeriod.of(startedAt, expiredAt)

    companion object {
        fun validatePeriod(startedAt: LocalDateTime, expiredAt: LocalDateTime) {
            if (startedAt.isAfter(expiredAt)) {
                throw EventException.invalidEventPeriod()
            }
        }

        fun validateTypeSetting(type: EventType, googleFormUrl: String?) {
            val requiresGoogleFormUrl = type == EventType.GOOGLE_FORM
            if (requiresGoogleFormUrl != (googleFormUrl != null)) throw EventException.invalidEventTypeSetting()
            googleFormUrl?.let { GoogleFormUrl.of(it) }
        }

        fun create(
            title: String,
            subTitle: String?,
            description: String?,
            startedAt: LocalDateTime,
            expiredAt: LocalDateTime,
            thumbnailUrl: String,
            type: EventType,
            googleFormUrl: String?,
            visibility: ContentVisibility
        ): Event {
            validateTypeSetting(type, googleFormUrl)
            TextColumnPolicy.requireWithinMaxBytes(description, "설명")
            return Event(
                id = EventId(0),
                type = type,
                title = title,
                subTitle = subTitle,
                description = description,
                startedAt = startedAt,
                expiredAt = expiredAt,
                thumbnailUrl = thumbnailUrl,
                googleFormUrl = googleFormUrl,
                _status = EventStatusType.ACTIVE,
                createdAt = DomainClock.now(),
                visibility = visibility
            )
        }

        fun reconstitute(
            id: EventId,
            title: String,
            subTitle: String?,
            description: String?,
            startedAt: LocalDateTime,
            expiredAt: LocalDateTime,
            thumbnailUrl: String,
            type: EventType,
            googleFormUrl: String?,
            status: EventStatusType,
            createdAt: LocalDateTime,
            updatedAt: LocalDateTime,
            visibility: ContentVisibility
        ): Event {
            return Event(
                id = id,
                type = type,
                title = title,
                subTitle = subTitle,
                description = description,
                startedAt = startedAt,
                expiredAt = expiredAt,
                thumbnailUrl = thumbnailUrl,
                googleFormUrl = googleFormUrl,
                _status = status,
                createdAt = createdAt,
                updatedAt = updatedAt,
                visibility = visibility
            )
        }
    }
}
