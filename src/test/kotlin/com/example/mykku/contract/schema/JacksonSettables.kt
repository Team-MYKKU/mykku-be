package com.example.mykku.contract.schema

import tools.jackson.databind.ObjectMapper
import tools.jackson.databind.deser.CreatorProperty
import tools.jackson.databind.deser.SettableBeanProperty
import tools.jackson.databind.deser.bean.BeanDeserializerBase
import tools.jackson.databind.deser.impl.MethodProperty
import tools.jackson.databind.deser.impl.SetterlessProperty
import tools.jackson.databind.introspect.AnnotatedField

class JacksonSettables(private val mapper: ObjectMapper) {

    fun outsideConstructor(type: Class<*>): Map<String, String> = deserializer(type).properties().asSequence()
        .filterNot { it is CreatorProperty }
        .associate { it.name to "${kindOf(it)} type=${it.type.rawClass.simpleName}" }

    private fun deserializer(type: Class<*>): BeanDeserializerBase {
        val context = mapper._deserializationContext()
        val deserializer = context.findRootValueDeserializer(mapper.constructType(type))
        return checkNotNull(deserializer as? BeanDeserializerBase) {
            "${type.name}의 Jackson 역직렬화기 ${deserializer.javaClass.name}는 요청 DTO 덤프가 해석하지 않습니다"
        }
    }

    private fun kindOf(property: SettableBeanProperty): String = when (property) {
        is MethodProperty -> if (property.member is AnnotatedField) "field" else "setter"
        is SetterlessProperty -> "getter-as-setter"
        else -> property.javaClass.simpleName
    }
}
