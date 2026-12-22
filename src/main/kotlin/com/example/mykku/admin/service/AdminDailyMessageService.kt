package com.example.mykku.admin.service

import com.example.mykku.admin.dto.dailymessage.AdminDailyMessageResponse
import com.example.mykku.admin.dto.dailymessage.DailyMessageCreateRequest
import com.example.mykku.admin.dto.dailymessage.DailyMessageUpdateRequest
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.dailymessage.application.dto.CreateDailyMessageCommand
import com.example.mykku.dailymessage.application.dto.DailyMessageResult
import com.example.mykku.dailymessage.application.dto.GetDailyMessageQuery
import com.example.mykku.dailymessage.application.port.input.CreateDailyMessageUseCase
import com.example.mykku.dailymessage.application.port.input.DeleteDailyMessageUseCase
import com.example.mykku.dailymessage.application.port.input.GetAllDailyMessagesUseCase
import com.example.mykku.dailymessage.application.port.input.GetDailyMessageUseCase
import com.example.mykku.dailymessage.application.port.input.UpdateDailyMessageUseCase
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class AdminDailyMessageService(
    private val createDailyMessageUseCase: CreateDailyMessageUseCase,
    private val getAllDailyMessagesUseCase: GetAllDailyMessagesUseCase,
    private val deleteDailyMessageUseCase: DeleteDailyMessageUseCase,
    private val updateDailyMessageUseCase: UpdateDailyMessageUseCase,
    private val getDailyMessageUseCase: GetDailyMessageUseCase
) {

    @Transactional
    fun create(request: DailyMessageCreateRequest): AdminDailyMessageResponse {
        val command = CreateDailyMessageCommand(
            title = request.title,
            content = request.content,
            date = request.date!!,
            visibility = request.visibility
        )

        return AdminDailyMessageResponse.from(createDailyMessageUseCase.execute(command))
    }

    fun findAll(pageable: Pageable): Page<DailyMessageResult> {
        return getAllDailyMessagesUseCase.execute(pageable)
    }

    @Transactional
    fun deleteById(id: Long) {
        deleteDailyMessageUseCase.execute(id)
    }

    @Transactional
    fun update(id: Long, request: DailyMessageUpdateRequest) {
        updateDailyMessageUseCase.execute(request.toCommand(id))
    }

    fun findById(id: Long): DailyMessageResult {
        return getDailyMessageUseCase.execute(GetDailyMessageQuery(id, null, ViewerScope.ADMIN))
    }
}
