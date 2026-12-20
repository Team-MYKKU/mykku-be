package com.example.mykku.common.web

import com.example.mykku.image.dto.UploadFile
import org.springframework.web.multipart.MultipartFile

fun MultipartFile.toUploadFile(): UploadFile =
    UploadFile(originalFilename, contentType, size, isEmpty) { bytes }

fun List<MultipartFile>.toUploadFiles(): List<UploadFile> = map { it.toUploadFile() }
