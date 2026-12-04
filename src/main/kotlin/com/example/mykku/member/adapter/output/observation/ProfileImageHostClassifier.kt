package com.example.mykku.member.adapter.output.observation

import com.example.mykku.image.OwnImageHosts
import org.springframework.stereotype.Component
import java.net.URI

@Component
class ProfileImageHostClassifier(
    private val ownImageHosts: OwnImageHosts
) {

    fun classify(url: String): ProfileImageHostCategory {
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return ProfileImageHostCategory.OTHER
        return when {
            ownImageHosts.contains(host) -> ProfileImageHostCategory.SELF
            SOCIAL_CDN_DOMAINS.any { host == it || host.endsWith(".$it") } -> ProfileImageHostCategory.SOCIAL_CDN
            else -> ProfileImageHostCategory.OTHER
        }
    }

    fun hostOf(url: String): String? = runCatching { URI(url).host }.getOrNull()

    private companion object {
        val SOCIAL_CDN_DOMAINS = listOf("googleusercontent.com", "kakaocdn.net", "pstatic.net")
    }
}

enum class ProfileImageHostCategory(val tag: String) {
    SELF("self"),
    SOCIAL_CDN("social_cdn"),
    OTHER("other")
}
