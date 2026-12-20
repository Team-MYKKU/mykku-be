package com.example.mykku.preference.adapter.input.web

import com.example.mykku.auth.config.CurrentMember
import com.example.mykku.common.dto.ApiResponse
import com.example.mykku.common.util.requireNoNullElements
import com.example.mykku.member.domain.entity.Member
import com.example.mykku.preference.application.dto.UpdatePreferenceCommand
import com.example.mykku.preference.application.port.input.GetPreferenceUseCase
import com.example.mykku.preference.application.port.input.UpdatePreferenceUseCase
import com.example.mykku.preference.domain.vo.PreferenceCategory
import jakarta.validation.Valid
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/v1/preferences")
class PreferenceController(
    private val getPreferenceUseCase: GetPreferenceUseCase,
    private val updatePreferenceUseCase: UpdatePreferenceUseCase
) {

    @PostMapping("/genre")
    fun updateGenrePreferences(
        @RequestBody @Valid request: UpdateGenrePreferenceRequest,
        @CurrentMember member: Member
    ): ResponseEntity<ApiResponse<Unit>> {
        val command = UpdatePreferenceCommand(
            category = PreferenceCategory.GENRE,
            memberPk = member.id.value,
            types = request.genreTypes.requireNoNullElements()
        )
        updatePreferenceUseCase.updatePreferences(command)
        return ResponseEntity.ok(
            ApiResponse(
                message = "장르 취향이 성공적으로 저장되었습니다.",
                data = Unit
            )
        )
    }

    @PostMapping("/goods")
    fun updateGoodsPreferences(
        @RequestBody @Valid request: UpdateGoodsPreferenceRequest,
        @CurrentMember member: Member
    ): ResponseEntity<ApiResponse<Unit>> {
        val command = UpdatePreferenceCommand(
            category = PreferenceCategory.GOODS,
            memberPk = member.id.value,
            types = request.goodsTypes.requireNoNullElements()
        )
        updatePreferenceUseCase.updatePreferences(command)
        return ResponseEntity.ok(
            ApiResponse(
                message = "굿즈 취향이 성공적으로 저장되었습니다.",
                data = Unit
            )
        )
    }

    @PostMapping("/mood")
    fun updateMoodPreferences(
        @RequestBody @Valid request: UpdateMoodPreferenceRequest,
        @CurrentMember member: Member
    ): ResponseEntity<ApiResponse<Unit>> {
        val command = UpdatePreferenceCommand(
            category = PreferenceCategory.MOOD,
            memberPk = member.id.value,
            types = request.moodTypes.requireNoNullElements()
        )
        updatePreferenceUseCase.updatePreferences(command)
        return ResponseEntity.ok(
            ApiResponse(
                message = "분위기 취향이 성공적으로 저장되었습니다.",
                data = Unit
            )
        )
    }

    @GetMapping("/genre")
    fun getGenrePreferences(
        @CurrentMember member: Member
    ): ResponseEntity<ApiResponse<GenrePreferenceResponse>> {
        val result = getPreferenceUseCase.getPreferences(PreferenceCategory.GENRE, member.id.value)
        return ResponseEntity.ok(
            ApiResponse(
                message = "장르 취향을 성공적으로 조회했습니다.",
                data = GenrePreferenceResponse(result.types)
            )
        )
    }

    @GetMapping("/goods")
    fun getGoodsPreferences(
        @CurrentMember member: Member
    ): ResponseEntity<ApiResponse<GoodsPreferenceResponse>> {
        val result = getPreferenceUseCase.getPreferences(PreferenceCategory.GOODS, member.id.value)
        return ResponseEntity.ok(
            ApiResponse(
                message = "굿즈 취향을 성공적으로 조회했습니다.",
                data = GoodsPreferenceResponse(result.types)
            )
        )
    }

    @GetMapping("/mood")
    fun getMoodPreferences(
        @CurrentMember member: Member
    ): ResponseEntity<ApiResponse<MoodPreferenceResponse>> {
        val result = getPreferenceUseCase.getPreferences(PreferenceCategory.MOOD, member.id.value)
        return ResponseEntity.ok(
            ApiResponse(
                message = "분위기 취향을 성공적으로 조회했습니다.",
                data = MoodPreferenceResponse(result.types)
            )
        )
    }
}
