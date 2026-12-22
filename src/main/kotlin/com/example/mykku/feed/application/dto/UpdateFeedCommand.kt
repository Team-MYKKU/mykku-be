package com.example.mykku.feed.application.dto

import com.example.mykku.common.domain.vo.ViewerScope
import com.example.mykku.image.dto.UploadFile

data class UpdateFeedCommand(
    val feedId: Long,
    val title: String?,
    val content: String?,
    val tags: List<String>?,
    val deleteImageIds: List<Long>,
    val newImages: List<UploadFile>,
    val boardScope: ViewerScope
)
