package com.example.mykku.member.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate

@DisplayName("member 참조 FK의 ON DELETE 규칙")
class MemberForeignKeyDeleteRuleTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `member를 참조하는 FK 25개의 ON DELETE 규칙은 SET NULL 10개와 CASCADE 15개다`() {
        val rules = jdbcTemplate.query(MEMBER_FOREIGN_KEY_RULES) { rs, _ ->
            "${rs.getString(1)}.${rs.getString(2)} ${rs.getString(3)}"
        }

        assertThat(rules).`as`(GUIDE).containsExactlyInAnyOrderElementsOf(EXPECTED_RULES)
    }

    private companion object {
        const val MEMBER_FOREIGN_KEY_RULES = "SELECT k.TABLE_NAME, k.COLUMN_NAME, r.DELETE_RULE " +
            "FROM information_schema.REFERENTIAL_CONSTRAINTS r " +
            "JOIN information_schema.KEY_COLUMN_USAGE k ON k.CONSTRAINT_SCHEMA = r.CONSTRAINT_SCHEMA " +
            "AND k.TABLE_NAME = r.TABLE_NAME AND k.CONSTRAINT_NAME = r.CONSTRAINT_NAME " +
            "WHERE r.CONSTRAINT_SCHEMA = DATABASE() AND r.REFERENCED_TABLE_NAME = 'member'"
        const val GUIDE = "기대 목록은 바라는 값이 아니라 지금 마이그레이션이 만든 스키마 값이다. member를 참조하는 FK를 " +
            "더하거나 ON DELETE를 바꾸면 MemberWithdrawalControllerTest의 SET_NULL_KEYS·CASCADE_KEYS와 탈퇴 데이터도 고친다"
        val EXPECTED_RULES = listOf(
            "contest_participation.member_id SET NULL",
            "daily_message_comment.member_id SET NULL",
            "event_attendance.member_id SET NULL",
            "event_entry.member_id SET NULL",
            "event_participation.member_id SET NULL",
            "feed.member_id SET NULL",
            "feed_comment.member_id SET NULL",
            "notification.sender_id SET NULL",
            "report.reporter_id SET NULL",
            "report.target_member_id SET NULL",
            "fcm_token.member_id CASCADE",
            "keyword_block.member_id CASCADE",
            "like_board.member_id CASCADE",
            "like_daily_message_comment.member_id CASCADE",
            "like_feed.member_id CASCADE",
            "like_feed_comment.member_id CASCADE",
            "member_activity_count.member_id CASCADE",
            "member_block.blocked_id CASCADE",
            "member_block.blocker_id CASCADE",
            "member_genre_preference.member_id CASCADE",
            "member_goods_preference.member_id CASCADE",
            "member_mood_preference.member_id CASCADE",
            "member_role.member_id CASCADE",
            "notification.receiver_id CASCADE",
            "notification_setting.member_id CASCADE"
        )
    }
}
