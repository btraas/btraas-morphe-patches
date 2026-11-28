package app.morphe.patches.mfp.goals

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import com.android.tools.smali.dexlib2.AccessFlags
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patches.mfp.misc.settings.settingsPatch
import app.morphe.patches.mfp.shared.Constants.COMPATIBILITY_MFP
import app.morphe.util.setExtensionIsPatchIncluded
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val EXTENSION_CLASS =
    "Lapp/morphe/extension/mfp/patches/CustomWeeklyGoalPatch;"

/**
 * Weekly goal picker dialog. Builds one item per weekly goal option.
 */
internal object WeeklyGoalPickerFingerprint : Fingerprint(
    name = "onCreateDialog",
    returnType = "Landroid/app/Dialog;",
    filters = listOf(
        fieldAccess(
            opcode = Opcode.SGET_OBJECT,
            definingClass = "Lcom/myfitnesspal/feature/goals/ui/adapter/GoalItem\$Weight;",
            name = "LOSE_ONE_HALF_POUNDS"
        )
    )
)

/**
 * Formats the stored weekly goal for display, rounded to a standard option.
 */
internal object WeeklyGoalFormatFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "Ljava/lang/String;",
    parameters = listOf("F"),
    filters = listOf(
        app.morphe.patcher.methodCall(
            returnType = "Lcom/myfitnesspal/feature/goals/ui/adapter/GoalItem\$Weight;",
            parameters = listOf("F"),
        )
    )
)

/**
 * Goals screen event bus subscriber, called with the option set in the Weekly Goal pop-up.
 */
internal object WeeklyGoalSelectedFingerprint : Fingerprint(
    name = "onWeightLossGoalDialogEvent",
    returnType = "V",
    parameters = listOf("L"),
)

/**
 * Calculates the daily calorie goal from the weekly goal, with a minimum of 1200 / 1500.
 */
internal object CalorieGoalFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    parameters = listOf("I", "Z", "F", "F", "Ljava/lang/String;", "F"),
    filters = listOf(
        app.morphe.patcher.literal(1200.0f),
        app.morphe.patcher.literal(1500.0f),
    )
)

@Suppress("unused")
val customWeeklyGoalPatch = bytecodePatch(
    name = "Custom weekly goal",
    description = "Adds options to the Weekly Goal pop-up to enter a custom amount, such as losing 2.5 lb per week."
) {
    compatibleWith(COMPATIBILITY_MFP)

    dependsOn(settingsPatch)

    execute {
        // Add the custom option when the picker stores its item list: this.items = list.
        WeeklyGoalPickerFingerprint.method.apply {
            val storeIndex = instructions.indexOfFirst {
                it.opcode == Opcode.IPUT_OBJECT &&
                    ((it as ReferenceInstruction).reference as FieldReference).type == "Ljava/util/ArrayList;"
            }
            val listRegister = getInstruction<TwoRegisterInstruction>(storeIndex).registerA

            addInstruction(
                storeIndex,
                "invoke-static/range { v$listRegister .. v$listRegister }, " +
                    "$EXTENSION_CLASS->addCustomOptions(Ljava/util/ArrayList;)V"
            )
        }

        // Display: the app rounds the stored goal to the nearest standard option.
        WeeklyGoalFormatFingerprint.method.addInstructionsWithLabels(
            0,
            """
                invoke-static { p0, p1 }, $EXTENSION_CLASS->formatWeeklyGoal(Ljava/lang/Object;F)Ljava/lang/String;
                move-result-object v0
                if-eqz v0, :original
                return-object v0
                :original
                nop
            """
        )

        // Ask for the amount when a "custom amount" option is set.
        WeeklyGoalSelectedFingerprint.method.addInstructionsWithLabels(
            0,
            """
                invoke-static { p0, p1 }, $EXTENSION_CLASS->onWeeklyGoalSelected(Ljava/lang/Object;Ljava/lang/Object;)Z
                move-result v0
                if-eqz v0, :original
                return-void
                :original
                nop
            """
        )

        // No minimum daily calorie goal (1200 / 1500) for custom weekly goals.
        CalorieGoalFingerprint.method.apply {
            val floors = setOf(1200.0f.toRawBits(), 1500.0f.toRawBits())
            val weeklyGoalRegister = "p5" // static (sex, isFemale, weight, height, age, weeklyGoal)
            instructions
                .withIndex()
                .filter { (_, instruction) ->
                    // 1200f fits const/high16, 1500f (0x44BB8000) needs a full const.
                    (instruction.opcode == Opcode.CONST_HIGH16 || instruction.opcode == Opcode.CONST) &&
                        (instruction as com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction)
                            .wideLiteral.toInt() in floors
                }
                .map { it.index }
                .reversed()
                .forEach { index ->
                    val register = getInstruction<OneRegisterInstruction>(index).registerA
                    addInstructions(
                        index + 1,
                        """
                            invoke-static { v$register, $weeklyGoalRegister }, $EXTENSION_CLASS->calorieFloor(FF)F
                            move-result v$register
                        """
                    )
                }
        }

        // Fasting adjustment: lower a custom loss goal that would need negative calories.
        CalorieGoalFingerprint.let { calorieGoal ->
            val calculatorType = calorieGoal.originalClassDef.type

            // No free registers at the start of this method: only parameters are used.
            calorieGoal.method.addInstructions(
                0,
                """
                    invoke-static/range { p0 .. p5 }, $EXTENSION_CLASS->adjustWeeklyGoal(IZFFLjava/lang/String;F)F
                    move-result p5
                """
            )

            // Goal preferences: calculates the daily calorie goal from the stored weekly goal.
            Fingerprint(
                returnType = "F",
                parameters = listOf("L"),
                filters = listOf(
                    app.morphe.patcher.methodCall(
                        definingClass = calculatorType,
                        name = calorieGoal.originalMethod.name,
                    )
                )
            ).method.apply {
                // The 'this' register is reused later in the method, so capture it at the start.
                val returnIndex = instructions.indexOfLast { it.opcode == Opcode.RETURN }
                addInstructions(
                    returnIndex,
                    "invoke-static { }, $EXTENSION_CLASS->afterCalorieGoalCalculated()V"
                )
                addInstructions(
                    0,
                    "invoke-static { p0 }, $EXTENSION_CLASS->beforeCalorieGoalCalculated(Ljava/lang/Object;)V"
                )
            }
        }

        setExtensionIsPatchIncluded(EXTENSION_CLASS)
    }
}
