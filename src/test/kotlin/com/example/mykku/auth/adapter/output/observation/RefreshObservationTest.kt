package com.example.mykku.auth.adapter.output.observation

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import java.time.Duration

@DisplayName("갱신 관측 판단 - Lua 결과를 읽어 재사용·회전 뒤 경과·로그아웃·다른 세션의 자격 증명 변경·최대 수명을 가른다 (SEC-09 ③)")
class RefreshObservationTest {

    @Test
    fun `Lua 결과의 빈 문자열은 값 없음으로 읽고 숫자는 그대로 읽는다`() {
        val observed = RefreshObservation.of(listOf(1L, FAMILY, "100", "hash-1", "", "", "", "", 7L, "150"))

        assertThat(observed).isEqualTo(
            RefreshObservation(true, false, FAMILY, 100L, "hash-1", null, null, null, null, 7L, 150L)
        )
        assertThat(RefreshObservation.of(listOf(0L, FAMILY, "", "", "", "", "", "", 1L, "")).rotatedAt).isNull()
    }

    @Test
    fun `기록된 패밀리의 현재 리프레시 해시와 다른 토큰만 회전된 토큰 재사용이다`() {
        val observed = observed(currentRefresh = "hash-2")

        assertThat(observed.rotatedAway("hash-1")).isTrue()
        assertThat(observed.rotatedAway("hash-2")).isFalse()
        assertThat(observed.copy(tracked = false).rotatedAway("hash-1")).isFalse()
    }

    @Test
    fun `자격 증명 변경 전에 시작한 다른 패밀리만 변경 뒤 갱신으로 본다`() {
        val before = observed(startedAt = 100L).copy(changedAt = 200L, change = "PASSWORD_RESET")

        assertThat(before.startedBeforeOtherCredentialChange()).isTrue()
        assertThat(before.copy(changedFamily = FAMILY).startedBeforeOtherCredentialChange()).isFalse()
        assertThat(before.copy(startedAt = 300L).startedBeforeOtherCredentialChange()).isFalse()
        assertThat(before.copy(changedAt = null).startedBeforeOtherCredentialChange()).isFalse()
    }

    @Test
    fun `시작 시각부터 가정 최대 수명을 넘긴 패밀리만 최대 수명 초과이고 나이는 초로 센다`() {
        val observed = observed(startedAt = 0L)
        val maxAge = Duration.ofDays(30)

        assertThat(observed.olderThan(maxAge.toMillis() + 1, maxAge)).isTrue()
        assertThat(observed.olderThan(maxAge.toMillis(), maxAge)).isFalse()
        assertThat(observed.ageSeconds(5_999L)).isEqualTo(5L)
        assertThat(observed.copy(startedAt = null).olderThan(Long.MAX_VALUE, maxAge)).isFalse()
    }

    @Test
    fun `회전 뒤 경과 시간은 패밀리의 마지막 회전 시각부터 밀리초로 세고 회전 기록이 없으면 모른다`() {
        val observed = observed(startedAt = 0L).copy(rotatedAt = 1_000L)

        assertThat(observed.sinceRotationMillis(1_250L)).isEqualTo(250L)
        assertThat(observed.copy(rotatedAt = null).sinceRotationMillis(1_250L)).isNull()
    }

    private fun observed(startedAt: Long? = 0L, currentRefresh: String? = "hash-0"): RefreshObservation =
        RefreshObservation(true, false, FAMILY, startedAt, currentRefresh, null, null, null, null, 1L, null)

    private companion object {
        const val FAMILY = "family-1"
    }
}
