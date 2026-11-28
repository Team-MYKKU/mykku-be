package com.example.mykku.feed.application.usecase

import com.example.mykku.feed.domain.entity.FeedComment
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.LocalDateTime

@DisplayName("AdminFeedCommentTree")
class AdminFeedCommentTreeTest {

    @Test
    @DisplayName("원댓글은 최신순, 답글은 오래된 순으로 깊이 우선 펼치고 깊이를 붙인다")
    fun `순서와 깊이`() {
        val comments = listOf(
            comment(1, null, day = 1),
            comment(2, null, day = 2),
            comment(3, 1, day = 4),
            comment(4, 1, day = 3),
            comment(5, 4, day = 5)
        )

        val nodes = AdminFeedCommentTree.flatten(comments)

        assertThat(nodes.map { it.comment.id!!.value to it.depth })
            .containsExactly(2L to 0, 1L to 0, 4L to 1, 5L to 2, 3L to 1)
    }

    @Test
    @DisplayName("작성 시각이 같으면 원댓글은 ID 내림차순, 답글은 ID 오름차순이다")
    fun `동률 순서`() {
        val comments = listOf(comment(1, null), comment(2, null), comment(3, 1), comment(4, 1))

        val nodes = AdminFeedCommentTree.flatten(comments)

        assertThat(nodes.map { it.comment.id!!.value }).containsExactly(2L, 1L, 3L, 4L)
    }

    @Test
    @DisplayName("하위 댓글 수는 손자 댓글까지 센다")
    fun `하위 댓글 수`() {
        val comments = listOf(comment(1, null), comment(2, 1), comment(3, 2), comment(4, null))

        val nodes = AdminFeedCommentTree.flatten(comments).associate { it.comment.id!!.value to it.descendantCount }

        assertThat(nodes).containsExactlyInAnyOrderEntriesOf(mapOf(1L to 2, 2L to 1, 3L to 0, 4L to 0))
    }

    @Test
    @DisplayName("부모가 목록에 없는 댓글은 원댓글로 보여 준다")
    fun `부모 없는 댓글`() {
        val nodes = AdminFeedCommentTree.flatten(listOf(comment(7, 99), comment(8, 7)))

        assertThat(nodes.map { it.comment.id!!.value to it.depth }).containsExactly(7L to 0, 8L to 1)
    }

    @Test
    @DisplayName("댓글이 없으면 빈 목록이다")
    fun `빈 목록`() {
        assertThat(AdminFeedCommentTree.flatten(emptyList())).isEmpty()
    }

    private fun comment(id: Long, parentId: Long?, day: Int = 1): FeedComment {
        val createdAt = LocalDateTime.of(2026, 11, day, 0, 0)
        return FeedComment.reconstitute(id, "댓글 $id", 0, FEED_ID, parentId, null, createdAt, createdAt)
    }

    companion object {
        private const val FEED_ID = 10L
    }
}
