package com.example.mykku.admin.controller

import com.example.mykku.admin.dto.member.AdminTesterResponse
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.member.application.dto.ChangeTesterCommand
import com.example.mykku.member.application.port.input.ChangeTesterUseCase
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.DeleteMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/admin/api/v1/members")
class AdminMemberTesterApiController(
    private val changeTesterUseCase: ChangeTesterUseCase
) {

    @PutMapping("/{memberId}/tester")
    fun assignTester(
        @PathVariable("memberId") memberPk: Long
    ): ResponseEntity<ApiResponse<AdminTesterResponse>> {
        val result = changeTesterUseCase.execute(ChangeTesterCommand(memberPk = memberPk, isTester = true))
        return ResponseEntity.ok(ApiResponse(message = "테스터로 지정했습니다", data = AdminTesterResponse.from(result)))
    }

    @DeleteMapping("/{memberId}/tester")
    fun releaseTester(
        @PathVariable("memberId") memberPk: Long
    ): ResponseEntity<ApiResponse<AdminTesterResponse>> {
        val result = changeTesterUseCase.execute(ChangeTesterCommand(memberPk = memberPk, isTester = false))
        return ResponseEntity.ok(ApiResponse(message = "테스터 지정을 해제했습니다", data = AdminTesterResponse.from(result)))
    }
}
