package com.example.mykku.contest.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestParticipationJpaEntity
import com.example.mykku.contest.adapter.output.persistence.entity.ContestWinnerJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestParticipationJpaRepository
import com.example.mykku.contest.adapter.output.persistence.repository.ContestWinnerJpaRepository
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.feed.adapter.output.persistence.FeedJpaRepository
import com.example.mykku.feed.adapter.output.persistence.entity.FeedJpaEntity
import com.example.mykku.member.adapter.output.persistence.entity.MemberJpaEntity
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Named.named
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.LocalDateTime

@DisplayName("수상 소감 수정 API 통합 테스트")
class AcceptanceSpeechControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var contestParticipationJpaRepository: ContestParticipationJpaRepository

    @Autowired
    private lateinit var contestWinnerJpaRepository: ContestWinnerJpaRepository

    @Autowired
    private lateinit var feedJpaRepository: FeedJpaRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("수상 소감 수정 - 수상자 본인이 보내면 200이고 DB에서 소감만 바뀐다")
    fun `updateAcceptanceSpeech - 본인 요청은 200이고 DB의 소감만 바뀐다`() {
        val fixture = saveWinnerFixture()

        patchSpeech(fixture.winnerId, fixture.owner.id, "새 수상 소감")
            .statusCode(200)
            .body("data.winnerId", equalTo(fixture.winnerId.toInt()))
            .body("data.acceptanceSpeech", equalTo("새 수상 소감"))
        assertThat(jdbcTemplate.queryForMap(SELECT_WINNER, fixture.winnerId)).isEqualTo(
            mapOf(
                "winner_rank" to 1,
                "award_title" to "최우수상",
                "description" to "수상 설명",
                "acceptance_speech" to "새 수상 소감"
            )
        )
    }

    @Test
    @DisplayName("수상 소감 수정 - 앞뒤 공백·줄바꿈이 있는 소감도 다듬지 않고 그대로 저장하고 응답한다")
    fun `updateAcceptanceSpeech - 앞뒤 공백과 줄바꿈도 그대로 저장한다`() {
        val fixture = saveWinnerFixture()
        val speech = "  새 수상 소감\n"

        patchSpeech(fixture.winnerId, fixture.owner.id, speech)
            .statusCode(200)
            .body("data.acceptanceSpeech", equalTo(speech))
        assertThat(storedSpeech(fixture.winnerId)).isEqualTo(speech)
    }

    @Test
    @DisplayName("수상 소감 수정 - 수상자가 아닌 회원(같은 콘테스트 참여자 포함)이 보내면 403 CN201이고 DB의 소감은 그대로다")
    fun `updateAcceptanceSpeech - 수상자가 아닌 회원이 보내면 403 CN201이고 소감은 바뀌지 않는다`() {
        val fixture = saveWinnerFixture()

        listOf(fixture.other, fixture.bystander).forEach {
            patchSpeech(fixture.winnerId, it.id, "남이 쓴 소감")
                .statusCode(403)
                .body("code", equalTo(ContestErrorCode.NOT_WINNER_OWNER.code))
        }
        assertThat(storedSpeech(fixture.winnerId)).isEqualTo(ORIGINAL_SPEECH)
    }

    @Test
    @DisplayName("수상 소감 수정 - 현재 동작 - 참여 회원이 탈퇴해 member_id가 NULL인 수상 기록은 어느 회원이 보내도 403 CN201")
    fun `updateAcceptanceSpeech - 현재 동작 - 참여 회원이 탈퇴한 수상 기록은 어느 회원이 보내도 403 CN201이다`() {
        val fixture = saveWinnerFixture()
        withdraw(fixture.owner)
        assertThat(storedParticipantId(fixture.winnerId)).isNull()

        listOf(fixture.other, fixture.bystander).forEach {
            patchSpeech(fixture.winnerId, it.id, "탈퇴 뒤 소감")
                .statusCode(403)
                .body("code", equalTo(ContestErrorCode.NOT_WINNER_OWNER.code))
        }
        assertThat(storedSpeech(fixture.winnerId)).isEqualTo(ORIGINAL_SPEECH)
    }

    @Test
    @DisplayName("수상 소감 수정 - 수상 기록이 있어도 없는 winnerId면 404 CN002")
    fun `updateAcceptanceSpeech - 없는 winnerId는 404 CN002다`() {
        val fixture = saveWinnerFixture()

        patchSpeech(MISSING_WINNER_ID, fixture.owner.id, "새 수상 소감")
            .statusCode(404)
            .body("code", equalTo(ContestErrorCode.CONTEST_WINNER_NOT_FOUND.code))
    }

    @ParameterizedTest(name = "{displayName} [{0}]")
    @MethodSource("blankSpeeches")
    @DisplayName("수상 소감 수정 - 비었거나 공백만 있는 소감은 400 C101이고 DB의 소감은 그대로다")
    fun `updateAcceptanceSpeech - 비었거나 공백만 있는 소감은 400 C101이다`(speech: String) {
        val fixture = saveWinnerFixture()

        patchSpeech(fixture.winnerId, fixture.owner.id, speech)
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
        assertThat(storedSpeech(fixture.winnerId)).isEqualTo(ORIGINAL_SPEECH)
    }

    @Test
    @DisplayName("수상 소감 수정 - 공백 없는 1001자 소감은 400 C101이고 DB의 소감은 그대로다")
    fun `updateAcceptanceSpeech - 1001자 소감은 400 C101이다`() {
        val fixture = saveWinnerFixture()

        patchSpeech(fixture.winnerId, fixture.owner.id, "가".repeat(1001))
            .statusCode(400)
            .body("code", equalTo(CommonErrorCode.INVALID_INPUT.code))
        assertThat(storedSpeech(fixture.winnerId)).isEqualTo(ORIGINAL_SPEECH)
    }

    @Test
    @DisplayName("수상 소감 수정 - 정확히 1000자인 소감은 200이고 DB에 1000자 그대로 저장된다")
    fun `updateAcceptanceSpeech - 1000자 소감은 200이고 그대로 저장된다`() {
        val fixture = saveWinnerFixture()
        val speech = "가".repeat(1000)

        patchSpeech(fixture.winnerId, fixture.owner.id, speech)
            .statusCode(200)
            .body("data.acceptanceSpeech", equalTo(speech))
        assertThat(storedSpeech(fixture.winnerId)).isEqualTo(speech)
    }

    private fun saveWinnerFixture(): WinnerFixture {
        val other = saveMember("other", "10001")
        val bystander = saveMember("bystander", "10002")
        val owner = saveMember("owner", "10003")
        val contest = saveAnnouncedContest()
        participate(bystander, contest)
        val participation = participate(owner, contest)
        val winnerId = saveWinner(participation).id!!
        assertThat(listOf(owner.id, participation.id, winnerId)).doesNotHaveDuplicates()
        return WinnerFixture(winnerId, owner, other, bystander)
    }

    private fun saveMember(name: String, socialId: String): MemberJpaEntity {
        return createAndSaveMember(memberId = name, nickname = name, email = "$name@example.com", socialId = socialId)
    }

    private fun saveAnnouncedContest(): ContestJpaEntity {
        val contest = ContestJpaEntity(
            title = "수상 소감 콘테스트",
            startedAt = LocalDateTime.now().minusDays(30),
            expiredAt = LocalDateTime.now().minusDays(1),
            status = ContestStatusType.WINNER_SELECTED,
            thumbnailUrl = "https://example.com/thumbnail.jpg"
        )
        return contestJpaRepository.save(contest)
    }

    private fun participate(member: MemberJpaEntity, contest: ContestJpaEntity): ContestParticipationJpaEntity {
        val feed = feedJpaRepository.save(
            FeedJpaEntity(title = "참여작", content = "내용", board = createAndSaveBoard(), member = member)
        )
        return contestParticipationJpaRepository.save(
            ContestParticipationJpaEntity(member = member, contest = contest, feed = feed)
        )
    }

    private fun saveWinner(participation: ContestParticipationJpaEntity): ContestWinnerJpaEntity {
        val winner = ContestWinnerJpaEntity(
            winnerRank = 1,
            awardTitle = "최우수상",
            description = "수상 설명",
            acceptanceSpeech = ORIGINAL_SPEECH,
            contest = participation.contest,
            participation = participation
        )
        return contestWinnerJpaRepository.save(winner)
    }

    private fun patchSpeech(winnerId: Long, memberPk: Long, speech: String): ValidatableResponse {
        return RestAssured.given()
            .header("Authorization", getBearerToken(memberPk))
            .contentType(ContentType.JSON)
            .body(mapOf("acceptanceSpeech" to speech))
            .`when`()
            .patch("/api/v1/contests/winners/{winnerId}/acceptance-speech", winnerId)
            .then()
    }

    private fun storedSpeech(winnerId: Long): String? {
        return jdbcTemplate.queryForObject(SELECT_SPEECH, String::class.java, winnerId)
    }

    private fun storedParticipantId(winnerId: Long): Long? {
        return jdbcTemplate.queryForObject(SELECT_PARTICIPANT_ID, Long::class.javaObjectType, winnerId)
    }

    private data class WinnerFixture(
        val winnerId: Long,
        val owner: MemberJpaEntity,
        val other: MemberJpaEntity,
        val bystander: MemberJpaEntity
    )

    companion object {
        private const val ORIGINAL_SPEECH = "처음 쓴 소감"
        private const val MISSING_WINNER_ID = 999_999L
        private const val SELECT_SPEECH = "SELECT acceptance_speech FROM contest_winner WHERE id = ?"
        private const val SELECT_WINNER =
            "SELECT winner_rank, award_title, description, acceptance_speech FROM contest_winner WHERE id = ?"
        private const val SELECT_PARTICIPANT_ID =
            "SELECT p.member_id FROM contest_winner w JOIN contest_participation p ON p.id = w.participation_id " +
                "WHERE w.id = ?"

        @JvmStatic
        fun blankSpeeches(): List<Arguments> = listOf(
            Arguments.of(named("빈 문자열", "")),
            Arguments.of(named("공백·탭·줄바꿈만", " \t\n "))
        )
    }
}
