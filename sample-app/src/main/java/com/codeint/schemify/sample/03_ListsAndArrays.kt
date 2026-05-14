/**
 * ── Use Case 3: Lists and Arrays ─────────────────────────────────────────────
 *
 * List<T> and Array<T> become `{ "type": "array", "items": <T schema> }`.
 *
 * Expected output:
 * ```json
 * "tags":   { "type": "array", "items": { "type": "string" } },
 * "scores": { "type": "array", "items": { "type": "number" } },
 * "items":  { "type": "array", "items": { "type": "object", ... } }
 * ```
 */
package com.codeint.schemify.sample

import com.codeint.schemify.annotations.DataSchema

@DataSchema(schemaId = "product_feed")
data class ProductFeed(
    val tags: List<String>,
    val scores: List<Double>,
    val items: List<ProductItem>,
)

data class ProductItem(
    val name: String,
    val price: Double,
    val inStock: Boolean,
)
