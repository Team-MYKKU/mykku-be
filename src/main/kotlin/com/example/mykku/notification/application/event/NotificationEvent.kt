package com.example.mykku.notification.application.event

import com.example.mykku.common.domain.vo.ContentVisibility

sealed interface CommunityNotificationEvent {
    val feedAuthorPk: Long?
}

data class FeedLikedEvent(
    val feedId: Long,
    override val feedAuthorPk: Long?,
    val likerPk: Long,
    val likerNickname: String,
    val contentVisibility: ContentVisibility
) : CommunityNotificationEvent

data class FeedCommentedEvent(
    val feedId: Long,
    override val feedAuthorPk: Long?,
    val commenterPk: Long,
    val commenterNickname: String,
    val commentContent: String,
    val parentCommentAuthorPk: Long? = null,
    val contentVisibility: ContentVisibility
) : CommunityNotificationEvent
