package com.example.mykku.email.adapter.input.web

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.mock.web.MockHttpServletRequest
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor
import org.springframework.transaction.support.TransactionSynchronizationManager
import org.springframework.web.context.request.ServletWebRequest

@DisplayName("임시 비밀번호 - OSIV로 EntityManager를 묶은 스레드에서도 보낸 뒤 저장한다 (BUG-08, OSIV 빈이 필요해 osivOffTest에서 뺀다)")
class TemporaryPasswordOsivBoundSaveTest : TemporaryPasswordSaveTestSupport() {

    @Autowired
    private lateinit var openEntityManagerInViewInterceptor: OpenEntityManagerInViewInterceptor

    @Test
    fun `OSIV로 EntityManager를 묶은 스레드에서도 발송 뒤 저장이 실제로 UPDATE되어 메일로 보낸 값과 맞고 role이 그대로다`() {
        val (member, role) = saveMemberWithRole()

        val bound = withOpenEntityManagerInView { emailAuthService.sendTemporaryPassword(email) }

        assertThat(bound).isTrue()
        assertStoredPasswordIsMailed(member)
        assertThat(roleIdOf(member)).isEqualTo(role.id)
    }

    private fun withOpenEntityManagerInView(call: () -> Unit): Boolean {
        val request = ServletWebRequest(MockHttpServletRequest())
        openEntityManagerInViewInterceptor.preHandle(request)
        try {
            val bound = TransactionSynchronizationManager.hasResource(entityManagerFactory)
            call()
            return bound
        } finally {
            openEntityManagerInViewInterceptor.afterCompletion(request, null)
        }
    }
}
