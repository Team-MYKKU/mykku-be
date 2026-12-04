package com.example.mykku.util

import tools.jackson.databind.cfg.DateTimeFeature
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinFeature
import tools.jackson.module.kotlin.KotlinModule

object Jackson2Mappers {

    val PLAIN: JsonMapper = JsonMapper.builderWithJackson2Defaults().build()

    val KOTLIN: JsonMapper = kotlinBuilder().build()

    val KOTLIN_ISO_DATES: JsonMapper = kotlinBuilder().disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS).build()

    fun kotlinBuilder(): JsonMapper.Builder = JsonMapper.builderWithJackson2Defaults().addModule(
        KotlinModule.Builder()
            .disable(KotlinFeature.SingletonSupport)
            .disable(KotlinFeature.StrictNullChecks)
            .build()
    )
}
