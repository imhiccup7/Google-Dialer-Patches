package io.github.imhiccup7.dialer

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.Match
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction21t
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val CAN_RECORD_CLASS = "com/android/dialer/callrecording/impl/canrecord/CanRecord"
private const val CAN_RECORD_FILE = "CanRecord.java"
private const val CAN_RECORD_METHOD = "canRecordCall"
private const val AUDIO_FEATURE = "com.google.android.apps.dialer.call_recording_audio"

private const val GEOFENCE_CLASS = "com/android/dialer/callrecording/impl/geofence/Geofence"
private const val GEOFENCE_FILE = "Geofence.java"
private const val GEOFENCE_METHOD = "withinCallRecordingGeoFence"

private const val PRODUCER_CLASS = "com/android/dialer/callrecording/impl/service/CallRecordingProducerModule"
private const val PRODUCER_FILE = "CallRecordingProducerModule.java"
private const val AUTO_RECORD_PRODUCER_METHOD = "produceShouldStartAutomaticRecordingForContact"

/**
 * Enables built-in call recording on all eligible calls (not just unknown numbers).
 *
 * 1. CanRecord.canRecordCall() -> true (bypasses country, Fermat, OEM, feature, and flag gates).
 * 2. Geofence.withinCallRecordingGeoFence() -> true (keeps automatic recording available).
 * 3. CallRecordingProducerModule.produceShouldStartAutomaticRecordingForContact():
 *    replaces `if-nez contactCount, :in_contacts` with `if-eqz nonContactsEnabled, :in_contacts`
 *    so turning on "Numbers not in your contacts" auto-records all calls, including saved
 *    contacts, while leaving "Selected numbers" intact when that toggle is off.
 */
@Suppress("unused")
val enableCallRecordingPatch = patch(
    name = "Enable call recording for all calls",
    description = "Unlocks built-in call recording and geofence checks, and makes 'Numbers not in your contacts' auto-record all calls (including saved contacts).",
    default = true,
) {
    compatibleWith(GOOGLE_PHONE_COMPATIBILITY)

    execute {
        requireGooglePhone("EnableCallRecordingPatch")

        val canRecord = findCanRecordMethod()
        forceReturnTrue(canRecord.method)

        val geofence = findGeofenceMethod()
        forceReturnTrue(geofence.method)

        patchAutoRecordAllCalls()
    }
}

internal fun findCanRecordMethod(): Match {
    val required = setOf(CAN_RECORD_CLASS, CAN_RECORD_FILE, CAN_RECORD_METHOD, AUDIO_FEATURE)
    return Fingerprint(
        returnType = "Z",
        parameters = emptyList(),
        filters = listOf(string(CAN_RECORD_CLASS)),
        custom = { method, _ ->
            method.implementation != null &&
                method.exactStrings().containsAll(required)
        },
    ).matchAllOrNull().orEmpty()
        .distinctBy { it.originalMethod.signature() }
        .singleOrNull()
        ?: throw PatchException("EnableCallRecordingPatch: CanRecord.canRecordCall not found or ambiguous")
}

private fun findGeofenceMethod(): Match {
    val required = setOf(GEOFENCE_CLASS, GEOFENCE_FILE, GEOFENCE_METHOD)
    return Fingerprint(
        returnType = "Z",
        parameters = emptyList(),
        filters = listOf(string(GEOFENCE_CLASS)),
        custom = { method, _ ->
            method.implementation != null &&
                method.exactStrings().containsAll(required)
        },
    ).matchAllOrNull().orEmpty()
        .distinctBy { it.originalMethod.signature() }
        .singleOrNull()
        ?: throw PatchException("EnableCallRecordingPatch: Geofence.withinCallRecordingGeoFence not found or ambiguous")
}

private fun patchAutoRecordAllCalls() {
    val required = setOf(
        PRODUCER_CLASS,
        PRODUCER_FILE,
        AUTO_RECORD_PRODUCER_METHOD,
        "not in contacts",
        "non contacts enabled",
        "in contacts",
    )
    val match = Fingerprint(
        parameters = listOf("Ljava/lang/Object;"),
        filters = listOf(string(AUTO_RECORD_PRODUCER_METHOD)),
        custom = { method, _ ->
            method.implementation != null &&
                method.exactStrings().containsAll(required)
        },
    ).matchAllOrNull().orEmpty()
        .distinctBy { it.originalMethod.signature() }
        .singleOrNull()
        ?: throw PatchException(
            "EnableCallRecordingPatch: produceShouldStartAutomaticRecordingForContact not found or ambiguous",
        )

    val instructions = match.method.implementation?.instructions
        ?: throw PatchException("EnableCallRecordingPatch: auto-record producer has no implementation")

    val sizeIndex = instructions.indexOfFirst { insn ->
        val ref = (insn as? ReferenceInstruction)?.reference as? MethodReference
        ref != null && ref.name == "size" && ref.returnType == "I" && ref.parameterTypes.isEmpty()
    }
    val notInContactsIndex = instructions.indexOfFirst { it.stringValue() == "not in contacts" }
    val nonContactsEnabledIndex = instructions.indexOfFirst { it.stringValue() == "non contacts enabled" }
    if (sizeIndex < 0 || notInContactsIndex <= sizeIndex || nonContactsEnabledIndex <= notInContactsIndex) {
        throw PatchException("EnableCallRecordingPatch: unexpected auto-record producer layout")
    }

    val contactBranchIndex = (sizeIndex until notInContactsIndex)
        .filter { instructions[it].opcode == Opcode.IF_NEZ }
        .singleOrNull()
        ?: throw PatchException("EnableCallRecordingPatch: missing or ambiguous contact-count branch")

    val nonContactsCheckIndex = (notInContactsIndex until nonContactsEnabledIndex)
        .filter { instructions[it].opcode == Opcode.IF_EQZ }
        .singleOrNull()
        ?: throw PatchException("EnableCallRecordingPatch: missing or ambiguous nonContactsEnabled branch")

    val contactBranch = instructions[contactBranchIndex] as? BuilderOffsetInstruction
        ?: throw PatchException("EnableCallRecordingPatch: contact-count branch is not mutable")
    val nonContactsReg = (instructions[nonContactsCheckIndex] as? OneRegisterInstruction)?.registerA
        ?: throw PatchException("EnableCallRecordingPatch: nonContactsEnabled branch has no register")
    if (nonContactsReg !in 0..255) {
        throw PatchException("EnableCallRecordingPatch: nonContactsEnabled register out of range: $nonContactsReg")
    }

    // Route saved contacts through the "not in contacts" branch whenever nonContactsEnabled is true.
    // When nonContactsEnabled is false, execution jumps to the original "in contacts" branch so
    // "Selected numbers" still works normally.
    match.method.replaceInstruction(
        contactBranchIndex,
        BuilderInstruction21t(Opcode.IF_EQZ, nonContactsReg, contactBranch.target),
    )
}

internal fun forceReturnTrue(method: MutableMethod) {
    val insns = method.implementation?.instructions
    if (insns != null && insns.size >= 2 &&
        insns[0].opcode == Opcode.CONST_4 &&
        insns[1].opcode == Opcode.RETURN &&
        (insns[0] as? OneRegisterInstruction)?.registerA == (insns[1] as? OneRegisterInstruction)?.registerA &&
        (insns[0] as? NarrowLiteralInstruction)?.narrowLiteral == 1
    ) {
        return
    }
    method.addInstructions(0, "const/4 t0, 0x1\nreturn t0")
}
