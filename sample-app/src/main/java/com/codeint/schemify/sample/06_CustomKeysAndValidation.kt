/**
 * ── Use Case 6: Custom Key Names and Validation ──────────────────────────────
 *
 * @SchemaField parameters:
 *   key         → Override JSON key name
 *   regex       → String validation patterns
 *   min / max   → Numeric range constraints
 *   description → Human-readable doc
 *   deprecated  → Marks field as deprecated
 *   defaultValue → Default value hint
 *
 * Expected output:
 * ```json
 * "card_number":  { "type": "string",  "pattern": "^[0-9]{16}$",
 *                   "description": "16-digit card number" },
 * "expiry_month": { "type": "integer", "minimum": 1.0, "maximum": 12.0 },
 * "cvv":          { "type": "string",  "deprecated": true,
 *                   "description": "Use cvv2 instead" }
 * ```
 */
package com.codeint.schemify.sample

import com.codeint.schemify.annotations.DataSchema
import com.codeint.schemify.annotations.SchemaField
import com.codeint.schemify.annotations.SchemaInfo

@DataSchema(schemaId = "credit_card_form")
@SchemaInfo(description = "Credit card input form validation schema")
data class CreditCardForm(
    @SchemaField(
        key = "card_number",
        regex = ["^[0-9]{16}$"],
        description = "16-digit card number",
    )
    val cardNumber: String,

    @SchemaField(key = "expiry_month", min = 1.0, max = 12.0)
    val expiryMonth: Int,

    @SchemaField(key = "expiry_year", min = 2024.0, max = 2040.0)
    val expiryYear: Int,

    @SchemaField(deprecated = true, description = "Use cvv2 instead")
    val cvv: String,

    @SchemaField(key = "cvv2", regex = ["^[0-9]{3,4}$"], description = "3 or 4 digit security code")
    val cvv2: String?,

    @SchemaField(defaultValue = "VISA", description = "Card network")
    val network: String?,
)
