// Adapted from MoHamed-B-M/Google-phone-enhancement (GPLv3).
package io.github.imhiccup7.dialer

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.Match
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.packageMetadata
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.MethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.util.logging.Logger

private val logger = Logger.getLogger("io.github.imhiccup7.dialer.IncomingCallSpeedPatch")

private val CALLER_ID_ANCHORS = listOf(
    "CallerInfo", "getCallerInfo", "performLookup", "lookupCallerId", "mdisync", "reverseLookup",
)
private val SPAM_ANCHORS = listOf("SpamFilter", "SpamDetection", "isSpam", "SpamSignal", "SpamReason")
private val PHOTO_ANCHORS = listOf("callerPhoto", "contactPhoto", "loadPhoto", "photoUri", "CachedImage")
private val REMOTE_ANCHORS = listOf("DroidGuard", "droidguard", "remoteFlag", "RemoteConfig", "flagFetch")

private val DELAY_CONSTANTS = setOf(2000L, 3000L, 5000L, 10000L, 15000L, 20000L, 30000L)
private val SCHEDULING_METHOD_NAMES = setOf(
    "postDelayed", "sendEmptyMessageDelayed", "sendMessageDelayed", "schedule", "sleep", "await",
)

/**
 * Incoming-call speed / delay reduction.
 *
 * Categories that cannot be found (for example on builds with fully obfuscated identifiers
 * such as 251.0.1043207106-publicbeta-downloadable) are skipped with a warning.
 */
@Suppress("unused")
val incomingCallSpeedPatch = patch(
    name = "Incoming call speed and delay reduction",
    description = "Skips non-critical caller ID, spam, photo, remote flag and DroidGuard waits and caps identifiable incoming-call delays at 50 ms.",
    default = true,
) {
    compatibleWith(GOOGLE_PHONE_COMPATIBILITY)

    execute {
        requireGooglePhone("IncomingCallSpeedPatch")
        shortCircuitWaits("caller ID", CALLER_ID_ANCHORS, listOf("lookup", "fetch", "sync", "wait", "caller"))
        shortCircuitWaits("spam", SPAM_ANCHORS, listOf("spam", "detect", "check", "classify"))
        shortCircuitWaits("caller photo", PHOTO_ANCHORS, listOf("photo", "image", "avatar", "load"))
        shortCircuitWaits("remote flag and DroidGuard", REMOTE_ANCHORS, listOf("flag", "remote", "droidguard", "fetch", "check"))
        capHardcodedDelays()
    }
}

private fun shortCircuitWaits(label: String, anchors: List<String>, nameParts: List<String>) {
    val found = LinkedHashMap<String, Match>()

    anchors.forEach { anchor ->
        val fingerprint = Fingerprint(
            filters = listOf(string(anchor)),
            custom = { method, _ ->
                method.hasAnyString(anchor) &&
                    method.implementation != null &&
                    !method.isConstructor() &&
                    (method.returnType == "V" || method.returnType == "Z") &&
                    method.hasAnyNamePart(*nameParts.toTypedArray())
            },
        )

        fingerprint.matchAllOrNull().orEmpty().forEach { match ->
            found.putIfAbsent(match.originalMethod.signature(), match)
        }
    }

    if (found.isEmpty()) {
        logger.warning(
            "IncomingCallSpeedPatch: no $label wait target found in ${packageMetadata.versionName}; " +
                "skipping category (string anchors changed or build uses obfuscated identifiers)",
        )
        return
    }

    found.values.take(8).forEach { match ->
        match.method.addInstructions(0, earlyReturnSmali(match.originalMethod.returnType))
    }
}

private fun capHardcodedDelays() {
    val fingerprint = Fingerprint(
        custom = { method, classDef ->
            val body = method.implementation ?: return@Fingerprint false
            if (method.isConstructor()) return@Fingerprint false

            val isDialerClass = classDef.type.contains("call", ignoreCase = true) ||
                classDef.type.contains("incall", ignoreCase = true) ||
                classDef.type.contains("dialer", ignoreCase = true)
            val isDelayMethod = method.hasAnyNamePart("delay", "wait", "timeout", "ring", "incoming", "debounce")
            if (!isDelayMethod && !(isDialerClass && body.callsScheduler())) return@Fingerprint false

            body.instructions.any { it.isTargetDelayConstant() }
        },
    )

    var patched = 0
    fingerprint.matchAllOrNull().orEmpty()
        .distinctBy { it.originalMethod.signature() }
        .forEach { match ->
            val instructions = match.method.implementation?.instructions ?: return@forEach
            instructions.forEachIndexed { index, instruction ->
                if (!instruction.isTargetDelayConstant()) return@forEach
                val register = (instruction as? OneRegisterInstruction)?.registerA ?: return@forEach
                if (register > 255) return@forEach
                // 0x32 is 50 ms. Delays are bounded, never removed completely.
                match.method.replaceInstruction(index, "const-wide/16 v$register, 0x32")
                patched++
            }
        }

    if (patched == 0) {
        logger.warning(
            "IncomingCallSpeedPatch: no hardcoded incoming-call delay constant found in " +
                "${packageMetadata.versionName}; skipping delay capping (build uses obfuscated " +
                "class names, so delay sites cannot be identified safely)",
        )
    }
}

private fun MethodImplementation.callsScheduler(): Boolean =
    instructions.any { instruction ->
        val ref = (instruction as? ReferenceInstruction)?.reference as? MethodReference
        ref != null && ref.name in SCHEDULING_METHOD_NAMES
    }

private fun Instruction.isTargetDelayConstant(): Boolean =
    (opcode == Opcode.CONST_WIDE_16 || opcode == Opcode.CONST_WIDE_32 || opcode == Opcode.CONST_WIDE) &&
        (this as? WideLiteralInstruction)?.wideLiteral in DELAY_CONSTANTS
