package com.example.mykku.block.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.Response
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.hibernate.SessionFactory
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.ConnectionCallback
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8
import java.sql.Connection
import java.time.LocalDateTime

@DisplayName("차단한 사용자 목록 응답 본문 현재 동작 실서버 테스트 (BUG-44)")
class MemberBlockListBodyControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var memberBlockJpaRepository: MemberBlockJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    private lateinit var viewer: MemberJpaEntity
    private lateinit var blocks: SavedBlocks

    @BeforeEach
    fun setUp() {
        viewer = createAndSaveMember(memberId = "viewer", email = "viewer@example.com", socialId = "viewer-social")
        blocks = saveBlocks()
    }

    @Test
    @DisplayName(
        "현재 동작 - 차단 일시 내림차순으로 프로필을 채운 회원, 닉네임 없는 회원, 회원 행이 없는 차단 행을 주고 " +
            "회원 행이 없으면 memberId null·닉네임 \"\"·프로필 \"\"이며 탈퇴한 회원의 차단 행은 함께 지워져 빠진다"
    )
    fun `getMemberBlocks - 현재 동작 - 목록 본문 바이트`() {
        val response = list(size = 20)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo("application/json")
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(
            """{"message":"차단한 사용자 목록을 조회했습니다.","data":{"blocks":[""" +
                "${profiledItem()},${noNicknameItem()},${orphanItem()}" +
                """],"totalCount":3,"hasNext":false}}"""
        )
    }

    @Test
    @DisplayName("현재 동작 - size=2 첫 페이지는 최근 두 건과 totalCount 3, hasNext true다")
    fun `getMemberBlocks - 현재 동작 - 첫 페이지가 꽉 차면 다음 페이지 여부와 전체 수를 준다`() {
        val response = list(size = 2)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(String(response.asByteArray(), UTF_8)).isEqualTo(
            """{"message":"차단한 사용자 목록을 조회했습니다.","data":{"blocks":[""" +
                "${profiledItem()},${noNicknameItem()}" +
                """],"totalCount":3,"hasNext":true}}"""
        )
    }

    @Test
    @DisplayName("차단 목록 조회의 SQL 문장 수는 차단한 회원 수와 관계없이 같다(회원은 findByIds 한 번)")
    fun `getMemberBlocks - SQL 문장 수는 차단한 회원 수와 관계없이 같다`() {
        val few = countStatements { list(size = 20) }
        repeat(4) { index ->
            val more = createAndSaveMember(memberId = "more$index", email = "m$index@example.com", socialId = "m$index")
            saveBlock(more, NEWEST.minusDays(1))
        }
        val many = countStatements { list(size = 20) }

        assertThat(many).isEqualTo(few)
    }

    private fun countStatements(request: () -> Response): Long {
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        statistics.clear()
        statistics.isStatisticsEnabled = true
        try {
            assertThat(request().statusCode).isEqualTo(200)
        } finally {
            statistics.isStatisticsEnabled = false
        }
        return statistics.prepareStatementCount
    }

    private fun saveBlocks(): SavedBlocks {
        val noNickname = createAndSaveEmailMember(email = "nonick@example.com", password = "pw", memberId = "nonick")
        val withdrawn = createAndSaveMember(memberId = "withdrawn", email = "withdrawn@example.com", socialId = "w")
        val orphan = createAndSaveMember(memberId = "orphan", email = "orphan@example.com", socialId = "o")
        return SavedBlocks(
            profiled = saveBlock(saveProfiledMember(), NEWEST),
            noNickname = saveBlock(noNickname, NEWEST.minusHours(1)),
            withdrawn = saveBlock(withdrawn, NEWEST.minusHours(2)).also { withdraw(withdrawn) },
            orphan = saveBlock(orphan, NEWEST.minusHours(3)).also { deleteWithoutForeignKeyChecks(orphan) }
        )
    }

    private fun saveProfiledMember(): MemberJpaEntity =
        createAndSaveMember(
            memberId = "profiled",
            nickname = "프로필회원",
            email = "profiled@example.com",
            socialId = "profiled-social",
            profileImage = "https://cdn.example.com/profiled.png"
        )

    private fun saveBlock(blocked: MemberJpaEntity, createdAt: LocalDateTime): MemberBlockJpaEntity {
        val block = memberBlockJpaRepository.save(MemberBlockJpaEntity(blocker = viewer, blocked = blocked))
        jdbcTemplate.update("UPDATE member_block SET created_at = ? WHERE id = ?", createdAt, block.id)
        return block
    }

    private fun deleteWithoutForeignKeyChecks(member: MemberJpaEntity) {
        jdbcTemplate.execute(ConnectionCallback { connection -> deleteMember(connection, member.id) })
    }

    private fun deleteMember(connection: Connection, memberId: Long) {
        connection.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS = 0") }
        try {
            connection.prepareStatement("DELETE FROM member WHERE id = ?").use { statement ->
                statement.setLong(1, memberId)
                statement.executeUpdate()
            }
        } finally {
            connection.createStatement().use { it.execute("SET FOREIGN_KEY_CHECKS = 1") }
        }
    }

    private fun list(size: Int): Response =
        RestAssured.given()
            .headers(createAuthHeaders(viewer.id))
            .queryParam("size", size)
            .`when`()
            .get("/api/v1/blocks/members")

    private fun profiledItem(): String =
        """{"id":${blocks.profiled.id},"blockedMemberId":"profiled","blockedMemberNickname":"프로필회원",""" +
            """"blockedMemberProfileImage":"https://cdn.example.com/profiled.png","blockedAt":"2026-11-20T12:00:03"}"""

    private fun noNicknameItem(): String =
        """{"id":${blocks.noNickname.id},"blockedMemberId":"nonick","blockedMemberNickname":"",""" +
            """"blockedMemberProfileImage":"","blockedAt":"2026-11-20T11:00:03"}"""

    private fun orphanItem(): String =
        """{"id":${blocks.orphan.id},"blockedMemberId":null,"blockedMemberNickname":"",""" +
            """"blockedMemberProfileImage":"","blockedAt":"2026-11-20T09:00:03"}"""

    private data class SavedBlocks(
        val profiled: MemberBlockJpaEntity,
        val noNickname: MemberBlockJpaEntity,
        val withdrawn: MemberBlockJpaEntity,
        val orphan: MemberBlockJpaEntity
    )

    private companion object {
        val NEWEST: LocalDateTime = LocalDateTime.of(2026, 11, 20, 12, 0, 3)
    }
}
