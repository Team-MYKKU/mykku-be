package com.example.mykku.auth.support

import com.example.mykku.auth.adapter.output.oauth.audience.OauthAudienceLookup
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.test.web.client.ExpectedCount
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.ResponseCreator
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.header
import org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.util.LinkedMultiValueMap

object AudienceFixtures {
    const val ALLOWED_GOOGLE_CLIENT = "p09-android.apps.googleusercontent.com"
    const val SECOND_GOOGLE_CLIENT = "p09-ios.apps.googleusercontent.com"
    const val OTHER_GOOGLE_CLIENT = "p09-attacker-web.apps.googleusercontent.com"
    const val ALLOWED_KAKAO_APP = "100200"
    const val OTHER_KAKAO_APP = "999001"
    const val ALLOWED_APPLE_AUDIENCE = "com.p09.mykku"
    const val OTHER_APPLE_AUDIENCE = "com.p09.attacker"
    const val TOKEN_INFO_EMAIL = "p09-tokeninfo-victim@gmail.com"
    const val USER_AGENT = "MyKKU/2.4.0 (Android 14; Pixel 8)"

    private val MAPPER = jacksonObjectMapper()

    fun googleTokenInfo(aud: String?, azp: String?): ResponseCreator {
        val body = mutableMapOf<String, Any>("sub" to "1069", "scope" to "openid email", "expires_in" to "3599")
        body["email"] = TOKEN_INFO_EMAIL
        aud?.let { body["aud"] = it }
        azp?.let { body["azp"] = it }
        return withSuccess(MAPPER.writeValueAsString(body), MediaType.APPLICATION_JSON)
    }

    fun kakaoTokenInfo(appId: String?): ResponseCreator {
        val body = mutableMapOf<String, Any>("id" to 3101L, "expires_in" to 7199)
        appId?.let { body["app_id"] = it.toLong() }
        return withSuccess(MAPPER.writeValueAsString(body), MediaType.APPLICATION_JSON)
    }
}

fun MockRestServiceServer.expectGoogleTokenInfo(
    response: ResponseCreator,
    count: ExpectedCount = ExpectedCount.once()
) {
    val form = LinkedMultiValueMap(mapOf("access_token" to listOf(OauthProviderFixtures.ACCESS_TOKEN)))
    expect(count, requestTo(OauthAudienceLookup.GOOGLE_TOKEN_INFO_URL))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
        .andExpect(content().formData(form))
        .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
        .andRespond(response)
}

fun MockRestServiceServer.expectKakaoTokenInfo(
    response: ResponseCreator,
    count: ExpectedCount = ExpectedCount.once()
) {
    expect(count, requestTo(OauthAudienceLookup.KAKAO_TOKEN_INFO_URL))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer ${OauthProviderFixtures.ACCESS_TOKEN}"))
        .andRespond(response)
}

fun MockRestServiceServer.expectNoTokenInfo() {
    expectGoogleTokenInfo(withSuccess(), ExpectedCount.never())
    expectKakaoTokenInfo(withSuccess(), ExpectedCount.never())
}
