package com.example.mykku.common.domain.vo

enum class ViewerScope(val visibilities: Set<ContentVisibility>) {
    GENERAL(setOf(ContentVisibility.PUBLIC)),
    TESTER(setOf(ContentVisibility.PUBLIC, ContentVisibility.TESTER_ONLY)),
    ADMIN(ContentVisibility.entries.toSet());

    fun canSee(visibility: ContentVisibility): Boolean = visibility in visibilities

    fun visibilitiesWithin(limit: ContentVisibility): Set<ContentVisibility> =
        visibilities.filterTo(HashSet()) { it.ordinal <= limit.ordinal }

    fun requireViewer(): ViewerScope {
        check(this != ADMIN) { "앱 조회 포트에는 어드민 보는 범위를 넘길 수 없습니다" }
        return this
    }

    companion object {
        fun of(isTester: Boolean): ViewerScope = if (isTester) TESTER else GENERAL
    }
}
