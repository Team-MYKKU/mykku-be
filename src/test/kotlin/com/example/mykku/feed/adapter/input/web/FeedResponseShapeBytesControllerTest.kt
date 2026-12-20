package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.util.ByteGolden
import com.example.mykku.util.FeedFixtureRows
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.specification.MultiPartSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("피드 응답 바이트 현재 동작 - 칭호 없는 작성자·이미지와 태그 없음 (P00d에 없는 실경로, MAINT-41 기준)")
class FeedResponseShapeBytesControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val rows by lazy { FeedFixtureRows(jdbcTemplate) }

    @Test
    @DisplayName("상세 - 칭호 없는 작성자의 이미지·태그 없는 피드는 author.role이 null, images·tags가 빈 배열이고 응답 바이트는 기준 골든과 같다")
    fun `상세 - 칭호 없는 작성자와 이미지 태그 없음`() {
        val author = createAndSaveMember("plainauthor", "칭호없음", "plain@example.com", "plain", profileImage = PROFILE)
        val feedId = rows.feed(createAndSaveBoard(title = "상세 게시판").id!!, author.id)
        rows.execute(UPDATE_FEED, "칭호 없는 글", "이미지도 태그도 없다", CREATED_AT, UPDATED_AT, feedId)

        val bytes = RestAssured.given().`when`().get("/api/v1/feeds/{feedId}", feedId)
            .then().statusCode(200).extract().asByteArray()

        ByteGolden.assertSame("p41a/feed-detail-author-without-role.json", String(bytes, UTF_8))
    }

    @Test
    @DisplayName("작성 - 이미지·태그 없이 작성하면 images·tags가 빈 배열이고 응답 바이트는 기준 골든과 같다(createdAt 값만 가림)")
    fun `작성 - 이미지 태그 없음`() {
        val author = createAndSaveMember("createauthor", "작성자", "create@example.com", "create", profileImage = PROFILE)
        val boardId = createAndSaveBoard(title = "작성 게시판").id!!
        val json = """{"title":"이미지 없는 새 글","content":"태그도 없다","boardId":$boardId}"""

        val bytes = RestAssured.given().headers(createAuthHeaders(author.id)).contentType(ContentType.MULTIPART)
            .multiPart(jsonPart(json))
            .`when`().post("/api/v1/feeds").then().statusCode(200).extract().asByteArray()

        ByteGolden.assertSame("p41a/feed-create-without-images-tags.json", maskCreatedAt(String(bytes, UTF_8)))
    }

    private fun jsonPart(json: String): MultiPartSpecification =
        MultiPartSpecBuilder(json).controlName("request").mimeType("application/json").charset(UTF_8).build()

    private fun maskCreatedAt(body: String): String {
        assertThat(CREATED_AT_VALUE.findAll(body).count()).isEqualTo(1)
        return CREATED_AT_VALUE.replace(body, "\"createdAt\":\"<LDT>\"")
    }

    private companion object {
        const val PROFILE = "https://cdn.example.com/profile/author.png"
        const val CREATED_AT = "2001-04-01 10:00:00.123456"
        const val UPDATED_AT = "2001-04-01 11:00:00.5"
        const val UPDATE_FEED = "UPDATE feed SET title = ?, content = ?, created_at = ?, updated_at = ? WHERE id = ?"
        val CREATED_AT_VALUE = Regex(""""createdAt":"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?"""")
    }
}
