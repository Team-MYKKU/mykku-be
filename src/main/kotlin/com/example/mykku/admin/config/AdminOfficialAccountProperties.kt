package com.example.mykku.admin.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "admin.official-account")
class AdminOfficialAccountProperties {
    var memberPk: Long? = null
    var memberId: String = ""
}
