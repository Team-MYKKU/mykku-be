package com.example.mykku.dailymessage.adapter.output.persistence

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.domain.entity.DailyMessageComment
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import com.example.mykku.member.adapter.output.persistence.repository.MemberJpaRepository
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component

@Component
class DailyMessageCommentRepositoryAdapter(
    private val dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository,
    private val dailyMessageJpaRepository: DailyMessageJpaRepository,
    private val memberJpaRepository: MemberJpaRepository
) : DailyMessageCommentRepository {

    override fun save(comment: DailyMessageComment): DailyMessageComment {
        if (comment.id.value == 0L) return insert(comment)
        return update(comment)
    }

    private fun insert(comment: DailyMessageComment): DailyMessageComment {
        val memberPk = checkNotNull(comment.memberPk) { "작성자 없는 덕담 댓글은 새로 저장할 수 없습니다" }
        val jpaEntity = DailyMessageCommentJpaEntity.fromDomain(
            comment = comment,
            dailyMessageJpaEntity = dailyMessageJpaRepository.getReferenceById(comment.dailyMessageId.value),
            memberEntity = memberJpaRepository.getReferenceById(memberPk),
            parentCommentEntity = comment.parentCommentId?.let {
                dailyMessageCommentJpaRepository.getReferenceById(it.value)
            }
        )
        return dailyMessageCommentJpaRepository.save(jpaEntity).toDomain()
    }

    private fun update(comment: DailyMessageComment): DailyMessageComment {
        val jpaEntity = dailyMessageCommentJpaRepository.findByIdOrNull(comment.id.value)
            ?: throw IllegalStateException("수정할 덕담 댓글 행이 없습니다: ${comment.id.value}")
        jpaEntity.updateFromDomain(comment)
        return dailyMessageCommentJpaRepository.save(jpaEntity).toDomain()
    }

    override fun findById(id: DailyMessageCommentId): DailyMessageComment? {
        return dailyMessageCommentJpaRepository.findById(id.value)
            .map { it.toDomain() }
            .orElse(null)
    }

    override fun findDailyMessageVisibilityByCommentId(id: DailyMessageCommentId): ContentVisibility? {
        return dailyMessageCommentJpaRepository.findDailyMessageVisibilityByCommentId(id.value)
    }

    override fun findByIdAndDailyMessageId(
        commentId: DailyMessageCommentId,
        dailyMessageId: DailyMessageId
    ): DailyMessageComment? {
        return dailyMessageCommentJpaRepository
            .findByIdAndDailyMessageId(commentId.value, dailyMessageId.value)
            ?.toDomain()
    }

    override fun findByDailyMessageIdAndParentCommentIsNull(
        dailyMessageId: DailyMessageId,
        excludedMemberPks: Set<Long>,
        pageable: Pageable
    ): Page<DailyMessageComment> {
        val id = dailyMessageId.value
        val page = if (excludedMemberPks.isEmpty()) {
            dailyMessageCommentJpaRepository.findByDailyMessageIdAndParentCommentIsNull(id, pageable)
        } else {
            dailyMessageCommentJpaRepository.findTopLevelExcludingMembers(id, excludedMemberPks, pageable)
        }
        return page.map { it.toDomain() }
    }

    override fun findByParentCommentIds(parentCommentIds: List<Long>): List<DailyMessageComment> {
        if (parentCommentIds.isEmpty()) return emptyList()
        return dailyMessageCommentJpaRepository.findByParentCommentIdIn(parentCommentIds)
            .map { it.toDomain() }
    }

    override fun delete(comment: DailyMessageComment) {
        dailyMessageCommentJpaRepository.deleteById(comment.id.value)
    }

    override fun deleteAllByIds(ids: List<Long>) {
        if (ids.isEmpty()) return
        dailyMessageCommentJpaRepository.deleteAllByIdIn(ids)
    }
}
