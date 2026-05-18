package com.codeint.schemify.processor

import com.codeint.schemify.property.PropertyType
import com.google.devtools.ksp.getDeclaredProperties
import com.google.devtools.ksp.processing.KSPLogger
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.symbol.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

// ──────────────────────────────── constants ────────────────────────────────

internal const val SCHEMAS_FILE = "schemify_schemas"
internal const val DEFAULT_DISCRIMINATOR = "type"

private const val ANNOTATION_SCHEMA_FIELD = "com.codeint.schemify.annotations.SchemaField"
private const val ANNOTATION_DATA_SCHEMA = "com.codeint.schemify.annotations.DataSchema"
private const val ANNOTATION_SCHEMA_INFO = "com.codeint.schemify.annotations.SchemaInfo"
private const val ANNOTATION_SCHEMA_UNION = "com.codeint.schemify.annotations.SchemaUnion"
private const val ANNOTATION_SCHEMA_VARIANT = "com.codeint.schemify.annotations.SchemaVariant"

// ──────────────────────────────── data classes ─────────────────────────────

data class SchemaProperty(
    val key: String,
    val type: String,
    val isRequired: Boolean = true,
    val description: String = "",
    val defaultValue: String = "",
    val min: Double = -0.0,
    val max: Double = -0.0,
    val regex: List<String> = emptyList(),
    val deprecated: Boolean = false,
    val isEnum: Boolean = false,
    val enumValues: List<String> = emptyList(),
    val isArray: Boolean = false,
    val arrayItemType: String = "",
    val isObject: Boolean = false,
    val objectProperties: List<SchemaProperty> = emptyList(),
    val isMap: Boolean = false,
    val mapValueType: String = "",
    val mapValueProperties: List<SchemaProperty> = emptyList(),
    /** When set, this property should emit `"$ref": "<value>"` instead of inline schema. */
    val ref: String? = null,
    /** When set on an array, items should emit `"$ref": "<value>"` instead of inline schema. */
    val arrayItemRef: String? = null,
)

data class VariantSchema(
    val discriminatorValue: String,
    val properties: List<SchemaProperty>,
)

// ──────────────────────────────── KSP helpers ──────────────────────────────

internal val KSAnnotation.qualifiedName: String?
    get() = annotationType.resolve().declaration.qualifiedName?.asString()

internal fun KSAnnotation.argValue(name: String): Any? =
    arguments.firstOrNull { it.name?.asString() == name }?.value

internal fun KSAnnotation.argString(name: String): String =
    (argValue(name) as? String).orEmpty()

internal fun KSClassDeclaration.findAnnotation(fqn: String): KSAnnotation? =
    annotations.firstOrNull { it.qualifiedName == fqn }

internal fun KSClassDeclaration.enumEntries(): List<String> =
    declarations
        .filterIsInstance<KSClassDeclaration>()
        .filter { it.classKind == ClassKind.ENUM_ENTRY }
        .map { it.simpleName.asString() }
        .toList()

// ──────────────────────────────── core processor ───────────────────────────

