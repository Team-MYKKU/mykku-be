package com.example.mykku.admin.dto.dailymessage

import com.example.mykku.common.domain.vo.ContentVisibility
import com.example.mykku.common.web.NonEmptyLocalDateDeserializer
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import tools.jackson.databind.annotation.JsonDeserialize
import java.time.LocalDate

data class DailyMessageCreateRequest(
    @field:NotBlank(message = "제목은 필수입니다")
    @field:Size(max = 255, message = "제목은 255자 이하여야 합니다")
    val title: String,

    @field:NotBlank(message = "내용은 필수입니다")
    @field:Size(max = 42, message = "내용은 최대 42자까지 입력 가능합니다")
    val content: String,

    @field:NotNull(message = "날짜는 필수입니다")
    @JsonDeserialize(using = NonEmptyLocalDateDeserializer::class)
    val date: LocalDate?,

    val visibility: ContentVisibility = ContentVisibility.PUBLIC
)
