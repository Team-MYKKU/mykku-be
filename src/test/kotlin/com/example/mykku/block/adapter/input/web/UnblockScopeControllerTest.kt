package com.example.mykku.block.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.KeywordBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.KeywordBlockJpaRepository
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("차단 해제가 지우는 행의 범위 통합 테스트")
class UnblockScopeControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var keywordBlockJpaRepository: KeywordBlockJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName(
        "사용자 차단 해제 - 내가 그 회원을 차단한 행만 지우고 같은 회원을 차단한 다른 회원, " +
            "내가 차단한 다른 회원, 그 회원이 나를 차단한 행은 남긴다"
    )
    fun `unblockMember - 해제한 차단 행만 지운다`() {
        val viewer = member("viewer")
        val target = member("target")
        val other = member("other")
        val pairs = listOf(viewer to target, other to target, viewer to other, target to viewer)
        pairs.forEach { save(it.first, it.second) }

        delete(viewer, "/api/v1/blocks/members/{memberId}", "target").statusCode(200)

        assertThat(memberBlockJpaRepository.existsByBlockerIdAndBlockedId(viewer.id, target.id)).isFalse()
        assertThat(memberBlockRows())
            .containsExactlyInAnyOrder(other.id to target.id, viewer.id to other.id, target.id to viewer.id)
    }

    @Test
    @DisplayName("키워드 차단 해제 - 내 그 키워드 행만 지우고 내 다른 키워드와 다른 회원의 같은 키워드는 남긴다")
    fun `unblockKeyword - 해제한 키워드 행만 지운다`() {
        val viewer = member("viewer")
        val other = member("other")
        listOf(viewer to "spoiler", viewer to "광고", other to "spoiler").forEach { saveKeyword(it.first, it.second) }

        delete(viewer, "/api/v1/blocks/keywords/{keyword}", "spoiler").statusCode(200)

        assertThat(keywordBlockJpaRepository.existsByMemberIdAndKeyword(viewer.id, "spoiler")).isFalse()
        assertThat(keywordBlockRows()).containsExactlyInAnyOrder(viewer.id to "광고", other.id to "spoiler")
    }

    private fun member(memberId: String): MemberJpaEntity =
        createAndSaveMember(memberId = memberId, email = "$memberId@example.com", socialId = "$memberId-social")

    private fun save(blocker: MemberJpaEntity, blocked: MemberJpaEntity) {
        memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = blocked))
    }

    private fun saveKeyword(member: MemberJpaEntity, keyword: String) {
        keywordBlockJpaRepository.save(KeywordBlockJpaEntity(member = member, keyword = keyword))
    }

    private fun delete(viewer: MemberJpaEntity, path: String, pathParam: String): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .`when`()
            .delete(path, pathParam)
            .then()

    private fun memberBlockRows(): List<Pair<Long, Long>> =
        jdbcTemplate.query("SELECT blocker_id, blocked_id FROM member_block") { rs, _ ->
            rs.getLong("blocker_id") to rs.getLong("blocked_id")
        }

    private fun keywordBlockRows(): List<Pair<Long, String>> =
        jdbcTemplate.query("SELECT member_id, keyword FROM keyword_block") { rs, _ ->
            rs.getLong("member_id") to rs.getString("keyword")
        }
}
