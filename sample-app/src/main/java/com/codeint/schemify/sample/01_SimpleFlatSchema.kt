/**
 * ── Use Case 1: Valued JSON ─────────────────────────────────────────────────
 *
 * The simplest case. Annotate a data class with @DataSchema, give it a unique
 * schemaId, and Schemify generates a flat JSON Schema. Every property is picked
 * up automatically using its field name and inferred type.
 *
 * - Nullable fields (String?) appear in `properties` but NOT in `required`.
 * - Non-nullable fields are automatically added to `required`.
 *
 * Expected output:
 * ```json
 * {
 *   "schemaId": "search_widget_config",
 *   "schemaDefinition": {
 *     "$id": "#search_widget_config",
 *     "type": "object",
 *     "properties": {
 *       "query":      { "type": "string"  },
 *       "maxResults": { "type": "integer" },
 *       "category":   { "type": "string"  }
 *     },
 *     "required": ["query", "maxResults"]
 *   }
 * }
 * ```
 */
package com.codeint.schemify.sample

import com.codeint.schemify.annotations.DataSchema

@DataSchema(schemaId = "search_widget_config")
data class SearchWidgetConfig(
    val query: String,
    val maxResults: Int,
    val category: String?,   // nullable → excluded from required
)
