package com.example.mykku.common.observation

import com.example.mykku.config.AuthObservationAsyncConfig
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.task.TaskExecutor
import org.springframework.stereotype.Component

@Component
class AuthObservationTasks(
    @Qualifier(AuthObservationAsyncConfig.EXECUTOR_BEAN_NAME) private val executor: TaskExecutor
) {

    private val log = LoggerFactory.getLogger(AuthObservationTasks::class.java)

    fun submit(task: String, work: () -> Unit) {
        try {
            executor.execute { runAbsorbing(task, work) }
        } catch (exception: Exception) {
            log.warn(SUBMIT_FAILED, task, exception.javaClass.simpleName)
        }
    }

    private fun runAbsorbing(task: String, work: () -> Unit) {
        try {
            work()
        } catch (exception: Exception) {
            log.warn(TASK_FAILED, task, exception.javaClass.simpleName)
        }
    }

    private companion object {
        const val SUBMIT_FAILED = "인증 관측 작업을 실행기에 맡기지 못해 버리고 요청은 그대로 끝냅니다: task={}, cause={}"
        const val TASK_FAILED = "인증 관측 작업이 실패해 결과 없이 끝냅니다(요청과 무관): task={}, cause={}"
    }
}
