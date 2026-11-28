package app.morphe.extension.mfp.signin;

import android.accounts.Account;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Parcelable;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;

import app.morphe.extension.mfp.patches.GmsCoreSupportPatch;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceUtils;

/**
 * Google sign-in through GmsCore (microG).
 * <p>
 * The sign-in screen uses Google One Tap, which GmsCore does not provide. This runs the
 * classic Google sign-in screen instead, which GmsCore does provide, and passes the signed
 * in account to the sign-in screen as One Tap would. Declared in the manifest by the
 * GmsCore support patch.
 */
@SuppressWarnings({"deprecation", "unused"})
public class GoogleSignInBridgeActivity extends Activity {
    private static final int REQUEST_SIGN_IN = 0x4D46;
    private static final String CLASS_OPTIONS = "com.google.android.gms.auth.api.signin.GoogleSignInOptions";
    private static final String CLASS_CONFIGURATION = "com.google.android.gms.auth.api.signin.internal.SignInConfiguration";
    private static final String CLASS_HUB = "com.google.android.gms.auth.api.signin.internal.SignInHubActivity";
    private static final String CLASS_SCOPE = "com.google.android.gms.common.api.Scope";
    private static final String CLASS_GOOGLE_DATA = "com.myfitnesspal.feature.registration.model.GoogleData";

    private static WeakReference<Activity> loginActivity = new WeakReference<>(null);
    private static boolean loginFlag;

    /** "view model getter,view model method": the sign-in screen's handler of a Google account. */
    private static String handlerNames() {
        return ""; // Modified during patching.
    }

    /**
     * Injection point. Called when Google sign-in starts on the sign-in screen.
     *
     * @return If the sign-in was started here instead of with One Tap.
     */
    public static boolean startSignIn(Activity activity, boolean flag) {
        if (!GmsCoreSupportPatch.isPatchIncluded() || !GmsCoreSupportPatch.isGmsCoreInstalled(activity)
                || GmsCoreSupportPatch.isGmsCoreOutdated(activity)) {
            return false;
        }
        loginActivity = new WeakReference<>(activity);
        loginFlag = flag;
        activity.startActivity(new Intent(activity, GoogleSignInBridgeActivity.class));
        return true;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) return;
        try {
            startActivityForResult(signInIntent(), REQUEST_SIGN_IN);
        } catch (Exception ex) {
            Logger.printException(() -> "GoogleSignInBridgeActivity start failure", ex);
            fail();
        }
    }

    /** The classic sign-in screen, asking for an ID token for MyFitnessPal's server. */
    private Intent signInIntent() throws Exception {
        ClassLoader loader = getClassLoader();
        Constructor<?> scope = Class.forName(CLASS_SCOPE, true, loader).getConstructor(int.class, String.class);
        ArrayList<Object> scopes = new ArrayList<>();
        for (String name : new String[]{"openid", "profile", "email"}) scopes.add(scope.newInstance(1, name));

        String serverClientId = getString(ResourceUtils.getStringIdentifier("server_client_id"));
        // GoogleSignInOptions(version, scopes, account, idTokenRequested, serverAuthCodeRequested,
        //                     forceCodeForRefreshToken, serverClientId, hostedDomain, extensions, logSessionId)
        Constructor<?> options = Class.forName(CLASS_OPTIONS, true, loader).getConstructor(
                int.class, ArrayList.class, Account.class, boolean.class, boolean.class, boolean.class,
                String.class, String.class, HashMap.class, String.class);
        Object signInOptions = options.newInstance(3, scopes, null, true, false, false,
                serverClientId, null, new HashMap<>(), null);

        Class<?> configurationClass = Class.forName(CLASS_CONFIGURATION, true, loader);
        Object configuration = configurationClass.getConstructor(String.class, signInOptions.getClass())
                .newInstance(getPackageName(), signInOptions);
        Bundle bundle = new Bundle();
        bundle.putParcelable("config", (Parcelable) configuration);
        Intent intent = new Intent("com.google.android.gms.auth.GOOGLE_SIGN_IN");
        intent.setClassName(this, CLASS_HUB);
        intent.putExtra("config", bundle);
        return intent;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_SIGN_IN) return;
        try {
            Object account = null;
            Object status = null;
            if (data != null) {
                data.setExtrasClassLoader(getClassLoader());
                account = data.getParcelableExtra("googleSignInAccount");
                status = data.getParcelableExtra("googleSignInStatus");
            }
            android.util.Log.i("MorpheGoogleSignIn", "result " + resultCode + ", status "
                    + (status == null ? null : field(status, "a")) + ", account " + (account != null)
                    + ", extras " + (data == null || data.getExtras() == null ? null : data.getExtras().keySet()));
            if (account == null) {
                // Cancelled, or failed: GmsCore shows its own errors.
                Logger.printInfo(() -> "Google sign-in returned no account, result " + resultCode);
                finish();
                return;
            }
            deliver(account);
        } catch (Exception ex) {
            Logger.printException(() -> "GoogleSignInBridgeActivity result failure", ex);
            fail();
            return;
        }
        finish();
    }

    /**
     * Passes the account to the sign-in screen as One Tap's credential would be:
     * GoogleData(idToken, email, displayName, givenName, familyName, photoUrl, password).
     * GoogleSignInAccount fields: b id token, c email, d display name, e photo, j given, k family name.
     */
    private void deliver(Object account) throws Exception {
        Activity login = loginActivity.get();
        if (login == null || login.isFinishing()) return;
        String idToken = (String) field(account, "b");
        String email = (String) field(account, "c");
        Uri photo = (Uri) field(account, "e");
        Object googleData = Class.forName(CLASS_GOOGLE_DATA, true, getClassLoader())
                .getConstructor(String.class, String.class, String.class, String.class, String.class,
                        String.class, String.class)
                .newInstance(idToken, email, field(account, "d"), field(account, "j"), field(account, "k"),
                        photo == null ? null : photo.toString(), null);

        String[] names = handlerNames().split(",");
        Method getter = findMethod(login.getClass(), names[0], 0);
        getter.setAccessible(true);
        Object viewModel = getter.invoke(login);
        Method handler = findMethod(viewModel.getClass(), names[1], 2);
        handler.setAccessible(true);
        android.util.Log.i("MorpheGoogleSignIn", "account: id token " + (idToken != null) + ", email " + (email != null));
        handler.invoke(viewModel, loginFlag, googleData);
    }

    private void fail() {
        Toast.makeText(this, "Google sign-in failed", Toast.LENGTH_LONG).show();
        finish();
    }

    private static Object field(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(object);
    }

    private static Method findMethod(Class<?> type, String name, int parameters) throws NoSuchMethodException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            for (Method method : c.getDeclaredMethods()) {
                if (method.getName().equals(name) && method.getParameterTypes().length == parameters) return method;
            }
        }
        throw new NoSuchMethodException(name);
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }
}
