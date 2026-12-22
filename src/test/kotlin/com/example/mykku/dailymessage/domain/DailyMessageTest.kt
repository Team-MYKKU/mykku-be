package com.example.mykku.dailymessage.domain

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.domain.entity.DailyMessage
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.dailymessage.exception.DailyMessageException
import com.example.mykku.dailymessage.policy.DailyMessageLimits
import java.time.LocalDate
import java.time.LocalDateTime
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("DailyMessage 도메인 엔티티 테스트")
class DailyMessageTest {

    @Nested
    @DisplayName("create 메서드")
    inner class Create {

        @Test
        @DisplayName("정상적으로 하루 덕담을 생성한다")
        fun `일상 메시지 생성 - 정상 케이스`() {
            val dailyMessage = DailyMessage.create(
                title = "테스트 제목",
                content = "테스트 내용",
                date = LocalDate.of(2025, 1, 26),
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(dailyMessage.id.value).isEqualTo(0L)
            assertThat(dailyMessage.title).isEqualTo("테스트 제목")
            assertThat(dailyMessage.content).isEqualTo("테스트 내용")
            assertThat(dailyMessage.date).isEqualTo(LocalDate.of(2025, 1, 26))
        }

        @Test
        @DisplayName("하루 덕담 생성시 createdAt과 updatedAt이 설정된다")
        fun `일상 메시지 생성 - 시간 설정 검증`() {
            val dailyMessage = DailyMessage.create(
                title = "테스트 제목",
                content = "테스트 내용",
                date = LocalDate.now(),
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(dailyMessage.createdAt).isNotNull()
            assertThat(dailyMessage.updatedAt).isNotNull()
            assertThat(dailyMessage.createdAt).isEqualTo(dailyMessage.updatedAt)
        }

        @Test
        @DisplayName("컨텐츠가 42자를 초과하면 예외가 발생한다")
        fun `일상 메시지 생성 - 컨텐츠 길이 초과시 예외`() {
            val longContent = "a".repeat(43)

            val exception = assertThrows<DailyMessageException> {
                DailyMessage.create(
                    title = "테스트 제목",
                    content = longContent,
                    date = LocalDate.now(),
                    visibility = ContentVisibility.PUBLIC
                )
            }

            assertThat(exception.errorCode).isEqualTo(DailyMessageErrorCode.DAILY_MESSAGE_CONTENT_TOO_LONG)
        }

        @Test
        @DisplayName("컨텐츠가 정확히 42자일 때는 생성된다")
        fun `일상 메시지 생성 - 컨텐츠 길이 경계값`() {
            val exactContent = "a".repeat(42)

            val dailyMessage = DailyMessage.create(
                title = "테스트 제목",
                content = exactContent,
                date = LocalDate.now(),
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(dailyMessage.content.length).isEqualTo(42)
        }

        @Test
        @DisplayName("빈 컨텐츠로도 생성할 수 있다")
        fun `일상 메시지 생성 - 빈 컨텐츠`() {
            val dailyMessage = DailyMessage.create(
                title = "테스트 제목",
                content = "",
                date = LocalDate.now(),
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(dailyMessage.content).isEmpty()
        }
    }

    @Nested
    @DisplayName("update 메서드")
    inner class Update {

        @Test
        @DisplayName("하루 덕담을 수정할 수 있다")
        fun `일상 메시지 수정 - 정상 케이스`() {
            val dailyMessage = createDailyMessage()

            val updatedMessage = dailyMessage.update(
                title = "새로운 제목",
                content = "새로운 내용",
                date = LocalDate.of(2025, 2, 1)
            )

            assertThat(updatedMessage.title).isEqualTo("새로운 제목")
            assertThat(updatedMessage.content).isEqualTo("새로운 내용")
            assertThat(updatedMessage.date).isEqualTo(LocalDate.of(2025, 2, 1))
        }

        @Test
        @DisplayName("수정시 updatedAt이 갱신된다")
        fun `일상 메시지 수정 - 시간 갱신 검증`() {
            val past = LocalDateTime.of(2020, 1, 1, 0, 0)
            val dailyMessage = DailyMessage.reconstitute(
                id = DailyMessageId(1L),
                title = "테스트 제목",
                content = "테스트 내용",
                date = LocalDate.of(2025, 1, 26),
                createdAt = past,
                updatedAt = past,
                visibility = ContentVisibility.PUBLIC
            )
            val before = LocalDateTime.now()

            val updatedMessage = dailyMessage.update(
                title = "새로운 제목",
                content = "새로운 내용",
                date = LocalDate.now()
            )

            assertThat(updatedMessage.updatedAt).isBetween(before, LocalDateTime.now())
            assertThat(updatedMessage.createdAt).isEqualTo(past)
        }

        @Test
        @DisplayName("수정시 id와 createdAt은 유지된다")
        fun `일상 메시지 수정 - 불변 필드 유지`() {
            val now = LocalDateTime.now()
            val dailyMessage = DailyMessage.reconstitute(
                id = DailyMessageId(1L),
                title = "원본 제목",
                content = "원본 내용",
                date = LocalDate.of(2025, 1, 1),
                createdAt = now,
                updatedAt = now,
                visibility = ContentVisibility.PUBLIC
            )

            val updatedMessage = dailyMessage.update(
                title = "새로운 제목",
                content = "새로운 내용",
                date = LocalDate.of(2025, 2, 1)
            )

            assertThat(updatedMessage.id.value).isEqualTo(1L)
            assertThat(updatedMessage.createdAt).isEqualTo(now)
        }

        @Test
        @DisplayName("수정할 내용이 42자를 초과하면 예외가 발생한다")
        fun `일상 메시지 수정 - 컨텐츠 길이 초과시 예외`() {
            val dailyMessage = createDailyMessage()
            val longContent = "a".repeat(43)

            val exception = assertThrows<DailyMessageException> {
                dailyMessage.update(
                    title = "새로운 제목",
                    content = longContent,
                    date = LocalDate.now()
                )
            }

            assertThat(exception.errorCode).isEqualTo(DailyMessageErrorCode.DAILY_MESSAGE_CONTENT_TOO_LONG)
        }

        @Test
        @DisplayName("수정할 내용이 정확히 42자일 때는 수정된다")
        fun `일상 메시지 수정 - 컨텐츠 길이 경계값`() {
            val dailyMessage = createDailyMessage()
            val exactContent = "a".repeat(42)

            val updatedMessage = dailyMessage.update(
                title = "새로운 제목",
                content = exactContent,
                date = LocalDate.now()
            )

            assertThat(updatedMessage.content.length).isEqualTo(42)
        }
    }

    @Nested
    @DisplayName("내용 길이 단위")
    inner class ContentLengthUnit {

        @Test
        @DisplayName("길이는 UTF-16 코드 유닛으로 세어 이모지 21개(42자)는 생성·수정되고 한 글자를 더한 43자는 DM101이다")
        fun `덕담 내용 길이 - UTF-16 코드 유닛으로 센다`() {
            val maxContent = EMOJI.repeat(21)
            val tooLongContent = maxContent + "a"

            assertThat(listOf(maxContent.length, tooLongContent.length)).containsExactly(42, 43)
            assertThat(createDailyMessage(maxContent).content).isEqualTo(maxContent)
            assertThat(updateWithContent(createDailyMessage(), maxContent).content).isEqualTo(maxContent)
            assertContentTooLong { createDailyMessage(tooLongContent) }
            assertContentTooLong { updateWithContent(createDailyMessage(), tooLongContent) }
        }
    }

    @Nested
    @DisplayName("reconstitute 메서드")
    inner class Reconstitute {

        @Test
        @DisplayName("저장된 데이터로 DailyMessage를 복원한다")
        fun `복원 - 정상 케이스`() {
            val now = LocalDateTime.now()
            val date = LocalDate.of(2025, 1, 26)
            val dailyMessage = DailyMessage.reconstitute(
                id = DailyMessageId(1L),
                title = "제목",
                content = "내용",
                date = date,
                createdAt = now,
                updatedAt = now,
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(dailyMessage.id.value).isEqualTo(1L)
            assertThat(dailyMessage.title).isEqualTo("제목")
            assertThat(dailyMessage.content).isEqualTo("내용")
            assertThat(dailyMessage.date).isEqualTo(date)
            assertThat(dailyMessage.createdAt).isEqualTo(now)
            assertThat(dailyMessage.updatedAt).isEqualTo(now)
        }

        @Test
        @DisplayName("복원시 검증을 수행하지 않는다")
        fun `복원 - 검증 미수행`() {
            val now = LocalDateTime.now()
            val longContent = "a".repeat(DailyMessageLimits.CONTENT_MAX_LENGTH + 100)

            val dailyMessage = DailyMessage.reconstitute(
                id = DailyMessageId(1L),
                title = "제목",
                content = longContent,
                date = LocalDate.now(),
                createdAt = now,
                updatedAt = now,
                visibility = ContentVisibility.PUBLIC
            )

            assertThat(dailyMessage.content.length).isGreaterThan(DailyMessageLimits.CONTENT_MAX_LENGTH)
        }
    }

    @Nested
    @DisplayName("공개 상태")
    inner class Visibility {

        @ParameterizedTest(name = "{0} 범위 · {1} 덕담 → {2}")
        @CsvSource(
            "GENERAL, PRIVATE, false", "GENERAL, TESTER_ONLY, false", "GENERAL, PUBLIC, true",
            "TESTER, PRIVATE, false", "TESTER, TESTER_ONLY, true", "TESTER, PUBLIC, true",
            "ADMIN, PRIVATE, true", "ADMIN, TESTER_ONLY, true", "ADMIN, PUBLIC, true"
        )
        @DisplayName("보는 범위 밖이면 없는 덕담과 같은 DAILY_MESSAGE_NOT_FOUND이고 범위 안이면 통과한다")
        fun `보는 범위별 판정`(scope: ViewerScope, visibility: ContentVisibility, visible: Boolean) {
            val result = runCatching { messageOf(visibility).requireVisibleTo(scope) }

            assertThat(result.isSuccess).isEqualTo(visible)
            if (!visible) {
                assertThat((result.exceptionOrNull() as DailyMessageException).errorCode)
                    .isEqualTo(DailyMessageErrorCode.DAILY_MESSAGE_NOT_FOUND)
            }
        }

        @Test
        @DisplayName("생성은 받은 공개 상태로 만들고, 내용 수정(update)은 공개 상태를 그대로 둔다")
        fun `생성과 수정의 공개 상태`() {
            val created = DailyMessage.create("제목", "내용", LocalDate.of(2026, 1, 1), ContentVisibility.TESTER_ONLY)
            val updated = messageOf(ContentVisibility.PRIVATE).update("새 제목", "새 내용", LocalDate.of(2026, 2, 1))

            assertThat(created.visibility).isEqualTo(ContentVisibility.TESTER_ONLY)
            assertThat(updated.visibility).isEqualTo(ContentVisibility.PRIVATE)
        }

        private fun messageOf(visibility: ContentVisibility): DailyMessage = DailyMessage.reconstitute(
            DailyMessageId(1L), "덕담", "내용", LocalDate.of(2026, 1, 1),
            LocalDateTime.of(2026, 1, 1, 9, 0), LocalDateTime.of(2026, 1, 1, 9, 0), visibility
        )
    }

    private fun createDailyMessage(content: String = "테스트 내용"): DailyMessage {
        return DailyMessage.create(
            title = "테스트 제목",
            content = content,
            date = LocalDate.of(2025, 1, 26),
            visibility = ContentVisibility.PUBLIC
        )
    }

    private fun updateWithContent(dailyMessage: DailyMessage, content: String): DailyMessage {
        return dailyMessage.update(title = "새로운 제목", content = content, date = LocalDate.of(2025, 2, 1))
    }

    private fun assertContentTooLong(action: () -> Unit) {
        val exception = assertThrows<DailyMessageException>(action)

        assertThat(exception.errorCode).isEqualTo(DailyMessageErrorCode.DAILY_MESSAGE_CONTENT_TOO_LONG)
    }

    private companion object {
        const val EMOJI = "\uD83D\uDE00"
    }
}
