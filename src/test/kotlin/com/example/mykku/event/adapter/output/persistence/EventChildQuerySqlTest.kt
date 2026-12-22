package com.example.mykku.event.adapter.output.persistence

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.event.adapter.output.persistence.entity.EventImageJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventParticipationJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventWinnerAnnouncementJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventWinnerJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventImageJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventParticipationJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventWinnerAnnouncementJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventWinnerJpaRepository
import com.example.mykku.event.application.dto.GetMyParticipatedEventsQuery
import com.example.mykku.event.application.port.input.GetMyParticipatedEventsUseCase
import com.example.mykku.event.application.port.output.EventImageRepository
import com.example.mykku.event.application.port.output.EventParticipationRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.application.port.output.EventWinnerAnnouncementRepository
import com.example.mykku.event.application.port.output.EventWinnerRepository
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventParticipationId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventWinnerId
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("이벤트 자식 어댑터 SQL 테스트")
class EventChildQuerySqlTest : BaseRepositoryTest() {

    @Autowired private lateinit var eventRepository: EventRepository
    @Autowired private lateinit var imageRepository: EventImageRepository
    @Autowired private lateinit var participationRepository: EventParticipationRepository
    @Autowired private lateinit var winnerRepository: EventWinnerRepository
    @Autowired private lateinit var announcementRepository: EventWinnerAnnouncementRepository
    @Autowired private lateinit var getMyParticipatedEventsUseCase: GetMyParticipatedEventsUseCase
    @Autowired private lateinit var eventJpaRepository: EventJpaRepository
    @Autowired private lateinit var imageJpaRepository: EventImageJpaRepository
    @Autowired private lateinit var participationJpaRepository: EventParticipationJpaRepository
    @Autowired private lateinit var winnerJpaRepository: EventWinnerJpaRepository
    @Autowired private lateinit var announcementJpaRepository: EventWinnerAnnouncementJpaRepository
    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var e1: EventJpaEntity
    private lateinit var e2: EventJpaEntity
    private lateinit var m1: MemberJpaEntity
    private lateinit var p1: EventParticipationJpaEntity
    private lateinit var p2: EventParticipationJpaEntity

    @BeforeEach
    fun setUp() {
        e1 = saveEvent()
        e2 = saveEvent()
        listOf(e1, e1, e2).forEachIndexed { i, e ->
            imageJpaRepository.save(EventImageJpaEntity(url = "https://example.com/$i.jpg", orderIndex = i, event = e))
        }
        announcementJpaRepository.save(
            EventWinnerAnnouncementJpaEntity(event = e1, title = "공지", content = "내용", announcedAt = ANNOUNCED_AT)
        )
        m1 = createAndSaveMember(memberId = "sqlem1", email = "sqlem1@example.com", socialId = "sqles1")
        val m2 = createAndSaveMember(memberId = "sqlem2", email = "sqlem2@example.com", socialId = "sqles2")
        p1 = participationJpaRepository.save(EventParticipationJpaEntity(memberId = m1.id, event = e1))
        p2 = participationJpaRepository.save(EventParticipationJpaEntity(memberId = m2.id, event = e1))
        val p3 = participationJpaRepository.save(EventParticipationJpaEntity(memberId = m1.id, event = e2))
        listOf(p1 to e1, p2 to e1, p3 to e2).forEach { (p, e) ->
            winnerJpaRepository.save(EventWinnerJpaEntity(event = e, participation = p))
        }
        flushAndClear()
    }

    @Test
    @DisplayName("이미지 findByEventIds는 event_image를 event_id IN으로 읽는다")
    fun `image findByEventIds`() {
        val sql = captureSql { assertThat(imageRepository.findByEventIds(ids())).hasSize(3) }

        assertThat(onlyChildSql(sql, "event_image")).containsExactly(SELECT_IMAGE + " where eije1_0.event_id in (?,?)")
    }

