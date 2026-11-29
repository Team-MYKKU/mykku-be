package com.example.mykku.email.signup

import com.example.mykku.common.observation.AuthObservationTasks
import com.example.mykku.common.web.CurrentRequestHeaders
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Component
class SignupMarkerCheckListener(
    private val tasks: AuthObservationTasks,
    private val marker: SignupVerificationMarker
) {

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun onSignupCommitted(event: EmailSignupCommitted) {
        val userAgent = CurrentRequestHeaders.userAgent()
        tasks.submit(TASK) { marker.check(event.email, event.signedUpAt, userAgent) }
    }

    private companion object {
        const val TASK = "signup-marker-check"
    }
}
