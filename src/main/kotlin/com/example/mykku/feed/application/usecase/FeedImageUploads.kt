package com.example.mykku.feed.application.usecase

import com.example.mykku.image.ImageUploadService
import com.example.mykku.image.dto.ImageUploadResult
import com.example.mykku.image.dto.UploadFile

internal const val FEED_IMAGE_PATH_PREFIX = "feed-images"

internal fun ImageUploadService.uploadFeedImages(images: List<UploadFile>): List<ImageUploadResult> =
    if (images.isEmpty()) emptyList() else uploadImages(images, FEED_IMAGE_PATH_PREFIX)