    @Test
    @DisplayName("이미지 findByEventIds에 빈 목록을 넘기면 빈 목록이고 SQL을 실행하지 않는다")
    fun `image findByEventIds - 빈 입력`() {
        val sql = captureSql { assertThat(imageRepository.findByEventIds(emptyList())).isEmpty() }

        assertThat(sql).isEmpty()
    }

    @Test
    @DisplayName("이미지 deleteAllByEventId는 그 이벤트 이미지를 읽은 뒤 행마다 DELETE한다")
    fun `image deleteAllByEventId`() {
        val sql = captureSql { imageRepository.deleteAllByEventId(EventId(e1.id!!)) }

        assertThat(onlyChildSql(sql, "event_image")).containsExactly(
            SELECT_IMAGE + " where eije1_0.event_id=?",
            "delete from event_image where id=?",
            "delete from event_image where id=?"
        )
        assertThat(countRows("event_image")).isEqualTo(1)
    }

    @Test
    @DisplayName(
        "내 참여 이벤트 목록은 당첨 참여·응모·출석 기록을 UNION ALL로 합쳐 이벤트별 마지막 기록 시각으로 묶고 " +
            "event를 조인해 한 문장으로 읽은 뒤, 같은 묶음으로 COUNT한다"
    )
    fun `event findParticipatedByMemberPk`() {
        val sql = captureSql {
            assertThat(eventRepository.findParticipatedByMemberPk(m1.id!!, VISIBLE, PAGE).totalElements).isEqualTo(2)
        }

        assertThat(sql).containsExactly(SELECT_MY_EVENTS, COUNT_MY_EVENTS)
    }

    @Test
    @DisplayName("참여 findAllByEventId는 event_id = 조건으로 id 오름차순으로 읽는다")
    fun `participation findAllByEventId`() {
        val sql = captureSql { assertThat(participationRepository.findAllByEventId(EventId(e1.id!!))).hasSize(2) }

        assertThat(onlyChildSql(sql, "event_participation"))
            .containsExactly(SELECT_PARTICIPATION + " where epje1_0.event_id=? order by epje1_0.id")
    }

    @Test
    @DisplayName("당첨 findByEventId는 event_winner를 event_id = 조건으로 정렬 없이 읽는다")
    fun `winner findByEventId`() {
        val sql = captureSql { assertThat(winnerRepository.findByEventId(EventId(e1.id!!))).hasSize(2) }

        assertThat(onlyChildSql(sql, "event_winner")).containsExactly(SELECT_WINNER + " where ewje1_0.event_id=?")
    }

    @Test
    @DisplayName("당첨 findById는 event_winner를 PK로 읽는다")
    fun `winner findById`() {
        val winnerId = EventWinnerId(winnerJpaRepository.findAll().first().id!!)
        flushAndClear()

        val sql = captureSql { assertThat(winnerRepository.findById(winnerId)).isNotNull() }

        assertThat(onlyChildSql(sql, "event_winner")).containsExactly(SELECT_WINNER + " where ewje1_0.id=?")
    }

    @Test
    @DisplayName("당첨 updateAcceptanceSpeech는 PK로 읽은 뒤 소감과 updated_at만 UPDATE한다")
    fun `winner updateAcceptanceSpeech`() {
        val winnerId = EventWinnerId(winnerJpaRepository.findAll().first().id!!)
        flushAndClear()

        val sql = captureSql {
            winnerRepository.updateAcceptanceSpeech(winnerId, "소감")
            flushAndClear()
        }

        assertThat(onlyChildSql(sql, "event_winner")).containsExactly(
            SELECT_WINNER + " where ewje1_0.id=?",
            "update event_winner set acceptance_speech=?,updated_at=? where id=?"
        )
    }

    @Test
    @DisplayName("참여 findById는 event_participation을 PK로 읽는다")
    fun `participation findById`() {
        val sql = captureSql { assertThat(participationRepository.findById(EventParticipationId(p1.id!!))).isNotNull() }

        assertThat(onlyChildSql(sql, "event_participation"))
            .containsExactly(SELECT_PARTICIPATION + " where epje1_0.id=?")
    }

