package com.example.mykku.auth.config

import com.example.mykku.auth.support.OauthLoginTestSupport
import io.micrometer.observation.ObservationRegistry
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.core.task.SimpleAsyncTaskExecutor
import org.springframework.http.client.JdkClientHttpRequestFactory
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter
import org.springframework.test.util.ReflectionTestUtils
import org.springframework.web.util.DefaultUriBuilderFactory
import tools.jackson.databind.DeserializationFeature
import java.net.http.HttpClient
import javax.net.ssl.SSLContext

@DisplayName("OAuth RestClient 빈 구성 고정")
class OauthRestClientBeanTest : OauthLoginTestSupport() {

    @Test
    fun `요청 팩토리는 JdkClientHttpRequestFactory이고 요청 본문 쓰기에 SimpleAsyncTaskExecutor를 쓴다`() {
        val factory = beanRequestFactory()

        assertThat(factory).isExactlyInstanceOf(JdkClientHttpRequestFactory::class.java)
        assertThat(ReflectionTestUtils.getField(factory, "executor"))
            .isExactlyInstanceOf(SimpleAsyncTaskExecutor::class.java)
    }

    @Test
    fun `요청 팩토리는 응답 압축을 켜지 않아 Accept-Encoding을 붙이지 않는다`() {
        assertThat(ReflectionTestUtils.getField(beanRequestFactory(), "compression")).isEqualTo(false)
    }

    @Test
    fun `요청 팩토리의 HttpClient는 리다이렉트를 따라가지 않고 HttpClient 기본 설정 그대로다`() {
        val client = httpClient()

        assertThat(client.followRedirects()).isEqualTo(HttpClient.Redirect.NEVER)
        assertThat(client.version()).isEqualTo(HttpClient.Version.HTTP_2)
        assertThat(listOf(client.proxy(), client.authenticator(), client.cookieHandler(), client.executor()))
            .allMatch { it.isEmpty }
        assertThat(client.sslContext()).isSameAs(SSLContext.getDefault())
    }

    @Test
    fun `HttpClient의 TLS 프로토콜과 암호 목록은 HttpClient 기본값과 같다`() {
        val parameters = httpClient().sslParameters()
        val defaults = HttpClient.newHttpClient().sslParameters()

        assertThat(parameters.protocols).containsExactly(*defaults.protocols)
        assertThat(parameters.cipherSuites).containsExactly(*defaults.cipherSuites)
    }

    @Test
    fun `메시지 컨버터는 Spring 7 기본 목록에서 JSON만 Jackson 2 호환 매퍼의 Jackson 3 컨버터로 둔 구성과 순서 그대로다`() {
        val converters = ReflectionTestUtils.getField(restClient, "messageConverters") as List<*>

        assertThat(converters.map { it!!::class.java.name }).containsExactly(*EXPECTED_CONVERTERS.toTypedArray())
        val json = converters.filterIsInstance<JacksonJsonHttpMessageConverter>().single()
        assertThat(json.mapper.isEnabled(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)).isFalse()
        assertThat(json.mapper.isEnabled(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)).isFalse()
    }

    @Test
    fun `인터셉터·초기화기·기본 헤더·기본 쿠키·기본 요청·상태 처리기를 두지 않는다`() {
        val fields = listOf("interceptors", "initializers", "defaultHeaders", "defaultCookies", "defaultRequest")

        fields.forEach { assertThat(nullOrEmpty(ReflectionTestUtils.getField(restClient, it))).`as`(it).isTrue() }
        assertThat(ReflectionTestUtils.getField(restClient, "defaultStatusHandlers") as List<*>).isEmpty()
        assertThat(ReflectionTestUtils.getField(restClient, "observationRegistry")).isSameAs(ObservationRegistry.NOOP)
    }

    @Test
    fun `URI 템플릿은 기본 URL 없는 DefaultUriBuilderFactory가 TEMPLATE_AND_VALUES로 인코딩한다`() {
        val factory = ReflectionTestUtils.getField(restClient, "uriBuilderFactory") as DefaultUriBuilderFactory

        assertThat(factory.encodingMode).isEqualTo(DefaultUriBuilderFactory.EncodingMode.TEMPLATE_AND_VALUES)
        assertThat(factory.uriString("/oauth2/v2/userinfo").build().toString()).isEqualTo("/oauth2/v2/userinfo")
    }

    @Test
    fun `Google·Kakao·Naver·Apple 클라이언트는 모두 이 RestClient 빈 하나를 쓴다`() {
        oauthClients().forEach { assertThat(ReflectionTestUtils.getField(it, "restClient")).isSameAs(restClient) }
    }

    private fun httpClient(): HttpClient =
        ReflectionTestUtils.getField(beanRequestFactory(), "httpClient") as HttpClient

    private fun nullOrEmpty(value: Any?): Boolean = when (value) {
        null -> true
        is Collection<*> -> value.isEmpty()
        is Map<*, *> -> value.isEmpty()
        else -> false
    }

    private companion object {
        val EXPECTED_CONVERTERS = listOf(
            "org.springframework.http.converter.ByteArrayHttpMessageConverter",
            "org.springframework.http.converter.StringHttpMessageConverter",
            "org.springframework.http.converter.ResourceHttpMessageConverter",
            "org.springframework.http.converter.support.AllEncompassingFormHttpMessageConverter",
            "org.springframework.http.converter.json.JacksonJsonHttpMessageConverter",
            "org.springframework.http.converter.yaml.MappingJackson2YamlHttpMessageConverter",
            "org.springframework.http.converter.xml.Jaxb2RootElementHttpMessageConverter"
        )
    }
}
