package com.example.mykku.block.adapter.output.persistence

import com.example.mykku.block.adapter.output.persistence.entity.KeywordBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.KeywordBlockJpaRepository
import com.example.mykku.block.application.port.output.KeywordBlockRepository
import com.example.mykku.block.domain.entity.KeywordBlock
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository

@Repository
class KeywordBlockRepositoryAdapter(
    private val keywordBlockJpaRepository: KeywordBlockJpaRepository,
    private val memberJpaRepository: MemberJpaRepository
) : KeywordBlockRepository {

    override fun save(keywordBlock: KeywordBlock): KeywordBlock {
        val memberEntity = memberJpaRepository.findById(keywordBlock.memberId)
            .orElseThrow { IllegalArgumentException("Member not found: ${keywordBlock.memberId}") }

        val entity = KeywordBlockJpaEntity.fromDomain(keywordBlock, memberEntity)
        return keywordBlockJpaRepository.save(entity).toDomain()
    }

    override fun existsByMemberIdAndKeyword(memberId: Long, keyword: String): Boolean {
        return keywordBlockJpaRepository.existsByMemberIdAndKeyword(memberId, keyword)
    }

    override fun findAllByMemberId(memberId: Long, pageable: Pageable): Page<KeywordBlock> {
        return keywordBlockJpaRepository.findAllByMemberId(memberId, pageable)
            .map { it.toDomain() }
    }

    override fun findKeywordsByMemberId(memberId: Long): List<String> {
        return keywordBlockJpaRepository.findKeywordsByMemberId(memberId)
    }

    override fun countByMemberId(memberId: Long): Long {
        return keywordBlockJpaRepository.countByMemberId(memberId)
    }

    override fun deleteByMemberIdAndKeyword(memberId: Long, keyword: String) {
        keywordBlockJpaRepository.deleteByMemberIdAndKeyword(memberId, keyword)
    }
}
