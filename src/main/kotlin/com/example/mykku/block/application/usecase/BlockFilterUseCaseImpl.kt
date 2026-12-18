package com.example.mykku.block.application.usecase

import com.example.mykku.block.application.port.input.BlockFilterUseCase
import com.example.mykku.block.application.port.output.KeywordBlockRepository
import com.example.mykku.block.application.port.output.MemberBlockRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class BlockFilterUseCaseImpl(
    private val memberBlockRepository: MemberBlockRepository,
    private val keywordBlockRepository: KeywordBlockRepository
) : BlockFilterUseCase {

    private fun getBlockedMemberIds(memberPk: Long): Set<Long> {
        return memberBlockRepository.findBlockedIdsByBlockerId(memberPk).toSet()
    }

    private fun getBlockerMemberIds(memberPk: Long): Set<Long> {
        return memberBlockRepository.findBlockerIdsByBlockedId(memberPk).toSet()
    }

    private fun getAllBlockRelatedMemberIds(memberPk: Long): Set<Long> {
        val blockedByMe = getBlockedMemberIds(memberPk)
        val blockedMe = getBlockerMemberIds(memberPk)
        return blockedByMe + blockedMe
    }

    override fun getHiddenMemberIds(viewerPk: Long?): Set<Long> {
        return viewerPk?.let { getAllBlockRelatedMemberIds(it) } ?: emptySet()
    }

    private fun getBlockedKeywords(memberPk: Long): List<String> {
        return keywordBlockRepository.findKeywordsByMemberId(memberPk)
    }

    override fun <T> filterContent(
        items: List<T>,
        memberPk: Long?,
        memberPkExtractor: (T) -> Long?,
        contentExtractors: List<(T) -> String?>
    ): List<T> {
        if (memberPk == null || items.isEmpty()) return items

        val hiddenMemberPks = getAllBlockRelatedMemberIds(memberPk)
        return filterContent(items, memberPk, hiddenMemberPks, memberPkExtractor, contentExtractors)
    }

    override fun <T> filterContent(
        items: List<T>,
        memberPk: Long?,
        hiddenMemberPks: Set<Long>,
        memberPkExtractor: (T) -> Long?,
        contentExtractors: List<(T) -> String?>
    ): List<T> {
        if (memberPk == null || items.isEmpty()) return items

        val blockedKeywords = getBlockedKeywords(memberPk)

        return items.filter { item ->
            val authorPk = memberPkExtractor(item)
            if (authorPk != null && authorPk in hiddenMemberPks) return@filter false

            !hasBlockedKeyword(item, contentExtractors, blockedKeywords)
        }
    }

    private fun <T> hasBlockedKeyword(
        item: T,
        contentExtractors: List<(T) -> String?>,
        keywords: List<String>
    ): Boolean =
        contentExtractors.any { extractor ->
            val content = extractor(item)?.lowercase() ?: return@any false
            keywords.any { keyword -> content.contains(keyword) }
        }
}
