package com.example.mykku.contest.domain

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.vo.ContestContent
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.contest.exception.ContestException
import com.example.mykku.contest.policy.ContestLimits
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDateTime

@DisplayName("Contest 도메인 엔티티 테스트")
class ContestTest {

    @Nested
    @DisplayName("create 메서드")
    inner class Create {

        @Test
        @DisplayName("정상적으로 콘테스트를 생성한다")
        fun `콘테스트 생성 - 정상 케이스`() {
            val startedAt = LocalDateTime.now().plusDays(1)
            val expiredAt = LocalDateTime.now().plusDays(7)

            val contest = Contest.create(
                title = "테스트 콘테스트",
                subTitle = "콘테스트 부제",
                description = "콘테스트 설명",
                startedAt = startedAt,
                expiredAt = expiredAt,
                thumbnailUrl = "https://example.com/thumbnail.jpg",
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(contest.id.value).isEqualTo(0L)
            assertThat(contest.title).isEqualTo("테스트 콘테스트")
            assertThat(contest.subTitle).isEqualTo("콘테스트 부제")
            assertThat(contest.description).isEqualTo("콘테스트 설명")
            assertThat(contest.startedAt).isEqualTo(startedAt)
            assertThat(contest.expiredAt).isEqualTo(expiredAt)
        }

        @Test
        @DisplayName("콘테스트 생성시 status가 ACTIVE이다")
        fun `콘테스트 생성 - 기본 상태 검증`() {
            val contest = createContest()

            assertThat(contest.status).isEqualTo(ContestStatusType.ACTIVE)
        }

        @Test
        @DisplayName("설명 없이 콘테스트를 생성할 수 있다")
        fun `콘테스트 생성 - 설명 없음`() {
            val contest = Contest.create(
                title = "테스트 콘테스트",
                subTitle = null,
                description = null,
                startedAt = LocalDateTime.now().plusDays(1),
                expiredAt = LocalDateTime.now().plusDays(7),
                thumbnailUrl = "https://example.com/thumbnail.jpg",
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(contest.description).isNull()
        }
    }

    @Nested
    @DisplayName("markWinnerSelected 메서드")
    inner class MarkWinnerSelected {

        @Test
        @DisplayName("ACTIVE로 생성한 콘테스트를 WINNER_SELECTED로 바꾼다")
        fun `수상자 선정 - ACTIVE에서 WINNER_SELECTED`() {
            val contest = createContest()
            assertThat(contest.status).isEqualTo(ContestStatusType.ACTIVE)

            contest.markWinnerSelected()

            assertThat(contest.status).isEqualTo(ContestStatusType.WINNER_SELECTED)
        }

        @Test
        @DisplayName("이미 WINNER_SELECTED여도 다시 불러도 WINNER_SELECTED다")
        fun `수상자 선정 - 다시 불러도 WINNER_SELECTED`() {
            val contest = createContest()
            contest.markWinnerSelected()

            contest.markWinnerSelected()

            assertThat(contest.status).isEqualTo(ContestStatusType.WINNER_SELECTED)
        }
    }

    @Nested
    @DisplayName("reconstitute 메서드")
    inner class Reconstitute {

        @Test
        @DisplayName("저장된 데이터로 Contest를 복원한다")
        fun `복원 - 정상 케이스`() {
            val now = LocalDateTime.now()
            val startedAt = now.plusDays(1)
            val expiredAt = now.plusDays(7)

            val contest = Contest.reconstitute(
                id = ContestId(1L),
                title = "복원된 콘테스트",
                subTitle = null,
                description = "설명",
                startedAt = startedAt,
                expiredAt = expiredAt,
                thumbnailUrl = "https://example.com/thumbnail.jpg",
                status = ContestStatusType.WINNER_SELECTED,
                createdAt = now,
                updatedAt = now, visibility = ContentVisibility.PUBLIC
            )

            assertThat(contest.id.value).isEqualTo(1L)
            assertThat(contest.title).isEqualTo("복원된 콘테스트")
            assertThat(contest.status).isEqualTo(ContestStatusType.WINNER_SELECTED)
        }

        @Test
        @DisplayName("다양한 상태로 복원할 수 있다")
        fun `복원 - 다양한 상태`() {
            val now = LocalDateTime.now()

            val activeContest = Contest.reconstitute(
                id = ContestId(1L),
                title = "활성 콘테스트",
                subTitle = null,
                description = null,
                startedAt = now,
                expiredAt = now.plusDays(7),
                thumbnailUrl = "https://example.com/thumbnail.jpg",
                status = ContestStatusType.ACTIVE,
                createdAt = now,
                updatedAt = now, visibility = ContentVisibility.PUBLIC
            )

            val winnerSelectedContest = Contest.reconstitute(
                id = ContestId(2L),
                title = "수상자 선정 완료 콘테스트",
                subTitle = null,
                description = null,
                startedAt = now,
                expiredAt = now.plusDays(7),
                thumbnailUrl = "https://example.com/thumbnail.jpg",
                status = ContestStatusType.WINNER_SELECTED,
                createdAt = now,
                updatedAt = now, visibility = ContentVisibility.PUBLIC
            )

            assertThat(activeContest.status).isEqualTo(ContestStatusType.ACTIVE)
            assertThat(winnerSelectedContest.status).isEqualTo(ContestStatusType.WINNER_SELECTED)
        }
    }

    @Nested
    @DisplayName("update 메서드")
    inner class Update {

        @Test
        @DisplayName("부제목을 수정한다")
        fun `콘테스트 수정 - 부제목 변경`() {
            val contest = createContest()

            contest.update(contentOf(contest, "새 부제"), null, false)

            assertThat(contest.subTitle).isEqualTo("새 부제")
        }

        @Test
        @DisplayName("수상자 선정 후에도 부제목은 수정할 수 있다")
        fun `콘테스트 수정 - 수상자 선정 후 부제목 변경`() {
            val contest = createContest()
            contest.markWinnerSelected()

            contest.update(contentOf(contest, "선정 후 부제"), null, false)

            assertThat(contest.subTitle).isEqualTo("선정 후 부제")
        }

        private fun contentOf(contest: Contest, subTitle: String?): ContestContent {
            return ContestContent(
                title = contest.title,
                subTitle = subTitle,
                description = contest.description,
                startedAt = contest.startedAt,
                expiredAt = contest.expiredAt
            )
        }
    }

    @Nested
    @DisplayName("상수 검증")
    inner class Constants {

        @Test
        @DisplayName("IMAGE_MAX_COUNT가 10이다")
        fun `상수 검증 - IMAGE_MAX_COUNT`() {
            assertThat(ContestLimits.IMAGE_MAX_COUNT).isEqualTo(10)
        }

        @Test
        @DisplayName("TAG_MAX_COUNT가 7이다")
        fun `상수 검증 - TAG_MAX_COUNT`() {
            assertThat(ContestLimits.TAG_MAX_COUNT).isEqualTo(7)
        }
    }

    @Nested
    @DisplayName("상태 계산")
    inner class ResolveStatus {

        @Test
        @DisplayName("만료 시각이 남아있으면 ACTIVE다")
        fun `상태 계산 - 진행 중`() {
            val now = LocalDateTime.now()
            val contest = createContest(expiredAt = now.plusDays(1))

            assertThat(contest.resolveStatus(now)).isEqualTo(ContestStatusType.ACTIVE)
        }

        @Test
        @DisplayName("만료 시각과 같은 시각이면 EXPIRED다")
        fun `상태 계산 - 만료 경계`() {
            val now = LocalDateTime.now()
            val contest = createContest(expiredAt = now)

            assertThat(contest.resolveStatus(now)).isEqualTo(ContestStatusType.EXPIRED)
        }

        @Test
        @DisplayName("만료 시각이 지나면 EXPIRED다")
        fun `상태 계산 - 만료`() {
            val now = LocalDateTime.now()
            val contest = createContest(expiredAt = now.minusDays(1))

            assertThat(contest.resolveStatus(now)).isEqualTo(ContestStatusType.EXPIRED)
        }

        @Test
        @DisplayName("수상자가 선정되면 만료 여부와 무관하게 WINNER_SELECTED를 유지한다")
        fun `상태 계산 - 수상자 선정 완료`() {
            val now = LocalDateTime.now()
            val contest = createContest(expiredAt = now.minusDays(1))
            contest.markWinnerSelected()

            assertThat(contest.resolveStatus(now)).isEqualTo(ContestStatusType.WINNER_SELECTED)
        }
    }

    @Nested
    @DisplayName("종료 판정(isExpired·requireExpired)")
    inner class Expiry {

        private val expiredAt = LocalDateTime.of(2026, 12, 7, 18, 0)

        @Test
        @DisplayName("종료 시각 1ns 전이면 종료가 아니고 requireExpired는 CN110이다")
        fun `종료 판정 - 1ns 전`() {
            val contest = createContest(expiredAt = expiredAt)
            val now = expiredAt.minusNanos(1)

            assertThat(contest.isExpired(now)).isFalse()
            val exception = assertThrows<ContestException> { contest.requireExpired(now) }
            assertThat(exception.errorCode).isEqualTo(ContestErrorCode.CONTEST_NOT_EXPIRED)
        }

        @Test
        @DisplayName("종료 시각과 같으면 종료이고 requireExpired는 통과한다")
        fun `종료 판정 - 같은 순간`() {
            val contest = createContest(expiredAt = expiredAt)

            assertThat(contest.isExpired(expiredAt)).isTrue()
            assertThatCode { contest.requireExpired(expiredAt) }.doesNotThrowAnyException()
        }

        @Test
        @DisplayName("저장 status가 WINNER_SELECTED여도 종료 판정은 종료 시각만 본다(재선정 허용)")
        fun `종료 판정 - status와 무관`() {
            val contest = createContest(expiredAt = expiredAt)
            contest.markWinnerSelected()

            assertThat(contest.isExpired(expiredAt.minusNanos(1))).isFalse()
            assertThat(contest.isExpired(expiredAt)).isTrue()
        }
    }

    private fun createContest(): Contest {
        return Contest.create(
            title = "테스트 콘테스트",
            subTitle = null,
            description = "콘테스트 설명",
            startedAt = LocalDateTime.now().plusDays(1),
            expiredAt = LocalDateTime.now().plusDays(7),
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            visibility = ContentVisibility.PUBLIC
        )
    }

    private fun createContest(expiredAt: LocalDateTime): Contest {
        return Contest.create(
            title = "테스트 콘테스트",
            subTitle = null,
            description = "콘테스트 설명",
            startedAt = LocalDateTime.now().minusDays(1),
            expiredAt = expiredAt,
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            visibility = ContentVisibility.PUBLIC
        )
    }
}
