package com.example.mykku.event.application.usecase

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.application.dto.EventGoogleFormResult
import com.example.mykku.event.application.dto.GetEventGoogleFormQuery
import com.example.mykku.event.application.port.output.EventRepository
import com.example.mykku.event.domain.entity.Event
import com.example.mykku.event.domain.vo.EventId
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.domain.vo.EventType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.event.exception.EventException
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.member.domain.vo.SocialProvider
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.member.exception.MemberException
import com.example.mykku.util.DefaultTimeZone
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
import org.junit.jupiter.params.provider.NullAndEmptySource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.Mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.kotlin.whenever
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset

@ExtendWith(MockitoExtension::class)
@DisplayName("구글폼 링크 UseCase 단위 테스트")
class GetEventGoogleFormUseCaseImplTest {

    @Mock
    private lateinit var eventRepository: EventRepository

    @Test
    @DisplayName("진행 중인 구글폼 이벤트는 이벤트 ID와 저장된 링크를 미리 채우기 쿼리까지 그대로 준다")
    fun `구글폼 링크`() {
        givenEvent(googleFormEvent(PREFILLED_URL))

        val result = googleFormAt(IN_PROGRESS_AT)

        assertThat(result).isEqualTo(EventGoogleFormResult(eventId = EVENT_ID, googleFormUrl = PREFILLED_URL))
    }

