package app.morphe.patches.yahoofantasy.players

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.string
import app.morphe.patches.yahoofantasy.misc.settings.settingsPatch
import app.morphe.patches.yahoofantasy.shared.Constants.COMPATIBILITY_YAHOO_FANTASY
import app.morphe.util.setExtensionIsPatchIncluded
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val EXTENSION_CLASS = "Lapp/morphe/extension/yahoofantasy/patches/PlayersFiltersPatch;"

private const val PLAYERS_VIEW_MODEL =
    "Lcom/yahoo/mobile/client/android/fantasyfootball/playerstab/PlayersTabViewModel;"
private const val LEAGUE_SETTINGS = "Lcom/yahoo/mobile/client/android/fantasyfootball/data/model/LeagueSettings;"
private const val STATUS_FILTER = "Lcom/yahoo/mobile/client/android/fantasyfootball/data/StatusFilter;"
private const val DISPLAY_STAT_FILTER = "Lcom/yahoo/mobile/client/android/fantasyfootball/data/DisplayStatFilter;"
private const val PLAYER_FILTER = "Lcom/yahoo/mobile/client/android/fantasyfootball/draft/models/PlayerFilter;"
private const val SET_PENDING_FILTERS =
    "Lcom/yahoo/mobile/client/android/fantasyfootball/playerstab/PlayersTabViewModel\$setPendingFilters\$1;"

/** The default filters of the Players tab, for a league. Found by its null check text. */
internal object DefaultPlayersFiltersFingerprint : Fingerprint(
    definingClass = PLAYERS_VIEW_MODEL,
    parameters = listOf(LEAGUE_SETTINGS),
    filters = listOf(string("getDefaultFilter(...)")),
)

@Suppress("unused")
val playersFiltersPatch = bytecodePatch(
    name = "Remember Players filters",
    description = "Opens the Players tab with the filters last used for each sport, such as " +
        "the stats period and position, instead of the defaults.",
) {
    compatibleWith(COMPATIBILITY_YAHOO_FANTASY)

    dependsOn(settingsPatch)

    execute {
        val defaults = DefaultPlayersFiltersFingerprint.method
        val filtersClass = defaults.returnType

        // The defaults: replace the status, stats and position values before the filters are built.
        val instructions = defaults.instructions.toList()
        fun resultRegister(returnType: String): Int {
            val index = instructions.indexOfFirst {
                ((it as? ReferenceInstruction)?.reference as? MethodReference)?.returnType == returnType
            }
            check(index >= 0 && instructions[index + 1].opcode == Opcode.MOVE_RESULT_OBJECT) {
                "Default $returnType not found"
            }
            return (instructions[index + 1] as OneRegisterInstruction).registerA
        }
        val statRegister = resultRegister(DISPLAY_STAT_FILTER)
        val positionRegister = resultRegister(PLAYER_FILTER)
        val statusIndex = instructions.indexOfFirst {
            it.opcode == Opcode.SGET_OBJECT &&
                ((it as ReferenceInstruction).reference as FieldReference).type == STATUS_FILTER
        }
        check(statusIndex >= 0) { "Default status not found" }
        val statusRegister = (instructions[statusIndex] as OneRegisterInstruction).registerA
        val leagueRegister = defaults.implementation!!.registerCount - 1 // p1
        check(listOf(statRegister, positionRegister, statusRegister, leagueRegister).all { it < 16 }) {
            "Unexpected default filters registers"
        }

        // After the last of the three values, and before any is used.
        val positionIndex = instructions.indexOfFirst {
            ((it as? ReferenceInstruction)?.reference as? MethodReference)?.returnType == PLAYER_FILTER
        }
        check(positionIndex > statusIndex) { "Unexpected default filters order" }
        defaults.addInstructions(
            positionIndex + 2,
            """
                invoke-static { v$statusRegister, v$leagueRegister }, $EXTENSION_CLASS->defaultStatus(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v$statusRegister
                check-cast v$statusRegister, $STATUS_FILTER
                invoke-static { v$statRegister, v$leagueRegister }, $EXTENSION_CLASS->defaultStatFilter(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v$statRegister
                check-cast v$statRegister, $DISPLAY_STAT_FILTER
                invoke-static { v$positionRegister, v$leagueRegister }, $EXTENSION_CLASS->defaultPosition(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v$positionRegister
                check-cast v$positionRegister, $PLAYER_FILTER
            """
        )

        val viewModel = mutableClassDefBy(PLAYERS_VIEW_MODEL)

        // Each change of the filters goes through the method that fits the sorting to them:
        // (filters, screen data) returns the filters. Remember them there.
        val fitSorting = viewModel.methods.filter { method ->
            method.returnType == filtersClass &&
                method.parameterTypes.size == 2 &&
                method.parameterTypes[0].toString() == filtersClass &&
                method.parameterTypes[1].toString() != LEAGUE_SETTINGS &&
                method.instructions.any {
                    ((it as? ReferenceInstruction)?.reference as? MethodReference)?.name == "isPointsUsed"
                }
        }
        check(fitSorting.size == 1) { "Expected one filters sorting method, found ${fitSorting.size}" }
        fitSorting.single().addInstruction(
            0,
            "invoke-static/range { p1 .. p2 }, $EXTENSION_CLASS->onFiltersChanged(Ljava/lang/Object;Ljava/lang/Object;)V"
        )

        // The filter sheet's Apply and Reset: (state, screen data, pending filters or null for a reset).
        val setPendingFilters = viewModel.methods.filter { method ->
            method.instructions.any {
                it.opcode == Opcode.NEW_INSTANCE &&
                    ((it as ReferenceInstruction).reference as TypeReference).type == SET_PENDING_FILTERS
            }
        }
        check(setPendingFilters.size == 1) { "Expected one set pending filters method, found ${setPendingFilters.size}" }
        setPendingFilters.single().addInstruction(
            0,
            "invoke-static/range { p2 .. p3 }, $EXTENSION_CLASS->onFiltersSet(Ljava/lang/Object;Ljava/lang/Object;)V"
        )

        setExtensionIsPatchIncluded(EXTENSION_CLASS)
    }
}
