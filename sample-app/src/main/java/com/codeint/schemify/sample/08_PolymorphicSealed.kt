/**
 * ── Use Case 8: Polymorphic Sealed Types (inline Variant) ────────────────────
 *
 * @SchemaUnion on a sealed interface/class generates a root-level `oneOf` schema.
 * Each variant gets an auto-injected `"type": { "const": "<discriminator>" }`.
 *
 * ⚠ WARNING: Do NOT define a 'type' field in variant classes — it is auto-injected.
 *
 * Expected output:
 * ```json
 * "oneOf": [
 *   {
 *     "properties": {
 *       "type":        { "const": "credit_card" },
 *       "card_number": { "type": "string", "pattern": "^[0-9]{16}$" },
 *       "cvv":         { "type": "string", "pattern": "^[0-9]{3}$"  }
 *     },
 *     "required": ["type", "card_number", "cvv"]
 *   },
 *   ...
 * ]
 * ```
 */
package com.codeint.schemify.sample

import com.codeint.schemify.annotations.SchemaField
import com.codeint.schemify.annotations.SchemaInfo
import com.codeint.schemify.annotations.SchemaUnion
import com.codeint.schemify.annotations.Variant

@SchemaUnion(
    schemaId = "payment_method_schema",
    variants = [
        Variant("credit_card", CreditCardPayment::class),
        Variant("paypal", PayPalPayment::class),
        Variant("bank_transfer", BankTransferPayment::class),
    ],
)
@SchemaInfo(description = "Supported payment methods")
sealed interface PaymentMethod

data class CreditCardPayment(
    @SchemaField(key = "card_number", regex = ["^[0-9]{16}$"])
    val cardNumber: String,
    @SchemaField(regex = ["^[0-9]{3}$"])
    val cvv: String,
) : PaymentMethod

data class PayPalPayment(
    val email: String,
) : PaymentMethod

data class BankTransferPayment(
    val iban: String,
    val bic: String,
) : PaymentMethod
