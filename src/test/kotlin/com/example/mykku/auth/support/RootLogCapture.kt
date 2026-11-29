package com.example.mykku.auth.support

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.spi.IThrowableProxy
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory

class RootLogCapture : AutoCloseable {

    private val root = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger
    private val appender = ListAppender<ILoggingEvent>().apply { start() }

    init {
        root.addAppender(appender)
    }

    fun lines(): List<String> = synchronized(appender) { appender.list.map { render(it) } }

    fun warnings(loggerType: Class<*>): List<String> = synchronized(appender) {
        appender.list.filter { it.loggerName == loggerType.name && it.level == Level.WARN }.map { it.formattedMessage }
    }

    override fun close() {
        root.detachAppender(appender)
    }

    private fun render(event: ILoggingEvent): String =
        listOf(event.formattedMessage).plus(throwableMessages(event.throwableProxy)).joinToString(" | ")

    private fun throwableMessages(proxy: IThrowableProxy?): List<String> =
        generateSequence(proxy) { it.cause }.map { "${it.className}: ${it.message}" }.toList()
}
