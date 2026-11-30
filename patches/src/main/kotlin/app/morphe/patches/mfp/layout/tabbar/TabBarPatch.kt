package app.morphe.patches.mfp.layout.tabbar

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.anyInstruction
import app.morphe.patcher.opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.string
import app.morphe.patches.mfp.misc.settings.settingsPatch
import app.morphe.patches.mfp.shared.Constants.COMPATIBILITY_MFP
import app.morphe.patches.mfp.shared.Constants.TAB_BAR_VIEW
import app.morphe.patcher.util.findFreeRegister
import app.morphe.util.setExtensionIsPatchIncluded
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val EXTENSION_CLASS =
    "Lapp/morphe/extension/mfp/patches/TabBarPatch;"

private const val MAIN_ACTIVITY =
    "Lcom/myfitnesspal/feature/main/ui/MainActivity;"

private const val EXERCISE_ENTRY =
    "Lcom/myfitnesspal/shared/model/v2/MfpExerciseEntry;"

private const val TAB_LISTENER_INTERFACE =
    "Lcom/myfitnesspal/feature/main/ui/bottomNav/BottomNavWithAddButtonView\$a;"

/**
 * Constructor of the Coach bottom tab, which is reused as the Diary tab.
 */
internal object CoachTabConstructorFingerprint : Fingerprint(
    name = "<init>",
    filters = listOf(
        string("coach"),
        string("Coach"),
    )
)

/**
 * Bottom tab bar listener, called when a tab is tapped.
 */
internal object TabTappedFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L"),
    custom = { _, classDef ->
        classDef.interfaces.contains(TAB_LISTENER_INTERFACE)
    }
)

private const val DIARY_TAB_EXTENSION =
    "Lapp/morphe/extension/mfp/patches/DiaryTabPatch;"

internal object DiaryActivityOnCreateFingerprint : Fingerprint(
    definingClass = "Lcom/myfitnesspal/feature/diary/ui/diaryV2/DiaryV2Activity;",
    name = "onCreate",
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;"),
)

/**
 * The diary back arrow: an icon button composable called with the test tag "DiaryV2Back".
 */
internal object DiaryBackButtonFingerprint : Fingerprint(
    filters = listOf(
        string("DiaryV2Back"),
        anyInstruction(
            opcode(Opcode.INVOKE_STATIC),
            opcode(Opcode.INVOKE_STATIC_RANGE),
            location = MatchAfterWithin(25)
        ),
    )
)

