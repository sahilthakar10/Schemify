package com.codeint.schemify.property

/**
 * Maps Kotlin/JVM type names to JSON Schema type strings.
 */
enum class PropertyType(val value: String) {
    STRING("string"),
    INT("int"),
    FLOAT("float"),
    BOOLEAN("boolean"),
    COLOR("color"),
    LONG("int"),
    SHORT("int"),
    BYTE("int"),
    DOUBLE("float"),
    CHAR("string"),
    NUMBER("int"),
    JSON_OBJECT("json"),
    ;

    companion object {
        private val typeMap: Map<String, PropertyType> = buildMap {
            put("String", STRING)
            put("Int", INT)
            put("Float", FLOAT)
            put("Boolean", BOOLEAN)
            put("Color", COLOR)
            put("Long", LONG)
            put("Short", SHORT)
            put("Byte", BYTE)
            put("Double", DOUBLE)
            put("Char", CHAR)
            put("Number", NUMBER)
            put("JsonObject", JSON_OBJECT)
        }

        fun isReservedType(typeName: String): String? = typeMap[typeName]?.value

        fun getPropertyType(typeName: String): PropertyType =
            typeMap[typeName]
                ?: throw IllegalArgumentException("Unknown property type: $typeName")
    }
}