    @Test
    @DisplayName("당첨 findByEventIdAndMemberId는 참여를 조인해 event_id·member_id로 읽는다")
    fun `winner findByEventIdAndMemberId`() {
        val sql = captureSql {
            assertThat(winnerRepository.findByEventIdAndMemberId(EventId(e1.id!!), m1.id!!)).isNotNull()
        }

        assertThat(onlyChildSql(sql, "event_winner")).containsExactly(
            SELECT_WINNER + JOIN_PARTICIPATION + " where ewje1_0.event_id=? and p1_0.member_id=?"
        )
    }

    @Test
    @DisplayName("당첨 findByMemberIdAndEventIds는 참여를 조인해 member_id와 event_id IN으로 읽는다")
    fun `winner findByMemberIdAndEventIds`() {
        val sql = captureSql { assertThat(winnerRepository.findByMemberIdAndEventIds(m1.id!!, ids())).hasSize(2) }

        assertThat(onlyChildSql(sql, "event_winner")).containsExactly(
            SELECT_WINNER + JOIN_PARTICIPATION + " where p1_0.member_id=? and ewje1_0.event_id in (?,?)"
        )
    }

    @Test
    @DisplayName("당첨 deleteAllByParticipationIds는 participation_id IN으로 읽은 뒤 행마다 DELETE한다")
    fun `winner deleteAllByParticipationIds`() {
        val sql = captureSql {
            winnerRepository.deleteAllByParticipationIds(listOf(p1.id!!, p2.id!!).map { EventParticipationId(it) })
        }

        assertThat(onlyChildSql(sql, "event_winner")).containsExactly(
            SELECT_WINNER + " where ewje1_0.participation_id in (?,?)",
            "delete from event_winner where id=?",
            "delete from event_winner where id=?"
        )
        assertThat(countRows("event_winner")).isEqualTo(1)
    }

    @Test
    @DisplayName("당첨 공지 findByEventId는 event_winner_announcement를 event_id = 조건으로 읽는다")
    fun `announcement findByEventId`() {
        val sql = captureSql { assertThat(announcementRepository.findByEventId(EventId(e1.id!!))).isNotNull() }

        assertThat(onlyChildSql(sql, "event_winner_announcement")).containsExactly(
            "select ewaje1_0.id,ewaje1_0.announced_at,ewaje1_0.content,ewaje1_0.created_at,ewaje1_0.event_id," +
                "ewaje1_0.title,ewaje1_0.updated_at from event_winner_announcement ewaje1_0 where ewaje1_0.event_id=?"
        )
    }

    @Test
    @DisplayName("내 참여 이벤트 조회는 회원을 먼저 읽고, 참여 이벤트 목록·COUNT, 당첨 순으로 읽으며 이벤트를 따로 읽지 않는다")
    fun `내 참여 이벤트 - 회원 확인 뒤 참여 이벤트와 당첨을 읽는다`() {
        val sql = captureSql {
            val result = getMyParticipatedEventsUseCase.execute(firstEventOf(m1.id!!))
            assertThat(result.totalElements).isEqualTo(2)
        }

        assertThat(sql.first()).startsWith("select ").contains(" from member mje1_0 where mje1_0.id=?")
        assertThat(sql.drop(1)).containsExactly(
            SELECT_MY_EVENTS,
            COUNT_MY_EVENTS,
            SELECT_WINNER + JOIN_PARTICIPATION + " where p1_0.member_id=? and ewje1_0.event_id in (?)"
        )
    }

    @Test
    @DisplayName("없는 회원이면 참여 목록을 읽기 전에 MB001을 던진다")
    fun `내 참여 이벤트 - 없는 회원이면 MB001이다`() {
        val sql = captureSql {
            assertThatThrownBy { getMyParticipatedEventsUseCase.execute(firstEventOf(999_999L)) }
                .isInstanceOf(MemberException::class.java)
                .extracting("errorCode")
                .isEqualTo(MemberErrorCode.MEMBER_NOT_FOUND)
        }

        assertThat(sql.map { primaryTable(it) }).containsExactly("member")
    }

