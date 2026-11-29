package com.example.mykku.member.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.achievement.domain.vo.ActivityType
import com.example.mykku.auth.adapter.input.web.dto.RefreshTokenRequest
import com.example.mykku.auth.exception.AuthErrorCode
import com.example.mykku.contest.domain.vo.ContestStatusType
import com.example.mykku.event.domain.vo.EventStatusType
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.notification.domain.vo.NotificationType
import com.example.mykku.preference.domain.vo.GenreType
import com.example.mykku.preference.domain.vo.GoodsType
import com.example.mykku.preference.domain.vo.MoodType
import com.example.mykku.report.domain.vo.ReportReason
import com.example.mykku.report.domain.vo.ReportStatus
import com.example.mykku.report.domain.vo.ReportTargetType
import io.restassured.RestAssured
import io.restassured.http.ContentType
import io.restassured.response.ValidatableResponse
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.jdbc.support.GeneratedKeyHolder
import java.time.LocalDate
import java.time.LocalDateTime

@DisplayName("회원 탈퇴 실경로 통합 테스트")
class MemberWithdrawalControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `탈퇴 전 데이터는 member를 참조하는 FK마다 탈퇴 회원과 다른 회원을 가리키는 행을 하나씩 가진다`() {
        val scenario = saveScenario()
        val schemaKeys = memberForeignKeysInSchema()

