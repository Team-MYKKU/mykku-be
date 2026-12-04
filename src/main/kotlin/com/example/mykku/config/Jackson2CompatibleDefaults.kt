package com.example.mykku.config

import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility
import com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL
import tools.jackson.core.StreamReadConstraints
import tools.jackson.core.StreamReadFeature
import tools.jackson.core.StreamWriteConstraints
import tools.jackson.core.json.JsonFactory
import tools.jackson.core.json.JsonFactoryBuilder
import tools.jackson.core.json.JsonWriteFeature
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.MapperFeature
import tools.jackson.databind.SerializationFeature
import tools.jackson.databind.cfg.DateTimeFeature
import tools.jackson.databind.cfg.EnumFeature
import tools.jackson.databind.cfg.JsonNodeFeature
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinFeature
import tools.jackson.module.kotlin.KotlinModule

object Jackson2CompatibleDefaults {

    const val MAX_NESTING_DEPTH = 1000
    const val MAX_STRING_LENGTH = 20_000_000

    fun jsonMapper(): JsonMapper = applyTo(JsonMapper.builder(applyTo(JsonFactory.builder()).build())).build()

    fun endpointJsonMapper(): JsonMapper = applyTo(JsonMapper.builder(applyTo(JsonFactory.builder()).build()))
        .changeDefaultPropertyInclusion { it.withValueInclusion(NON_NULL).withContentInclusion(NON_NULL) }
        .build()

    fun applyTo(builder: JsonFactoryBuilder): JsonFactoryBuilder = builder
        .streamReadConstraints(
            StreamReadConstraints.builder()
                .maxNestingDepth(MAX_NESTING_DEPTH)
                .maxStringLength(MAX_STRING_LENGTH)
                .build()
        )
        .streamWriteConstraints(StreamWriteConstraints.builder().maxNestingDepth(MAX_NESTING_DEPTH).build())

    fun applyTo(builder: JsonMapper.Builder): JsonMapper.Builder =
        visibility(streamFeatures(databindFeatures(builder))).addModule(kotlinModule())

    private fun databindFeatures(builder: JsonMapper.Builder): JsonMapper.Builder = builder
        .disable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY, MapperFeature.FIX_FIELD_NAME_UPPER_CASE_PREFIX)
        .disable(MapperFeature.ALLOW_VOID_VALUED_PROPERTIES)
        .enable(MapperFeature.ALLOW_FINAL_FIELDS_AS_MUTATORS, MapperFeature.USE_GETTERS_AS_SETTERS)
        .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
        .enable(SerializationFeature.FAIL_ON_EMPTY_BEANS, SerializationFeature.FAIL_ON_ORDER_MAP_BY_INCOMPARABLE_KEY)
        .disable(EnumFeature.READ_ENUMS_USING_TO_STRING, EnumFeature.WRITE_ENUMS_USING_TO_STRING)
        .disable(DateTimeFeature.ONE_BASED_MONTHS)
        .enable(DateTimeFeature.WRITE_UTC_AS_OFFSET)
        .enable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)

    private fun streamFeatures(builder: JsonMapper.Builder): JsonMapper.Builder = builder
        .disable(StreamReadFeature.USE_FAST_DOUBLE_PARSER, StreamReadFeature.USE_FAST_BIG_NUMBER_PARSER)
        .disable(JsonWriteFeature.COMBINE_UNICODE_SURROGATES_IN_UTF8)

    private fun visibility(builder: JsonMapper.Builder): JsonMapper.Builder = builder.changeDefaultVisibility {
        it.withCreatorVisibility(Visibility.ANY).withScalarConstructorVisibility(Visibility.ANY)
    }

    private fun kotlinModule(): KotlinModule = KotlinModule.Builder()
        .disable(KotlinFeature.SingletonSupport)
        .disable(KotlinFeature.StrictNullChecks)
        .build()
}
