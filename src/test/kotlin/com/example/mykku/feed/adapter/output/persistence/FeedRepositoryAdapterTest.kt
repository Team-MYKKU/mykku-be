package com.example.mykku.feed.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.board.domain.vo.BoardId
import com.example.mykku.feed.application.port.output.FeedRepository
import com.example.mykku.feed.domain.entity.Feed
import com.example.mykku.feed.domain.vo.FeedId
import com.example.mykku.feed.exception.FeedException
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.like.domain.entity.LikeFeedEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime
@DisplayName("FeedRepositoryAdapter 통합 테스트")
class FeedRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var feedRepository: FeedRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate
    private lateinit var member: MemberJpaEntity
    private lateinit var board: BoardJpaEntity

    @BeforeEach
    fun setUp() {
        member = createAndSaveMember(memberId = "test-member", nickname = "테스트유저")
        board = createAndSaveBoard(title = "테스트 게시판")
    }

    @Nested
    @DisplayName("save 메서드")
    inner class Save {

        @Test
        @DisplayName("피드를 정상적으로 저장한다")
        fun `피드 저장 - 정상 케이스`() {
            val feed = Feed.create(
                title = "테스트 피드",
                content = "테스트 내용",
                boardId = board.id!!,
                memberPk = member.id
            )

            val savedFeed = feedRepository.save(feed, board.id!!, member.id)

            assertThat(savedFeed.id).isNotNull()
            assertThat(savedFeed.title).isEqualTo("테스트 피드")
            assertThat(savedFeed.content).isEqualTo("테스트 내용")
            assertThat(savedFeed.boardId).isEqualTo(board.id)
            assertThat(savedFeed.memberPk).isEqualTo(member.id)
        }

        @Test
        @DisplayName("피드 저장 시 likeCount와 commentCount가 0으로 초기화된다")
        fun `피드 저장 - 카운트 초기값 검증`() {
            val feed = Feed.create(
                title = "테스트 피드",
                content = "테스트 내용",
                boardId = board.id!!,
                memberPk = member.id
            )

            val savedFeed = feedRepository.save(feed, board.id!!, member.id)

            assertThat(savedFeed.likeCount).isEqualTo(0)
            assertThat(savedFeed.commentCount).isEqualTo(0)
        }
    }

    @Nested
    @DisplayName("update 메서드")
    inner class Update {

        @Test
        @DisplayName("피드를 정상적으로 수정한다")
        fun `피드 수정 - 정상 케이스`() {
            val savedFeed = saveFeed(title = "원본 제목", content = "원본 내용")

            val updatedFeed = savedFeed.update(title = "수정된 제목", content = "수정된 내용")
            val result = feedRepository.update(updatedFeed)
            flushAndClear()

            assertThat(result.title).isEqualTo("수정된 제목")
            assertThat(result.content).isEqualTo("수정된 내용")
            val storedFeed = feedRepository.findByIdOrThrow(savedFeed.id!!)
            assertThat(storedFeed.title).isEqualTo("수정된 제목")
            assertThat(storedFeed.content).isEqualTo("수정된 내용")
            assertThat(storedFeed.boardId).isEqualTo(board.id)
        }

        @Test
        @DisplayName("존재하지 않는 피드를 수정하면 예외가 발생한다")
        fun `피드 수정 - 존재하지 않는 피드`() {
            val nonExistentFeed = Feed.reconstitute(
                id = 99999L,
                title = "제목",
                content = "내용",
                likeCount = 0,
                commentCount = 0,
                boardId = board.id!!,
                memberPk = member.id,
                createdAt = java.time.LocalDateTime.now(),
                updatedAt = java.time.LocalDateTime.now()
            )

            val exception = assertThrows<FeedException> {
                feedRepository.update(nonExistentFeed)
            }

            assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_NOT_FOUND)
        }

        private fun saveFeed(title: String, content: String): Feed {
            val feed = Feed.create(
                title = title,
                content = content,
                boardId = board.id!!,
                memberPk = member.id
            )
            return feedRepository.save(feed, board.id!!, member.id)
        }
    }

    @Nested
    @DisplayName("findById 메서드")
    inner class FindById {

        @Test
        @DisplayName("ID로 피드를 조회한다")
        fun `피드 조회 - 정상 케이스`() {
            val feed = Feed.create(
                title = "테스트 피드",
                content = "테스트 내용",
                boardId = board.id!!,
                memberPk = member.id
            )
            val savedFeed = feedRepository.save(feed, board.id!!, member.id)

            val foundFeed = feedRepository.findById(savedFeed.id!!)

            assertThat(foundFeed).isNotNull()
            assertThat(foundFeed!!.id).isEqualTo(savedFeed.id)
            assertThat(foundFeed.title).isEqualTo("테스트 피드")
        }

        @Test
        @DisplayName("존재하지 않는 ID로 조회하면 null을 반환한다")
        fun `피드 조회 - 존재하지 않는 ID`() {
            val foundFeed = feedRepository.findById(FeedId.of(99999L))

            assertThat(foundFeed).isNull()
        }
    }

    @Nested
    @DisplayName("findByIdOrThrow 메서드")
    inner class FindByIdOrThrow {

        @Test
        @DisplayName("ID로 피드를 조회한다")
        fun `피드 조회 - 정상 케이스`() {
            val feed = Feed.create(
                title = "테스트 피드",
                content = "테스트 내용",
                boardId = board.id!!,
                memberPk = member.id
            )
            val savedFeed = feedRepository.save(feed, board.id!!, member.id)

            val foundFeed = feedRepository.findByIdOrThrow(savedFeed.id!!)

            assertThat(foundFeed.id).isEqualTo(savedFeed.id)
            assertThat(foundFeed.title).isEqualTo("테스트 피드")
        }

        @Test
        @DisplayName("존재하지 않는 ID로 조회하면 예외가 발생한다")
        fun `피드 조회 - 존재하지 않는 ID`() {
            val exception = assertThrows<FeedException> {
                feedRepository.findByIdOrThrow(FeedId.of(99999L))
            }

            assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_NOT_FOUND)
        }
    }

    @Nested
    @DisplayName("findByBoardId 메서드")
    inner class FindByBoardId {

        @Test
        @DisplayName("게시판 ID로 피드 목록을 조회한다")
        fun `게시판별 피드 조회 - 정상 케이스`() {
            repeat(5) { index ->
                val feed = Feed.create(
                    title = "피드 $index",
                    content = "내용 $index",
                    boardId = board.id!!,
                    memberPk = member.id
                )
                feedRepository.save(feed, board.id!!, member.id)
            }

            val pageable = PageRequest.of(0, 10)
            val result = feedRepository.findByBoardId(board.id!!, pageable)

            assertThat(result.content).hasSize(5)
            assertThat(result.totalElements).isEqualTo(5)
        }

        @Test
        @DisplayName("게시판별 피드 조회 시 생성일 기준 내림차순으로 정렬된다")
        fun `게시판별 피드 조회 - 정렬 검증`() {
            val saved = (0 until 3).map { index ->
                val feed = Feed.create(
                    title = "피드 $index",
                    content = "내용 $index",
                    boardId = board.id!!,
                    memberPk = member.id
                )
                feedRepository.save(feed, board.id!!, member.id)
            }
            flushAndClear()
            saved.forEachIndexed { index, feed ->
                jdbcTemplate.update(
                    "UPDATE feed SET created_at = ? WHERE id = ?",
                    LocalDateTime.of(2020, 1, 1, 0, 0).plusDays(index.toLong()),
                    feed.id!!.value
                )
            }
            val pageable = PageRequest.of(0, 10)
            val result = feedRepository.findByBoardId(board.id!!, pageable)

            assertThat(result.content[0].title).isEqualTo("피드 2")
            assertThat(result.content[1].title).isEqualTo("피드 1")
            assertThat(result.content[2].title).isEqualTo("피드 0")
        }

        @Test
        @DisplayName("페이지네이션이 정상적으로 동작한다")
        fun `게시판별 피드 조회 - 페이지네이션`() {
            repeat(15) { index ->
                val feed = Feed.create(
                    title = "피드 $index",
                    content = "내용 $index",
                    boardId = board.id!!,
                    memberPk = member.id
                )
                feedRepository.save(feed, board.id!!, member.id)
            }

            val firstPage = feedRepository.findByBoardId(board.id!!, PageRequest.of(0, 10))
            val secondPage = feedRepository.findByBoardId(board.id!!, PageRequest.of(1, 10))

            assertThat(firstPage.content).hasSize(10)
            assertThat(secondPage.content).hasSize(5)
            assertThat(firstPage.totalPages).isEqualTo(2)
        }

        @Test
        @DisplayName("다른 게시판의 피드는 조회되지 않는다")
        fun `게시판별 피드 조회 - 다른 게시판 피드 제외`() {
            val otherBoard = createAndSaveBoard(title = "다른 게시판")
            val feed1 = Feed.create(
                title = "피드 1",
                content = "내용 1",
                boardId = board.id!!,
                memberPk = member.id
            )
            val feed2 = Feed.create(
                title = "피드 2",
                content = "내용 2",
                boardId = otherBoard.id!!,
                memberPk = member.id
            )
            feedRepository.save(feed1, board.id!!, member.id)
            feedRepository.save(feed2, otherBoard.id!!, member.id)

            val pageable = PageRequest.of(0, 10)
            val result = feedRepository.findByBoardId(board.id!!, pageable)

            assertThat(result.content).hasSize(1)
            assertThat(result.content[0].title).isEqualTo("피드 1")
        }
    }

    @Nested
    @DisplayName("findByMemberId 메서드")
    inner class FindByMemberId {

        @Test
        @DisplayName("같은 게시판의 다른 회원 피드는 빼고 그 회원의 피드만 조회한다")
        fun `회원별 피드 조회 - 다른 회원 피드 제외`() {
            val otherMember = createOtherMember()
            val myFeedIds = listOf("내 피드 1", "내 피드 2").map { saveFeedOf(member, it).id!!.value }
            saveFeedOf(otherMember, "다른 회원 피드")
            flushAndClear()

            val result = feedRepository.findByMemberPkExcludingBoards(member.id, emptySet(), PageRequest.of(0, 10))

            assertThat(result.content.map { it.id!!.value }).containsExactlyInAnyOrderElementsOf(myFeedIds)
            assertThat(result.content.map { it.memberPk }).containsOnly(member.id)
            assertThat(result.totalElements).isEqualTo(2)
        }

        @Test
        @DisplayName("피드가 없는 회원은 다른 회원의 피드가 있어도 빈 페이지를 받는다")
        fun `회원별 피드 조회 - 피드 없는 회원은 빈 페이지`() {
            val otherMember = createOtherMember()
            saveFeedOf(otherMember, "다른 회원 피드")
            flushAndClear()

            val result = feedRepository.findByMemberPkExcludingBoards(member.id, emptySet(), PageRequest.of(0, 10))

            assertThat(result.content).isEmpty()
            assertThat(result.totalElements).isEqualTo(0)
        }

        @Test
        @DisplayName("뺄 게시판을 주면 그 게시판의 피드만 목록·개수에서 빠지고 남은 순서는 그대로다")
        fun `회원별 피드 조회 - 뺄 게시판`() {
            val hiddenBoard = createAndSaveBoard(title = "숨김 게시판")
            val first = saveFeedOf(member, "내 피드 1").id!!.value
            feedRepository.save(Feed.create("숨김 글", "내용", hiddenBoard.id!!, member.id), hiddenBoard.id!!, member.id)
            val last = saveFeedOf(member, "내 피드 2").id!!.value
            flushAndClear()

            val result = feedRepository.findByMemberPkExcludingBoards(
                member.id, setOf(BoardId(hiddenBoard.id!!)), PageRequest.of(0, 1)
            )

            assertThat(result.content.map { it.id!!.value }).containsAnyOf(first, last)
            assertThat(result.totalElements).isEqualTo(2)
        }

        private fun createOtherMember(): MemberJpaEntity {
            return createAndSaveMember(memberId = "other-member", email = "other@example.com", socialId = "67890")
        }

        private fun saveFeedOf(owner: MemberJpaEntity, title: String): Feed {
            val feed = Feed.create(title = title, content = "내용", boardId = board.id!!, memberPk = owner.id)
            return feedRepository.save(feed, board.id!!, owner.id)
        }
    }

    @Nested
    @DisplayName("findPopularFeedsByBoardId 메서드")
    inner class FindPopularFeedsByBoardId {

        @Autowired
        private lateinit var likeFeedRepository: LikeFeedRepository

        @Test
        @DisplayName("인기 피드를 좋아요 수 기준 내림차순으로 조회한다")
        fun `인기 피드 조회 - 정상 케이스`() {
            val likers = createLikers()
            val oneLike = savePopularFeed("좋아요 하나", likers.take(1))
            val threeLikes = savePopularFeed("좋아요 셋", likers)
            val twoLikes = savePopularFeed("좋아요 둘", likers.take(2))
            savePopularFeed("다른 게시판 좋아요 셋", likers, createAndSaveBoard(title = "다른 게시판"))

            val result = feedRepository.findPopularFeedsByBoardId(board.id!!, 3, 7)

            assertThat(result.map { it.id!!.value })
                .containsExactly(threeLikes.id!!.value, twoLikes.id!!.value, oneLike.id!!.value)
        }

        @Test
        @DisplayName("limit 값에 따라 결과 개수가 제한된다")
        fun `인기 피드 조회 - 개수 제한`() {
            repeat(10) { index ->
                feedRepository.save(
                    Feed.create(
                        title = "피드 $index",
                        content = "내용 $index",
                        boardId = board.id!!,
                        memberPk = member.id
                    ),
                    board.id!!,
                    member.id
                )
            }

            val result = feedRepository.findPopularFeedsByBoardId(board.id!!, 5, 7)

            assertThat(result).hasSize(5)
        }

        @Test
        @DisplayName("현재 동작: 기간은 호출 시각 기준 최근 daysAgo일이다(7일 1분 전 글은 빠지고 7일 1분 안쪽 글은 들어간다)")
        fun `인기 피드 조회 - 기간 경계`() {
            val inside = savePopularFeed("7일 안쪽", emptyList())
            val outside = savePopularFeed("7일 바깥", emptyList())
            flushAndClear()
            val now = LocalDateTime.now()
            setFeedCreatedAt(inside.id!!.value, now.minusDays(7).plusMinutes(1))
            setFeedCreatedAt(outside.id!!.value, now.minusDays(7).minusMinutes(1))
            val result = feedRepository.findPopularFeedsByBoardId(board.id!!, 5, 7)

            assertThat(result.map { it.id!!.value }).containsExactly(inside.id!!.value)
        }

        private fun setFeedCreatedAt(feedId: Long, createdAt: LocalDateTime) {
            jdbcTemplate.update("UPDATE feed SET created_at = ? WHERE id = ?", createdAt, feedId)
        }

        private fun createLikers(): List<MemberJpaEntity> = (1..3).map {
            createAndSaveMember(memberId = "liker-$it", email = "liker$it@example.com", socialId = "liker-$it")
        }

        private fun savePopularFeed(
            title: String,
            likers: List<MemberJpaEntity>,
            target: BoardJpaEntity = board
        ): Feed {
            val feed = Feed.create(title = title, content = "내용", boardId = target.id!!, memberPk = member.id)
            val saved = feedRepository.save(feed, target.id!!, member.id)
            likers.forEach {
                likeFeedRepository.save(LikeFeedEntity.create(memberPk = it.id, feedId = saved.id!!.value))
            }
            return saved
        }
    }

    @Nested
    @DisplayName("delete 메서드")
    inner class Delete {

        @Test
        @DisplayName("피드를 정상적으로 삭제한다")
        fun `피드 삭제 - 정상 케이스`() {
            val feed = Feed.create(
                title = "삭제할 피드",
                content = "삭제할 내용",
                boardId = board.id!!,
                memberPk = member.id
            )
            val savedFeed = feedRepository.save(feed, board.id!!, member.id)

            feedRepository.delete(savedFeed)

            val foundFeed = feedRepository.findById(savedFeed.id!!)
            assertThat(foundFeed).isNull()
            flushAndClear()
            assertThat(feedRepository.findById(savedFeed.id!!)).isNull()
        }

        @Test
        @DisplayName("존재하지 않는 피드를 삭제하면 예외가 발생한다")
        fun `피드 삭제 - 존재하지 않는 피드`() {
            val nonExistentFeed = Feed.reconstitute(
                id = 99999L,
                title = "제목",
                content = "내용",
                likeCount = 0,
                commentCount = 0,
                boardId = board.id!!,
                memberPk = member.id,
                createdAt = java.time.LocalDateTime.now(),
                updatedAt = java.time.LocalDateTime.now()
            )

            val exception = assertThrows<FeedException> {
                feedRepository.delete(nonExistentFeed)
            }

            assertThat(exception.errorCode).isEqualTo(FeedErrorCode.FEED_NOT_FOUND)
        }
    }
}
