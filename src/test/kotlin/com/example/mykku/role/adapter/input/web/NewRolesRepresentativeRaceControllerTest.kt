package com.example.mykku.role.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.application.port.input.AwardTitlesUseCase
import com.example.mykku.achievement.domain.vo.ActivityType.LIKE_PRESS
import com.example.mykku.auth.adapter.input.web.MemberArgumentResolver
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.role.adapter.output.persistence.entity.RoleJpaEntity
import com.example.mykku.util.AfterAuthentication
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName(
    "새로 획득한 칭호 조회 - isRepresentative는 인증 때 읽은 회원 값이 아니라 같은 트랜잭션에서 읽은 최신 대표 칭호로 정한다 " +
        "(BUG-55, 칭호 부여·대표 칭호 변경을 차례로 보낸 결과와 같음)"
)
class NewRolesRepresentativeRaceControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberArgumentResolver: MemberArgumentResolver

    @Autowired
    private lateinit var awardTitlesUseCase: AwardTitlesUseCase

    private lateinit var decoy: RoleJpaEntity

    @BeforeEach
    fun setUp() {
        decoy = roleJpaRepository.save(RoleJpaEntity(name = "미끼 칭호"))
    }

    @Test
    fun `대표 칭호가 없는 회원의 첫 칭호 부여가 인증 직후 커밋되면 새 칭호는 isRepresentative true다`() {
        val awarded = roleJpaRepository.save(RoleJpaEntity(name = LIKE_FIRST_TITLE))
        val member = createAndSaveMember(memberId = "newcomer", nickname = "새회원")

        val response = afterAuthentication(member.id, { awardTitlesUseCase.handleActivity(member.id, LIKE_PRESS) }) {
            newRoles(member)
        }

        assertThat(newRoleFlags(response)).containsExactly(awarded.id to true)
        assertThat(newRoleFlags(newRoles(member))).isEmpty()
    }

    @Test
    fun `새 칭호가 대표인 회원이 인증 직후 대표 칭호를 바꾸면 새 칭호는 isRepresentative false다`() {
        val fresh = roleJpaRepository.save(RoleJpaEntity(name = "새 칭호"))
        val member = createAndSaveMember(memberId = "switcher", nickname = "바꾸는회원", role = fresh)
        val other = saveCheckedRole(member, "다른 칭호")
        saveMemberRole(member.id, fresh)

        val response = afterAuthentication(member.id, { changeRepresentative(member, other) }) { newRoles(member) }

        assertThat(newRoleFlags(response)).containsExactly(fresh.id to false)
    }

    private fun saveCheckedRole(member: MemberJpaEntity, name: String): Long {
        val role = roleJpaRepository.save(RoleJpaEntity(name = name))
        val memberRoleId = saveMemberRole(member.id, role).id.value
        newRoles(member)
        return memberRoleId
    }

    private fun changeRepresentative(member: MemberJpaEntity, memberRoleId: Long) {
        val status = RestAssured.given().headers(createAuthHeaders(member.id))
            .patch("/api/v1/roles/$memberRoleId/representative").statusCode
        check(status == OK) { "대표 칭호 변경이 200이 아닙니다: $status" }
    }

    private fun afterAuthentication(memberPk: Long, competing: () -> Unit, request: () -> Response): Response =
        AfterAuthentication(memberArgumentResolver)
            .once(memberPk, { AfterAuthentication.onAnotherThread(competing) }, request)

    private fun newRoles(member: MemberJpaEntity): Response =
        RestAssured.given().headers(createAuthHeaders(member.id)).get("/api/v1/roles/me/new")

    private fun newRoleFlags(response: Response): List<Pair<Long?, Boolean>> {
        assertThat(response.statusCode).isEqualTo(OK)
        return response.jsonPath().getList<Map<String, Any>>("data").map {
            ((it["role"] as Map<*, *>)["id"] as Number).toLong() to (it["isRepresentative"] as Boolean)
        }
    }

    private companion object {
        const val OK = 200
        const val LIKE_FIRST_TITLE = "여름이었다"
    }
}
