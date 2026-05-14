/**
 * ── Use Case 2: Nested Objects ───────────────────────────────────────────────
 *
 * Nested classes are inlined recursively. No annotation needed on nested types —
 * Schemify discovers them automatically by following property types.
 *
 * Expected output (condensed):
 * ```json
 * "storeDetails": {
 *   "type": "object",
 *   "properties": {
 *     "name": { "type": "string" },
 *     "address": {
 *       "type": "object",
 *       "properties": {
 *         "city":    { "type": "string" },
 *         "pincode": { "type": "string" }
 *       },
 *       "required": ["city", "pincode"]
 *     }
 *   },
 *   "required": ["name", "address"]
 * }
 * ```
 */
package com.codeint.schemify.sample

import com.codeint.schemify.annotations.DataSchema
import com.codeint.schemify.annotations.SchemaField

@DataSchema(schemaId = "store_page_request")
data class StorePageRequest(
    @SchemaField(key = "store_id") val storeId: String,
    val storeDetails: StoreDetails,
)

data class StoreDetails(
    val name: String,
    val address: StoreAddress,
)

data class StoreAddress(
    val city: String,
    val pincode: String,
)
