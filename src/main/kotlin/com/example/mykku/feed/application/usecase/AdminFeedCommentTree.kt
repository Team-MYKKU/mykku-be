package com.example.mykku.feed.application.usecase

import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.feed.domain.vo.FeedCommentId

object AdminFeedCommentTree {

    data class Node(val comment: FeedComment, val depth: Int, val descendantCount: Int)

    private data class Visit(val comment: FeedComment, val depth: Int)

    private val NEWEST_FIRST =
        compareByDescending<FeedComment> { it.createdAt }.thenByDescending { it.requireId().value }
    private val OLDEST_FIRST = compareBy<FeedComment> { it.createdAt }.thenBy { it.requireId().value }

    fun flatten(comments: List<FeedComment>): List<Node> {
        val ids = comments.mapNotNull { it.id }.toSet()
        val (replies, roots) = comments.partition { it.parentCommentId?.let(ids::contains) == true }
        val children = replies.sortedWith(OLDEST_FIRST).groupBy { it.parentCommentId!! }
        val visits = preOrder(roots.sortedWith(NEWEST_FIRST), children)
        return visits.mapIndexed { index, visit -> Node(visit.comment, visit.depth, descendantsAfter(visits, index)) }
    }

    private fun preOrder(roots: List<FeedComment>, children: Map<FeedCommentId, List<FeedComment>>): List<Visit> {
        val visits = mutableListOf<Visit>()
        val visited = mutableSetOf<FeedCommentId>()
        val stack = ArrayDeque(roots.asReversed().map { Visit(it, 0) })
        while (stack.isNotEmpty()) {
            val visit = stack.removeLast()
            if (!visited.add(visit.comment.requireId())) continue
            visits += visit
            children[visit.comment.requireId()].orEmpty().asReversed()
                .forEach { stack.addLast(Visit(it, visit.depth + 1)) }
        }
        return visits
    }

    private fun descendantsAfter(visits: List<Visit>, index: Int): Int {
        val depth = visits[index].depth
        val end = (index + 1 until visits.size).firstOrNull { visits[it].depth <= depth } ?: visits.size
        return end - index - 1
    }
}
