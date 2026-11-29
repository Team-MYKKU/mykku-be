package com.example.mykku.util

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory

class LogCapture(type: Class<*>) : AutoCloseable {

    private val logger = LoggerFactory.getLogger(type) as Logger
    private val appender = ListAppender<ILoggingEvent>().apply { start() }

    init {
        logger.addAppender(appender)
    }

    fun events(level: Level): List<ILoggingEvent> {
        return synchronized(appender) { appender.list.filter { it.level == level } }
    }

    fun messages(level: Level): List<String> = events(level).map { it.formattedMessage }

    override fun close() {
        logger.detachAppender(appender)
    }
}
