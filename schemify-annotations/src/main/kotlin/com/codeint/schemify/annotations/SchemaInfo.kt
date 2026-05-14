package com.codeint.schemify.annotations

/**
 * Attaches metadata to a schema-annotated class.
 *
 * @param description Human-readable description stored in the schema's `metaData` block.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.SOURCE)
annotation class SchemaInfo(
    val description: String = "",
)
