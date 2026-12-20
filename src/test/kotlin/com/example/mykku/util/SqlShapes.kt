package com.example.mykku.util

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import org.slf4j.LoggerFactory

object SqlShapes {

    private val WHITESPACE = Regex("\\s+")
    private val IN_PARAMETERS = Regex("\\(\\s*\\?(\\s*,\\s*\\?)*\\s*\\)")
    private val TABLE_KEYWORD = Regex("\\b(from|into|update)\\s")
    private val TABLE = Regex("[a-z_]+")
    private val WRITE = Regex("^(delete|update|insert)\\b.*")

    fun capture(action: () -> Unit): List<String> {
        val logger = LoggerFactory.getLogger("org.hibernate.SQL") as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val (level, additive) = logger.level to logger.isAdditive
        logger.addAppender(appender)
        logger.isAdditive = false
        logger.level = Level.DEBUG
        try {
            action()
            return synchronized(appender) { appender.list.map { normalize(it.formattedMessage) } }
        } finally {
            logger.level = level
            logger.isAdditive = additive
            logger.detachAppender(appender)
        }
    }

    fun shapes(sqls: List<String>): List<String> = sqls.map(::shape)

    fun writes(sqls: List<String>): List<String> = sqls.filter { WRITE.matches(it) }

    private fun normalize(sql: String): String =
        sql.trim().lowercase().replace(WHITESPACE, " ").replace(IN_PARAMETERS, "(?)")

    private fun shape(sql: String): String {
        val table = TABLE.find(sql.substringAfter(TABLE_KEYWORD.find(sql)?.value ?: ""))?.value
        return "${sql.substringBefore(' ')} $table"
    }
}
