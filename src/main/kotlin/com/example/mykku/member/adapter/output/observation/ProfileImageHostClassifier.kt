package com.example.mykku.member.adapter.output.observation

import com.example.mykku.image.OwnImageHosts
import org.springframework.stereotype.Component
import java.net.URI

@Component
class ProfileImageHostClassifier(
    private val ownImageHosts: OwnImageHosts
) {

    fun classify(url: String): ProfileImageHostCategory {
        val uri = runCatching { URI(url) }.getOrNull() ?: return ProfileImageHostCategory.OTHER
        val host = uri.host?.lowercase() ?: return ProfileImageHostCategory.OTHER
        return when {
            ownImageHosts.isOwn(uri) -> ProfileImageHostCategory.SELF
            SOCIAL_CDN_DOMAINS.any { host == it || host.endsWith(".$it") } -> ProfileImageHostCategory.SOCIAL_CDN
            else -> ProfileImageHostCategory.OTHER
        }
    }

    fun hostOf(url: String): String? = runCatching { URI(url).host }.getOrNull()

    fun loggableUrlOf(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull()
        val scheme = uri?.scheme ?: return UNREADABLE_URL
        val host = uri.host ?: return UNREADABLE_URL
        return runCatching { URI("$scheme://$host${uri.rawPath.orEmpty()}").toASCIIString() }
            .getOrDefault(UNREADABLE_URL)
    }

    companion object {
        const val UNREADABLE_URL = "(읽을 수 없는 URL)"
        private val SOCIAL_CDN_DOMAINS = listOf("googleusercontent.com", "kakaocdn.net", "pstatic.net")
    }
}

enum class ProfileImageHostCategory(val tag: String) {
    SELF("self"),
    SOCIAL_CDN("social_cdn"),
    OTHER("other")
}
