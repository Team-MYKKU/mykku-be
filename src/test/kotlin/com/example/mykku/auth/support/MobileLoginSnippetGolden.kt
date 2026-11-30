package com.example.mykku.auth.support

import com.example.mykku.contract.support.ContractGolden
import com.example.mykku.contract.support.ContractJson
import io.restassured.response.Response
import org.assertj.core.api.Assertions.assertThat
import org.springframework.http.HttpStatus
import java.nio.file.Files

object MobileLoginSnippetGolden {

    const val OAUTH_USER_INFO_FAILED = "OAUTH_USER_INFO_FAILED"
    const val OAUTH_SERVER_ERROR = "OAUTH_SERVER_ERROR"
    const val OAUTH_INVALID_TOKEN = "OAUTH_INVALID_TOKEN"
    const val OAUTH_ACCESS_DENIED = "OAUTH_ACCESS_DENIED"

    private val SNIPPETS = ContractGolden.CONTRACT_ROOT.resolve("wire/snippets/auth/mobile-login")

    fun assertResponseMatches(snippet: String, response: Response) {
        val golden = Files.readAllBytes(SNIPPETS.resolve(snippet).resolve("http-response.adoc"))
        assertThat(render(response)).isEqualTo(ContractJson.decodeUtf8(golden))
    }

    private fun render(response: Response): String {
        val status = HttpStatus.valueOf(response.statusCode)
        return listOf(
            "[source,http,options=\"nowrap\"]",
            "----",
            "HTTP/1.1 ${status.value()} ${status.reasonPhrase}",
            "Content-Type: ${response.contentType}",
            "",
            ContractJson.render(response.asByteArray()),
            "----"
        ).joinToString("\n")
    }
}
