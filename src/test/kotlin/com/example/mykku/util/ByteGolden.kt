package com.example.mykku.util

import org.assertj.core.api.Assertions.assertThat
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest

object ByteGolden {
    private const val DIR = "src/test/resources/byte-golden"
    private const val RECORD_ENV = "BYTE_GOLDEN_RECORD"

    fun assertSame(relativePath: String, actual: String) {
        verify(Path.of(DIR, relativePath), lf(actual))
    }

    fun assertSameDigest(relativePath: String, actual: String) {
        verify(Path.of(DIR, "$relativePath.sha256"), sha256(lf(actual)) + "\n")
    }

    private fun verify(path: Path, expected: String) {
        if (System.getenv(RECORD_ENV) == "1") record(path, expected)
        assertThat(expected).isEqualTo(lf(Files.readString(path, UTF_8)))
    }

    private fun lf(text: String): String = text.replace("\r\n", "\n")

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(UTF_8)).joinToString("") { "%02x".format(it) }

    private fun record(path: Path, actual: String) {
        Files.createDirectories(path.parent)
        Files.writeString(path, actual, UTF_8)
        throw AssertionError("$RECORD_ENV=1이라 기준 골든을 다시 썼습니다: $path. 변수 없이 다시 돌려 비교하세요")
    }
}
