package app.morphe.patches.yahoofantasy.home

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.string
import app.morphe.patcher.StringComparisonType
import app.morphe.patches.yahoofantasy.misc.settings.settingsPatch
import app.morphe.patches.yahoofantasy.shared.Constants.COMPATIBILITY_YAHOO_FANTASY
import app.morphe.util.setExtensionIsPatchIncluded

private const val EXTENSION_CLASS = "Lapp/morphe/extension/yahoofantasy/patches/HomeItemsPatch;"

/**
 * The home screen's result of building its list of items: a mutable list that the screen then
 * shows. Found by its toString, whose text names it.
 */
internal object HomeItemsResultToStringFingerprint : Fingerprint(
    name = "toString",
    returnType = "Ljava/lang/String;",
    filters = listOf(string("BuildItemsResult(items=", StringComparisonType.CONTAINS)),
)

@Suppress("unused")
val homeItemsPatch = bytecodePatch(
    name = "Customize home screen",
    description = "Adds switches to the Morphe settings to hide parts of the home screen, such as the promo banners.",
) {
    compatibleWith(COMPATIBILITY_YAHOO_FANTASY)

    dependsOn(settingsPatch)

    execute {
        val resultClass = HomeItemsResultToStringFingerprint.originalClassDef.type
        val constructor = mutableClassDefBy(resultClass).methods.first { it.name == "<init>" }
        check(constructor.parameterTypes.first().toString() == "Ljava/util/ArrayList;") {
            "Unexpected home items result constructor"
        }

        // Filter the list as the result is built, before the screen gets it.
        constructor.addInstruction(
            0,
            "invoke-static/range { p1 .. p1 }, $EXTENSION_CLASS->filterItems(Ljava/util/List;)V"
        )

        setExtensionIsPatchIncluded(EXTENSION_CLASS)
    }
}
