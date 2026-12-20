package com.example.mykku.common.domain

import com.example.mykku.BaseRepositoryTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.dao.DataIntegrityViolationException
import org.springframework.jdbc.core.JdbcTemplate
import java.nio.charset.StandardCharsets.UTF_8

@DisplayName(
    "TEXT 칸 바이트 상한 - TextColumnPolicy가 넘는다고 보는 값만 MySQL TEXT 칸이 거절하고, " +
        "받는 값은 넘는 끝 공백 문자만 잘려 저장된다 (READ-01)"
)
class TextColumnPolicyMySqlTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    fun `검사하는 TEXT 칸 다섯 곳은 모두 utf8mb4 TEXT이고 세션은 strict 모드다`() {
        val columns = jdbcTemplate.queryForList(COLUMNS_SQL)
            .map { "${it["TABLE_NAME"]}.${it["COLUMN_NAME"]} ${it["DATA_TYPE"]} ${it["CHARACTER_SET_NAME"]}" }

        assertThat(columns).containsExactlyInAnyOrderElementsOf(CHECKED_COLUMNS)
        assertThat(jdbcTemplate.queryForObject("SELECT @@SESSION.sql_mode", String::class.java))
            .contains("STRICT_TRANS_TABLES")
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("samples")
    fun `정책이 넘는다고 보는 값만 MySQL이 거절하고 받는 값은 넘는 끝 공백 문자만 잘려 저장된다`(sample: Sample) {
        val failure = runCatching { insert(sample.text) }.exceptionOrNull()

        if (TextColumnPolicy.exceedsMaxBytes(sample.text)) {
            assertThat(failure).isInstanceOf(DataIntegrityViolationException::class.java)
            return
        }
        assertThat(failure).isNull()
        val stored = jdbcTemplate.queryForObject(SELECT_LAST, String::class.java)!!
        assertThat(sample.text).startsWith(stored)
        assertThat(stored.toByteArray(UTF_8).size).isLessThanOrEqualTo(TextColumnPolicy.MAX_BYTES)
        assertThat(sample.text.removePrefix(stored)).matches(TRUNCATED_ONLY)
    }

    private fun insert(text: String) {
        jdbcTemplate.update(INSERT, text)
    }

    data class Sample(val name: String, val text: String) {
        override fun toString(): String = name
    }

    companion object {
        private const val MAX = 65_535
        private const val INSERT = "INSERT INTO fan_note (title, content, production_date, created_at, updated_at) " +
            "VALUES ('정책', ?, '2026-01-01', NOW(6), NOW(6))"
        private const val SELECT_LAST = "SELECT content FROM fan_note WHERE id = LAST_INSERT_ID()"
        private const val COLUMNS_SQL = "SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, CHARACTER_SET_NAME " +
            "FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND (" +
            "(TABLE_NAME IN ('contest', 'event') AND COLUMN_NAME = 'description') OR " +
            "(TABLE_NAME IN ('fan_note', 'contest_winner_announcement', 'event_winner_announcement') " +
            "AND COLUMN_NAME = 'content'))"
        private val TRUNCATED_ONLY = Regex("[ \\t\\n\\u000B\\f\\r]*").toPattern()
        private val CHECKED_COLUMNS = listOf(
            "contest.description text utf8mb4",
            "event.description text utf8mb4",
            "fan_note.content text utf8mb4",
            "contest_winner_announcement.content text utf8mb4",
            "event_winner_announcement.content text utf8mb4"
        )
        private val LIMIT = "가".repeat(MAX / 3)

        @JvmStatic
        fun samples(): List<Sample> = boundaries() + trailing() + others()

        private fun boundaries(): List<Sample> = listOf(
            Sample("ASCII 65535바이트", "a".repeat(MAX)),
            Sample("ASCII 65536바이트", "a".repeat(MAX + 1)),
            Sample("한글 65535바이트", LIMIT),
            Sample("한글 65535바이트 + a", LIMIT + "a"),
            Sample("이모지 65532바이트 + aaa", "😀".repeat(16_383) + "aaa"),
            Sample("이모지 65532바이트 + aaaa", "😀".repeat(16_383) + "aaaa"),
            Sample("65532바이트 + 가", "a".repeat(MAX - 3) + "가"),
            Sample("65533바이트 + 가", "a".repeat(MAX - 2) + "가")
        )

        private fun trailing(): List<Sample> =
            listOf("0020", "0009", "000A", "000B", "000C", "000D").map { hex ->
                Sample("한글 65535바이트 + U+$hex 3개", LIMIT + hex.toInt(16).toChar().toString().repeat(3))
            } + listOf(
                Sample("공백만 131070바이트", " ".repeat(MAX * 2)),
                Sample("줄바꿈만 131070바이트", "\n".repeat(MAX * 2)),
                Sample("65532바이트 + 가 + 공백", "a".repeat(MAX - 3) + "가 "),
                Sample("65533바이트 + 가 + 공백", "a".repeat(MAX - 2) + "가 ")
            )

        private fun others(): List<Sample> =
            listOf("00A0", "3000", "0000", "001C", "0085", "2028", "FEFF").map { hex ->
                Sample("한글 65535바이트 + U+$hex", LIMIT + hex.toInt(16).toChar())
            } + listOf(
                Sample("넘는 부분의 공백 뒤 문자", "a".repeat(MAX - 1) + " b"),
                Sample("공백 65535바이트 + a", " ".repeat(MAX) + "a")
            )
    }
}
