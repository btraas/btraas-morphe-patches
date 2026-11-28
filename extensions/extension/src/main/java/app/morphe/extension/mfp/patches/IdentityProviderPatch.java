package app.morphe.extension.mfp.patches;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * The sign-in code finds the app's sign-in data provider by its original authority,
 * "io.uacf.identity.provider.myfitnesspal". "Clone app" and "Allow side-by-side install"
 * rename that provider, so sign-in would fail. This returns the authority the app declares.
 */
@SuppressWarnings("unused")
public final class IdentityProviderPatch {
    private static final String IDENTITY_PROVIDER_AUTHORITY = "io.uacf.identity.provider.myfitnesspal";

    private static volatile String declaredAuthority;

    /**
     * Injection point.
     *
     * @return The authority this app declares for the sign-in data provider,
     *         or the given authority if it is not the sign-in data provider.
     */
    public static String authority(String authority) {
        if (!IDENTITY_PROVIDER_AUTHORITY.equals(authority)) return authority;
        String declared = declaredAuthority;
        if (declared == null) {
            declared = findDeclaredAuthority(authority);
            declaredAuthority = declared;
        }
        return declared;
    }

    /** The app's own provider authority that contains the original one, renamed or not. */
    private static String findDeclaredAuthority(String original) {
        try {
            Context context = Utils.getContext();
            ProviderInfo[] providers = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), PackageManager.GET_PROVIDERS).providers;
            if (providers != null) {
                for (ProviderInfo provider : providers) {
                    if (provider.authority == null) continue;
                    for (String declared : provider.authority.split(";")) {
                        if (declared.contains(original)) return declared;
                    }
                }
            }
            Logger.printDebug(() -> "Sign-in data provider not found, using " + original);
        } catch (Exception ex) {
            Logger.printException(() -> "findDeclaredAuthority failure", ex);
        }
        return original;
    }
}
