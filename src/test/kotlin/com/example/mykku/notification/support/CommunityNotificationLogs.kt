package com.example.mykku.notification.support

import ch.qos.logback.classic.Level
import com.example.mykku.notification.adapter.output.event.NotificationEventPublisherAdapter
import com.example.mykku.notification.adapter.output.push.FcmPushNotificationAdapter
import com.example.mykku.notification.adapter.output.push.NoOpPushNotificationAdapter
import com.example.mykku.notification.application.event.NotificationEventListener
import com.example.mykku.notification.application.usecase.SendNotificationUseCaseImpl
import com.example.mykku.util.LogCapture
import org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler
import org.springframework.transaction.support.TransactionSynchronizationUtils

data class CapturedNotificationLogs(
    val pushedReceiverIds: List<Long>,
    val errors: List<String>,
    val messages: List<String>
)

object CommunityNotificationLogs {

    private val LEVELS = listOf(Level.TRACE, Level.DEBUG, Level.INFO, Level.WARN, Level.ERROR)
    private val FAILURE_SOURCES = listOf(
        NotificationEventListener::class.java,
        SimpleAsyncUncaughtExceptionHandler::class.java,
        TransactionSynchronizationUtils::class.java
    )
    private val NOTIFICATION_SOURCES = listOf(
        NotificationEventPublisherAdapter::class.java,
        NotificationEventListener::class.java,
        SendNotificationUseCaseImpl::class.java,
        FcmPushNotificationAdapter::class.java,
        NoOpPushNotificationAdapter::class.java
    )

    fun during(block: () -> Unit): CapturedNotificationLogs {
        val push = LogCapture(NoOpPushNotificationAdapter::class.java)
        val failures = FAILURE_SOURCES.map(::LogCapture)
        val notifications = NOTIFICATION_SOURCES.map(::LogCapture)
        try {
            block()
            return CapturedNotificationLogs(pushedReceiverIds(push), errors(failures), messages(notifications))
        } finally {
            (failures + notifications + push).forEach(LogCapture::close)
        }
    }

    private fun pushedReceiverIds(push: LogCapture): List<Long> =
        push.events(Level.WARN).map { it.argumentArray.single() as Long }

    private fun errors(failures: List<LogCapture>): List<String> = failures.flatMap { it.messages(Level.ERROR) }

    private fun messages(captures: List<LogCapture>): List<String> =
        captures.flatMap { capture -> LEVELS.flatMap(capture::messages) }
}
