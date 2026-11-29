package com.example.mykku.config

import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.tool.EmailSender
import org.springframework.mail.MailSendException
import java.time.Duration
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

class RecordingEmailSender : EmailSender {

    private val codes = CopyOnWriteArrayList<SentCode>()

    private val temporaryPasswords = CopyOnWriteArrayList<SentTemporaryPassword>()

    private val pendingFailureDelay = AtomicReference<Duration?>(null)

    val sentCodes: List<SentCode>
        get() = codes.toList()

    val sentTemporaryPasswords: List<SentTemporaryPassword>
        get() = temporaryPasswords.toList()

    val failurePending: Boolean
        get() = pendingFailureDelay.get() != null

    fun failNext() {
        failNextAfter(Duration.ZERO)
    }

    fun failNextAfter(delay: Duration) {
        pendingFailureDelay.set(delay)
    }

    fun reset() {
        codes.clear()
        temporaryPasswords.clear()
        pendingFailureDelay.set(null)
    }

    override fun sendVerificationCode(to: String, code: String, purpose: VerificationPurpose) {
        failIfRequested()
        codes.add(SentCode(to, code, purpose))
    }

    override fun sendTemporaryPassword(to: String, temporaryPassword: String) {
        failIfRequested()
        temporaryPasswords.add(SentTemporaryPassword(to, temporaryPassword))
    }

    private fun failIfRequested() {
        val delay = pendingFailureDelay.getAndSet(null) ?: return
        Thread.sleep(delay.toMillis())
        throw MailSendException(INJECTED_FAILURE)
    }

    data class SentCode(val to: String, val code: String, val purpose: VerificationPurpose)

    data class SentTemporaryPassword(val to: String, val temporaryPassword: String)

    companion object {
        const val INJECTED_FAILURE = "RecordingEmailSender가 요청대로 이번 발송을 실패시켰습니다"
    }
}
