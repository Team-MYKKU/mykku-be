package com.example.mykku.config

import com.example.mykku.BaseControllerTest
import com.example.mykku.contract.dump.MvcJackson
import com.example.mykku.email.exception.EmailAuthErrorCode
import io.restassured.RestAssured
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.ResolvableType
import org.springframework.http.MediaType
import org.springframework.mock.http.MockHttpOutputMessage
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter
import tools.jackson.core.JacksonException
import tools.jackson.core.StreamReadFeature
import tools.jackson.core.exc.StreamConstraintsException
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.MapperFeature
import tools.jackson.databind.SerializationFeature
import tools.jackson.databind.exc.InvalidDefinitionException
import tools.jackson.databind.json.JsonMapper
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Month
import java.util.Date

@DisplayName("Jackson 3 MVC 매퍼의 Jackson 2 동작 보존 통합 테스트")
class Jackson2CompatibilityControllerTest : BaseControllerTest() {

    @Autowired
    private lateinit var handlerAdapter: RequestMappingHandlerAdapter

    private val mapper: JsonMapper by lazy { MvcJackson.objectMapper(handlerAdapter) }

    @Test
    fun `프로퍼티는 알파벳순이 아니라 선언 순서로 쓴다`() {
        assertThat(mapper.writeValueAsString(DeclarationOrderProbe(b = 1, a = 2))).isEqualTo("""{"b":1,"a":2}""")
    }

    @Test
    fun `생성자 밖 프로퍼티는 알파벳순이 아니라 필드 선언 순서로 쓴다`() {
        assertThat(mapper.writeValueAsString(FieldOrderProbe(1))).isEqualTo("""{"id":1,"zeta":1,"alpha":2}""")
    }

    @Test
    fun `필드 이름 앞 대문자 보정은 Jackson 2처럼 끈다`() {
        assertThat(mapper.isEnabled(MapperFeature.FIX_FIELD_NAME_UPPER_CASE_PREFIX)).isFalse()
    }

    @Test
    fun `primitive 프로퍼티의 null은 0으로 읽는다`() {
        assertThat(mapper.readValue("""{"value":null}""", PrimitiveProbe::class.java).value).isZero()
    }

    @Test
    fun `값 뒤에 이어지는 토큰은 무시하고 첫 값을 읽는다`() {
        val probe = mapper.readValue("""{"value":"a"} {"value":"b"}""", TextValueProbe::class.java)

        assertThat(probe.value).isEqualTo("a")
    }

    @Test
    fun `enum은 toString이 아니라 상수 이름으로 쓴다`() {
        assertThat(mapper.writeValueAsString(LabeledEnumHolder(LabeledProbeEnum.SECOND)))
            .isEqualTo("""{"value":"SECOND"}""")
    }

    @Test
    fun `enum은 toString 값으로 읽지 않는다`() {
        assertThatThrownBy { mapper.readValue("""{"value":"둘째"}""", LabeledEnumHolder::class.java) }
            .isInstanceOf(JacksonException::class.java)
    }

    @Test
    fun `Void 타입 getter는 프로퍼티로 쓰지 않는다`() {
        assertThat(mapper.writeValueAsString(VoidGetterProbe("n"))).isEqualTo("""{"name":"n"}""")
    }

    @Test
    fun `생성자 밖 final 필드도 요청 값으로 채운다`() {
        val probe = mapper.readValue("""{"id":1,"label":"바뀜"}""", FinalFieldProbe::class.java)

        assertThat(probe.label).isEqualTo("바뀜")
    }

    @Test
    fun `setter 없는 컬렉션 프로퍼티는 getter가 돌려준 컬렉션에 채운다`() {
        val probe = mapper.readValue("""{"id":1,"items":["a"]}""", GetterOnlyCollectionProbe::class.java)

        assertThat(probe.items).containsExactly("a")
    }

    @Test
    fun `애너테이션도 프로퍼티도 없는 객체는 빈 JSON 객체로 쓰지 않고 실패한다`() {
        assertThatThrownBy { mapper.writeValueAsString(Any()) }
            .isInstanceOf(InvalidDefinitionException::class.java)
    }

    @Test
    fun `키 정렬을 켜면 비교할 수 없는 Map 키는 원래 순서로 쓰지 않고 실패한다`() {
        val writer = mapper.writer().with(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)

        assertThatThrownBy { writer.writeValueAsString(mapOf(OpaqueKey(2) to 2, OpaqueKey(1) to 1)) }
            .isInstanceOf(JacksonException::class.java)
    }

    @Test
    fun `숫자로 받은 월은 0부터 센다`() {
        assertThat(mapper.readValue("1", Month::class.java)).isEqualTo(Month.FEBRUARY)
    }

    @Test
    fun `UTC java_util_Date는 Z가 아니라 +00_00 오프셋으로 쓴다`() {
        assertThat(mapper.writeValueAsString(Date(0))).isEqualTo("\"1970-01-01T00:00:00.000+00:00\"")
    }

    @Test
    fun `BigDecimal로 읽은 트리 숫자는 끝자리 0을 지운다`() {
        val tree = mapper.reader().with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).readTree("1.50")

