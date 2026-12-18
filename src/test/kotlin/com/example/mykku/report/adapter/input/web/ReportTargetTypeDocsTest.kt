package com.example.mykku.report.adapter.input.web

import com.example.mykku.report.domain.vo.ReportTargetType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("신고 대상 종류 문서 설명 맵")
class ReportTargetTypeDocsTest {

    @Test
    @DisplayName("설명 맵의 키는 ReportTargetType 상수 전체와 같다 (상수를 더하면 신고 문서 targetType 설명 문구를 이 맵에 더해야 통과한다)")
    fun `설명 맵의 키는 ReportTargetType entries와 같다`() {
        assertThat(ReportTargetTypeDocs.BY_TYPE.keys).containsExactlyInAnyOrderElementsOf(ReportTargetType.entries)
    }
}
