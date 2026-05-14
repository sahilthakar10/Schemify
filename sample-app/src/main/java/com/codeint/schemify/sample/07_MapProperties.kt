/**
 * ── Use Case 7: Map Properties ───────────────────────────────────────────────
 *
 * Map<K, V>, HashMap<K, V>, LinkedHashMap<K, V> become:
 *   { "type": "object", "additionalProperties": <V schema> }
 *
 * Non-string keys get a `propertyNames.pattern` constraint.
 *
 * Expected output:
 * ```json
 * "config": { "type": "object", "additionalProperties": { "type": "string"  } },
 * "scores": { "type": "object", "additionalProperties": { "type": "integer" } }
 * ```
 */
package com.codeint.schemify.sample

import com.codeint.schemify.annotations.DataSchema

@DataSchema(schemaId = "settings_map")
data class SettingsMap(
    val config: Map<String, String>,
    val scores: Map<String, Int>,
    val features: Map<String, Boolean>?,  // nullable → not required
)
