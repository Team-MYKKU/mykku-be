package com.example.mykku.admin.service

import com.example.mykku.common.web.toUploadFile
import com.example.mykku.common.web.toUploadFiles
import com.example.mykku.admin.dto.fannote.FanNoteCreateRequest
import com.example.mykku.admin.dto.fannote.FanNoteUpdateRequest
import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.common.util.blankToNull
import com.example.mykku.fannote.application.dto.CreateFanNoteCommand
import com.example.mykku.fannote.application.dto.FanNoteDetailResult
import com.example.mykku.fannote.application.dto.FanNoteListResult
import com.example.mykku.fannote.application.dto.GetFanNoteDetailQuery
import com.example.mykku.fannote.application.dto.GetFanNoteListQuery
import com.example.mykku.fannote.application.dto.UpdateFanNoteCommand
import com.example.mykku.fannote.application.port.input.CreateFanNoteUseCase
import com.example.mykku.fannote.application.port.input.DeleteFanNoteUseCase
import com.example.mykku.fannote.application.port.input.GetFanNoteDetailUseCase
import com.example.mykku.fannote.application.port.input.GetFanNoteListUseCase
import com.example.mykku.fannote.application.port.input.UpdateFanNoteUseCase
import com.example.mykku.fannote.exception.FanNoteException
import com.example.mykku.image.ImageCleanupPort
import com.example.mykku.image.ImageUploadService
import com.example.mykku.image.dto.FanNoteImagesUploadResult
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional

@Service
@Transactional(readOnly = true)
class AdminFanNoteService(
    private val createFanNoteUseCase: CreateFanNoteUseCase,
    private val getFanNoteListUseCase: GetFanNoteListUseCase,
    private val getFanNoteDetailUseCase: GetFanNoteDetailUseCase,
    private val deleteFanNoteUseCase: DeleteFanNoteUseCase,
    private val updateFanNoteUseCase: UpdateFanNoteUseCase,
    private val s3ImageUploadService: ImageUploadService,
    private val imageCleanupPort: ImageCleanupPort,
    private val uploadedImageRollback: UploadedImageRollback
) {

    @Transactional
    fun create(request: FanNoteCreateRequest): FanNoteDetailResult {
        val uploadResult = s3ImageUploadService.uploadFanNoteImages(
            request.coverImage?.toUploadFile(),
            request.pageImages?.toUploadFiles()
        )
        imageCleanupPort.deleteOnRollback(uploadResult.allUrls)

        return createFanNoteUseCase.execute(toCreateCommand(request, uploadResult))
    }

    private fun toCreateCommand(
        request: FanNoteCreateRequest,
        upload: FanNoteImagesUploadResult
    ): CreateFanNoteCommand {
        return CreateFanNoteCommand(
            title = request.title!!,
            subtitle = request.subtitle,
            content = request.content,
            productionDate = request.productionDate!!,
            coverImageUrl = upload.coverImageUrl,
            pageImageUrls = upload.pageImageUrls,
            visibility = request.visibility
        )
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    fun update(id: Long, request: FanNoteUpdateRequest) {
        if (request.hasNewCoverImage && request.removeCoverImage) {
            throw FanNoteException.coverImageConflict()
        }
        val upload = s3ImageUploadService.uploadFanNoteImagesForUpdate(
            request.coverImage?.toUploadFile(),
            request.newPageImages?.toUploadFiles()
        )
        val uploadedUrls = listOfNotNull(upload.coverImageUrl) + upload.pageImageUrls
        uploadedImageRollback.runOrDelete(uploadedUrls) {
            updateFanNoteUseCase.execute(toUpdateCommand(id, request, upload))
        }
    }

    private fun toUpdateCommand(
        id: Long,
        request: FanNoteUpdateRequest,
        upload: FanNoteImagesUploadResult
    ): UpdateFanNoteCommand {
        return UpdateFanNoteCommand(
            fanNoteId = id,
            title = request.title!!,
            subtitle = request.subtitle.blankToNull(),
            content = request.content.blankToNull(),
            productionDate = request.productionDate!!,
            newCoverImageUrl = upload.coverImageUrl,
            removeCoverImage = request.removeCoverImage,
            keepPageImageUrls = request.keepPageImageUrls.orEmpty(),
            newPageImageUrls = upload.pageImageUrls
        )
    }

    fun findAll(pageable: Pageable): Page<FanNoteListResult> {
        return getFanNoteListUseCase.execute(GetFanNoteListQuery(pageable, ViewerScope.ADMIN))
    }

    fun findById(id: Long): FanNoteDetailResult {
        return getFanNoteDetailUseCase.execute(GetFanNoteDetailQuery(id, null, ViewerScope.ADMIN))
    }

    @Transactional
    fun deleteById(id: Long) {
        deleteFanNoteUseCase.execute(id)
    }
}
