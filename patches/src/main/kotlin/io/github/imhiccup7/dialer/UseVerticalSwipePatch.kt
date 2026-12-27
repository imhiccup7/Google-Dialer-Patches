package io.github.imhiccup7.dialer

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val ANSWER_METHOD_TYPES_CLASS =
    "com/android/dialer/incall/answer/method/ui/AnswerMethodTypes"
private const val SELECTED_FLING = "Answer method selected: FLING_UP_DOWN"
private const val SELECTED_HORIZONTAL = "Answer method selected: HORIZONTAL_SWIPE"
private const val SELECTED_TWO_BUTTONS = "Answer method selected: TWO_BUTTONS"

/**
 * Restores Google Phone's legacy vertical swipe-up/down incoming call gesture.
 *
 * Replaces only the `HORIZONTAL_SWIPE` return value in `AnswerMethodTypes.computeMethodType`
 * with the `FLING_UP_DOWN` value so `TWO_BUTTONS` (TalkBack / hardware keyboards),
 * `TWO_BUTTONS_LARGE_SCREEN` (tablets), and `ANSWER_UNSUPPORTED` (cover screens) are preserved.
 * Because Google Phone handles both Horizontal swipe and Single tap inside the same
 * `HORIZONTAL_SWIPE` fragment, this replaces both with vertical swipe.
 */
@Suppress("unused")
val useVerticalSwipePatch = patch(
    name = "Use vertical swipe for incoming calls",
    description = "Restores the legacy swipe-up to answer and swipe-down to decline gesture instead of horizontal swipe (also replaces Single tap).",
    default = true,
) {
    compatibleWith(GOOGLE_PHONE_COMPATIBILITY)

    execute {
        requireGooglePhone("UseVerticalSwipePatch")

        val match = Fingerprint(
            returnType = "I",
            parameters = listOf("Landroid/app/Activity;", "Ljava/lang/Boolean;", "Z"),
            filters = listOf(string(SELECTED_HORIZONTAL)),
            custom = { method, _ ->
                method.implementation != null &&
                    method.exactStrings().containsAll(
                        setOf(
                            ANSWER_METHOD_TYPES_CLASS,
                            SELECTED_FLING,
                            SELECTED_HORIZONTAL,
                            SELECTED_TWO_BUTTONS,
                        ),
                    )
            },
        ).matchAllOrNull().orEmpty()
            .distinctBy { it.originalMethod.signature() }
            .singleOrNull()
            ?: throw PatchException(
                "UseVerticalSwipePatch: AnswerMethodTypes.computeMethodType not found or ambiguous",
            )

        val insns = match.method.implementation?.instructions?.toList()
            ?: throw PatchException("UseVerticalSwipePatch: computeMethodType has no instructions")

        val (_, flingConst) = findBranchReturnConst(insns, SELECTED_FLING)
        val (horizIndex, horizConst) = findBranchReturnConst(insns, SELECTED_HORIZONTAL)

        val flingValue = (flingConst as NarrowLiteralInstruction).narrowLiteral
        val horizValue = (horizConst as NarrowLiteralInstruction).narrowLiteral
        if (horizValue == flingValue) return@execute

        val reg = (horizConst as OneRegisterInstruction).registerA
        match.method.replaceInstruction(horizIndex, "const/4 v$reg, $flingValue")
    }
}

private fun findBranchReturnConst(
    insns: List<Instruction>,
    anchor: String,
): Pair<Int, Instruction> {
    val anchorIndex = insns.indexOfFirst { it.stringValue() == anchor }
    if (anchorIndex < 0) {
        throw PatchException("UseVerticalSwipePatch: anchor \"$anchor\" not found")
    }
    for (i in anchorIndex + 1 until insns.size) {
        val insn = insns[i]
        if (insn.opcode == Opcode.CONST_STRING || insn.opcode == Opcode.CONST_STRING_JUMBO) break
        if (insn.opcode == Opcode.CONST_4 && insn is NarrowLiteralInstruction && insn is OneRegisterInstruction) {
            return i to insn
        }
    }
    throw PatchException("UseVerticalSwipePatch: return constant after \"$anchor\" not found")
}
