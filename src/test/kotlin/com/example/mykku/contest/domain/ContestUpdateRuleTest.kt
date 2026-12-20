package com.example.mykku.contest.domain

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.contest.domain.entity.Contest
import com.example.mykku.contest.domain.vo.ContestContent
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.contest.exception.ContestException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDateTime

@DisplayName("Contest.update 규칙 테스트")
class ContestUpdateRuleTest {

    @Nested
    @DisplayName("기간 검사")
    inner class PeriodValidation {

        @Test
        @DisplayName("시작 시각이 종료 시각보다 늦으면 CN117이고 값은 그대로다")
        fun `기간 검사 - 시작이 종료보다 늦으면 CN117`() {
            val contest = contestOf(ContestStatusType.ACTIVE)
            val inverted = contentOf(title = "새 제목", startedAt = EXPIRED_AT.plusSeconds(1))

            assertErrorCode(INVALID_PERIOD) { contest.update(inverted, NEW_THUMBNAIL, tagsChanged = false) }

            assertUnchanged(contest)
        }

        @Test
        @DisplayName("시작 시각과 종료 시각이 같으면 예외 없이 그 기간으로 바꾼다")
        fun `기간 검사 - 시작과 종료가 같으면 통과`() {
            val contest = contestOf(ContestStatusType.ACTIVE)

            assertThatCode { contest.update(contentOf(startedAt = EXPIRED_AT), null, tagsChanged = false) }
                .doesNotThrowAnyException()

            assertThat(contest.startedAt).isEqualTo(EXPIRED_AT)
            assertThat(contest.expiredAt).isEqualTo(EXPIRED_AT)
        }

        @Test
        @DisplayName("저장된 기간 안에서 새 시작이 새 종료보다 늦으면 CN117이고 값은 그대로다")
        fun `기간 검사 - 새 시작과 새 종료를 비교해 CN117`() {
            val contest = contestOf(ContestStatusType.ACTIVE)
            val inverted = contentOf("새 제목", startedAt = STARTED_AT.plusDays(2), expiredAt = STARTED_AT.plusDays(1))

            assertErrorCode(INVALID_PERIOD) { contest.update(inverted, NEW_THUMBNAIL, tagsChanged = false) }

            assertUnchanged(contest)
        }

        @Test
        @DisplayName("선정 전에는 새 시작이 저장된 종료보다 늦은 기간으로도 옮길 수 있다")
        fun `기간 검사 - 저장된 종료 뒤로 기간을 옮기면 통과`() {
            val contest = contestOf(ContestStatusType.ACTIVE)
            val later = contentOf(startedAt = EXPIRED_AT.plusDays(1), expiredAt = EXPIRED_AT.plusDays(10))

            assertThatCode { contest.update(later, null, tagsChanged = false) }.doesNotThrowAnyException()

            assertThat(contest.startedAt).isEqualTo(EXPIRED_AT.plusDays(1))
            assertThat(contest.expiredAt).isEqualTo(EXPIRED_AT.plusDays(10))
        }

        @Test
        @DisplayName("수상자를 선정한 뒤 기간을 뒤집고 태그도 바꾸면 CN116보다 CN117이 먼저 난다")
        fun `기간 검사 - 선정 후에도 CN117이 CN116보다 먼저`() {
            val contest = contestOf(ContestStatusType.WINNER_SELECTED)
            val inverted = contentOf(title = "새 제목", startedAt = EXPIRED_AT.plusDays(1))

            assertErrorCode(INVALID_PERIOD) { contest.update(inverted, NEW_THUMBNAIL, tagsChanged = true) }

            assertUnchanged(contest)
        }
    }

