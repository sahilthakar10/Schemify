package com.codeint.schemify.annotations

/**
 * Marks a data class for JSON Schema generation.
 *
 * The processor will inspect all properties of the annotated class and produce
 * a JSON Schema (draft 2020-12) entry with the given [schemaId].
 *
 * @param schemaId Unique identifier for the generated schema.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.SOURCE)
annotation class DataSchema(
    val schemaId: String,
)
