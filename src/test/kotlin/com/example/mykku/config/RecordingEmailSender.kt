package com.example.mykku.config

import com.example.mykku.email.domain.VerificationPurpose
import com.example.mykku.email.tool.EmailSender
import org.springframework.mail.MailSendException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

class RecordingEmailSender : EmailSender {

    private val codes = CopyOnWriteArrayList<SentCode>()

    private val temporaryPasswords = CopyOnWriteArrayList<SentTemporaryPassword>()

    private val failNext = AtomicBoolean(false)

    val sentCodes: List<SentCode>
        get() = codes.toList()

    val sentTemporaryPasswords: List<SentTemporaryPassword>
        get() = temporaryPasswords.toList()

    val failurePending: Boolean
        get() = failNext.get()

    fun failNext() {
        failNext.set(true)
    }

    fun reset() {
        codes.clear()
        temporaryPasswords.clear()
        failNext.set(false)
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
        if (failNext.compareAndSet(true, false)) {
            throw MailSendException(INJECTED_FAILURE)
        }
    }

    data class SentCode(val to: String, val code: String, val purpose: VerificationPurpose)

    data class SentTemporaryPassword(val to: String, val temporaryPassword: String)

    companion object {
        const val INJECTED_FAILURE = "RecordingEmailSender가 요청대로 이번 발송을 실패시켰습니다"
    }
}
