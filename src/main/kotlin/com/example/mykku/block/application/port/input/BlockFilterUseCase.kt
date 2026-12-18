package com.example.mykku.block.application.port.input

interface BlockFilterUseCase {
    fun getHiddenMemberIds(viewerPk: Long?): Set<Long>

    fun <T> filterContent(
        items: List<T>,
        memberPk: Long?,
        memberPkExtractor: (T) -> Long?,
        contentExtractors: List<(T) -> String?>
    ): List<T>

    fun <T> filterContent(
        items: List<T>,
        memberPk: Long?,
        hiddenMemberPks: Set<Long>,
        memberPkExtractor: (T) -> Long?,
        contentExtractors: List<(T) -> String?>
    ): List<T>
}
