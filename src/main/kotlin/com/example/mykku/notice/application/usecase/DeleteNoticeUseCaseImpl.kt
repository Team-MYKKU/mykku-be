package com.example.mykku.notice.application.usecase

import com.example.mykku.common.util.AfterCommit
import com.example.mykku.notice.application.port.input.DeleteNoticeUseCase
import com.example.mykku.notice.application.port.output.NoticeRepository
import com.example.mykku.notice.domain.vo.NoticeId
import com.example.mykku.notice.exception.NoticeException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class DeleteNoticeUseCaseImpl(
    private val noticeRepository: NoticeRepository
) : DeleteNoticeUseCase {

    @Transactional
    override fun execute(noticeId: Long) {
        if (noticeRepository.deleteById(NoticeId.of(noticeId)) == 0) throw NoticeException.noticeNotFound()
        AfterCommit.run { log.info(DELETE_LOG, noticeId) }
    }

    companion object {
        private val log = LoggerFactory.getLogger(DeleteNoticeUseCaseImpl::class.java)
        private const val DELETE_LOG = "admin delete notice noticeId={}"
    }
}
