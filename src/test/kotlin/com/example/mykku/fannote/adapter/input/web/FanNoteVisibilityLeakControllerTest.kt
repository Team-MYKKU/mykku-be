package com.example.mykku.fannote.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.fannote.exception.FanNoteErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.HibernateStatisticsDelta
import io.restassured.RestAssured
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.support.GeneratedKeyHolder
import java.sql.Statement

@DisplayName("덕질노트 공개 상태 노출 통합 테스트 - 비공개·테스터만 덕질노트는 일반 회원·비로그인에게 없는 덕질노트와 같다(FN1·FN2)")
class FanNoteVisibilityLeakControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private lateinit var general: MemberJpaEntity
    private lateinit var tester: MemberJpaEntity
    private lateinit var notes: Map<String, Long>

    @BeforeEach
    fun seed() {
        (1..3).forEach { createAndSaveMember(memberId = "spacer$it", email = "sp$it@example.com", socialId = "sp$it") }
        general = createAndSaveMember(memberId = "general01", email = "general@example.com", socialId = "general")
        tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)
        notes = NOTE_ROWS.associate { (name, visibility, date) -> name to saveNote(name, visibility, date) }
    }

    @Nested
    @DisplayName("FN1 목록")
    inner class Listing {

        @Test
        @DisplayName("비로그인·일반 회원은 공개 덕질노트만 제작일 최신순으로 받고 비공개·테스터만은 받지 않는다")
        fun `공개만`() {
            val expected = listOf("공개2", "공개1").map { notes.getValue(it) }

            assertThat(ids(RestAssured.given(), 20)).containsExactlyElementsOf(expected)
            assertThat(ids(asMember(general), 20)).containsExactlyElementsOf(expected)
        }

        @Test
        @DisplayName("꽉 찬 첫 쪽(size=1)의 개수·쪽 수·마지막 여부도 보이는 덕질노트만 센다")
        fun `개수도 공개만`() {
            val page = list(asMember(general), 1)

            assertThat(page.jsonPath().getLong("data.totalElements")).isEqualTo(2)
            assertThat(page.jsonPath().getInt("data.totalPages")).isEqualTo(2)
            assertThat(page.jsonPath().getBoolean("data.last")).isFalse()
        }

        @Test
        @DisplayName("숨긴 덕질노트를 만들기 전후로 일반 회원의 목록 응답 본문이 같다")
        fun `숨긴 덕질노트 전후 공개 응답`() {
            jdbcTemplate.update("DELETE FROM fan_note WHERE visibility <> 'PUBLIC'")
            val before = body(list(asMember(general), 20))

            saveNote("새 테스터만", TESTER_ONLY, "2026-12-30")
            saveNote("새 비공개", PRIVATE, "2026-12-31")

            assertThat(body(list(asMember(general), 20))).isEqualTo(before)
        }
    }

    @Nested
    @DisplayName("FN1 목록 선택 인증(D5)")
    inner class ListingOptionalAuth {

        @Test
        @DisplayName("유효한 비테스터 토큰은 헤더 없을 때와 같은 응답 본문이다")
        fun `비테스터 토큰은 헤더 없음과 같다`() {
            assertThat(body(list(asMember(general), 20))).isEqualTo(body(list(RestAssured.given(), 20)))
        }

        @Test
        @DisplayName("테스터 토큰은 테스터만 덕질노트도 제작일 최신순으로 받고 개수에도 넣으며 비공개는 받지 않는다")
        fun `테스터 토큰은 테스터만도 받는다`() {
            val expected = listOf("테스터만", "공개2", "공개1").map { notes.getValue(it) }

            assertThat(ids(asMember(tester), 20)).containsExactlyElementsOf(expected)
            assertThat(list(asMember(tester), 1).jsonPath().getLong("data.totalElements")).isEqualTo(3)
        }
    }

    @Nested
    @DisplayName("FN2 상세")
    inner class Detail {

        @Test
        @DisplayName("일반 회원·비로그인은 숨긴 덕질노트에 404 FN001이고 FANNOTE_VIEW가 오르지 않으며, 테스터는 테스터만에 200이다")
        fun `상세 노출`() {
            listOf({ RestAssured.given() }, { asMember(general) }).forEach { viewer ->
                assertThat(viewer().get(DETAIL, notes.getValue("공개1")).statusCode).isEqualTo(200)
                assertNotFound(viewer().get(DETAIL, notes.getValue("테스터만")))
                assertNotFound(viewer().get(DETAIL, notes.getValue("비공개")))
            }
            assertThat(asMember(tester).get(DETAIL, notes.getValue("테스터만")).statusCode).isEqualTo(200)
            assertNotFound(asMember(tester).get(DETAIL, notes.getValue("비공개")))

            assertThat(activityCount(general)).isEqualTo(1)
        }

        @Test
        @DisplayName("숨긴 덕질노트 요청은 덕질노트 조회 1문장으로 끝난다(페이지를 읽지 않는다)")
        fun `숨김은 한 문장`() {
            val statements = HibernateStatisticsDelta(entityManagerFactory).statements {
                assertNotFound(RestAssured.given().get(DETAIL, notes.getValue("테스터만")))
            }

            assertThat(statements).isEqualTo(1)
        }
    }

    private fun saveNote(title: String, visibility: String, productionDate: String): Long {
        val keys = GeneratedKeyHolder()
        jdbcTemplate.update({ connection ->
            connection.prepareStatement(INSERT_NOTE, Statement.RETURN_GENERATED_KEYS).apply {
                setString(1, title)
                setString(2, productionDate)
                setString(3, visibility)
            }
        }, keys)
        val id = checkNotNull(keys.key).toLong()
        jdbcTemplate.update(INSERT_PAGE, id)
        return id
    }

    private fun ids(viewer: RequestSpecification, size: Int): List<Long> =
        list(viewer, size).jsonPath().getList("data.content.id", Long::class.java)

    private fun list(viewer: RequestSpecification, size: Int): Response {
        val response = viewer.queryParam("size", size).get("/api/v1/fan-notes")
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        return response
    }

    private fun activityCount(member: MemberJpaEntity): Long = jdbcTemplate.queryForList(
        "SELECT `count` FROM member_activity_count WHERE member_id = ? AND activity_type = ?",
        Long::class.java, member.id, ActivityType.FANNOTE_VIEW.name
    ).singleOrNull() ?: 0L

    private fun body(response: Response): String = String(response.asByteArray(), Charsets.UTF_8)

    private fun asMember(member: MemberJpaEntity): RequestSpecification =
        RestAssured.given().headers(createAuthHeaders(member.id))

    private fun assertNotFound(response: Response) =
        ErrorResponseBytes.assertExact(response, FanNoteErrorCode.FAN_NOTE_NOT_FOUND)

    private companion object {
        const val PRIVATE = "PRIVATE"
        const val TESTER_ONLY = "TESTER_ONLY"
        const val PUBLIC = "PUBLIC"
        const val DETAIL = "/api/v1/fan-notes/{fanNoteId}"
        const val INSERT_NOTE = "INSERT INTO fan_note (title, production_date, visibility, created_at, updated_at) " +
            "VALUES (?, ?, ?, NOW(6), NOW(6))"
        const val INSERT_PAGE = "INSERT INTO fan_note_page (fan_note_id, page_number, image_url, created_at, " +
            "updated_at) VALUES (?, 1, 'https://example.com/page.jpg', NOW(6), NOW(6))"
        val NOTE_ROWS = listOf(
            Triple("공개1", PUBLIC, "2026-11-01"), Triple("테스터만", TESTER_ONLY, "2026-11-03"),
            Triple("비공개", PRIVATE, "2026-11-04"), Triple("공개2", PUBLIC, "2026-11-02")
        )
    }
}
