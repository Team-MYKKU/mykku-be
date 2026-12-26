package com.example.mykku.feed.application.dto

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.image.dto.UploadFile

data class CreateFeedCommand(
    val title: String,
    val content: String,
    val boardId: Long,
    val images: List<UploadFile>,
    val tags: List<String>,
    val boardScope: ViewerScope,
    val recordContestParticipation: Boolean = true
)
