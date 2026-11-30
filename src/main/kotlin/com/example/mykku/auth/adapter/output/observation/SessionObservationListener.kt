package com.example.mykku.auth.adapter.output.observation

import com.example.mykku.common.observation.AuthObservationTasks
import com.example.mykku.common.web.CurrentRequestHeaders
import org.springframework.stereotype.Component
import org.springframework.transaction.event.TransactionPhase
import org.springframework.transaction.event.TransactionalEventListener

@Component
class SessionObservationListener(
    private val tasks: AuthObservationTasks,
    private val recorder: SessionObservationRecorder
) {

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    fun onSessionObserved(event: SessionObservationEvent) {
        val userAgent = CurrentRequestHeaders.userAgent()
        tasks.submit(TASK) { recorder.record(event, userAgent) }
    }

    private companion object {
        const val TASK = "session-observation"
    }
}
