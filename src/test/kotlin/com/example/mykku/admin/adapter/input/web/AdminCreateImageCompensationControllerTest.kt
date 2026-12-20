package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.service.AdminContestService
import com.example.mykku.admin.service.AdminEventService
import com.example.mykku.admin.service.AdminFanNoteService
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.application.dto.CreateContestCommand
import com.example.mykku.contest.application.port.input.CreateContestUseCase
import com.example.mykku.event.application.dto.CreateEventCommand
import com.example.mykku.event.application.port.input.CreateEventUseCase
import com.example.mykku.fannote.application.dto.CreateFanNoteCommand
import com.example.mykku.fannote.application.port.input.CreateFanNoteUseCase
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.util.AopTestUtils
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager

@DisplayName("어드민 생성 - 이미지를 올린 뒤 UseCase·커밋이 실패한 요청과 성공한 요청의 응답 (BUG-22)")
class AdminCreateImageCompensationControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var adminEventService: AdminEventService

    @Autowired
    private lateinit var adminContestService: AdminContestService

    @Autowired
    private lateinit var adminFanNoteService: AdminFanNoteService

    @Test
    @DisplayName("이벤트 생성 성공 - 응답 JSON은 업로드 URL·저장 id와 소수 초가 있는 createdAt을 담은 develop 바이트 그대로다")
    fun `이벤트 생성 성공 응답 바이트`() {
        val response = postAdmin(EVENTS, EVENT_PARTS + ("description" to "설명"), EVENT_FILES)

        val urls = testImageUploadService.uploadedUrls
        val expected = """{"message":"이벤트가 성공적으로 생성되었습니다.","data":{"id":${singleId("event")},""" +
            """"title":"이벤트","subTitle":null,"description":"설명","startedAt":"2026-08-01T00:00:00",""" +
            """"expiredAt":"2026-09-01T00:00:00","thumbnailUrl":"${urls[0]}","images":[{"url":"${urls[1]}",""" +
            """"orderIndex":0},{"url":"${urls[2]}","orderIndex":1}],"createdAt":"${fractionalCreatedAt(response)}"}}"""
        assertOkBody(response, expected)
        assertThat(testImageUploadService.deletedUrls).isEmpty()
    }

    @Test
    @DisplayName("공모전 생성 성공 - 응답 JSON은 업로드 URL·저장 id·태그와 소수 초가 있는 createdAt을 담은 develop 바이트 그대로다")
    fun `공모전 생성 성공 응답 바이트`() {
        val response = postAdmin(CONTESTS, CONTEST_PARTS + ("description" to "설명"), CONTEST_FILES)

        val urls = testImageUploadService.uploadedUrls
        val expected = """{"message":"공모전이 성공적으로 생성되었습니다.","data":{"id":${singleId("contest")},""" +
            """"title":"공모전","subTitle":null,"description":"설명","startedAt":"2026-08-01T00:00:00",""" +
            """"expiredAt":"2026-09-01T00:00:00","thumbnailUrl":"${urls[0]}","images":[{"url":"${urls[1]}",""" +
            """"orderIndex":0}],"tags":["태그A"],"createdAt":"${fractionalCreatedAt(response)}"}}"""
        assertOkBody(response, expected)
        assertThat(testImageUploadService.deletedUrls).isEmpty()
    }

    @Test
    @DisplayName("덕질노트 생성 성공 - 응답 JSON은 업로드 URL·저장 id·쪽 번호를 담은 develop 바이트 그대로다")
    fun `덕질노트 생성 성공 응답 바이트`() {
        val response = postAdmin(FAN_NOTES, FAN_NOTE_PARTS + ("content" to "본문"), FAN_NOTE_FILES)

        val urls = testImageUploadService.uploadedUrls
        val expected = """{"message":"팬노트가 생성되었습니다","data":{"id":${singleId("fan_note")},""" +
            """"title":"덕질노트","subtitle":null,"content":"본문","productionDate":"2026-08-01",""" +
            """"coverImageUrl":"${urls[0]}","pages":[{"pageNumber":1,"imageUrl":"${urls[1]}"},""" +
            """{"pageNumber":2,"imageUrl":"${urls[2]}"}]}}"""
        assertOkBody(response, expected)
        assertThat(testImageUploadService.deletedUrls).isEmpty()
    }

    @Test
    @DisplayName("이벤트 생성 - 이미지 3장을 올린 뒤 UseCase의 TEXT 길이 검사가 실패하면 400 C101 길이 메시지이고 이벤트 행이 없다")
    fun `이벤트 생성 UseCase 실패 응답`() {
        val response = postAdmin(EVENTS, EVENT_PARTS + ("description" to TOO_LONG_TEXT), EVENT_FILES)

        assertTextTooLongBody(response, DESCRIPTION_TOO_LONG)
        assertThat(testImageUploadService.uploadedUrls).hasSize(EVENT_FILES.size)
        assertThat(countRows("event") + countRows("event_image")).isZero()
    }

    @Test
    @DisplayName("공모전 생성 - 이미지 2장을 올린 뒤 UseCase의 TEXT 길이 검사가 실패하면 400 C101 길이 메시지이고 공모전 행이 없다")
    fun `공모전 생성 UseCase 실패 응답`() {
        val response = postAdmin(CONTESTS, CONTEST_PARTS + ("description" to TOO_LONG_TEXT), CONTEST_FILES)

        assertTextTooLongBody(response, DESCRIPTION_TOO_LONG)
        assertThat(testImageUploadService.uploadedUrls).hasSize(CONTEST_FILES.size)
        assertThat(countRows("contest") + countRows("contest_image") + countRows("contest_tag")).isZero()
    }

    @Test
    @DisplayName("덕질노트 생성 - 이미지 3장을 올린 뒤 UseCase의 TEXT 길이 검사가 실패하면 400 C101 길이 메시지이고 덕질노트 행이 없다")
    fun `덕질노트 생성 UseCase 실패 응답`() {
        val response = postAdmin(FAN_NOTES, FAN_NOTE_PARTS + ("content" to TOO_LONG_TEXT), FAN_NOTE_FILES)

        assertTextTooLongBody(response, CONTENT_TOO_LONG)
        assertThat(testImageUploadService.uploadedUrls).hasSize(FAN_NOTE_FILES.size)
        assertThat(countRows("fan_note") + countRows("fan_note_page")).isZero()
    }

    @Test
    @DisplayName("이벤트 생성 - UseCase는 끝났지만 커밋 직전 동기화가 실패하면 500 C402 그대로이고 이벤트 행이 없다")
    fun `이벤트 생성 커밋 시점 실패 응답`() {
        val response = withFailingCommit(adminEventService, "createEventUseCase", ::failingCommitEvent) {
            postAdmin(EVENTS, EVENT_PARTS + ("description" to "설명"), EVENT_FILES)
        }

        assertErrorBody(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(testImageUploadService.uploadedUrls).hasSize(EVENT_FILES.size)
        assertThat(countRows("event") + countRows("event_image")).isZero()
    }

    @Test
    @DisplayName("공모전 생성 - UseCase는 끝났지만 커밋 직전 동기화가 실패하면 500 C402 그대로이고 공모전 행이 없다")
    fun `공모전 생성 커밋 시점 실패 응답`() {
        val response = withFailingCommit(adminContestService, "createContestUseCase", ::failingCommitContest) {
            postAdmin(CONTESTS, CONTEST_PARTS + ("description" to "설명"), CONTEST_FILES)
        }

        assertErrorBody(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(testImageUploadService.uploadedUrls).hasSize(CONTEST_FILES.size)
        assertThat(countRows("contest") + countRows("contest_image") + countRows("contest_tag")).isZero()
    }

    @Test
    @DisplayName("덕질노트 생성 - UseCase는 끝났지만 커밋 직전 동기화가 실패하면 500 C402 그대로이고 덕질노트 행이 없다")
    fun `덕질노트 생성 커밋 시점 실패 응답`() {
        val response = withFailingCommit(adminFanNoteService, "createFanNoteUseCase", ::failingCommitFanNote) {
            postAdmin(FAN_NOTES, FAN_NOTE_PARTS + ("content" to "본문"), FAN_NOTE_FILES)
        }

        assertErrorBody(response, CommonErrorCode.INTERNAL_SERVER_ERROR)
        assertThat(testImageUploadService.uploadedUrls).hasSize(FAN_NOTE_FILES.size)
        assertThat(countRows("fan_note") + countRows("fan_note_page")).isZero()
    }

    @Test
    @DisplayName("이벤트·공모전·덕질노트 생성 - UseCase의 TEXT 길이 검사가 실패해 롤백되면 이 요청이 올린 이미지를 모두 한 번에 지운다")
    fun `UseCase 실패로 롤백되면 올린 이미지 보상 삭제`() {
        val requests = listOf(
            Triple(EVENTS, EVENT_PARTS + ("description" to TOO_LONG_TEXT), EVENT_FILES),
            Triple(CONTESTS, CONTEST_PARTS + ("description" to TOO_LONG_TEXT), CONTEST_FILES),
            Triple(FAN_NOTES, FAN_NOTE_PARTS + ("content" to TOO_LONG_TEXT), FAN_NOTE_FILES)
        )

        requests.forEach { (path, texts, files) -> assertCompensated(postAdmin(path, texts, files)) }
    }

    @Test
    @DisplayName("이벤트·공모전·덕질노트 생성 - 커밋 직전 동기화가 실패해 롤백되면 이 요청이 올린 이미지를 모두 지운다")
    fun `커밋 시점 실패로 롤백되면 올린 이미지 보상 삭제`() {
        assertCompensated(withFailingCommit(adminEventService, "createEventUseCase", ::failingCommitEvent) {
            postAdmin(EVENTS, EVENT_PARTS + ("description" to "설명"), EVENT_FILES)
        })
        assertCompensated(withFailingCommit(adminContestService, "createContestUseCase", ::failingCommitContest) {
            postAdmin(CONTESTS, CONTEST_PARTS + ("description" to "설명"), CONTEST_FILES)
        })
        assertCompensated(withFailingCommit(adminFanNoteService, "createFanNoteUseCase", ::failingCommitFanNote) {
            postAdmin(FAN_NOTES, FAN_NOTE_PARTS + ("content" to "본문"), FAN_NOTE_FILES)
        })
    }

    @Test
    @DisplayName("이벤트·공모전·덕질노트 생성 - 커밋되면 올린 이미지를 지우지 않는다")
    fun `커밋되면 보상 삭제 없음`() {
        postAdmin(EVENTS, EVENT_PARTS + ("description" to "설명"), EVENT_FILES).then().statusCode(200)
        postAdmin(CONTESTS, CONTEST_PARTS + ("description" to "설명"), CONTEST_FILES).then().statusCode(200)
        postAdmin(FAN_NOTES, FAN_NOTE_PARTS + ("content" to "본문"), FAN_NOTE_FILES).then().statusCode(200)

        val uploaded = EVENT_FILES.size + CONTEST_FILES.size + FAN_NOTE_FILES.size
        assertThat(testImageUploadService.uploadedUrls).hasSize(uploaded)
        assertThat(awaitDeletedImageUrls()).isEmpty()
    }

    private fun assertCompensated(response: Response) {
        assertThat(response.statusCode).isIn(400, 500)
        val uploaded = testImageUploadService.uploadedUrls
        assertThat(uploaded).isNotEmpty()
        assertThat(testImageUploadService.deleteAllCalls.map { it.urls }).containsExactly(uploaded)
        testImageUploadService.reset()
    }

    private fun failingCommitEvent(original: CreateEventUseCase): CreateEventUseCase =
        object : CreateEventUseCase {
            override fun execute(command: CreateEventCommand) =
                original.execute(command).also { failBeforeCommit() }
        }

    private fun failingCommitContest(original: CreateContestUseCase): CreateContestUseCase =
        object : CreateContestUseCase {
            override fun execute(command: CreateContestCommand) =
                original.execute(command).also { failBeforeCommit() }
        }

    private fun failingCommitFanNote(original: CreateFanNoteUseCase): CreateFanNoteUseCase =
        object : CreateFanNoteUseCase {
            override fun execute(command: CreateFanNoteCommand) =
                original.execute(command).also { failBeforeCommit() }
        }

    private fun failBeforeCommit() {
        TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
            override fun beforeCommit(readOnly: Boolean) = throw IllegalStateException(COMMIT_FAILURE)
        })
    }

    private inline fun <reified T : Any> withFailingCommit(
        service: Any,
        field: String,
        failing: (T) -> T,
        request: () -> Response
    ): Response {
        val target = AopTestUtils.getUltimateTargetObject<Any>(service)
        val original = ReflectionTestUtils.getField(target, field) as T
        ReflectionTestUtils.setField(target, field, failing(original))
        try {
            return request()
        } finally {
            ReflectionTestUtils.setField(target, field, original)
        }
    }

    private fun postAdmin(path: String, texts: Map<String, String>, files: List<String>): Response {
        val spec = RestAssured.given().sessionId(getAdminSessionId()).contentType(MULTIPART_FORM_DATA)
        texts.forEach { (name, value) -> spec.multiPart(textPart(name, value)) }
        files.forEachIndexed { index, name -> spec.multiPart(name, "image$index.jpg", ByteArray(10), "image/jpeg") }
        return spec.post(path)
    }

    private fun textPart(name: String, value: String) =
        MultiPartSpecBuilder(value).controlName(name).charset(Charsets.UTF_8).build()

    private fun fractionalCreatedAt(response: Response): String {
        val createdAt = response.jsonPath().getString("data.createdAt")
        assertThat(createdAt).matches(FRACTIONAL_LOCAL_DATE_TIME)
        return createdAt
    }

    private fun assertOkBody(response: Response, expected: String) {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private fun assertErrorBody(response: Response, errorCode: CommonErrorCode) {
        val expected = """{"code":"${errorCode.code}","message":"${errorCode.message}"}"""
        assertThat(response.statusCode).isEqualTo(errorCode.status.value())
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private fun assertTextTooLongBody(response: Response, message: String) {
        val expected = """{"code":"${CommonErrorCode.INVALID_INPUT.code}","message":"$message"}"""
        assertThat(response.statusCode).isEqualTo(400)
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private fun singleId(table: String): Long = jdbcTemplate.queryForObject("SELECT id FROM $table", Long::class.java)!!

    private fun countRows(table: String): Int =
        jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $table", Int::class.java)!!

    private companion object {
        const val EVENTS = "/admin/api/v1/events"
        const val CONTESTS = "/admin/api/v1/contests"
        const val FAN_NOTES = "/admin/api/v1/fannotes"
        const val MULTIPART_FORM_DATA = "multipart/form-data"
        const val COMMIT_FAILURE = "커밋 직전 동기화 실패"
        const val FRACTIONAL_LOCAL_DATE_TIME = """\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{1,9}"""
        const val DESCRIPTION_TOO_LONG = "설명은 UTF-8 65535바이트 이하여야 합니다"
        const val CONTENT_TOO_LONG = "내용은 UTF-8 65535바이트 이하여야 합니다"
        val TOO_LONG_TEXT = "a".repeat(70_000)
        val PERIOD = mapOf("startedAt" to "2026-08-01T00:00:00", "expiredAt" to "2026-09-01T00:00:00")
        val EVENT_PARTS = PERIOD + ("title" to "이벤트")
        val CONTEST_PARTS = PERIOD + mapOf("title" to "공모전", "tags" to "태그A")
        val FAN_NOTE_PARTS = mapOf("title" to "덕질노트", "productionDate" to "2026-08-01")
        val EVENT_FILES = listOf("thumbnailImage", "images", "images")
        val CONTEST_FILES = listOf("thumbnailImage", "images")
        val FAN_NOTE_FILES = listOf("coverImage", "pageImages", "pageImages")
    }
}
