package com.example.mykku.contract.jackson

import com.example.mykku.contract.dump.DumpSections
import tools.jackson.core.JsonEncoding
import tools.jackson.core.StreamReadFeature
import tools.jackson.core.StreamWriteFeature
import tools.jackson.core.TokenStreamFactory
import tools.jackson.core.json.JsonGeneratorBase
import tools.jackson.core.json.JsonParserBase
import tools.jackson.core.json.JsonReadFeature
import tools.jackson.core.json.JsonWriteFeature
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.MapperFeature
import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.SerializationFeature
import tools.jackson.databind.cfg.CoercionInputShape
import tools.jackson.databind.cfg.DatatypeFeature
import tools.jackson.databind.cfg.DateTimeFeature
import tools.jackson.databind.cfg.EnumFeature
import tools.jackson.databind.cfg.JsonNodeFeature
import tools.jackson.databind.type.LogicalType
import tools.jackson.module.kotlin.KotlinModule
import java.io.ByteArrayOutputStream

class JacksonConfigDump(private val mapper: ObjectMapper) {

    private val serialization = mapper.serializationConfig()
    private val deserialization = mapper.deserializationConfig()

    fun render(): String = listOf(
        section("라이브러리 버전", versions()),
        section("등록 모듈", mapper.registeredModules().map { moduleId(it.registrationId) }.sorted()),
        section("포함 규칙·명명·날짜", settings()),
        section("SerializationFeature", features(JacksonFeatureNames.SERIALIZATION, SerializationFeature.entries)),
        section("DeserializationFeature", features(JacksonFeatureNames.DESERIALIZATION, DESERIALIZATION_FEATURES)),
        section("MapperFeature", features(JacksonFeatureNames.MAPPER, MapperFeature.entries)),
        section("JsonParser.Feature(실제 파서)", parserFeatures()),
        section("JsonGenerator.Feature(실제 생성기)", generatorFeatures()),
        section("JsonFactory.Feature", features(JacksonFeatureNames.FACTORY, TokenStreamFactory.Feature.entries)),
        section("DatatypeFeature", datatypeFeatures()),
        section("강제 변환(LogicalType × 입력 형태)", coercions()),
        section("스트림 제약", streamConstraints())
    ).joinToString("\n")

    private fun versions(): List<String> = listOf(
        "jackson-core ${mapper.tokenStreamFactory().version()}",
        "jackson-databind ${mapper.version()}",
        "jackson-module-kotlin ${KotlinModule.Builder().build().version()}",
        "jackson-datatype-jsr310 jackson-databind ${mapper.version()}에 포함",
        "jackson-datatype-jdk8 jackson-databind ${mapper.version()}에 포함",
        "jackson-module-parameter-names jackson-databind ${mapper.version()}에 포함"
    )

    private fun settings(): List<String> = listOf(
        "default-property-inclusion=${serialization.defaultPropertyInclusion}",
        "property-naming-strategy=${serialization.propertyNamingStrategy?.javaClass?.name ?: "null"}",
        "date-format=${serialization.dateFormat?.javaClass?.name ?: "null"}",
        "time-zone=${serialization.timeZone.id}",
        "explicit-time-zone=${serialization.hasExplicitTimeZone()}",
        "serialization-visibility=${serialization.defaultVisibilityChecker}",
        "deserialization-visibility=${deserialization.defaultVisibilityChecker}",
        "default-setter-info=${deserialization.defaultNullHandling}",
        "default-mergeable=${deserialization.defaultMergeable}",
        "annotation-introspectors=${serialization.annotationIntrospector.allIntrospectors().map { it.javaClass.name }}"
    )

    private fun parserFeatures(): List<String> = mapper.createParser("{}").use { parser ->
        features(JacksonFeatureNames.PARSER, StreamReadFeature.entries + JsonReadFeature.entries) {
            parserState(parser as JsonParserBase, it)
        }
    }

