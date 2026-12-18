package com.example.mykku.block.application.port.output

import com.example.mykku.block.domain.entity.MemberBlock
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

interface MemberBlockRepository {
    fun save(memberBlock: MemberBlock): MemberBlock
    fun existsByBlockerIdAndBlockedId(blockerPk: Long, blockedPk: Long): Boolean
    fun findAllByBlockerId(blockerPk: Long, pageable: Pageable): Page<MemberBlock>
    fun findBlockedIdsByBlockerId(blockerPk: Long): List<Long>
    fun findBlockerIdsByBlockedId(blockedPk: Long): List<Long>
    fun deleteByBlockerIdAndBlockedId(blockerPk: Long, blockedPk: Long)
}
