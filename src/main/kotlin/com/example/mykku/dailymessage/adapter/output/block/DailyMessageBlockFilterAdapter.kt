package com.example.mykku.dailymessage.adapter.output.block

import com.example.mykku.block.application.port.input.BlockFilterUseCase
import com.example.mykku.dailymessage.application.port.output.DailyMessageBlockFilterPort
import org.springframework.stereotype.Component

@Component
class DailyMessageBlockFilterAdapter(
    private val blockFilterUseCase: BlockFilterUseCase
) : DailyMessageBlockFilterPort {

    override fun getHiddenMemberIds(viewerId: Long?): Set<Long> =
        blockFilterUseCase.getHiddenMemberIds(viewerId)
}
