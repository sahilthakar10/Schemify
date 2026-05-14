/**
 * ── Use Case 5: Nullable Properties ──────────────────────────────────────────
 *
 * Nullable types (String?, Int?) appear in `properties` but are excluded from
 * `required`. No extra annotation needed — just use Kotlin nullability.
 *
 * Expected output:
 * ```json
 * "required": ["userId"]    // displayName and age are omitted
 * ```
 */
package com.codeint.schemify.sample

import com.codeint.schemify.annotations.DataSchema
import com.codeint.schemify.annotations.SchemaField

@DataSchema(schemaId = "user_profile")
data class UserProfile(
    @SchemaField(key = "user_id") val userId: String,      // required
    val displayName: String?,                               // optional
    val age: Int?,                                          // optional
)