        assertThat(SET_NULL_KEYS + CASCADE_KEYS).containsExactlyInAnyOrderElementsOf(schemaKeys)
        assertThat(referencedMembers(scenario.withdrawnRows)).isEqualTo(schemaKeys.associateWith { scenario.withdrawn })
        assertThat(referencedMembers(scenario.otherRows)).isEqualTo(schemaKeys.associateWith { scenario.other })
    }

    @Test
    fun `연관 데이터를 모두 가진 회원이 탈퇴하면 204와 빈 본문을 돌려주고 그 회원의 member 행만 지운다`() {
        val scenario = saveScenario()
        val survivors = listOf(scenario.other, scenario.third)
        val survivorsBefore = survivors.map { findRow("member", it) }

        withdrawByApi(getBearerToken(scenario.withdrawn))

        assertThat(findRow("member", scenario.withdrawn)).isNull()
        assertThat(survivors.map { findRow("member", it) }).doesNotContainNull().isEqualTo(survivorsBefore)
    }

    @Test
    fun `탈퇴하면 남는 데이터 10종은 행이 그대로 남고 탈퇴 회원을 가리키던 FK 컬럼만 null이 된다`() {
        val scenario = saveScenario()
        val rows = SET_NULL_KEYS.associateWith { scenario.withdrawnRows.getValue(it) }
        val expected = snapshot(rows).mapValues { (key, row) -> row?.plus(key.column to null) }
        assertThat(referencedMembers(rows).values).containsOnly(scenario.withdrawn)

        withdrawByApi(getBearerToken(scenario.withdrawn))

        assertThat(snapshot(rows)).isEqualTo(expected)
    }

    @Test
    fun `탈퇴하면 지워지는 데이터 15종은 탈퇴 회원을 가리키던 행이 모두 지워진다`() {
        val scenario = saveScenario()
        val rows = CASCADE_KEYS.associateWith { scenario.withdrawnRows.getValue(it) }
        assertThat(existingKeys(rows)).isEqualTo(CASCADE_KEYS)

        withdrawByApi(getBearerToken(scenario.withdrawn))

        assertThat(existingKeys(rows)).isEmpty()
    }

    @Test
    fun `탈퇴해도 다른 회원의 같은 종류 데이터 25종은 한 컬럼도 바뀌지 않는다`() {
        val scenario = saveScenario()
        val before = snapshot(scenario.otherRows)
        assertThat(before.values).doesNotContainNull()

        withdrawByApi(getBearerToken(scenario.withdrawn))

        assertThat(snapshot(scenario.otherRows)).isEqualTo(before)
    }

    @Test
    fun `탈퇴 뒤 같은 액세스 토큰으로 내 프로필을 조회하면 401 AU201이다`() {
        val scenario = saveScenario()
        val accessToken = getBearerToken(scenario.withdrawn)
        requestMyProfile(accessToken).statusCode(200).body("data.memberId", equalTo(WITHDRAWN_MEMBER_ID))

        withdrawByApi(accessToken)

        requestMyProfile(accessToken).statusCode(401).body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))
    }

    @Test
    fun `탈퇴 뒤 같은 액세스 토큰으로 다시 탈퇴를 요청하면 401 AU201이고 데이터는 그대로다`() {
        val scenario = saveScenario()
        val accessToken = getBearerToken(scenario.withdrawn)
        withdrawByApi(accessToken)
        val before = tableContents()

        requestWithdrawal(accessToken).statusCode(401).body("code", equalTo(AuthErrorCode.UNAUTHORIZED.code))

        assertThat(tableContents()).isEqualTo(before)
    }

    @Test
    fun `탈퇴 뒤 같은 리프레시 토큰으로 토큰 갱신을 요청하면 404 MB001이다`() {
        val scenario = saveScenario()
        val refreshToken = jwtTestTokens.refresh(scenario.withdrawn)
        requestRefresh(refreshToken).statusCode(200).body("data.tokenType", equalTo("Bearer"))

        withdrawByApi(getBearerToken(scenario.withdrawn))

        requestRefresh(refreshToken).statusCode(404).body("code", equalTo(MemberErrorCode.MEMBER_NOT_FOUND.code))
    }

    private fun saveScenario(): Scenario {
        val withdrawn = saveMember(WITHDRAWN_MEMBER_ID, "탈퇴회원")
        val other = saveMember("other", "다른회원")
        val third = saveMember("third", "제3회원")
        val targets = saveTargets()
        val (withdrawnContents, otherContents) = saveCrossContents(targets, withdrawn, other)
        val withdrawnRows = saveMemberRows(withdrawn, targets, withdrawnContents, otherContents) +
            savePairRows(withdrawn, other, withdrawnContents.feed, otherContents.feed)
        val otherRows = saveMemberRows(other, targets, otherContents, withdrawnContents) +
            savePairRows(other, third, otherContents.feed, insertFeed(targets, third))
        return Scenario(withdrawn, other, third, withdrawnRows, otherRows)
    }

    private fun saveMember(memberId: String, nickname: String): Long {
        val email = "$memberId@example.com"
        return createAndSaveMember(memberId = memberId, nickname = nickname, email = email, socialId = memberId).id
    }

    private fun saveTargets(): Targets = Targets(
        board = checkNotNull(createAndSaveBoard().id),
        dailyMessage = insert(
            "daily_message",
            mapOf("title" to "하루 덕담", "content" to "오늘도 덕질", "date" to DAILY_MESSAGE_DATE)
        ),
        event = insert("event", periodValues("이벤트", EventStatusType.ACTIVE.name)),
        contest = insert("contest", periodValues("콘테스트", ContestStatusType.ACTIVE.name)),
        role = insert("role", mapOf("name" to "첫 만남", "description" to "로그인 하면 무조건 줌"))
    )

    private fun periodValues(title: String, status: String): Map<String, Any> = mapOf(
        "title" to title,
        "started_at" to FIXED_TIME,
        "expired_at" to FIXED_TIME.plusDays(30),
        "status" to status,
        "thumbnail_url" to "https://example.com/thumbnail.jpg"
    )

    private fun saveCrossContents(targets: Targets, first: Long, second: Long): Pair<Contents, Contents> {
        val firstFeed = insertFeed(targets, first)
        val secondFeed = insertFeed(targets, second)
        val firstContents = saveContents(targets, first, firstFeed, secondFeed)
        return firstContents to saveContents(targets, second, secondFeed, firstFeed)
    }

    private fun insertFeed(targets: Targets, author: Long): Long =
        insert("feed", mapOf("title" to "피드", "content" to "내용", "board_id" to targets.board, "member_id" to author))

    private fun saveContents(targets: Targets, author: Long, ownFeed: Long, commentedFeed: Long): Contents {
        val comment = mapOf("content" to "댓글", "feed_id" to commentedFeed, "member_id" to author)
        val dailyMessageComment =
            mapOf("content" to "덕담 댓글", "daily_message_id" to targets.dailyMessage, "member_id" to author)
        return Contents(ownFeed, insert("feed_comment", comment), insert("daily_message_comment", dailyMessageComment))
    }

    private fun saveMemberRows(
        member: Long,
        targets: Targets,
        own: Contents,
        liked: Contents
    ): Map<MemberForeignKey, Long> {
        val values = participationValues(targets, own) + likeValues(targets, liked) + accountValues(targets, member)
        val inserted = values.mapValues { (key, columns) -> insert(key.table, columns + (key.column to member)) }
        return contentRows(own) + inserted
    }

    private fun contentRows(own: Contents): Map<MemberForeignKey, Long> = mapOf(
        fk("feed") to own.feed,
        fk("feed_comment") to own.comment,
        fk("daily_message_comment") to own.dailyMessageComment
    )

    private fun participationValues(targets: Targets, own: Contents): Map<MemberForeignKey, Map<String, Any>> = mapOf(
        fk("event_participation") to mapOf("event_id" to targets.event),
        fk("event_attendance") to mapOf("event_id" to targets.event, "attendance_date" to ATTENDANCE_DATE),
        fk("event_entry") to mapOf("event_id" to targets.event),
        fk("contest_participation") to mapOf("contest_id" to targets.contest, "feed_id" to own.feed)
    )

    private fun likeValues(targets: Targets, liked: Contents): Map<MemberForeignKey, Map<String, Any>> = mapOf(
        fk("like_feed") to mapOf("feed_id" to liked.feed),
        fk("like_feed_comment") to mapOf("feed_comment_id" to liked.comment),
        fk("like_daily_message_comment") to mapOf("daily_message_comment_id" to liked.dailyMessageComment),
        fk("like_board") to mapOf("board_id" to targets.board)
    )

    private fun accountValues(targets: Targets, member: Long): Map<MemberForeignKey, Map<String, Any>> = mapOf(
        fk("member_genre_preference") to mapOf("genre_type" to GenreType.KPOP.name),
        fk("member_goods_preference") to mapOf("goods_type" to GoodsType.ITABAG.name),
        fk("member_mood_preference") to mapOf("mood_type" to MoodType.COZY.name),
        fk("notification_setting") to
            mapOf("notification_type" to NotificationType.FEED_LIKE.name, "is_enabled" to false),
        fk("fcm_token") to mapOf("token" to "fcm-$member", "device_id" to "device-$member", "device_type" to "IOS"),
        fk("member_role") to mapOf("role_id" to targets.role),
        fk("keyword_block") to mapOf("keyword" to "스포일러"),
        fk("member_activity_count") to mapOf("activity_type" to ActivityType.LIKE_PRESS.name, "count" to 3)
    )

    private fun savePairRows(member: Long, partner: Long, memberFeed: Long, partnerFeed: Long) = mapOf(
        fk("notification", "sender_id") to insertLikeNotification(member, partner, partnerFeed),
        fk("notification", "receiver_id") to insertLikeNotification(partner, member, memberFeed),
        fk("report", "reporter_id") to insertFeedReport(member, partner, partnerFeed),
        fk("report", "target_member_id") to insertFeedReport(partner, member, memberFeed),
        fk("member_block", "blocker_id") to insertBlock(member, partner),
        fk("member_block", "blocked_id") to insertBlock(partner, member)
    )

    private fun insertLikeNotification(sender: Long, receiver: Long, feed: Long): Long = insert(
        "notification",
        mapOf(
            "type" to NotificationType.FEED_LIKE.name,
            "sender_id" to sender,
            "receiver_id" to receiver,
            "content" to "회원님의 피드를 좋아합니다.",
            "is_read" to false,
            "related_resource_id" to feed,
            "related_resource_type" to "FEED"
        )
    )

    private fun insertFeedReport(reporter: Long, author: Long, feed: Long): Long = insert(
        "report",
        mapOf(
            "reporter_id" to reporter,
            "target_type" to ReportTargetType.FEED.name,
            "target_id" to feed,
            "target_member_id" to author,
            "reason" to ReportReason.SPAM.name,
            "status" to ReportStatus.PENDING.name
        )
    )

    private fun insertBlock(blocker: Long, blocked: Long): Long =
        insert("member_block", mapOf("blocker_id" to blocker, "blocked_id" to blocked))

    private fun insert(table: String, values: Map<String, Any>): Long {
        val row = values + mapOf("created_at" to FIXED_TIME, "updated_at" to FIXED_TIME)
        val sql = "INSERT INTO $table (${row.keys.joinToString()}) VALUES (${row.keys.joinToString { ":$it" }})"
        val keyHolder = GeneratedKeyHolder()
        NamedParameterJdbcTemplate(jdbcTemplate).update(sql, MapSqlParameterSource(row), keyHolder)
        return checkNotNull(keyHolder.key).toLong()
    }

    private fun snapshot(rows: Map<MemberForeignKey, Long>): Map<MemberForeignKey, Map<String, Any?>?> =
        rows.mapValues { (key, id) -> findRow(key.table, id) }

    private fun findRow(table: String, id: Long): Map<String, Any?>? =
        jdbcTemplate.queryForList("SELECT * FROM $table WHERE id = ?", id).singleOrNull()

    private fun referencedMembers(rows: Map<MemberForeignKey, Long>): Map<MemberForeignKey, Any?> =
        snapshot(rows).mapValues { (key, row) -> row?.get(key.column) }

    private fun existingKeys(rows: Map<MemberForeignKey, Long>): Set<MemberForeignKey> =
        snapshot(rows).filterValues { it != null }.keys

    private fun tableContents(): Map<String, List<Map<String, Any?>>> =
        ((SET_NULL_KEYS + CASCADE_KEYS).map { it.table } + "member").distinct()
            .associateWith { jdbcTemplate.queryForList("SELECT * FROM $it ORDER BY id") }

    private fun memberForeignKeysInSchema(): List<MemberForeignKey> =
        jdbcTemplate.query(MEMBER_FOREIGN_KEY_COLUMNS) { rs, _ -> MemberForeignKey(rs.getString(1), rs.getString(2)) }

    private fun requestWithdrawal(bearer: String): ValidatableResponse =
        RestAssured.given().header("Authorization", bearer).`when`().delete("/api/v1/members/me").then()

    private fun withdrawByApi(bearer: String) {
        val body = requestWithdrawal(bearer).statusCode(204).extract().asString()
        assertThat(body).isEmpty()
    }

    private fun requestMyProfile(bearer: String): ValidatableResponse =
        RestAssured.given().header("Authorization", bearer).`when`().get("/api/v1/members/me").then()

    private fun requestRefresh(refreshToken: String): ValidatableResponse =
        RestAssured.given().contentType(ContentType.JSON).body(RefreshTokenRequest(refreshToken = refreshToken))
            .`when`().post("/api/v1/auth/refresh").then()

    private data class MemberForeignKey(val table: String, val column: String) {
        override fun toString(): String = "$table.$column"
    }

    private data class Targets(
        val board: Long,
        val dailyMessage: Long,
        val event: Long,
        val contest: Long,
        val role: Long
    )

    private data class Contents(val feed: Long, val comment: Long, val dailyMessageComment: Long)

    private data class Scenario(
        val withdrawn: Long,
        val other: Long,
        val third: Long,
        val withdrawnRows: Map<MemberForeignKey, Long>,
        val otherRows: Map<MemberForeignKey, Long>
    )

    private companion object {
        const val WITHDRAWN_MEMBER_ID = "withdrawn"
        const val MEMBER_FOREIGN_KEY_COLUMNS = "SELECT TABLE_NAME, COLUMN_NAME " +
            "FROM information_schema.KEY_COLUMN_USAGE " +
            "WHERE CONSTRAINT_SCHEMA = DATABASE() AND REFERENCED_TABLE_NAME = 'member'"
        val FIXED_TIME: LocalDateTime = LocalDateTime.of(2026, 1, 1, 9, 0)
        val DAILY_MESSAGE_DATE: LocalDate = LocalDate.of(2026, 1, 1)
        val ATTENDANCE_DATE: LocalDate = LocalDate.of(2026, 1, 2)
        val SET_NULL_KEYS = setOf(
            fk("feed"), fk("feed_comment"), fk("daily_message_comment"), fk("event_participation"),
            fk("event_attendance"), fk("event_entry"), fk("contest_participation"), fk("notification", "sender_id"),
            fk("report", "reporter_id"), fk("report", "target_member_id")
        )
        val CASCADE_KEYS = setOf(
            fk("like_feed"), fk("like_feed_comment"), fk("like_daily_message_comment"), fk("like_board"),
            fk("member_genre_preference"), fk("member_goods_preference"), fk("member_mood_preference"),
            fk("notification", "receiver_id"), fk("notification_setting"), fk("fcm_token"), fk("member_role"),
            fk("member_activity_count"), fk("member_block", "blocker_id"), fk("member_block", "blocked_id"),
            fk("keyword_block")
        )

        fun fk(table: String, column: String = "member_id") = MemberForeignKey(table, column)
    }
}
