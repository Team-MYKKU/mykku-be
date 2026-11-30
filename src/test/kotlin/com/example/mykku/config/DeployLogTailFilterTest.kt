package com.example.mykku.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.TimeUnit

@DisplayName("배포 스크립트 헬스체크 시간 초과 로그 - 성공·실패 어느 쪽이든 바인드 값·거부된 값 줄을 빼고 내보낸다 (SEC-11·SEC-03)")
class DeployLogTailFilterTest {

    @TempDir
    lateinit var bin: Path

    @ParameterizedTest(name = "성공 - {0}")
    @ValueSource(strings = [BASH, SH])
    fun `docker logs가 성공하면 민감한 줄을 뺀 나머지만 stdout으로 내고 0으로 끝난다`(shell: String) {
        val result = runWithDocker(shell, MIXED_OUTPUT, status = 0)

        assertThat(result.exitCode).isZero()
        assertThat(result.stdout).isEqualTo(SAFE_LINES)
        assertThat(result.stderr).isEmpty()
    }

    @ParameterizedTest(name = "일부 출력 뒤 실패 - {0}")
    @ValueSource(strings = [BASH, SH])
    fun `docker logs가 일부를 낸 뒤 실패해도 민감한 줄을 뺀 나머지만 stderr로 내고 같은 종료 코드로 끝난다`(shell: String) {
        val result = runWithDocker(shell, MIXED_OUTPUT, status = FAILED_STATUS)

        assertThat(result.exitCode).isEqualTo(FAILED_STATUS)
        assertThat(result.stderr).isEqualTo(SAFE_LINES)
        assertThat(result.stdout).isEmpty()
    }

    @ParameterizedTest(name = "모두 민감 - {0}")
    @ValueSource(strings = [BASH, SH])
    fun `모든 줄이 민감하면 아무것도 내지 않고 0으로 끝난다`(shell: String) {
        val result = runWithDocker(shell, SENSITIVE_ONLY, status = 0)

        assertThat(result.exitCode).isZero()
        assertThat(result.stdout).isEmpty()
        assertThat(result.stderr).isEmpty()
    }

    private fun runWithDocker(shell: String, output: String, status: Int): Outcome {
        writeFakeDocker()
        val process = ProcessBuilder(shell, "-c", logFunctions() + "\nprint_app_log_tail || exit $?")
            .apply { environment()["PATH"] = "$bin:${System.getenv("PATH")}" }
            .apply { environment()["FAKE_DOCKER_OUTPUT"] = output }
            .apply { environment()["FAKE_DOCKER_STATUS"] = status.toString() }
            .start()
        check(process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) { "셸이 ${TIMEOUT_SECONDS}초 안에 끝나지 않았습니다" }
        val stdout = process.inputStream.bufferedReader().readText()
        val stderr = process.errorStream.bufferedReader().readText()
        return Outcome(process.exitValue(), stdout, stderr)
    }

    private fun writeFakeDocker() {
        val docker = bin.resolve("docker")
        Files.writeString(docker, FAKE_DOCKER)
        docker.toFile().setExecutable(true)
    }

    private fun logFunctions(): String {
        val script = Files.readString(Paths.get(DEPLOY_SCRIPT))
        return FUNCTIONS.joinToString("\n") { name -> functionOf(script, name) }
    }

    private fun functionOf(script: String, name: String): String {
        val start = script.indexOf("$name() {")
        check(start >= 0) { "$DEPLOY_SCRIPT 에 $name 함수가 없습니다" }
        val end = script.indexOf("\n}\n", start)
        return script.substring(start, end + 2)
    }

    private data class Outcome(val exitCode: Int, val stdout: String, val stderr: String)

    private companion object {
        const val BASH = "bash"
        const val SH = "sh"
        const val DEPLOY_SCRIPT = "scripts/dev/replace-new-version.sh"
        const val FAILED_STATUS = 3
        const val TIMEOUT_SECONDS = 10L
        val FUNCTIONS = listOf("filter_app_log", "print_app_log_tail")
        const val SAFE_LINES = "Started MykkuApplication in 9.1 seconds\nHikariPool-1 - Start completed.\n"
        const val MIXED_OUTPUT = "Started MykkuApplication in 9.1 seconds\n" +
            "binding parameter (1:VARCHAR) <- [victim@example.com]\n" +
            "HikariPool-1 - Start completed.\n" +
            "Field error in object 'signupRequest': rejected value [Secret1234]"
        const val SENSITIVE_ONLY = "binding parameter (1:VARCHAR) <- [victim@example.com]\n" +
            "Field error in object 'signupRequest': rejected value [Secret1234]"
        const val FAKE_DOCKER = "#!/bin/sh\nprintf '%s\\n' \"\$FAKE_DOCKER_OUTPUT\"\nexit \"\$FAKE_DOCKER_STATUS\"\n"
    }
}
