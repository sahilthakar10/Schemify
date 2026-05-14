package com.codeint.schemify.processor

import com.google.devtools.ksp.processing.*
import com.google.devtools.ksp.symbol.*

private const val ANNOTATION_SCHEMA_UNION = "com.codeint.schemify.annotations.SchemaUnion"
private const val ANNOTATION_SCHEMA_VARIANT = "com.codeint.schemify.annotations.SchemaVariant"

/**
 * KSP processor that handles `@SchemaVariant` for cross-module polymorphism.
 *
 * Variants declared in upper modules point back to a `@SchemaUnion`-annotated base
 * in a lower module. This processor builds the oneOf entries and merges them into
 * the existing schemas file produced by the polymorphic processor.
 */
class SchemifyVariantProcessor(
    private val environment: SymbolProcessorEnvironment,
) : SymbolProcessor {

    private val logger = environment.logger
    private val core = SchemifyProcessorCore(logger)

    override fun process(resolver: Resolver): List<KSAnnotated> {
        val variants = resolver.getSymbolsWithAnnotation(ANNOTATION_SCHEMA_VARIANT)
            .filterIsInstance<KSClassDeclaration>()
            .toList()

        if (variants.isEmpty()) return emptyList()

        // Group by parent
        val grouped = mutableMapOf<String, MutableList<Triple<String, String, Map<String, Any>>>>()
        // Triple: (schemaId, discriminatorValue, oneOfEntry)

        for (variantDecl in variants) {
            val ann = variantDecl.findAnnotation(ANNOTATION_SCHEMA_VARIANT) ?: continue
            val type = ann.argString("type")
            if (type.isEmpty()) {
                logger.error("@SchemaVariant requires a non-empty type", variantDecl)
                continue
            }

            val parentType = ann.argValue("parentClass") as? KSType ?: continue
            val parentDecl = parentType.declaration as? KSClassDeclaration ?: continue
            val parentFqn = parentDecl.qualifiedName?.asString() ?: continue

            // Validate parent has @SchemaUnion
            val unionAnn = parentDecl.findAnnotation(ANNOTATION_SCHEMA_UNION)
            if (unionAnn == null) {
                logger.error(
                    "@SchemaVariant(type=\"$type\") parent ${parentDecl.simpleName.asString()} " +
                        "is not annotated with @SchemaUnion",
                    variantDecl,
                )
                continue
            }

            // Validate variant extends parent
            val extendsParent = variantDecl.superTypes.any { superRef ->
                val superDecl = superRef.resolve().declaration
                superDecl.qualifiedName?.asString() == parentFqn
            }
            if (!extendsParent) {
                logger.error(
                    "@SchemaVariant(type=\"$type\") class ${variantDecl.simpleName.asString()} " +
                        "does not extend ${parentDecl.simpleName.asString()}",
                    variantDecl,
                )
                continue
            }

            val schemaId = unionAnn.argString("schemaId")
            val discriminator = unionAnn.argString("discriminator").ifEmpty { DEFAULT_DISCRIMINATOR }

            val entry = core.buildVariantSchema(variantDecl, discriminator, type)
            grouped.getOrPut(schemaId) { mutableListOf() }.add(Triple(schemaId, type, entry))
        }

        if (grouped.isEmpty()) return emptyList()

        val intermediateDir = environment.options["intermediateDir"] ?: return emptyList()

        for ((schemaId, entries) in grouped) {
            val oneOfEntries = entries.map { it.third }
            val description = "" // Description comes from the base, already written by polymorphic processor

            val body = mapOf(
                "type" to "object",
                "oneOf" to oneOfEntries,
            )

            val envelope = core.buildSchemaEnvelope(
                schemaId = schemaId,
                body = body,
                description = description,
            )

            mergeIntoSchemasFile(intermediateDir, envelope, schemaId)
        }

        return emptyList()
    }

    // ── merge logic ────────────────────────────────────────────────────────

    /**
     * Reads the existing schemas file, finds the entry with the same schemaId,
     * merges oneOf entries (deduplicating by discriminator const value), and writes back.
     */
    private fun mergeIntoSchemasFile(
        intermediateDir: String,
        newEnvelope: Map<String, Any>,
        schemaId: String,
    ) {
        val existing = core.readExistingSchemas(intermediateDir)

        val existingIndex = existing.indexOfFirst { (it["schemaId"] as? String) == schemaId }

        if (existingIndex >= 0) {
            // Merge oneOf entries
            val existingEnvelope = existing[existingIndex]
            @Suppress("UNCHECKED_CAST")
            val existingDef = existingEnvelope["schemaDefinition"] as? Map<String, Any> ?: emptyMap()
            @Suppress("UNCHECKED_CAST")
            val existingOneOf = (existingDef["oneOf"] as? List<Map<String, Any>>)?.toMutableList() ?: mutableListOf()

            @Suppress("UNCHECKED_CAST")
            val newDef = newEnvelope["schemaDefinition"] as? Map<String, Any> ?: emptyMap()
            @Suppress("UNCHECKED_CAST")
            val newOneOf = newDef["oneOf"] as? List<Map<String, Any>> ?: emptyList()

            // Dedup by const value
            val existingConsts = existingOneOf.mapNotNull { extractConstValue(it) }.toMutableSet()

            for (entry in newOneOf) {
                val constVal = extractConstValue(entry)
                if (constVal != null && constVal in existingConsts) continue
                existingOneOf.add(entry)
                if (constVal != null) existingConsts.add(constVal)
            }

            // Rebuild the envelope
            val mergedDef = existingDef.toMutableMap()
            mergedDef["oneOf"] = existingOneOf

            val mergedEnvelope = existingEnvelope.toMutableMap()
            mergedEnvelope["schemaDefinition"] = mergedDef

            existing[existingIndex] = mergedEnvelope
        } else {
            existing.add(newEnvelope)
        }

        core.writeSchemas(intermediateDir, existing)
    }

    /**
     * Extracts the discriminator const value from a oneOf variant entry.
     *
     * Expected structure: `{ "properties": { "<discriminator>": { "const": "<value>" } } }`
     */
    @Suppress("UNCHECKED_CAST")
    private fun extractConstValue(variant: Map<*, *>): String? {
        val properties = variant["properties"] as? Map<String, Any> ?: return null
        // The discriminator field is the one with a "const" entry
        for ((_, value) in properties) {
            if (value is Map<*, *>) {
                val constVal = value["const"]
                if (constVal is String) return constVal
            }
        }
        return null
    }
}

/**
 * Provider for [SchemifyVariantProcessor].
 */
class SchemifyVariantProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor =
        SchemifyVariantProcessor(environment)
}
