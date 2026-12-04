package com.example.mykku.member.adapter.output.observation

import com.example.mykku.config.S3Properties
import org.springframework.stereotype.Component
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Utilities
import java.net.URI

@Component
class ProfileImageHostClassifier(
    private val s3Properties: S3Properties
) {

    private val ownHosts: Set<String> by lazy { listOfNotNull(cloudfrontHost(), bucketHost()).toSet() }

    fun classify(url: String): ProfileImageHostCategory {
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return ProfileImageHostCategory.OTHER
        return when {
            host in ownHosts -> ProfileImageHostCategory.SELF
            SOCIAL_CDN_DOMAINS.any { host == it || host.endsWith(".$it") } -> ProfileImageHostCategory.SOCIAL_CDN
            else -> ProfileImageHostCategory.OTHER
        }
    }

    fun hostOf(url: String): String? = runCatching { URI(url).host }.getOrNull()

    private fun cloudfrontHost(): String? = s3Properties.cloudfrontDomain.takeIf { it.isNotBlank() }
        ?.let { domain -> runCatching { URI("https://$domain/").host?.lowercase() }.getOrNull() }

    private fun bucketHost(): String? = runCatching {
        S3Utilities.builder().region(Region.of(s3Properties.region)).build()
            .getUrl { it.bucket(s3Properties.bucketName).key(HOST_PROBE_KEY) }.host.lowercase()
    }.getOrNull()

    private companion object {
        const val HOST_PROBE_KEY = "host-probe"
        val SOCIAL_CDN_DOMAINS = listOf("googleusercontent.com", "kakaocdn.net", "pstatic.net")
    }
}

enum class ProfileImageHostCategory(val tag: String) {
    SELF("self"),
    SOCIAL_CDN("social_cdn"),
    OTHER("other")
}
