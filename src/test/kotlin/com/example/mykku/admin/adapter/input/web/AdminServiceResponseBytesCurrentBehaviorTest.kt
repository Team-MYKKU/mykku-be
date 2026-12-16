package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("어드민 서비스가 웹 DTO를 만들던 응답의 바이트 현재 동작 (P36-① ARCH-05 기준, 숫자·URL·시각만 가린다)")
class AdminServiceResponseBytesCurrentBehaviorTest : BaseControllerTest() {

    private lateinit var adminSessionId: String

    @BeforeEach
    fun setUp() {
        adminSessionId = getAdminSessionId()
    }

    @Test
    @DisplayName("칭호 목록·생성·수정·삭제·부여 응답 바이트")
    fun `칭호 응답 바이트`() {
        val role = saveRole("기존칭호")
        val member: MemberJpaEntity = createAndSaveMember()

        assertThat(mask(json().get(ROLES_PATH).asString())).isEqualTo(
            """{"message":"칭호 목록 조회 성공","data":[{"id":#,"name":"기존칭호","description":"설명"}]}"""
        )
        assertThat(mask(json().body(mapOf("name" to "새칭호")).post(ROLES_PATH).asString())).isEqualTo(
            """{"message":"칭호 생성 성공","data":{"id":#,"name":"새칭호","description":null}}"""
        )
        assertThat(mask(json().body(mapOf("name" to "바뀐칭호", "description" to "새 설명")).put(ROLE_PATH, role.id)
            .asString())).isEqualTo(
            """{"message":"칭호 수정 성공","data":{"id":#,"name":"바뀐칭호","description":"새 설명"}}"""
        )
        assertThat(mask(json().post("$ROLE_PATH/members/{memberId}", role.id, member.id).asString())).isEqualTo(
            """{"message":"칭호 부여 성공","data":{"id":#,"role":{"id":#,"name":"바뀐칭호","description":"새 설명"},""" +
                """"isRepresentative":true,"earnedAt":"#"}}"""
        )
        val created = roleJpaRepository.findByName("새칭호")!!
        assertThat(json().delete(ROLE_PATH, created.id).asString())
            .isEqualTo("""{"message":"칭호 삭제 성공","data":{}}""")
    }

    @Test
    @DisplayName("콘테스트·이벤트·덕질노트 생성 응답 바이트")
    fun `생성 응답 바이트`() {
        val contest = multipart()
            .multiPart("title", "Contest").multiPart("subTitle", "Sub").multiPart("description", "Desc")
            .multiPart("startedAt", "2026-08-01T00:00:00").multiPart("expiredAt", "2026-09-01T00:00:00")
            .multiPart("tags", "fandom").multiPart("thumbnailImage", "t.jpg", ByteArray(10), "image/jpeg")
            .post("/admin/api/v1/contests").asString()
        val event = multipart()
            .multiPart("title", "Event").multiPart("subTitle", "Sub").multiPart("description", "Desc")
            .multiPart("startedAt", "2026-08-01T00:00:00").multiPart("expiredAt", "2026-09-01T00:00:00")
            .multiPart("thumbnailImage", "t.jpg", ByteArray(10), "image/jpeg")
            .post("/admin/api/v1/events").asString()
        val fanNote = multipart()
            .multiPart("title", "FanNote").multiPart("productionDate", "2026-01-01")
            .multiPart("coverImage", "c.jpg", ByteArray(10), "image/jpeg")
            .multiPart("pageImages", "p.jpg", ByteArray(10), "image/jpeg")
            .post("/admin/api/v1/fannotes").asString()

        assertThat(mask(contest)).isEqualTo(CONTEST_CREATED)
        assertThat(mask(event)).isEqualTo(EVENT_CREATED)
        assertThat(mask(fanNote)).isEqualTo(FAN_NOTE_CREATED)
    }

    private fun json(): RequestSpecification =
        RestAssured.given().sessionId(adminSessionId).contentType(ContentType.JSON).`when`()

    private fun multipart(): RequestSpecification =
        RestAssured.given().sessionId(adminSessionId).contentType("multipart/form-data")

    private fun saveRole(name: String): RoleJpaEntity =
        roleJpaRepository.save(RoleJpaEntity(name = name, description = "설명"))

    private fun mask(body: String): String =
        body.replace(URL, "\"#\"").replace(TIME, "$1\"#\"").replace(NUMBER, "$1#")

    private companion object {
        const val ROLES_PATH = "/admin/api/v1/roles"
        const val ROLE_PATH = "/admin/api/v1/roles/{roleId}"
        val URL = Regex("\"https?://[^\"]*\"")
        val TIME = Regex("(\"(?:createdAt|updatedAt|earnedAt)\":)\"[^\"]*\"")
        val NUMBER = Regex("(\"id\":|\"[a-zA-Z]*Id\":)\\d+")
        const val CONTEST_CREATED = """{"message":"공모전이 성공적으로 생성되었습니다.","data":{"id":#,"title":"Contest",""" +
            """"subTitle":"Sub","description":"Desc",""" +
            """"startedAt":"2026-08-01T00:00:00","expiredAt":"2026-09-01T00:00:00",""" +
            """"thumbnailUrl":"#","images":[],"tags":["fandom"],"createdAt":"#"}}"""
        const val EVENT_CREATED = """{"message":"이벤트가 성공적으로 생성되었습니다.","data":{"id":#,"title":"Event",""" +
            """"subTitle":"Sub","description":"Desc",""" +
            """"startedAt":"2026-08-01T00:00:00","expiredAt":"2026-09-01T00:00:00",""" +
            """"thumbnailUrl":"#","images":[],"createdAt":"#"}}"""
        const val FAN_NOTE_CREATED = """{"message":"팬노트가 생성되었습니다","data":{"id":#,"title":"FanNote",""" +
            """"subtitle":null,"content":null,"productionDate":"2026-01-01","coverImageUrl":"#",""" +
            """"pages":[{"pageNumber":1,"imageUrl":"#"}]}}"""
    }
}
