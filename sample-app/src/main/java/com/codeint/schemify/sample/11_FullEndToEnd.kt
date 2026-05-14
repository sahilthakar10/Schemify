/**
 * ── Use Case 11: Full End-to-End Example ─────────────────────────────────────
 *
 * A complete, realistic configuration combining every annotation together:
 *   @DataSchema       → registers OrderConfig as a schema
 *   @SchemaInfo       → fills metaData.description
 *   @SchemaField      → overrides key, adds min, adds description, makes promoCode optional
 *   @SchemaUnion      → ShippingOption base, variants registered via @SchemaVariant
 *   @SchemaVariant    → registers each variant against ShippingOption
 *   Nested objects    → Address is auto-inlined
 *   Enum             → OrderStatus maps to string enum
 *   Map              → metadata maps to additionalProperties
 *   List             → tags maps to array of strings
 */
package com.codeint.schemify.sample

import com.codeint.schemify.annotations.DataSchema
import com.codeint.schemify.annotations.SchemaField
import com.codeint.schemify.annotations.SchemaInfo
import com.codeint.schemify.annotations.SchemaUnion
import com.codeint.schemify.annotations.SchemaVariant

// ── Enum ─────────────────────────────────────────────────────────────────────

enum class OrderStatus { PENDING, CONFIRMED, SHIPPED, DELIVERED, CANCELLED }

// ── Nested supporting class ─────────────────────────────────────────────────

data class Address(
    val street: String,
    val city: String,
    val pincode: String,
    val country: String?,
)

// ── Polymorphic shipping option ──────────────────────────────────────────────

@SchemaUnion(schemaId = "shipping_option_schema")
open class ShippingOption

@SchemaVariant(parentClass = ShippingOption::class, type = "free")
data class FreeShipping(
    @SchemaField(key = "min_order_amount", min = 0.0)
    val minOrderAmount: Double,
) : ShippingOption()

@SchemaVariant(parentClass = ShippingOption::class, type = "flat_rate")
data class FlatRateShipping(
    val rate: Double,
    val currency: String,
) : ShippingOption()

// ── Root schema combining everything ─────────────────────────────────────────

@DataSchema(schemaId = "order_config")
@SchemaInfo(description = "Full order configuration payload")
data class OrderConfig(
    @SchemaField(key = "order_id")
    val orderId: String,

    @SchemaField(min = 0.0, description = "Total order amount")
    val totalAmount: Double,

    val status: OrderStatus,

    val shippingAddress: Address,

    val shippingOption: ShippingOption,

    @SchemaField(description = "Promo code, if any")
    val promoCode: String?,

    val tags: List<String>,

    val metadata: Map<String, String>?,
)
