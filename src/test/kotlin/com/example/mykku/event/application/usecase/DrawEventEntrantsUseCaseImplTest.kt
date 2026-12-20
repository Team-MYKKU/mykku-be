package com.example.mykku.event.application.usecase

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.application.dto.DrawEventEntrantsQuery
import com.example.mykku.event.application.dto.DrawEventEntrantsResult
import com.example.mykku.event.application.dto.DrawnEntrantResult
import com.example.mykku.event.application.port.output.EventEntryRepository
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.application.dto.MemberIdentityItem
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.util.DefaultTimeZone
import com.example.mykku.util.LogCapture
import com.example.mykku.util.TickingClock
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Random
import java.util.random.RandomGenerator

@ExtendWith(MockitoExtension::class)
@DisplayName("응모자 무작위 추첨 UseCase 단위 테스트")
class DrawEventEntrantsUseCaseImplTest {

    @Mock
    private lateinit var eventRepository: EventRepository

    @Mock
    private lateinit var eventEntryRepository: EventEntryRepository

    @Mock
    private lateinit var memberRepository: MemberRepository

    @Nested
    @DisplayName("검증 순서(EV001 → EV108 → EV103)")
    inner class Order {

        @Test
        @DisplayName("이벤트가 없으면 유형·종료보다 먼저 EV001이고 응모 기록과 회원을 읽지 않는다")
        fun `없는 이벤트`() {
            whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(null)

            assertEventError(EventErrorCode.EVENT_NOT_FOUND) { drawAt(BEFORE_END) }

            verifyNoInteractions(eventEntryRepository, memberRepository)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(value = EventType::class, names = ["ENTRY"], mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("유형이 ENTRY가 아니면 종료 전이어도 EV103보다 먼저 EV108이고 응모 기록과 회원을 읽지 않는다")
        fun `유형 불일치`(type: EventType) {
            givenEvent(entryEvent(type = type))

            assertEventError(EventErrorCode.EVENT_TYPE_MISMATCH) { drawAt(BEFORE_END) }

            verifyNoInteractions(eventEntryRepository, memberRepository)
        }

        @Test
        @DisplayName("종료 전이면 EV103이고 응모 기록과 회원을 읽지 않는다")
        fun `종료 전`() {
            givenEvent(entryEvent())

            assertEventError(EventErrorCode.EVENT_NOT_EXPIRED) { drawAt(BEFORE_END) }

            verifyNoInteractions(eventEntryRepository, memberRepository)
        }
    }

    @Nested
    @DisplayName("종료 판정(UTC 존 고정 시계, KST 기준 expiredAt부터 추첨 가능)")
    inner class Ended {

        @ParameterizedTest(name = "{displayName} [{0}, JVM {1}]")
        @CsvSource(
            "2026-12-01T15:00:00Z, Asia/Seoul",
            "2026-12-01T15:00:00Z, UTC",
            "2026-12-01T15:00:00.000001Z, America/Los_Angeles",
            "2027-01-01T00:00:00Z, UTC"
        )
        @DisplayName("종료 2026-12-02T00:00(KST)의 종료 순간과 그 뒤는 시계 존·JVM 기본 시간대와 무관하게 추첨한다")
        fun `KST 경계 - 종료 뒤`(instant: String, jvmZone: String) {
            givenEvent(entryEvent())
            givenEntrants(member(1, "alpha"))

            val result = DefaultTimeZone.with(jvmZone) { drawAt(Instant.parse(instant)) }

            assertThat(result.winners).containsExactly(DrawnEntrantResult("alpha", "닉alpha"))
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(strings = ["Asia/Seoul", "UTC", "America/Los_Angeles"])
        @DisplayName("종료 1μs 전은 JVM 기본 시간대와 무관하게 EV103이다(KST 시각을 JVM 시간대로 읽으면 UTC JVM에서 9시간 늦게 열린다)")
        fun `KST 경계 - 종료 전`(jvmZone: String) {
            givenEvent(entryEvent())

            DefaultTimeZone.with(jvmZone) {
                assertEventError(EventErrorCode.EVENT_NOT_EXPIRED) { drawAt(BEFORE_END) }
            }

            verifyNoInteractions(eventEntryRepository, memberRepository)
        }

        @Test
        @DisplayName("시계는 요청마다 한 번만 읽는다: 읽을 때마다 1ms 가는 시계를 종료 0.5ms 전에 두면 EV103이다")
        fun `시계는 한 번만 읽는다`() {
            givenEvent(entryEvent())
            val clock = TickingClock(Instant.parse("2026-12-01T14:59:59.9995Z"))

            assertEventError(EventErrorCode.EVENT_NOT_EXPIRED) { useCase(clock, Random(SEED)).execute(query(1)) }

            assertThat(clock.reads).isOne()
        }

        @Test
        @DisplayName("추첨까지 가는 경로에서도 시계는 한 번만 읽는다: 종료 순간에서 시작하는 앞으로 가는 시계로 뽑는다")
        fun `성공 경로도 시계는 한 번만 읽는다`() {
            givenEvent(entryEvent())
            givenEntrants(member(1, "alpha"))
            val clock = TickingClock(Instant.parse("2026-12-01T15:00:00Z"))

            val result = useCase(clock, Random(SEED)).execute(query(1))

            assertThat(clock.reads).isOne()
            assertThat(result.winners).containsExactly(DrawnEntrantResult("alpha", "닉alpha"))
        }

        @Test
        @DisplayName("WINNER_SELECTED로 저장된 이벤트도 종료 뒤면 다시 추첨한다")
        fun `선정 완료 뒤 다시 추첨`() {
            givenEvent(entryEvent(status = EventStatusType.WINNER_SELECTED))
            givenEntrants(member(1, "alpha"))

            assertThat(drawAt(AFTER_END).winners).hasSize(1)
        }
    }

    @Nested
    @DisplayName("추첨(시드를 고정한 Random)")
    inner class Draw {

        @Test
        @DisplayName("시드가 같으면 결과가 같다: 응모 순서 [alpha, bravo, charlie, delta, echo, foxtrot]을 시드 42로 섞은 앞 3명")
        fun `시드 고정 - 결정적 결과`() {
            givenEvent(entryEvent())
            givenEntrants(*SIX_MEMBERS)

            val first = drawAt(AFTER_END, count = 3, random = Random(SEED))
            val second = drawAt(AFTER_END, count = 3, random = Random(SEED))

            assertThat(first.winners.map { it.memberId }).containsExactly("bravo", "alpha", "echo")
            assertThat(second).isEqualTo(first)
        }

        @Test
        @DisplayName("시드가 다르면 다른 순서가 나온다(시드 7의 앞 3명)")
        fun `시드 고정 - 다른 시드`() {
            givenEvent(entryEvent())
            givenEntrants(*SIX_MEMBERS)

            val result = drawAt(AFTER_END, count = 3, random = Random(OTHER_SEED))

            assertThat(result.winners.map { it.memberId }).containsExactly("delta", "alpha", "bravo")
        }

        @Test
        @DisplayName("count가 대상 수와 같거나 많으면 대상 전부를 중복 없이 섞어서 준다")
        fun `count가 대상 이상`() {
            givenEvent(entryEvent())
            givenEntrants(*SIX_MEMBERS)

            val all = drawAt(AFTER_END, count = 6, random = Random(SEED))
            val more = drawAt(AFTER_END, count = 1000, random = Random(SEED))

            assertThat(all.winners.map { it.memberId })
                .containsExactly("bravo", "alpha", "echo", "foxtrot", "delta", "charlie")
            assertThat(more).isEqualTo(all)
            assertThat(more.eligibleCount).isEqualTo(6)
        }

        @Test
        @DisplayName("응모자가 0명이면 빈 결과이고 회원을 읽지 않는다")
        fun `응모 0명`() {
            givenEvent(entryEvent())
            whenever(eventEntryRepository.countByEventIds(listOf(EventId(EVENT_ID)))).thenReturn(emptyMap())
            whenever(eventEntryRepository.findEntrantMemberIds(EventId(EVENT_ID))).thenReturn(emptyList())

            val result = drawAt(AFTER_END, count = 3)

            assertThat(result).isEqualTo(DrawEventEntrantsResult(EVENT_ID, 0, 0, emptyList()))
            verifyNoInteractions(memberRepository)
        }

        @Test
        @DisplayName("섞기 전 순서는 응모 순서다: 회원 조회가 PK 순서로 돌려줘도 응모 순서 [5, 3, 9]를 섞는다")
        fun `섞기 전 순서는 응모 순서`() {
            givenEvent(entryEvent())
            val (five, three, nine) = listOf(member(5, "pk5"), member(3, "pk3"), member(9, "pk9"))
            givenEntrantOrder(listOf(5L, 3L, 9L), listOf(three, five, nine))

            val result = drawAt(AFTER_END, count = 3, random = Random(SEED))

            assertThat(result.winners.map { it.memberId }).containsExactly("pk3", "pk5", "pk9")
        }
    }

    @Nested
    @DisplayName("대상(탈퇴하지 않았고 memberId가 있는 응모자)과 건수")
    inner class Candidates {

        @Test
        @DisplayName(
            "회원이 없는 PK(조회 사이 탈퇴)와 아이디·닉네임 중 하나라도 없는 회원(저장의 PROFILE_INCOMPLETE)은 빼고, " +
                "entrantCount는 탈퇴 행을 포함한 응모 행 수다"
        )
        fun `대상 필터와 건수`() {
            givenEvent(entryEvent())
            val found = listOf(member(1, "a1"), member(3, "a3"), member(4, null), member(6, "nonick", nickname = null))
            givenEntrantOrder(listOf(1L, 2L, 3L, 4L, 5L, 6L), found)
            whenever(eventEntryRepository.countByEventIds(listOf(EventId(EVENT_ID)))).thenReturn(mapOf(EVENT_ID to 8))

            val result = drawAt(AFTER_END, count = 1000)

            assertThat(result.entrantCount).isEqualTo(8)
            assertThat(result.eligibleCount).isEqualTo(2)
            assertThat(result.winners)
                .containsExactlyInAnyOrder(DrawnEntrantResult("a1", "닉a1"), DrawnEntrantResult("a3", "닉a3"))
        }

        @Test
        @DisplayName("응모 행은 있지만 대상이 0명이면 entrantCount만 세고 eligibleCount 0과 빈 목록을 준다")
        fun `응모자는 있으나 대상 0명`() {
            givenEvent(entryEvent())
            givenEntrantOrder(listOf(1L, 2L), listOf(member(1, null)))
            whenever(eventEntryRepository.countByEventIds(listOf(EventId(EVENT_ID)))).thenReturn(mapOf(EVENT_ID to 3))

            val result = drawAt(AFTER_END, count = 5)

            assertThat(result).isEqualTo(DrawEventEntrantsResult(EVENT_ID, 3, 0, emptyList()))
        }

        @Test
        @DisplayName("대상 회원은 1,000명씩 나눠 읽고 PK 하나를 두 번 읽지 않는다")
        fun `회원 조회 묶음`() {
            givenEvent(entryEvent())
            val pks = (1L..2_001L).toList()
            whenever(eventEntryRepository.findEntrantMemberIds(EventId(EVENT_ID))).thenReturn(pks)
            whenever(memberRepository.findIdentitiesByIds(any())).thenAnswer { call ->
                call.getArgument<List<MemberPk>>(0).map { member(it.value, "m${it.value}") }
            }

            val result = drawAt(AFTER_END, count = 5)

            val chunks = argumentCaptor<List<MemberPk>>()
            verify(memberRepository, times(3)).findIdentitiesByIds(chunks.capture())
            assertThat(chunks.allValues.map { it.size }).containsExactly(1_000, 1_000, 1)
            assertThat(chunks.allValues.flatten().map { it.value }).containsExactlyElementsOf(pks)
            assertThat(result.eligibleCount).isEqualTo(2_001)
        }

        @Test
        @DisplayName("로그에는 eventId·count·eligibleCount와 뽑힌 회원 PK(뽑힌 순서)를 남기고, 아이디·닉네임은 남기지 않는다")
        fun `로그는 건수와 뽑힌 회원 PK`() {
            givenEvent(entryEvent())
            givenEntrants(*SIX_MEMBERS)

            lateinit var result: DrawEventEntrantsResult
            val messages = LogCapture(DrawEventEntrantsUseCaseImpl::class.java).use { capture ->
                result = drawAt(AFTER_END, count = 2)
                LOG_LEVELS.flatMap { capture.messages(it) }
            }

            val pkByMemberId = SIX_MEMBERS.associate { it.memberId!! to it.id }
            val drawnPks = result.winners.map { pkByMemberId.getValue(it.memberId) }
            assertThat(drawnPks).hasSize(2)
            assertThat(messages).containsExactly(
                "admin draw event entrants eventId=$EVENT_ID, count=2, eligibleCount=6, drawnMemberPks=$drawnPks"
            )
            val personal = SIX_MEMBERS.flatMap { listOf(it.memberId!!, it.nickname!!) }
            assertThat(messages.joinToString()).doesNotContain(personal)
        }

        @Test
        @DisplayName("대상이 0명이면 drawnMemberPks는 빈 목록으로 남는다")
        fun `대상 0명 로그`() {
            givenEvent(entryEvent())
            givenEntrantOrder(listOf(1L, 2L), listOf(member(1, null)))

            val messages = LogCapture(DrawEventEntrantsUseCaseImpl::class.java).use { capture ->
                drawAt(AFTER_END, count = 3)
                LOG_LEVELS.flatMap { capture.messages(it) }
            }

            assertThat(messages)
                .containsExactly(
                    "admin draw event entrants eventId=$EVENT_ID, count=3, eligibleCount=0, drawnMemberPks=[]"
                )
        }
    }

    @Nested
    @DisplayName("고르게 뽑는지(시드를 고정한 Random 하나로 여러 번)")
    inner class Uniformity {

        @Test
        @DisplayName("3명 중 1명을 3,000번 뽑으면 회원마다 1,000번 안팎(±10%)이다")
        fun `한 명 뽑기 분포`() {
            givenEvent(entryEvent())
            givenEntrants(member(1, "x"), member(2, "y"), member(3, "z"))
            val random = Random(UNIFORMITY_SEED)

            val counts = quietly { (1..3_000).map { drawAt(AFTER_END, count = 1, random = random) } }
                .groupingBy { it.winners.single().memberId }.eachCount()

            assertThat(counts.keys).containsExactlyInAnyOrder("x", "y", "z")
            assertThat(counts.values).allSatisfy { assertThat(it).isBetween(900, 1_100) }
        }

        @Test
        @DisplayName("3명을 모두 뽑는 순서 6가지가 6,000번 중 각각 1,000번 안팎(±10%)이다(치우친 섞기는 4/27·5/27로 갈린다)")
        fun `순서 분포`() {
            givenEvent(entryEvent())
            givenEntrants(member(1, "x"), member(2, "y"), member(3, "z"))
            val random = Random(UNIFORMITY_SEED)

            val counts = quietly { (1..6_000).map { drawAt(AFTER_END, count = 3, random = random) } }
                .groupingBy { result -> result.winners.joinToString { it.memberId } }.eachCount()

            assertThat(counts).hasSize(6)
            assertThat(counts.values).allSatisfy { assertThat(it).isBetween(900, 1_100) }
        }
    }

    private fun givenEvent(event: Event) {
        whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(event)
    }

    private fun givenEntrants(vararg members: MemberIdentityItem) {
        givenEntrantOrder(members.map { it.id }, members.toList())
    }

    private fun givenEntrantOrder(pks: List<Long>, found: List<MemberIdentityItem>) {
        whenever(eventEntryRepository.findEntrantMemberIds(EventId(EVENT_ID))).thenReturn(pks)
        whenever(memberRepository.findIdentitiesByIds(pks.map { MemberPk(it) })).thenReturn(found)
    }

    private fun <T> quietly(action: () -> T): T {
        val logger = LoggerFactory.getLogger(DrawEventEntrantsUseCaseImpl::class.java) as Logger
        val original = logger.level
        logger.level = Level.WARN
        try {
            return action()
        } finally {
            logger.level = original
        }
    }

    private fun drawAt(
        instant: Instant,
        count: Int = 1,
        random: RandomGenerator = Random(SEED)
    ): DrawEventEntrantsResult {
        return useCase(Clock.fixed(instant, ZoneOffset.UTC), random).execute(query(count))
    }

    private fun useCase(clock: Clock, random: RandomGenerator): DrawEventEntrantsUseCaseImpl {
        return DrawEventEntrantsUseCaseImpl(clock, random, eventRepository, eventEntryRepository, memberRepository)
    }

    private fun query(count: Int): DrawEventEntrantsQuery = DrawEventEntrantsQuery(eventId = EVENT_ID, count = count)

    private fun assertEventError(errorCode: EventErrorCode, action: () -> Unit) {
        val exception = assertThrows<EventException> { action() }

        assertThat(exception.errorCode).isEqualTo(errorCode)
    }

    private fun entryEvent(
        type: EventType = EventType.ENTRY,
        status: EventStatusType = EventStatusType.ACTIVE
    ): Event {
        return Event.reconstitute(
            id = EventId(EVENT_ID),
            title = "응모 이벤트",
            subTitle = null,
            description = null,
            startedAt = LocalDateTime.parse(PERIOD_START),
            expiredAt = LocalDateTime.parse(PERIOD_END),
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            type = type,
            googleFormUrl = FORM_URL.takeIf { type == EventType.GOOGLE_FORM },
            status = status,
            createdAt = LocalDateTime.parse(PERIOD_START),
            updatedAt = LocalDateTime.parse(PERIOD_START),
            visibility = ContentVisibility.PUBLIC
        )
    }

    companion object {
        private const val EVENT_ID = 12L
        private const val SEED = 42L
        private const val OTHER_SEED = 7L
        private const val UNIFORMITY_SEED = 20_261_129L
        private const val PERIOD_START = "2026-11-25T00:00"
        private const val PERIOD_END = "2026-12-02T00:00"
        private const val FORM_URL = "https://docs.google.com/forms/d/e/1FAIpQLSc_example/viewform"
        private val BEFORE_END: Instant = Instant.parse("2026-12-01T14:59:59.999999Z")
        private val AFTER_END: Instant = Instant.parse("2026-12-03T00:00:00Z")
        private val SIX_MEMBERS = listOf("alpha", "bravo", "charlie", "delta", "echo", "foxtrot")
            .mapIndexed { index, memberId -> member(index + 1L, memberId) }
            .toTypedArray()

        private val LOG_LEVELS = listOf(Level.TRACE, Level.DEBUG, Level.INFO, Level.WARN, Level.ERROR)

        private fun member(
            pk: Long,
            memberId: String?,
            nickname: String? = memberId?.let { "닉$it" }
        ): MemberIdentityItem {
            return MemberIdentityItem(id = pk, memberId = memberId, nickname = nickname)
        }
    }
}
