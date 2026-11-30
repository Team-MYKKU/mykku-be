package com.example.mykku.config

import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.tool.EmailSender
import org.springframework.mail.MailSendException
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class RecordingEmailSender : EmailSender {

    private val codes = CopyOnWriteArrayList<SentCode>()

    private val temporaryPasswords = CopyOnWriteArrayList<SentTemporaryPassword>()

    private val pendingFailureDelay = AtomicReference<Duration?>(null)

    private val pendingSendDelay = AtomicReference<Duration?>(null)

    private val delayedSends = AtomicInteger(0)

    private val pendingDuringSend = AtomicReference<(() -> Unit)?>(null)

    val sentCodes: List<SentCode>
        get() = codes.toList()

    val sentTemporaryPasswords: List<SentTemporaryPassword>
        get() = temporaryPasswords.toList()

    val failurePending: Boolean
        get() = pendingFailureDelay.get() != null

    val delayedSendInProgress: Boolean
        get() = delayedSends.get() > 0

    fun failNext() {
        failNextAfter(Duration.ZERO)
    }

    fun failNextAfter(delay: Duration) {
        pendingFailureDelay.set(delay)
    }

    fun delayNext(delay: Duration) {
        pendingSendDelay.set(delay)
    }

    fun duringNextSend(action: () -> Unit) {
        pendingDuringSend.set(action)
    }

    fun reset() {
        codes.clear()
        temporaryPasswords.clear()
        pendingFailureDelay.set(null)
        pendingSendDelay.set(null)
        pendingDuringSend.set(null)
    }

    override fun sendVerificationCode(to: String, code: String, purpose: VerificationPurpose) {
        failIfRequested()
        delayIfRequested()
        runDuringSendIfRequested()
        codes.add(SentCode(to, code, purpose))
    }

    override fun sendTemporaryPassword(to: String, temporaryPassword: String) {
        failIfRequested()
        delayIfRequested()
        runDuringSendIfRequested()
        temporaryPasswords.add(SentTemporaryPassword(to, temporaryPassword))
    }

    private fun failIfRequested() {
        val delay = pendingFailureDelay.getAndSet(null) ?: return
        Thread.sleep(delay.toMillis())
        throw MailSendException(INJECTED_FAILURE)
    }

    private fun delayIfRequested() {
        val delay = pendingSendDelay.getAndSet(null) ?: return
        delayedSends.incrementAndGet()
        try {
            Thread.sleep(delay.toMillis())
        } finally {
            delayedSends.decrementAndGet()
        }
    }

    private fun runDuringSendIfRequested() {
        pendingDuringSend.getAndSet(null)?.invoke()
    }

    data class SentCode(val to: String, val code: String, val purpose: VerificationPurpose)

    data class SentTemporaryPassword(val to: String, val temporaryPassword: String)

    companion object {
        const val INJECTED_FAILURE = "RecordingEmailSender가 요청대로 이번 발송을 실패시켰습니다"
    }
}
