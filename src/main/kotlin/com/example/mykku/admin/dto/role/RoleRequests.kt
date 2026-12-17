package com.example.mykku.admin.dto.role

import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size

data class CreateRoleRequest(
    @field:NotBlank(message = "칭호 이름은 필수입니다")
    @field:Size(max = 50, message = "칭호 이름은 50자 이하여야 합니다")
    val name: String,

    @field:Size(max = 200, message = "칭호 설명은 200자 이하여야 합니다")
    val description: String? = null
)

data class UpdateRoleRequest(
    @field:NotBlank(message = "칭호 이름은 필수입니다")
    @field:Size(max = 50, message = "칭호 이름은 50자 이하여야 합니다")
    val name: String,

    @field:Size(max = 200, message = "칭호 설명은 200자 이하여야 합니다")
    val description: String? = null
)
