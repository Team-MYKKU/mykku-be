package com.example.mykku.preference.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.BaseExceptionHandler
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.preference.application.port.output.PreferenceRepository
import com.example.mykku.preference.application.usecase.PreferenceService
import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.GoodsType
import com.example.mykku.preference.domain.vo.MoodType
import com.example.mykku.preference.domain.vo.PreferenceCategory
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
import org.junit.jupiter.params.provider.EnumSource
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

@DisplayName(
    "취향 교체 경합 - 같은 회원의 교체 두 건이 기존 행을 함께 읽은 뒤 차례로 커밋하면 늦은 쪽은 새 트랜잭션으로 다시 실행해 " +
        "차례로 보낸 결과(200, 앞 결과와 겹치면 409 C302)다 (BUG-34, 래치로 결정적)"
)
class PreferenceReplaceRetryControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var preferenceService: PreferenceService

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val requests: ExecutorService = Executors.newFixedThreadPool(PARTIES)
    private val submitted = mutableListOf<CompletableFuture<Response>>()
    private val gate = FirstDeletesGate(PARTIES)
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
    @DisplayName("[A]가 저장된 회원의 교체 두 건이 둘 다 [A]를 읽은 뒤 차례로 커밋하면 둘 다 200이고 늦은 요청의 목록이 남는다")
    fun `기존 행을 함께 읽은 두 교체는 둘 다 200이고 늦은 목록이 남는다`(kind: PreferenceKind, lists: DisjointLists) {
        saveExisting(kind)
        val (earlyList, lateList) = lists.of(kind)

        val (early, late) = LogCapture(BaseExceptionHandler::class.java).use { errors ->
            LogCapture(PreferenceService::class.java).use { retries ->
                withGatedDelete(kind) { replaceInCommitOrder(kind, earlyList, lateList) }
                    .also { assertSingleRetry(errors, retries) }
            }
        }

        assertSaved(kind, early)
        assertSaved(kind, late)
        assertThat(storedValues(kind)).containsExactlyInAnyOrderElementsOf(lateList)
        assertThat(gate.timedOut()).isZero()
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @EnumSource(PreferenceKind::class)
    @DisplayName("늦은 요청의 목록이 앞 요청이 남긴 값을 다시 넣으면 차례로 보낸 두 번째처럼 409 C302이고 앞 목록이 남는다")
    fun `앞 결과와 겹치는 늦은 교체는 409 C302다`(kind: PreferenceKind) {
        saveExisting(kind)

        val (early, late) = withGatedDelete(kind) {
            replaceInCommitOrder(kind, listOf(kind.second), listOf(kind.second))
        }

        assertSaved(kind, early)
        ErrorResponseBytes.assertExact(late, CommonErrorCode.DATA_INTEGRITY_VIOLATION)
        assertThat(storedValues(kind)).containsExactly(kind.second)
        assertThat(gate.timedOut()).isZero()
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
        val original = checkNotNull(ReflectionTestUtils.getField(preferenceService, REPOSITORIES_FIELD)) as Map<*, *>
        val category = categoryOf(kind)
        val gated = original + (category to GatedRepository(original[category] as PreferenceRepository<*>, gate))
        ReflectionTestUtils.setField(preferenceService, REPOSITORIES_FIELD, gated)
        try {
            return action()
        } finally {
            ReflectionTestUtils.setField(preferenceService, REPOSITORIES_FIELD, original)
        }
    }

    private fun categoryOf(kind: PreferenceKind): PreferenceCategory<*> = when (kind) {
        PreferenceKind.GENRE -> PreferenceCategory.GENRE
        PreferenceKind.GOODS -> PreferenceCategory.GOODS
        PreferenceKind.MOOD -> PreferenceCategory.MOOD
    }

    private fun submit(kind: PreferenceKind, values: List<String>): CompletableFuture<Response> {
        val headers = createAuthHeaders(member.id)
        return CompletableFuture.supplyAsync({ post(kind, values, headers) }, requests).also { submitted.add(it) }
    }

    private fun saveExisting(kind: PreferenceKind) {
        assertThat(post(kind, listOf(kind.first), createAuthHeaders(member.id)).statusCode).isEqualTo(200)
    }

    private fun post(kind: PreferenceKind, values: List<String>, headers: Map<String, String>): Response =
        RestAssured.given().headers(headers).contentType(ContentType.JSON).body(mapOf(kind.bodyField to values))
            .post(kind.path)

    private fun storedValues(kind: PreferenceKind): List<String> =
        jdbcTemplate.queryForList(kind.storedValuesSql, String::class.java, member.id).requireNoNulls()

    private fun assertSingleRetry(errors: LogCapture, retries: LogCapture) {
        assertThat(errors.events(Level.ERROR)).isEmpty()
        assertThat(retries.messages(Level.INFO)).singleElement().asString().contains("attempt=1")
    }

    private fun assertSaved(kind: PreferenceKind, response: Response) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo("""{"message":"${kind.saveMessage}","data":{}}""")
    }

    enum class DisjointLists(val of: (PreferenceKind) -> Pair<List<String>, List<String>>) {
        BOTH_EMPTY({ emptyList<String>() to emptyList() }),
        DIFFERENT_NEW_VALUES({ listOf(it.second) to listOf(THIRD_VALUES.getValue(it)) }),
        RE_ADD_STORED({ emptyList<String>() to listOf(it.first) })
    }

    private class FirstDeletesGate(private val held: Int) {

        private val arrivals = LinkedBlockingQueue<CountDownLatch>()
        private val releases = LinkedBlockingQueue<CountDownLatch>()
        private val count = AtomicInteger()
        private val timeouts = AtomicInteger()

        fun hold() {
            if (count.incrementAndGet() > held) return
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

    private class GatedRepository<T : Enum<T>>(
        private val delegate: PreferenceRepository<T>,
        private val gate: FirstDeletesGate
    ) : PreferenceRepository<T> by delegate {
        override fun deleteByMemberId(memberPk: Long) {
            delegate.deleteByMemberId(memberPk)
            gate.hold()
        }
    }

    companion object {
        private const val REPOSITORIES_FIELD = "repositoryByCategory"
        private const val PARTIES = 2
        private const val TIMEOUT_SECONDS = 20L
        private val THIRD_VALUES = mapOf(
            PreferenceKind.GENRE to GenreType.GAME_ESPORTS.name,
            PreferenceKind.GOODS to GoodsType.DESK_TERIOR.name,
            PreferenceKind.MOOD to MoodType.FRESH.name
        )

        @JvmStatic
        fun kindsAndLists(): List<Arguments> = ArgumentGrid.of(PreferenceKind.entries, DisjointLists.entries)
    }
}
