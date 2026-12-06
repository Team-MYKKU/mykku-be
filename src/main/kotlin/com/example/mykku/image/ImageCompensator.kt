package com.example.mykku.image

import com.example.mykku.config.ImageCompensationAsyncConfig
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.DisposableBean
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.core.task.TaskExecutor
import org.springframework.stereotype.Component

@Component
class ImageCompensator(
    @param:Qualifier(ImageCompensationAsyncConfig.EXECUTOR_BEAN_NAME)
    private val imageCompensationExecutor: TaskExecutor
) {

    fun deleteLater(urls: Collection<String>, delete: (List<String>) -> Unit) {
        val targets = urls.filter { it.isNotBlank() }.distinct()
        if (targets.isEmpty()) return
        log.info(SUBMITTED, targets.size, targets)
        runCatching { imageCompensationExecutor.execute { deleteQuietly(targets, delete) } }
            .onFailure { log.warn(NOT_SUBMITTED, targets.size, targets, it) }
    }

    fun shutdown() {
        (imageCompensationExecutor as? DisposableBean)?.destroy()
    }

    private fun deleteQuietly(urls: List<String>, delete: (List<String>) -> Unit) {
        runCatching { delete(urls) }
            .onFailure { log.warn(NOT_DELETED, urls.size, urls, it) }
    }

    companion object {
        private val log = LoggerFactory.getLogger(ImageCompensator::class.java)
        const val SUBMITTED = "이번 요청이 올린 이미지 {}개를 보상 삭제로 맡깁니다: urls={}"
        const val NOT_SUBMITTED = "이미지 {}개의 보상 삭제를 맡기지 못해 남깁니다: urls={}"
        const val NOT_DELETED = "이미지 {}개를 보상 삭제하지 못해 남깁니다: urls={}"
    }
}
