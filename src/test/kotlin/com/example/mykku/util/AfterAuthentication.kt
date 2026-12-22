package com.example.mykku.util

import com.example.mykku.auth.adapter.input.web.MemberArgumentResolver
import com.example.mykku.auth.application.port.input.AuthenticateMemberUseCase
import com.example.mykku.member.domain.entity.Member
import org.springframework.test.util.ReflectionTestUtils
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class AfterAuthentication(private val resolver: MemberArgumentResolver) {

    fun <T> once(memberPk: Long, hook: (Member) -> Unit, request: () -> T): T {
        val original = ReflectionTestUtils.getField(resolver, FIELD) as AuthenticateMemberUseCase
        val oneShot = OneShot(original, memberPk, hook)
        ReflectionTestUtils.setField(resolver, FIELD, oneShot)
        try {
            return request().also { oneShot.verify() }
        } finally {
            ReflectionTestUtils.setField(resolver, FIELD, original)
        }
    }

    private class OneShot(
        private val original: AuthenticateMemberUseCase,
        private val memberPk: Long,
        private val hook: (Member) -> Unit
    ) : AuthenticateMemberUseCase {

        private val fired = AtomicBoolean()

        @Volatile
        private var failure: Throwable? = null

        override fun authenticate(accessToken: String): Member? {
            val member = original.authenticate(accessToken) ?: return null
            if (member.id.value == memberPk && fired.compareAndSet(false, true)) {
                runCatching { hook(member) }.onFailure { failure = it }
            }
            return member
        }

        fun verify() {
            check(fired.get()) { "회원 $memberPk 의 인증 뒤 훅이 실행되지 않았습니다" }
            failure?.let { throw AssertionError("회원 $memberPk 의 인증 뒤 훅이 실패했습니다", it) }
        }
    }

    companion object {
        private const val FIELD = "authenticateMemberUseCase"
        private const val TIMEOUT_SECONDS = 30L

        fun <T> onAnotherThread(work: () -> T): T =
            CompletableFuture.supplyAsync(work).get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }
}
