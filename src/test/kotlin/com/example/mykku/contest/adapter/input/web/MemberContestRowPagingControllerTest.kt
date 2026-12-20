package com.example.mykku.contest.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.board.adapter.output.persistence.entity.BoardJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.feed.adapter.output.persistence.repository.FeedJpaRepository
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("내가 참여한 콘테스트 목록 - 참여 기록이 size를 넘을 때의 현재 페이지 규칙 통합 테스트")
class MemberContestRowPagingControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName(
        "현재 동작: 가장 오래된 C0 참여 1건과 C1 참여 21건이면 size=20 page 0은 [C1]·totalElements 1·totalPages 1·isLast true이고 " +
            "page 1은 [C1, C0]·totalElements 22·totalPages 2·isLast true다"
    )
    fun `getMyParticipatedContests - 현재 동작 - 참여 기록 기준 size개를 자른 뒤 페이지 안 중복만 걸러 첫 페이지가 C1 하나로 끝난다`() {
        val rows = saveRows()

        requestMyContests(rows.member, page = 0, size = 20)
            .body("data.content.id", contains(rows.c1))
            .pageInfo(totalElements = 1, totalPages = 1, isLast = true)
        requestMyContests(rows.member, page = 1, size = 20)
            .body("data.content.id", contains(rows.c1, rows.c0))
            .pageInfo(totalElements = 22, totalPages = 2, isLast = true)
    }

    @Test
    @DisplayName(
        "현재 동작: 같은 참여 기록에서 범위를 넘은 page 2는 빈 content·totalElements 22(참여 기록 수)이고, " +
            "size=1 page 0은 항목 수가 size와 같아 totalElements 22·totalPages 22·isLast false다"
    )
    fun `getMyParticipatedContests - 현재 동작 - 빈 페이지와 꽉 찬 페이지의 totalElements는 참여 기록 수다`() {
        val rows = saveRows()

        requestMyContests(rows.member, page = 2, size = 20)
            .body("data.content", empty<Any>())
            .pageInfo(totalElements = 22, totalPages = 2, isLast = true)
        requestMyContests(rows.member, page = 0, size = 1)
            .body("data.content.id", contains(rows.c1))
            .pageInfo(totalElements = 22, totalPages = 22, isLast = false)
    }

    private fun saveRows(): Rows {
        val member = createAndSaveMember()
        val board = createAndSaveBoard()
        repeat(DECOY_CONTESTS) { saveContest("앞선 콘테스트 $it") }
        val c0 = saveContest("C0")
        val c1 = saveContest("C1")
        val oldest = participate(member, c0, board)
        val c1Rows = (1..C1_ROWS).map { participate(member, c1, board) }
        setParticipatedAt(listOf(oldest) + c1Rows)
        return Rows(member, c0.id!!.toInt(), c1.id!!.toInt())
    }

    private fun setParticipatedAt(participationsOldestFirst: List<ContestParticipationJpaEntity>) {
        val times = participationsOldestFirst.indices.map { BASE_TIME.plusHours(it.toLong()) }
        participationsOldestFirst.zip(times).forEach { (row, at) -> jdbcTemplate.update(UPDATE_CREATED_AT, at, row.id) }
        val stored = participationsOldestFirst.map {
            jdbcTemplate.queryForObject(SELECT_CREATED_AT, LocalDateTime::class.java, it.id)
        }
        assertThat(stored).containsExactlyElementsOf(times).doesNotHaveDuplicates()
    }

    private fun participate(member: MemberJpaEntity, contest: ContestJpaEntity, board: BoardJpaEntity) =
        contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = member, contest = contest, feed = saveFeed(member, board))
        )

    private fun saveFeed(member: MemberJpaEntity, board: BoardJpaEntity): FeedJpaEntity =
        feedJpaRepository.save(FeedJpaEntity(title = "참여작", content = "내용", board = board, member = member))

    private fun saveContest(title: String): ContestJpaEntity = contestJpaRepository.save(
        ContestJpaEntity(
            title = title,
            startedAt = LocalDateTime.now().minusDays(1),
            expiredAt = LocalDateTime.now().plusDays(7),
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
    )

    private fun requestMyContests(member: MemberJpaEntity, page: Int, size: Int): ValidatableResponse =
        RestAssured.given()
            .header("Authorization", getBearerToken(member.id))
            .queryParam("page", page)
            .queryParam("size", size)
            .`when`()
            .get("/api/v1/members/me/contests")
            .then()
            .statusCode(200)

    private fun ValidatableResponse.pageInfo(totalElements: Int, totalPages: Int, isLast: Boolean) =
        body("data.totalElements", equalTo(totalElements))
            .body("data.totalPages", equalTo(totalPages))
            .body("data.isLast", equalTo(isLast))

    private data class Rows(val member: MemberJpaEntity, val c0: Int, val c1: Int)

    private companion object {
        const val DECOY_CONTESTS = 3
        const val C1_ROWS = 21
        const val UPDATE_CREATED_AT = "UPDATE contest_participation SET created_at = ? WHERE id = ?"
        const val SELECT_CREATED_AT = "SELECT created_at FROM contest_participation WHERE id = ?"
        val BASE_TIME: LocalDateTime = LocalDateTime.of(2026, 3, 1, 9, 0)
    }
}
