package app.morphe.patches.mfp.misc.gms

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.string
import app.morphe.patcher.methodCall
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import app.morphe.patcher.StringComparisonType
import app.morphe.patches.mfp.misc.extension.sharedExtensionPatch
import app.morphe.patches.mfp.shared.Constants.COMPATIBILITY_MFP
import app.morphe.patches.mfp.misc.gms.Constants.ACTIONS
import app.morphe.patches.mfp.misc.gms.Constants.AUTHORITIES
import app.morphe.patches.mfp.misc.gms.Constants.PERMISSIONS
import app.morphe.patcher.util.returnEarly
import app.morphe.util.setExtensionIsPatchIncluded
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import org.w3c.dom.Element

private const val MFP_PACKAGE_NAME = "com.myfitnesspal.android"

/** SHA-1 of the certificate MyFitnessPal is signed with, which GmsCore reports to Google. */
private const val MFP_SIGNATURE = "ea6a67cf91bc547ad216206d2bb2d5531f4a3573"

/** The vendor of the GmsCore builds Morphe uses (as the YouTube patches). */
private const val GMS_CORE_VENDOR_GROUP_ID = "app.revanced"

private const val EXTENSION_CLASS = "Lapp/morphe/extension/mfp/patches/GmsCoreSupportPatch;"

/** GoogleApiAvailability.isGooglePlayServicesAvailable(Context, int): an instance method here. */
internal object GooglePlayServicesAvailableFingerprint : Fingerprint(
    returnType = "I",
    parameters = listOf("Landroid/content/Context;", "I"),
    filters = listOf(string("MetadataValueReader"), string("This should never happen.")),
)

private const val LOGIN_ACTIVITY = "Lcom/myfitnesspal/feature/registration/ui/activity/LoginActivity;"
private const val GOOGLE_DATA = "Lcom/myfitnesspal/feature/registration/model/GoogleData;"
private const val BRIDGE_CLASS = "Lapp/morphe/extension/mfp/signin/GoogleSignInBridgeActivity;"

/** The sign-in screen's start of Google sign-in, which requests One Tap. */
internal object LoginGoogleSignInFingerprint : Fingerprint(
    definingClass = LOGIN_ACTIVITY,
    returnType = "V",
    parameters = listOf("Z"),
    filters = listOf(
        methodCall(returnType = "Lcom/google/android/gms/auth/api/identity/BeginSignInRequest;")
    ),
)

/** The sign-in screen's handler of a One Tap result, which passes the account on as GoogleData. */
internal object LoginGoogleResultFingerprint : Fingerprint(
    definingClass = LOGIN_ACTIVITY,
    returnType = "V",
    parameters = listOf("Landroidx/activity/result/ActivityResult;", "Z"),
    filters = listOf(methodCall(parameters = listOf("Z", GOOGLE_DATA))),
)

private val gmsCoreSupportResourcePatch = resourcePatch {
    execute {
        // GmsCore's manifest changes, as in the YouTube GmsCore support. The package name is
        // left as is: "Clone app" changes it when the user wants it changed.
        val manifest = get("AndroidManifest.xml")
        manifest.writeText(
            mapOf(
                "com.google.android.c2dm" to "$GMS_CORE_VENDOR_GROUP_ID.android.c2dm",
                "</queries>" to "<package android:name=\"$GMS_CORE_VENDOR_GROUP_ID.android.gms\"/></queries>",
            ).entries.fold(manifest.readText()) { text, (from, to) -> text.replace(from, to) }
        )

        // The Google sign-in screen used instead of One Tap.
        document("AndroidManifest.xml").use { document ->
            val application = document.getElementsByTagName("application").item(0) as Element
            application.appendChild(document.createElement("activity").apply {
                setAttribute("android:name", "app.morphe.extension.mfp.signin.GoogleSignInBridgeActivity")
                setAttribute("android:exported", "false")
                setAttribute("android:theme", "@style/Mfp.Theme.TranslucentOverlay")
            })
        }

        // GmsCore signs requests as the original app, so Google accepts MyFitnessPal's sign-in.
        document("AndroidManifest.xml").use { document ->
            val application = document.getElementsByTagName("application").item(0) as Element
            mapOf(
                "$GMS_CORE_VENDOR_GROUP_ID.android.gms.SPOOFED_PACKAGE_NAME" to MFP_PACKAGE_NAME,
                "$GMS_CORE_VENDOR_GROUP_ID.android.gms.SPOOFED_PACKAGE_SIGNATURE" to MFP_SIGNATURE,
                "app.revanced.MICROG_PACKAGE_NAME" to "$GMS_CORE_VENDOR_GROUP_ID.android.gms",
            ).forEach { (name, value) ->
                application.appendChild(document.createElement("meta-data").apply {
                    setAttribute("android:name", name)
                    setAttribute("android:value", value)
                })
            }
        }
    }
}

