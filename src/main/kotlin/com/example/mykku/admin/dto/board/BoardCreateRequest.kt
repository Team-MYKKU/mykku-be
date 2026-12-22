package com.example.mykku.admin.dto.board

import com.example.mykku.common.domain.vo.ContentVisibility
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import org.springframework.web.multipart.MultipartFile

data class BoardCreateRequest(
    @field:NotBlank(message = "제목은 필수입니다")
    @field:Size(max = 16, message = "제목은 최대 16자입니다")
    val title: String?,

    @field:NotNull(message = "로고는 필수입니다")
    val logo: MultipartFile?,

    val visibility: ContentVisibility = ContentVisibility.PUBLIC
)
