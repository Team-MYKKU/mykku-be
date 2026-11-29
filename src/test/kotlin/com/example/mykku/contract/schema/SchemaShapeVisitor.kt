package com.example.mykku.contract.schema

import tools.jackson.databind.BeanProperty
import tools.jackson.databind.JavaType
import tools.jackson.databind.SerializationContext
import tools.jackson.databind.introspect.AnnotatedMember
import tools.jackson.databind.jsonFormatVisitors.JsonAnyFormatVisitor
import tools.jackson.databind.jsonFormatVisitors.JsonArrayFormatVisitor
import tools.jackson.databind.jsonFormatVisitors.JsonBooleanFormatVisitor
import tools.jackson.databind.jsonFormatVisitors.JsonFormatVisitable
import tools.jackson.databind.jsonFormatVisitors.JsonFormatVisitorWrapper
import tools.jackson.databind.jsonFormatVisitors.JsonIntegerFormatVisitor
import tools.jackson.databind.jsonFormatVisitors.JsonMapFormatVisitor
import tools.jackson.databind.jsonFormatVisitors.JsonNullFormatVisitor
import tools.jackson.databind.jsonFormatVisitors.JsonNumberFormatVisitor
import tools.jackson.databind.jsonFormatVisitors.JsonObjectFormatVisitor
import tools.jackson.databind.jsonFormatVisitors.JsonStringFormatVisitor
import tools.jackson.databind.jsonFormatVisitors.JsonValueFormat
import tools.jackson.databind.ser.BeanPropertyWriter

data class SchemaChild(
    val name: String,
    val type: JavaType?,
    val visitable: JsonFormatVisitable?,
    val property: BeanProperty?
) {
    val member: AnnotatedMember?
        get() = property?.member

    companion object {
        fun of(property: BeanProperty): SchemaChild =
            SchemaChild(property.name, property.type, (property as? BeanPropertyWriter)?.serializer, property)
    }
}

class SchemaShape {
    var jsonType: String = "unknown"
    val details: MutableList<String> = mutableListOf()
    val properties: MutableList<SchemaChild> = mutableListOf()
    var element: SchemaChild? = null
}

class SchemaShapeVisitor(
    private val shape: SchemaShape,
    context: SerializationContext
) : JsonFormatVisitorWrapper.Base(context) {

    override fun expectObjectFormat(type: JavaType?): JsonObjectFormatVisitor =
        mark("object", PropertyCollector(shape, context))

    override fun expectArrayFormat(type: JavaType?): JsonArrayFormatVisitor =
        mark("array", ElementCollector(shape, context))

    override fun expectMapFormat(type: JavaType?): JsonMapFormatVisitor =
        mark("map", MapValueCollector(shape, context))

    override fun expectStringFormat(type: JavaType?): JsonStringFormatVisitor = mark("string", StringDetails(shape))

    override fun expectNumberFormat(type: JavaType?): JsonNumberFormatVisitor? = mark("number", null)

    override fun expectIntegerFormat(type: JavaType?): JsonIntegerFormatVisitor? = mark("integer", null)

    override fun expectBooleanFormat(type: JavaType?): JsonBooleanFormatVisitor? = mark("boolean", null)

    override fun expectNullFormat(type: JavaType?): JsonNullFormatVisitor? = mark("null", null)

    override fun expectAnyFormat(type: JavaType?): JsonAnyFormatVisitor? = mark("any", null)

    private fun <T> mark(jsonType: String, visitor: T): T {
        shape.jsonType = jsonType
        return visitor
    }
}

private class PropertyCollector(
    private val shape: SchemaShape,
    context: SerializationContext
) : JsonObjectFormatVisitor.Base(context) {

    override fun property(writer: BeanProperty) {
        shape.properties += SchemaChild.of(writer)
    }

    override fun optionalProperty(writer: BeanProperty) {
        shape.properties += SchemaChild.of(writer)
    }

    override fun property(name: String, handler: JsonFormatVisitable?, propertyTypeHint: JavaType?) {
        shape.properties += SchemaChild(name, propertyTypeHint, handler, null)
    }

    override fun optionalProperty(name: String, handler: JsonFormatVisitable?, propertyTypeHint: JavaType?) {
        shape.properties += SchemaChild(name, propertyTypeHint, handler, null)
    }
}

private class ElementCollector(
    private val shape: SchemaShape,
    context: SerializationContext
) : JsonArrayFormatVisitor.Base(context) {

    override fun itemsFormat(handler: JsonFormatVisitable?, elementType: JavaType?) {
        shape.element = SchemaChild(ELEMENT, elementType, handler, null)
    }
}

private class MapValueCollector(
    private val shape: SchemaShape,
    context: SerializationContext
) : JsonMapFormatVisitor.Base(context) {

    override fun valueFormat(handler: JsonFormatVisitable?, valueType: JavaType?) {
        shape.element = SchemaChild(ELEMENT, valueType, handler, null)
    }
}

private class StringDetails(private val shape: SchemaShape) : JsonStringFormatVisitor.Base() {

    override fun format(format: JsonValueFormat?) {
        shape.details += "format=$format"
    }

    override fun enumTypes(enums: MutableSet<String>?) {
        shape.details += "enum=[${enums.orEmpty().joinToString(",")}]"
    }
}

private const val ELEMENT = "element"
