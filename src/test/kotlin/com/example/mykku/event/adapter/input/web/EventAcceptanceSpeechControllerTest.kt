package com.example.mykku.event.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventParticipationJpaEntity
import com.example.mykku.event.adapter.output.persistence.entity.EventWinnerJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventParticipationJpaRepository
import com.example.mykku.event.adapter.output.persistence.repository.EventWinnerJpaRepository
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.Jackson2Mappers
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Named.named
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8
import java.time.LocalDateTime

@DisplayName("이벤트 수상 소감 등록·조회 노출 통합 테스트 - PATCH /api/v1/events/winners/{winnerId}/acceptance-speech")
class EventAcceptanceSpeechControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @Autowired
    private lateinit var eventParticipationJpaRepository: EventParticipationJpaRepository

    @Autowired
    private lateinit var eventWinnerJpaRepository: EventWinnerJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var owner: MemberJpaEntity
    private lateinit var other: MemberJpaEntity
    private lateinit var bystander: MemberJpaEntity

    @BeforeEach
    fun saveMembersAndSpacerEvents() {
        owner = member("owner")
        other = member("other")
        bystander = member("bystander")
        repeat(SPACER_EVENT_COUNT) { saveAnnouncedEvent(ContentVisibility.PUBLIC) }
    }

    @Nested
    @DisplayName("등록과 덮어쓰기")
    inner class Register {

        @Test
        @DisplayName("당첨자 본인이 보내면 200이고 응답은 저장한 소감이며, DB에서는 소감과 updated_at만 바뀐다")
        fun `본인 등록은 200이고 소감과 updated_at만 바뀐다`() {
            val fixture = saveWinnerFixture()
            assertDistinctIds(fixture)
            pinTimestamps(fixture.winnerId)

            val response = patchSpeech(fixture.winnerId, owner, "새 수상 소감")

            assertSuccess(response, fixture.winnerId, "새 수상 소감")
            val row = winnerRow(fixture.winnerId)
            assertThat(row["acceptance_speech"]).isEqualTo("새 수상 소감")
            assertThat(listOf(row["event_id"], row["participation_id"]))
                .containsExactly(fixture.eventId, fixture.participationId)
            assertThat(row["created_at"]).isEqualTo(PINNED_AT)
            assertThat(row["updated_at"] as LocalDateTime).isAfter(PINNED_AT)
        }

        @Test
        @DisplayName("다시 보내면 앞의 소감을 덮어쓰고 다른 당첨자의 소감은 그대로다")
        fun `다시 보내면 덮어쓴다`() {
            val fixture = saveWinnerFixture()
            register(fixture.otherWinnerId, other, "다른 당첨자 소감")
            register(fixture.winnerId, owner, "첫 소감")

            register(fixture.winnerId, owner, "고친 소감")

            assertThat(storedSpeech(fixture.winnerId)).isEqualTo("고친 소감")
            assertThat(storedSpeech(fixture.otherWinnerId)).isEqualTo("다른 당첨자 소감")
        }

        @Test
        @DisplayName("지금 소감과 같은 내용을 다시 보내도 200이고 updated_at이 바뀐다")
        fun `같은 내용을 다시 보내도 updated_at이 바뀐다`() {
            val fixture = saveWinnerFixture()
            register(fixture.winnerId, owner, "같은 소감")
            pinTimestamps(fixture.winnerId)

            register(fixture.winnerId, owner, "같은 소감")

            assertThat(storedSpeech(fixture.winnerId)).isEqualTo("같은 소감")
            assertThat(winnerRow(fixture.winnerId)["updated_at"] as LocalDateTime).isAfter(PINNED_AT)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @MethodSource("com.example.mykku.event.adapter.input.web.EventAcceptanceSpeechControllerTest#acceptedSpeeches")
        @DisplayName("앞뒤 공백·줄바꿈, 정확히 1000자, UTF-16 1000단위의 이모지 소감은 다듬지 않고 그대로 저장하고 응답한다")
        fun `받는 소감은 그대로 저장한다`(speech: String) {
            val fixture = saveWinnerFixture()

            register(fixture.winnerId, owner, speech)

            assertThat(storedSpeech(fixture.winnerId)).isEqualTo(speech)
        }

        @Test
        @DisplayName("소감을 등록하기 전 당첨 행의 소감은 빈 문자열이다")
        fun `등록 전 소감은 빈 문자열이다`() {
            val fixture = saveWinnerFixture()

            assertThat(storedSpeech(fixture.winnerId)).isEmpty()
        }
    }

    @Nested
    @DisplayName("요청 검증")
    inner class Validation {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @MethodSource("com.example.mykku.event.adapter.input.web.EventAcceptanceSpeechControllerTest#rejectedSpeeches")
        @DisplayName("비었거나 공백만 있거나 1000자를 넘는 소감은 400 C101과 검증 메시지이고 DB의 소감은 그대로다")
        fun `받지 않는 소감은 400 C101이다`(speech: String, message: String) {
            val fixture = saveWinnerFixture()
            register(fixture.winnerId, owner, ORIGINAL_SPEECH)

            val response = patchSpeech(fixture.winnerId, owner, speech)

            ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT, message)
            assertThat(storedSpeech(fixture.winnerId)).isEqualTo(ORIGINAL_SPEECH)
        }

        @Test
        @DisplayName("공백만 1000자를 넘게 보내면 두 검증 메시지가 쉼표로 이어진 400 C101이다(이어지는 순서는 보지 않는다)")
        fun `두 검증에 함께 걸리면 두 메시지가 이어진다`() {
            val fixture = saveWinnerFixture()

            val response = patchSpeech(fixture.winnerId, owner, " ".repeat(1001))

            assertThat(response.statusCode).isEqualTo(400)
            assertThat(response.jsonPath().getString("code")).isEqualTo(CommonErrorCode.INVALID_INPUT.code)
            assertThat(response.jsonPath().getString("message").split(", "))
                .containsExactlyInAnyOrder(BLANK_MESSAGE, TOO_LONG_MESSAGE)
        }

        @ParameterizedTest(name = "{displayName} [{0}]")
        @MethodSource("com.example.mykku.event.adapter.input.web.EventAcceptanceSpeechControllerTest#unreadableBodies")
        @DisplayName("필드가 없거나 null이거나 JSON이 깨진 본문은 400 C101 기본 메시지이고 DB의 소감은 그대로다")
        fun `읽을 수 없는 본문은 400 C101이다`(body: String) {
            val fixture = saveWinnerFixture()
            register(fixture.winnerId, owner, ORIGINAL_SPEECH)

            val response = patchRaw(fixture.winnerId, owner, body)

            ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT)
            assertThat(storedSpeech(fixture.winnerId)).isEqualTo(ORIGINAL_SPEECH)
        }

        @Test
        @DisplayName("토큰이 없으면 본문이 틀려도 401 AU201이고 DB의 소감은 그대로다")
        fun `토큰이 없으면 401 AU201이다`() {
            val fixture = saveWinnerFixture()
            register(fixture.winnerId, owner, ORIGINAL_SPEECH)

            val response = RestAssured.given().contentType(ContentType.JSON).body("""{"acceptanceSpeech":""}""")
                .patch(SPEECH_PATH, fixture.winnerId)

            ErrorResponseBytes.assertExact(response, AuthErrorCode.UNAUTHORIZED)
            assertThat(storedSpeech(fixture.winnerId)).isEqualTo(ORIGINAL_SPEECH)
        }

        @Test
        @DisplayName("본문 검증이 당첨 행 확인보다 먼저다 - 없는 winnerId에 빈 소감을 보내면 404가 아니라 400 C101이다")
        fun `본문 검증이 당첨 행 확인보다 먼저다`() {
            saveWinnerFixture()

            val response = patchSpeech(MISSING_WINNER_ID, owner, "")

            ErrorResponseBytes.assertExact(response, CommonErrorCode.INVALID_INPUT, BLANK_MESSAGE)
        }
    }

    @Nested
    @DisplayName("당첨 행과 본인 확인")
    inner class Ownership {

        @ParameterizedTest(name = "{displayName} [{0}]")
        @ValueSource(longs = [MISSING_WINNER_ID, 0L, -1L])
        @DisplayName("없는 winnerId는 0·음수도 404 EV002다")
        fun `없는 winnerId는 404 EV002다`(winnerId: Long) {
            assertDistinctIds(saveWinnerFixture())

            val response = patchSpeech(winnerId, owner, "새 수상 소감")

            ErrorResponseBytes.assertExact(response, EventErrorCode.EVENT_WINNER_NOT_FOUND)
        }

        @Test
        @DisplayName("같은 이벤트의 다른 당첨자·참여자·관계없는 회원이 남의 당첨 행에 보내면 403 EV201이고 DB의 소감은 그대로다")
        fun `남의 당첨 행은 403 EV201이다`() {
            val fixture = saveWinnerFixture()
            assertDistinctIds(fixture)
            register(fixture.winnerId, owner, ORIGINAL_SPEECH)

            listOf(other, bystander, member("stranger")).forEach {
                ErrorResponseBytes.assertExact(patchSpeech(fixture.winnerId, it, "남이 쓴 소감"), NOT_OWNER)
            }

            assertThat(storedSpeech(fixture.winnerId)).isEqualTo(ORIGINAL_SPEECH)
        }

        @Test
        @DisplayName("당첨 회원이 탈퇴해 참여 행의 member_id가 NULL이면 어느 회원이 보내도 403 EV201이고 DB의 소감은 그대로다")
        fun `탈퇴한 당첨자의 당첨 행은 누구에게나 403 EV201이다`() {
            val fixture = saveWinnerFixture()
            register(fixture.winnerId, owner, ORIGINAL_SPEECH)
            withdraw(owner)
            assertThat(participantMemberPk(fixture.winnerId)).isNull()

            listOf(other, bystander).forEach {
                ErrorResponseBytes.assertExact(patchSpeech(fixture.winnerId, it, "탈퇴 뒤 소감"), NOT_OWNER)
            }

            assertThat(storedSpeech(fixture.winnerId)).isEqualTo(ORIGINAL_SPEECH)
        }
    }

    @Nested
    @DisplayName("공개 상태 - 숨긴 이벤트의 당첨 행은 없는 당첨 행과 같다")
    inner class Visibility {

        private lateinit var tester: MemberJpaEntity

        @BeforeEach
        fun saveTester() {
            tester = member("tester")
            markTester(tester.id)
        }

        @Test
        @DisplayName("테스터만 이벤트 - 일반 회원 당첨자는 없는 winnerId와 바이트까지 같은 404 EV002이고, 테스터 당첨자는 200이다")
        fun `테스터만 이벤트`() {
            val fixture = saveWinnerFixture(ContentVisibility.TESTER_ONLY)
            val testerWinnerId = saveWinner(fixture.event, tester)

            assertHidden(patchSpeech(fixture.winnerId, owner, "일반 회원 소감"))
            assertThat(storedSpeech(fixture.winnerId)).isEmpty()
            register(testerWinnerId, tester, "테스터 소감")
            assertThat(storedSpeech(testerWinnerId)).isEqualTo("테스터 소감")
        }

        @Test
        @DisplayName("비공개 이벤트 - 테스터 당첨자와 일반 회원 당첨자 모두 404 EV002이고 DB의 소감은 그대로다")
        fun `비공개 이벤트`() {
            val fixture = saveWinnerFixture(ContentVisibility.PRIVATE)
            val testerWinnerId = saveWinner(fixture.event, tester)

            assertHidden(patchSpeech(testerWinnerId, tester, "테스터 소감"))
            assertHidden(patchSpeech(fixture.winnerId, owner, "일반 회원 소감"))

            assertThat(listOf(storedSpeech(testerWinnerId), storedSpeech(fixture.winnerId))).containsExactly("", "")
        }

        @Test
        @DisplayName("숨김 판정이 본인 확인보다 먼저다 - 숨긴 이벤트의 남의 당첨 행은 403이 아니라 404 EV002다")
        fun `숨김 판정이 본인 확인보다 먼저다`() {
            val fixture = saveWinnerFixture(ContentVisibility.TESTER_ONLY)
            val privateFixture = saveWinnerFixture(ContentVisibility.PRIVATE)

            assertHidden(patchSpeech(fixture.winnerId, other, "남이 쓴 소감"))
            assertHidden(patchSpeech(privateFixture.winnerId, tester, "남이 쓴 소감"))
            ErrorResponseBytes.assertExact(patchSpeech(fixture.winnerId, tester, "남이 쓴 소감"), NOT_OWNER)
        }

        @Test
        @DisplayName("숨겼던 이벤트를 다시 공개하면 그 당첨자는 소감을 등록할 수 있다")
        fun `다시 공개하면 등록할 수 있다`() {
            val fixture = saveWinnerFixture(ContentVisibility.PRIVATE)
            assertHidden(patchSpeech(fixture.winnerId, owner, "숨김 중 소감"))

            jdbcTemplate.update("UPDATE event SET visibility = 'PUBLIC' WHERE id = ?", fixture.eventId)

            register(fixture.winnerId, owner, "공개 뒤 소감")
        }

        private fun assertHidden(response: Response) {
            val missing = patchSpeech(MISSING_WINNER_ID, owner, "없는 당첨 행")
            ErrorResponseBytes.assertExact(missing, EventErrorCode.EVENT_WINNER_NOT_FOUND)
            ErrorResponseBytes.assertExact(response, EventErrorCode.EVENT_WINNER_NOT_FOUND)
        }
    }

    @Nested
    @DisplayName("관리자 당첨자 재지정과 함께")
    inner class Reselection {

        private lateinit var adminSessionId: String
        private lateinit var event: EventJpaEntity

        @BeforeEach
        fun saveEndedEvent() {
            adminSessionId = getAdminSessionId()
            event = saveAnnouncedEvent(ContentVisibility.PUBLIC)
        }

        @Test
        @DisplayName("다른 회원을 넣고 빼도 계속 당첨자인 회원의 winnerId와 소감은 그대로이고, 새 당첨자의 소감은 빈 문자열이다")
        fun `재지정해도 계속 당첨자인 회원의 소감은 그대로다`() {
            putWinners(owner, other)
            val ownerWinnerId = winnerIdOf(owner)
            register(ownerWinnerId, owner, ORIGINAL_SPEECH)

            putWinners(owner, bystander)

            assertThat(winnerIdOf(owner)).isEqualTo(ownerWinnerId)
            assertThat(storedSpeech(ownerWinnerId)).isEqualTo(ORIGINAL_SPEECH)
            assertThat(storedSpeech(winnerIdOf(bystander))).isEmpty()
        }

        @Test
        @DisplayName("현재 동작: 당첨자에서 빠지면 옛 winnerId는 404 EV002이고, 다시 지정되면 새 winnerId에 소감은 빈 문자열이다")
        fun `빠졌다 다시 지정되면 소감은 다시 비어 있다`() {
            putWinners(owner, other)
            val removedWinnerId = winnerIdOf(other)
            register(removedWinnerId, other, ORIGINAL_SPEECH)

            putWinners(owner)
            ErrorResponseBytes.assertExact(patchSpeech(removedWinnerId, other, "빠진 뒤 소감"), WINNER_NOT_FOUND)
            putWinners(owner, other)

            assertThat(winnerIdOf(other)).isNotEqualTo(removedWinnerId)
            assertThat(storedSpeech(winnerIdOf(other))).isEmpty()
        }

        private fun putWinners(vararg members: MemberJpaEntity) {
            RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON)
                .body(mapOf("memberIds" to members.map { it.memberId }, "dryRun" to false))
                .`when`().put("/admin/api/v1/events/{eventId}/winners", event.id)
                .then().statusCode(200)
        }

        private fun winnerIdOf(member: MemberJpaEntity): Long = jdbcTemplate.queryForObject(
            SELECT_WINNER_ID_OF_MEMBER, Long::class.java, event.id, member.id
        )!!
    }

    @Nested
    @DisplayName("경로")
    inner class Routing {

        @Test
        @DisplayName("소감 경로는 이벤트 경로(/{eventId}/winners)와 겹치지 않아, 같은 숫자를 이벤트 ID와 당첨 행 ID로 써도 각자 처리된다")
        fun `소감 경로는 이벤트 경로와 겹치지 않는다`() {
            val fixture = saveWinnerFixture()
            val sameNumber = fixture.winnerId

            RestAssured.given().get("/api/v1/events/{eventId}/winners", sameNumber)
                .then().statusCode(200).body("data.eventId", equalTo(sameNumber.toInt()))

            register(sameNumber, owner, "경로 소감")
            assertThat(storedSpeech(sameNumber)).isEqualTo("경로 소감")
        }

        @Test
        @DisplayName("내 당첨 여부 조회와 당첨자 목록이 주는 winnerId로 등록한다 - 회원·이벤트·참여·당첨 행 ID가 모두 다를 때")
        fun `조회 API가 주는 winnerId로 등록한다`() {
            val fixture = saveWinnerFixture()
            assertDistinctIds(fixture)

            val myStatusWinnerId = RestAssured.given().headers(createAuthHeaders(owner.id))
                .get("/api/v1/events/{eventId}/my-winner-status", fixture.eventId)
                .then().statusCode(200).extract().jsonPath().getLong("data.winnerId")
            val listedWinnerId = RestAssured.given().get("/api/v1/events/{eventId}/winners", fixture.eventId)
                .then().statusCode(200).extract().jsonPath()
                .getLong("data.winners.find { it.memberId == '${owner.memberId}' }.winnerId")

            assertThat(listOf(myStatusWinnerId, listedWinnerId)).containsOnly(fixture.winnerId)
            register(myStatusWinnerId, owner, "흐름 소감")
        }
    }

    @Nested
    @DisplayName("조회 응답 노출(E1) - 등록한 소감은 당첨자 목록·내 당첨 목록의 acceptanceSpeech로 읽는다")
    inner class Exposure {

        @Test
        @DisplayName("당첨자 목록 - 등록한 소감은 그 당첨 행 항목에 등록한 문자열 그대로 나오고, 등록하지 않은 당첨자는 null이 아닌 빈 문자열이다")
        fun `당첨자 목록 항목에 그 당첨 행의 소감이 그대로 나온다`() {
            val fixture = saveWinnerFixture()
            assertDistinctIds(fixture)

            register(fixture.winnerId, owner, RAW_SPEECH)

            assertThat(listedSpeeches(fixture.eventId))
                .isEqualTo(mapOf(fixture.winnerId to RAW_SPEECH, fixture.otherWinnerId to ""))
        }

        @Test
        @DisplayName("내 당첨 목록 - 소감은 내 당첨 행의 것이라 내 행이 이벤트의 첫 행이든 끝 행이든 다른 당첨자 소감이 섞이지 않고, 미등록은 빈 문자열이다")
        fun `내 당첨 목록 항목에 그 이벤트의 내 당첨 행 소감이 나온다`() {
            val ownerLast = saveWinnerFixture()
            val ownerFirst = saveAnnouncedEvent(ContentVisibility.PUBLIC)
            saveWinner(ownerFirst, owner)
            register(saveWinner(ownerFirst, other), other, "다른 당첨자의 다른 소감")
            register(ownerLast.otherWinnerId, other, "다른 당첨자의 소감")
            register(ownerLast.winnerId, owner, "내 소감\n")

            assertThat(myAwardSpeeches(owner))
                .isEqualTo(mapOf(ownerLast.eventId to "내 소감\n", requireNotNull(ownerFirst.id) to ""))
        }

        private fun listedSpeeches(eventId: Long): Map<Long, Any?> = speechesById(
            RestAssured.given().get("/api/v1/events/{eventId}/winners", eventId),
            "data.winners",
            "winnerId"
        )

        private fun myAwardSpeeches(member: MemberJpaEntity): Map<Long, Any?> = speechesById(
            RestAssured.given().headers(createAuthHeaders(member.id)).get("/api/v1/events/my-awards"),
            "data.content",
            "eventId"
        )

        private fun speechesById(response: Response, itemsPath: String, idKey: String): Map<Long, Any?> {
            assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
            val items = response.jsonPath().getList<Map<String, Any?>>(itemsPath)
            val speeches = items.associate { (it.getValue(idKey) as Number).toLong() to it["acceptanceSpeech"] }
            assertThat(speeches).`as`("$idKey 중복 없음").hasSameSizeAs(items)
            return speeches
        }
    }

    private fun saveWinnerFixture(visibility: ContentVisibility = ContentVisibility.PUBLIC): WinnerFixture {
        val event = saveAnnouncedEvent(visibility)
        participate(bystander, event)
        val otherWinnerId = saveWinner(event, other)
        val participation = participate(owner, event)
        val winnerId = saveWinnerRow(event, participation)
        return WinnerFixture(event, requireNotNull(participation.id), winnerId, otherWinnerId)
    }

    private fun assertDistinctIds(fixture: WinnerFixture) {
        assertThat(listOf(owner.id, fixture.eventId, fixture.participationId, fixture.winnerId))
            .doesNotHaveDuplicates()
    }

    private fun saveAnnouncedEvent(visibility: ContentVisibility): EventJpaEntity {
        val now = LocalDateTime.now()
        val event = EventJpaEntity(
            title = "수상 소감 이벤트",
            startedAt = now.minusDays(30),
            expiredAt = now.minusDays(1),
            status = EventStatusType.WINNER_SELECTED,
            thumbnailUrl = "https://example.com/thumbnail.jpg",
            visibility = visibility
        )
        return eventJpaRepository.save(event)
    }

    private fun participate(member: MemberJpaEntity, event: EventJpaEntity): EventParticipationJpaEntity =
        eventParticipationJpaRepository.save(EventParticipationJpaEntity(memberId = member.id, event = event))

    private fun saveWinner(event: EventJpaEntity, member: MemberJpaEntity): Long =
        saveWinnerRow(event, participate(member, event))

    private fun saveWinnerRow(event: EventJpaEntity, participation: EventParticipationJpaEntity): Long {
        val winner = eventWinnerJpaRepository.save(EventWinnerJpaEntity(event = event, participation = participation))
        return requireNotNull(winner.id)
    }

    private fun member(name: String): MemberJpaEntity =
        createAndSaveMember(memberId = name, nickname = name, email = "$name@example.com", socialId = "$name-social")

    private fun patchSpeech(winnerId: Long, member: MemberJpaEntity, speech: String): Response =
        patchRaw(winnerId, member, json(mapOf("acceptanceSpeech" to speech)))

    private fun patchRaw(winnerId: Long, member: MemberJpaEntity, body: String): Response =
        RestAssured.given().headers(createAuthHeaders(member.id)).contentType(ContentType.JSON)
            .body(body.toByteArray(UTF_8)).patch(SPEECH_PATH, winnerId)

    private fun register(winnerId: Long, member: MemberJpaEntity, speech: String) {
        assertSuccess(patchSpeech(winnerId, member, speech), winnerId, speech)
    }

    private fun assertSuccess(response: Response, winnerId: Long, speech: String) {
        val data = mapOf("winnerId" to winnerId, "acceptanceSpeech" to speech)
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        assertThat(response.contentType).isEqualTo("application/json")
        val expected = json(mapOf("message" to SUCCESS_MESSAGE, "data" to data))
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(expected)
    }

    private fun json(value: Any): String = String(Jackson2Mappers.PLAIN.writeValueAsBytes(value), UTF_8)

    private fun pinTimestamps(winnerId: Long) {
        jdbcTemplate.update(
            "UPDATE event_winner SET created_at = ?, updated_at = ? WHERE id = ?", PINNED_AT, PINNED_AT, winnerId
        )
    }

    private fun storedSpeech(winnerId: Long): String? = jdbcTemplate.queryForObject(
        "SELECT acceptance_speech FROM event_winner WHERE id = ?", String::class.java, winnerId
    )

    private fun winnerRow(winnerId: Long): Map<String, Any?> = jdbcTemplate.queryForMap(
        "SELECT acceptance_speech, event_id, participation_id, created_at, updated_at FROM event_winner WHERE id = ?",
        winnerId
    )

    private fun participantMemberPk(winnerId: Long): Long? = jdbcTemplate.queryForObject(
        "SELECT p.member_id FROM event_winner w JOIN event_participation p ON p.id = w.participation_id WHERE w.id = ?",
        Long::class.javaObjectType, winnerId
    )

    private data class WinnerFixture(
        val event: EventJpaEntity,
        val participationId: Long,
        val winnerId: Long,
        val otherWinnerId: Long
    ) {
        val eventId: Long = requireNotNull(event.id)
    }

    companion object {
        private const val SPEECH_PATH = "/api/v1/events/winners/{winnerId}/acceptance-speech"
        private const val SUCCESS_MESSAGE = "수상 소감이 성공적으로 등록되었습니다."
        private const val BLANK_MESSAGE = "수상 소감은 필수입니다"
        private const val TOO_LONG_MESSAGE = "수상 소감은 1000자 이하여야 합니다"
        private const val ORIGINAL_SPEECH = "처음 쓴 소감"
        private const val RAW_SPEECH = "  목록에 나올 소감\n<b>둘째 줄</b> &amp; \uD83D\uDE00 "
        private const val MISSING_WINNER_ID = 999_999L
        private const val SPACER_EVENT_COUNT = 4
        private const val SELECT_WINNER_ID_OF_MEMBER = "SELECT w.id FROM event_winner w " +
            "JOIN event_participation p ON p.id = w.participation_id WHERE w.event_id = ? AND p.member_id = ?"
        private val PINNED_AT: LocalDateTime = LocalDateTime.of(2001, 1, 1, 9, 0)
        private val WINNER_NOT_FOUND = EventErrorCode.EVENT_WINNER_NOT_FOUND
        private val NOT_OWNER = EventErrorCode.NOT_EVENT_WINNER_OWNER

        @JvmStatic
        fun acceptedSpeeches(): List<Arguments> = listOf(
            Arguments.of(named("앞뒤 공백과 줄바꿈", "  새 수상 소감\n")),
            Arguments.of(named("한글 1000자", "가".repeat(1000))),
            Arguments.of(named("이모지 500개(UTF-16 1000단위)", "😀".repeat(500)))
        )

        @JvmStatic
        fun rejectedSpeeches(): List<Arguments> = listOf(
            Arguments.of(named("빈 문자열", ""), BLANK_MESSAGE),
            Arguments.of(named("공백·탭·줄바꿈만", " \t\n "), BLANK_MESSAGE),
            Arguments.of(named("한글 1001자", "가".repeat(1001)), TOO_LONG_MESSAGE),
            Arguments.of(named("이모지 500개와 한 글자(UTF-16 1001단위)", "😀".repeat(500) + "가"), TOO_LONG_MESSAGE)
        )

        @JvmStatic
        fun unreadableBodies(): List<Arguments> = listOf(
            Arguments.of(named("필드 없음", "{}")),
            Arguments.of(named("null", """{"acceptanceSpeech":null}""")),
            Arguments.of(named("깨진 JSON", "{"))
        )
    }
}
