package com.example.mykku.block.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.KeywordBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.KeywordBlockJpaRepository
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("차단한 사용자·키워드 목록의 정렬·페이지·항목 값 통합 테스트")
class BlockListControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var keywordBlockJpaRepository: KeywordBlockJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName(
        "차단 사용자 목록 조회 - size=2 첫 페이지는 내가 차단한 행을 차단 일시 내림차순으로 두 건 주고 " +
            "닉네임 없는 회원은 빈 문자열, hasNext true, totalCount는 나를 차단한 행과 다른 회원의 행을 뺀 3이다"
    )
    fun `getMemberBlocks - 첫 페이지는 최근에 차단한 두 건이다`() {
        val viewer = member("viewer", "조회자", "https://cdn.example.com/viewer.png")
        val blocks = saveMemberBlocks(viewer)

        list(viewer, "/api/v1/blocks/members", page = 0)
            .body("data.blocks.id", contains(blocks.newest.id!!.toInt(), blocks.middle.id!!.toInt()))
            .body("data.blocks.blockedMemberId", contains("newest", "middle"))
            .body("data.blocks.blockedMemberNickname", contains("최근차단", ""))
            .body("data.blocks.blockedMemberProfileImage", contains("https://cdn.example.com/newest.png", ""))
            .body("data.blocks.blockedAt", contains("2026-11-20T12:00:03", "2026-11-20T11:00:02"))
            .body("data.totalCount", equalTo(3))
            .body("data.hasNext", equalTo(true))
    }

    @Test
    @DisplayName("차단 사용자 목록 조회 - size=2 둘째 페이지는 가장 오래 전에 차단한 한 건과 hasNext false, totalCount 3이다")
    fun `getMemberBlocks - 둘째 페이지는 가장 오래된 차단 한 건이다`() {
        val viewer = member("viewer", "조회자", "https://cdn.example.com/viewer.png")
        val blocks = saveMemberBlocks(viewer)

        list(viewer, "/api/v1/blocks/members", page = 1)
            .body("data.blocks.id", contains(blocks.oldest.id!!.toInt()))
            .body("data.blocks.blockedMemberId", contains("oldest"))
            .body("data.blocks.blockedMemberNickname", contains("오래된차단"))
            .body("data.blocks.blockedMemberProfileImage", contains("https://cdn.example.com/oldest.png"))
            .body("data.blocks.blockedAt", contains("2026-11-20T10:00:01"))
            .body("data.totalCount", equalTo(3))
            .body("data.hasNext", equalTo(false))
    }

    @Test
    @DisplayName(
        "차단 키워드 목록 조회 - size=2 첫 페이지는 내 키워드를 차단 일시 내림차순으로 두 건 주고 " +
            "hasNext true, totalCount는 다른 회원의 키워드를 뺀 3이다"
    )
    fun `getKeywordBlocks - 첫 페이지는 최근에 차단한 두 키워드다`() {
        val viewer = member("viewer", "조회자", "")
        val keywords = saveKeywordBlocks(viewer)

        list(viewer, "/api/v1/blocks/keywords", page = 0)
            .body("data.blocks.id", contains(keywords.newest.id!!.toInt(), keywords.middle.id!!.toInt()))
            .body("data.blocks.keyword", contains("beta", "gamma"))
            .body("data.blocks.blockedAt", contains("2026-11-20T12:00:03", "2026-11-20T11:00:02"))
            .body("data.totalCount", equalTo(3))
            .body("data.hasNext", equalTo(true))
    }

    @Test
    @DisplayName("차단 키워드 목록 조회 - size=2 둘째 페이지는 가장 오래 전에 차단한 키워드 한 건과 hasNext false, totalCount 3이다")
    fun `getKeywordBlocks - 둘째 페이지는 가장 오래된 키워드 한 건이다`() {
        val viewer = member("viewer", "조회자", "")
        val keywords = saveKeywordBlocks(viewer)

        list(viewer, "/api/v1/blocks/keywords", page = 1)
            .body("data.blocks.id", contains(keywords.oldest.id!!.toInt()))
            .body("data.blocks.keyword", contains("alpha"))
            .body("data.blocks.blockedAt", contains("2026-11-20T10:00:01"))
            .body("data.totalCount", equalTo(3))
            .body("data.hasNext", equalTo(false))
    }

    private fun saveMemberBlocks(viewer: MemberJpaEntity): Ordered<MemberBlockJpaEntity> {
        val middle = saveMemberBlock(viewer, createAndSaveEmailMember("middle@example.com", "pw", "middle"), MIDDLE)
        val oldest = saveMemberBlock(viewer, member("oldest", "오래된차단", "https://cdn.example.com/oldest.png"), OLDEST)
        val newestMember = member("newest", "최근차단", "https://cdn.example.com/newest.png")
        val newest = saveMemberBlock(viewer, newestMember, NEWEST)
        saveMemberBlock(newestMember, viewer, NEWEST.plusHours(1))
        saveMemberBlock(member("noise", "다른회원", ""), newestMember, NEWEST.plusHours(2))
        return Ordered(newest = newest, middle = middle, oldest = oldest)
    }

    private fun saveKeywordBlocks(viewer: MemberJpaEntity): Ordered<KeywordBlockJpaEntity> {
        val middle = saveKeywordBlock(viewer, "gamma", MIDDLE)
        val oldest = saveKeywordBlock(viewer, "alpha", OLDEST)
        val newest = saveKeywordBlock(viewer, "beta", NEWEST)
        val other = member("other", "다른회원", "")
        saveKeywordBlock(other, "gamma", NEWEST.plusHours(1))
        saveKeywordBlock(other, "delta", NEWEST.plusHours(2))
        return Ordered(newest = newest, middle = middle, oldest = oldest)
    }

    private fun saveMemberBlock(
        blocker: MemberJpaEntity,
        blocked: MemberJpaEntity,
        createdAt: LocalDateTime
    ): MemberBlockJpaEntity {
        val block = memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = blocker, blocked = blocked))
        jdbcTemplate.update("UPDATE member_block SET created_at = ? WHERE id = ?", createdAt, block.id)
        return block
    }

    private fun saveKeywordBlock(
        member: MemberJpaEntity,
        keyword: String,
        createdAt: LocalDateTime
    ): KeywordBlockJpaEntity {
        val block = keywordBlockJpaRepository.save(KeywordBlockJpaEntity(member = member, keyword = keyword))
        jdbcTemplate.update("UPDATE keyword_block SET created_at = ? WHERE id = ?", createdAt, block.id)
        return block
    }

    private fun member(memberId: String, nickname: String, profileImage: String): MemberJpaEntity =
        createAndSaveMember(
            memberId = memberId,
            nickname = nickname,
            email = "$memberId@example.com",
            socialId = "$memberId-social",
            profileImage = profileImage
        )

    private fun list(viewer: MemberJpaEntity, path: String, page: Int): ValidatableResponse =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .queryParam("page", page)
            .queryParam("size", 2)
            .`when`()
            .get(path)
            .then()
            .statusCode(200)

    private data class Ordered<T>(val newest: T, val middle: T, val oldest: T)

    companion object {
        private val OLDEST = LocalDateTime.of(2026, 11, 20, 10, 0, 1)
        private val MIDDLE = LocalDateTime.of(2026, 11, 20, 11, 0, 2)
        private val NEWEST = LocalDateTime.of(2026, 11, 20, 12, 0, 3)
    }
}
