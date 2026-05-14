package com.codeint.schemify.annotations

/**
 * Customises how a property is represented in the generated JSON Schema.
 *
 * When omitted, the processor infers the schema type from the Kotlin type and
 * uses the property name (or @SerializedName / @SerialName) as the JSON key.
 *
 * @param key            Override the JSON key name.
 * @param type           Override the inferred schema type (e.g. "string", "int", "color").
 * @param min            Minimum numeric value constraint.
 * @param max            Maximum numeric value constraint.
 * @param description    Human-readable description included in the schema.
 * @param defaultValue   Default value serialised into the schema.
 * @param regex          One or more regex patterns the value must match.
 * @param deprecated     Whether this property is deprecated.
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.SOURCE)
@Repeatable
annotation class SchemaField(
    val key: String = "",
    val type: String = "",
    val min: Double = -0.0,
    val max: Double = -0.0,
    val description: String = "",
    val defaultValue: String = "",
    val regex: Array<String> = [],
    val deprecated: Boolean = false,
)
