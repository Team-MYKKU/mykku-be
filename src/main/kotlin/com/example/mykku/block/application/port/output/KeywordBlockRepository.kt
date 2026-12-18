package com.example.mykku.block.application.port.output

import com.example.mykku.block.domain.entity.KeywordBlock
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

interface KeywordBlockRepository {
    fun save(keywordBlock: KeywordBlock): KeywordBlock
    fun existsByMemberIdAndKeyword(memberPk: Long, keyword: String): Boolean
    fun findAllByMemberId(memberPk: Long, pageable: Pageable): Page<KeywordBlock>
    fun findKeywordsByMemberId(memberPk: Long): List<String>
    fun countByMemberId(memberPk: Long): Long
    fun deleteByMemberIdAndKeyword(memberPk: Long, keyword: String)
}
