package com.example.mykku.image

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "image.delete-host-check", ignoreInvalidFields = true)
class ImageDeleteHostProperties {
    var enabled: Boolean = false
    var extraHosts: List<String> = emptyList()
}
