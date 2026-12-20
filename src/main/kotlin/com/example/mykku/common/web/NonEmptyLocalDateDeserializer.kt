package com.example.mykku.common.web

import tools.jackson.core.JsonParser
import tools.jackson.databind.BeanProperty
import tools.jackson.databind.DeserializationContext
import tools.jackson.databind.ValueDeserializer
import tools.jackson.databind.deser.std.StdDeserializer
import tools.jackson.databind.ext.javatime.deser.LocalDateDeserializer
import java.time.LocalDate

class NonEmptyLocalDateDeserializer(
    private val delegate: ValueDeserializer<*> = LocalDateDeserializer.INSTANCE
) : StdDeserializer<LocalDate>(LocalDate::class.java) {

    override fun createContextual(ctxt: DeserializationContext, property: BeanProperty?): ValueDeserializer<*> {
        val type = ctxt.constructType(LocalDate::class.java)
        return NonEmptyLocalDateDeserializer(ctxt.findContextualValueDeserializer(type, property))
    }

    override fun deserialize(p: JsonParser, ctxt: DeserializationContext): LocalDate =
        delegate.deserialize(p, ctxt) as LocalDate? ?: ctxt.reportInputMismatch(this, EMPTY_VALUE)

    private companion object {
        const val EMPTY_VALUE = "빈 배열·빈 문자열은 날짜로 읽지 않습니다"
    }
}
