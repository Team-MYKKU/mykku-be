package com.example.mykku.like.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.dailymessage.exception.DailyMessageException
import com.example.mykku.like.application.port.output.LikeDailyMessageCommentPort
import com.example.mykku.like.domain.entity.LikeDailyMessageCommentEntity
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
import java.time.LocalDate

@DisplayName("LikeDailyMessageCommentPersistenceAdapter 통합 테스트")
class LikeDailyMessageCommentPersistenceAdapterTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var likeDailyMessageCommentPort: LikeDailyMessageCommentPort

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    private lateinit var savedMember: MemberJpaEntity
    private lateinit var savedDailyMessage: DailyMessageJpaEntity
    private lateinit var savedComment: DailyMessageCommentJpaEntity

    @BeforeEach
    fun setUp() {
        savedMember = createAndSaveMember(memberId = "testMember1")
        savedDailyMessage = dailyMessageJpaRepository.save(createDailyMessageJpaEntity())
        savedComment = dailyMessageCommentJpaRepository.save(createDailyMessageCommentJpaEntity(savedDailyMessage, savedMember))
    }

    @Nested
    @DisplayName("save 메서드")
    inner class Save {

        @Test
        @DisplayName("하루덕담 댓글 좋아요를 저장하고 ID가 생성된다")
        fun `하루덕담 댓글 좋아요 저장 - 정상 케이스`() {
            val likeComment = LikeDailyMessageCommentEntity.create(
                memberId = savedMember.id,
                dailyMessageCommentId = savedComment.id!!
            )

            val saved = likeDailyMessageCommentPort.save(likeComment)

            assertThat(saved.id).isNotNull
            assertThat(saved.memberId).isEqualTo(savedMember.id)
            assertThat(saved.dailyMessageCommentId).isEqualTo(savedComment.id)
        }

        @Test
        @DisplayName("존재하지 않는 회원이 좋아요하면 예외가 발생한다")
        fun `하루덕담 댓글 좋아요 저장 - 존재하지 않는 회원`() {
            val likeComment = LikeDailyMessageCommentEntity.create(
                memberId = 999999L,
                dailyMessageCommentId = savedComment.id!!
            )

            assertThatThrownBy {
                likeDailyMessageCommentPort.save(likeComment)
            }.isInstanceOf(MemberException::class.java)
                .extracting("errorCode")
                .isEqualTo(MemberErrorCode.MEMBER_NOT_FOUND)
        }

        @Test
        @DisplayName("존재하지 않는 댓글에 좋아요하면 예외가 발생한다")
        fun `하루덕담 댓글 좋아요 저장 - 존재하지 않는 댓글`() {
            val likeComment = LikeDailyMessageCommentEntity.create(
                memberId = savedMember.id,
                dailyMessageCommentId = 999999L
            )

            assertThatThrownBy {
                likeDailyMessageCommentPort.save(likeComment)
            }.isInstanceOf(DailyMessageException::class.java)
                .extracting("errorCode")
                .isEqualTo(DailyMessageErrorCode.DAILY_MESSAGE_COMMENT_NOT_FOUND)
        }
    }

    @Nested
    @DisplayName("existsByMemberIdAndDailyMessageCommentId 메서드")
    inner class ExistsByMemberIdAndDailyMessageCommentId {

        @Test
        @DisplayName("좋아요가 존재하면 true를 반환한다")
        fun `좋아요 존재 확인 - 존재함`() {
            val likeComment = LikeDailyMessageCommentEntity.create(
                memberId = savedMember.id,
                dailyMessageCommentId = savedComment.id!!
            )
            likeDailyMessageCommentPort.save(likeComment)

            val exists = likeDailyMessageCommentPort.existsByMemberIdAndDailyMessageCommentId(savedMember.id, savedComment.id!!)

            assertThat(exists).isTrue()
        }

        @Test
        @DisplayName("좋아요가 존재하지 않으면 false를 반환한다")
        fun `좋아요 존재 확인 - 존재하지 않음`() {
            val exists = likeDailyMessageCommentPort.existsByMemberIdAndDailyMessageCommentId(savedMember.id, savedComment.id!!)

            assertThat(exists).isFalse()
        }
    }

    @Nested
    @DisplayName("deleteByMemberIdAndDailyMessageCommentId 메서드")
    inner class DeleteByMemberIdAndDailyMessageCommentId {

        @Test
        @DisplayName("좋아요를 삭제한다")
        fun `좋아요 삭제 - 정상 케이스`() {
            val likeComment = LikeDailyMessageCommentEntity.create(
                memberId = savedMember.id,
                dailyMessageCommentId = savedComment.id!!
            )
            likeDailyMessageCommentPort.save(likeComment)

            likeDailyMessageCommentPort.deleteByMemberIdAndDailyMessageCommentId(savedMember.id, savedComment.id!!)

            val exists = likeDailyMessageCommentPort.existsByMemberIdAndDailyMessageCommentId(savedMember.id, savedComment.id!!)
            assertThat(exists).isFalse()
        }

        @Test
        @DisplayName("존재하지 않는 좋아요를 삭제해도 예외가 발생하지 않는다")
        fun `좋아요 삭제 - 존재하지 않는 좋아요`() {
            val member2 = createAndSaveMember(memberId = "testMember2", email = "test2@example.com", socialId = "22222")
            val otherComment = dailyMessageCommentJpaRepository.save(
                createDailyMessageCommentJpaEntity(savedDailyMessage, savedMember)
            )
            likeDailyMessageCommentPort.save(LikeDailyMessageCommentEntity.create(member2.id, savedComment.id!!))
            likeDailyMessageCommentPort.save(LikeDailyMessageCommentEntity.create(savedMember.id, otherComment.id!!))

            assertDoesNotThrow {
                likeDailyMessageCommentPort.deleteByMemberIdAndDailyMessageCommentId(savedMember.id, savedComment.id!!)
            }
            flushAndClear()

            assertThat(likeExists(member2.id, savedComment.id!!)).isTrue()
            assertThat(likeExists(savedMember.id, otherComment.id!!)).isTrue()
        }

        private fun likeExists(memberId: Long, commentId: Long): Boolean =
            likeDailyMessageCommentPort.existsByMemberIdAndDailyMessageCommentId(memberId, commentId)
    }

    @Nested
    @DisplayName("countByCommentIdIn 메서드")
    inner class CountByCommentIdIn {

        @Test
        @DisplayName("빈 댓글 ID 목록으로 조회하면 좋아요가 있어도 빈 맵을 반환한다")
        fun `댓글 좋아요 수 일괄 조회 - 빈 목록`() {
            like(savedMember, savedComment)

            assertThat(likeDailyMessageCommentPort.countByCommentIdIn(emptyList())).isEmpty()
        }

        @Test
        @DisplayName("여러 댓글의 좋아요 수를 댓글별로 센다")
        fun `댓글 좋아요 수 일괄 조회 - 댓글별 집계`() {
            val other = saveOtherMember("ldmc-count-a")
            val another = saveOtherMember("ldmc-count-b")
            val comment2 = saveComment()
            listOf(savedMember, other, another).forEach { like(it, savedComment) }
            like(other, comment2)

            val counts = likeDailyMessageCommentPort.countByCommentIdIn(listOf(savedComment.id!!, comment2.id!!))

            assertThat(counts).isEqualTo(mapOf(savedComment.id!! to 3, comment2.id!! to 1))
        }

        @Test
        @DisplayName("좋아요가 없는 댓글은 맵에 키가 없다")
        fun `댓글 좋아요 수 일괄 조회 - 좋아요 없는 댓글은 키 없음`() {
            val commentWithoutLike = saveComment()
            like(savedMember, savedComment)

            val counts = likeDailyMessageCommentPort.countByCommentIdIn(
                listOf(savedComment.id!!, commentWithoutLike.id!!)
            )

            assertThat(counts).isEqualTo(mapOf(savedComment.id!! to 1))
            assertThat(counts).doesNotContainKey(commentWithoutLike.id!!)
        }

        @Test
        @DisplayName("조회 대상에 없는 댓글의 좋아요는 세지 않는다")
        fun `댓글 좋아요 수 일괄 조회 - 조회 대상 외 댓글 제외`() {
            val other = saveOtherMember("ldmc-count-c")
            val outOfTarget = saveComment()
            like(savedMember, savedComment)
            like(savedMember, outOfTarget)
            like(other, outOfTarget)

            val counts = likeDailyMessageCommentPort.countByCommentIdIn(listOf(savedComment.id!!))

            assertThat(counts).isEqualTo(mapOf(savedComment.id!! to 1))
        }
    }

    @Nested
    @DisplayName("findLikedCommentIds 메서드")
    inner class FindLikedCommentIds {

        @Test
        @DisplayName("빈 댓글 ID 목록으로 조회하면 좋아요가 있어도 빈 집합을 반환한다")
        fun `좋아요한 댓글 ID 조회 - 빈 목록`() {
            like(savedMember, savedComment)

            assertThat(likeDailyMessageCommentPort.findLikedCommentIds(savedMember.id, emptyList())).isEmpty()
        }

        @Test
        @DisplayName("조회한 회원이 좋아요한 댓글 ID만 반환한다")
        fun `좋아요한 댓글 ID 조회 - 내 좋아요만`() {
            val comment2 = saveComment()
            val notLiked = saveComment()
            like(savedMember, savedComment)
            like(savedMember, comment2)
            val targetIds = listOf(savedComment.id!!, comment2.id!!, notLiked.id!!)

            val likedIds = likeDailyMessageCommentPort.findLikedCommentIds(savedMember.id, targetIds)

            assertThat(likedIds).isEqualTo(setOf(savedComment.id!!, comment2.id!!))
        }

        @Test
        @DisplayName("다른 회원의 좋아요와 조회 대상에 없는 댓글은 결과에서 빠진다")
        fun `좋아요한 댓글 ID 조회 - 다른 회원 좋아요와 대상 외 댓글 제외`() {
            val other = saveOtherMember("ldmc-liked-a")
            val likedByOther = saveComment()
            val outOfTarget = saveComment()
            like(savedMember, savedComment)
            like(other, savedComment)
            like(other, likedByOther)
            like(savedMember, outOfTarget)

            val likedIds = likeDailyMessageCommentPort.findLikedCommentIds(
                savedMember.id,
                listOf(savedComment.id!!, likedByOther.id!!)
            )

            assertThat(likedIds).isEqualTo(setOf(savedComment.id!!))
        }
    }

    private fun saveComment(): DailyMessageCommentJpaEntity =
        dailyMessageCommentJpaRepository.save(createDailyMessageCommentJpaEntity(savedDailyMessage, savedMember))

    private fun saveOtherMember(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, email = "$name@example.com", socialId = name)

    private fun like(member: MemberJpaEntity, comment: DailyMessageCommentJpaEntity) {
        likeDailyMessageCommentPort.save(LikeDailyMessageCommentEntity.create(member.id, comment.id!!))
    }

    private fun createDailyMessageJpaEntity(): DailyMessageJpaEntity {
        return DailyMessageJpaEntity(
            title = "테스트 하루덕담",
            content = "테스트 내용",
            date = LocalDate.now()
        )
    }

    private fun createDailyMessageCommentJpaEntity(
        dailyMessage: DailyMessageJpaEntity,
        member: MemberJpaEntity
    ): DailyMessageCommentJpaEntity {
        return DailyMessageCommentJpaEntity(
            content = "테스트 댓글",
            dailyMessage = dailyMessage,
            member = member
        )
    }
}
