package com.example.mykku.dailymessage.adapter.output.persistence

import com.example.mykku.BaseRepositoryTest
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageCommentJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.entity.DailyMessageJpaEntity
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageCommentJpaRepository
import com.example.mykku.dailymessage.adapter.output.persistence.repository.DailyMessageJpaRepository
import com.example.mykku.dailymessage.application.port.output.DailyMessageCommentRepository
import com.example.mykku.dailymessage.application.port.output.DailyMessageRepository
import com.example.mykku.dailymessage.domain.vo.DailyMessageCommentId
import com.example.mykku.dailymessage.domain.vo.DailyMessageId
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.repository.findByIdOrNull
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

@DisplayName("바깥 트랜잭션 없이 부른 덕담·덕담 댓글 수정 save도 DB에 반영된다 (P34-② MAINT-26 기준)")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DailyMessageSaveOutsideTransactionTest : BaseRepositoryTest() {

    @Autowired
    private lateinit var dailyMessageRepository: DailyMessageRepository

    @Autowired
    private lateinit var dailyMessageCommentRepository: DailyMessageCommentRepository

    @Autowired
    private lateinit var dailyMessageJpaRepository: DailyMessageJpaRepository

    @Autowired
    private lateinit var dailyMessageCommentJpaRepository: DailyMessageCommentJpaRepository

    @Test
    @DisplayName("덕담 수정 save는 제목·본문·날짜를 저장한다")
    fun `트랜잭션 밖 덕담 수정`() {
        val saved = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "원래 제목", content = "원래 본문", date = LocalDate.of(2026, 4, 1))
        )
        val dailyMessage = dailyMessageRepository.findById(DailyMessageId.of(saved.id!!))!!

        dailyMessageRepository.save(dailyMessage.update("바뀐 제목", "바뀐 본문", LocalDate.of(2026, 4, 2)))

        val reloaded = dailyMessageJpaRepository.findByIdOrNull(saved.id!!)!!
        assertThat(listOf(reloaded.title, reloaded.content, reloaded.date))
            .containsExactly("바뀐 제목", "바뀐 본문", LocalDate.of(2026, 4, 2))
    }

    @Test
    @DisplayName("덕담 댓글 수정 save는 본문을 저장한다")
    fun `트랜잭션 밖 덕담 댓글 수정`() {
        val member = createAndSaveMember(memberId = "outside", email = "outside@example.com", socialId = "outside")
        val dailyMessage = dailyMessageJpaRepository.save(
            DailyMessageJpaEntity(title = "댓글 덕담", content = "본문", date = LocalDate.of(2026, 4, 3))
        )
        val saved = dailyMessageCommentJpaRepository.save(
            DailyMessageCommentJpaEntity(content = "원래 댓글", dailyMessage = dailyMessage, member = member)
        )
        val comment = dailyMessageCommentRepository.findById(DailyMessageCommentId.of(saved.id!!))!!

        dailyMessageCommentRepository.save(comment.updateContent("바뀐 댓글"))

        assertThat(dailyMessageCommentJpaRepository.findByIdOrNull(saved.id!!)!!.content).isEqualTo("바뀐 댓글")
    }
}
