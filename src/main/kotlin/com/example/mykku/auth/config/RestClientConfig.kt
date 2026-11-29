package com.example.mykku.auth.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter
import org.springframework.web.client.RestClient

@Configuration
class RestClientConfig {

    @Bean
    fun restClient(): RestClient {
        return RestClient.builder()
            .requestFactory(JdkClientHttpRequestFactory().apply { enableCompression(false) })
            .configureMessageConverters { converters ->
                converters.registerDefaults().withJsonConverter(MappingJackson2HttpMessageConverter())
            }
            .build()
    }
}
