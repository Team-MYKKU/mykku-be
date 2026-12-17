package com.example.mykku.comment.application.usecase

object CommentSubtree {
    fun levelsDeepestFirst(rootId: Long, findChildIds: (List<Long>) -> List<Long>): List<List<Long>> {
        val levels = mutableListOf<List<Long>>()
        var parentIds = listOf(rootId)
        while (parentIds.isNotEmpty()) {
            parentIds = findChildIds(parentIds)
            if (parentIds.isNotEmpty()) levels += parentIds
        }
        return levels.reversed() + listOf(listOf(rootId))
    }
}
