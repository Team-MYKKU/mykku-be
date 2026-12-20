package com.example.mykku.role.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.adapter.output.persistence.repository.MemberActivityCountJpaRepository
import com.example.mykku.achievement.application.usecase.AwardTitlesUseCaseImpl
import com.example.mykku.achievement.domain.TitleThreshold
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.fannote.adapter.output.persistence.entity.FanNoteJpaEntity
import com.example.mykku.fannote.adapter.output.persistence.repository.FanNoteJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.util.Jackson2Mappers
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import tools.jackson.databind.node.ObjectNode
import java.time.LocalDate

@DisplayName(
    "칭호 자동 부여 시나리오 - 현재 동작: member_role의 (member_id, role_id)·checked_at null 여부·member.role_id와 " +
        "/roles/me(순서를 정하지 않으므로 항목을 member_role id 순으로 맞춰)·/me/new(획득 순서 그대로)·어드민 부여 응답" +
        "(member_role id는 값이 아니라 상대 순서로), 대표 칭호 변경 (OPS-10 고정)"
)
class RoleAutoAwardScenarioControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var fanNoteJpaRepository: FanNoteJpaRepository

    @Autowired
    private lateinit var memberActivityCountJpaRepository: MemberActivityCountJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private lateinit var member: MemberJpaEntity
    private var fanNoteId: Long = 0

    @BeforeEach
    fun setUp() {
        member = createAndSaveMember(memberId = "autoaward", email = "autoaward@example.com", socialId = "autoaward")
        fanNoteId = fanNoteJpaRepository.save(
            FanNoteJpaEntity(
                title = "칭호 시나리오 덕질노트",
                subtitle = "부제",
                content = "본문",
                productionDate = LocalDate.of(2024, 3, 1),
                coverImageUrl = "https://test-bucket.s3.amazonaws.com/fan-note/award-cover.jpg"
            )
        ).id!!
    }

    @Test
    @DisplayName("현재 동작: 첫 열람이면 '초보 오타쿠' 한 행이 미확인으로 생겨 대표가 되고 /roles/me·/me/new가 그 행 하나를 낸다")
    fun firstViewAwardsFirstTitle() {
        val (first, _, _) = seedFanNoteTitles()

        view(1)

        assertThat(rows()).containsExactly(Row(first.id!!, unchecked = true))
        assertThat(representativeRoleId()).isEqualTo(first.id)
        assertThat(normalized(myRoles())).isEqualTo(mine(item(0, first, true)))
        assertThat(normalized(newRoles())).isEqualTo(fresh(item(0, first, true)))
        assertThat(rows()).containsExactly(Row(first.id!!, unchecked = false))
    }

    @Test
    @DisplayName("현재 동작: 첫 칭호를 확인한 뒤 15번째 열람에서 '중수 오타쿠'만 미확인으로 더해지고 대표는 첫 칭호 그대로다")
    fun fifteenthViewAddsSecondTitleKeepingRepresentative() {
        val (first, second, _) = seedFanNoteTitles()
        view(1)
        newRoles()

        view(14)

        assertThat(rows()).containsExactly(Row(first.id!!, unchecked = false), Row(second.id!!, unchecked = true))
        assertThat(representativeRoleId()).isEqualTo(first.id)
        assertThat(normalized(myRoles())).isEqualTo(mine(item(0, first, true), item(1, second, false)))
        assertThat(normalized(newRoles())).isEqualTo(fresh(item(1, second, false)))
    }

    @Test
    @DisplayName(
        "현재 동작: 세 칭호를 다 가진 회원이 다시 열람해도 행·확인 상태·대표와 /roles/me 항목(member_role id 순으로 맞춘 바이트)이 " +
            "그대로이고 /me/new는 비어 있다"
    )
    fun viewWithAllTitlesHeldChangesNothingVisible() {
        val (first, second, third) = seedFanNoteTitles()
        view(30)
        val allNew = normalized(newRoles())
        val before = myRoles()

        view(1)

        assertThat(allNew).isEqualTo(fresh(item(0, first, true), item(1, second, false), item(2, third, false)))
        assertThat(myRoles()).isEqualTo(before)
        assertThat(normalized(before))
            .isEqualTo(mine(item(0, first, true), item(1, second, false), item(2, third, false)))
        assertThat(rows().map { it.unchecked }).containsExactly(false, false, false)
        assertThat(representativeRoleId()).isEqualTo(first.id)
        assertThat(newRoles()).isEqualTo(fresh())
    }

    @Test
    @DisplayName("현재 동작: 시드 없이 15번 열람한 뒤 칭호를 시드하면 다음 열람에서 '초보'·'중수'가 칭호 순서대로 함께 부여되고 '초보'가 대표다")
    fun lateSeedAwardsReachedTitlesTogetherInThresholdOrder() {
        view(15)
        val (first, second, _) = seedFanNoteTitles()

        view(1)

        assertThat(fanNoteViewCount()).isEqualTo(16L)
        assertThat(rows()).containsExactly(Row(first.id!!, unchecked = true), Row(second.id!!, unchecked = true))
        assertThat(representativeRoleId()).isEqualTo(first.id)
        assertThat(normalized(newRoles())).isEqualTo(fresh(item(0, first, true), item(1, second, false)))
    }

    @Test
    @DisplayName("현재 동작: 시드가 하나도 없으면 열람마다 WARN 한 줄을 남기고 건너뛰며 집계만 오르고 /me/new는 비어 있다")
    fun missingSeedIsSkippedWithWarn() {
        val warnings = LogCapture(AwardTitlesUseCaseImpl::class.java).use { logs ->
            view(1)
            logs.messages(Level.WARN)
        }

        assertThat(warnings).containsExactly(missingSeedWarning(TitleThreshold.FANNOTE_FIRST))
        assertThat(fanNoteViewCount()).isEqualTo(1L)
        assertThat(rows()).isEmpty()
        assertThat(representativeRoleId()).isNull()
        assertThat(newRoles()).isEqualTo(fresh())
    }

    @Test
    @DisplayName("현재 동작: 첫 칭호 시드만 없으면 15번째 열람까지 매번 그 WARN을 남기고 '중수 오타쿠'가 부여되어 대표가 된다")
    fun missingFirstSeedStillAwardsSecondTitle() {
        val second = seed(TitleThreshold.FANNOTE_FIFTEENTH)

        val warnings = LogCapture(AwardTitlesUseCaseImpl::class.java).use { logs ->
            view(15)
            logs.messages(Level.WARN)
        }

        assertThat(warnings).hasSize(15).containsOnly(missingSeedWarning(TitleThreshold.FANNOTE_FIRST))
        assertThat(rows()).containsExactly(Row(second.id!!, unchecked = true))
        assertThat(representativeRoleId()).isEqualTo(second.id)
        assertThat(normalized(newRoles())).isEqualTo(fresh(item(0, second, true)))
    }

    @Test
    @DisplayName("현재 동작: 칭호 이름과 콜레이션으로만 같은(공백이 전각) role이 있으면 WARN 없이 그 role로 부여되어 대표가 된다")
    fun collationEqualRoleNameIsAwarded() {
        val variant = roleJpaRepository.save(RoleJpaEntity(name = FULL_WIDTH_SPACE_FIRST_TITLE, description = "변형 이름"))

        val warnings = LogCapture(AwardTitlesUseCaseImpl::class.java).use { logs ->
            view(1)
            logs.messages(Level.WARN)
        }

        assertThat(warnings).isEmpty()
        assertThat(rows()).containsExactly(Row(variant.id!!, unchecked = true))
        assertThat(representativeRoleId()).isEqualTo(variant.id)
        assertThat(normalized(newRoles())).isEqualTo(fresh(item(0, variant, true)))
    }

    @Test
    @DisplayName("현재 동작: /roles/me가 낸 member_role id로 대표 칭호를 바꾸면 200이고 그 칭호가 대표가 된다")
    fun changesRepresentativeWithIdFromMyRoles() {
        val (first, second, third) = seedFanNoteTitles()
        view(30)
        val thirdId = myRolesResponse().jsonPath().getLong("data.find { it.role.id == ${third.id} }.id")

        val response = changeRepresentative(thirdId)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.asString()).isEqualTo("""{"message":"대표 칭호 변경 성공","data":{}}""")
        assertThat(representativeRoleId()).isEqualTo(third.id)
        assertThat(normalized(myRoles()))
            .isEqualTo(mine(item(0, first, false), item(1, second, false), item(2, third, true)))
    }

    @Test
    @DisplayName("현재 동작: 자동 부여로 가진 칭호를 어드민이 다시 부여하면 201이고 같은 member_role을 돌려주며 행이 늘지 않는다")
    fun adminRegrantOfAutoAwardedTitleReturnsSameMemberRole() {
        val (first, second, _) = seedFanNoteTitles()
        view(15)

        val response = adminGrant(second)

        assertThat(response.statusCode).isEqualTo(201)
        assertThat(normalized(response.asString()))
            .isEqualTo("""{"message":"칭호 부여 성공","data":${item(1, second, false)}}""")
        assertThat(rows()).containsExactly(Row(first.id!!, unchecked = true), Row(second.id!!, unchecked = true))
        assertThat(representativeRoleId()).isEqualTo(first.id)
    }

    @Test
    @DisplayName("현재 동작: 어드민이 먼저 부여한 칭호는 자동 부여 때 다시 생기지 않고 대표도 어드민 부여 칭호 그대로다")
    fun autoAwardSkipsTitleAlreadyGrantedByAdmin() {
        val (first, second, _) = seedFanNoteTitles()
        assertThat(adminGrant(second).statusCode).isEqualTo(201)

        view(15)

        assertThat(rows()).containsExactly(Row(second.id!!, unchecked = true), Row(first.id!!, unchecked = true))
        assertThat(representativeRoleId()).isEqualTo(second.id)
        assertThat(normalized(newRoles())).isEqualTo(fresh(item(0, second, true), item(1, first, false)))
    }

    private fun seedFanNoteTitles(): Triple<RoleJpaEntity, RoleJpaEntity, RoleJpaEntity> {
        val (first, second, third) = TitleThreshold.forActivity(ActivityType.FANNOTE_VIEW).map { seed(it) }
        return Triple(first, second, third)
    }

    private fun seed(threshold: TitleThreshold): RoleJpaEntity =
        roleJpaRepository.save(
            RoleJpaEntity(name = threshold.roleName, description = "덕질노트 ${threshold.threshold}회 열람")
        )

    private fun view(times: Int) {
        repeat(times) {
            RestAssured.given().headers(createAuthHeaders(member.id))
                .get("/api/v1/fan-notes/{fanNoteId}", fanNoteId)
                .then().statusCode(200)
        }
    }

    private fun myRolesResponse(): Response = authorized().get("/api/v1/roles/me")

    private fun myRoles(): String = itemsInMemberRoleIdOrder(jsonBody(myRolesResponse()))

    private fun itemsInMemberRoleIdOrder(body: String): String {
        val tree = Jackson2Mappers.PLAIN.readTree(body) as ObjectNode
        assertThat(tree.toString()).isEqualTo(body)
        val items = tree.path("data").values().sortedBy { it.path("id").asLong() }
        tree.replace("data", tree.arrayNode().addAll(items))
        return tree.toString()
    }

    private fun newRoles(): String = jsonBody(authorized().get("/api/v1/roles/me/new"))

    private fun changeRepresentative(memberRoleId: Long): Response =
        authorized().patch("/api/v1/roles/{memberRoleId}/representative", memberRoleId)

    private fun adminGrant(role: RoleJpaEntity): Response =
        RestAssured.given().sessionId(getAdminSessionId()).contentType(ContentType.JSON)
            .post("/admin/api/v1/roles/{roleId}/members/{memberId}", role.id, member.id)

    private fun authorized() = RestAssured.given().headers(createAuthHeaders(member.id))

    private fun jsonBody(response: Response): String {
        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.header(HttpHeaders.CONTENT_TYPE)).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        return String(response.asByteArray(), Charsets.UTF_8)
    }

    private fun normalized(body: String): String {
        val withOrder = memberRoleIds().foldIndexed(body) { index, text, id ->
            text.replace("""{"id":$id,"role":""", """{"id":"<MR$index>","role":""")
        }
        return EARNED_AT.replace(withOrder, """"earnedAt":"<T>"""")
    }

    private fun item(index: Int, role: RoleJpaEntity, representative: Boolean): String =
        """{"id":"<MR$index>","role":{"id":${role.id},"name":"${role.name}","description":"${role.description}"},""" +
            """"isRepresentative":$representative,"earnedAt":"<T>"}"""

    private fun mine(vararg items: String): String =
        """{"message":"내 칭호 목록 조회 성공","data":[${items.joinToString(",")}]}"""

    private fun fresh(vararg items: String): String =
        """{"message":"새로 획득한 칭호 조회 성공","data":[${items.joinToString(",")}]}"""

    private fun rows(): List<Row> = jdbcTemplate.query(
        "SELECT role_id, checked_at IS NULL AS unchecked FROM member_role WHERE member_id = ? ORDER BY id",
        { rs, _ -> Row(rs.getLong("role_id"), rs.getBoolean("unchecked")) },
        member.id
    )

    private fun memberRoleIds(): List<Long> = jdbcTemplate.queryForList(
        "SELECT id FROM member_role WHERE member_id = ? ORDER BY id", Long::class.javaObjectType, member.id
    ).filterNotNull()

    private fun representativeRoleId(): Long? = jdbcTemplate.queryForObject(
        "SELECT role_id FROM member WHERE id = ?", Long::class.javaObjectType, member.id
    )

    private fun fanNoteViewCount(): Long? =
        memberActivityCountJpaRepository.findByMemberIdAndActivityType(member.id, ActivityType.FANNOTE_VIEW)?.count

    private fun missingSeedWarning(threshold: TitleThreshold): String = "칭호 role을 찾을 수 없습니다: ${threshold.roleName}"

    private data class Row(val roleId: Long, val unchecked: Boolean)

    private companion object {
        val FULL_WIDTH_SPACE_FIRST_TITLE = TitleThreshold.FANNOTE_FIRST.roleName.replace(" ", "\u3000")
        val EARNED_AT = Regex(""""earnedAt":"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d{1,9})?"""")
    }
}
