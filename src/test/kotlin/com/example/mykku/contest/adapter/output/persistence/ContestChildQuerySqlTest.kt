package com.example.mykku.contest.adapter.output.persistence

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.example.mykku.BaseRepositoryTest
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.contest.adapter.output.persistence.entity.ContestImageJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestTagJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestImageJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestTagJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestWinnerJpaRepository
import com.example.mykku.contest.application.dto.UpdateAcceptanceSpeechCommand
import com.example.mykku.contest.application.port.input.UpdateAcceptanceSpeechUseCase
import com.example.mykku.contest.application.port.output.ContestImageRepository
import com.example.mykku.contest.application.port.output.ContestParticipationRepository
import com.example.mykku.contest.application.port.output.ContestTagRepository
import com.example.mykku.contest.application.port.output.ContestWinnerRepository
import com.example.mykku.contest.domain.vo.ContestId
import com.example.mykku.contest.domain.vo.ContestParticipationId
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.domain.PageRequest
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("콘테스트 자식 어댑터 SQL 테스트")
class ContestChildQuerySqlTest : BaseRepositoryTest() {

    @Autowired private lateinit var imageRepository: ContestImageRepository
    @Autowired private lateinit var tagRepository: ContestTagRepository
    @Autowired private lateinit var participationRepository: ContestParticipationRepository
    @Autowired private lateinit var winnerRepository: ContestWinnerRepository
    @Autowired private lateinit var updateAcceptanceSpeechUseCase: UpdateAcceptanceSpeechUseCase
    @Autowired private lateinit var imageJpaRepository: ContestImageJpaRepository
    @Autowired private lateinit var tagJpaRepository: ContestTagJpaRepository
    @Autowired private lateinit var participationJpaRepository: ContestParticipationJpaRepository
    @Autowired private lateinit var winnerJpaRepository: ContestWinnerJpaRepository
    @Autowired private lateinit var feedJpaRepository: FeedJpaRepository
    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var c1: ContestJpaEntity
    private lateinit var c2: ContestJpaEntity
    private lateinit var m1: MemberJpaEntity
    private lateinit var p1: ContestParticipationJpaEntity
    private lateinit var p2: ContestParticipationJpaEntity
    private lateinit var w1: ContestWinnerJpaEntity

    @BeforeEach
    fun setUp() {
        c1 = createAndSaveContest(title = "c1")
        c2 = createAndSaveContest(title = "c2")
        listOf(c1, c1, c2).forEachIndexed { i, c ->
            val url = "https://example.com/$i.jpg"
            imageJpaRepository.save(ContestImageJpaEntity(url = url, orderIndex = i, contest = c))
            tagJpaRepository.save(ContestTagJpaEntity(title = "태그$i", contest = c))
        }
        m1 = createAndSaveMember(memberId = "sqlm1", email = "sqlm1@example.com", socialId = "sqls1")
        val m2 = createAndSaveMember(memberId = "sqlm2", email = "sqlm2@example.com", socialId = "sqls2")
        p1 = participate(c1, m1)
        p2 = participate(c1, m2)
        val p3 = participate(c2, m1)
        w1 = winnerJpaRepository.save(ContestWinnerJpaEntity(winnerRank = 1, contest = c1, participation = p1))
        winnerJpaRepository.save(ContestWinnerJpaEntity(winnerRank = 2, contest = c1, participation = p2))
        winnerJpaRepository.save(ContestWinnerJpaEntity(winnerRank = 1, contest = c2, participation = p3))
        flushAndClear()
    }

    @Test
    @DisplayName("이미지 findByContestIds는 contest_image를 contest_id IN으로 한 번 읽는다")
    fun `image findByContestIds`() {
        val sql = captureSql { assertThat(imageRepository.findByContestIds(ids())).hasSize(3) }

        assertThat(onlyChildSql(sql, "contest_image"))
            .containsExactly(SELECT_IMAGE + " where cije1_0.contest_id in (?,?)")
    }

    @Test
    @DisplayName("태그 findByContestIds는 contest_tag를 contest_id IN으로 한 번 읽는다")
    fun `tag findByContestIds`() {
        val sql = captureSql { assertThat(tagRepository.findByContestIds(ids())).hasSize(3) }

        assertThat(onlyChildSql(sql, "contest_tag")).containsExactly(SELECT_TAG + " where ctje1_0.contest_id in (?,?)")
    }

