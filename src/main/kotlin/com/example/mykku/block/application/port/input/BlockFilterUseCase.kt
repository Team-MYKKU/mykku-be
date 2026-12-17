package com.example.mykku.block.application.port.input

interface BlockFilterUseCase {
    fun getHiddenMemberIds(viewerId: Long?): Set<Long>

    fun <T> filterContent(
        items: List<T>,
        memberId: Long?,
        memberIdExtractor: (T) -> Long?,
        contentExtractors: List<(T) -> String?>
    ): List<T>

    fun <T> filterContent(
        items: List<T>,
        memberId: Long?,
        hiddenMemberIds: Set<Long>,
        memberIdExtractor: (T) -> Long?,
        contentExtractors: List<(T) -> String?>
    ): List<T>
}
