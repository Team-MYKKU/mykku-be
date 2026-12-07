package com.example.mykku.notification.adapter.output.block

import com.example.mykku.block.application.port.input.BlockFilterUseCase
import com.example.mykku.notification.application.port.output.NotificationBlockFilterPort
import org.springframework.stereotype.Component

@Component
class NotificationBlockFilterAdapter(
    private val blockFilterUseCase: BlockFilterUseCase
) : NotificationBlockFilterPort {

    override fun getHiddenMemberIds(memberId: Long): Set<Long> =
        blockFilterUseCase.getHiddenMemberIds(memberId)
}
