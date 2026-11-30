package com.example.mykku.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfSystemProperty
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path

@DisplayName("OSIV 끔 실행 전용 클래스를 켜는 조건 - osivOffTest 태스크만 그 시스템 속성을 넘긴다 (ARCH-02)")
class OpenEntityManagerInViewOffRunGateTest {

    @Test
    fun `osivOffTest 태스크만 끔 실행 전용 클래스를 켜는 시스템 속성을 그 조건에 맞는 값으로 넘긴다`() {
        val gate = checkNotNull(OFF_RUN_CLASS.getAnnotation(EnabledIfSystemProperty::class.java)) { GUIDE }
        val script = Files.readString(Path.of("build.gradle.kts"), UTF_8)
        val offTask = script.substringAfter(OFF_TASK_HEADER, "").substringBefore(BLOCK_END)

        assertThat(Regex(gate.matches).matches(ENABLED_VALUE)).`as`(GUIDE).isTrue()
        assertThat(offTask).`as`(GUIDE).contains("systemProperty(\"${gate.named}\", \"$ENABLED_VALUE\")")
        assertThat(script.replace(offTask, "")).`as`(GUIDE).doesNotContain("\"${gate.named}\"")
    }

    private companion object {
        val OFF_RUN_CLASS = OpenEntityManagerInViewOffRunTest::class.java
        const val OFF_TASK_HEADER = "val osivOffTest by tasks.registering(Test::class) {"
        const val BLOCK_END = "\n}\n"
        const val ENABLED_VALUE = "true"
        const val GUIDE = "OpenEntityManagerInViewOffRunTest는 @EnabledIfSystemProperty로 osivOffTest 태스크가 " +
            "넘기는 시스템 속성이 있을 때만 돈다. 이름·값이 어긋나면 끔 실행에서 그 클래스가 소리 없이 건너뛰어진다"
    }
}