    @Nested
    @DisplayName("수상자 선정 뒤 기간·태그 잠금")
    inner class LockAfterWinnerSelected {

        @Test
        @DisplayName("수상자를 선정한 뒤 태그를 바꾸면 기간이 같아도 CN116이고 제목·썸네일도 그대로다")
        fun `잠금 - 태그 변경은 CN116`() {
            val contest = contestOf(ContestStatusType.WINNER_SELECTED)

            assertErrorCode(LOCKED) { contest.update(contentOf(title = "새 제목"), NEW_THUMBNAIL, tagsChanged = true) }

            assertUnchanged(contest)
        }

        @Test
        @DisplayName("수상자를 선정한 뒤 종료 시각을 1초 바꾸면 CN116이고 값은 그대로다")
        fun `잠금 - 종료 시각 1초 변경은 CN116`() {
            val contest = contestOf(ContestStatusType.WINNER_SELECTED)
            val moved = contentOf(title = "새 제목", expiredAt = EXPIRED_AT.plusSeconds(1))

            assertErrorCode(LOCKED) { contest.update(moved, NEW_THUMBNAIL, tagsChanged = false) }

            assertUnchanged(contest)
        }

        @Test
        @DisplayName("수상자를 선정한 뒤 시작 시각을 1초 바꾸면 CN116이고 값은 그대로다")
        fun `잠금 - 시작 시각 1초 변경은 CN116`() {
            val contest = contestOf(ContestStatusType.WINNER_SELECTED)
            val moved = contentOf(title = "새 제목", startedAt = STARTED_AT.minusSeconds(1))

            assertErrorCode(LOCKED) { contest.update(moved, NEW_THUMBNAIL, tagsChanged = false) }

            assertUnchanged(contest)
        }

        @Test
        @DisplayName("수상자를 선정하기 전에는 기간과 태그를 함께 바꿀 수 있다")
        fun `잠금 - 선정 전에는 잠기지 않는다`() {
            val contest = contestOf(ContestStatusType.ACTIVE)
            val moved = contentOf(startedAt = STARTED_AT.minusDays(1), expiredAt = EXPIRED_AT.plusDays(1))

            assertThatCode { contest.update(moved, null, tagsChanged = true) }.doesNotThrowAnyException()

            assertThat(contest.startedAt).isEqualTo(STARTED_AT.minusDays(1))
            assertThat(contest.expiredAt).isEqualTo(EXPIRED_AT.plusDays(1))
        }

        @Test
        @DisplayName("현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태) - 선정 뒤 초 미만만 다른 기간은 잠기지 않고 새 값을 저장한다")
        fun `현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - 잠금 - 같은 초 안의 차이는 허용`() {
            val storedStartedAt = STARTED_AT.plusNanos(123_456_000)
            val storedExpiredAt = EXPIRED_AT.plusNanos(999_999_000)
            val contest = contestOf(ContestStatusType.WINNER_SELECTED, storedStartedAt, storedExpiredAt)

            assertThatCode { contest.update(contentOf(title = "새 제목"), null, tagsChanged = false) }
                .doesNotThrowAnyException()

            assertThat(contest.title).isEqualTo("새 제목")
            assertThat(contest.startedAt).isEqualTo(STARTED_AT)
            assertThat(contest.expiredAt).isEqualTo(EXPIRED_AT)
        }

        @Test
        @DisplayName("현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태) - 초 단위로 잘라 비교해 초 경계를 넘는 1ms 차이는 CN116이다")
        fun `현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - 잠금 - 초 경계를 넘는 차이는 CN116`() {
            val storedExpiredAt = EXPIRED_AT.minusNanos(1_000_000)
            val contest = contestOf(ContestStatusType.WINNER_SELECTED, expiredAt = storedExpiredAt)

            assertErrorCode(LOCKED) { contest.update(contentOf(title = "새 제목"), null, tagsChanged = false) }

            assertUnchanged(contest, expiredAt = storedExpiredAt)
        }
    }

