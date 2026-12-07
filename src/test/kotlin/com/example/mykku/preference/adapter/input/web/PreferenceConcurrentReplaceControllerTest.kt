package com.example.mykku.preference.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.BaseExceptionHandler
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contract.header.HeaderSummary
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.preference.application.port.output.GenrePreferenceRepository
import com.example.mykku.preference.application.port.output.GoodsPreferenceRepository
import com.example.mykku.preference.application.port.output.MoodPreferenceRepository
import com.example.mykku.preference.application.usecase.GenrePreferenceService
import com.example.mykku.preference.application.usecase.GoodsPreferenceService
import com.example.mykku.preference.application.usecase.MoodPreferenceService
import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.GoodsType
import com.example.mykku.preference.domain.vo.MoodType
import com.example.mykku.util.ArgumentGrid
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.util.ReflectionTestUtils
import java.nio.charset.StandardCharsets.UTF_8
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private val THIRD_VALUES = mapOf(
    PreferenceKind.GENRE to GenreType.GAME_ESPORTS.name,
    PreferenceKind.GOODS to GoodsType.DESK_TERIOR.name,
    PreferenceKind.MOOD to MoodType.FRESH.name
)

@DisplayName("취향 교체 경합 - 같은 회원의 교체 두 건이 기존 행을 함께 읽은 뒤 차례로 커밋하면 늦은 쪽이 500 C402다 (BUG-34 현재 동작, 래치로 결정적)")
class PreferenceConcurrentReplaceControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var genrePreferenceService: GenrePreferenceService

    @Autowired
    private lateinit var goodsPreferenceService: GoodsPreferenceService

    @Autowired
    private lateinit var moodPreferenceService: MoodPreferenceService

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val requests: ExecutorService = Executors.newFixedThreadPool(PARTIES)
    private val submitted = mutableListOf<CompletableFuture<Response>>()
    private val gate = DeleteGate()
    private lateinit var member: MemberJpaEntity

    @BeforeEach
    fun setUp() {
        member = createAndSaveMember()
        fillConnectionPool(PARTIES * 2)
    }

    @AfterEach
    fun drainRequests() {
        gate.releaseAll()
        submitted.forEach { runCatching { it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS) } }
        requests.shutdown()
        requests.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    @ParameterizedTest(name = "{displayName} [{0} · {1}]")
    @MethodSource("kindsAndLists")
    @DisplayName("현재 동작 - [A]가 저장된 회원의 교체 두 건이 둘 다 [A]를 읽은 뒤 먼저 커밋한 쪽은 200, 늦게 커밋한 쪽은 500 C402이고 먼저 커밋한 목록이 남는다")
    fun `현재 동작 - 기존 행을 함께 읽은 두 교체 중 늦게 커밋한 쪽은 C402이고 먼저 커밋한 목록이 남는다`(
        kind: PreferenceKind,
        lists: DisjointLists
    ) {
        saveExisting(kind)
        val (earlyList, lateList) = lists.of(kind)

        val (early, late) = replaceInCommitOrderCapturingLog(kind, earlyList, lateList)

        assertSaved(kind, early)
        assertServerError(late)
        assertThat(storedValues(kind)).containsExactlyInAnyOrderElementsOf(earlyList)
        assertThat(readValues(kind)).containsExactlyInAnyOrderElementsOf(earlyList)
        assertThat(gate.timedOut()).isZero()
    }

    private fun replaceInCommitOrderCapturingLog(
        kind: PreferenceKind,
        earlyList: List<String>,
        lateList: List<String>
    ): Pair<Response, Response> = LogCapture(BaseExceptionHandler::class.java).use { logs ->
        val responses = withGatedDelete(kind) { replaceInCommitOrder(kind, earlyList, lateList) }
        assertLoggedAsServerError(logs)
        responses
    }

    private fun replaceInCommitOrder(
        kind: PreferenceKind,
        earlyList: List<String>,
        lateList: List<String>
    ): Pair<Response, Response> {
        val early = submit(kind, earlyList)
        val earlyRelease = gate.awaitArrival()
        val late = submit(kind, lateList)
        val lateRelease = gate.awaitArrival()
        earlyRelease.countDown()
        val earlyResponse = early.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        lateRelease.countDown()
        return earlyResponse to late.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }

    private fun <T> withGatedDelete(kind: PreferenceKind, action: () -> T): T {
        val (service, field) = repositoryFieldOf(kind)
        val original = checkNotNull(ReflectionTestUtils.getField(service, field))
        ReflectionTestUtils.setField(service, field, gated(kind, original))
        try {
            return action()
        } finally {
            ReflectionTestUtils.setField(service, field, original)
        }
    }

    private fun repositoryFieldOf(kind: PreferenceKind): Pair<Any, String> = when (kind) {
        PreferenceKind.GENRE -> genrePreferenceService to "genrePreferenceRepository"
        PreferenceKind.GOODS -> goodsPreferenceService to "goodsPreferenceRepository"
        PreferenceKind.MOOD -> moodPreferenceService to "moodPreferenceRepository"
    }

    private fun gated(kind: PreferenceKind, original: Any): Any = when (kind) {
        PreferenceKind.GENRE -> GatedGenreRepository(original as GenrePreferenceRepository, gate)
        PreferenceKind.GOODS -> GatedGoodsRepository(original as GoodsPreferenceRepository, gate)
        PreferenceKind.MOOD -> GatedMoodRepository(original as MoodPreferenceRepository, gate)
    }

    private fun submit(kind: PreferenceKind, values: List<String>): CompletableFuture<Response> {
        val headers = createAuthHeaders(member.id)
        return CompletableFuture.supplyAsync({ post(kind, values, headers) }, requests).also { submitted.add(it) }
    }

    private fun saveExisting(kind: PreferenceKind) {
        assertThat(post(kind, listOf(kind.first), createAuthHeaders(member.id)).statusCode).isEqualTo(200)
    }

    private fun post(kind: PreferenceKind, values: List<String>, headers: Map<String, String>): Response =
        RestAssured.given()
            .headers(headers)
            .contentType(ContentType.JSON)
            .body(mapOf(kind.bodyField to values))
            .`when`()
            .post(kind.path)

    private fun readValues(kind: PreferenceKind): List<String> {
        val response = RestAssured.given().headers(createAuthHeaders(member.id)).`when`().get(kind.path)
        assertThat(response.statusCode).isEqualTo(200)
        return response.path<List<String>>(kind.responsePath)
    }

    private fun storedValues(kind: PreferenceKind): List<String> =
        jdbcTemplate.queryForList(kind.storedValuesSql, String::class.java, member.id).requireNoNulls()

    private fun assertLoggedAsServerError(logs: LogCapture) {
        val lockFailures = (logs.events(Level.ERROR) + logs.events(Level.WARN))
            .filter { it.formattedMessage.contains(LOCK_FAILURE_TYPE) }
        assertThat(lockFailures.map { it.level }).containsExactly(Level.ERROR)
        assertThat(lockFailures.single().throwableProxy.className).isEqualTo(LOCK_FAILURE_CLASS)
        assertThat(lockFailures.single().throwableProxy.cause.className).isEqualTo(LOCK_FAILURE_CAUSE_CLASS)
    }

    private fun assertSaved(kind: PreferenceKind, response: Response) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo("""{"message":"${kind.saveMessage}","data":{}}""")
    }

    private fun assertServerError(response: Response) {
        ErrorResponseBytes.assertExact(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(HeaderSummary.of(response, null)).isEqualTo(SERVER_ERROR_HEADERS)
    }

    enum class DisjointLists(val of: (PreferenceKind) -> Pair<List<String>, List<String>>) {
        BOTH_EMPTY({ emptyList<String>() to emptyList() }),
        DIFFERENT_NEW_VALUES({ listOf(it.second) to listOf(THIRD_VALUES.getValue(it)) })
    }

    private class DeleteGate {

        private val arrivals = LinkedBlockingQueue<CountDownLatch>()
        private val releases = LinkedBlockingQueue<CountDownLatch>()
        private val timeouts = AtomicInteger()

        fun hold() {
            val release = CountDownLatch(1)
            releases.add(release)
            arrivals.add(release)
            if (!release.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) timeouts.incrementAndGet()
        }

        fun awaitArrival(): CountDownLatch = checkNotNull(arrivals.poll(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
            "교체 요청이 ${TIMEOUT_SECONDS}초 안에 기존 행 파생 삭제를 마치지 못했습니다"
        }

        fun releaseAll() = releases.forEach { it.countDown() }

        fun timedOut(): Int = timeouts.get()
    }

    private class GatedGenreRepository(
        private val delegate: GenrePreferenceRepository,
        private val gate: DeleteGate
    ) : GenrePreferenceRepository by delegate {
        override fun deleteByMemberId(memberId: Long) {
            delegate.deleteByMemberId(memberId)
            gate.hold()
        }
    }

    private class GatedGoodsRepository(
        private val delegate: GoodsPreferenceRepository,
        private val gate: DeleteGate
    ) : GoodsPreferenceRepository by delegate {
        override fun deleteByMemberId(memberId: Long) {
            delegate.deleteByMemberId(memberId)
            gate.hold()
        }
    }

    private class GatedMoodRepository(
        private val delegate: MoodPreferenceRepository,
        private val gate: DeleteGate
    ) : MoodPreferenceRepository by delegate {
        override fun deleteByMemberId(memberId: Long) {
            delegate.deleteByMemberId(memberId)
            gate.hold()
        }
    }

    companion object {
        private const val PARTIES = 2
        private const val TIMEOUT_SECONDS = 20L
        private const val LOCK_FAILURE_TYPE = "ObjectOptimisticLockingFailureException"
        private const val LOCK_FAILURE_CLASS = "org.springframework.orm.ObjectOptimisticLockingFailureException"
        private const val LOCK_FAILURE_CAUSE_CLASS = "org.hibernate.StaleObjectStateException"
        private const val SERVER_ERROR_HEADERS = "HTTP 500 | 헤더 [Content-Type, X-Request-ID] | " +
            "Content-Type application/json | X-Request-ID 생성값(^[0-9a-f]{8}\$)"

        @JvmStatic
        fun kindsAndLists(): List<Arguments> = ArgumentGrid.of(PreferenceKind.entries, DisjointLists.entries)
    }
}
