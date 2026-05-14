package com.codeint.schemify.annotations

import kotlin.reflect.KClass

/**
 * Marks a base class/interface for polymorphic JSON Schema generation.
 *
 * The processor emits a `oneOf` schema with variants registered via
 * [SchemaVariant] (bottom-up, cross-module) or inline [variants] (sealed-class style).
 *
 * Usage:
 * ```kotlin
 * @SchemaUnion(
 *     schemaId = "payment_method_schema",
 *     variants = [
 *         Variant("credit_card", CreditCard::class),
 *         Variant("paypal",      PayPal::class),
 *     ]
 * )
 * sealed interface PaymentMethod
 * ```
 *
 * @param schemaId            Unique identifier for the generated polymorphic schema.
 * @param discriminator       JSON field name used to distinguish variants (default `"type"`).
 * @param variants            Inline variant declarations (for sealed-class style polymorphism).
 * @param generateGsonAdapter When `true`, a Gson TypeAdapter is code-generated for this base.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.SOURCE)
annotation class SchemaUnion(
    val schemaId: String,
    val discriminator: String = "type",
    val variants: Array<Variant> = [],
    val generateGsonAdapter: Boolean = false,
)

/**
 * Inline variant definition used inside [SchemaUnion.variants].
 *
 * @param type  Discriminator value for this variant (e.g. `"credit_card"`).
 * @param clazz The concrete class representing this variant.
 */
@Target()
@Retention(AnnotationRetention.SOURCE)
annotation class Variant(
    val type: String,
    val clazz: KClass<*>,
)
