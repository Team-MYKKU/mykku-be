package com.example.mykku.comment.application.port.output

import com.example.mykku.comment.application.dto.CommentSnapshot

interface CommentTreeSource {
    fun findReplies(parentIds: List<Long>): List<CommentSnapshot>
    fun countLikes(commentIds: List<Long>): Map<Long, Int>
    fun findLikedIds(viewerId: Long, commentIds: List<Long>): Set<Long>
}
