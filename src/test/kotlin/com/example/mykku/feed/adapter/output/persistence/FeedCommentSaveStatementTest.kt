package com.example.mykku.feed.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.application.port.output.FeedCommentRepository
import com.example.mykku.feed.domain.entity.FeedComment
import com.example.mykku.feed.domain.vo.FeedCommentId
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.HibernateStatisticsDelta
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.Hibernate
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("피드 댓글 저장의 SQL 수 - 피드·회원은 참조로 잇고, 부모 댓글은 id로 한 번만 읽으며 부모의 피드는 읽지 않는다 (BUG-03·MAINT-38)")
class FeedCommentSaveStatementTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var feedCommentRepository: FeedCommentRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private lateinit var member: MemberJpaEntity
    private lateinit var pathFeed: FeedJpaEntity
    private lateinit var otherFeed: FeedJpaEntity

    @BeforeEach
    fun setUp() {
        member = createAndSaveMember()
        val board = createAndSaveBoard()
        pathFeed = feedJpaRepository.save(FeedJpaEntity(title = "경로", content = "내용", member = member, board = board))
        otherFeed = feedJpaRepository.save(FeedJpaEntity(title = "다른", content = "내용", member = member, board = board))
    }

    @Test
    @DisplayName("다른 피드의 댓글을 부모로 준 답글 저장은 SQL 2번(부모 댓글 조회, INSERT)이고 부모의 피드 프록시는 초기화되지 않는다")
    fun `다른 피드 댓글을 부모로 준 답글 저장은 SQL 2번이고 부모의 피드를 읽지 않는다`() {
        val parentId = saveComment(otherFeed)
        flushAndClear()

        val statements = countStatements { saveReply(parentId) }

        assertThat(statements).isEqualTo(2)
        val parent = feedCommentJpaRepository.findById(parentId).orElseThrow()
        assertThat(Hibernate.isInitialized(parent.feed)).isFalse()
    }

    @Test
    @DisplayName("같은 피드의 댓글을 부모로 준 답글 저장은 SQL 2번(부모 댓글 조회, INSERT)이다")
    fun `같은 피드 댓글을 부모로 준 답글 저장은 SQL 2번이다`() {
        val parentId = saveComment(pathFeed)
        flushAndClear()

        assertThat(countStatements { saveReply(parentId) }).isEqualTo(2)
    }

    @Test
    @DisplayName("없는 댓글 id를 부모로 준 저장은 SQL 2번(부모 댓글 조회, INSERT)이다")
    fun `없는 댓글 id를 부모로 준 저장은 SQL 2번이다`() {
        flushAndClear()

        assertThat(countStatements { saveReply(MISSING_COMMENT_ID) }).isEqualTo(2)
    }

    @Test
    @DisplayName("부모 없는 댓글 저장은 SQL 1번(INSERT)이다")
    fun `부모 없는 댓글 저장은 SQL 1번이다`() {
        flushAndClear()

        assertThat(countStatements { saveReply(null) }).isEqualTo(1)
    }

    private fun saveComment(feed: FeedJpaEntity): Long =
        feedCommentJpaRepository.save(FeedCommentJpaEntity(content = "부모 댓글", feed = feed, member = member)).id!!

    private fun saveReply(parentId: Long?) {
        val feedId = FeedId.of(pathFeed.id!!)
        val reply = FeedComment.create(
            content = "답글",
            feedId = feedId,
            memberId = member.id,
            parentCommentId = parentId?.let { FeedCommentId.of(it) }
        )
        feedCommentRepository.save(reply)
    }

    private fun countStatements(action: () -> Unit): Long =
        HibernateStatisticsDelta(entityManagerFactory).statements(action)

    companion object {
        private const val MISSING_COMMENT_ID = 999_999L
    }
}
