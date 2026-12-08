package com.example.mykku.admin.adapter.input.web

import org.assertj.core.api.Assertions.assertThat

object AdminCspNonces {

    const val MASK = "<NONCE>"
    private val META_NONCE = Regex("&#39;nonce-([A-Za-z0-9_-]{22})&#39;")
    private val NONCE_ATTRIBUTE = Regex("\\snonce=\"([^\"]*)\"", RegexOption.IGNORE_CASE)
    private val INLINE_SCRIPT_TAG = Regex("<script\\b(?![^>]*\\ssrc=)[^>]*>", RegexOption.IGNORE_CASE)

    fun metaNonces(html: String): List<String> = META_NONCE.findAll(html).map { it.groupValues[1] }.toList()

    fun metaNonce(html: String): String {
        val nonces = metaNonces(html)
        assertThat(nonces).`as`("CSP meta의 nonce").hasSize(1)
        return nonces.single()
    }

    fun inlineScriptNonces(html: String): List<String?> {
        return INLINE_SCRIPT_TAG.findAll(html).map { NONCE_ATTRIBUTE.find(it.value)?.groupValues?.get(1) }.toList()
    }

    fun mask(html: String): String {
        val nonce = metaNonce(html)
        assertThat(inlineScriptNonces(html)).`as`("인라인 script nonce").isNotEmpty.containsOnly(nonce)
        assertThat(NONCE_ATTRIBUTE.findAll(html).map { it.groupValues[1] }.toList()).containsOnly(nonce)
        return html.replace("&#39;nonce-$nonce&#39;", "&#39;nonce-$MASK&#39;")
            .replace(" nonce=\"$nonce\"", " nonce=\"$MASK\"")
    }
}
