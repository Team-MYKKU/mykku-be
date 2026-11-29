package com.example.mykku.event.domain.vo

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

@DisplayName("EntrySummary 응모 상태 규칙 테스트")
class EntrySummaryTest {

    @ParameterizedTest(name = "{displayName} [{0}, 응모함 {1} → 응모 가능 {2}]")
    @CsvSource(
        "BEFORE, false, false",
        "BEFORE, true, false",
        "IN_PROGRESS, false, true",
        "IN_PROGRESS, true, false",
        "ENDED, false, false",
        "ENDED, true, false"
    )
    @DisplayName("응모 가능은 진행 중이고 아직 응모하지 않았을 때만이고, 응모함은 입력 그대로다")
    fun `진행 상태와 응모 여부`(phase: EventPhase, hasEntered: Boolean, isEnterable: Boolean) {
        val summary = EntrySummary.of(hasEntered, phase)

        assertThat(summary).isEqualTo(EntrySummary(hasEntered = hasEntered, isEnterable = isEnterable))
    }
}