    @Test
    @DisplayName("이미지 deleteAllByContestId는 그 콘테스트 이미지를 읽은 뒤 행마다 DELETE한다")
    fun `image deleteAllByContestId`() {
        val sql = captureSql { imageRepository.deleteAllByContestId(ContestId(c1.id!!)) }

        assertThat(onlyChildSql(sql, "contest_image")).containsExactly(
            SELECT_IMAGE + " where cije1_0.contest_id=?",
            "delete from contest_image where id=?",
            "delete from contest_image where id=?"
        )
        assertThat(countRows("contest_image")).isEqualTo(1)
    }

    @Test
    @DisplayName("태그 deleteAllByContestId는 그 콘테스트 태그를 읽은 뒤 행마다 DELETE한다")
    fun `tag deleteAllByContestId`() {
        val sql = captureSql { tagRepository.deleteAllByContestId(ContestId(c1.id!!)) }

        assertThat(onlyChildSql(sql, "contest_tag")).containsExactly(
            SELECT_TAG + " where ctje1_0.contest_id=?",
            "delete from contest_tag where id=?",
            "delete from contest_tag where id=?"
        )
        assertThat(countRows("contest_tag")).isEqualTo(1)
    }

    @Test
    @DisplayName("참여 findByContestId(페이지)는 contest_id = 조건의 목록과 COUNT를 실행한다")
    fun `participation findByContestId`() {
        val sql = captureSql {
            assertThat(participationRepository.findByContestId(ContestId(c1.id!!), PAGE).totalElements).isEqualTo(2)
        }

        assertThat(onlyChildSql(sql, "contest_participation")).containsExactly(
            SELECT_PARTICIPATION + " where cpje1_0.contest_id=? limit ?",
            "select count(*) from contest_participation cpje1_0 where cpje1_0.contest_id=?"
        )
    }

    @Test
    @DisplayName("참여 findByFeedId는 contest_participation을 feed_id = 조건으로 읽는다")
    fun `participation findByFeedId`() {
        val sql = captureSql { assertThat(participationRepository.findByFeedId(p1.feed.id!!)).hasSize(1) }

        assertThat(onlyChildSql(sql, "contest_participation"))
            .containsExactly(SELECT_PARTICIPATION + " where cpje1_0.feed_id=?")
    }

    @Test
    @DisplayName("내 참여 콘테스트 목록은 contest를 조인해 보이는 공개 상태만 참여 시각 내림차순으로 읽고, COUNT는 contest를 왼쪽 조인해 센다")
    fun `participation findContestsByMemberId`() {
        val sql = captureSql {
            val page = participationRepository.findContestsByMemberIdAndVisibilityIn(m1.id!!, VISIBLE, PAGE)
            assertThat(page.totalElements).isEqualTo(2)
        }

        assertThat(onlyChildSql(sql, "contest_participation")).containsExactly(
            "select c1_0.id,c1_0.created_at,c1_0.description,c1_0.expired_at,c1_0.started_at,c1_0.status," +
                "c1_0.sub_title,c1_0.thumbnail_url,c1_0.title,c1_0.updated_at,c1_0.visibility " +
                "from contest_participation cpje1_0 join contest c1_0 on c1_0.id=cpje1_0.contest_id " +
                "where cpje1_0.member_id=? and c1_0.visibility in (?) order by cpje1_0.created_at desc limit ?",
            "select count(cpje1_0.id) from contest_participation cpje1_0 left join contest c1_0 " +
                "on c1_0.id=cpje1_0.contest_id where cpje1_0.member_id=? " +
                "and (c1_0.visibility is null or c1_0.visibility in (?))"
        )
    }

    @Test
    @DisplayName("참여 존재 확인은 회원·콘테스트·피드 FK 세 조건으로 한 행만 읽는다")
    fun `participation exists`() {
        val sql = captureSql {
            assertThat(
                participationRepository.existsByMemberIdAndContestIdAndFeedId(m1.id!!, ContestId(c1.id!!), p1.feed.id!!)
            ).isTrue()
        }

        assertThat(onlyChildSql(sql, "contest_participation")).containsExactly(
            "select cpje1_0.id from contest_participation cpje1_0 " +
                "where cpje1_0.member_id=? and cpje1_0.contest_id=? and cpje1_0.feed_id=? limit ?"
        )
    }

