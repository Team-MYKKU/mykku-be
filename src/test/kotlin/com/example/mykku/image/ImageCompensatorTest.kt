package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.config.ImageCompensationAsyncConfig
import com.example.mykku.util.LogCapture
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.springframework.core.task.SyncTaskExecutor
import org.springframework.core.task.TaskExecutor
import org.springframework.core.task.TaskRejectedException
import java.util.concurrent.CopyOnWriteArrayList

@DisplayName("ImageCompensator - 보상 삭제를 실행기에 맡기고 실패는 로그로만 남긴다 (BUG-22)")
class ImageCompensatorTest {

    private val calls = CopyOnWriteArrayList<Pair<List<String>, String>>()
    private val recordingDelete: (List<String>) -> Unit = { calls += it to Thread.currentThread().name }

    @Test
    fun `빈 값과 중복을 뺀 URL을 맡긴 순서대로 한 번에 지우고 맡겼다는 INFO를 남긴다`() {
        val infos = LogCapture(ImageCompensator::class.java).use { logs ->
            ImageCompensator(SyncTaskExecutor()).deleteLater(listOf(URL_1, " ", URL_2, URL_1), recordingDelete)
            logs.messages(Level.INFO)
        }

        assertThat(calls.map { it.first }).containsExactly(listOf(URL_1, URL_2))
        assertThat(infos).containsExactly("이번 요청이 올린 이미지 2개를 보상 삭제로 맡깁니다: urls=[$URL_1, $URL_2]")
    }

    @Test
    fun `지울 URL이 없으면 실행기에 맡기지 않는다`() {
        val executor = CountingExecutor()

        ImageCompensator(executor).deleteLater(listOf("", " "), recordingDelete)

        assertThat(executor.submitted).isZero()
        assertThat(calls).isEmpty()
    }

    @Test
    fun `실행기가 맡기기를 거절해도 예외를 밖으로 내지 않고 남는 URL과 함께 WARN을 남긴다`() {
        val rejecting = TaskExecutor { throw TaskRejectedException("거절") }

        val warnings = LogCapture(ImageCompensator::class.java).use { logs ->
            assertDoesNotThrow { ImageCompensator(rejecting).deleteLater(listOf(URL_1), recordingDelete) }
            logs.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly("이미지 1개의 보상 삭제를 맡기지 못해 남깁니다: urls=[$URL_1]")
        assertThat(calls).isEmpty()
    }

    @Test
    fun `삭제가 실패해도 예외를 밖으로 내지 않고 남는 URL과 함께 WARN을 남긴다`() {
        val warnings = LogCapture(ImageCompensator::class.java).use { logs ->
            assertDoesNotThrow {
                ImageCompensator(SyncTaskExecutor()).deleteLater(listOf(URL_1)) { error("S3 오류") }
            }
            logs.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly("이미지 1개를 보상 삭제하지 못해 남깁니다: urls=[$URL_1]")
    }

    @Test
    fun `실제 실행기에 맡기면 보상 삭제 실행기 스레드에서 지우고 shutdown은 남은 삭제를 끝낸 뒤 닫는다`() {
        val executor = ImageCompensationAsyncConfig().imageCompensationExecutor().apply { initialize() }
        val compensator = ImageCompensator(executor)

        compensator.deleteLater(listOf(URL_1)) { urls ->
            Thread.sleep(SLOW_DELETE_MILLIS).also { recordingDelete(urls) }
        }
        compensator.shutdown()

        assertThat(calls.single().second).startsWith(ImageCompensationAsyncConfig.THREAD_NAME_PREFIX)
        assertThat(executor.threadPoolExecutor.isTerminated).isTrue()
    }

    @Test
    fun `동기 실행기처럼 닫을 수 없는 실행기면 shutdown은 아무것도 하지 않는다`() {
        assertDoesNotThrow { ImageCompensator(SyncTaskExecutor()).shutdown() }
    }

    private class CountingExecutor : TaskExecutor {
        var submitted = 0

        override fun execute(task: Runnable) {
            submitted += 1
            task.run()
        }
    }

    private companion object {
        const val URL_1 = "https://cdn.test.com/feed-images/1.png"
        const val URL_2 = "https://cdn.test.com/feed-images/2.png"
        const val SLOW_DELETE_MILLIS = 300L
    }
}
