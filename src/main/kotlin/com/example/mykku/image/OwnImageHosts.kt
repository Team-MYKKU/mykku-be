package com.example.mykku.image

import com.example.mykku.config.S3Properties
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Utilities
import java.net.URI

@Component
class OwnImageHosts(
    private val s3Properties: S3Properties,
    private val deleteHostCheck: ImageDeleteHostProperties
) {

    val hosts: Set<String> = (listOfNotNull(cloudfrontHost(), bucketHost()) + extraHosts()).toSet()

    fun contains(host: String?): Boolean = host?.lowercase() in hosts

    private fun cloudfrontHost(): String? = s3Properties.cloudfrontDomain.takeIf { it.isNotBlank() }?.let(::hostOf)

    private fun bucketHost(): String? = runCatching {
        S3Utilities.builder().region(Region.of(s3Properties.region)).build()
            .getUrl { it.bucket(s3Properties.bucketName).key(HOST_PROBE_KEY) }.host.lowercase()
    }.getOrNull()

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
    }
}