    @Test
    @DisplayName("수상 findByContestId는 contest_winner를 contest_id = 조건으로 읽는다")
    fun `winner findByContestId`() {
        val sql = captureSql { assertThat(winnerRepository.findByContestId(ContestId(c1.id!!))).hasSize(2) }

        assertThat(onlyChildSql(sql, "contest_winner")).containsExactly(SELECT_WINNER + " where cwje1_0.contest_id=?")
    }

    @Test
    @DisplayName("수상 findByContestIdAndMemberId는 참여를 조인해 contest_id·member_id로 읽는다")
    fun `winner findByContestIdAndMemberId`() {
        val sql = captureSql {
            assertThat(winnerRepository.findByContestIdAndMemberId(ContestId(c1.id!!), m1.id!!)).isNotNull()
        }

        assertThat(onlyChildSql(sql, "contest_winner")).containsExactly(
            SELECT_WINNER + " join contest_participation p1_0 on p1_0.id=cwje1_0.participation_id " +
                "where cwje1_0.contest_id=? and p1_0.member_id=?"
        )
    }

    @Test
    @DisplayName("수상 findByContestIds는 contest_winner를 contest_id IN으로 읽는다")
    fun `winner findByContestIds`() {
        val sql = captureSql { assertThat(winnerRepository.findByContestIds(ids())).hasSize(3) }

        assertThat(onlyChildSql(sql, "contest_winner"))
            .containsExactly(SELECT_WINNER + " where cwje1_0.contest_id in (?,?)")
    }

    @Test
    @DisplayName("수상 findByMemberIdAndContestIds는 참여를 조인해 member_id와 contest_id IN으로 읽는다")
    fun `winner findByMemberIdAndContestIds`() {
        val sql = captureSql { assertThat(winnerRepository.findByMemberIdAndContestIds(m1.id!!, ids())).hasSize(2) }

        assertThat(onlyChildSql(sql, "contest_winner")).containsExactly(
            SELECT_WINNER + " join contest_participation p1_0 on p1_0.id=cwje1_0.participation_id " +
                "where p1_0.member_id=? and cwje1_0.contest_id in (?,?)"
        )
    }

    @Test
    @DisplayName("수상 deleteAllByParticipationIds는 participation_id IN으로 읽은 뒤 행마다 DELETE한다")
    fun `winner deleteAllByParticipationIds`() {
        val sql = captureSql {
            winnerRepository.deleteAllByParticipationIds(listOf(p1.id!!, p2.id!!).map { ContestParticipationId(it) })
            flushAndClear()
        }

        assertThat(onlyChildSql(sql, "contest_winner")).containsExactly(
            SELECT_WINNER + " where cwje1_0.participation_id in (?,?)",
            "delete from contest_winner where id=?",
            "delete from contest_winner where id=?"
        )
        assertThat(countRows("contest_winner")).isEqualTo(1)
    }

    @Test
    @DisplayName("이미 저장된 소감과 같은 소감을 다시 보내도 updated_at만 바꾸는 UPDATE가 나가고 created_at은 그대로다")
    fun `수상 소감 - 같은 값이면 updated_at만 갱신한다`() {
        jdbcTemplate.update("UPDATE contest_winner SET acceptance_speech = ? WHERE id = ?", SPEECH, w1.id!!)
        val createdAt = backdate(w1.id!!)

        val sql = captureSql {
            val result = updateAcceptanceSpeechUseCase.execute(UpdateAcceptanceSpeechCommand(w1.id!!, m1.id!!, SPEECH))
            assertThat(result.winnerId to result.acceptanceSpeech).isEqualTo(w1.id!! to SPEECH)
            flushAndClear()
        }

        assertThat(sql.filter { it.startsWith("update ") })
            .containsExactly("update contest_winner set updated_at=? where id=?")
        assertThat(sql.map { primaryTable(it) }).doesNotContain("contest")
        assertTimestamps(w1.id!!, createdAt, speech = SPEECH)
    }

