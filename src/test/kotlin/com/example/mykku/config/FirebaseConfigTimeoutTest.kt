package com.example.mykku.config

import com.google.firebase.FirebaseApp
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

@DisplayName("FCM 타임아웃 - FirebaseConfig가 기본 앱 옵션에 연결·읽기·쓰기 타임아웃 각 10초를 넣는다 (명세 D13)")
class FirebaseConfigTimeoutTest {

    @TempDir
    lateinit var tempDir: Path

    @BeforeEach
    fun noFirebaseAppBefore() {
        assertThat(FirebaseApp.getApps()).`as`(LEAK_GUIDE).isEmpty()
    }

    @AfterEach
    fun deleteFirebaseApps() {
        FakeFirebaseCredentials.deleteAllApps()
        assertThat(FirebaseApp.getApps()).`as`(LEAK_GUIDE).isEmpty()
    }

    @Test
    fun `서비스 계정 키로 초기화한 기본 앱은 연결·읽기·쓰기 타임아웃이 각 10초다 - 가짜 키라 네트워크 호출 없음`() {
        val keyPath = FakeFirebaseCredentials.writeServiceAccountKey(tempDir)

        FirebaseConfig(keyPath.toString()).initialize()

        val options = FirebaseApp.getInstance().options
        assertThat(options.connectTimeout).isEqualTo(TEN_SECONDS_IN_MILLIS)
        assertThat(options.readTimeout).isEqualTo(TEN_SECONDS_IN_MILLIS)
        assertThat(options.writeTimeout).isEqualTo(TEN_SECONDS_IN_MILLIS)
    }

    private companion object {
        const val TEN_SECONDS_IN_MILLIS = 10_000
        const val LEAK_GUIDE = "FirebaseApp은 JVM 전역이다. 남으면 같은 fork에서 뒤에 뜨는 컨텍스트의 배선이 달라진다"
    }
}
