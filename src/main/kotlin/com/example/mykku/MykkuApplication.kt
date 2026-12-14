package com.example.mykku

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.boot.runApplication
import org.springframework.data.jpa.repository.config.EnableJpaAuditing

@EnableJpaAuditing(dateTimeProviderRef = "auditingDateTimeProvider")
@SpringBootApplication
@ConfigurationPropertiesScan
class MykkuApplication

fun main(args: Array<String>) {
    runApplication<MykkuApplication>(*args)
}