    @Test
    @DisplayName("수상 소감을 바꾸면 acceptance_speech와 updated_at을 바꾸는 UPDATE가 한 번 나간다")
    fun `수상 소감 - 바뀐 값이면 소감과 updated_at을 갱신한다`() {
        val createdAt = backdate(w1.id!!)

        val sql = captureSql {
            val result = updateAcceptanceSpeechUseCase.execute(UpdateAcceptanceSpeechCommand(w1.id!!, m1.id!!, "감사합니다"))
            assertThat(result.winnerId to result.acceptanceSpeech).isEqualTo(w1.id!! to "감사합니다")
            flushAndClear()
        }

        assertThat(sql.filter { it.startsWith("update ") })
            .containsExactly("update contest_winner set acceptance_speech=?,updated_at=? where id=?")
        assertThat(sql.map { primaryTable(it) }).doesNotContain("contest")
        assertTimestamps(w1.id!!, createdAt, speech = "감사합니다")
    }

    private fun ids() = listOf(ContestId(c1.id!!), ContestId(c2.id!!))

    private fun countRows(table: String): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $table", Int::class.java)!!

    private fun backdate(winnerId: Long): LocalDateTime {
        jdbcTemplate.update("UPDATE contest_winner SET updated_at = ? WHERE id = ?", OLD, winnerId)
        return jdbcTemplate.queryForObject(
            "SELECT created_at FROM contest_winner WHERE id = ?", LocalDateTime::class.java, winnerId
        )!!
    }

    private fun assertTimestamps(winnerId: Long, createdAt: LocalDateTime, speech: String) {
        val row = jdbcTemplate.queryForMap(
            "SELECT acceptance_speech, created_at, updated_at FROM contest_winner WHERE id = ?", winnerId
        )
        assertThat(row["acceptance_speech"]).isEqualTo(speech)
        assertThat(row["created_at"] as LocalDateTime).isEqualTo(createdAt)
        assertThat(row["updated_at"] as LocalDateTime).isAfter(OLD)
    }

    /** 모든 SQL의 주 테이블(첫 FROM, UPDATE, DELETE FROM 대상)이 그 자식 테이블이어야 한다. 부모 선조회가 없다. */
    private fun onlyChildSql(sql: List<String>, table: String): List<String> {
        assertThat(sql.map { primaryTable(it) }).containsOnly(table)
        return sql
    }

    private fun primaryTable(sql: String): String? = PRIMARY_TABLE.find(sql)?.groupValues?.get(1)

    private fun participate(contest: ContestJpaEntity, member: MemberJpaEntity): ContestParticipationJpaEntity {
        val board = createAndSaveBoard()
        val feed = feedJpaRepository.save(FeedJpaEntity(title = "f", content = "c", board = board, member = member))
        val participation = ContestParticipationJpaEntity(contest = contest, member = member, feed = feed)
        return participationJpaRepository.save(participation)
    }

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

        val VISIBLE = ViewerScope.GENERAL.visibilities
        val WS = Regex("\\s+")
        val PRIMARY_TABLE = Regex("^(?:select .*? from|update|delete from) (\\w+)")
        val PAGE: PageRequest = PageRequest.of(0, 1)
        const val SPEECH = "수상 소감입니다"
        val OLD: LocalDateTime = LocalDateTime.of(2020, 1, 1, 0, 0)
        const val SELECT_IMAGE = "select cije1_0.id,cije1_0.contest_id,cije1_0.created_at,cije1_0.order_index," +
            "cije1_0.updated_at,cije1_0.url from contest_image cije1_0"
        const val SELECT_TAG = "select ctje1_0.id,ctje1_0.contest_id,ctje1_0.created_at,ctje1_0.title," +
            "ctje1_0.updated_at from contest_tag ctje1_0"
        const val SELECT_PARTICIPATION = "select cpje1_0.id,cpje1_0.contest_id,cpje1_0.created_at,cpje1_0.feed_id," +
            "cpje1_0.member_id,cpje1_0.updated_at from contest_participation cpje1_0"
        const val SELECT_WINNER = "select cwje1_0.id,cwje1_0.acceptance_speech,cwje1_0.award_title," +
            "cwje1_0.contest_id,cwje1_0.created_at,cwje1_0.description,cwje1_0.participation_id," +
            "cwje1_0.updated_at,cwje1_0.winner_rank from contest_winner cwje1_0"
    }
}