    private fun generatorFeatures(): List<String> =
        mapper.createGenerator(ByteArrayOutputStream(), JsonEncoding.UTF8).use { generator ->
            features(JacksonFeatureNames.GENERATOR, StreamWriteFeature.entries + JsonWriteFeature.entries) {
                generatorState(generator as JsonGeneratorBase, it)
            }
        }

    private fun datatypeFeatures(): List<String> {
        val mapped = JacksonFeatureNames.ALL.mapNotNull { it.second }.toSet()
        val features: List<DatatypeFeature> = EnumFeature.entries + JsonNodeFeature.entries + DateTimeFeature.entries
        return features.filterNot { it in mapped }.map { "${labelOf(it)}=${serialization.isEnabled(it)}" }
    }

    private fun features(names: List<Pair<String, Any?>>, own: List<Any>, state: (Any) -> Boolean = ::stateOf) =
        names.map { (name, feature) -> "$name=${feature?.let(state) ?: REMOVED}" } +
            own.filterNot { feature -> names.any { it.second == feature } }.map { "${labelOf(it)}=${state(it)}" }

    private fun stateOf(feature: Any): Boolean = when (feature) {
        is SerializationFeature -> serialization.isEnabled(feature)
        is DeserializationFeature -> deserialization.isEnabled(feature)
        is MapperFeature -> serialization.isEnabled(feature)
        is DatatypeFeature -> serialization.isEnabled(feature)
        is StreamWriteFeature -> serialization.isEnabled(feature)
        is TokenStreamFactory.Feature -> mapper.tokenStreamFactory().isEnabled(feature)
        else -> error("덤프가 모르는 Jackson 특성: $feature")
    }

    private fun parserState(parser: JsonParserBase, feature: Any): Boolean = when (feature) {
        is StreamReadFeature -> parser.isEnabled(feature)
        is JsonReadFeature -> parser.isEnabled(feature)
        else -> error("덤프가 모르는 파서 특성: $feature")
    }

    private fun generatorState(generator: JsonGeneratorBase, feature: Any): Boolean = when (feature) {
        is StreamWriteFeature -> generator.isEnabled(feature)
        is JsonWriteFeature -> generator.isEnabled(feature)
        else -> error("덤프가 모르는 생성기 특성: $feature")
    }

    private fun labelOf(feature: Any): String = "${feature.javaClass.simpleName}.$feature"

    private fun coercions(): List<String> = LogicalType.entries.map { type ->
        val actions = CoercionInputShape.entries.map { "${it.name}=${coercion(type, it)}" }
        "${type.name}: ${actions.joinToString(" ")}"
    }

    private fun coercion(type: LogicalType, shape: CoercionInputShape): String =
        deserialization.findCoercionAction(type, null, shape).name

    private fun streamConstraints(): List<String> {
        val read = mapper.tokenStreamFactory().streamReadConstraints()
        val write = mapper.tokenStreamFactory().streamWriteConstraints()
        return listOf(
            "read.max-nesting-depth=${read.maxNestingDepth}",
            "read.max-document-length=${read.maxDocumentLength}",
            "read.max-token-count=${read.maxTokenCount}",
            "read.max-number-length=${read.maxNumberLength}",
            "read.max-string-length=${read.maxStringLength}",
            "read.max-name-length=${read.maxNameLength}",
            "write.max-nesting-depth=${write.maxNestingDepth}"
        )
    }

    private fun moduleId(id: Any): String = id.toString().replace(GENERATED_MODULE_NAME, "SimpleModule-(자동 번호)")

    private fun section(title: String, lines: List<String>): String = DumpSections.render(title, lines)

    private companion object {
        const val REMOVED = "없음(Jackson 3)"
        val DESERIALIZATION_FEATURES: List<Any> = DeserializationFeature.entries
        val GENERATED_MODULE_NAME = Regex("^SimpleModule-\\d+$")
    }
}
