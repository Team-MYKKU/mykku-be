package com.example.mykku.achievement.application.usecase

import ch.qos.logback.classic.Level
import com.example.mykku.achievement.application.dto.RecordedActivity
import com.example.mykku.achievement.application.dto.RetryRecordedActivitiesCommand
import com.example.mykku.achievement.application.event.RecordedActivityRetryTask
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.time.LocalDateTime
import java.util.concurrent.Executor

@DisplayName("처리하지 못한 칭호 활동 재처리 - 고른 행을 묶음 작업 하나로 칭호 실행기에 넘긴다 (BUG-05)")
class RetryRecordedActivitiesUseCaseImplTest {

    private val processor: RecordedActivityProcessor = mock()

    private val submitted = mutableListOf<Runnable>()

    private val useCase = RetryRecordedActivitiesUseCaseImpl(processor, Executor { submitted.add(it) })

    @Test
    fun `고른 행이 없으면 아무것도 넘기지 않는다`() {
        whenever(processor.retryable(CREATED_BEFORE)).thenReturn(emptyList())

        useCase.execute(RetryRecordedActivitiesCommand(CREATED_BEFORE))

        assertThat(submitted).isEmpty()
    }

    @Test
    fun `고른 행은 그 자리에서 처리하지 않고 행 목록을 든 묶음 작업 하나로 넘기며 그 작업이 id 순 처리를 부른다`() {
        whenever(processor.retryable(CREATED_BEFORE)).thenReturn(PENDING)

        useCase.execute(RetryRecordedActivitiesCommand(CREATED_BEFORE))

        verify(processor, never()).processInOrder(any(), any())
        assertThat(submitted.map { (it as RecordedActivityRetryTask).activities }).containsExactly(PENDING)
        submitted.single().run()
        verify(processor).processInOrder(PENDING, CREATED_BEFORE)
    }

    @Test
    fun `묶음 처리가 도중에 예외로 멈추면 ERROR 한 줄을 남기고 실행기 스레드로 예외를 넘기지 않는다`() {
        whenever(processor.retryable(CREATED_BEFORE)).thenReturn(PENDING)
        whenever(processor.processInOrder(PENDING, CREATED_BEFORE)).thenThrow(IllegalStateException("connection lost"))
        useCase.execute(RetryRecordedActivitiesCommand(CREATED_BEFORE))

        val errors = LogCapture(RetryRecordedActivitiesUseCaseImpl::class.java).use { logs ->
            assertDoesNotThrow { submitted.single().run() }
            logs.messages(Level.ERROR)
        }

        assertThat(errors).containsExactly(RETRY_STOPPED)
    }

    private companion object {
        val CREATED_BEFORE: LocalDateTime = LocalDateTime.of(2026, 12, 26, 9, 0)
        val PENDING = listOf(
            RecordedActivity(3L, 7L, ActivityType.FEED_UPLOAD),
            RecordedActivity(5L, 8L, ActivityType.LIKE_PRESS)
        )
        const val RETRY_STOPPED = "처리하지 못한 칭호 활동 재처리가 중간에 멈췄습니다(남은 행은 다음 주기에 다시 고릅니다): " +
            "count=2, firstOutboxId=3"
    }
}
