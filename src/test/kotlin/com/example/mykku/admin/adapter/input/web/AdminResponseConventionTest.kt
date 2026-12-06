package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import java.time.Duration
import java.time.LocalDateTime

@DisplayName("어드민 API 응답 관례 현재 동작 고정 - 생성 상태·삭제 data·수상자 지정 메서드·데일리 메시지 생성 응답 바이트 (READ-02)")
class AdminResponseConventionTest : BaseControllerTest() {

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("생성 응답 상태 - 지금은 칭호 생성·칭호 부여만 201이고 게시판·데일리 메시지·콘테스트·이벤트·덕질노트 생성은 200이다")
    fun `지금 생성 응답 상태는 칭호 생성·부여만 201이고 나머지 생성은 200이다`() {
        val role = roleJpaRepository.save(RoleJpaEntity(name = "부여칭호", description = "설명"))
        val member = createAndSaveMember()

        assertThat(json().body(ROLE_BODY).post(ROLES).statusCode).isEqualTo(201)
        assertThat(json().post("$ROLES/${role.id}/members/${member.id}").statusCode).isEqualTo(201)
        assertThat(otherCreations().map { it.statusCode }).containsExactly(200, 200, 200, 200, 200)
    }

    @Test
    @DisplayName("삭제 응답 본문 - 지금은 칭호 삭제만 data가 {}이고 게시판·데일리 메시지 삭제는 data가 null이다")
    fun `지금 칭호 삭제만 data가 빈 객체이고 게시판·데일리 메시지 삭제는 null이다`() {
        val role = roleJpaRepository.save(RoleJpaEntity(name = "삭제칭호", description = "설명"))
        val boardId = createdId(multipart(BOARDS, BOARD_PARTS, listOf("logo")))
        val dailyMessageId = createdId(json().body(dailyMessageBody()).post(DAILY_MESSAGES))

        assertOkBody(admin().delete("$ROLES/${role.id}"), """{"message":"칭호 삭제 성공","data":{}}""")
        assertOkBody(admin().delete("$BOARDS/$boardId"), """{"message":"게시판이 삭제되었습니다","data":null}""")
        assertOkBody(
            admin().delete("$DAILY_MESSAGES/$dailyMessageId"),
            """{"message":"데일리 메시지가 삭제되었습니다","data":null}"""
        )
    }

    @Test
    @DisplayName("삭제 응답 본문 - 지금은 콘테스트·이벤트·덕질노트 삭제도 data가 null이다")
    fun `지금 콘테스트·이벤트·덕질노트 삭제는 data가 null이다`() {
        val contestId = createdId(multipart(CONTESTS, CONTEST_PARTS, CONTEST_FILES))
        val eventId = createdId(multipart(EVENTS, EVENT_PARTS, EVENT_FILES))
        val fanNoteId = createdId(multipart(FAN_NOTES, FAN_NOTE_PARTS, FAN_NOTE_FILES))

        assertOkBody(admin().delete("$CONTESTS/$contestId"), """{"message":"콘테스트가 삭제되었습니다","data":null}""")
        assertOkBody(admin().delete("$EVENTS/$eventId"), """{"message":"이벤트가 삭제되었습니다","data":null}""")
        assertOkBody(admin().delete("$FAN_NOTES/$fanNoteId"), """{"message":"팬노트가 삭제되었습니다","data":null}""")
    }

    @Test
    @DisplayName("수상자 지정 메서드 - 지금 콘테스트 /winners에 PUT, 이벤트 /winners에 POST를 보내면 405 C202다")
    fun `지금 콘테스트 수상자 지정에 PUT, 이벤트 당첨자 지정에 POST를 쓰면 405 C202다`() {
        assertMethodNotAllowed(json().put("$CONTESTS/$ANY_ID/winners"))
        assertMethodNotAllowed(json().post("$EVENTS/$ANY_ID/winners"))
    }

