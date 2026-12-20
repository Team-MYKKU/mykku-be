package com.example.mykku.feed.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.util.ByteGolden
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.MultipartParts
import io.restassured.RestAssured
import io.restassured.builder.MultiPartSpecBuilder
import io.restassured.http.ContentType
import io.restassured.specification.MultiPartSpecification
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("피드 수정 응답 바이트 현재 동작 - 수정 전 updatedAt·기존 게시판·정규화 태그 순서·차단 반영 commentCount·isLiked (MAINT-40 기준)")
class FeedUpdateResponseBytesControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val rows by lazy { FeedFixtureRows(jdbcTemplate) }
    private var ownerPk = 0L
    private var feedId = 0L
    private var otherBoardId = 0L

    @BeforeEach
    fun setUp() {
        val role = roleJpaRepository.save(RoleJpaEntity(name = "바이트 칭호", description = "칭호 설명"))
        ownerPk = saveOwner(role)
        val likerPk = createAndSaveMember("byteliker", "좋아요회원", "liker@example.com", "liker").id
        val blockedPk = createAndSaveMember("byteblocked", "차단회원", "blocked@example.com", "blocked").id
        feedId = seedFeed(createAndSaveBoard(title = "원래 게시판").id!!)
        otherBoardId = createAndSaveBoard(title = "다른 게시판").id!!
        seedChildren(likerPk, blockedPk)
    }

    @Test
    @DisplayName("제목·본문·태그·이미지를 함께 바꾸고 다른 boardId를 보내도 응답 바이트는 기준 골든과 같다")
    fun `전체 수정 응답 바이트`() {
        val request = """{"title":"수정 제목","content":"수정 본문","boardId":$otherBoardId,""" +
            """"tags":[" 공모 ","새태그","공모",""],"deleteImageIds":[2]}"""

        val body = patch(request, MultipartParts.image("images", "new.png"))

        ByteGolden.assertSame("p40a/feed-update-all.json", UPLOAD_SEQUENCE.replace(body, "test-image-<N>"))
    }

    @Test
    @DisplayName("본문만 바꾸고 tags를 보내지 않으면 응답 태그는 기존 태그 조회 순서이고 응답 바이트는 기준 골든과 같다")
    fun `태그 생략 수정 응답 바이트`() {
        val body = patch("""{"content":"본문만 수정"}""")

        ByteGolden.assertSame("p40a/feed-update-tags-omitted.json", body)
    }

    private fun saveOwner(role: RoleJpaEntity): Long =
        createAndSaveMember("byteowner", "작성자", "owner@example.com", "owner", role = role, profileImage = PROFILE).id

    private fun seedFeed(boardId: Long): Long {
        val id = rows.feed(boardId, ownerPk)
        rows.execute(UPDATE_FEED, "원래 제목", "원래 본문", CREATED_AT, UPDATED_AT, id)
        rows.image(id, "old-1.jpg")
        rows.image(id, "old-2.jpg")
        rows.tag(id, "기존")
        rows.tag(id, "공모")
        return id
    }

    private fun seedChildren(likerPk: Long, blockedPk: Long) {
        rows.execute(INSERT_CONTEST_TAG, "공모", rows.contest("공모 콘테스트"))
        rows.feedLike(feedId, ownerPk)
        rows.feedLike(feedId, likerPk)
        rows.comment(feedId, null, likerPk)
        rows.comment(feedId, rows.comment(feedId, null, blockedPk), likerPk)
        rows.execute(INSERT_BLOCK, ownerPk, blockedPk)
    }

    private fun patch(json: String, vararg images: MultiPartSpecification): String {
        val spec = RestAssured.given().headers(createAuthHeaders(ownerPk)).contentType(ContentType.MULTIPART)
            .multiPart(jsonPart(json))
        images.forEach { spec.multiPart(it) }
        val bytes = spec.`when`().patch("/api/v1/feeds/{feedId}", feedId).then().statusCode(200).extract().asByteArray()
        return String(bytes, UTF_8)
    }

    private fun jsonPart(json: String): MultiPartSpecification =
        MultiPartSpecBuilder(json).controlName("request").mimeType("application/json").charset(UTF_8).build()

    private companion object {
        const val PROFILE = "https://cdn.example.com/profile/owner.png"
        const val CREATED_AT = "2001-03-01 10:00:00.123456"
        const val UPDATED_AT = "2001-03-01 11:00:00.120000"
        const val UPDATE_FEED = "UPDATE feed SET title = ?, content = ?, created_at = ?, updated_at = ? WHERE id = ?"
        const val INSERT_CONTEST_TAG =
            "INSERT INTO contest_tag (title, contest_id, created_at, updated_at) VALUES (?, ?, NOW(6), NOW(6))"
        const val INSERT_BLOCK =
            "INSERT INTO member_block (blocker_id, blocked_id, created_at, updated_at) VALUES (?, ?, NOW(6), NOW(6))"
        val UPLOAD_SEQUENCE = Regex("""test-image-\d+""")
    }
}
