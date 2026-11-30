package com.example.mykku.email.limit

import org.slf4j.LoggerFactory

object LimitDecisionLog {

    private val log = LoggerFactory.getLogger(LimitDecisionLog::class.java)

    private const val ENFORCED = "강제(응답은 그대로 두고 발송·발급을 건너뛰거나 코드를 폐기)"

    private const val OBSERVED = "관측(막지 않고 지금처럼 진행)"

    fun reached(limit: String, target: String, enforced: Boolean) {
        log.warn("이메일 인증 한도에 걸렸습니다: limit={}, target={}, action={}", limit, target, actionOf(enforced))
    }

    private fun actionOf(enforced: Boolean): String = if (enforced) ENFORCED else OBSERVED
}
