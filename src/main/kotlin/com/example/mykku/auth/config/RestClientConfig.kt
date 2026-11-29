package com.example.mykku.auth.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter
import org.springframework.web.client.RestClient
import java.net.http.HttpClient
import java.time.Duration

@Configuration
class RestClientConfig {

    @Bean
    fun restClient(properties: OauthHttpClientProperties): RestClient {
        return RestClient.builder()
            .requestFactory(oauthRequestFactory(properties.connectTimeout, properties.readTimeout))
            .configureMessageConverters { converters ->
                converters.registerDefaults().withJsonConverter(MappingJackson2HttpMessageConverter())
            }
            .build()
    }

    companion object {
        fun oauthRequestFactory(connectTimeout: Duration, readTimeout: Duration): JdkClientHttpRequestFactory {
            val httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .build()
            return JdkClientHttpRequestFactory(httpClient).apply {
                setReadTimeout(readTimeout)
                enableCompression(false)
            }
        }
    }
}
