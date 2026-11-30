package com.example.mykku.auth.adapter.output.oauth.audience

import com.example.mykku.auth.config.OauthAudienceProperties
import com.example.mykku.auth.config.RestClientConfig
import com.example.mykku.member.domain.vo.SocialProvider
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.stereotype.Component
import org.springframework.util.LinkedMultiValueMap
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientResponseException

@Component
class OauthAudienceLookup(
    properties: OauthAudienceProperties,
    private val objectMapper: ObjectMapper
) {

    private val restClient: RestClient = RestClient.builder()
        .requestFactory(requestFactory(properties))
        .build()

    fun lookup(provider: SocialProvider, accessToken: String): AudienceLookup = when (provider) {
        SocialProvider.GOOGLE -> exchange(GOOGLE_TOKEN_REJECTED, GOOGLE_CLAIMS) { googleTokenInfo(accessToken) }
        SocialProvider.KAKAO -> exchange(KAKAO_TOKEN_REJECTED, KAKAO_CLAIMS) { kakaoTokenInfo(accessToken) }
        else -> AudienceLookup.Unavailable(UNSUPPORTED_PROVIDER)
    }

    private fun googleTokenInfo(accessToken: String): String? = restClient.post()
        .uri(GOOGLE_TOKEN_INFO_URL)
        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
        .body(LinkedMultiValueMap<String, String>().apply { add(ACCESS_TOKEN_PARAMETER, accessToken) })
        .retrieve()
        .body(String::class.java)

    private fun kakaoTokenInfo(accessToken: String): String? = restClient.get()
        .uri(KAKAO_TOKEN_INFO_URL)
        .header(HttpHeaders.AUTHORIZATION, "Bearer $accessToken")
        .retrieve()
        .body(String::class.java)

    private fun exchange(tokenRejected: Set<Int>, claimNames: List<String>, call: () -> String?): AudienceLookup =
        try {
            issued(call(), claimNames)
        } catch (exception: RestClientResponseException) {
            byStatus(exception.statusCode.value(), tokenRejected)
        } catch (exception: Exception) {
            AudienceLookup.Unavailable(exception.javaClass.simpleName)
        }

    private fun byStatus(status: Int, tokenRejected: Set<Int>): AudienceLookup {
        if (status in tokenRejected) return AudienceLookup.TokenRejected(status)
        return AudienceLookup.Unavailable("HTTP_$status")
    }

    private fun issued(body: String?, claimNames: List<String>): AudienceLookup {
        if (body.isNullOrBlank()) return AudienceLookup.Unavailable(EMPTY_BODY)
        val tree = objectMapper.readTree(body)
        if (!tree.isObject) return AudienceLookup.Unavailable(NOT_JSON_OBJECT)
        val claims = claimNames.associateWith { scalarText(tree[it]) }
        if (claims.values.all { it == null }) return AudienceLookup.Unavailable(CLAIM_MISSING)
        return AudienceLookup.Issued(claims)
    }

    private fun scalarText(node: JsonNode?): String? = node?.takeIf { it.isTextual || it.isNumber }?.asText()

    private fun requestFactory(properties: OauthAudienceProperties) =
        RestClientConfig.oauthRequestFactory(properties.effectiveConnectTimeout(), properties.effectiveReadTimeout())

    companion object {
        const val GOOGLE_TOKEN_INFO_URL = "https://oauth2.googleapis.com/tokeninfo"
        const val KAKAO_TOKEN_INFO_URL = "https://kapi.kakao.com/v1/user/access_token_info"
        private const val ACCESS_TOKEN_PARAMETER = "access_token"
        private const val UNSUPPORTED_PROVIDER = "UNSUPPORTED_PROVIDER"
        private const val EMPTY_BODY = "EMPTY_BODY"
        private const val NOT_JSON_OBJECT = "NOT_JSON_OBJECT"
        private const val CLAIM_MISSING = "CLAIM_MISSING"
        private val GOOGLE_CLAIMS = listOf("aud", "azp")
        private val KAKAO_CLAIMS = listOf("app_id")
        private val GOOGLE_TOKEN_REJECTED = setOf(400, 401)
        private val KAKAO_TOKEN_REJECTED = setOf(401)
    }
}
