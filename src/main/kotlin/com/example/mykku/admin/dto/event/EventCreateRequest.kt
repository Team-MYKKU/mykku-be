package com.example.mykku.admin.dto.event

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.event.domain.vo.EventType
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import org.springframework.format.annotation.DateTimeFormat
import org.springframework.web.multipart.MultipartFile
import java.time.LocalDateTime

data class EventCreateRequest(
    @field:NotBlank(message = "제목은 필수입니다")
    @field:Size(max = 255, message = "제목은 255자 이하여야 합니다")
    val title: String?,

    @field:Size(max = 255, message = "부제목은 255자 이하여야 합니다")
    val subTitle: String?,

    val description: String?,

    @field:NotNull(message = "시작일은 필수입니다")
    @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss", fallbackPatterns = ["yyyy-MM-dd'T'HH:mm"])
    val startedAt: LocalDateTime?,

    @field:NotNull(message = "종료일은 필수입니다")
    @DateTimeFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss", fallbackPatterns = ["yyyy-MM-dd'T'HH:mm"])
    val expiredAt: LocalDateTime?,

    @field:NotNull(message = "썸네일 이미지는 필수입니다")
    val thumbnailImage: MultipartFile?,

    val images: List<MultipartFile>?,

    val type: EventType = EventType.GENERAL,

    val googleFormUrl: String? = null,

    val visibility: ContentVisibility = ContentVisibility.PUBLIC
)
