package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.exception.DailyMessageErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LockWaits
import com.example.mykku.util.RowLockBlocker
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDate
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.sql.DataSource

@DisplayName("어드민 하루덕담 날짜 경합 - 같은 날짜 생성·수정이 겹치면 뒤 요청은 차례로 보낸 두 번째 요청과 같은 결과이고 그 날짜 행은 하나다 (BUG-15)")
class AdminDailyMessageDateConcurrencyTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var dataSource: DataSource

    private val executor = Executors.newFixedThreadPool(RACERS)
    private lateinit var lockWaits: LockWaits
    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        lockWaits = LockWaits(jdbcTemplate).also { it.requirePerformanceSchema() }
        fillConnectionPool(RACERS + 2)
        adminSessionId = getAdminSessionId()
        saveMessage(DECOY_DATE)
    }

    @AfterEach
    fun tearDown() {
        executor.shutdownNow()
    }

    @Test
    fun `같은 날짜 생성 둘이 겹치면 앞 요청은 200 뒤 요청은 409 DM301이고 그 날짜 행은 하나다`() {
        val (early, late) = raceBehindDateGap({ post("앞 덕담") }, { post("뒤 덕담") })

        assertThat(early.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(late, DailyMessageErrorCode.DAILY_MESSAGE_DATE_ALREADY_EXISTS)
        assertThat(titlesOn(TARGET_DATE)).containsExactly("앞 덕담")
    }

    @Test
    fun `두 덕담을 같은 날짜로 옮기는 수정이 겹치면 앞 요청은 200 뒤 요청은 409 DM301이고 뒤 덕담은 그대로다`() {
        val moved = saveMessage(LocalDate.of(2026, 12, 2))
        val kept = saveMessage(LocalDate.of(2026, 12, 3))

        val (early, late) = raceBehindDateGap({ put(moved.id!!, "앞 수정") }, { put(kept.id!!, "뒤 수정") })

        assertThat(early.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(late, DailyMessageErrorCode.DAILY_MESSAGE_DATE_ALREADY_EXISTS)
        assertThat(titlesOn(TARGET_DATE)).containsExactly("앞 수정")
        assertThat(dailyMessageJpaRepository.findById(kept.id!!).get().date).isEqualTo(LocalDate.of(2026, 12, 3))
    }

    @Test
    fun `같은 날짜로 옮기는 수정과 그 날짜 생성이 겹쳐도 뒤 요청은 409 DM301이고 그 날짜 행은 하나다`() {
        val moved = saveMessage(LocalDate.of(2026, 12, 2))

        val (early, late) = raceBehindDateGap({ put(moved.id!!, "앞 수정") }, { post("뒤 덕담") })

        assertThat(early.statusCode).isEqualTo(200)
        ErrorResponseBytes.assertExact(late, DailyMessageErrorCode.DAILY_MESSAGE_DATE_ALREADY_EXISTS)
        assertThat(titlesOn(TARGET_DATE)).containsExactly("앞 수정")
    }

    @Test
    fun `같은 덕담의 수정 폼을 겹쳐 두 번 보내면 차례로 보낸 것처럼 둘 다 200이고 그 날짜 행은 하나다`() {
        val moved = saveMessage(LocalDate.of(2026, 12, 2))

        val (early, late) = raceBehindDateGap({ put(moved.id!!, "앞 수정") }, { put(moved.id!!, "뒤 수정") })

        assertThat(listOf(early.statusCode, late.statusCode)).containsOnly(200)
        assertThat(titlesOn(TARGET_DATE)).containsExactly("뒤 수정")
    }

    private fun raceBehindDateGap(earlyRequest: () -> Response, lateRequest: () -> Response): Pair<Response, Response> {
        val responses = RowLockBlocker(dataSource, jdbcTemplate).use { blocker ->
            blocker.execute("SELECT id FROM daily_message WHERE date = ? FOR UPDATE", TARGET_DATE)
            val early = executor.submit(Callable { earlyRequest() })
            lockWaits.awaitRowLockWaits(1)
            val late = executor.submit(Callable { lateRequest() })
            lockWaits.awaitAnyLockWaitsOrDone(RACERS, late)
            blocker.commit()
            early.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) to late.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        }
        assertThat(dateLockHolder()).isNull()
        return responses
    }

    private fun dateLockHolder(): Long? = jdbcTemplate.queryForObject(
        "SELECT IS_USED_LOCK(${LockWaits.DAILY_MESSAGE_DATE_LOCK_NAME})", Long::class.java, "$TARGET_DATE"
    )

    private fun post(title: String): Response = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(mapOf("title" to title, "content" to "내용", "date" to TARGET_DATE.toString()))
        .`when`()
        .post("/admin/api/v1/dailymessages")

    private fun put(id: Long, title: String): Response = RestAssured.given()
        .sessionId(adminSessionId)
        .contentType(ContentType.JSON)
        .body(mapOf("title" to title, "content" to "내용", "date" to TARGET_DATE.toString()))
        .`when`()
        .put("/admin/api/v1/dailymessages/{id}", id)

    private fun saveMessage(date: LocalDate): DailyMessageJpaEntity =
        dailyMessageJpaRepository.save(DailyMessageJpaEntity(title = "제목-$date", content = "내용", date = date))

    private fun titlesOn(date: LocalDate): List<String?> =
        jdbcTemplate.queryForList("SELECT title FROM daily_message WHERE date = ?", String::class.java, date)

    private companion object {
        const val RACERS = 2
        const val TIMEOUT_SECONDS = 30L
        val TARGET_DATE: LocalDate = LocalDate.of(2026, 12, 25)
        val DECOY_DATE: LocalDate = LocalDate.of(2026, 12, 31)
    }
}
