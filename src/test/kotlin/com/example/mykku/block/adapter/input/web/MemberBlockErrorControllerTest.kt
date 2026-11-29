package com.example.mykku.block.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.block.exception.BlockErrorCode
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import com.example.mykku.member.exception.MemberErrorCode
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired

@DisplayName("사용자 차단·차단 해제 에러 코드와 검사 순서 통합 테스트")
class MemberBlockErrorControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Test
    @DisplayName("사용자 차단 - 그 아이디의 회원이 없으면 404 MB001이고 차단 행을 만들지 않는다")
    fun `blockMember - 없는 아이디는 404 MB001이다`() {
        val viewer = member("viewer")
        member("someone")

        block(viewer, "nobody")
            .statusCode(404)
            .body("code", equalTo(MemberErrorCode.MEMBER_NOT_FOUND.code))

        assertThat(memberBlockJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName("사용자 차단 - 대소문자만 다른 자기 아이디는 회원 조회가 대소문자를 가리지 않아 본인으로 찾고 400 BL101이며 차단 행을 만들지 않는다")
    fun `blockMember - 대소문자만 다른 자기 아이디는 400 BL101이다`() {
        val viewer = member("viewer")

        block(viewer, "VIEWER")
            .statusCode(400)
            .body("code", equalTo(BlockErrorCode.CANNOT_BLOCK_SELF.code))

        assertThat(memberBlockJpaRepository.count()).isZero()
    }

    @Test
    @DisplayName(
        "현재 동작(지금 API 쓰기 경로로는 생기지 않는 상태) - 사용자 차단 - " +
            "자기 자신을 차단한 행이 있어도 본인 여부를 중복보다 먼저 봐 400 BL101이고 행은 그대로다"
    )
    fun `blockMember - 현재 동작 - 지금 API 쓰기 경로로는 생기지 않는 상태 - 본인 여부 검사가 중복 검사보다 먼저다`() {
        val viewer = member("viewer")
        save(viewer, viewer)

        block(viewer, "viewer")
            .statusCode(400)
            .body("code", equalTo(BlockErrorCode.CANNOT_BLOCK_SELF.code))

        assertThat(memberBlockJpaRepository.count()).isEqualTo(1)
    }

    @Test
    @DisplayName("사용자 차단 - 이미 차단한 회원을 다시 차단하면 409 BL301이고 차단 행은 하나 그대로다")
    fun `blockMember - 이미 차단한 회원은 409 BL301이다`() {
        val viewer = member("viewer")
        val target = member("target")
        save(viewer, target)

        block(viewer, "target")
            .statusCode(409)
            .body("code", equalTo(BlockErrorCode.MEMBER_ALREADY_BLOCKED.code))

        assertThat(memberBlockJpaRepository.count()).isEqualTo(1)
    }

    @Test
    @DisplayName("사용자 차단 - 상대만 나를 차단한 상태면 중복이 아니라 201이고 양방향 행이 모두 남는다")
    fun `blockMember - 반대 방향 차단만 있으면 중복이 아니다`() {
        val viewer = member("viewer")
        val target = member("target")
        save(target, viewer)

        block(viewer, "target").statusCode(201)

        assertThat(memberBlockJpaRepository.findByBlockerIdAndBlockedId(viewer.id, target.id)).isNotNull()
        assertThat(memberBlockJpaRepository.findByBlockerIdAndBlockedId(target.id, viewer.id)).isNotNull()
        assertThat(memberBlockJpaRepository.count()).isEqualTo(2)
    }

    @Test
    @DisplayName(
        "사용자 차단 해제 - 회원은 있지만 내가 차단하지 않았으면 상대가 나를 차단했거나 " +
            "내가 다른 회원을, 다른 회원이 상대를 차단했어도 404 BL001이고 행 3개는 그대로다"
    )
    fun `unblockMember - 내가 차단하지 않은 회원은 404 BL001이다`() {
        val viewer = member("viewer")
        val target = member("target")
        val other = member("other")
        listOf(target to viewer, viewer to other, other to target).forEach { save(it.first, it.second) }

        unblock(viewer, "target")
            .statusCode(404)
            .body("code", equalTo(BlockErrorCode.MEMBER_BLOCK_NOT_FOUND.code))

        assertThat(memberBlockJpaRepository.count()).isEqualTo(3)
    }

    private fun member(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = "$memberId-social")

    private fun save(blocker: MemberJpaEntity, blocked: MemberJpaEntity) {
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = blocked))
    }

    private fun block(viewer: MemberJpaEntity, memberId: String): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .contentType(ContentType.JSON)
            .body(BlockMemberRequest(memberId = memberId))
            .`when`()
            .post("/api/v1/blocks/members")
            .then()

    private fun unblock(viewer: MemberJpaEntity, memberId: String): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .delete("/api/v1/blocks/members/{memberId}", memberId)
            .then()
}