    @Nested
    @DisplayName("수정 결과")
    inner class Applied {

        @Test
        @DisplayName("제목·부제목·설명·기간을 새 값으로 바꾸고 null 부제목·설명은 지우며 수정 시각을 현재 시각으로 바꾼다")
        fun `수정 결과 - 내용 교체`() {
            val contest = contestOf(ContestStatusType.ACTIVE)
            val content = ContestContent("새 제목", null, null, STARTED_AT.minusDays(1), EXPIRED_AT.plusDays(1))
            val before = LocalDateTime.now()

            contest.update(content, null, tagsChanged = false)

            assertThat(contest.title).isEqualTo("새 제목")
            assertThat(contest.subTitle).isNull()
            assertThat(contest.description).isNull()
            assertThat(contest.startedAt).isEqualTo(STARTED_AT.minusDays(1))
            assertThat(contest.expiredAt).isEqualTo(EXPIRED_AT.plusDays(1))
            assertThat(contest.updatedAt).isBetween(before, LocalDateTime.now())
        }

        @Test
        @DisplayName("썸네일을 null로 주면 기존 썸네일을 그대로 두고 새 주소를 주면 바꾼다")
        fun `수정 결과 - 썸네일은 새 주소가 있을 때만 바뀐다`() {
            val contest = contestOf(ContestStatusType.ACTIVE)

            contest.update(contentOf(title = "새 제목"), null, tagsChanged = false)
            assertThat(contest.thumbnailUrl).isEqualTo(THUMBNAIL)

            contest.update(contentOf(title = "새 제목"), NEW_THUMBNAIL, tagsChanged = false)
            assertThat(contest.thumbnailUrl).isEqualTo(NEW_THUMBNAIL)
        }
    }

    private fun contestOf(
        status: ContestStatusType,
        startedAt: LocalDateTime = STARTED_AT,
        expiredAt: LocalDateTime = EXPIRED_AT
    ): Contest {
        return Contest.reconstitute(
            id = ContestId(5L),
            title = TITLE,
            subTitle = SUB_TITLE,
            description = DESCRIPTION,
            startedAt = startedAt,
            expiredAt = expiredAt,
            thumbnailUrl = THUMBNAIL,
            status = status,
            createdAt = CREATED_AT,
            updatedAt = UPDATED_AT,
            visibility = ContentVisibility.PUBLIC
        )
    }

    private fun contentOf(
        title: String = TITLE,
        startedAt: LocalDateTime = STARTED_AT,
        expiredAt: LocalDateTime = EXPIRED_AT
    ): ContestContent {
        return ContestContent(title, SUB_TITLE, DESCRIPTION, startedAt, expiredAt)
    }

    private fun assertErrorCode(expected: ContestErrorCode, block: () -> Unit) {
        val exception = assertThrows<ContestException> { block() }
        assertThat(exception.errorCode).isEqualTo(expected)
    }

    private fun assertUnchanged(contest: Contest, expiredAt: LocalDateTime = EXPIRED_AT) {
        assertThat(contest.title).isEqualTo(TITLE)
        assertThat(contest.subTitle).isEqualTo(SUB_TITLE)
        assertThat(contest.description).isEqualTo(DESCRIPTION)
        assertThat(contest.startedAt).isEqualTo(STARTED_AT)
        assertThat(contest.expiredAt).isEqualTo(expiredAt)
        assertThat(contest.thumbnailUrl).isEqualTo(THUMBNAIL)
        assertThat(contest.updatedAt).isEqualTo(UPDATED_AT)
    }

    companion object {
        private const val TITLE = "원래 제목"
        private const val SUB_TITLE = "원래 부제"
        private const val DESCRIPTION = "원래 설명"
        private const val THUMBNAIL = "https://example.com/thumbnail.jpg"
        private const val NEW_THUMBNAIL = "https://example.com/new-thumbnail.jpg"
        private val STARTED_AT = LocalDateTime.of(2026, 3, 1, 10, 0)
        private val EXPIRED_AT = LocalDateTime.of(2026, 3, 31, 18, 0)
        private val CREATED_AT = LocalDateTime.of(2026, 2, 1, 9, 0)
        private val UPDATED_AT = LocalDateTime.of(2026, 2, 2, 9, 0)
        private val LOCKED = ContestErrorCode.PERIOD_OR_TAGS_LOCKED_AFTER_WINNER_SELECTED
        private val INVALID_PERIOD = ContestErrorCode.INVALID_CONTEST_PERIOD
    }
}
