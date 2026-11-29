package app.morphe.extension.yahoofantasy.patches;

import android.accounts.Account;
import android.app.Activity;
import android.app.ActivityOptions;
import android.content.Intent;
import android.content.IntentSender;
import android.os.Build;
import android.os.Bundle;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import app.morphe.extension.shared.Logger;

/**
 * Sign in with Google starts a screen of GmsCore (microG) with a PendingIntent that GmsCore made.
 * Android 14 and newer block that start unless the app that sends the PendingIntent allows it,
 * because GmsCore has no window of its own at that moment. The app sends it while one of its own
 * windows is showing, so this allows it.
 */
@SuppressWarnings("unused")
public final class GmsCoreSupportPatch {
    /**
     * Injection point. Replaces each Activity.startIntentSenderForResult call of the app.
     */
    public static void startIntentSenderForResult(Activity activity, IntentSender sender, int requestCode,
                                                  Intent fillInIntent, int flagsMask, int flagsValues,
                                                  int extraFlags, Bundle options)
            throws IntentSender.SendIntentException {
        activity.startIntentSenderForResult(sender, requestCode, fillInIntent, flagsMask, flagsValues,
                extraFlags, allowBackgroundStart(options));
    }

    @SuppressWarnings("deprecation")
    private static Bundle allowBackgroundStart(Bundle options) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return options;
        Bundle result = options != null ? new Bundle(options) : new Bundle();
        result.putAll(ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle());
        return result;
    }

    /**
     * The app's Google sign-in, remembered so its account can be read when it asks for access.
     */
    private static volatile WeakReference<Object> signIn = new WeakReference<>(null);

    /**
     * Injection point. Called when the app's Google sign-in starts.
     */
    public static void onSignInStarted(Object googleSignIn) {
        signIn = new WeakReference<>(googleSignIn);
    }

    /**
     * Injection point. Called with the request for access to the Google account, after the account
     * was picked. The app leaves the account out, so GmsCore asks again in a screen of its own. In a
     * cloned app that screen always fails, because GmsCore checks the package name there without
     * the cloned app's original name. Naming the picked account lets GmsCore answer without it.
     */
    public static void setPickedAccount(Object request) {
        try {
            String email = pickedEmail();
            if (email == null) return;
            for (Field field : request.getClass().getDeclaredFields()) {
                if (field.getType() != Account.class || Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                if (field.get(request) == null) field.set(request, new Account(email, "com.google"));
            }
        } catch (Exception ex) {
            Logger.printException(() -> "setPickedAccount failure", ex);
        }
    }

    /**
     * The email of the picked account: the sign-in's text field that holds an email address.
     */
    private static String pickedEmail() throws IllegalAccessException {
        Object googleSignIn = signIn.get();
        if (googleSignIn == null) return null;
        for (Field field : googleSignIn.getClass().getDeclaredFields()) {
            if (field.getType() != String.class || Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            Object value = field.get(googleSignIn);
            if (value instanceof String && ((String) value).matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
                return (String) value;
            }
        }
        return null;
    }
}
