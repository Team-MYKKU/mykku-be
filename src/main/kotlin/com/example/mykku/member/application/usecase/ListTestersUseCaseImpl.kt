package com.example.mykku.member.application.usecase

import com.example.mykku.member.application.dto.ListTestersQuery
import com.example.mykku.member.application.dto.TesterResult
import com.example.mykku.member.application.port.input.ListTestersUseCase
import com.example.mykku.member.application.port.output.MemberRepository
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class ListTestersUseCaseImpl(
    private val memberRepository: MemberRepository
) : ListTestersUseCase {

    @Transactional(readOnly = true)
    override fun execute(query: ListTestersQuery): List<TesterResult> {
        return memberRepository.findTesters(query.limit).map { TesterResult.from(it) }
    }
}
