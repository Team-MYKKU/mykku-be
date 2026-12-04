package com.example.mykku.contract.schema

import com.fasterxml.jackson.annotation.JsonInclude
import tools.jackson.databind.BeanProperty
import tools.jackson.databind.JavaType
import tools.jackson.databind.SerializationContext
import tools.jackson.databind.ser.BeanPropertyWriter

object PropertyInclusions {

    fun effective(context: SerializationContext, owner: JavaType, property: BeanProperty): JsonInclude.Value {
        val config = context.config
        val perType = JsonInclude.Value.merge(
            context.introspectBeanDescription(owner).findPropertyInclusion(JsonInclude.Value.empty()),
            config.getDefaultPropertyInclusion(owner.rawClass, JsonInclude.Value.empty())
        )
        val defaults = JsonInclude.Value.merge(config.defaultPropertyInclusion, perType)
        val actualType = ((property as? BeanPropertyWriter)?.serializationType ?: property.type).rawClass
        val accessorType = property.member?.rawType ?: property.type.rawClass
        val annotated = property.member?.let { config.annotationIntrospector.findPropertyInclusion(config, it) }
            ?: JsonInclude.Value.empty()
        return config.getDefaultInclusion(actualType, accessorType, defaults).withOverrides(annotated)
    }
}
