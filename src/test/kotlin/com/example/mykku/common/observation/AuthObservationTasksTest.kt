package com.example.mykku.common.observation

import ch.qos.logback.classic.Level
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.core.task.TaskExecutor
import org.springframework.core.task.TaskRejectedException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

@DisplayName("인증 관측 작업 제출 - 작업·제출 예외를 모두 흡수하고 WARN만 남긴다 (SEC-06·SEC-09)")
class AuthObservationTasksTest {

    @Test
    fun `맡긴 작업은 실행기에서 돈다`() {
        val ran = AtomicBoolean(false)

        AuthObservationTasks(SyncTaskExecutor()).submit(TASK) { ran.set(true) }

        assertThat(ran).isTrue()
    }

    @Test
    fun `작업 안 예외는 실행기 스레드 밖으로 내보내지 않고 작업 실패 WARN으로 작업 이름과 예외 클래스만 남긴다`() {
        val escaped = CopyOnWriteArrayList<Throwable>()
        val recordingEscapes = TaskExecutor { task -> runCatching { task.run() }.onFailure { escaped.add(it) } }

        val warnings = warningsWhileSubmitting(recordingEscapes) { error(SECRET) }

        assertThat(escaped).isEmpty()
        assertThat(warnings).singleElement().asString()
            .contains("작업이 실패", "task=$TASK", "cause=IllegalStateException")
            .doesNotContain(SECRET)
    }

    @Test
    fun `실행기가 작업을 받지 않고 예외를 던져도 호출자에게 전파하지 않고 WARN으로 남긴다`() {
        val rejecting = TaskExecutor { throw TaskRejectedException(SECRET) }

        val warnings = warningsWhileSubmitting(rejecting) { }

        assertThat(warnings).singleElement().asString()
            .contains("맡기지 못해", "task=$TASK", "cause=TaskRejectedException")
            .doesNotContain(SECRET)
    }

    private fun warningsWhileSubmitting(executor: TaskExecutor, work: () -> Unit): List<String> =
        LogCapture(AuthObservationTasks::class.java).use { logs ->
            assertDoesNotThrow { AuthObservationTasks(executor).submit(TASK, work) }
            logs.messages(Level.WARN)
        }

    private companion object {
        const val TASK = "probe-task"
        const val SECRET = "relay@example.com 482915"
    }
}
