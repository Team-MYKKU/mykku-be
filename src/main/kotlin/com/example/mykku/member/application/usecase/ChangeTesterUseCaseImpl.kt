package com.example.mykku.member.application.usecase

import com.example.mykku.common.util.AfterCommit
import com.example.mykku.member.application.dto.ChangeTesterCommand
import com.example.mykku.member.application.dto.TesterResult
import com.example.mykku.member.application.port.input.ChangeTesterUseCase
import com.example.mykku.member.application.port.output.MemberRepository
import com.example.mykku.member.domain.vo.MemberPk
import com.example.mykku.member.exception.MemberException
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ChangeTesterUseCaseImpl(
    private val memberRepository: MemberRepository
) : ChangeTesterUseCase {

    @Transactional
    override fun execute(command: ChangeTesterCommand): TesterResult {
        val id = MemberPk.of(command.memberPk)
        if (!memberRepository.updateTester(id, command.isTester)) throw MemberException.memberNotFound()
        val member = memberRepository.findById(id) ?: throw MemberException.memberNotFound()
        AfterCommit.run { log.info(CHANGE_LOG, id.value, command.isTester) }
        return TesterResult.from(member)
    }

    companion object {
        private val log = LoggerFactory.getLogger(ChangeTesterUseCaseImpl::class.java)
        private const val CHANGE_LOG = "admin change tester memberPk={} isTester={}"
    }
}