        assertThat(tree.toString()).isEqualTo("1.5")
    }

    @Test
    fun `실수와 큰 수는 빠른 숫자 파서 없이 읽는다`() {
        mapper.createParser("1.5").use { parser ->
            assertThat(parser.isEnabled(StreamReadFeature.USE_FAST_DOUBLE_PARSER)).isFalse()
            assertThat(parser.isEnabled(StreamReadFeature.USE_FAST_BIG_NUMBER_PARSER)).isFalse()
        }
    }

    @Test
    fun `UTF-8 JSON 응답에서 BMP 밖 문자는 서로게이트 쌍 이스케이프로 쓴다`() {
        val message = MockHttpOutputMessage()
        val body = mapOf("v" to "\uD83D\uDE00")

        MvcJackson.converter(handlerAdapter)
            .write(body, ResolvableType.forClass(Map::class.java), MediaType.APPLICATION_JSON, message, null)

        assertThat(message.bodyAsString).isEqualTo("""{"v":"\uD83D\uDE00"}""")
    }

    @Test
    fun `Kotlin private 주 생성자도 creator로 쓴다`() {
        val pair = mapper.readValue("""{"a":"x","b":"y"}""", PrivateConstructorProbe::class.java)
        val scalar = mapper.readValue("""{"value":"x"}""", PrivateScalarConstructorProbe::class.java)

        assertThat(listOf(pair.a, pair.b, scalar.value)).containsExactly("x", "y", "x")
    }

    @Test
    fun `생성자와 단일 인자 생성자의 creator 가시성은 Jackson 2처럼 ANY다`() {
        assertThat(mapper.deserializationConfig().defaultVisibilityChecker.toString())
            .contains("creator=ANY", "scalarConstructor=ANY")
    }

    @Test
    fun `중첩은 1000단계까지 읽고 쓰고 1001단계부터 읽기에 실패한다`() {
        val nested = "[".repeat(MAX_DEPTH) + "]".repeat(MAX_DEPTH)

        assertThat(mapper.writeValueAsString(mapper.readTree(nested))).isEqualTo(nested)
        assertThatThrownBy { mapper.readTree("[$nested]") }.isInstanceOf(StreamConstraintsException::class.java)
    }

    @Test
    fun `문자열 값은 2천만 자까지 읽고 그보다 길면 실패한다`() {
        val limit = "a".repeat(MAX_STRING_LENGTH)

        assertThat(mapper.readTree("\"$limit\"").asString()).hasSize(MAX_STRING_LENGTH)
        assertThatThrownBy { mapper.readTree("\"${limit}a\"") }.isInstanceOf(StreamConstraintsException::class.java)
    }

    @Test
    fun `Kotlin object는 싱글턴을 돌려주지 않고 새 인스턴스로 읽는다`() {
        assertThat(mapper.readValue("{}", SingletonProbe::class.java)).isNotSameAs(SingletonProbe)
    }

    @Test
    fun `null 원소는 non-null 원소 List에도 그대로 받는다`() {
        val probe = mapper.readValue("""{"values":["a",null]}""", NonNullElementsProbe::class.java)

        assertThat(probe.values).containsExactly("a", null)
    }

    @Test
    fun `actuator health 본문은 Jackson 2처럼 status를 groups보다 먼저 쓴다`() {
        val body = RestAssured.given().get(HEALTH_PATH).asString()

        assertThat(body).isEqualTo("""{"status":"UP","groups":["liveness","readiness"]}""")
    }

    @Test
    fun `YAML 요청 본문도 Kotlin DTO로 읽어 같은 JSON 요청과 같은 401 EM201 응답을 낸다`() {
        val response = RestAssured.given()
            .header("Content-Type", "application/yaml")
            .body("email: nobody@example.com\npassword: wrong-password\n".toByteArray(UTF_8))
            .post(LOGIN_PATH)

        assertThat(response.statusCode).isEqualTo(401)
        assertThat(response.jsonPath().getString("code")).isEqualTo(EmailAuthErrorCode.INVALID_EMAIL_OR_PASSWORD.code)
    }

    private companion object {
        const val MAX_DEPTH = 1000
        const val MAX_STRING_LENGTH = 20_000_000
        const val LOGIN_PATH = "/api/v1/email-auth/login"
        const val HEALTH_PATH = "/actuator/health"
    }
}

data class DeclarationOrderProbe(val b: Int, val a: Int)

class FieldOrderProbe(val id: Long) {
    val zeta: Int = 1
    val alpha: Int = 2
}

data class PrimitiveProbe(val value: Long)

data class TextValueProbe(val value: String)

enum class LabeledProbeEnum(private val label: String) {
    FIRST("첫째"),
    SECOND("둘째");

    override fun toString(): String = label
}

data class LabeledEnumHolder(val value: LabeledProbeEnum)

data class VoidGetterProbe(val name: String) {
    val nothing: Void?
        get() = null
}

data class FinalFieldProbe(val id: Long) {
    val label: String = "기본"
}

class GetterOnlyCollectionProbe(val id: Long) {
    private val backing = mutableListOf<String>()

    val items: MutableList<String>
        get() = backing
}

data class OpaqueKey(val id: Int)

class PrivateConstructorProbe private constructor(val a: String, val b: String)

class PrivateScalarConstructorProbe private constructor(val value: String)

object SingletonProbe

data class NonNullElementsProbe(val values: List<String>)
