package com.example.mykku.config

import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger

class TestImageCleanupTracker : BeanPostProcessor {

    private val pending = AtomicInteger()

    @Volatile
    private var decorated = false

    override fun postProcessBeforeInitialization(bean: Any, beanName: String): Any {
        if (beanName != ImageCleanupAsyncConfig.EXECUTOR_BEAN_NAME) return bean
        check(bean is ThreadPoolTaskExecutor) { "이미지 정리 실행기가 ThreadPoolTaskExecutor가 아니다: ${bean.javaClass}" }
        bean.setTaskDecorator(::tracked)
        decorated = true
        return bean
    }

    fun awaitIdle() {
        check(decorated) { "이미지 정리 실행기(${ImageCleanupAsyncConfig.EXECUTOR_BEAN_NAME})에 추적 장식을 달지 못했습니다" }
        val deadline = System.nanoTime() + TIMEOUT.toNanos()
        while (pending.get() > 0) {
            check(System.nanoTime() < deadline) {
                "이미지 정리 작업이 ${TIMEOUT.seconds}초 안에 끝나지 않았습니다: 남은 작업 ${pending.get()}개"
            }
            Thread.sleep(POLL_MILLIS)
        }
    }

    private fun tracked(task: Runnable): Runnable {
        pending.incrementAndGet()
        return Runnable {
            try {
                task.run()
            } finally {
                pending.decrementAndGet()
            }
        }
    }

    companion object {
        private val TIMEOUT: Duration = Duration.ofSeconds(30)
        private const val POLL_MILLIS = 5L
    }
}
