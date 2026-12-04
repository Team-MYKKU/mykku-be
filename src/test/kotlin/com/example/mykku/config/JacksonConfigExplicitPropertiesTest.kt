package com.example.mykku.config

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import tools.jackson.core.StreamReadConstraints
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.MapperFeature
import tools.jackson.databind.json.JsonMapper

@DisplayName("Jackson 2 호환 값은 기본값이고 명시한 spring.jackson.* 설정이 이긴다")
class JacksonConfigExplicitPropertiesTest {

    private val runner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration::class.java))
        .withUserConfiguration(JacksonConfig::class.java)

    @Test
    fun `설정이 없으면 Jackson 2 호환 값이 걸린다`() {
        runner.run { context ->
            val mapper = context.getBean(JsonMapper::class.java)
            val read = mapper.tokenStreamFactory().streamReadConstraints()

            assertThat(mapper.isEnabled(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)).isFalse()
            assertThat(mapper.isEnabled(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)).isFalse()
            assertThat(read.maxNestingDepth).isEqualTo(Jackson2CompatibleDefaults.MAX_NESTING_DEPTH)
            assertThat(read.maxStringLength).isEqualTo(Jackson2CompatibleDefaults.MAX_STRING_LENGTH)
            assertThat(read.maxDocumentLength).isEqualTo(StreamReadConstraints.defaults().maxDocumentLength)
            assertThat(mapper.tokenStreamFactory().streamWriteConstraints().maxNestingDepth)
                .isEqualTo(Jackson2CompatibleDefaults.MAX_NESTING_DEPTH)
        }
    }

    @Test
    fun `명시한 특성 값은 호환 값보다 이긴다`() {
        runner.withPropertyValues(
            "spring.jackson.deserialization.fail-on-trailing-tokens=true",
            "spring.jackson.mapper.sort-properties-alphabetically=true"
        ).run { context ->
            val mapper = context.getBean(JsonMapper::class.java)

            assertThat(mapper.isEnabled(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)).isTrue()
            assertThat(mapper.isEnabled(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)).isTrue()
            assertThat(mapper.isEnabled(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)).isFalse()
        }
    }

    @Test
    fun `명시한 스트림 제약은 남고 명시하지 않은 중첩·문자열 길이만 호환 값이 된다`() {
        runner.withPropertyValues(
            "spring.jackson.factory.constraints.read.max-document-length=1048576",
            "spring.jackson.factory.constraints.read.max-nesting-depth=64",
            "spring.jackson.factory.constraints.write.max-nesting-depth=32"
        ).run { context ->
            val factory = context.getBean(JsonMapper::class.java).tokenStreamFactory()
            val read = factory.streamReadConstraints()

            assertThat(read.maxDocumentLength).isEqualTo(1_048_576L)
            assertThat(read.maxNestingDepth).isEqualTo(64)
            assertThat(read.maxStringLength).isEqualTo(Jackson2CompatibleDefaults.MAX_STRING_LENGTH)
            assertThat(factory.streamWriteConstraints().maxNestingDepth).isEqualTo(32)
        }
    }
}
