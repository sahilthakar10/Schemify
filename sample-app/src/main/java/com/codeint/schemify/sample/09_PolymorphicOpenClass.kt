/**
 * ── Use Case 9: Open Polymorphic with @SchemaVariant (cross-module) ──────────
 *
 * For bottom-up polymorphism across modules:
 *   - Base class lives in a lower module with @SchemaUnion (no inline variants)
 *   - Variants in any module register via @SchemaVariant(parentClass, type)
 *
 * This pattern enables adding new variants without modifying the base module.
 *
 * Expected output: same oneOf structure as sealed types.
 */
package com.codeint.schemify.sample

import com.codeint.schemify.annotations.SchemaField
import com.codeint.schemify.annotations.SchemaInfo
import com.codeint.schemify.annotations.SchemaUnion
import com.codeint.schemify.annotations.SchemaVariant

// ── Base class (could live in a shared/core module) ──────────────────────────

@SchemaUnion(schemaId = "delivery_method_schema")
@SchemaInfo(description = "Available delivery methods")
open class DeliveryMethod

// ── Variants (could live in separate feature modules) ────────────────────────

@SchemaVariant(parentClass = DeliveryMethod::class, type = "standard")
data class StandardDelivery(
    @SchemaField(key = "estimated_days") val estimatedDays: Int,
) : DeliveryMethod()

@SchemaVariant(parentClass = DeliveryMethod::class, type = "express")
data class ExpressDelivery(
    @SchemaField(key = "estimated_hours") val estimatedHours: Int,
    val priority: String,
) : DeliveryMethod()

@SchemaVariant(parentClass = DeliveryMethod::class, type = "same_day")
data class SameDayDelivery(
    @SchemaField(key = "cutoff_time", description = "Order before this time for same-day")
    val cutoffTime: String,
    val surcharge: Double,
) : DeliveryMethod()