    private fun saveEvent(): EventJpaEntity = eventJpaRepository.save(
        EventJpaEntity(
            title = "SQL 이벤트",
            startedAt = LocalDateTime.now().minusDays(1),
            expiredAt = LocalDateTime.now().plusDays(1),
            status = EventStatusType.ACTIVE,
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
    )

    private fun ids() = listOf(EventId(e1.id!!), EventId(e2.id!!))

    private fun firstEventOf(memberPk: Long) =
        GetMyParticipatedEventsQuery(memberPk, PageRequest.of(0, 1), ViewerScope.GENERAL)

    private fun countRows(table: String): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $table", Int::class.java)!!

    /** 모든 SQL의 주 테이블(첫 FROM, UPDATE, DELETE FROM 대상)이 그 자식 테이블이어야 한다. 부모 선조회가 없다. */
    private fun onlyChildSql(sql: List<String>, table: String): List<String> {
        assertThat(sql.map { primaryTable(it) }).containsOnly(table)
        return sql
    }

    private fun primaryTable(sql: String): String? = PRIMARY_TABLE.find(sql)?.groupValues?.get(1)

    private fun captureSql(action: () -> Unit): List<String> {
        val logger = LoggerFactory.getLogger("org.hibernate.SQL") as Logger
        val appender = ListAppender<ILoggingEvent>().apply { start() }
        val (level, additive) = logger.level to logger.isAdditive
        logger.addAppender(appender)
        logger.isAdditive = false
        logger.level = Level.DEBUG
        try {
            action()
            return synchronized(appender) { appender.list.map { WS.replace(it.formattedMessage.trim(), " ") } }
        } finally {
            logger.level = level
            logger.isAdditive = additive
            logger.detachAppender(appender)
        }
    }

    private companion object {
        val WS = Regex("\\s+")
        val PRIMARY_TABLE = Regex("^(?:select .*? from|update|delete from) (\\w+)")
        val PAGE: PageRequest = PageRequest.of(0, 1)
        val VISIBLE = ViewerScope.GENERAL.visibilities
        val ANNOUNCED_AT: LocalDate = LocalDate.of(2026, 1, 1)
        const val SELECT_IMAGE = "select eije1_0.id,eije1_0.created_at,eije1_0.event_id,eije1_0.order_index," +
            "eije1_0.updated_at,eije1_0.url from event_image eije1_0"
        const val SELECT_PARTICIPATION = "select epje1_0.id,epje1_0.created_at,epje1_0.event_id,epje1_0.member_id," +
            "epje1_0.updated_at from event_participation epje1_0"
        const val SELECT_WINNER = "select ewje1_0.id,ewje1_0.acceptance_speech,ewje1_0.created_at,ewje1_0.event_id," +
            "ewje1_0.participation_id,ewje1_0.updated_at from event_winner ewje1_0"
        const val JOIN_PARTICIPATION = " join event_participation p1_0 on p1_0.id=ewje1_0.participation_id"
        const val PARTICIPATED_EVENTS = "FROM event e JOIN ( SELECT records.event_id, " +
            "MAX(records.created_at) AS participated_at FROM ( " +
            "SELECT event_id, created_at FROM event_participation WHERE member_id = ? UNION ALL " +
            "SELECT event_id, created_at FROM event_entry WHERE member_id = ? UNION ALL " +
            "SELECT event_id, created_at FROM event_attendance WHERE member_id = ? " +
            ") records GROUP BY records.event_id ) participated ON participated.event_id = e.id " +
            "WHERE e.visibility IN (?)"
        const val SELECT_MY_EVENTS =
            "SELECT e.* $PARTICIPATED_EVENTS ORDER BY participated.participated_at DESC, e.id ASC limit ?"
        const val COUNT_MY_EVENTS = "SELECT COUNT(*) FROM ( " +
            "SELECT event_id FROM event_participation WHERE member_id = ? UNION " +
            "SELECT event_id FROM event_entry WHERE member_id = ? UNION " +
            "SELECT event_id FROM event_attendance WHERE member_id = ? ) participated " +
            "LEFT JOIN event e ON e.id = participated.event_id WHERE e.id IS NULL OR e.visibility IN (?)"
    }
}
