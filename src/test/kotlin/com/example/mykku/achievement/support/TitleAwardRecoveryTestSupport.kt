package com.example.mykku.achievement.support

import com.example.mykku.achievement.adapter.output.persistence.repository.MemberActivityCountJpaRepository
import com.example.mykku.achievement.application.event.ActivityEventListener
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.auth.support.OauthLoginTestSupport
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.util.ReflectionTestUtils
import java.time.Duration
import java.time.LocalDate
import java.util.concurrent.Executor

abstract class TitleAwardRecoveryTestSupport : OauthLoginTestSupport() {

    @Autowired
    protected lateinit var activityEventListener: ActivityEventListener

    @Autowired
    protected lateinit var memberActivityCountJpaRepository: MemberActivityCountJpaRepository

    @Autowired
    protected lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    protected fun saveFanNote(): Long = fanNoteJpaRepository.save(
        FanNoteJpaEntity(
            title = "덕질노트",
            subtitle = "부제",
            content = "내용",
            productionDate = LocalDate.of(2026, 1, 1),
            coverImageUrl = "https://example.com/cover.jpg"
        )
    ).id!!

    protected fun viewFanNote(memberPk: Long, fanNoteId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(memberPk)).`when`().get("/api/v1/fan-notes/$fanNoteId")

    protected fun createFeed(memberPk: Long, boardId: Long, tag: String = "태그"): Response =
        RestAssured.given()
            .headers(createAuthHeaders(memberPk))
            .contentType(ContentType.MULTIPART)
            .multiPart(
                MultiPartSpecBuilder("""{"title":"활동 피드","content":"본문","boardId":$boardId,"tags":["$tag"]}""")
                    .controlName("request")
                    .mimeType(MediaType.APPLICATION_JSON_VALUE)
                    .charset(Charsets.UTF_8)
                    .build()
            )
            .post("/api/v1/feeds")

    protected fun commentOnFeed(memberPk: Long, feedId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(memberPk)).contentType(ContentType.JSON)
            .body(mapOf("content" to "댓글")).`when`().post("/api/v1/feeds/$feedId/comments")

    protected fun likeFeed(memberPk: Long, feedId: Long): Response =
        RestAssured.given().headers(createAuthHeaders(memberPk)).`when`().post("/api/v1/likes/feeds/$feedId")

    protected fun activityCount(memberPk: Long, activityType: ActivityType): Long? =
        memberActivityCountJpaRepository.findByMemberIdAndActivityType(memberPk, activityType)?.count

    protected fun awaitActivityCount(memberPk: Long, activityType: ActivityType, expected: Long) {
        await().atMost(RECOVERY_TIMEOUT).pollInterval(POLL_INTERVAL)
            .untilAsserted { assertThat(activityCount(memberPk, activityType)).isEqualTo(expected) }
    }

    protected fun outboxRowCount(memberPk: Long): Long =
        jdbcTemplate.queryForObject(OUTBOX_ROWS_OF_MEMBER, Long::class.java, memberPk)!!

    protected fun <T> withListenerExecutor(executor: Executor, action: () -> T): T {
        val original = ReflectionTestUtils.getField(activityEventListener, EXECUTOR_FIELD)
        ReflectionTestUtils.setField(activityEventListener, EXECUTOR_FIELD, executor)
        try {
            return action()
        } finally {
            ReflectionTestUtils.setField(activityEventListener, EXECUTOR_FIELD, original)
        }
    }

    protected fun <T> withFailingActivityCountWrites(condition: String = "TRUE", action: () -> T): T {
        jdbcTemplate.execute(
            "CREATE TRIGGER $FAILURE_TRIGGER BEFORE INSERT ON member_activity_count FOR EACH ROW BEGIN " +
                "IF $condition THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = '$FAILURE_MESSAGE'; END IF; END"
        )
        try {
            return action()
        } finally {
            jdbcTemplate.execute("DROP TRIGGER IF EXISTS $FAILURE_TRIGGER")
        }
    }

    protected companion object {
        const val EXECUTOR_FIELD = "titleAwardExecutor"
        const val FAILURE_TRIGGER = "test_fail_activity_count"
        const val FAILURE_MESSAGE = "injected activity count failure"
        const val OUTBOX_ROWS_OF_MEMBER = "SELECT COUNT(*) FROM activity_outbox WHERE member_id = ?"
        val RECOVERY_TIMEOUT: Duration = Duration.ofSeconds(30)
        val POLL_INTERVAL: Duration = Duration.ofMillis(100)
    }
}