    @Nested
    @DisplayName("검증 순서(EV001 → EV108 → EV102 → MB201 → 저장된 링크)")
    inner class Order {

        @Test
        @DisplayName("이벤트가 없으면 프로필보다 먼저 EV001")
        fun `없는 이벤트`() {
            whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(null)

            assertEventError(EventErrorCode.EVENT_NOT_FOUND) { googleFormAt(IN_PROGRESS_AT, member(null)) }
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @EnumSource(value = EventType::class, names = ["GOOGLE_FORM"], mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("유형이 GOOGLE_FORM이 아니면 저장된 링크가 있어도 기간·프로필보다 먼저 EV108")
        fun `유형 불일치`(type: EventType) {
            givenEvent(event(type, googleFormUrl = FORM_URL))

            assertEventError(EventErrorCode.EVENT_TYPE_MISMATCH) { googleFormAt(ENDED_AT, member(null)) }
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @CsvSource("2026-11-24T14:00:00Z", "2026-12-01T15:00:00Z")
        @DisplayName("참여 가능 구간 밖(시작 전·종료 뒤)이면 프로필보다 먼저 EV102")
        fun `기간 밖`(instant: String) {
            givenEvent(googleFormEvent(FORM_URL))

            assertEventError(EventErrorCode.EVENT_NOT_ACTIVE) { googleFormAt(Instant.parse(instant), member(null)) }
        }

        @ParameterizedTest(name = "{displayName} [memberId={0}, nickname={1}]")
        @CsvSource(", 폼작성자", "former, ", ", ")
        @DisplayName("아이디나 닉네임이 없으면 MB201")
        fun `프로필 미완성`(memberId: String?, nickname: String?) {
            givenEvent(googleFormEvent(FORM_URL))

            val exception = assertThrows<MemberException> { googleFormAt(IN_PROGRESS_AT, member(memberId, nickname)) }

            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.PROFILE_NOT_COMPLETED)
        }

        @Test
        @DisplayName("링크가 없는 구글폼 이벤트라도 기간 밖이면 EV102, 프로필 미완성이면 MB201이 먼저다")
        fun `링크 없음은 마지막에 본다`() {
            givenEvent(googleFormEvent(null))

            assertEventError(EventErrorCode.EVENT_NOT_ACTIVE) { googleFormAt(ENDED_AT) }
            val exception = assertThrows<MemberException> { googleFormAt(IN_PROGRESS_AT, member(null)) }
            assertThat(exception.errorCode).isEqualTo(MemberErrorCode.PROFILE_NOT_COMPLETED)
        }
    }

    @Test
    @DisplayName("저장된 링크는 다시 검증하지 않고 그대로 준다(D15: 링크 규칙은 어드민 입력 경로에서만 검사)")
    fun `저장된 링크는 다시 검증하지 않는다`() {
        givenEvent(googleFormEvent(OUT_OF_RULE_URL))

        val result = googleFormAt(IN_PROGRESS_AT)

        assertThat(result.googleFormUrl).isEqualTo(OUT_OF_RULE_URL)
    }

    @Nested
    @DisplayName("저장된 링크가 없는 데이터 불일치")
    inner class MissingUrl {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @NullAndEmptySource
        @ValueSource(strings = ["   "])
        @DisplayName("유형은 GOOGLE_FORM인데 링크가 null·빈 값이면 이벤트 ID를 담은 IllegalStateException(500 C402)이다")
        fun `링크 없음`(storedUrl: String?) {
            givenEvent(googleFormEvent(storedUrl))

            val exception = assertThrows<IllegalStateException> { googleFormAt(IN_PROGRESS_AT) }

            assertThat(exception.message).contains("eventId=$EVENT_ID")
        }
    }

    @Nested
    @DisplayName("참여 가능 구간(UTC 존 고정 시계, KST 기준 startedAt 포함·expiredAt 배타)")
    inner class Period {

        @ParameterizedTest(name = "{displayName} [{0}, JVM {1} → {2}]")
        @CsvSource(
            "2026-11-24T14:59:59.999999Z, Asia/Seoul, EV102",
            "2026-11-24T15:00:00Z, Asia/Seoul, OK",
            "2026-12-01T14:59:59.999999Z, Asia/Seoul, OK",
            "2026-12-01T15:00:00Z, Asia/Seoul, EV102",
            "2026-11-24T15:00:00Z, UTC, OK",
            "2026-12-01T15:00:00Z, America/Los_Angeles, EV102"
        )
        @DisplayName("기간 2026-11-25T00:00 ~ 2026-12-02T00:00(KST) 밖은 EV102이고 안은 링크를 준다(시계 존·JVM 기본 시간대 무관)")
        fun `KST 경계`(instant: String, jvmZone: String, expected: String) {
            givenEvent(googleFormEvent(FORM_URL))

            DefaultTimeZone.with(jvmZone) {
                if (expected == EVENT_NOT_ACTIVE) {
                    assertEventError(EventErrorCode.EVENT_NOT_ACTIVE) { googleFormAt(Instant.parse(instant)) }
                } else {
                    assertThat(googleFormAt(Instant.parse(instant)).googleFormUrl).isEqualTo(FORM_URL)
                }
            }
        }

        @Test
        @DisplayName("시계는 요청마다 한 번만 읽는다: 읽을 때마다 1ms 가는 시계를 종료 0.5ms 전에 두어도 링크를 준다")
        fun `시계는 한 번만 읽는다`() {
            givenEvent(googleFormEvent(FORM_URL))
            val clock = TickingClock(Instant.parse("2026-12-01T14:59:59.9995Z"))

            val result = GetEventGoogleFormUseCaseImpl(clock, eventRepository).execute(QUERY, member())

            assertThat(clock.reads).isOne()
            assertThat(result.googleFormUrl).isEqualTo(FORM_URL)
        }
    }

    private fun givenEvent(event: Event) {
        whenever(eventRepository.findById(EventId(EVENT_ID))).thenReturn(event)
    }

    private fun googleFormAt(instant: Instant, member: Member = member()): EventGoogleFormResult {
        val clock = Clock.fixed(instant, ZoneOffset.UTC)
        return GetEventGoogleFormUseCaseImpl(clock, eventRepository).execute(QUERY, member)
    }

    private fun assertEventError(errorCode: EventErrorCode, action: () -> Unit) {
        val exception = assertThrows<EventException> { action() }

        assertThat(exception.errorCode).isEqualTo(errorCode)
    }

    private fun googleFormEvent(googleFormUrl: String?): Event = event(EventType.GOOGLE_FORM, googleFormUrl)

    private fun event(type: EventType, googleFormUrl: String?): Event {
        return Event.reconstitute(
            id = EventId(EVENT_ID),
            title = "${type.name} 이벤트",
            subTitle = null,
            description = null,
            startedAt = LocalDateTime.parse(PERIOD_START),
            expiredAt = LocalDateTime.parse(PERIOD_END),
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            type = type,
            googleFormUrl = googleFormUrl,
            status = EventStatusType.ACTIVE,
            createdAt = LocalDateTime.parse(PERIOD_START),
            updatedAt = LocalDateTime.parse(PERIOD_START),
            visibility = ContentVisibility.PUBLIC
        )
    }

    private fun member(memberId: String? = "former", nickname: String? = "폼작성자"): Member {
        return Member.reconstitute(
            id = MEMBER_PK,
            memberId = memberId,
            nickname = nickname,
            roleId = null,
            profileImage = "",
            provider = SocialProvider.GOOGLE,
            socialId = "former-social",
            email = "former@example.com",
            password = null,
            emailVerified = true,
            createdAt = LocalDateTime.parse(PERIOD_START)
        )
    }

    companion object {
        private const val EVENT_ID = 13L
        private const val MEMBER_PK = 7L
        private const val EVENT_NOT_ACTIVE = "EV102"
        private const val PERIOD_START = "2026-11-25T00:00"
        private const val PERIOD_END = "2026-12-02T00:00"
        private const val FORM_URL = "https://docs.google.com/forms/d/e/1FAIpQLSc_example/viewform"
        private const val PREFILLED_URL = "$FORM_URL?usp=pp_url&entry.1234567=mykku"
        private const val OUT_OF_RULE_URL = "https://docs.google.com/forms/d/e/1FAIpQLSc_example/edit"
        private val QUERY = GetEventGoogleFormQuery(eventId = EVENT_ID)
        private val IN_PROGRESS_AT: Instant = Instant.parse("2026-11-28T01:00:00Z")
        private val ENDED_AT: Instant = Instant.parse("2026-12-01T15:00:00Z")
    }
}
