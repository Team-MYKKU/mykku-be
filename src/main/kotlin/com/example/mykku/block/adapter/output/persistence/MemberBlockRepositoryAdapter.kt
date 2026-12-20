package com.example.mykku.block.adapter.output.persistence

import com.example.mykku.block.adapter.output.persistence.entity.MemberBlockJpaEntity
import com.example.mykku.block.adapter.output.persistence.repository.MemberBlockJpaRepository
import com.example.mykku.block.application.port.output.MemberBlockRepository
import com.example.mykku.block.domain.entity.MemberBlock
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Repository

@Repository
class MemberBlockRepositoryAdapter(
    private val memberBlockJpaRepository: MemberBlockJpaRepository,
    private val memberJpaRepository: MemberJpaRepository
) : MemberBlockRepository {

    override fun save(memberBlock: MemberBlock): MemberBlock {
        val blockerEntity = memberJpaRepository.findById(memberBlock.blockerPk)
            .orElseThrow { IllegalArgumentException("Blocker not found: ${memberBlock.blockerPk}") }

        val blockedEntity = memberJpaRepository.findById(memberBlock.blockedPk)
            .orElseThrow { IllegalArgumentException("Blocked member not found: ${memberBlock.blockedPk}") }

        val entity = MemberBlockJpaEntity.fromDomain(memberBlock, blockerEntity, blockedEntity)
        return memberBlockJpaRepository.save(entity).toDomain()
    }

    override fun existsByBlockerIdAndBlockedId(blockerPk: Long, blockedPk: Long): Boolean {
        return memberBlockJpaRepository.existsByBlockerIdAndBlockedId(blockerPk, blockedPk)
    }

    override fun findAllByBlockerId(blockerPk: Long, pageable: Pageable): Page<MemberBlock> {
        return memberBlockJpaRepository.findAllByBlockerId(blockerPk, pageable)
            .map { it.toDomain() }
    }

    override fun findBlockedIdsByBlockerId(blockerPk: Long): List<Long> {
        return memberBlockJpaRepository.findBlockedIdsByBlockerId(blockerPk)
    }

    override fun findBlockerIdsByBlockedId(blockedPk: Long): List<Long> {
        return memberBlockJpaRepository.findBlockerIdsByBlockedId(blockedPk)
    }

    override fun deleteByBlockerIdAndBlockedId(blockerPk: Long, blockedPk: Long) {
        memberBlockJpaRepository.deleteByBlockerIdAndBlockedId(blockerPk, blockedPk)
    }
}
