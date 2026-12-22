package com.example.mykku.like.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.common.domain.requirePersistedId
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.like.application.port.output.LikeFeedRepository
import com.example.mykku.like.domain.entity.LikeFeedEntity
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

@DisplayName("LikeFeedRepositoryAdapter 통합 테스트")
class LikeFeedRepositoryAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var likeFeedRepository: LikeFeedRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    private lateinit var savedMember: MemberJpaEntity
    private lateinit var savedBoard: BoardJpaEntity
    private lateinit var savedFeed: FeedJpaEntity

    @BeforeEach
    fun setUp() {
        savedMember = createAndSaveMember(memberId = "testMember1")
        savedBoard = createAndSaveBoard()
        savedFeed = feedJpaRepository.save(createFeedJpaEntity(savedBoard, savedMember))
    }

    @Nested
    @DisplayName("save 메서드")
    inner class Save {

        @Test
        @DisplayName("피드 좋아요를 저장하고 ID가 생성된다")
        fun `피드 좋아요 저장 - 정상 케이스`() {
            val likeFeed = LikeFeedEntity.create(
                memberPk = savedMember.id,
                feedId = savedFeed.id!!
            )

            val saved = likeFeedRepository.save(likeFeed)

            assertThat(saved.id).isNotNull
            assertThat(saved.memberPk).isEqualTo(savedMember.id)
            assertThat(saved.feedId).isEqualTo(savedFeed.id)
        }

        @Test
        @DisplayName("존재하지 않는 회원이 좋아요하면 예외가 발생한다")
        fun `피드 좋아요 저장 - 존재하지 않는 회원`() {
            val likeFeed = LikeFeedEntity.create(
                memberPk = 999999L,
                feedId = savedFeed.id!!
            )

            assertThatThrownBy {
                likeFeedRepository.save(likeFeed)
            }.isInstanceOf(MemberException::class.java)
                .extracting("errorCode")
                .isEqualTo(MemberErrorCode.MEMBER_NOT_FOUND)
        }
    }

    @Nested
    @DisplayName("existsByMemberIdAndFeedId 메서드")
    inner class ExistsByMemberIdAndFeedId {

        @Test
        @DisplayName("좋아요가 존재하면 true를 반환한다")
        fun `좋아요 존재 확인 - 존재함`() {
            val likeFeed = LikeFeedEntity.create(
                memberPk = savedMember.id,
                feedId = savedFeed.id!!
            )
            likeFeedRepository.save(likeFeed)

            val exists = likeFeedRepository.existsByMemberIdAndFeedId(savedMember.id, savedFeed.id!!)

            assertThat(exists).isTrue()
        }

        @Test
        @DisplayName("좋아요가 존재하지 않으면 false를 반환한다")
        fun `좋아요 존재 확인 - 존재하지 않음`() {
            val exists = likeFeedRepository.existsByMemberIdAndFeedId(savedMember.id, savedFeed.id!!)

            assertThat(exists).isFalse()
        }
    }

    @Nested
    @DisplayName("deleteByMemberIdAndFeedId 메서드")
    inner class DeleteByMemberIdAndFeedId {

        @Test
        @DisplayName("좋아요를 삭제한다")
        fun `좋아요 삭제 - 정상 케이스`() {
            val likeFeed = LikeFeedEntity.create(
                memberPk = savedMember.id,
                feedId = savedFeed.id!!
            )
            likeFeedRepository.save(likeFeed)

            likeFeedRepository.deleteByMemberIdAndFeedId(savedMember.id, savedFeed.id!!)

            val exists = likeFeedRepository.existsByMemberIdAndFeedId(savedMember.id, savedFeed.id!!)
            assertThat(exists).isFalse()
        }

        @Test
        @DisplayName("존재하지 않는 좋아요를 삭제해도 예외가 발생하지 않는다")
        fun `좋아요 삭제 - 존재하지 않는 좋아요`() {
            val member2 = createAndSaveMember(memberId = "testMember2", email = "test2@example.com", socialId = "22222")
            val otherFeed = feedJpaRepository.save(createFeedJpaEntity(savedBoard, savedMember))
            likeFeedRepository.save(LikeFeedEntity.create(member2.id, savedFeed.id!!))
            likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, otherFeed.id!!))

            assertDoesNotThrow { likeFeedRepository.deleteByMemberIdAndFeedId(savedMember.id, savedFeed.id!!) }
            flushAndClear()

            assertThat(likeFeedRepository.existsByMemberIdAndFeedId(member2.id, savedFeed.id!!)).isTrue()
            assertThat(likeFeedRepository.existsByMemberIdAndFeedId(savedMember.id, otherFeed.id!!)).isTrue()
        }
    }

    @Nested
    @DisplayName("findLikedIds 메서드")
    inner class FindLikedIds {

        @Test
        @DisplayName("조회한 회원이 좋아요한 피드 ID만 반환하고 다른 회원의 좋아요와 대상 외 피드는 빠진다")
        fun `좋아요한 피드 ID 조회 - 정상 케이스`() {
            val other = createAndSaveMember(memberId = "otherliker", email = "other@example.com", socialId = "33333")
            val feedId = requirePersistedId(savedFeed.id, "FeedJpaEntity")
            val (liked, otherOnly, outOfScope) = List(3) { saveFeedId() }
            listOf(feedId, liked, outOfScope).forEach {
                likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, it))
            }
            likeFeedRepository.save(LikeFeedEntity.create(other.id, otherOnly))

            val likedIds = likeFeedRepository.findLikedIds(savedMember.id, listOf(feedId, liked, otherOnly))

            assertThat(likedIds).containsExactlyInAnyOrder(feedId, liked)
        }

        @Test
        @DisplayName("빈 피드 ID 목록으로 조회하면 좋아요가 있어도 빈 집합을 반환한다")
        fun `좋아요한 피드 ID 조회 - 빈 목록`() {
            likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, savedFeed.id!!))

            assertThat(likeFeedRepository.findLikedIds(savedMember.id, emptyList())).isEmpty()
        }
    }

    @Nested
    @DisplayName("findIdsByFeedId·deleteAllByIdsIfPresent 메서드")
    inner class FindIdsByFeedIdAndDeleteAllByIdsIfPresent {

        @Test
        @DisplayName("피드의 좋아요 id만 읽어 그 id로 지우고 다른 피드의 좋아요는 남긴다")
        fun `피드 좋아요 전체 삭제 - 정상 케이스`() {
            val member2 = createAndSaveMember(memberId = "testMember2", email = "test2@example.com", socialId = "22222")
            val otherFeed = feedJpaRepository.save(createFeedJpaEntity(savedBoard, savedMember))
            likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, savedFeed.id!!))
            likeFeedRepository.save(LikeFeedEntity.create(member2.id, savedFeed.id!!))
            likeFeedRepository.save(LikeFeedEntity.create(member2.id, otherFeed.id!!))

            val ids = likeFeedRepository.findIdsByFeedId(savedFeed.id!!)
            likeFeedRepository.deleteAllByIdsIfPresent(ids)

            assertThat(ids).hasSize(2)
            assertThat(likeFeedRepository.countByFeedId(savedFeed.id!!)).isZero()
            assertThat(likeFeedRepository.existsByMemberIdAndFeedId(member2.id, otherFeed.id!!)).isTrue()
        }

        @Test
        @DisplayName("읽은 id 가운데 이미 지워진(다른 요청이 취소한) 좋아요가 있어도 예외 없이 남은 좋아요만 지운다 (BUG-25)")
        fun `피드 좋아요 전체 삭제 - 읽은 뒤 취소된 행`() {
            val member2 = createAndSaveMember(memberId = "testMember2", email = "test2@example.com", socialId = "22222")
            likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, savedFeed.id!!))
            likeFeedRepository.save(LikeFeedEntity.create(member2.id, savedFeed.id!!))
            val ids = likeFeedRepository.findIdsByFeedId(savedFeed.id!!)
            likeFeedRepository.deleteByMemberIdAndFeedId(member2.id, savedFeed.id!!)

            assertDoesNotThrow { likeFeedRepository.deleteAllByIdsIfPresent(ids) }
            assertThat(likeFeedRepository.countByFeedId(savedFeed.id!!)).isZero()
        }

        @Test
        @DisplayName("좋아요가 없는 피드면 빈 목록을 읽고, 빈 목록으로 지우면 아무것도 지우지 않고 예외도 없다")
        fun `피드 좋아요 전체 삭제 - 지울 행 없음`() {
            likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, savedFeed.id!!))

            val ids = likeFeedRepository.findIdsByFeedId(savedFeed.id!! + 1)

            assertThat(ids).isEmpty()
            assertDoesNotThrow { likeFeedRepository.deleteAllByIdsIfPresent(ids) }
            assertThat(likeFeedRepository.countByFeedId(savedFeed.id!!)).isEqualTo(1)
        }
    }

    @Nested
    @DisplayName("countByFeedId 메서드")
    inner class CountByFeedId {

        @Test
        @DisplayName("피드의 좋아요 개수를 정확히 반환한다")
        fun `좋아요 개수 조회 - 정상 케이스`() {
            val member2 = createAndSaveMember(
                memberId = "countMember1",
                email = "count1@example.com",
                socialId = "31111"
            )
            val member3 = createAndSaveMember(
                memberId = "countMember2",
                email = "count2@example.com",
                socialId = "32222"
            )
            likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, savedFeed.id!!))
            likeFeedRepository.save(LikeFeedEntity.create(member2.id, savedFeed.id!!))
            likeFeedRepository.save(LikeFeedEntity.create(member3.id, savedFeed.id!!))

            val count = likeFeedRepository.countByFeedId(savedFeed.id!!)

            assertThat(count).isEqualTo(3)
        }

        @Test
        @DisplayName("좋아요가 없는 피드는 0을 반환한다")
        fun `좋아요 개수 조회 - 좋아요 없음`() {
            val count = likeFeedRepository.countByFeedId(savedFeed.id!!)

            assertThat(count).isEqualTo(0)
        }

        @Test
        @DisplayName("다른 피드의 좋아요는 개수에 포함되지 않는다")
        fun `좋아요 개수 조회 - 다른 피드 좋아요 제외`() {
            val otherFeed = feedJpaRepository.save(createFeedJpaEntity(savedBoard, savedMember))
            likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, otherFeed.id!!))

            assertThat(likeFeedRepository.countByFeedId(savedFeed.id!!)).isEqualTo(0)
            assertThat(likeFeedRepository.countByFeedId(otherFeed.id!!)).isEqualTo(1)
        }
    }

    @Nested
    @DisplayName("countByTargetIdIn 메서드")
    inner class CountByTargetIdIn {

        @Test
        @DisplayName("피드별 좋아요 개수를 맵으로 반환한다")
        fun `좋아요 개수 일괄 조회 - 정상 케이스`() {
            val feed2 = feedJpaRepository.save(createFeedJpaEntity(savedBoard, savedMember))
            val feed3 = feedJpaRepository.save(createFeedJpaEntity(savedBoard, savedMember))
            val member2 = createAndSaveMember(
                memberId = "countMember3",
                email = "count3@example.com",
                socialId = "33333"
            )
            likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, savedFeed.id!!))
            likeFeedRepository.save(LikeFeedEntity.create(member2.id, savedFeed.id!!))
            likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, feed2.id!!))

            val counts = likeFeedRepository.countByTargetIdIn(listOf(savedFeed.id!!, feed2.id!!, feed3.id!!))

            assertThat(counts).containsEntry(savedFeed.id!!, 2)
            assertThat(counts).containsEntry(feed2.id!!, 1)
            assertThat(counts).doesNotContainKey(feed3.id!!)
        }

        @Test
        @DisplayName("좋아요가 없는 피드는 맵에 키가 존재하지 않는다")
        fun `좋아요 개수 일괄 조회 - 좋아요 없는 피드는 키 없음`() {
            val feedWithoutLike = feedJpaRepository.save(createFeedJpaEntity(savedBoard, savedMember))
            likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, savedFeed.id!!))

            val counts = likeFeedRepository.countByTargetIdIn(listOf(savedFeed.id!!, feedWithoutLike.id!!))

            assertThat(counts).hasSize(1)
            assertThat(counts).containsEntry(savedFeed.id!!, 1)
            assertThat(counts).doesNotContainKey(feedWithoutLike.id!!)
        }

        @Test
        @DisplayName("빈 피드 ID 목록으로 조회하면 빈 맵을 반환한다")
        fun `좋아요 개수 일괄 조회 - 빈 목록`() {
            val counts = likeFeedRepository.countByTargetIdIn(emptyList())

            assertThat(counts).isEmpty()
        }

        @Test
        @DisplayName("조회 대상에 포함되지 않은 피드의 좋아요는 맵에 포함되지 않는다")
        fun `좋아요 개수 일괄 조회 - 조회 대상 외 피드 제외`() {
            val otherFeed = feedJpaRepository.save(createFeedJpaEntity(savedBoard, savedMember))
            likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, savedFeed.id!!))
            likeFeedRepository.save(LikeFeedEntity.create(savedMember.id, otherFeed.id!!))

            val counts = likeFeedRepository.countByTargetIdIn(listOf(savedFeed.id!!))

            assertThat(counts).hasSize(1)
            assertThat(counts).containsEntry(savedFeed.id!!, 1)
            assertThat(counts).doesNotContainKey(otherFeed.id!!)
        }
    }

    private fun saveFeedId(): Long =
        requirePersistedId(feedJpaRepository.save(createFeedJpaEntity(savedBoard, savedMember)).id, "FeedJpaEntity")

    private fun createFeedJpaEntity(board: BoardJpaEntity, member: MemberJpaEntity): FeedJpaEntity {
        return FeedJpaEntity(
            title = "테스트 피드",
            content = "테스트 내용",
            board = board,
            member = member
        )
    }
}
