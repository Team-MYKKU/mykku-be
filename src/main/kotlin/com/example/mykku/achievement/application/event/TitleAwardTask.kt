package com.example.mykku.achievement.application.event

import org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler
import java.lang.reflect.Method

class TitleAwardTask(
    val event: ActivityEvent,
    private val award: () -> Unit
) : Runnable {

    override fun run() {
        try {
            award()
        } catch (uncaught: Throwable) {
            UNCAUGHT_HANDLER.handleUncaughtException(uncaught, LISTENER_METHOD, event)
        }
    }

    private companion object {
        val UNCAUGHT_HANDLER = SimpleAsyncUncaughtExceptionHandler()
        val LISTENER_METHOD: Method =
            ActivityEventListener::class.java.getMethod("handleActivityEvent", ActivityEvent::class.java)
    }
}
