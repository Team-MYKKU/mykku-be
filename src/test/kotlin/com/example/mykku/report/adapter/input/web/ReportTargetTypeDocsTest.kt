package com.example.mykku.report.adapter.input.web

import com.example.mykku.report.domain.vo.ReportTargetType
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("신고 대상 종류 문서 설명 맵")
class ReportTargetTypeDocsTest {

    @Test
    @DisplayName("설명 맵의 키는 ReportTargetType 상수 전체와 같다 (상수를 더하거나 지우면 문서 설명도 함께 고쳐야 실패가 풀린다)")
    fun `설명 맵의 키는 ReportTargetType entries와 같다`() {
        assertThat(ReportTargetTypeDocs.BY_TYPE.keys).containsExactlyInAnyOrderElementsOf(ReportTargetType.entries)
    }
}
