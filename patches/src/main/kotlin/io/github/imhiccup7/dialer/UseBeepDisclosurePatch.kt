package io.github.imhiccup7.dialer

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val BEEP_ENABLED_CLASS =
    "com/android/dialer/callrecording/disclosure/impl/beepsound/BeepSoundCallRecordingDisclosureEnabledFn"
private const val BEEP_ENABLED_FILE = "BeepSoundCallRecordingDisclosureEnabledFn.kt"
private const val BEEP_GEOFENCE_METHOD = "withinBeepSoundAvailableCountriesGeofence"
private const val DISABLED_BY_GEOFENCE = "disabled by geofence"

private const val DISCLOSURE_TYPE_UNSPECIFIED = "CALL_RECORDING_DISCLOSURE_TYPE_UNSPECIFIED"
private const val DISCLOSURE_TYPE_BEEP = "BEEP_SOUND"
private const val DISCLOSURE_TYPE_BUILT_IN = "BUILT_IN"
private const val DISCLOSURE_NOT_FOUND = "Disclosure not found for type: "
private const val GET_KEYS = "<get-keys>(...)"
private const val COROUTINE_RESUME = "call to 'resume' before 'invoke' with coroutine"

/**
 * Forces Google Phone's built-in start/end beep tone instead of the spoken recording announcement.
 *
 * 1. BeepSoundCallRecordingDisclosureEnabledFn.isEnabled() -> true (registers BEEP_SOUND in the
 *    disclosure map and enables the beep toggle in settings).
 * 2. Disclosure selector suspend method -> returns BEEP_SOUND enum constant directly so start/end
 *    always play `starting_beep_sound.ogg` / `ending_beep_sound.ogg` without spoken voice prompts.
 */
@Suppress("unused")
val useBeepDisclosurePatch = patch(
    name = "Use beep instead of recording announcement",
    description = "Plays Google Phone's built-in start/end beep tone instead of the spoken call recording announcement.",
    default = true,
) {
    compatibleWith(GOOGLE_PHONE_COMPATIBILITY)

    execute {
        requireGooglePhone("UseBeepDisclosurePatch")

        val beepEnabled = findBeepEnabledMethod()
        forceReturnTrue(beepEnabled.method)

        val (enumClass, beepField) = findBeepEnumField()
        val selector = findDisclosureSelector(enumClass)
        val insns = selector.method.implementation?.instructions
        val alreadyPatched = insns != null && insns.size >= 2 &&
            insns[0].opcode == Opcode.SGET_OBJECT &&
            ((insns[0] as? ReferenceInstruction)?.reference as? FieldReference)?.let {
                it.definingClass == enumClass && it.name == beepField && it.type == enumClass
            } == true &&
            insns[1].opcode == Opcode.RETURN_OBJECT &&
            (insns[0] as? OneRegisterInstruction)?.registerA == (insns[1] as? OneRegisterInstruction)?.registerA
        if (!alreadyPatched) {
            selector.method.addInstructions(
                0,
                """
                    sget-object t0, $enumClass->$beepField:$enumClass
                    return-object t0
                """.trimIndent(),
            )
        }
    }
}

private fun findBeepEnabledMethod() =
    Fingerprint(
        returnType = "Z",
        parameters = emptyList(),
        filters = listOf(string(BEEP_ENABLED_CLASS)),
        custom = { method, _ ->
            method.implementation != null &&
                method.exactStrings().containsAll(
                    setOf(BEEP_ENABLED_CLASS, BEEP_ENABLED_FILE, BEEP_GEOFENCE_METHOD, DISABLED_BY_GEOFENCE),
                )
        },
    ).matchAllOrNull().orEmpty()
        .distinctBy { it.originalMethod.signature() }
        .singleOrNull()
        ?: throw PatchException(
            "UseBeepDisclosurePatch: BeepSoundCallRecordingDisclosureEnabledFn.isEnabled not found or ambiguous",
        )

private fun findBeepEnumField(): Pair<String, String> {
    val required = setOf(DISCLOSURE_TYPE_UNSPECIFIED, DISCLOSURE_TYPE_BEEP, DISCLOSURE_TYPE_BUILT_IN)
    val match = Fingerprint(
        returnType = "V",
        parameters = emptyList(),
        filters = listOf(string(DISCLOSURE_TYPE_BEEP)),
        custom = { method, _ ->
            method.name == "<clinit>" &&
                method.implementation != null &&
                method.exactStrings().containsAll(required)
        },
    ).matchAllOrNull().orEmpty()
        .distinctBy { it.originalMethod.signature() }
        .singleOrNull()
        ?: throw PatchException("UseBeepDisclosurePatch: disclosure type enum not found or ambiguous")

    val enumClass = match.originalMethod.definingClass
    val insns = match.originalMethod.implementation?.instructions?.toList()
        ?: throw PatchException("UseBeepDisclosurePatch: disclosure enum <clinit> has no instructions")
    val beepIndex = insns.indexOfFirst { it.stringValue() == DISCLOSURE_TYPE_BEEP }
    if (beepIndex < 0) {
        throw PatchException("UseBeepDisclosurePatch: BEEP_SOUND string not found in $enumClass.<clinit>")
    }

    val fieldRef = insns.drop(beepIndex + 1)
        .mapNotNull { insn ->
            if (insn.opcode != Opcode.SPUT_OBJECT) return@mapNotNull null
            (insn as? ReferenceInstruction)?.reference as? FieldReference
        }
        .firstOrNull { it.definingClass == enumClass && it.type == enumClass }
        ?: throw PatchException("UseBeepDisclosurePatch: BEEP_SOUND field not found in $enumClass.<clinit>")

    return enumClass to fieldRef.name
}

private fun findDisclosureSelector(enumClass: String) =
    Fingerprint(
        returnType = "Ljava/lang/Object;",
        filters = listOf(string(GET_KEYS)),
        custom = { method, classDef ->
            method.parameterTypes.size == 1 &&
                method.implementation != null &&
                method.exactStrings().containsAll(setOf(GET_KEYS, COROUTINE_RESUME)) &&
                method.implementation!!.instructions.any { insn ->
                    insn.opcode == Opcode.CHECK_CAST &&
                        ((insn as? ReferenceInstruction)?.reference as? TypeReference)?.type == enumClass
                } &&
                classDef.methods.any { m -> m.exactStrings().contains(DISCLOSURE_NOT_FOUND) }
        },
    ).matchAllOrNull().orEmpty()
        .distinctBy { it.originalMethod.signature() }
        .singleOrNull()
        ?: throw PatchException("UseBeepDisclosurePatch: disclosure selector method not found or ambiguous")
