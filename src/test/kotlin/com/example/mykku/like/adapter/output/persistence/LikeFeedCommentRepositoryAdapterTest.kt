package com.example.mykku.like.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedCommentJpaEntity
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedCommentJpaRepository
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.like.application.port.output.LikeFeedCommentRepository
import com.example.mykku.like.domain.entity.LikeFeedCommentEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("LikeFeedCommentRepositoryAdapter 통합 테스트")
class LikeFeedCommentRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var likeFeedCommentRepository: LikeFeedCommentRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var feedCommentJpaRepository: FeedCommentJpaRepository

    private lateinit var savedMember: MemberJpaEntity
    private lateinit var savedBoard: BoardJpaEntity
    private lateinit var savedFeed: FeedJpaEntity
    private lateinit var savedComment: FeedCommentJpaEntity

    @BeforeEach
    fun setUp() {
        savedMember = createAndSaveMember(memberId = "testMember1")
        savedBoard = createAndSaveBoard()
        savedFeed = feedJpaRepository.save(createFeedJpaEntity(savedBoard, savedMember))
        savedComment = feedCommentJpaRepository.save(createFeedCommentJpaEntity(savedFeed, savedMember))
    }

    @Nested
    @DisplayName("save 메서드")
    inner class Save {

        @Test
        @DisplayName("피드 댓글 좋아요를 저장하고 ID가 생성된다")
        fun `피드 댓글 좋아요 저장 - 정상 케이스`() {
            val likeComment = LikeFeedCommentEntity.create(
                memberPk = savedMember.id,
                feedCommentId = savedComment.id!!
            )

            val saved = likeFeedCommentRepository.save(likeComment)

            assertThat(saved.id).isNotNull
            assertThat(saved.memberPk).isEqualTo(savedMember.id)
            assertThat(saved.feedCommentId).isEqualTo(savedComment.id)
        }

        @Test
        @DisplayName("존재하지 않는 회원이 좋아요하면 예외가 발생한다")
        fun `피드 댓글 좋아요 저장 - 존재하지 않는 회원`() {
            val likeComment = LikeFeedCommentEntity.create(
                memberPk = 999999L,
                feedCommentId = savedComment.id!!
            )

            assertThatThrownBy {
                likeFeedCommentRepository.save(likeComment)
            }.isInstanceOf(MemberException::class.java)
                .extracting("errorCode")
                .isEqualTo(MemberErrorCode.MEMBER_NOT_FOUND)
        }
    }

    @Nested
    @DisplayName("existsByMemberIdAndFeedCommentId 메서드")
    inner class ExistsByMemberIdAndFeedCommentId {

        @Test
        @DisplayName("좋아요가 존재하면 true를 반환한다")
        fun `좋아요 존재 확인 - 존재함`() {
            val likeComment = LikeFeedCommentEntity.create(
                memberPk = savedMember.id,
                feedCommentId = savedComment.id!!
            )
            likeFeedCommentRepository.save(likeComment)

            val exists = likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(savedMember.id, savedComment.id!!)

            assertThat(exists).isTrue()
        }

        @Test
        @DisplayName("좋아요가 존재하지 않으면 false를 반환한다")
        fun `좋아요 존재 확인 - 존재하지 않음`() {
            val exists = likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(savedMember.id, savedComment.id!!)

            assertThat(exists).isFalse()
        }
    }

    @Nested
    @DisplayName("deleteByMemberIdAndFeedCommentId 메서드")
    inner class DeleteByMemberIdAndFeedCommentId {

        @Test
        @DisplayName("좋아요를 삭제한다")
        fun `좋아요 삭제 - 정상 케이스`() {
            val likeComment = LikeFeedCommentEntity.create(
                memberPk = savedMember.id,
                feedCommentId = savedComment.id!!
            )
            likeFeedCommentRepository.save(likeComment)

            likeFeedCommentRepository.deleteByMemberIdAndFeedCommentId(savedMember.id, savedComment.id!!)

            val exists = likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(savedMember.id, savedComment.id!!)
            assertThat(exists).isFalse()
        }

        @Test
        @DisplayName("존재하지 않는 좋아요를 삭제해도 예외가 발생하지 않는다")
        fun `좋아요 삭제 - 존재하지 않는 좋아요`() {
            val member2 = saveOtherMember("testMember2")
            val otherComment = saveComment()
            like(member2, savedComment)
            like(savedMember, otherComment)

            assertDoesNotThrow {
                likeFeedCommentRepository.deleteByMemberIdAndFeedCommentId(savedMember.id, savedComment.id!!)
            }
            flushAndClear()

            assertThat(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(member2.id, savedComment.id!!))
                .isTrue()
            assertThat(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(savedMember.id, otherComment.id!!))
                .isTrue()
        }
    }

    @Nested
    @DisplayName("deleteAllByFeedCommentIdIn 메서드")
    inner class DeleteAllByFeedCommentIdIn {

        @Test
        @DisplayName("여러 댓글의 좋아요를 한 번에 삭제한다")
        fun `댓글 좋아요 일괄 삭제 - 정상 케이스`() {
            val comment2 = feedCommentJpaRepository.save(createFeedCommentJpaEntity(savedFeed, savedMember))
            likeFeedCommentRepository.save(LikeFeedCommentEntity.create(savedMember.id, savedComment.id!!))
            likeFeedCommentRepository.save(LikeFeedCommentEntity.create(savedMember.id, comment2.id!!))

            likeFeedCommentRepository.deleteAllByFeedCommentIdIn(listOf(savedComment.id!!, comment2.id!!))

            assertThat(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(savedMember.id, savedComment.id!!))
                .isFalse()
            assertThat(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(savedMember.id, comment2.id!!))
                .isFalse()
        }

        @Test
        @DisplayName("빈 목록으로 삭제해도 예외가 발생하지 않는다")
        fun `댓글 좋아요 일괄 삭제 - 빈 목록`() {
            val member2 = saveOtherMember("testMember2")
            val comment2 = saveComment()
            like(savedMember, savedComment)
            like(member2, comment2)

            assertDoesNotThrow { likeFeedCommentRepository.deleteAllByFeedCommentIdIn(emptyList()) }
            flushAndClear()

            assertThat(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(savedMember.id, savedComment.id!!))
                .isTrue()
            assertThat(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(member2.id, comment2.id!!)).isTrue()
        }
    }

    @Nested
    @DisplayName("findIdsByFeedId·deleteAllByIdsIfPresent 메서드")
    inner class FindIdsByFeedIdAndDeleteAllByIdsIfPresent {

        @Test
        @DisplayName("피드의 모든 댓글(답글 포함)에 달린 좋아요 id를 id 순으로 읽고, 다른 피드 댓글의 좋아요는 읽지 않는다")
        fun `피드 댓글 좋아요 id 조회`() {
            val other = saveOtherMember("lfc-feed-a")
            val reply = feedCommentJpaRepository.save(
                FeedCommentJpaEntity(
                    content = "답글", feed = savedFeed, member = savedMember, parentComment = savedComment
                )
            )
            val otherFeed = feedJpaRepository.save(createFeedJpaEntity(savedBoard, savedMember))
            val otherFeedComment = feedCommentJpaRepository.save(createFeedCommentJpaEntity(otherFeed, savedMember))
            val likeIds = listOf(like(other, reply), like(savedMember, savedComment), like(other, savedComment))
            like(savedMember, otherFeedComment)

            assertThat(likeFeedCommentRepository.findIdsByFeedId(savedFeed.id!!)).isEqualTo(likeIds.sorted())
        }

        @Test
        @DisplayName("받은 id의 좋아요만 지우고, 빈 목록이면 아무것도 지우지 않는다")
        fun `받은 id로 지운다`() {
            val other = saveOtherMember("lfc-feed-b")
            val comment2 = saveComment()
            like(savedMember, savedComment)
            like(other, comment2)
            val target = like(other, savedComment)

            likeFeedCommentRepository.deleteAllByIdsIfPresent(listOf(target))
            likeFeedCommentRepository.deleteAllByIdsIfPresent(emptyList())
            flushAndClear()

            assertThat(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(other.id, savedComment.id!!))
                .isFalse()
            assertThat(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(savedMember.id, savedComment.id!!))
                .isTrue()
            assertThat(likeFeedCommentRepository.existsByMemberIdAndFeedCommentId(other.id, comment2.id!!)).isTrue()
        }
    }

    private fun createFeedJpaEntity(board: BoardJpaEntity, member: MemberJpaEntity): FeedJpaEntity {
        return FeedJpaEntity(
            title = "테스트 피드",
            content = "테스트 내용",
            board = board,
            member = member
        )
    }

    private fun createFeedCommentJpaEntity(feed: FeedJpaEntity, member: MemberJpaEntity): FeedCommentJpaEntity {
        return FeedCommentJpaEntity(
            content = "테스트 댓글",
            feed = feed,
            member = member
        )
    }

    @Nested
    @DisplayName("countByTargetIdIn 메서드")
    inner class CountByTargetIdIn {

        @Test
        @DisplayName("빈 댓글 ID 목록으로 조회하면 좋아요가 있어도 빈 맵을 반환한다")
        fun `댓글 좋아요 수 일괄 조회 - 빈 목록`() {
            like(savedMember, savedComment)

            assertThat(likeFeedCommentRepository.countByTargetIdIn(emptyList())).isEmpty()
        }

        @Test
        @DisplayName("여러 댓글의 좋아요 수를 댓글별로 센다")
        fun `댓글 좋아요 수 일괄 조회 - 정상 케이스`() {
            val other = saveOtherMember("lfc-count-a")
            val another = saveOtherMember("lfc-count-b")
            val comment2 = saveComment()
            like(savedMember, savedComment)
            like(other, savedComment)
            like(another, savedComment)
            like(other, comment2)

            val counts = likeFeedCommentRepository.countByTargetIdIn(listOf(savedComment.id!!, comment2.id!!))

            assertThat(counts).isEqualTo(mapOf(savedComment.id!! to 3, comment2.id!! to 1))
        }

        @Test
        @DisplayName("좋아요가 없는 댓글은 맵에 키가 없다")
        fun `댓글 좋아요 수 일괄 조회 - 좋아요 없는 댓글은 키 없음`() {
            val commentWithoutLike = saveComment()
            like(savedMember, savedComment)

            val counts = likeFeedCommentRepository.countByTargetIdIn(listOf(savedComment.id!!, commentWithoutLike.id!!))

            assertThat(counts).isEqualTo(mapOf(savedComment.id!! to 1))
            assertThat(counts).doesNotContainKey(commentWithoutLike.id!!)
        }

        @Test
        @DisplayName("조회 대상에 없는 댓글의 좋아요는 세지 않는다")
        fun `댓글 좋아요 수 일괄 조회 - 조회 대상 외 댓글 제외`() {
            val other = saveOtherMember("lfc-count-c")
            val outOfTarget = saveComment()
            like(savedMember, savedComment)
            like(savedMember, outOfTarget)
            like(other, outOfTarget)

            val counts = likeFeedCommentRepository.countByTargetIdIn(listOf(savedComment.id!!))

            assertThat(counts).isEqualTo(mapOf(savedComment.id!! to 1))
        }
    }

    @Nested
    @DisplayName("findLikedIds 메서드")
    inner class FindLikedIds {

        @Test
        @DisplayName("빈 댓글 ID 목록으로 조회하면 좋아요가 있어도 빈 집합을 반환한다")
        fun `좋아요한 댓글 ID 조회 - 빈 목록`() {
            like(savedMember, savedComment)

            assertThat(likeFeedCommentRepository.findLikedIds(savedMember.id, emptyList())).isEmpty()
        }

        @Test
        @DisplayName("조회한 회원이 좋아요한 댓글 ID만 반환한다")
        fun `좋아요한 댓글 ID 조회 - 내 좋아요만`() {
            val comment2 = saveComment()
            val notLiked = saveComment()
            like(savedMember, savedComment)
            like(savedMember, comment2)
            val targetIds = listOf(savedComment.id!!, comment2.id!!, notLiked.id!!)

            val likedIds = likeFeedCommentRepository.findLikedIds(savedMember.id, targetIds)

            assertThat(likedIds).isEqualTo(setOf(savedComment.id!!, comment2.id!!))
        }

        @Test
        @DisplayName("다른 회원의 좋아요와 조회 대상에 없는 댓글은 결과에서 빠진다")
        fun `좋아요한 댓글 ID 조회 - 다른 회원 좋아요와 대상 외 댓글 제외`() {
            val other = saveOtherMember("lfc-liked-a")
            val likedByOther = saveComment()
            val outOfTarget = saveComment()
            like(savedMember, savedComment)
            like(other, savedComment)
            like(other, likedByOther)
            like(savedMember, outOfTarget)

            val likedIds = likeFeedCommentRepository.findLikedIds(
                savedMember.id,
                listOf(savedComment.id!!, likedByOther.id!!)
            )

            assertThat(likedIds).isEqualTo(setOf(savedComment.id!!))
        }
    }

    private fun saveComment(): FeedCommentJpaEntity =
        feedCommentJpaRepository.save(createFeedCommentJpaEntity(savedFeed, savedMember))

    private fun saveOtherMember(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, email = "$name@example.com", socialId = name)

    private fun like(member: MemberJpaEntity, comment: FeedCommentJpaEntity): Long =
        likeFeedCommentRepository.save(LikeFeedCommentEntity.create(member.id, comment.id!!)).requireId().value
}
