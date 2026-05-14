package com.codeint.schemify.processor

import com.codeint.schemify.property.PropertyType
import com.google.devtools.ksp.getDeclaredProperties
import com.google.devtools.ksp.processing.*
import com.google.devtools.ksp.symbol.*

private const val ANNOTATION_DATA_SCHEMA = "com.codeint.schemify.annotations.DataSchema"
private const val ANNOTATION_SCHEMA_FIELD = "com.codeint.schemify.annotations.SchemaField"
private const val ANNOTATION_SCHEMA_INFO = "com.codeint.schemify.annotations.SchemaInfo"
private const val ANNOTATION_SCHEMA_UNION = "com.codeint.schemify.annotations.SchemaUnion"
private const val ANNOTATION_SCHEMA_VARIANT = "com.codeint.schemify.annotations.SchemaVariant"

/**
 * KSP processor that handles `@DataSchema` annotations and generates JSON Schema files.
 */
class SchemifySchemaProcessor(
    private val environment: SymbolProcessorEnvironment,
) : SymbolProcessor {

    private val logger = environment.logger
    private val core = SchemifyProcessorCore(logger)

    // ── internal data classes ──────────────────────────────────────────────

    private data class Property(
        val key: String,
        val type: String,
        val description: String = "",
        val defaultValue: String = "",
        val min: Double = -0.0,
        val max: Double = -0.0,
        val regex: List<String> = emptyList(),
        val deprecated: Boolean = false,
    )

    private data class SchemaInfoData(
        val description: String = "",
    )

    private data class VariantSchemaData(
        val discriminatorValue: String,
        val properties: List<SchemaProperty>,
    )

    // ── open variant index (cross-module @SchemaVariant) ───────────────────

    /** parentFQN -> list of (discriminatorValue, KSClassDeclaration) */
    private val openVariantIndex = mutableMapOf<String, MutableList<Pair<String, KSClassDeclaration>>>()

    // ── processing ─────────────────────────────────────────────────────────

    override fun process(resolver: Resolver): List<KSAnnotated> {
        collectOpenVariants(resolver)

        val symbols = resolver.getSymbolsWithAnnotation(ANNOTATION_DATA_SCHEMA)
        val classes = symbols.filterIsInstance<KSClassDeclaration>().toList()

        if (classes.isEmpty()) return emptyList()

        val schemas = mutableListOf<Map<String, Any>>()

        for (classDecl in classes) {
            try {
                val schema = processDataSchema(classDecl)
                if (schema != null) schemas.add(schema)
            } catch (e: Exception) {
                logger.error("Error processing @DataSchema on ${classDecl.simpleName.asString()}: ${e.message}", classDecl)
            }
        }

        if (schemas.isNotEmpty()) {
            val intermediateDir = environment.options["intermediateDir"] ?: return emptyList()
            val existing = core.readExistingSchemas(intermediateDir)
            val merged = core.mergeIntoList(existing, schemas)
            core.validateNoDuplicateIds(merged)
            core.writeSchemas(intermediateDir, merged)
        }

        return emptyList()
    }

    // ── @SchemaVariant collection ──────────────────────────────────────────

    private fun collectOpenVariants(resolver: Resolver) {
        val variants = resolver.getSymbolsWithAnnotation(ANNOTATION_SCHEMA_VARIANT)
            .filterIsInstance<KSClassDeclaration>()

        for (variantDecl in variants) {
            val ann = variantDecl.findAnnotation(ANNOTATION_SCHEMA_VARIANT) ?: continue
            val type = ann.argString("type")
            val parentRef = ann.argValue("parentClass") as? KSType ?: continue
            val parentFqn = parentRef.declaration.qualifiedName?.asString() ?: continue

            openVariantIndex.getOrPut(parentFqn) { mutableListOf() }
                .add(type to variantDecl)
        }
    }

    // ── main schema building ───────────────────────────────────────────────

    private fun processDataSchema(classDecl: KSClassDeclaration): Map<String, Any>? {
        val dataSchemaAnn = classDecl.findAnnotation(ANNOTATION_DATA_SCHEMA) ?: return null
        val schemaId = dataSchemaAnn.argString("schemaId")
        if (schemaId.isEmpty()) {
            logger.error("@DataSchema requires a non-empty schemaId", classDecl)
            return null
        }

        val infoAnn = classDecl.findAnnotation(ANNOTATION_SCHEMA_INFO)
        val description = infoAnn?.argString("description").orEmpty()

        val properties = core.processClass(classDecl)
        val body: Map<String, Any>

        // Check if class extends a Map type
        val declaration = classDecl as KSDeclaration
        val isMap = classDecl.superTypes.any { superRef ->
            val superDecl = superRef.resolve().declaration
            core.isMapType(superDecl)
        }

        if (isMap) {
            // Find Map supertype args
            val mapSuperType = classDecl.superTypes.firstOrNull { superRef ->
                val superDecl = superRef.resolve().declaration
                core.isMapType(superDecl)
            }
            val mapTypeArgs = mapSuperType?.resolve()?.arguments ?: emptyList()
            val pair = core.processMapTypeArguments(mapTypeArgs)
            body = if (pair != null) {
                val mapBody = core.buildMapSchemaBody(pair.first, pair.second)
                // Merge class properties with map schema
                if (properties.isNotEmpty()) {
                    val merged = mapBody.toMutableMap()
                    val propsMap = mutableMapOf<String, Any>()
                    properties.forEach { prop ->
                        propsMap[prop.key] = core.convertPropertyToSchema(prop)
                    }
                    merged["properties"] = propsMap
                    merged
                } else {
                    mapBody
                }
            } else {
                core.buildPropertiesSchema(properties)
            }
        } else {
            // Check for polymorphic properties
            val hasPolymorphic = hasOpenPolymorphicAnnotation(classDecl)
            if (hasPolymorphic) {
                val polymorphicVariants = buildOpenPolymorphicVariants(classDecl)
                val propsMap = mutableMapOf<String, Any>()
                properties.forEach { prop ->
                    propsMap[prop.key] = core.convertPropertyToSchema(prop)
                }
                body = mutableMapOf<String, Any>(
                    "type" to "object",
                    "properties" to propsMap,
                )
                if (polymorphicVariants.isNotEmpty()) {
                    body["oneOf"] = polymorphicVariants
                }
            } else {
                body = core.buildPropertiesSchema(properties)
            }
        }

        return core.buildSchemaEnvelope(schemaId, body, description)
    }

    // ── polymorphic helpers ────────────────────────────────────────────────

    private fun hasOpenPolymorphicAnnotation(classDecl: KSClassDeclaration): Boolean =
        classDecl.findAnnotation(ANNOTATION_SCHEMA_UNION) != null

    private fun buildOpenPolymorphicVariants(classDecl: KSClassDeclaration): List<Map<String, Any>> {
        val unionAnn = classDecl.findAnnotation(ANNOTATION_SCHEMA_UNION) ?: return emptyList()
        val discriminator = unionAnn.argString("discriminator").ifEmpty { DEFAULT_DISCRIMINATOR }

        val fqn = classDecl.qualifiedName?.asString() ?: return emptyList()
        val variants = openVariantIndex[fqn] ?: return emptyList()

        return variants.map { (type, variantDecl) ->
            core.buildVariantSchema(variantDecl, discriminator, type)
        }
    }

    // ── getSchemaField helper ──────────────────────────────────────────────

    /**
     * Resolves the schema field for a given property declaration.
     * Uses `resolvedType.declaration.simpleName.asString()` to avoid crashes on generics.
     */
    private fun getSchemaField(prop: KSPropertyDeclaration): Property {
        val annotation = prop.annotations.firstOrNull { it.qualifiedName == ANNOTATION_SCHEMA_FIELD }
        val resolvedType = prop.type.resolve()
        val simpleName = resolvedType.declaration.simpleName.asString()

        val key = annotation?.argString("key")?.ifEmpty { null }
            ?: prop.simpleName.asString()

        val explicitType = annotation?.argString("type")?.ifEmpty { null }

        val type: String = when {
            explicitType != null -> explicitType
            PropertyType.isReservedType(simpleName) != null -> PropertyType.isReservedType(simpleName)!!
            simpleName == "List" || simpleName == "Array" -> "array"
            else -> simpleName.lowercase()
        }

        return Property(
            key = key,
            type = type,
            description = annotation?.argString("description").orEmpty(),
            defaultValue = annotation?.argString("defaultValue").orEmpty(),
            min = (annotation?.argValue("min") as? Double) ?: -0.0,
            max = (annotation?.argValue("max") as? Double) ?: -0.0,
            regex = (annotation?.argValue("regex") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
            deprecated = (annotation?.argValue("deprecated") as? Boolean) ?: false,
        )
    }
}

/**
 * Provider for [SchemifySchemaProcessor].
 */
class SchemifySchemaProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor =
        SchemifySchemaProcessor(environment)
}