@Suppress("unused")
val gmsCoreSupportPatch = bytecodePatch(
    name = "GmsCore support",
    description = "Uses GmsCore (microG) instead of Google Play services, so Google sign-in works " +
            "in the patched app. Requires GmsCore to be installed.",
) {
    compatibleWith(COMPATIBILITY_MFP)

    dependsOn(gmsCoreSupportResourcePatch, sharedExtensionPatch)

    execute {
        // Google Play services availability checks: report it as available.
        // GmsCore is not signed by Google, which these checks would report as SERVICE_INVALID.
        // Done before the string rewrite below, which changes a string GooglePlayUtilityFingerprint matches.
        ServiceCheckFingerprint.methodOrNull?.returnEarly()
        GooglePlayUtilityFingerprint.methodOrNull?.returnEarly(0)
        GooglePlayServicesAvailableFingerprint.method.returnEarly(0)

        // Point Google Play services names (packages, permissions, actions, providers) at GmsCore.
        val exact = mutableMapOf(
            "com.google" to GMS_CORE_VENDOR_GROUP_ID,
            "com.google.android.gms" to "$GMS_CORE_VENDOR_GROUP_ID.android.gms",
            "subscribedfeeds" to "$GMS_CORE_VENDOR_GROUP_ID.subscribedfeeds",
        )
        (PERMISSIONS + ACTIONS + AUTHORITIES).forEach {
            exact[it] = it.replace("com.google", GMS_CORE_VENDOR_GROUP_ID)
        }
        fun transform(value: String): String? {
            exact[value]?.let { return it }
            if (!value.startsWith("content://")) return null
            for (authority in AUTHORITIES + "subscribedfeeds") {
                if (value.startsWith("content://$authority")) {
                    val to = if (authority == "subscribedfeeds") "$GMS_CORE_VENDOR_GROUP_ID.subscribedfeeds"
                    else authority.replace("com.google", GMS_CORE_VENDOR_GROUP_ID)
                    return value.replace("content://$authority", "content://$to")
                }
            }
            return null
        }

        exact.keys.forEach { from ->
            Fingerprint(filters = listOf(string(from))).matchAllOrNull()?.forEach { match ->
                match.method.apply {
                    instructions.indices.reversed().forEach { index ->
                        val instruction = getInstruction(index)
                        val value = ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string
                        if (value != from) return@forEach
                        val register = (instruction as OneRegisterInstruction).registerA
                        replaceInstruction(index, "const-string v$register, \"${transform(value)}\"")
                    }
                }
            }
        }
        AUTHORITIES.forEach { authority ->
            Fingerprint(filters = listOf(string("content://$authority", comparison = StringComparisonType.STARTS_WITH))).matchAllOrNull()
                ?.forEach { match ->
                    match.method.apply {
                        instructions.indices.reversed().forEach { index ->
                            val instruction = getInstruction(index)
                            val value = ((instruction as? ReferenceInstruction)?.reference as? StringReference)?.string
                                ?: return@forEach
                            val to = transform(value) ?: return@forEach
                            val register = (instruction as OneRegisterInstruction).registerA
                            replaceInstruction(index, "const-string v$register, \"$to\"")
                        }
                    }
                }
        }


        // GmsCore has no One Tap: sign in with the classic Google sign-in screen instead.
        LoginGoogleSignInFingerprint.method.addInstructionsWithLabels(
            0,
            """
                invoke-static { p0, p1 }, $BRIDGE_CLASS->startSignIn(Landroid/app/Activity;Z)Z
                move-result v0
                if-eqz v0, :one_tap
                return-void
                :one_tap
                nop
            """
        )
        LoginGoogleResultFingerprint.method.apply {
            val handlerIndex = instructions.indexOfFirst {
                ((it as? ReferenceInstruction)?.reference as? MethodReference)?.let { ref ->
                    ref.parameterTypes.map(CharSequence::toString) == listOf("Z", GOOGLE_DATA)
                } == true
            }
            val handler = getInstruction<ReferenceInstruction>(handlerIndex).reference as MethodReference
            // The view model getter: the screen's no-argument method returning the handler's class.
            val getter = (handlerIndex downTo 0).firstNotNullOf { index ->
                ((getInstruction(index) as? ReferenceInstruction)?.reference as? MethodReference)?.takeIf { ref ->
                    ref.definingClass == LOGIN_ACTIVITY && ref.parameterTypes.isEmpty() &&
                        ref.returnType == handler.definingClass
                }
            }
            mutableClassDefBy(BRIDGE_CLASS).methods.first { it.name == "handlerNames" }.apply {
                val index = instructions.indexOfFirst { it.opcode == Opcode.CONST_STRING }
                val register = getInstruction<OneRegisterInstruction>(index).registerA
                replaceInstruction(index, "const-string v$register, \"${getter.name},${handler.name}\"")
            }
        }

        setExtensionIsPatchIncluded(EXTENSION_CLASS)
    }
}
