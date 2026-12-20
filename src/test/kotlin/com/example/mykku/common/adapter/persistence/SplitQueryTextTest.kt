package com.example.mykku.common.adapter.persistence

import com.example.mykku.block.adapter.output.persistence.repository.KeywordBlockJpaRepository
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.notification.adapter.output.persistence.repository.NotificationSettingJpaRepository
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.data.jpa.repository.Query

@DisplayName("줄을 나눈 @Query - 공백을 하나로 줄이면 나누기 전 JPQL과 같다 (READ-24)")
class SplitQueryTextTest {

    @ParameterizedTest(name = "{1}")
    @MethodSource("cases")
    fun `공백을 정규화한 JPQL이 나누기 전 문자열과 같고 countQuery·nativeQuery는 그대로다`(
        repository: Class<*>,
        method: String,
        expected: String
    ) {
        val query = repository.declaredMethods.single { it.name == method }.getAnnotation(Query::class.java)

        assertThat(normalized(query.value)).isEqualTo(expected)
        assertThat(query.countQuery).isEmpty()
        assertThat(query.nativeQuery).isFalse()
    }

    private fun normalized(jpql: String): String = jpql.trim().split(WHITESPACE).joinToString(" ")

    companion object {
        private val WHITESPACE = Regex("\\s+")

        private const val KEYWORD_BLOCK_EXISTS = "SELECT CASE WHEN COUNT(kb) > 0 THEN true ELSE false END " +
            "FROM KeywordBlockJpaEntity kb WHERE kb.member.id = :memberId AND kb.keyword = :keyword"

        private const val MEMBER_BLOCK_EXISTS = "SELECT CASE WHEN COUNT(mb) > 0 THEN true ELSE false END " +
            "FROM MemberBlockJpaEntity mb WHERE mb.blocker.id = :blockerId AND mb.blocked.id = :blockedId"

        private const val DAILY_MESSAGE_COMMENT_BY_ID = "SELECT c FROM DailyMessageCommentJpaEntity c " +
            "WHERE c.id = :commentId AND c.dailyMessage.id = :dailyMessageId"

        private const val NOTIFICATION_SETTING_BY_TYPE = "SELECT s FROM NotificationSettingJpaEntity s " +
            "WHERE s.member.id = :memberId AND s.notificationType = :notificationType"

        @JvmStatic
        fun cases(): List<Arguments> = listOf(
            case<KeywordBlockJpaRepository>("existsByMemberIdAndKeyword", KEYWORD_BLOCK_EXISTS),
            case<MemberBlockJpaRepository>("existsByBlockerIdAndBlockedId", MEMBER_BLOCK_EXISTS),
            case<DailyMessageCommentJpaRepository>("findByIdAndDailyMessageId", DAILY_MESSAGE_COMMENT_BY_ID),
            case<NotificationSettingJpaRepository>("findByMemberIdAndNotificationType", NOTIFICATION_SETTING_BY_TYPE)
        )

        private inline fun <reified T> case(method: String, expected: String): Arguments =
            Arguments.of(T::class.java, method, expected)
    }
}
