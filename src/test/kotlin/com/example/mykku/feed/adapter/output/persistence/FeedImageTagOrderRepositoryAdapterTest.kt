package com.example.mykku.feed.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.application.port.output.FeedImageRepository
import com.example.mykku.feed.application.port.output.FeedTagRepository
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("FeedImage·FeedTag 어댑터 조회의 피드 안 id 오름차순 통합 테스트")
class FeedImageTagOrderRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var feedImageRepository: FeedImageRepository

    @Autowired
    private lateinit var feedTagRepository: FeedTagRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private var first = FeedId.of(0)
    private var second = FeedId.of(0)

    @BeforeEach
    fun setUp() {
        val member = createAndSaveMember(memberId = "order-member", nickname = "정렬회원")
        val board = createAndSaveBoard(title = "정렬 게시판")
        first = saveFeed(member, board, "첫 피드")
        second = saveFeed(member, board, "둘째 피드")
        SAVE_ORDER.forEach { (feedIndex, id) -> insertImageAndTag(if (feedIndex == 1) first else second, id) }
    }

    @Test
    @DisplayName("findByFeedId - 저장 순서와 다른 id로 넣은 이미지는 그 피드 것만 id 오름차순으로 돌려준다")
    fun `이미지 findByFeedId - 피드 안 id 오름차순`() {
        val images = feedImageRepository.findByFeedId(first)

        assertThat(images.map { it.id!!.value }).containsExactly(*FIRST_IDS)
        assertThat(images.map { it.url }).containsExactly(*FIRST_IDS.map { urlOf(it) }.toTypedArray())
        assertThat(feedImageRepository.findByFeedId(second).map { it.id!!.value }).containsExactly(*SECOND_IDS)
    }

    @Test
    @DisplayName("findByFeedId - 저장 순서와 다른 id로 넣은 태그는 그 피드 것만 id 오름차순으로 돌려준다")
    fun `태그 findByFeedId - 피드 안 id 오름차순`() {
        val tags = feedTagRepository.findByFeedId(first)

        assertThat(tags.map { it.id!!.value }).containsExactly(*FIRST_IDS)
        assertThat(tags.map { it.title }).containsExactly(*FIRST_IDS.map { titleOf(it) }.toTypedArray())
        assertThat(feedTagRepository.findByFeedId(second).map { it.id!!.value }).containsExactly(*SECOND_IDS)
    }

    @Test
    @DisplayName("findByFeedIds - 두 피드를 함께 조회해도 피드별로 묶으면 각 피드 안에서 id 오름차순이다")
    fun `findByFeedIds - 피드별로 묶으면 피드 안 id 오름차순`() {
        val feedIds = listOf(second, first)
        val expected = mapOf(first to FIRST_IDS.toList(), second to SECOND_IDS.toList())

        val images = feedImageRepository.findByFeedIds(feedIds).groupBy({ it.feedId }, { it.id!!.value })
        val tags = feedTagRepository.findByFeedIds(feedIds).groupBy({ it.feedId }, { it.id!!.value })

        assertThat(images).isEqualTo(expected)
        assertThat(tags).isEqualTo(expected)
    }

    @Test
    @DisplayName("findByFeedIds - 여러 피드 결과는 피드 id 오름차순으로 묶여 나오고 각 피드 안은 id 오름차순이다")
    fun `findByFeedIds - 피드 id 오름차순 다음 피드 안 id 오름차순`() {
        val feedIds = listOf(second, first)
        val expected = FIRST_IDS.map { first to it } + SECOND_IDS.map { second to it }

        val images = feedImageRepository.findByFeedIds(feedIds).map { it.feedId to it.id!!.value }
        val tags = feedTagRepository.findByFeedIds(feedIds).map { it.feedId to it.id!!.value }

        assertThat(images).containsExactlyElementsOf(expected)
        assertThat(tags).containsExactlyElementsOf(expected)
    }

    private fun saveFeed(member: MemberJpaEntity, board: BoardJpaEntity, title: String): FeedId {
        val feed = feedJpaRepository.save(FeedJpaEntity(title = title, content = "내용", board = board, member = member))
        return FeedId.of(feed.id!!)
    }

    private fun insertImageAndTag(feedId: FeedId, id: Long) {
        jdbcTemplate.update(INSERT_IMAGE, id, urlOf(id), feedId.value, CREATED_AT, CREATED_AT)
        jdbcTemplate.update(INSERT_TAG, id, feedId.value, titleOf(id), CREATED_AT, CREATED_AT)
    }

    private fun urlOf(id: Long): String = "https://cdn.example.com/feed-images/$id.jpg"

    private fun titleOf(id: Long): String = "tag$id"

    private companion object {
        const val INSERT_IMAGE = "INSERT INTO feed_image (id, url, width, height, feed_id, created_at, updated_at) " +
            "VALUES (?, ?, 10, 10, ?, ?, ?)"
        const val INSERT_TAG = "INSERT INTO feed_tag (id, feed_id, title, created_at, updated_at) " +
            "VALUES (?, ?, ?, ?, ?)"
        val CREATED_AT: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        val SAVE_ORDER = listOf(1 to 340L, 2 to 220L, 1 to 110L, 2 to 450L, 1 to 230L, 2 to 105L)
        val FIRST_IDS = arrayOf(110L, 230L, 340L)
        val SECOND_IDS = arrayOf(105L, 220L, 450L)
    }
}
