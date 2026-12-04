package com.example.mykku.image

import com.example.mykku.config.S3Properties
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.S3Utilities
import java.net.URI

@Component
class OwnImageHosts(
    private val s3Properties: S3Properties,
    private val deleteHostCheck: ImageDeleteHostProperties,
    private val s3Client: S3Client? = null
) {

    private val normalizedExtraHosts: List<String> = extraHosts()

    val hosts: Set<String> by lazy { (listOfNotNull(cloudfrontHost(), bucketHost()) + normalizedExtraHosts).toSet() }

    fun contains(host: String?): Boolean = host?.lowercase() in hosts

    private fun cloudfrontHost(): String? = s3Properties.cloudfrontDomain.takeIf { it.isNotBlank() }?.let(::hostOf)

    private fun bucketHost(): String? = runCatching {
        bucketUrls().getUrl { it.bucket(s3Properties.bucketName).key(HOST_PROBE_KEY) }.host.lowercase()
    }.onFailure { log.warn(BUCKET_HOST_FAILED, it.toString()) }.getOrNull()

    private fun bucketUrls(): S3Utilities =
        s3Client?.utilities() ?: S3Utilities.builder().region(Region.of(s3Properties.region)).build()

    private fun extraHosts(): List<String> = deleteHostCheck.extraHosts.mapNotNull { raw ->
        hostOf(raw).also { if (it == null) log.warn(INVALID_EXTRA_HOST, raw) }
    }

    private fun hostOf(value: String): String? {
        val trimmed = value.trim()
        val url = if ("://" in trimmed) trimmed else "https://$trimmed/"
        return runCatching { URI(url).host?.lowercase() }.getOrNull()
    }

    private companion object {
        val log = LoggerFactory.getLogger(OwnImageHosts::class.java)
        const val HOST_PROBE_KEY = "host-probe"
        const val INVALID_EXTRA_HOST = "image.delete-host-check.extra-hosts 값에서 호스트를 읽지 못해 무시합니다: {}"
        const val BUCKET_HOST_FAILED = "버킷 URL 호스트를 계산하지 못해 자사 호스트에서 뺍니다: {}"
    }
}
