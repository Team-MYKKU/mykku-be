package com.example.mykku.auth.support

import com.example.mykku.contract.support.ContractGolden
import com.example.mykku.contract.support.ContractJson
import com.example.mykku.contract.support.JsonMask
import com.example.mykku.contract.support.JsonPath
import com.example.mykku.contract.support.JsonRules
import com.fasterxml.jackson.databind.JsonNode
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.springframework.http.HttpStatus
import java.nio.file.Files

object MobileLoginSuccessGolden {

    private val NEW_USER = ContractGolden.CONTRACT_ROOT
        .resolve("wire/snippets/auth/mobile-login/NEW_USER/http-response.adoc")
    private val VARYING_PATHS = listOf("/data/accessToken", "/data/refreshToken", "/data/member/email")

    fun assertNewMemberResponse(response: Response, expectedEmail: String) {
        val golden = ContractJson.decodeUtf8(Files.readAllBytes(NEW_USER))
        assertThat(response.path<String>("data.member.email")).isEqualTo(expectedEmail)
        assertThat(render(response, goldenBody(golden))).isEqualTo(golden)
    }

    private fun goldenBody(golden: String): JsonNode =
        ContractJson.parse(golden.substringAfter("\n\n").substringBeforeLast("\n----"))

    private fun render(response: Response, golden: JsonNode): String {
        val status = HttpStatus.valueOf(response.statusCode)
        return listOf(
            "[source,http,options=\"nowrap\"]",
            "----",
            "HTTP/1.1 ${status.value()} ${status.reasonPhrase}",
            "Content-Type: ${response.contentType}",
            "",
            ContractJson.render(response.asByteArray(), goldenValues(golden)),
            "----"
        ).joinToString("\n")
    }

    private fun goldenValues(golden: JsonNode): JsonRules = JsonRules(
        VARYING_PATHS.map { path -> JsonMask(path) { JsonPath.select(golden, path).single().asText() } }
    )
}
