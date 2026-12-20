package com.example.mykku.config

import org.springframework.beans.factory.config.BeanPostProcessor
import org.springframework.boot.context.properties.bind.Binder
import org.springframework.boot.jackson.autoconfigure.JacksonProperties
import org.springframework.boot.jackson.autoconfigure.JsonFactoryBuilderCustomizer
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.Environment
import tools.jackson.core.StreamReadConstraints
import tools.jackson.core.StreamWriteConstraints
import tools.jackson.databind.json.JsonMapper

/**
 * Boot `JsonMapper`(MVC·`@ExceptionHandler`)에 Jackson 2 호환 값을 기본값으로 건다.
 *
 * 순서 없는 customizer라 Boot 표준 customizer(order 0, `spring.jackson.*`) 뒤에 돈다. 그래서 호환 값을 건 뒤
 * 설정 파일에 명시한 `spring.jackson.*` 특성·가시성을 다시 적용해, 명시한 값이 호환 값보다 이기게 한다.
 * 스트림 제약은 Boot 설정값에서 출발해 명시하지 않은 중첩 깊이·문자열 길이만 Jackson 2 값으로 바꾼다.
 */
@Configuration
class JacksonConfig {

    @Bean
    fun jackson2CompatibleJsonFactoryCustomizer(
        properties: JacksonProperties,
        environment: Environment
    ): JsonFactoryBuilderCustomizer = JsonFactoryBuilderCustomizer { builder ->
        val binder = Binder.get(environment)
        val read = properties.factory.constraints.read
        val write = properties.factory.constraints.write
        builder.streamReadConstraints(readConstraints(binder, read))
        builder.streamWriteConstraints(writeConstraints(binder, write))
    }

    private fun readConstraints(
        binder: Binder,
        read: JacksonProperties.Factory.Constraints.Read
    ): StreamReadConstraints = StreamReadConstraints.builder()
        .maxDocumentLength(read.maxDocumentLength)
        .maxNameLength(read.maxNameLength)
        .maxNestingDepth(
            explicitOr(
                binder, READ_NESTING_KEY, read.maxNestingDepth, Jackson2CompatibleDefaults.MAX_NESTING_DEPTH
            )
        )
        .maxNumberLength(read.maxNumberLength)
        .maxStringLength(
            explicitOr(
                binder, READ_STRING_KEY, read.maxStringLength, Jackson2CompatibleDefaults.MAX_STRING_LENGTH
            )
        )
        .maxTokenCount(read.maxTokenCount)
        .build()

    private fun writeConstraints(
        binder: Binder,
        write: JacksonProperties.Factory.Constraints.Write
    ): StreamWriteConstraints = StreamWriteConstraints.builder()
        .maxNestingDepth(
            explicitOr(
                binder, WRITE_NESTING_KEY, write.maxNestingDepth, Jackson2CompatibleDefaults.MAX_NESTING_DEPTH
            )
        )
        .build()

    @Bean
    fun jackson2CompatibleJsonMapperCustomizer(properties: JacksonProperties): JsonMapperBuilderCustomizer =
        JsonMapperBuilderCustomizer { builder ->
            Jackson2CompatibleDefaults.applyTo(builder)
            reapplyExplicit(builder, properties)
        }

    private fun explicitOr(binder: Binder, key: String, configured: Int, compatible: Int): Int =
        if (binder.bind(key, Int::class.java).isBound) configured else compatible

    /** Boot `AbstractMapperBuilderCustomizer`가 거는 것 중 호환 값과 겹치는 특성·가시성만 같은 방식으로 다시 건다. */
    private fun reapplyExplicit(builder: JsonMapper.Builder, properties: JacksonProperties) {
        properties.deserialization.forEach { (feature, value) -> value?.let { builder.configure(feature, it) } }
        properties.serialization.forEach { (feature, value) -> value?.let { builder.configure(feature, it) } }
        properties.mapper.forEach { (feature, value) -> value?.let { builder.configure(feature, it) } }
        properties.datatype.datetime.forEach { (feature, value) -> value?.let { builder.configure(feature, it) } }
        properties.datatype.enum.forEach { (feature, value) -> value?.let { builder.configure(feature, it) } }
        properties.datatype.jsonNode.forEach { (feature, value) -> value?.let { builder.configure(feature, it) } }
        properties.read.forEach { (feature, value) -> value?.let { builder.configure(feature, it) } }
        properties.write.forEach { (feature, value) -> value?.let { builder.configure(feature, it) } }
        properties.json.read.forEach { (feature, value) -> value?.let { builder.configure(feature, it) } }
        properties.json.write.forEach { (feature, value) -> value?.let { builder.configure(feature, it) } }
        reapplyVisibility(builder, properties)
    }

    private fun reapplyVisibility(builder: JsonMapper.Builder, properties: JacksonProperties) {
        if (properties.visibility.isNotEmpty()) {
            builder.changeDefaultVisibility { checker ->
                properties.visibility.entries.fold(checker) { acc, (accessor, visibility) ->
                    acc.withVisibility(accessor, visibility)
                }
            }
        }
    }

    companion object {
        private const val CONSTRAINTS = "spring.jackson.factory.constraints"
        const val READ_NESTING_KEY = "$CONSTRAINTS.read.max-nesting-depth"
        const val READ_STRING_KEY = "$CONSTRAINTS.read.max-string-length"
        const val WRITE_NESTING_KEY = "$CONSTRAINTS.write.max-nesting-depth"

        @Bean
        @JvmStatic
        fun jackson2CompatibleEndpointJsonMapperPostProcessor(): BeanPostProcessor =
            Jackson2CompatibleEndpointJsonMapperPostProcessor()
    }
}
