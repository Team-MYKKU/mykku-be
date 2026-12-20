package com.example.mykku.block.application.usecase

import com.example.mykku.block.application.dto.BlockKeywordCommand
import com.example.mykku.block.application.dto.KeywordBlockResult
import com.example.mykku.block.application.port.input.BlockKeywordUseCase
import com.example.mykku.block.application.port.output.KeywordBlockRepository
import com.example.mykku.block.domain.entity.KeywordBlock
import com.example.mykku.block.domain.vo.BlockedKeyword
import com.example.mykku.block.exception.BlockException
import com.example.mykku.block.policy.BlockLimits
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional
class BlockKeywordUseCaseImpl(
    private val keywordBlockRepository: KeywordBlockRepository
) : BlockKeywordUseCase {

    override fun blockKeyword(command: BlockKeywordCommand): KeywordBlockResult {
        val keyword = BlockedKeyword.of(command.keyword)

        validateBlockable(command, keyword)

        val keywordBlock = KeywordBlock.create(
            memberPk = command.memberPk,
            keyword = keyword.value
        )

        val savedBlock = keywordBlockRepository.save(keywordBlock)
        return KeywordBlockResult.from(savedBlock)
    }

    private fun validateBlockable(command: BlockKeywordCommand, keyword: BlockedKeyword) {
        if (keywordBlockRepository.existsByMemberIdAndKeyword(command.memberPk, keyword.value)) {
            throw BlockException.keywordAlreadyBlocked()
        }

        if (keywordBlockRepository.countByMemberId(command.memberPk) >= BlockLimits.MAX_KEYWORD_COUNT) {
            throw BlockException.keywordLimitExceeded()
        }
    }
}