@Suppress("unused")
val tabBarPatch = bytecodePatch(
    name = "Customize tab bar",
    description = "Adds options to show or hide tab bar items, and a Diary tab that opens the full diary."
) {
    compatibleWith(COMPATIBILITY_MFP)

    dependsOn(settingsPatch)

    execute {
        // The extension finds the tab bar view by its class name.
        if (classDefByOrNull(TAB_BAR_VIEW) == null) throw PatchException("Tab bar view $TAB_BAR_VIEW not found")

        val coachTabType = CoachTabConstructorFingerprint.originalClassDef.type
        val coachTabField = CoachTabConstructorFingerprint.originalClassDef.fields.first {
            it.type == coachTabType && AccessFlags.STATIC.isSet(it.accessFlags)
        }.name

        // Customize the tab list where the tab bar state is built.
        Fingerprint(
            accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
            parameters = listOf("Z", "Z", "Z"),
            filters = listOf(
                fieldAccess(opcode = Opcode.SGET_OBJECT, definingClass = coachTabType)
            )
        ).method.apply {
            val returnIndex = instructions.indexOfLast { it.opcode == Opcode.RETURN_OBJECT }
            val stateRegister = getInstruction<OneRegisterInstruction>(returnIndex).registerA
            val coachRegister = findFreeRegister(returnIndex, stateRegister)

            addInstructions(
                returnIndex,
                """
                    sget-object v$coachRegister, $coachTabType->$coachTabField:$coachTabType
                    invoke-static { v$stateRegister, v$coachRegister }, $EXTENSION_CLASS->customizeTabs(Ljava/lang/Object;Ljava/lang/Object;)V
                """
            )
        }

        // Open the diary when the Diary tab is tapped.
        TabTappedFingerprint.method.apply {
            val activityField = TabTappedFingerprint.originalClassDef.fields.first {
                it.type == MAIN_ACTIVITY
            }.name

            addInstructionsWithLabels(
                0,
                """
                    iget-object v0, p0, $definingClass->$activityField:$MAIN_ACTIVITY
                    invoke-static { p1, v0, p0 }, $EXTENSION_CLASS->onTabTapped(Ljava/lang/Object;Landroid/app/Activity;Ljava/lang/Object;)Z
                    move-result v0
                    if-eqz v0, :original
                    return-void
                    :original
                    nop
                """
            )
        }

        // Diary tab mode: tab bar in the diary screen, added after its content is set.
        DiaryActivityOnCreateFingerprint.method.apply {
            val returnIndex = instructions.indexOfLast { it.opcode == Opcode.RETURN_VOID }
            addInstructions(
                returnIndex,
                "invoke-static { p0 }, $DIARY_TAB_EXTENSION->onDiaryCreated(Landroid/app/Activity;)V"
            )
        }

        // Diary tab mode: hide the diary back arrow. The arrow is a shared icon button
        // composable called with the test tag "DiaryV2Back". Returning before the
        // composable starts its group is safe.
        DiaryBackButtonFingerprint.let {
            val iconButtonReference = it.instructionMatches.last()
                .getInstruction<ReferenceInstruction>().reference as MethodReference

            Fingerprint(
                definingClass = iconButtonReference.definingClass,
                name = iconButtonReference.name,
                returnType = "V",
                parameters = iconButtonReference.parameterTypes.map { type -> type.toString() },
            ).method.apply {
                // Static method: the test tag is the 5th parameter.
                val testTagRegister = "p4"
                addInstructionsWithLabels(
                    0,
                    """
                        invoke-static/range { $testTagRegister .. $testTagRegister }, $DIARY_TAB_EXTENSION->hideIconButton(Ljava/lang/String;)Z
                        move-result v0
                        if-eqz v0, :show
                        return-void
                        :show
                        nop
                    """
                )
            }
        }

        // Classic diary: name of the diary view model method that opens food logging for a meal.
        val logFoodMethodName = Fingerprint(
            returnType = "V",
            parameters = listOf("Ljava/lang/String;"),
            filters = listOf(string("diary_log_cta_tapped"))
        ).originalMethod.name

        mutableClassDefBy("Lapp/morphe/extension/mfp/patches/ClassicDiary;").methods
            .first { it.name == "logFoodMethodName" }
            .apply {
                val index = instructions.indexOfFirst { it.opcode == Opcode.CONST_STRING }
                val register = getInstruction<OneRegisterInstruction>(index).registerA
                replaceInstruction(index, "const-string v$register, \"$logFoodMethodName\"")
            }

        // Classic diary: diary event classes that take arguments, found by their text.
        val eventClasses = listOf(
            "FoodRowLongPressed(foodEntryId=",
            "ToggleRowSelection(foodEntryId=",
            "MoveToMeal(foodEntryId=",
        ).joinToString(";") { prefix ->
            val type = Fingerprint(
                name = "toString",
                returnType = "Ljava/lang/String;",
                filters = listOf(string(prefix))
            ).originalClassDef.type
            prefix.substringBefore('(') + "=" + type.substring(1, type.length - 1).replace('/', '.')
        }

        mutableClassDefBy("Lapp/morphe/extension/mfp/patches/ClassicDiary;").methods
            .first { it.name == "eventClassNames" }
            .apply {
                val index = instructions.indexOfFirst { it.opcode == Opcode.CONST_STRING }
                val register = getInstruction<OneRegisterInstruction>(index).registerA
                replaceInstruction(index, "const-string v$register, \"$eventClasses\"")
            }

        // Classic diary: the diary service methods that get an exercise entry by its local id and
        // delete it, found by their text. Passed as "service class,get method,delete method".
        val deleteExercise = Fingerprint(
            returnType = "Z",
            parameters = listOf(EXERCISE_ENTRY),
            filters = listOf(string("SYNCV2: public deleteExerciseEntryLocally local id = %s"))
        ).originalMethod
        val getExercise = Fingerprint(
            definingClass = deleteExercise.definingClass,
            returnType = EXERCISE_ENTRY,
            parameters = listOf("J"),
            filters = listOf(string("SELECT * FROM exercise_entries WHERE id = ?"))
        ).originalMethod
        val serviceClass = deleteExercise.definingClass.let { it.substring(1, it.length - 1).replace('/', '.') }

        mutableClassDefBy("Lapp/morphe/extension/mfp/patches/ClassicDiary;").methods
            .first { it.name == "exerciseServiceNames" }
            .apply {
                val index = instructions.indexOfFirst { it.opcode == Opcode.CONST_STRING }
                val register = getInstruction<OneRegisterInstruction>(index).registerA
                replaceInstruction(
                    index,
                    "const-string v$register, \"$serviceClass,${getExercise.name},${deleteExercise.name}\""
                )
            }

        // Classic diary: the app's "Diary complete!" sheet, the Compose function of the class that
        // draws the complete diary header: sheet(onDismiss, onViewProgress, modifier, composer, changed).
        val sheetClass = Fingerprint(filters = listOf(string("complete_diary_header")))
            .matchAllOrNull()!!.map { it.originalClassDef }.distinct().single()
        val sheet = sheetClass.methods.single { method ->
            AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType == "V" &&
                method.parameterTypes.map(CharSequence::toString).let { types ->
                    types.size == 5 && types[0] == "Lkotlin/jvm/functions/Function0;" &&
                        types[1] == "Lkotlin/jvm/functions/Function0;" && types[4] == "I"
                }
        }
        val sheetClassName = sheetClass.type.substring(1, sheetClass.type.length - 1).replace('/', '.')
        mutableClassDefBy("Lapp/morphe/extension/mfp/patches/CompleteDiarySheet;").methods
            .first { it.name == "sheetFunction" }
            .apply {
                val index = instructions.indexOfFirst { it.opcode == Opcode.CONST_STRING }
                val register = getInstruction<OneRegisterInstruction>(index).registerA
                replaceInstruction(index, "const-string v$register, \"$sheetClassName,${sheet.name}\"")
            }

        setExtensionIsPatchIncluded(EXTENSION_CLASS)
    }
}