class SchemifyProcessorCore(
    private val logger: KSPLogger,
) {

    private val gson = Gson()

    /**
     * Tracks classes currently being processed to detect and break cyclic references.
     * When a cycle is detected, the processor emits a `$ref` instead of recursing.
     */
    private val visiting = mutableSetOf<String>()

    // ── property extraction ────────────────────────────────────────────────

    /**
     * Reads @SchemaField annotation from a property and returns a [SchemaProperty].
     * Falls back to inferred type if annotation is absent.
     */
    fun processProperty(prop: KSPropertyDeclaration): SchemaProperty {
        val annotation = prop.annotations.firstOrNull { it.qualifiedName == ANNOTATION_SCHEMA_FIELD }
        val resolvedType = prop.type.resolve()
        val simpleName = resolvedType.declaration.simpleName.asString()

        val key = annotation?.argString("key")?.ifEmpty { null }
            ?: prop.simpleName.asString()

        val explicitType = annotation?.argString("type")?.ifEmpty { null }

        val description = annotation?.argString("description").orEmpty()
        val defaultValue = annotation?.argString("defaultValue").orEmpty()
        val min = (annotation?.argValue("min") as? Double) ?: -0.0
        val max = (annotation?.argValue("max") as? Double) ?: -0.0
        @Suppress("UNCHECKED_CAST")
        val regex = (annotation?.argValue("regex") as? List<String>) ?: emptyList()
        val deprecated = (annotation?.argValue("deprecated") as? Boolean) ?: false

        return buildProperty(
            key = key,
            explicitType = explicitType,
            resolvedType = resolvedType,
            simpleName = simpleName,
            description = description,
            defaultValue = defaultValue,
            min = min,
            max = max,
            regex = regex,
            deprecated = deprecated,
        ).copy(isRequired = !resolvedType.isMarkedNullable)
    }

    /**
     * Processes all properties of a class (including inherited) and returns a list of [SchemaProperty].
     * Uses a visited set to detect cycles — if a class is already being processed,
     * returns empty to break the recursion (callers should check for `$ref` instead).
     */
    fun processClass(decl: KSClassDeclaration): List<SchemaProperty> {
        val fqn = decl.qualifiedName?.asString() ?: return emptyList()
        if (!visiting.add(fqn)) {
            // Cycle detected — caller should handle via $ref
            return emptyList()
        }
        try {
            return decl.getAllProperties().map { processProperty(it) }.toList()
        } finally {
            visiting.remove(fqn)
        }
    }

    // ── Map helpers ────────────────────────────────────────────────────────

    fun isMapType(declaration: KSDeclaration): Boolean {
        val name = declaration.simpleName.asString()
        if (name == "Map" || name == "MutableMap" || name == "HashMap" || name == "LinkedHashMap") return true
        if (declaration is KSClassDeclaration) {
            return declaration.superTypes.any { superRef ->
                val superDecl = superRef.resolve().declaration
                isMapType(superDecl)
            }
        }
        return false
    }

    fun processMapTypeArguments(typeArgs: List<KSTypeArgument>): Pair<SchemaProperty, SchemaProperty>? {
        if (typeArgs.size < 2) return null
        val keyType = typeArgs[0].type?.resolve() ?: return null
        val valueType = typeArgs[1].type?.resolve() ?: return null

        val keyName = keyType.declaration.simpleName.asString()
        val valueName = valueType.declaration.simpleName.asString()

        val keyProp = SchemaProperty(
            key = "key",
            type = PropertyType.isReservedType(keyName) ?: "string",
        )

        val valueProp = buildProperty(
            key = "value",
            explicitType = null,
            resolvedType = valueType,
            simpleName = valueName,
        )

        return keyProp to valueProp
    }

    // ── schema building ────────────────────────────────────────────────────

    fun convertPropertyToSchema(prop: SchemaProperty): Map<String, Any> {
        val map = mutableMapOf<String, Any>()

        // $ref takes precedence — emit reference instead of inline schema
        if (prop.ref != null) {
            return mapOf("\$ref" to prop.ref)
        }

        when {
            prop.isEnum -> {
                map["type"] = "string"
                map["enum"] = prop.enumValues
            }
            prop.isArray -> {
                map["type"] = "array"
                if (prop.arrayItemRef != null) {
                    // Array of $ref items (e.g. List<UIComponent> where UIComponent has @SchemaUnion)
                    map["items"] = mapOf("\$ref" to prop.arrayItemRef)
                } else {
                    val itemType = PropertyType.isReservedType(prop.arrayItemType)
                    if (itemType != null) {
                        map["items"] = mapOf("type" to mapToJsonSchemaType(itemType))
                    } else if (prop.objectProperties.isNotEmpty()) {
                        val nested = mutableMapOf<String, Any>("type" to "object")
                        val props = mutableMapOf<String, Any>()
                        val req = mutableListOf<String>()
                        prop.objectProperties.forEach { child ->
                            props[child.key] = convertPropertyToSchema(child)
                            if (child.isRequired) req.add(child.key)
                        }
                        nested["properties"] = props
                        if (req.isNotEmpty()) nested["required"] = req
                        map["items"] = nested
                    } else {
                        map["items"] = mapOf("type" to mapToJsonSchemaType(prop.arrayItemType))
                    }
                }
            }
            prop.isMap -> {
                map["type"] = "object"
                val valueType = PropertyType.isReservedType(prop.mapValueType)
                if (valueType != null) {
                    map["additionalProperties"] = mapOf("type" to mapToJsonSchemaType(valueType))
                } else if (prop.mapValueProperties.isNotEmpty()) {
                    val nested = mutableMapOf<String, Any>("type" to "object")
                    val props = mutableMapOf<String, Any>()
                    prop.mapValueProperties.forEach { child ->
                        props[child.key] = convertPropertyToSchema(child)
                    }
                    nested["properties"] = props
                    map["additionalProperties"] = nested
                } else {
                    map["additionalProperties"] = mapOf("type" to mapToJsonSchemaType(prop.mapValueType))
                }
            }
            prop.isObject -> {
                map["type"] = "object"
                val props = mutableMapOf<String, Any>()
                val req = mutableListOf<String>()
                prop.objectProperties.forEach { child ->
                    props[child.key] = convertPropertyToSchema(child)
                    if (child.isRequired) req.add(child.key)
                }
                map["properties"] = props
                if (req.isNotEmpty()) map["required"] = req
            }
            else -> {
                map["type"] = mapToJsonSchemaType(prop.type)
            }
        }

        if (prop.description.isNotEmpty()) map["description"] = prop.description
        if (prop.defaultValue.isNotEmpty()) map["default"] = prop.defaultValue
        if (prop.min != -0.0 && prop.min != 0.0) map["minimum"] = prop.min
        if (prop.max != -0.0 && prop.max != 0.0) map["maximum"] = prop.max
        if (prop.regex.isNotEmpty()) map["pattern"] = prop.regex.first()
        if (prop.deprecated) map["deprecated"] = true

        return map
    }

    fun buildVariantSchema(
        variantDecl: KSClassDeclaration,
        discriminator: String,
        discriminatorValue: String,
    ): Map<String, Any> {
        val properties = processClass(variantDecl)
        return buildOneOfVariantEntry(properties, discriminator, discriminatorValue)
    }

    fun buildPropertiesSchema(properties: List<SchemaProperty>): Map<String, Any> {
        val propsMap = mutableMapOf<String, Any>()
        val required = mutableListOf<String>()
        properties.forEach { prop ->
            propsMap[prop.key] = convertPropertyToSchema(prop)
            if (prop.isRequired) required.add(prop.key)
        }
        val result = mutableMapOf<String, Any>(
            "type" to "object",
            "properties" to propsMap,
        )
        if (required.isNotEmpty()) result["required"] = required
        result["additionalProperties"] = false
        return result
    }

    fun buildMapSchemaBody(keyProp: SchemaProperty, valueProp: SchemaProperty): Map<String, Any> {
        return mapOf(
            "type" to "object",
            "additionalProperties" to convertPropertyToSchema(valueProp),
        )
    }

    fun buildSchemaEnvelope(
        schemaId: String,
        body: Map<String, Any>,
        description: String = "",
    ): Map<String, Any> {
        val schemaDefinition = mutableMapOf<String, Any>(
            "\$id" to "#$schemaId",
            "\$schema" to "https://json-schema.org/draft/2020-12/schema",
        )
        schemaDefinition.putAll(body)

        val metaData = mutableMapOf<String, Any>()
        if (description.isNotEmpty()) {
            metaData["description"] = description
        }

        return mapOf(
            "schemaId" to schemaId,
            "schemaDefinition" to schemaDefinition,
            "status" to "APPROVED",
            "associatedKeys" to emptyList<String>(),
            "metaData" to metaData,
        )
    }

    fun mapToJsonSchemaType(type: String): String = when (type) {
        "string", "color" -> "string"
        "int", "long", "short", "byte", "number" -> "integer"
        "float", "double" -> "number"
        "boolean" -> "boolean"
        "json" -> "object"
        else -> type
    }

    // ── file I/O ───────────────────────────────────────────────────────────

    fun readExistingSchemas(intermediateDir: String): MutableList<Map<String, Any>> {
        val file = File(intermediateDir, "$SCHEMAS_FILE.json")
        if (!file.exists()) return mutableListOf()
        return try {
            val type = object : TypeToken<MutableList<Map<String, Any>>>() {}.type
            gson.fromJson(file.readText(), type) ?: mutableListOf()
        } catch (e: Exception) {
            logger.warn("Failed to read existing schemas: ${e.message}")
            mutableListOf()
        }
    }

    fun writeSchemas(intermediateDir: String, schemas: List<Map<String, Any>>) {
        val dir = File(intermediateDir)
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "$SCHEMAS_FILE.json")
        file.writeText(gson.toJson(schemas))
    }

    fun mergeIntoList(
        existing: MutableList<Map<String, Any>>,
        newEntries: List<Map<String, Any>>,
    ): MutableList<Map<String, Any>> {
        val byId = existing.associateBy { it["schemaId"] as? String }.toMutableMap()
        newEntries.forEach { entry ->
            val id = entry["schemaId"] as? String ?: return@forEach
            byId[id] = entry
        }
        return byId.values.toMutableList()
    }

    fun validateNoDuplicateIds(schemas: List<Map<String, Any>>) {
        val ids = schemas.mapNotNull { it["schemaId"] as? String }
        val duplicates = ids.groupBy { it }.filter { it.value.size > 1 }.keys
        if (duplicates.isNotEmpty()) {
            logger.error("Duplicate schema IDs found: $duplicates")
        }
    }

    // ── internal ───────────────────────────────────────────────────────────

    /**
     * Returns the `schemaId` from `@SchemaUnion` if the class has one, or null.
     */
    private fun getSchemaUnionId(decl: KSClassDeclaration): String? {
        val ann = decl.findAnnotation(ANNOTATION_SCHEMA_UNION) ?: return null
        return ann.argString("schemaId").ifEmpty { null }
    }

    private fun buildProperty(
        key: String,
        explicitType: String?,
        resolvedType: KSType,
        simpleName: String,
        description: String = "",
        defaultValue: String = "",
        min: Double = -0.0,
        max: Double = -0.0,
        regex: List<String> = emptyList(),
        deprecated: Boolean = false,
    ): SchemaProperty {
        val declaration = resolvedType.declaration

        // List / Array
        if (simpleName == "List" || simpleName == "Array" || simpleName == "ArrayList") {
            val itemArg = resolvedType.arguments.firstOrNull()?.type?.resolve()
            val itemName = itemArg?.declaration?.simpleName?.asString() ?: "string"
            val itemDecl = itemArg?.declaration

            // Check if array item has @SchemaUnion → emit $ref for items
            if (itemDecl is KSClassDeclaration) {
                val unionId = getSchemaUnionId(itemDecl)
                if (unionId != null) {
                    return SchemaProperty(
                        key = key,
                        type = "array",
                        description = description,
                        defaultValue = defaultValue,
                        min = min, max = max,
                        regex = regex,
                        deprecated = deprecated,
                        isArray = true,
                        arrayItemType = itemName,
                        arrayItemRef = "#$unionId",
                    )
                }
            }

            // Check if array item is enum
            if (itemDecl is KSClassDeclaration && itemDecl.classKind == ClassKind.ENUM_CLASS) {
                return SchemaProperty(
                    key = key,
                    type = "array",
                    description = description,
                    defaultValue = defaultValue,
                    min = min, max = max,
                    regex = regex,
                    deprecated = deprecated,
                    isArray = true,
                    arrayItemType = "string",
                    isEnum = false,
                    enumValues = itemDecl.enumEntries(),
                )
            }

            // Check if array item is a nested object
            val itemReserved = PropertyType.isReservedType(itemName)
            if (itemReserved == null && itemDecl is KSClassDeclaration && itemDecl.classKind == ClassKind.CLASS) {
                val nested = processClass(itemDecl)
                return SchemaProperty(
                    key = key,
                    type = "array",
                    description = description,
                    defaultValue = defaultValue,
                    min = min, max = max,
                    regex = regex,
                    deprecated = deprecated,
                    isArray = true,
                    arrayItemType = itemName,
                    objectProperties = nested,
                )
            }

            return SchemaProperty(
                key = key,
                type = "array",
                description = description,
                defaultValue = defaultValue,
                min = min, max = max,
                regex = regex,
                deprecated = deprecated,
                isArray = true,
                arrayItemType = itemReserved ?: itemName,
            )
        }

        // Map
        if (declaration is KSClassDeclaration && isMapType(declaration)) {
            val pair = processMapTypeArguments(resolvedType.arguments)
            return SchemaProperty(
                key = key,
                type = "object",
                description = description,
                defaultValue = defaultValue,
                min = min, max = max,
                regex = regex,
                deprecated = deprecated,
                isMap = true,
                mapValueType = pair?.second?.type ?: "string",
                mapValueProperties = if (pair?.second?.isObject == true) pair.second.objectProperties else emptyList(),
            )
        }

        // Enum
        if (declaration is KSClassDeclaration && declaration.classKind == ClassKind.ENUM_CLASS) {
            return SchemaProperty(
                key = key,
                type = explicitType ?: "string",
                description = description,
                defaultValue = defaultValue,
                min = min, max = max,
                regex = regex,
                deprecated = deprecated,
                isEnum = true,
                enumValues = declaration.enumEntries(),
            )
        }

        // Check if type has @SchemaUnion → emit $ref
        if (declaration is KSClassDeclaration) {
            val unionId = getSchemaUnionId(declaration)
            if (unionId != null) {
                return SchemaProperty(
                    key = key,
                    type = "object",
                    description = description,
                    defaultValue = defaultValue,
                    min = min, max = max,
                    regex = regex,
                    deprecated = deprecated,
                    ref = "#$unionId",
                )
            }
        }

        // Nested object (with cycle detection via visiting set)
        val reserved = explicitType ?: PropertyType.isReservedType(simpleName)
        if (reserved == null && declaration is KSClassDeclaration && declaration.classKind == ClassKind.CLASS) {
            val nested = processClass(declaration)
            return SchemaProperty(
                key = key,
                type = "object",
                description = description,
                defaultValue = defaultValue,
                min = min, max = max,
                regex = regex,
                deprecated = deprecated,
                isObject = true,
                objectProperties = nested,
            )
        }

        // Primitive / reserved
        return SchemaProperty(
            key = key,
            type = reserved ?: explicitType ?: simpleName.lowercase(),
            description = description,
            defaultValue = defaultValue,
            min = min, max = max,
            regex = regex,
            deprecated = deprecated,
        )
    }

    private fun buildOneOfVariantEntry(
        properties: List<SchemaProperty>,
        discriminator: String,
        discriminatorValue: String,
    ): Map<String, Any> {
        val propsMap = mutableMapOf<String, Any>()
        propsMap[discriminator] = mapOf("const" to discriminatorValue)
        properties.forEach { prop ->
            propsMap[prop.key] = convertPropertyToSchema(prop)
        }
        val required = mutableListOf(discriminator)
        required.addAll(properties.filter { it.isRequired }.map { it.key })

        return mapOf(
            "properties" to propsMap,
            "required" to required,
        )
    }
}
