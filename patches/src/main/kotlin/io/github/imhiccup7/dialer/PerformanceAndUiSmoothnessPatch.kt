// Adapted from MoHamed-B-M/Google-phone-enhancement (GPLv3).
package io.github.imhiccup7.dialer

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.Match
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import java.util.logging.Logger

private val logger = Logger.getLogger("io.github.imhiccup7.dialer.PerformanceAndUiSmoothnessPatch")

/**
 * Performance and UI smoothness.
 *
 * Bytecode-only with resilient fingerprints. Missing optional targets are safe no-ops;
 * targets that match are edited with valid register-safe smali.
 */
@Suppress("unused")
val performanceAndUiSmoothnessPatch = patch(
    name = "Performance and UI smoothness",
    description = "Skips non-critical blur work, halves animation scales and durations without setting them to zero, and avoids blocking contact sync on startup.",
    default = true,
) {
    compatibleWith(GOOGLE_PHONE_COMPATIBILITY)

    execute {
        requireGooglePhone("PerformanceAndUiSmoothnessPatch")
        halveAnimationDurations()
        halveAnimationScales()
        skipNonCriticalBlur()
        avoidStartupSyncBlocking()
    }
}

private fun halveAnimationDurations() {
    val fingerprint = Fingerprint(
        returnType = "J",
        parameters = emptyList(),
        custom = { method, classDef ->
            method.implementation != null &&
                !method.isConstructor() &&
                method.name.contains("duration", ignoreCase = true) &&
                (classDef.type.contains("anim", ignoreCase = true) ||
                    classDef.type.contains("transition", ignoreCase = true) ||
                    classDef.type.contains("incall", ignoreCase = true) ||
                    classDef.type.contains("dialer", ignoreCase = true))
        },
    )

    val matches = fingerprint.matchAllOrNull().orEmpty()
        .distinctBy { it.originalMethod.signature() }
        .take(16)

    var patched = 0
    matches.forEach { match ->
        if (halveLongReturns(match)) patched++
    }
    if (patched == 0) {
        logger.warning(
            "PerformanceAndUiSmoothnessPatch: no animation duration helpers found; " +
                "skipping (build may use obfuscated method names)",
        )
    }
}

private fun halveLongReturns(match: Match): Boolean {
    val implementation = match.method.implementation ?: return false
    val instructions = implementation.instructions.toList()
    val returnIndices = instructions.indices.filter { instructions[it].opcode == Opcode.RETURN_WIDE }
    if (returnIndices.isEmpty()) return false

    // Temporary registers are appended above locals, shifting parameter registers.
    // Only rewrite returns whose wide value lives in local registers (and fits in 8-bit div-long).
    val parameterSlots = match.originalMethod.parameterTypes.sumOf { if (it == "J" || it == "D") 2 else 1 } +
        if (match.originalMethod.isStatic()) 0 else 1
    val parameterStart = implementation.registerCount - parameterSlots

    var edited = false
    // Descending order keeps earlier indices valid while instructions are inserted.
    returnIndices.sortedDescending().forEach { index ->
        val returnInstruction = instructions[index]
        val register = (returnInstruction as? OneRegisterInstruction)?.registerA ?: return@forEach
        if (register < 0 || register + 1 >= parameterStart || register >= 255) return@forEach
        // Only halve durations >= 2L so 0L (disabled) and negative sentinels (e.g. -1L) stay untouched.
        match.method.addInstructions(
            index,
            """
                const-wide/16 t0, 0x2
                cmp-long t2, v$register, t0
                if-ltz t2, :anim_done_$index
                div-long v$register, v$register, t0
            """.trimIndent(),
            ExternalLabel("anim_done_$index", returnInstruction),
        )
        edited = true
    }
    return edited
}

private fun halveAnimationScales() {
    val fingerprint = Fingerprint(
        returnType = "F",
        parameters = emptyList(),
        custom = { method, _ ->
            method.implementation != null &&
                !method.isConstructor() &&
                !method.isStatic() &&
                (method.name.contains("animationscale", ignoreCase = true) ||
                    method.name.contains("durationscale", ignoreCase = true) ||
                    method.name.contains("animationdurationfactor", ignoreCase = true) ||
                    method.name.contains("animationfactor", ignoreCase = true))
        },
    )

    val matches = fingerprint.matchAllOrNull().orEmpty()
        .distinctBy { it.originalMethod.signature() }
        .take(12)
    if (matches.isEmpty()) {
        logger.warning(
            "PerformanceAndUiSmoothnessPatch: no animation scale helpers found; " +
                "skipping (build may use obfuscated method names)",
        )
    }
    matches.forEach { match ->
        // 0x3f000000 is 0.5f. Never sets the scale to zero.
        match.method.addInstructions(0, "const/high16 t0, 0x3f000000\nreturn t0")
    }
}

private fun skipNonCriticalBlur() {
    val fingerprint = Fingerprint(
        custom = { method, classDef ->
            val isUiClass = classDef.type.contains("incall", ignoreCase = true) ||
                classDef.type.contains("dialer", ignoreCase = true) ||
                classDef.type.contains("callui", ignoreCase = true)
            val isBlurHelper = method.name.contains("blur", ignoreCase = true) ||
                method.name.contains("rendereffect", ignoreCase = true) ||
                method.parameterTypes.any { it.toString() == "Landroid/graphics/RenderEffect;" }
            method.implementation != null &&
                !method.isConstructor() &&
                isUiClass &&
                isBlurHelper &&
                method.returnType == "V"
        },
    )

    val matches = fingerprint.matchAllOrNull().orEmpty()
        .distinctBy { it.originalMethod.signature() }
        .take(12)
    if (matches.isEmpty()) {
        logger.warning(
            "PerformanceAndUiSmoothnessPatch: no non-critical blur helpers found; " +
                "skipping (build may use obfuscated class names or no blur on these surfaces)",
        )
    }
    matches.forEach { match -> match.method.addInstructions(0, "return-void") }
}

private fun avoidStartupSyncBlocking() {
    val anchors = listOf(
        "ContactSyncService",
        "ContactsSync",
        "SyncManager",
        "requestSync",
        "ContactSync",
        "syncContacts",
        "startupSync",
    )

    // Deduplicate across all anchors so a method matching multiple strings is only patched once.
    val found = LinkedHashMap<String, Match>()
    anchors.forEach { anchor ->
        val fingerprint = Fingerprint(
            filters = listOf(string(anchor)),
            custom = { method, classDef ->
                method.hasAnyString(anchor) &&
                    method.implementation != null &&
                    !method.isConstructor() &&
                    (classDef.type.contains("contact", ignoreCase = true) ||
                        classDef.type.contains("sync", ignoreCase = true) ||
                        classDef.type.contains("dialer", ignoreCase = true)) &&
                    method.hasAnyNamePart("sync", "load", "fetch", "startup") &&
                    (method.returnType == "V" || method.returnType == "Z")
            },
        )

        fingerprint.matchAllOrNull().orEmpty().forEach { match ->
            found.putIfAbsent(match.originalMethod.signature(), match)
        }
    }

    if (found.isEmpty()) {
        logger.warning(
            "PerformanceAndUiSmoothnessPatch: no startup contact-sync blockers found; " +
                "skipping (build may use obfuscated identifiers)",
        )
        return
    }

    found.values.take(4).forEach { match ->
        match.method.addInstructions(0, earlyReturnSmali(match.originalMethod.returnType))
    }
}
