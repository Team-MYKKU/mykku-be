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

    private fun getBlockedMemberIds(memberId: Long): Set<Long> {
        return memberBlockRepository.findBlockedIdsByBlockerId(memberId).toSet()
    }

    private fun getBlockerMemberIds(memberId: Long): Set<Long> {
        return memberBlockRepository.findBlockerIdsByBlockedId(memberId).toSet()
    }

    private fun getAllBlockRelatedMemberIds(memberId: Long): Set<Long> {
        val blockedByMe = getBlockedMemberIds(memberId)
        val blockedMe = getBlockerMemberIds(memberId)
        return blockedByMe + blockedMe
    }

    override fun getHiddenMemberIds(viewerId: Long?): Set<Long> {
        return viewerId?.let { getAllBlockRelatedMemberIds(it) } ?: emptySet()
    }

    private fun getBlockedKeywords(memberId: Long): List<String> {
        return keywordBlockRepository.findKeywordsByMemberId(memberId)
    }

    override fun <T> filterContent(
        items: List<T>,
        memberId: Long?,
        memberIdExtractor: (T) -> Long?,
        contentExtractors: List<(T) -> String?>
    ): List<T> {
        if (memberId == null || items.isEmpty()) return items

        val hiddenMemberIds = getAllBlockRelatedMemberIds(memberId)
        return filterContent(items, memberId, hiddenMemberIds, memberIdExtractor, contentExtractors)
    }

    override fun <T> filterContent(
        items: List<T>,
        memberId: Long?,
        hiddenMemberIds: Set<Long>,
        memberIdExtractor: (T) -> Long?,
        contentExtractors: List<(T) -> String?>
    ): List<T> {
        if (memberId == null || items.isEmpty()) return items

        val blockedKeywords = getBlockedKeywords(memberId)

        return items.filter { item ->
            val authorId = memberIdExtractor(item)
            if (authorId != null && authorId in hiddenMemberIds) return@filter false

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
