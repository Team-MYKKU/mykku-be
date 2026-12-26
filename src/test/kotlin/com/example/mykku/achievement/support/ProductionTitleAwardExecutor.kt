package com.example.mykku.achievement.support

import com.example.mykku.config.TitleAwardAsyncConfig
import org.springframework.boot.test.util.TestPropertyValues
import org.springframework.context.annotation.AnnotationConfigApplicationContext
import org.springframework.core.task.TaskExecutor
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.function.Supplier

class ProductionTitleAwardExecutor private constructor(
    private val context: AnnotationConfigApplicationContext
) : AutoCloseable {

    val executor: TaskExecutor = context.getBean(BEAN_NAME, TaskExecutor::class.java)

    fun block(): CountDownLatch {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        executor.execute {
            started.countDown()
            runCatching { release.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS) }
        }
        check(started.await(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS)) { "칭호 실행기 스레드가 시작하지 않았습니다" }
        return release
    }

    fun saturate(): CountDownLatch = block().also { repeat(QUEUE_CAPACITY) { executor.execute {} } }

    fun isShutdown(): Boolean = (executor as ThreadPoolTaskExecutor).threadPoolExecutor.isShutdown

    override fun close() {
        context.close()
    }

    companion object {
        const val QUEUE_CAPACITY = 500
        private const val BEAN_NAME = "titleAwardExecutor"
        private val TIMEOUT: Duration = Duration.ofSeconds(30)

        fun open(vararg properties: String): ProductionTitleAwardExecutor {
            val context = AnnotationConfigApplicationContext()
            TestPropertyValues.of(*properties).applyTo(context)
            context.registerBean("entityManagerFactory", Any::class.java, Supplier { Any() })
            context.registerBean("dataSource", Any::class.java, Supplier { Any() })
            context.register(TitleAwardAsyncConfig::class.java)
            context.refresh()
            return ProductionTitleAwardExecutor(context)
        }
    }
}
