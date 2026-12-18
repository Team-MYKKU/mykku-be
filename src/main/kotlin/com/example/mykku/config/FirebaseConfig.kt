package com.example.mykku.config

import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import java.io.FileInputStream
import java.io.InputStream

@Configuration
@Profile("!test & !local")
class FirebaseConfig(
    @Value("\${firebase.service-account-key-path}")
    private val serviceAccountKeyPath: String
) {

    private val log = LoggerFactory.getLogger(FirebaseConfig::class.java)

    @PostConstruct
    fun initialize() {
        if (FirebaseApp.getApps().isNotEmpty()) {
            return
        }
        if (serviceAccountKeyPath.isBlank()) {
            log.warn(SKIPPED_FOR_BLANK_KEY_PATH)
            return
        }

        val inputStream = openServiceAccountKey()

        inputStream.use { serviceAccount -> FirebaseApp.initializeApp(options(serviceAccount)) }
    }

    private fun openServiceAccountKey(): InputStream =
        if (serviceAccountKeyPath.startsWith("classpath:")) {
            val path = serviceAccountKeyPath.removePrefix("classpath:")
            this::class.java.classLoader.getResourceAsStream(path)
                ?: throw IllegalStateException("Firebase service account key not found: $serviceAccountKeyPath")
        } else {
            FileInputStream(serviceAccountKeyPath)
        }

    private fun options(serviceAccount: InputStream): FirebaseOptions =
        FirebaseOptions.builder()
            .setCredentials(GoogleCredentials.fromStream(serviceAccount))
            .setConnectTimeout(FCM_TIMEOUT_MILLIS)
            .setReadTimeout(FCM_TIMEOUT_MILLIS)
            .setWriteTimeout(FCM_TIMEOUT_MILLIS)
            .build()

    private companion object {
        const val FCM_TIMEOUT_MILLIS = 10_000
        const val SKIPPED_FOR_BLANK_KEY_PATH =
            "firebase.service-account-key-path가 비어 있어 FCM 초기화를 건너뜁니다. FCM 푸시는 발송되지 않습니다"
    }
}
