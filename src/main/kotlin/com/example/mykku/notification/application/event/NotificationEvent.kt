package com.example.mykku.notification.application.event

sealed interface CommunityNotificationEvent {
    val feedAuthorId: Long?
}

data class FeedLikedEvent(
    val feedId: Long,
    override val feedAuthorId: Long?,
    val likerId: Long,
    val likerNickname: String
) : CommunityNotificationEvent

data class FeedCommentedEvent(
    val feedId: Long,
    override val feedAuthorId: Long?,
    val commenterId: Long,
    val commenterNickname: String,
    val commentContent: String,
    val parentCommentAuthorId: Long? = null
) : CommunityNotificationEvent
