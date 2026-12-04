package com.example.mykku.auth.config

import com.example.mykku.config.Jackson2CompatibleDefaults
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter
import org.springframework.web.client.RestClient
import java.net.http.HttpClient
import java.time.Duration

@Configuration
class RestClientConfig {

    @Bean
    fun restClient(): RestClient {
        return RestClient.builder()
            .requestFactory(oauthRequestFactory(OAUTH_CONNECT_TIMEOUT, OAUTH_READ_TIMEOUT))
            .configureMessageConverters { converters ->
                converters.registerDefaults()
                    .withJsonConverter(JacksonJsonHttpMessageConverter(Jackson2CompatibleDefaults.jsonMapper()))
            }
            .build()
    }

    companion object {
        val OAUTH_CONNECT_TIMEOUT: Duration = Duration.ofSeconds(65)
        val OAUTH_READ_TIMEOUT: Duration = Duration.ofSeconds(65)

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
