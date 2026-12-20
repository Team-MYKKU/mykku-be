package com.example.mykku.admin.adapter.input.web

import ch.qos.logback.classic.Level
import com.example.mykku.BaseControllerTest
import com.example.mykku.admin.config.AdminSecurityProperties
import com.example.mykku.admin.exception.AdminErrorCode
import com.example.mykku.common.exception.CommonErrorCode
import com.example.mykku.member.application.dto.ChangeTesterCommand
import com.example.mykku.member.application.port.input.ChangeTesterUseCase
import com.example.mykku.member.application.usecase.ChangeTesterUseCaseImpl
import com.example.mykku.member.exception.MemberErrorCode
import com.example.mykku.util.ErrorResponseBytes
import com.example.mykku.util.LogCapture
import io.restassured.RestAssured
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate

@DisplayName("어드민 테스터 지정·해제 API 통합 테스트 (PUT·DELETE /admin/api/v1/members/{memberId}/tester)")
class AdminMemberTesterApiControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var properties: AdminSecurityProperties

    @Autowired
    private lateinit var changeTesterUseCase: ChangeTesterUseCase

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    private lateinit var sessionId: String

    @BeforeEach
    fun setUp() {
        sessionId = getAdminSessionId()
    }

    @AfterEach
    fun tearDown() {
        properties.crossOriginGuard.enabled = false
    }

    @Nested
    @DisplayName("지정")
    inner class Assign {

        @Test
        @DisplayName("지정하면 200 회원 아이디·닉네임·isTester 참이고 is_tester가 참이며, 커밋 뒤 INFO 로그 한 줄을 남긴다")
        fun `지정 - 응답과 로그`() {
            val member = createAndSaveMember(memberId = "tester01", nickname = "테스터")

            val response = LogCapture(ChangeTesterUseCaseImpl::class.java).use { capture ->
                admin().put(path(member.id)).also {
                    assertThat(capture.messages(Level.INFO))
                        .containsExactly("admin change tester memberPk=${member.id} isTester=true")
                }
            }

            assertJsonBytes(response, ASSIGNED_BODY)
            assertThat(isTester(member.id)).isTrue()
        }

        @Test
        @DisplayName("이미 테스터인 회원을 다시 지정해도 200이고 그대로 테스터다(멱등)")
        fun `지정은 멱등이다`() {
            val member = createAndSaveMember(memberId = "tester01", nickname = "테스터")
            admin().put(path(member.id)).then().statusCode(200)

            assertJsonBytes(admin().put(path(member.id)), ASSIGNED_BODY)
            assertThat(isTester(member.id)).isTrue()
        }

        @Test
        @DisplayName("프로필을 아직 정하지 않은 회원도 지정할 수 있고 아이디·닉네임은 null이다")
        fun `프로필 미완성 회원 지정`() {
            val member = createAndSaveEmailMember(email = "new@example.com", password = "encoded")

            assertJsonBytes(
                admin().put(path(member.id)),
                """{"message":"테스터로 지정했습니다","data":{"memberId":null,"nickname":null,"isTester":true}}"""
            )
        }
    }

    @Nested
    @DisplayName("해제")
    inner class Release {

        @Test
        @DisplayName("해제하면 200 isTester 거짓이고 is_tester가 거짓이며, 테스터가 아닌 회원을 해제해도 200이다")
        fun `해제 - 응답과 멱등`() {
            val member = createAndSaveMember(memberId = "tester01", nickname = "테스터")
            admin().put(path(member.id)).then().statusCode(200)

            assertJsonBytes(admin().delete(path(member.id)), RELEASED_BODY)
            assertJsonBytes(admin().delete(path(member.id)), RELEASED_BODY)
            assertThat(isTester(member.id)).isFalse()
        }

        @Test
        @DisplayName("해제는 커밋 뒤 isTester=false 로그를 남긴다")
        fun `해제 로그`() {
            val member = createAndSaveMember()

            LogCapture(ChangeTesterUseCaseImpl::class.java).use { capture ->
                admin().delete(path(member.id)).then().statusCode(200)
                assertThat(capture.messages(Level.INFO))
                    .containsExactly("admin change tester memberPk=${member.id} isTester=false")
            }
        }
    }

    @Nested
    @DisplayName("실패")
    inner class Failure {

        @Test
        @DisplayName("없는 회원은 지정·해제 모두 404 MB001이고 로그를 남기지 않는다")
        fun `없는 회원은 404 MB001`() {
            val other = createAndSaveMember()

            LogCapture(ChangeTesterUseCaseImpl::class.java).use { capture ->
                ErrorResponseBytes.assertExact(admin().put(path(other.id + 1000)), MemberErrorCode.MEMBER_NOT_FOUND)
                ErrorResponseBytes.assertExact(admin().delete(path(other.id + 1000)), MemberErrorCode.MEMBER_NOT_FOUND)
                assertThat(capture.messages(Level.INFO)).isEmpty()
            }
            assertThat(isTester(other.id)).isFalse()
        }

        @Test
        @DisplayName("숫자가 아닌 경로 값은 400 C106이다")
        fun `숫자가 아닌 경로는 400 C106`() {
            ErrorResponseBytes.assertExact(admin().put("$MEMBERS/abc/tester"), CommonErrorCode.INVALID_PARAMETER_TYPE)
            val delete = admin().delete("$MEMBERS/abc/tester")
            ErrorResponseBytes.assertExact(delete, CommonErrorCode.INVALID_PARAMETER_TYPE)
        }

        @Test
        @DisplayName("관리자 세션이 없으면 401 AD202이고 지정되지 않는다")
        fun `세션 없음은 401`() {
            val member = createAndSaveMember()

            ErrorResponseBytes.assertExact(anonymous().put(path(member.id)), AdminErrorCode.UNAUTHORIZED)

            assertThat(isTester(member.id)).isFalse()
        }

        @Test
        @DisplayName("교차 출처 쓰기 거부를 켜면 다른 출처의 지정은 401 AD202이고 지정되지 않는다")
        fun `교차 출처 지정은 401`() {
            val member = createAndSaveMember()
            properties.crossOriginGuard.enabled = true

            val response = admin().header("Sec-Fetch-Site", "cross-site").header("Origin", "https://evil.example")
                .put(path(member.id))

            ErrorResponseBytes.assertExact(response, AdminErrorCode.UNAUTHORIZED)
            assertThat(isTester(member.id)).isFalse()
        }

        @Test
        @DisplayName("지정을 부른 트랜잭션이 롤백되면 테스터가 아니고 로그를 남기지 않는다(로그는 커밋 뒤에만)")
        fun `롤백된 지정은 로그가 없다`() {
            val member = createAndSaveMember()

            LogCapture(ChangeTesterUseCaseImpl::class.java).use { capture ->
                TransactionTemplate(transactionManager).executeWithoutResult { status ->
                    changeTesterUseCase.execute(ChangeTesterCommand(memberPk = member.id, isTester = true))
                    status.setRollbackOnly()
                }
                assertThat(capture.messages(Level.INFO)).isEmpty()
            }
            assertThat(isTester(member.id)).isFalse()
        }
    }

    @Nested
    @DisplayName("탈퇴·재가입")
    inner class Withdrawal {

        @Test
        @DisplayName("테스터가 탈퇴하면 회원 행과 함께 지정이 사라지고, 같은 소셜 계정으로 다시 가입한 회원은 테스터가 아니다")
        fun `탈퇴하면 지정도 사라진다`() {
            val tester = createAndSaveMember(memberId = "tester01", socialId = "same-social")
            admin().put(path(tester.id)).then().statusCode(200)

            withdraw(tester)
            val rejoined = createAndSaveMember(memberId = "tester01", socialId = "same-social")

            assertThat(memberJpaRepository.existsById(tester.id)).isFalse()
            assertThat(isTester(rejoined.id)).isFalse()
            assertThat(memberJpaRepository.findById(rejoined.id).orElseThrow().toDomain().isTester).isFalse()
        }
    }

    private fun anonymous(): RequestSpecification = RestAssured.given().redirects().follow(false)

    private fun admin(): RequestSpecification = anonymous().sessionId(sessionId)

    private fun path(memberPk: Long): String = "$MEMBERS/$memberPk/tester"

    private fun isTester(memberPk: Long): Boolean =
        jdbcTemplate.queryForObject("SELECT is_tester FROM member WHERE id = ?", Boolean::class.java, memberPk)!!

    private fun assertJsonBytes(response: Response, expected: String) {
        assertThat(response.statusCode).`as`(response.asString()).isEqualTo(200)
        assertThat(response.header("Content-Type")).isEqualTo(MediaType.APPLICATION_JSON_VALUE)
        assertThat(String(response.asByteArray(), Charsets.UTF_8)).isEqualTo(expected)
    }

    private companion object {
        const val MEMBERS = "/admin/api/v1/members"
        const val ASSIGNED_BODY =
            """{"message":"테스터로 지정했습니다","data":{"memberId":"tester01","nickname":"테스터","isTester":true}}"""
        const val RELEASED_BODY =
            """{"message":"테스터 지정을 해제했습니다","data":{"memberId":"tester01","nickname":"테스터","isTester":false}}"""
    }
}
