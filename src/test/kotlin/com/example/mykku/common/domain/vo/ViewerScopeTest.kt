package com.example.mykku.common.domain.vo

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource

@DisplayName("보는 범위(ViewerScope)와 공개 상태(ContentVisibility) 단위 테스트")
class ViewerScopeTest {

    @Test
    @DisplayName("공개 상태 상수는 PRIVATE·TESTER_ONLY·PUBLIC 순서다(숫자 입력이 상수 순서를 따르므로 순서를 바꾸지 않는다)")
    fun `공개 상태 상수 순서`() {
        assertThat(ContentVisibility.entries.map { it.name }).containsExactly("PRIVATE", "TESTER_ONLY", "PUBLIC")
    }

    @Test
    @DisplayName("일반은 공개만, 테스터는 공개와 테스터만, 어드민은 전부를 본다")
    fun `범위별 공개 상태 집합`() {
        assertThat(ViewerScope.GENERAL.visibilities).containsExactly(ContentVisibility.PUBLIC)
        assertThat(ViewerScope.TESTER.visibilities)
            .containsExactlyInAnyOrder(ContentVisibility.PUBLIC, ContentVisibility.TESTER_ONLY)
        assertThat(ViewerScope.ADMIN.visibilities).containsExactlyInAnyOrder(*ContentVisibility.entries.toTypedArray())
    }

    @ParameterizedTest(name = "{0}이 {1}을 보면 {2}")
    @CsvSource(
        "GENERAL, PRIVATE, false", "GENERAL, TESTER_ONLY, false", "GENERAL, PUBLIC, true",
        "TESTER, PRIVATE, false", "TESTER, TESTER_ONLY, true", "TESTER, PUBLIC, true",
        "ADMIN, PRIVATE, true", "ADMIN, TESTER_ONLY, true", "ADMIN, PUBLIC, true"
    )
    @DisplayName("canSee는 범위의 공개 상태 집합에 있는지다")
    fun `canSee 표`(scope: ViewerScope, visibility: ContentVisibility, expected: Boolean) {
        assertThat(scope.canSee(visibility)).isEqualTo(expected)
    }

    @ParameterizedTest(name = "{0} 범위 · 한도 {1} → {2}")
    @CsvSource(
        "GENERAL, PRIVATE, ''", "GENERAL, TESTER_ONLY, ''", "GENERAL, PUBLIC, PUBLIC",
        "TESTER, PRIVATE, ''", "TESTER, TESTER_ONLY, TESTER_ONLY", "TESTER, PUBLIC, PUBLIC TESTER_ONLY",
        "ADMIN, PRIVATE, PRIVATE", "ADMIN, TESTER_ONLY, PRIVATE TESTER_ONLY",
        "ADMIN, PUBLIC, PRIVATE TESTER_ONLY PUBLIC"
    )
    @DisplayName("visibilitiesWithin은 범위의 공개 상태 중 한도보다 더 공개되지 않은 것이다(선언 순서 PRIVATE < TESTER_ONLY < PUBLIC)")
    fun `visibilitiesWithin 표`(scope: ViewerScope, limit: ContentVisibility, expected: String) {
        val names = expected.split(" ").filter { it.isNotEmpty() }

        assertThat(scope.visibilitiesWithin(limit).map { it.name }).containsExactlyInAnyOrderElementsOf(names)
    }

    @Test
    @DisplayName("테스터 여부로 범위를 정한다(테스터면 TESTER, 아니면 GENERAL)")
    fun `of는 테스터 여부로 정한다`() {
        assertThat(ViewerScope.of(isTester = true)).isEqualTo(ViewerScope.TESTER)
        assertThat(ViewerScope.of(isTester = false)).isEqualTo(ViewerScope.GENERAL)
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(value = ViewerScope::class, names = ["GENERAL", "TESTER"])
    @DisplayName("앱 범위는 requireViewer를 지나 자기 자신을 돌려준다")
    fun `앱 범위는 그대로`(scope: ViewerScope) {
        assertThat(scope.requireViewer()).isEqualTo(scope)
    }

    @Test
    @DisplayName("어드민 범위로 requireViewer를 부르면 IllegalStateException이다(앱 전용 포트에 어드민 범위가 들어오면 막는다)")
    fun `어드민 범위는 앱 포트에서 거부`() {
        assertThrows<IllegalStateException> { ViewerScope.ADMIN.requireViewer() }
    }
}
