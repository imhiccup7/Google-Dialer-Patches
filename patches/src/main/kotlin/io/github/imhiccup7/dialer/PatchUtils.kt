// Adapted from MoHamed-B-M/Google-phone-enhancement (GPLv3).
package io.github.imhiccup7.dialer

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.packageMetadata
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal fun requireGooglePhone(patchName: String) {
    if (packageMetadata.packageName != GOOGLE_PHONE_PACKAGE) {
        throw PatchException("$patchName: unexpected application ${packageMetadata.packageName}")
    }
}

internal fun Method.signature(): String =
    "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

internal fun Instruction.stringValue(): String? =
    (this as? ReferenceInstruction)?.reference?.let { it as? StringReference }?.string

internal fun Method.exactStrings(): Set<String> =
    implementation?.instructions?.mapNotNull { it.stringValue() }?.toSet().orEmpty()

internal fun Method.isStatic(): Boolean = AccessFlags.STATIC.isSet(accessFlags)

/**
 * Picks the single method supported by all fingerprint strategies.
 *
 * All strategies are evaluated before mutation, so a weaker fallback can never silently
 * override a more precise one when they disagree.
 */
internal fun <T> selectUnique(
    strategies: List<Pair<String, List<T>>>,
    key: (T) -> String,
    label: String,
): Pair<String, T> {
    val bySignature = LinkedHashMap<String, Pair<String, T>>()
    strategies.forEach { (strategy, candidates) ->
        candidates.forEach { candidate ->
            val signature = key(candidate)
            if (!bySignature.containsKey(signature)) bySignature[signature] = strategy to candidate
        }
    }

    val targets = bySignature.values.toList()
    when {
        targets.isEmpty() -> throw PatchException("$label: no target found")
        targets.size > 1 -> throw PatchException(
            "$label: ambiguous targets ${targets.joinToString { key(it.second) }}",
        )
        else -> return targets.single()
    }
}
