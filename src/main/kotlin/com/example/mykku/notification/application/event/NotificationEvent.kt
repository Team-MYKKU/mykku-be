package com.example.mykku.notification.application.event

sealed interface CommunityNotificationEvent {
    val feedAuthorPk: Long?
}

data class FeedLikedEvent(
    val feedId: Long,
    override val feedAuthorPk: Long?,
    val likerPk: Long,
    val likerNickname: String
) : CommunityNotificationEvent

data class FeedCommentedEvent(
    val feedId: Long,
    override val feedAuthorPk: Long?,
    val commenterPk: Long,
    val commenterNickname: String,
    val commentContent: String,
    val parentCommentAuthorPk: Long? = null
) : CommunityNotificationEvent
