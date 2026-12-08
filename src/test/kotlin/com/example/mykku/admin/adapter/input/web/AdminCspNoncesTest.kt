package com.example.mykku.admin.adapter.input.web

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class AdminCspNoncesTest {

    @Test
    @DisplayName("대소문자가 섞인 인라인 script 태그도 nonce 목록에 들어가고, nonce가 없으면 null로 잡힌다 (SEC-16)")
    fun `inlineScriptNonces - 대소문자 무시`() {
        val html = "<script nonce=\"$NONCE\">a()</script><SCRIPT>b()</SCRIPT><Script NONCE=\"$NONCE\">c()</Script>" +
            "<script src=\"https://cdn.example/x.js\"></script>"

        assertThat(AdminCspNonces.inlineScriptNonces(html)).containsExactly(NONCE, null, NONCE)
    }

    @Test
    @DisplayName("nonce 없는 대문자 SCRIPT가 있으면 mask가 실패한다 (SEC-16)")
    fun `mask - nonce 없는 대문자 script 거부`() {
        val html = "<meta content=\"script-src &#39;nonce-$NONCE&#39;\">" +
            "<script nonce=\"$NONCE\">a()</script><SCRIPT>b()</SCRIPT>"

        assertThatThrownBy { AdminCspNonces.mask(html) }.isInstanceOf(AssertionError::class.java)
    }

    companion object {
        private const val NONCE = "DqJH-buC6gxxToVWDu_lkA"
    }
}
