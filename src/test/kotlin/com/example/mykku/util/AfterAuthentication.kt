package com.example.mykku.util

import com.example.mykku.auth.adapter.input.web.MemberArgumentResolver
import com.example.mykku.auth.application.port.input.AuthenticateMemberUseCase
import com.example.mykku.member.domain.entity.Member
import org.springframework.test.util.ReflectionTestUtils
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class AfterAuthentication(private val resolver: MemberArgumentResolver) {

    fun <T> once(hook: (Member) -> Unit, request: () -> T): T {
        val original = ReflectionTestUtils.getField(resolver, FIELD) as AuthenticateMemberUseCase
        ReflectionTestUtils.setField(resolver, FIELD, OneShot(original, hook))
        try {
            return request()
        } finally {
            ReflectionTestUtils.setField(resolver, FIELD, original)
        }
    }

    private class OneShot(
        private val original: AuthenticateMemberUseCase,
        private val hook: (Member) -> Unit
    ) : AuthenticateMemberUseCase {

        private val fired = AtomicBoolean()

        override fun authenticate(accessToken: String): Member? {
            val member = original.authenticate(accessToken) ?: return null
            if (fired.compareAndSet(false, true)) hook(member)
            return member
        }
    }

    companion object {
        private const val FIELD = "authenticateMemberUseCase"
        private const val TIMEOUT_SECONDS = 30L

        fun <T> onAnotherThread(work: () -> T): T =
            CompletableFuture.supplyAsync(work).get(TIMEOUT_SECONDS, TimeUnit.SECONDS)
    }
}
