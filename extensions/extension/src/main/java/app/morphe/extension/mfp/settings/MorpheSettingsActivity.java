package app.morphe.extension.mfp.settings;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.Toolbar;

import app.morphe.extension.mfp.settings.preference.MfpPreferenceFragment;
import app.morphe.extension.shared.Utils;

/**
 * Hosts the Morphe settings. Declared in the manifest by the settings patch
 * and opened from the More menu. Sub screens open as new instances of this activity.
 * <p>
 * The app bar is drawn in the layout instead of using the window action bar, because on
 * Android 15+ the app is drawn edge to edge and the window action bar then overlaps the list.
 */
@SuppressWarnings("deprecation")
public class MorpheSettingsActivity extends Activity {
    public static final String EXTRA_SCREEN = "morphe_screen";
    public static final String SCREEN_TODAY_LAYOUT = "today_layout";

    /**
     * Light or dark as the app shows it (Configuration.UI_MODE_NIGHT_*), or 0 if unknown.
     * The app applies its Appearance setting to its own screens only, so this is taken from
     * the screen that opens the settings.
     */
    private static int appNightMode;

    /** Remembers the light or dark mode of the app screen that opens the settings. */
    public static void rememberNightMode(Context context) {
        int night = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        if (night != Configuration.UI_MODE_NIGHT_UNDEFINED) appNightMode = night;
    }

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(newBase);
        if (appNightMode != 0) {
            Configuration override = new Configuration();
            override.uiMode = (newBase.getResources().getConfiguration().uiMode
                    & ~Configuration.UI_MODE_NIGHT_MASK) | appNightMode;
            applyOverrideConfiguration(override);
        }
    }

    public static void openScreen(Context context, String screen) {
        rememberNightMode(context);
        Intent intent = new Intent(context, MorpheSettingsActivity.class);
        intent.putExtra(EXTRA_SCREEN, screen);
        context.startActivity(intent);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Utils.setContext(getApplicationContext());
        super.onCreate(savedInstanceState);

        String screen = getIntent().getStringExtra(EXTRA_SCREEN);
        String title = SCREEN_TODAY_LAYOUT.equals(screen) ? "Customize Today tab" : "MFP Morphe";
        setTitle(title);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        Toolbar toolbar = new Toolbar(this);
        toolbar.setTitle(title);
        toolbar.setNavigationIcon(themeDrawable(android.R.attr.homeAsUpIndicator));
        toolbar.setNavigationContentDescription("Back");
        toolbar.setNavigationOnClickListener(v -> finish());
        root.addView(toolbar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout container = new FrameLayout(this);
        container.setId(View.generateViewId());
        root.addView(container, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);

        // Status and navigation bar icons dark on a light screen, light on a dark one.
        if (android.os.Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null) {
            boolean light = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                    != Configuration.UI_MODE_NIGHT_YES;
            int bars = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            getWindow().getInsetsController().setSystemBarsAppearance(light ? bars : 0, bars);
        }

        // Keep the app bar below the status bar, and the list above the navigation bar.
        // Without edge to edge (Android 14 and older) these insets are already applied and are 0.
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(
                    WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        root.post(root::requestApplyInsets);

        if (savedInstanceState == null) {
            MfpPreferenceFragment fragment = new MfpPreferenceFragment();
            Bundle args = new Bundle();
            args.putString(EXTRA_SCREEN, screen);
            fragment.setArguments(args);
            getFragmentManager()
                    .beginTransaction()
                    .replace(container.getId(), fragment)
                    .commit();
        }
    }

    private Drawable themeDrawable(int attr) {
        TypedArray array = getTheme().obtainStyledAttributes(new int[]{attr});
        try {
            return array.getDrawable(0);
        } finally {
            array.recycle();
        }
    }
}
