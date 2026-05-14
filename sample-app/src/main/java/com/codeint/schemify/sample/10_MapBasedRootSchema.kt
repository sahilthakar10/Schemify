/**
 * ── Use Case 10: Map-Based Root Schema ───────────────────────────────────────
 *
 * When a class extends HashMap<K, V>, the schema uses `additionalProperties`
 * at the root instead of `properties`.
 *
 * The processor automatically skips stdlib Map members (size, keys, values, entries).
 *
 * Expected output:
 * ```json
 * {
 *   "$id": "#slot_action_map",
 *   "type": "object",
 *   "additionalProperties": {
 *     "type": "object",
 *     "oneOf": [ ...NotificationAction variants... ]
 *   }
 * }
 * ```
 */
package com.codeint.schemify.sample

import com.codeint.schemify.annotations.DataSchema
import com.codeint.schemify.annotations.SchemaField
import com.codeint.schemify.annotations.SchemaInfo
import com.codeint.schemify.annotations.SchemaUnion
import com.codeint.schemify.annotations.Variant

// ── Polymorphic value type ───────────────────────────────────────────────────

@SchemaUnion(
    schemaId = "notification_action_schema",
    variants = [
        Variant("deep_link", DeepLinkAction::class),
        Variant("web_url", WebUrlAction::class),
        Variant("dismiss", DismissAction::class),
    ],
)
sealed class NotificationAction

data class DeepLinkAction(
    @SchemaField(key = "deep_link_url")
    val deepLinkUrl: String,
    @SchemaField(key = "fallback_url", description = "Fallback if deep link fails")
    val fallbackUrl: String?,
) : NotificationAction()

data class WebUrlAction(
    val url: String,
    @SchemaField(key = "open_in_browser")
    val openInBrowser: Boolean,
) : NotificationAction()

data class DismissAction(
    @SchemaField(key = "track_dismiss", description = "Track dismiss event")
    val trackDismiss: Boolean,
) : NotificationAction()

// ── Map-based root schema ────────────────────────────────────────────────────

@DataSchema(schemaId = "slot_action_map")
@SchemaInfo(description = "Map of slot names to notification actions")
class SlotActionMap : HashMap<String, NotificationAction>()
