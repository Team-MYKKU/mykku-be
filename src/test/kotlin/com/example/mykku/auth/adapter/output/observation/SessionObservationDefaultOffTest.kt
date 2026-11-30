package com.example.mykku.auth.adapter.output.observation

import com.example.mykku.auth.adapter.input.web.SessionApi
import com.example.mykku.common.observation.SessionObservationTestSupport
import com.example.mykku.email.adapter.input.web.EmailAuthApi
import com.example.mykku.email.domain.VerificationPurpose.PASSWORD_RESET
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.util.concurrent.CopyOnWriteArrayList

@DisplayName("세션 관측 기록 기본값(끔) - 이벤트·관측 작업·관측 키·한도용 Redis 호출이 없고 응답은 그대로 (SEC-09 ③)")
class SessionObservationDefaultOffTest : SessionObservationTestSupport() {

    override val observationEnabled: Boolean = SessionObservationProperties().enabled

    @Test
    fun `기본값에서는 로그인·갱신·로그아웃·비밀번호 변경이 이벤트도 관측 작업도 없고 한도용 Redis를 부르지 않는다`() {
        emailMember()
        val callers = CopyOnWriteArrayList<String>()

        val publishes = recordingPublishes { withLimitRedisCallers(callers) { loginRefreshLogoutChange() } }

        assertThat(publishes).isEmpty()
        assertThat(callers).isEmpty()
        assertThat(observationTasks.submitted).isZero()
        assertThat(observationKeys()).isEmpty()
    }

    @Test
    fun `기본값에서는 가입·재설정·임시 비밀번호도 세션 관측 키를 남기지 않고 가입은 가입 검증 표식 확인 작업 하나만 맡긴다`() {
        val publishes = recordingPublishes {
            emailSignup()
            EmailAuthApi.sendCode(email, PASSWORD_RESET).then().statusCode(200)
            val code = recordingEmailSender.sentCodes.single().code
            EmailAuthApi.resetPassword(email, code, NEW_PASSWORD).then().statusCode(200)
            EmailAuthApi.sendTemporaryPassword(email).then().statusCode(200)
            awaitObservationIdle()
        }

        assertThat(publishes).isEmpty()
        assertThat(observationTasks.submitted).isEqualTo(1)
        assertThat(observationKeys()).isEmpty()
    }

    private fun loginRefreshLogoutChange() {
        val issued = emailLogin()
        refreshed(issued.refresh)
        SessionApi.logout(issued.access, DEVICE_ID).then().statusCode(200)
        SessionApi.changePassword(issued.access, OLD_PASSWORD, NEW_PASSWORD).then().statusCode(200)
        awaitObservationIdle()
    }
}