    @Test
    @DisplayName("데일리 메시지 생성 응답 - 지금 바이트는 data의 id·title·content·date·createdAt 순서이고 createdAt은 저장한 행의 생성 시각이다")
    fun `지금 데일리 메시지 생성 응답 바이트`() {
        val response = json().body(dailyMessageBody()).post(DAILY_MESSAGES)

        val id = createdId(response)
        val createdAt = response.jsonPath().getString("data.createdAt")
        val expected = """{"message":"데일리 메시지가 생성되었습니다","data":{"id":$id,""" +
            """"title":"오늘의 덕담","content":"덕질 파이팅","date":"2026-08-22","createdAt":"$createdAt"}}"""
        assertOkBody(response, expected)
        assertThat(Duration.between(storedCreatedAt(id), LocalDateTime.parse(createdAt)).abs()).isLessThan(ONE_MICRO)
    }

    private fun admin(): RequestSpecification = RestAssured.given().sessionId(adminSessionId)

    private fun json(): RequestSpecification = admin().contentType(ContentType.JSON)

    private fun otherCreations(): List<Response> = listOf(
        multipart(BOARDS, BOARD_PARTS, listOf("logo")),
        json().body(dailyMessageBody()).post(DAILY_MESSAGES),
        multipart(CONTESTS, CONTEST_PARTS, CONTEST_FILES),
        multipart(EVENTS, EVENT_PARTS, EVENT_FILES),
        multipart(FAN_NOTES, FAN_NOTE_PARTS, FAN_NOTE_FILES)
    )

    private fun multipart(path: String, texts: Map<String, String>, files: List<String>): Response {
        val spec = admin().contentType(MULTIPART_FORM_DATA)
        texts.forEach { (name, value) -> spec.multiPart(textPart(name, value)) }
        files.forEachIndexed { index, name -> spec.multiPart(name, "image$index.jpg", ByteArray(10), "image/jpeg") }
        return spec.post(path)
    }

    private fun textPart(name: String, value: String) =
        MultiPartSpecBuilder(value).controlName(name).charset(Charsets.UTF_8).build()

    private fun createdId(response: Response): Long {
        assertThat(response.statusCode).isEqualTo(200)
        return response.jsonPath().getLong("data.id")
    }

    private fun storedCreatedAt(id: Long): LocalDateTime = dailyMessageJpaRepository.findById(id).get().createdAt

    private fun dailyMessageBody(): Map<String, String> =
        mapOf("title" to "오늘의 덕담", "content" to "덕질 파이팅", "date" to "2026-08-22")

    private fun assertMethodNotAllowed(response: Response) {
        val errorCode = CommonErrorCode.METHOD_NOT_ALLOWED
        assertThat(response.statusCode).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED.value())
        assertJsonBytes(response, """{"code":"${errorCode.code}","message":"${errorCode.message}"}""")
    }

    private fun assertOkBody(response: Response, expected: String) {
        assertThat(response.statusCode).isEqualTo(200)
        assertJsonBytes(response, expected)
    }

    private fun assertJsonBytes(response: Response, expected: String) {
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private companion object {
        const val ROLES = "/admin/api/v1/roles"
        const val BOARDS = "/admin/api/v1/boards"
        const val DAILY_MESSAGES = "/admin/api/v1/dailymessages"
        const val CONTESTS = "/admin/api/v1/contests"
        const val EVENTS = "/admin/api/v1/events"
        const val FAN_NOTES = "/admin/api/v1/fannotes"
        const val MULTIPART_FORM_DATA = "multipart/form-data"
        const val ANY_ID = 1L
        val ONE_MICRO: Duration = Duration.ofNanos(1_000)
        val ROLE_BODY = mapOf("name" to "새칭호", "description" to "설명")
        val PERIOD = mapOf("startedAt" to "2026-08-01T00:00:00", "expiredAt" to "2026-09-01T00:00:00")
        val BOARD_PARTS = mapOf("title" to "규약게시판")
        val CONTEST_PARTS = PERIOD + mapOf("title" to "공모전", "tags" to "태그A")
        val EVENT_PARTS = PERIOD + ("title" to "이벤트")
        val FAN_NOTE_PARTS = mapOf("title" to "덕질노트", "productionDate" to "2026-08-01")
        val CONTEST_FILES = listOf("thumbnailImage", "images")
        val EVENT_FILES = listOf("thumbnailImage", "images", "images")
        val FAN_NOTE_FILES = listOf("coverImage", "pageImages", "pageImages")
    }
}
