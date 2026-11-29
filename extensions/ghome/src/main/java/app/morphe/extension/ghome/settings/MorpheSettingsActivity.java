package app.morphe.extension.ghome.settings;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.preference.ListPreference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceFragment;
import android.preference.PreferenceScreen;
import android.preference.SwitchPreference;
import android.view.WindowInsets;
import android.widget.FrameLayout;

import app.morphe.extension.ghome.events.EventStore;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Morphe settings for one camera: how long its events are kept on the device.
 * Opened from the camera's Video History settings page.
 */
@SuppressWarnings({"deprecation", "unused"})
public class MorpheSettingsActivity extends Activity {
    public static final String EXTRA_DEVICE_ID = "morphe_device_id";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Utils.setContext(getApplicationContext());
        super.onCreate(savedInstanceState);
        setTitle("Saved on this device");
        if (getActionBar() != null) getActionBar().setDisplayHomeAsUpEnabled(true);
        FrameLayout container = new FrameLayout(this);
        container.setId(android.R.id.list_container);
        container.setOnApplyWindowInsetsListener((view, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return WindowInsets.CONSUMED;
        });
        setContentView(container);
        if (savedInstanceState == null) {
            SettingsFragment fragment = new SettingsFragment();
            Bundle args = new Bundle();
            args.putString(EXTRA_DEVICE_ID, getIntent().getStringExtra(EXTRA_DEVICE_ID));
            fragment.setArguments(args);
            getFragmentManager().beginTransaction()
                    .replace(android.R.id.list_container, fragment)
                    .commit();
        }
    }

    @Override
    public boolean onNavigateUp() {
        finish();
        return true;
    }

    public static class SettingsFragment extends PreferenceFragment {
        private String deviceId;

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            try {
                deviceId = getArguments() == null ? null : getArguments().getString(EXTRA_DEVICE_ID);
                PreferenceScreen screen = getPreferenceManager().createPreferenceScreen(getContext());
                setPreferenceScreen(screen);

                PreferenceCategory history = category(screen, "Event history for this camera");
                history.addPreference(toggle(CameraSettings.KEEP_EVENT_HISTORY,
                        CameraSettings.keepEventHistory(deviceId), "Keep event history",
                        "Save each event's details and snapshots in the app"));
                history.addPreference(choice(CameraSettings.EVENT_HISTORY_DAYS,
                        CameraSettings.eventHistoryDays(deviceId), "Keep events for", "days",
                        new int[]{1, 3, 7, 14, 30, 90}));

                PreferenceCategory videos = category(screen, "Event videos for this camera");
                videos.addPreference(toggle(CameraSettings.SAVE_EVENT_VIDEOS,
                        CameraSettings.saveEventVideos(deviceId), "Save event videos",
                        "Save each new event's video in the app (not the gallery). Google allows this for 3 hours after the event"));
                videos.addPreference(choice(CameraSettings.EVENT_VIDEO_HOURS,
                        CameraSettings.eventVideoHours(deviceId), "Keep videos for", "hours",
                        new int[]{3, 6, 12, 24, 48, 72, 168}));

                PreferenceCategory all = category(screen, "All cameras");
                SwitchPreference show = new SwitchPreference(getContext());
                show.setPersistent(false);
                show.setTitle("Show saved events");
                show.setSummary("Show events saved on this device in the camera and Activity lists");
                show.setChecked(Settings.SHOW_SAVED_EVENTS.get());
                show.setOnPreferenceChangeListener((p, value) -> {
                    Settings.SHOW_SAVED_EVENTS.save((Boolean) value);
                    return true;
                });
                all.addPreference(show);
                SwitchPreference wifi = new SwitchPreference(getContext());
                wifi.setPersistent(false);
                wifi.setTitle("Download videos on Wi-Fi only");
                wifi.setSummary("On mobile data, event videos wait for Wi-Fi (Google keeps them for 3 hours). "
                        + "Tap a waiting video's icon to download it now");
                wifi.setChecked(Settings.VIDEOS_WIFI_ONLY.get());
                wifi.setOnPreferenceChangeListener((p, value) -> {
                    Settings.VIDEOS_WIFI_ONLY.save((Boolean) value);
                    if (!(Boolean) value) app.morphe.extension.ghome.events.EventSaver.resumePaused();
                    return true;
                });
                all.addPreference(wifi);
                background = new android.preference.Preference(getContext());
                background.setPersistent(false);
                background.setTitle("Background use");
                background.setOnPreferenceClickListener(p -> {
                    BackgroundUse.request(getActivity());
                    return true;
                });
                all.addPreference(background);
                updateBackground();

            } catch (Exception ex) {
                Logger.printException(() -> "Morphe settings failure", ex);
            }
        }

        private android.preference.Preference background;

        @Override
        public void onResume() {
            super.onResume();
            updateBackground();
        }

        private void updateBackground() {
            if (background == null) return;
            background.setSummary(BackgroundUse.allowed(getContext())
                    ? "Unrestricted: events and videos are saved while the app is closed"
                    : "Restricted: events and videos are saved only while the app is open. Tap to allow");
        }

        private PreferenceCategory category(PreferenceScreen screen, String title) {
            PreferenceCategory category = new PreferenceCategory(getContext());
            category.setTitle(title);
            screen.addPreference(category);
            return category;
        }

        private SwitchPreference toggle(String name, boolean current, String title, String summary) {
            SwitchPreference preference = new SwitchPreference(getContext());
            preference.setPersistent(false);
            preference.setTitle(title);
            preference.setSummary(summary);
            preference.setChecked(current);
            preference.setOnPreferenceChangeListener((p, value) -> {
                if ((Boolean) value) {
                    apply(name, true);
                    // Saving in the background needs unrestricted battery use: offer it once.
                    if (!BackgroundUse.allowed(getContext())) BackgroundUse.offer(getActivity());
                    return true;
                }
                // Turning it off deletes what was saved: ask first.
                new android.app.AlertDialog.Builder(getActivity())
                        .setTitle(title + " off?")
                        .setMessage("What this camera saved on this device is deleted.")
                        .setPositiveButton("Turn off", (dialog, which) -> {
                            apply(name, false);
                            preference.setChecked(false);
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
                return false;
            });
            return preference;
        }

        private void apply(String name, boolean on) {
            Context context = getContext().getApplicationContext();
            CameraSettings.put(deviceId, name, on);
            EventStore.cleanUpAsync(context);
            if (on) app.morphe.extension.ghome.events.BackgroundSaver.saveNow(context);
            else app.morphe.extension.ghome.events.BackgroundSaver.schedule(context);
        }

        private ListPreference choice(String name, int current, String title, String unit, int[] values) {
            ListPreference preference = new ListPreference(getContext());
            preference.setPersistent(false);
            preference.setTitle(title);
            String[] labels = new String[values.length];
            String[] keys = new String[values.length];
            for (int i = 0; i < values.length; i++) {
                labels[i] = values[i] + " " + unit;
                keys[i] = String.valueOf(values[i]);
            }
            preference.setEntries(labels);
            preference.setEntryValues(keys);
            preference.setValue(String.valueOf(current));
            preference.setSummary(current + " " + unit);
            preference.setOnPreferenceChangeListener((p, value) -> {
                int chosen = Integer.parseInt((String) value);
                CameraSettings.put(deviceId, name, chosen);
                p.setSummary(chosen + " " + unit);
                EventStore.cleanUpAsync(getContext().getApplicationContext());
                // A longer time saves events and clips not saved yet: save them now.
                app.morphe.extension.ghome.events.BackgroundSaver.saveNow(getContext().getApplicationContext());
                return true;
            });
            return preference;
        }
    }
}
