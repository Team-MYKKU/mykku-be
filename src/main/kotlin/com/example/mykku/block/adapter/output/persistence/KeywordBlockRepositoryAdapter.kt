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
        val memberEntity = memberJpaRepository.findById(keywordBlock.memberPk)
            .orElseThrow { IllegalArgumentException("Member not found: ${keywordBlock.memberPk}") }

        val entity = KeywordBlockJpaEntity.fromDomain(keywordBlock, memberEntity)
        return keywordBlockJpaRepository.save(entity).toDomain()
    }

    override fun existsByMemberIdAndKeyword(memberPk: Long, keyword: String): Boolean {
        return keywordBlockJpaRepository.existsByMemberIdAndKeyword(memberPk, keyword)
    }

    override fun findAllByMemberId(memberPk: Long, pageable: Pageable): Page<KeywordBlock> {
        return keywordBlockJpaRepository.findAllByMemberId(memberPk, pageable)
            .map { it.toDomain() }
    }

    override fun findKeywordsByMemberId(memberPk: Long): List<String> {
        return keywordBlockJpaRepository.findKeywordsByMemberId(memberPk)
    }

    override fun countByMemberId(memberPk: Long): Long {
        return keywordBlockJpaRepository.countByMemberId(memberPk)
    }

    override fun deleteByMemberIdAndKeyword(memberPk: Long, keyword: String) {
        keywordBlockJpaRepository.deleteByMemberIdAndKeyword(memberPk, keyword)
    }
}
