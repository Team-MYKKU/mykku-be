package com.example.mykku.admin.adapter.input.web

import com.example.mykku.BaseControllerTest
import com.example.mykku.common.exception.DomainErrorCode
import com.example.mykku.contest.adapter.output.persistence.entity.ContestJpaEntity
import com.example.mykku.contest.adapter.output.persistence.repository.ContestJpaRepository
import com.example.mykku.contest.exception.ContestErrorCode
import com.example.mykku.event.adapter.output.persistence.entity.EventJpaEntity
import com.example.mykku.event.adapter.output.persistence.repository.EventJpaRepository
import com.example.mykku.event.exception.EventErrorCode
import com.example.mykku.util.ErrorResponseBytes
import io.restassured.RestAssured
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import java.time.LocalDateTime

@DisplayName(
    "어드민 콘테스트·이벤트 삭제·수정·당첨자 화면의 id 경계 - 0·음수·없는 id는 모두 조회 실패 404 CN001·EV001 JSON이고, " +
        "목록이 빈 어드민 목록 화면도 삭제 확인 건수·유형 조회를 거쳐 200이다 (READ-06 기준)"
)
class AdminContestEventLookupIdBoundaryControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var contestJpaRepository: ContestJpaRepository

    @Autowired
    private lateinit var eventJpaRepository: EventJpaRepository

    @ParameterizedTest(name = "{0} {1} id={2}")
    @MethodSource("cases")
    fun `0 이하·없는 id는 조회 실패 404이고 다른 행은 그대로다`(
        method: String,
        path: String,
        id: Long,
        expected: DomainErrorCode
    ) {
        saveOtherContestAndEvent()

        ErrorResponseBytes.assertExact(request(method, path.replace(ID, id.toString())), expected)
        assertThat(contestJpaRepository.count()).isEqualTo(1)
        assertThat(eventJpaRepository.count()).isEqualTo(1)
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["/admin/contest", "/admin/event"])
    fun `목록이 비어도 어드민 목록 화면은 200 HTML이다`(path: String) {
        val response = request(GET, path)

        assertThat(response.statusCode).isEqualTo(200)
        assertThat(response.contentType).isEqualTo(HTML_UTF8)
    }

    private fun request(method: String, path: String): Response =
        RestAssured.given().sessionId(getAdminSessionId())
            .urlEncodingEnabled(false).redirects().follow(false).`when`().request(method, path)

    private fun saveOtherContestAndEvent() {
        contestJpaRepository.save(
            ContestJpaEntity(title = "다른 콘테스트", startedAt = STARTED_AT, expiredAt = EXPIRED_AT, thumbnailUrl = IMAGE)
        )
        eventJpaRepository.save(
            EventJpaEntity(title = "다른 이벤트", startedAt = STARTED_AT, expiredAt = EXPIRED_AT, thumbnailUrl = IMAGE)
        )
    }

    companion object {
        private const val ID = "{id}"
        private const val GET = "GET"
        private const val DELETE = "DELETE"
        private const val HTML_UTF8 = "text/html;charset=UTF-8"
        private const val IMAGE = "https://test-bucket.s3.amazonaws.com/thumb.jpg"
        private val STARTED_AT = LocalDateTime.of(2026, 1, 1, 0, 0)
        private val EXPIRED_AT = LocalDateTime.of(2026, 1, 31, 0, 0)
        private val IDS = listOf(0L, -1L, 999_999L)
        private val PATHS = listOf(
            Arguments.of(DELETE, "/admin/api/v1/contests/$ID", ContestErrorCode.CONTEST_NOT_FOUND),
            Arguments.of(GET, "/admin/contest/$ID/edit", ContestErrorCode.CONTEST_NOT_FOUND),
            Arguments.of(DELETE, "/admin/api/v1/events/$ID", EventErrorCode.EVENT_NOT_FOUND),
            Arguments.of(GET, "/admin/event/$ID/edit", EventErrorCode.EVENT_NOT_FOUND),
            Arguments.of(GET, "/admin/event/$ID/winners", EventErrorCode.EVENT_NOT_FOUND)
        )

        @JvmStatic
        fun cases(): List<Arguments> = PATHS.flatMap { path ->
            val (method, template, error) = path.get()
            IDS.map { Arguments.of(method, template, it, error) }
        }
    }
}
