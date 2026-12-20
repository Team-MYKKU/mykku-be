package com.example.mykku.image

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.config.ImageCompensationAsyncConfig
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.feed.exception.FeedErrorCode
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.util.LogCapture
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.task.TaskExecutor
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.test.util.ReflectionTestUtils
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@DisplayName("보상 삭제 실행기가 가득 찬 동안 - 실패 응답 바이트가 그대로이고 피드 삭제의 이미지 정리는 따로 돈다 (BUG-22 부록 A)")
class ImageCompensationSaturationControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var imageCompensator: ImageCompensator

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    private lateinit var original: TaskExecutor
    private val release = CountDownLatch(1)
    private val saturated = ImageCompensationAsyncConfig().imageCompensationExecutor().apply { initialize() }

    @BeforeEach
    fun saturateCompensationExecutor() {
        repeat(saturated.maxPoolSize + saturated.queueCapacity) {
            saturated.execute { release.await(30, TimeUnit.SECONDS) }
        }
        original = ReflectionTestUtils.getField(imageCompensator, EXECUTOR_FIELD) as TaskExecutor
        ReflectionTestUtils.setField(imageCompensator, EXECUTOR_FIELD, saturated)
    }

    @AfterEach
    fun restoreCompensationExecutor() {
        ReflectionTestUtils.setField(imageCompensator, EXECUTOR_FIELD, original)
        release.countDown()
        saturated.shutdown()
    }

    @Test
    fun `피드 작성 FD107 응답은 바이트 그대로이고 보상 삭제는 버려지며 WARN을 남긴다`() {
        val member = createAndSaveMember()
        val json = """{"title":"새 피드","content":"본문","boardId":${createAndSaveBoard().id},"tags":["ㅋㅋ"]}"""

        val (response, warnings) = whileCapturingDrops { postFeed(member.id, json) }

        assertErrorBody(response, FeedErrorCode.TAG_INVALID_FORMAT)
        assertThat(warnings).singleElement().asString().contains("가득 차")
        assertThat(testImageUploadService.deletedUrls).isEmpty()
    }

    @Test
    fun `프로필 수정 MB102 응답은 바이트 그대로이고 보상 삭제는 버려진다`() {
        val member = createAndSaveMember()

        val (response, warnings) = whileCapturingDrops { patchProfile(member.id, "닉네임!") }

        assertErrorBody(response, MemberErrorCode.MEMBER_NICKNAME_INVALID_FORMAT)
        assertThat(warnings).singleElement().asString().contains("가득 차")
        assertThat(testImageUploadService.deletedUrls).isEmpty()
    }

    @Test
    fun `어드민 이벤트 생성 UseCase의 TEXT 길이 검사 실패 응답은 400 C101 길이 메시지이고 보상 삭제는 버려진다`() {
        val (response, warnings) = whileCapturingDrops { postFailingEvent() }

        assertThat(response.statusCode).isEqualTo(400)
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8))
            .isEqualTo("""{"code":"C101","message":"설명은 UTF-8 65535바이트 이하여야 합니다"}""")
        assertThat(warnings).singleElement().asString().contains("가득 차")
        assertThat(testImageUploadService.uploadedUrls).hasSize(2)
        assertThat(testImageUploadService.deletedUrls).isEmpty()
    }

    @Test
    fun `피드 삭제는 지금처럼 200이고 커밋 뒤 정리 실행기가 그 피드의 이미지를 지운다`() {
        val member = createAndSaveMember()
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "삭제할 피드", content = "본문", member = member, board = createAndSaveBoard())
        )
        val images = createAndSaveFeedImages(feed, "a.jpg", "b.jpg")

        RestAssured.given().header(HttpHeaders.AUTHORIZATION, getBearerToken(member.id))
            .delete("/api/v1/feeds/{feedId}", feed.id).then().statusCode(200)

        assertThat(awaitDeletedImageUrls()).containsExactlyInAnyOrderElementsOf(images)
    }

    private fun <T> whileCapturingDrops(request: () -> T): Pair<T, List<String>> =
        LogCapture(ImageCompensationAsyncConfig::class.java).use { logs -> request() to logs.messages(Level.WARN) }

    private fun postFeed(memberPk: Long, json: String): Response =
        RestAssured.given().headers(createAuthHeaders(memberPk)).contentType(ContentType.MULTIPART)
            .multiPart(jsonPart(json, "UTF-8")).multiPart(MultipartParts.image("images")).post("/api/v1/feeds")

    private fun patchProfile(memberPk: Long, nickname: String): Response =
        RestAssured.given().header(HttpHeaders.AUTHORIZATION, getBearerToken(memberPk))
            .contentType(ContentType.MULTIPART).multiPart(jsonPart("""{"nickname":"$nickname"}""", "UTF-8"))
            .multiPart("profileImage", "p.jpg", "image".toByteArray(), "image/jpeg").patch("/api/v1/members/me")

    private fun postFailingEvent(): Response {
        val spec = RestAssured.given().sessionId(getAdminSessionId()).contentType("multipart/form-data")
        EVENT_TEXTS.forEach { (name, value) -> spec.multiPart(textPart(name, value)) }
        listOf("thumbnailImage", "images").forEach { spec.multiPart(it, "$it.jpg", ByteArray(10), "image/jpeg") }
        return spec.post("/admin/api/v1/events")
    }

    private fun jsonPart(json: String, charset: String) = MultiPartSpecBuilder(json).controlName("request")
        .mimeType(MediaType.APPLICATION_JSON_VALUE).charset(charset).build()

    private fun textPart(name: String, value: String) =
        MultiPartSpecBuilder(value).controlName(name).charset(Charsets.UTF_8).build()

    private fun assertErrorBody(response: Response, errorCode: DomainErrorCode) {
        val expected = """{"code":"${errorCode.code}","message":"${errorCode.message}"}"""
        assertThat(response.statusCode).isEqualTo(errorCode.status.value())
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private companion object {
        const val EXECUTOR_FIELD = "imageCompensationExecutor"
        val EVENT_TEXTS = mapOf(
            "title" to "이벤트",
            "description" to "a".repeat(70_000),
            "startedAt" to "2026-08-01T00:00:00",
            "expiredAt" to "2026-09-01T00:00:00"
        )
    }
}
