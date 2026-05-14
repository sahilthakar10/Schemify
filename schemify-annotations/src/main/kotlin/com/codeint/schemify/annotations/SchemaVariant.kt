package com.codeint.schemify.annotations

import kotlin.reflect.KClass

/**
 * Registers a class as a variant of a [SchemaUnion] base type.
 *
 * This enables bottom-up polymorphism across modules: the base type lives in a
 * lower module with [SchemaUnion], and variants in any upper module
 * register themselves with this annotation, pointing back via [parentClass].
 *
 * @param type        Discriminator value for this variant.
 * @param parentClass The base class/interface annotated with [SchemaUnion].
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.SOURCE)
annotation class SchemaVariant(
    val type: String,
    val parentClass: KClass<*>,
)
