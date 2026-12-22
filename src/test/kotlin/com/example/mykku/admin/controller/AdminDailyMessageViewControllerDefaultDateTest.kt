package com.example.mykku.admin.controller

import com.example.mykku.admin.service.AdminDailyMessageService
import com.example.mykku.common.domain.vo.ContentVisibility
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.entry
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.springframework.ui.ExtendedModelMap
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@DisplayName("데일리 메시지 생성 화면 기본 날짜(defaultDate)")
class AdminDailyMessageViewControllerDefaultDateTest {

    @ParameterizedTest(name = "{0} (Clock 시간대 {1}) -> {2}")
    @CsvSource(
        "2026-12-05T23:30:00Z, UTC, 2026-12-06",
        "2026-12-05T15:00:00Z, UTC, 2026-12-06",
        "2026-12-05T14:59:59.999Z, UTC, 2026-12-05",
        "2026-12-05T23:30:00Z, America/Los_Angeles, 2026-12-06"
    )
    @DisplayName("createPage는 Clock 시각의 KST 날짜를 defaultDate로 넘기고 제목·뷰 이름은 그대로다 (BUG-07, 공개 상태 선택지 추가)")
    fun `createPage - defaultDate는 KST 오늘`(instant: String, zone: String, expected: LocalDate) {
        val service = mock<AdminDailyMessageService>()
        val clock = Clock.fixed(Instant.parse(instant), ZoneId.of(zone))
        val model = ExtendedModelMap()

        val view = AdminDailyMessageViewController(service, clock).createPage(model)

        assertThat(view).isEqualTo("admin/dailymessage/create")
        assertThat(model.asMap()).containsOnly(
            entry("title", "데일리 메시지 생성"),
            entry("defaultDate", expected),
            entry("visibilityOptions", ContentVisibility.entries)
        )
        verifyNoInteractions(service)
    }
}
