package com.example.mykku.block.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.util.ByteGolden
import com.example.mykku.util.FeedFixtureRows
import com.example.mykku.util.UncheckedRowDelete
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName("차단한 사용자 목록 응답 현재 동작 - 회원 행 없음과 닉네임 없음 (READ-25 기준, FK 검사를 끄고 지운 픽스처)")
class MemberBlockMissingMemberResponseControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    private val rows by lazy { FeedFixtureRows(jdbcTemplate) }

    @Test
    @DisplayName(
        "회원 행이 없는 차단은 memberId null·닉네임 \"\"·프로필 \"\", 닉네임 없는 회원은 닉네임 \"\"이고 " +
            "응답 바이트는 기준 골든과 같다"
    )
    fun `차단 목록 - 회원 없음과 닉네임 없음`() {
        val blocker = createAndSaveMember("blocker", "차단자", "blocker@example.com", "blocker")
        val kept = createAndSaveMember("kept", "남은회원", "kept@example.com", "kept", profileImage = PROFILE)
        val noNickname = createAndSaveEmailMember(email = "nonick@example.com", password = "pw", memberId = "nonick")
        val missing = createAndSaveMember("missing", "사라진회원", "missing@example.com", "missing", profileImage = PROFILE)
        block(blocker.id, kept.id, "2026-11-01 10:00:01")
        block(blocker.id, noNickname.id, "2026-11-01 10:00:02")
        block(blocker.id, missing.id, "2026-11-01 10:00:03")
        assertThat(UncheckedRowDelete(jdbcTemplate).delete("member", missing.id)).isEqualTo(1)

        val bytes = RestAssured.given().headers(createAuthHeaders(blocker.id)).`when`().get("/api/v1/blocks/members")
            .then().statusCode(200).extract().asByteArray()

        ByteGolden.assertSame("p41a/member-blocks-missing-member.json", String(bytes, UTF_8))
    }

    private fun block(blockerPk: Long, blockedPk: Long, blockedAt: String) {
        rows.execute(INSERT_BLOCK, blockerPk, blockedPk, blockedAt, blockedAt)
    }

    private companion object {
        const val PROFILE = "https://cdn.example.com/profile/member.png"
        const val INSERT_BLOCK =
            "INSERT INTO member_block (blocker_id, blocked_id, created_at, updated_at) VALUES (?, ?, ?, ?)"
    }
}
