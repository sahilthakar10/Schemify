package com.codeint.schemify.processor

import com.google.devtools.ksp.processing.*
import com.google.devtools.ksp.symbol.*

private const val ANNOTATION_SCHEMA_UNION = "com.codeint.schemify.annotations.SchemaUnion"
private const val ANNOTATION_SCHEMA_VARIANT = "com.codeint.schemify.annotations.SchemaVariant"
private const val ANNOTATION_VARIANT = "com.codeint.schemify.annotations.Variant"

/**
 * KSP processor that handles `@SchemaUnion` and `@SchemaVariant` annotations
 * to generate polymorphic (oneOf) JSON Schema entries.
 */
class SchemifyPolymorphicProcessor(
    private val environment: SymbolProcessorEnvironment,
) : SymbolProcessor {

    private val logger = environment.logger
    private val core = SchemifyProcessorCore(logger)

    // ── internal data ──────────────────────────────────────────────────────

    private data class BaseInfo(
        val classDecl: KSClassDeclaration,
        val schemaId: String,
        val discriminator: String,
        val description: String,
        val generateGsonAdapter: Boolean,
    )

    // ── processing ─────────────────────────────────────────────────────────

    override fun process(resolver: Resolver): List<KSAnnotated> {
        val bases = collectBases(resolver)
        if (bases.isEmpty()) return emptyList()

        val variantsByParent = collectVariants(resolver)
        val schemas = mutableListOf<Map<String, Any>>()

        for (base in bases) {
            try {
                val oneOfEntries = mutableListOf<Map<String, Any>>()

                // Bottom-up @SchemaVariant entries
                val externalVariants = variantsByParent[base.classDecl.qualifiedName?.asString()]
                if (externalVariants != null) {
                    oneOfEntries.addAll(externalVariants)
                }

                // Inline variants from @SchemaUnion(variants = [...])
                val inlineVariants = extractInlineVariants(base.classDecl, base.discriminator)
                oneOfEntries.addAll(inlineVariants)

                if (oneOfEntries.isEmpty()) continue

                val body = mapOf(
                    "type" to "object",
                    "oneOf" to oneOfEntries,
                )

                val envelope = core.buildSchemaEnvelope(
                    schemaId = base.schemaId,
                    body = body,
                    description = base.description,
                )
                schemas.add(envelope)
            } catch (e: Exception) {
                logger.error(
                    "Error processing @SchemaUnion on ${base.classDecl.simpleName.asString()}: ${e.message}",
                    base.classDecl,
                )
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

    // ── base collection ────────────────────────────────────────────────────

    private fun collectBases(resolver: Resolver): List<BaseInfo> {
        return resolver.getSymbolsWithAnnotation(ANNOTATION_SCHEMA_UNION)
            .filterIsInstance<KSClassDeclaration>()
            .mapNotNull { classDecl ->
                val ann = classDecl.findAnnotation(ANNOTATION_SCHEMA_UNION) ?: return@mapNotNull null
                val schemaId = ann.argString("schemaId")
                if (schemaId.isEmpty()) {
                    logger.error("@SchemaUnion requires a non-empty schemaId", classDecl)
                    return@mapNotNull null
                }
                val discriminator = ann.argString("discriminator").ifEmpty { DEFAULT_DISCRIMINATOR }
                val description = classDecl.findAnnotation("com.codeint.schemify.annotations.SchemaInfo")
                    ?.argString("description").orEmpty()
                val generateGsonAdapter = (ann.argValue("generateGsonAdapter") as? Boolean) ?: false

                BaseInfo(
                    classDecl = classDecl,
                    schemaId = schemaId,
                    discriminator = discriminator,
                    description = description,
                    generateGsonAdapter = generateGsonAdapter,
                )
            }
            .toList()
    }

    // ── variant collection ─────────────────────────────────────────────────

    /**
     * Collects @SchemaVariant-annotated classes and groups them by parent FQN.
     * Validates that the parent has @SchemaUnion and that the variant extends the parent.
     */
    private fun collectVariants(resolver: Resolver): Map<String, List<Map<String, Any>>> {
        val result = mutableMapOf<String, MutableList<Map<String, Any>>>()

        val variants = resolver.getSymbolsWithAnnotation(ANNOTATION_SCHEMA_VARIANT)
            .filterIsInstance<KSClassDeclaration>()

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
            if (parentDecl.findAnnotation(ANNOTATION_SCHEMA_UNION) == null) {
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

            // Determine discriminator from parent's @SchemaUnion
            val parentUnionAnn = parentDecl.findAnnotation(ANNOTATION_SCHEMA_UNION)!!
            val discriminator = parentUnionAnn.argString("discriminator").ifEmpty { DEFAULT_DISCRIMINATOR }

            val entry = buildOneOfEntry(variantDecl, discriminator, type)
            result.getOrPut(parentFqn) { mutableListOf() }.add(entry)
        }

        return result
    }

    // ── inline variants ────────────────────────────────────────────────────

    /**
     * Extracts inline variant pairs from `@SchemaUnion(variants = [Variant(...)])`.
     */
    private fun extractInlineVariantPairs(classDecl: KSClassDeclaration): List<Pair<String, KSClassDeclaration>> {
        val ann = classDecl.findAnnotation(ANNOTATION_SCHEMA_UNION) ?: return emptyList()

        @Suppress("UNCHECKED_CAST")
        val variantsArg = ann.argValue("variants") as? List<KSAnnotation> ?: return emptyList()

        return variantsArg.mapNotNull { variantAnn ->
            val type = variantAnn.argString("type")
            val clazzType = variantAnn.argValue("clazz") as? KSType ?: return@mapNotNull null
            val clazzDecl = clazzType.declaration as? KSClassDeclaration ?: return@mapNotNull null
            if (type.isEmpty()) return@mapNotNull null
            type to clazzDecl
        }
    }

    /**
     * Builds oneOf map entries from inline variants.
     */
    private fun extractInlineVariants(
        classDecl: KSClassDeclaration,
        discriminator: String,
    ): List<Map<String, Any>> {
        val pairs = extractInlineVariantPairs(classDecl)
        return pairs.map { (type, variantDecl) ->
            buildOneOfEntry(variantDecl, discriminator, type)
        }
    }

    // ── oneOf entry builder ────────────────────────────────────────────────

    /**
     * Builds a single oneOf entry: `{ properties: {..., discriminator: {const: type}}, required: [...] }`
     */
    private fun buildOneOfEntry(
        variantDecl: KSClassDeclaration,
        discriminator: String,
        discriminatorValue: String,
    ): Map<String, Any> {
        return core.buildVariantSchema(variantDecl, discriminator, discriminatorValue)
    }
}

/**
 * Provider for [SchemifyPolymorphicProcessor].
 */
class SchemifyPolymorphicProcessorProvider : SymbolProcessorProvider {
    override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor =
        SchemifyPolymorphicProcessor(environment)
}
