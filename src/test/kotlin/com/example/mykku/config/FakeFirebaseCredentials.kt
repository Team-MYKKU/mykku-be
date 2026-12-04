package com.example.mykku.config

import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.security.KeyPairGenerator
import java.util.Base64

object FakeFirebaseCredentials {

    private const val PROJECT_ID = "p15-wiring-test"
    private const val PEM_LABEL = "PRIVATE KEY"
    private const val UNREACHABLE_TOKEN_URI = "http://127.0.0.1:9/token"

    fun writeServiceAccountKey(directory: Path): Path =
        Files.writeString(directory.resolve("service-account.json"), serviceAccountJson(), UTF_8)

    fun initializeDefaultApp(directory: Path): FirebaseApp =
        Files.newInputStream(writeServiceAccountKey(directory)).use { stream ->
            val credentials = GoogleCredentials.fromStream(stream)
            FirebaseApp.initializeApp(FirebaseOptions.builder().setCredentials(credentials).build())
        }

    fun deleteAllApps() {
        FirebaseApp.getApps().forEach(FirebaseApp::delete)
    }

    private fun serviceAccountJson(): String = mapOf(
        "type" to "service_account",
        "project_id" to PROJECT_ID,
        "private_key_id" to "p15-wiring-test-key-id",
        "private_key" to privateKeyPem(),
        "client_email" to "wiring-test@$PROJECT_ID.iam.gserviceaccount.com",
        "client_id" to "100000000000000000000",
        "token_uri" to UNREACHABLE_TOKEN_URI
    ).entries.joinToString(",", "{", "}") { (key, value) -> "\"$key\":\"${value.replace("\n", "\\n")}\"" }

    private fun privateKeyPem(): String {
        val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val body = Base64.getMimeEncoder(64, "\n".toByteArray(UTF_8)).encodeToString(keyPair.private.encoded)
        return "-----BEGIN $PEM_LABEL-----\n$body\n-----END $PEM_LABEL-----\n"
    }
}
