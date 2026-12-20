package com.example.mykku.notice.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.notice.adapter.output.persistence.entity.NoticeJpaEntity
import com.example.mykku.notice.adapter.output.persistence.repository.NoticeJpaRepository
import com.example.mykku.notice.domain.vo.NoticeStatus
import com.example.mykku.util.HibernateStatisticsDelta
import com.example.mykku.util.NoticeSeedTime.SEED_TIME
import io.restassured.RestAssured
import jakarta.persistence.EntityManagerFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpHeaders
import java.time.LocalDateTime

@DisplayName("앱 공지 목록·상세의 요청당 SQL 수(N+1 없음, 토큰과 무관)")
class NoticeStatementCountTest : BaseControllerTest() {

    @Autowired
    private lateinit var noticeJpaRepository: NoticeJpaRepository

    @Autowired
    private lateinit var entityManagerFactory: EntityManagerFactory

    @Test
    @DisplayName(
        "목록은 덜 찬 첫 쪽 1문장(count 생략)·꽉 찬 쪽 2문장·마지막 쪽 너머 2문장이고, 상세는 보이든 안 보이든 1문장이며, " +
            "유효 토큰은 회원 조회 1문장이 더해지고 테스터 토큰도 같다(테스터 목록 꽉 찬 쪽·테스터만 공지 상세 포함)"
    )
    fun `요청당 SQL 수`() {
        val id = (1L..3L).map { save(PAST.plusDays(it)) }.first()
        val testerOnly = save(publishedAt = null, status = NoticeStatus.TESTER_ONLY)
        val token = getBearerToken(createAndSaveMember().id!!)
        val tester = createAndSaveMember(memberId = "tester01", email = "tester@example.com", socialId = "tester")
        markTester(tester.id)

        val actual = anonymousStatements(id) + tokenStatements(id, "유효", token) +
            tokenStatements(id, "테스터", getBearerToken(tester.id)) + testerStatements(testerOnly, tester.id)

        assertThat(actual).containsExactlyInAnyOrderEntriesOf(EXPECTED)
    }

    private fun anonymousStatements(id: Long): Map<String, Long> = linkedMapOf(
        "목록 덜 찬 첫 쪽" to statements(LIST_PATH),
        "목록 꽉 찬 첫 쪽" to statements(LIST_PATH, mapOf("size" to "2")),
        "목록 마지막 쪽 너머" to statements(LIST_PATH, mapOf("page" to "5", "size" to "2")),
        "상세" to statements("$LIST_PATH/$id"),
        "상세 안 보임" to statements("$LIST_PATH/999999", status = 404)
    )

    private fun tokenStatements(id: Long, label: String, token: String): Map<String, Long> = linkedMapOf(
        "목록 $label 토큰" to statements(LIST_PATH, authorization = token),
        "상세 $label 토큰" to statements("$LIST_PATH/$id", authorization = token)
    )

    private fun testerStatements(testerOnly: Long, testerPk: Long): Map<String, Long> = linkedMapOf(
        "목록 테스터 꽉 찬 첫 쪽" to statements(LIST_PATH, mapOf("size" to "2"), getBearerToken(testerPk)),
        "상세 테스터만 공지 테스터 토큰" to statements("$LIST_PATH/$testerOnly", authorization = getBearerToken(testerPk)),
        "상세 테스터만 공지 비로그인" to statements("$LIST_PATH/$testerOnly", status = 404)
    )

    private fun statements(
        path: String,
        query: Map<String, String> = emptyMap(),
        authorization: String? = null,
        status: Int = 200
    ): Long = HibernateStatisticsDelta(entityManagerFactory).statements {
        val spec = RestAssured.given().queryParams(query)
        authorization?.let { spec.header(HttpHeaders.AUTHORIZATION, it) }
        assertThat(spec.get(path).statusCode).`as`(path).isEqualTo(status)
    }

    private fun save(publishedAt: LocalDateTime?, status: NoticeStatus = NoticeStatus.PUBLISHED): Long {
        val entity = NoticeJpaEntity(
            title = "공지", content = "본문", status = status, isPinned = false,
            publishedAt = publishedAt, createdAt = SEED_TIME, updatedAt = SEED_TIME
        )
        return noticeJpaRepository.save(entity).id!!
    }

    private companion object {
        const val LIST_PATH = "/api/v1/notices"
        val PAST: LocalDateTime = LocalDateTime.of(2026, 1, 5, 9, 0)
        val EXPECTED = linkedMapOf(
            "목록 덜 찬 첫 쪽" to 1L,
            "목록 꽉 찬 첫 쪽" to 2L,
            "목록 마지막 쪽 너머" to 2L,
            "목록 유효 토큰" to 2L,
            "목록 테스터 토큰" to 2L,
            "상세" to 1L,
            "상세 유효 토큰" to 2L,
            "상세 테스터 토큰" to 2L,
            "상세 안 보임" to 1L,
            "목록 테스터 꽉 찬 첫 쪽" to 3L,
            "상세 테스터만 공지 테스터 토큰" to 2L,
            "상세 테스터만 공지 비로그인" to 1L
        )
    }
}
