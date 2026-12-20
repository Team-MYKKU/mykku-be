package com.example.mykku.contest.adapter.output.persistence

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.application.port.output.ContestRepository
import com.example.mykku.contest.domain.vo.ContestListFilter
import com.example.mykku.contest.domain.vo.ContestSortType
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.vo.EventListFilter
import com.example.mykku.event.domain.vo.EventSortType
import com.example.mykku.event.domain.vo.EventStatusType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import java.time.LocalDateTime

@DisplayName("콘테스트·이벤트 ACTIVE 목록 POPULAR·LATEST SQL 현재 동작 테스트")
class ContestEventPopularSqlTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var contestRepository: ContestRepository

    @Autowired
    private lateinit var eventRepository: EventRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Test
    @DisplayName("현재 동작: 콘테스트 ACTIVE 목록의 POPULAR와 LATEST는 같은 SELECT·COUNT SQL을 실행한다")
    fun `contest - POPULAR와 LATEST는 같은 SQL이다`() {
        repeat(2) { createAndSaveContest(expiredAt = NOW.plusDays(1)) }
        flushAndClear()
        val popular = captureSql {
            contestRepository.findWithPagination(ContestListFilter.ACTIVE, ContestSortType.POPULAR, PAGE, NOW, GENERAL)
        }
        val latest = captureSql {
            contestRepository.findWithPagination(ContestListFilter.ACTIVE, ContestSortType.LATEST, PAGE, NOW, GENERAL)
        }

        assertThat(popular).allMatch { CONTEST_TABLE.containsMatchIn(it) }
        assertThat(popular).anyMatch { COUNT.containsMatchIn(it) }.anyMatch { !COUNT.containsMatchIn(it) }
        assertThat(popular).isEqualTo(latest)
    }

    @Test
    @DisplayName("현재 동작: 이벤트 ACTIVE 목록의 POPULAR와 LATEST는 같은 SELECT·COUNT SQL을 실행한다")
    fun `event - POPULAR와 LATEST는 같은 SQL이다`() {
        repeat(2) { saveActiveEvent() }
        flushAndClear()
        val popular = captureSql {
            eventRepository.findWithPagination(EventListFilter.ACTIVE, EventSortType.POPULAR, PAGE, NOW, GENERAL)
        }
        val latest = captureSql {
            eventRepository.findWithPagination(EventListFilter.ACTIVE, EventSortType.LATEST, PAGE, NOW, GENERAL)
        }

        assertThat(popular).allMatch { EVENT_TABLE.containsMatchIn(it) }
        assertThat(popular).anyMatch { COUNT.containsMatchIn(it) }.anyMatch { !COUNT.containsMatchIn(it) }
        assertThat(popular).isEqualTo(latest)
    }

    private fun saveActiveEvent() {
        eventJpaRepository.save(
            EventJpaEntity(
                title = "POPULAR SQL 이벤트",
                startedAt = NOW.minusDays(1),
                expiredAt = NOW.plusDays(1),
                status = EventStatusType.ACTIVE,
                thumbnailUrl = "https://example.com/thumbnail.jpg"
            )
        )
    }

    private fun captureSql(action: () -> Unit): List<String> {
        val logger = LoggerFactory.getLogger(SQL_LOGGER) as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val (level, additive) = logger.level to logger.isAdditive
        logger.addAppender(appender)
        logger.isAdditive = false
        logger.level = Level.DEBUG
        try {
            action()
            return synchronized(appender) { appender.list.map { NORMALIZE.replace(it.formattedMessage.trim(), " ") } }
        } finally {
            logger.level = level
            logger.isAdditive = additive
            logger.detachAppender(appender)
        }
    }

    private companion object {
        val GENERAL = ViewerScope.GENERAL
        const val SQL_LOGGER = "org.hibernate.SQL"
        val NORMALIZE = Regex("\\s+")
        val CONTEST_TABLE = Regex("\\bfrom contest\\b")
        val EVENT_TABLE = Regex("\\bfrom event\\b")
        val COUNT = Regex("\\bselect count\\(", RegexOption.IGNORE_CASE)
        val PAGE: PageRequest = PageRequest.of(0, 1)
        val NOW: LocalDateTime = LocalDateTime.of(2026, 1, 15, 9, 0)
    }
}
