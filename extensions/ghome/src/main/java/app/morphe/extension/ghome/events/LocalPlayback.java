package app.morphe.extension.ghome.events;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Plays saved clips in the app's camera player. The player asks for a time range; when it matches
 * an event saved on this device that Google no longer has, the player gets the saved mp4 (the app's
 * own Media3 progressive source) instead of Google's stream.
 */
@SuppressWarnings("unused")
public final class LocalPlayback {
    // Media3 classes in Google Home 4.39.10.1: ProgressiveMediaSource.Factory, DefaultDataSource.Factory, MediaItem.
    private static final String PROGRESSIVE_FACTORY = "ign";
    private static final String DATA_SOURCE_FACTORY = "hoj";
    private static final String MEDIA_ITEM = "hiw";

    private static final Map<Object, Object> requests = new WeakHashMap<>();

    /** The start of the saved clip being played, or 0 while Google's stream plays. */
    private static volatile long localStart;

    /**
     * Injection point. The player maps playback to time with the stream's period id (an ISO time in
     * Google's DASH stream). A saved mp4 has none: its start is the saved event's start.
     */
    public static Object periodInstant(Object period) {
        long start = localStart;
        if (start == 0 || period == null) return null;
        try {
            for (Field field : period.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType() != Object.class) continue;
                field.setAccessible(true);
                Object id = field.get(period);
                if (id instanceof String && ((String) id).contains("T")) return null;
                break;
            }
            Class<?> instant = Class.forName("j$.time.Instant", true, period.getClass().getClassLoader());
            return instant.getMethod("ofEpochMilli", long.class).invoke(null, start);
        } catch (Exception ex) {
            return null;
        }
    }

    /**
     * Injection point. The player's list of period times for a timeline. A saved mp4 is one period
     * starting at the saved event's start. Null keeps the app's own list (Google's stream).
     */
    public static java.util.List<Object> periodInstants(Object timeline) {
        long start = localStart;
        if (start == 0 || timeline == null) return null;
        try {
            ClassLoader loader = timeline.getClass().getClassLoader();
            // ahoc.c: the timeline has a (non-placeholder) period.
            Class<?> helper = Class.forName("ahoc", true, loader);
            Method hasPeriod = null;
            for (Method method : helper.getMethods()) {
                if (method.getName().equals("c") && method.getReturnType() == boolean.class
                        && method.getParameterTypes().length == 1) hasPeriod = method;
            }
            if (hasPeriod == null || !(Boolean) hasPeriod.invoke(null, timeline)) return null;
            Class<?> instant = Class.forName("j$.time.Instant", true, loader);
            java.util.List<Object> list = new java.util.ArrayList<>();
            list.add(instant.getMethod("ofEpochMilli", long.class).invoke(null, start));
            return list;
        } catch (Exception ex) {
            Logger.printException(() -> "LocalPlayback periodInstants failure", ex);
            return null;
        }
    }

    /**
     * Injection point. A time the player maps to a position (to seek, or to stop at an event's end).
     * Returns the time to use (not before the saved clip's start), or, when it is in another saved
     * clip, loads that clip and returns the position in it (a Long).
     */
    public static Object seek(Object player, Object timeline, Object instant) {
        if (localStart == 0 || instant == null) return instant;
        try {
            long millis = (Long) instant.getClass().getMethod("toEpochMilli").invoke(instant);
            // TIME_UNSET (no end time) stays as it is.
            if (millis == -9223372036854775807L) return instant;
            SavedEvent current = playing;
            if (current == null || millis < current.startMillis - 2000 || millis > current.endMillis + 2000) {
                SavedEvent target = savedClipAt(millis);
                if (target != null && target != current && reload(player, target)) {
                    return Long.valueOf(Math.max(0, millis - target.startMillis));
                }
            }
            if (millis >= localStart) return instant;
            return instant.getClass().getMethod("ofEpochMilli", long.class).invoke(null, localStart);
        } catch (Exception ex) {
            Logger.printException(() -> "LocalPlayback seek failure", ex);
            return instant;
        }
    }

    /** The local event with a playable saved clip at this time (the latest one starting before it). */
    private static SavedEvent savedClipAt(long millis) {
        Context context = Utils.getContext();
        String deviceId = EventSaver.lastDeviceId();
        if (context == null || deviceId == null) return null;
        // An event's end can touch the next one's start: an event containing the time wins over
        // one starting just after it.
        SavedEvent best = null;
        for (int slack = 0; slack <= 2000 && best == null; slack += 2000) {
            for (SavedEvent event : EventStore.forDevice(context, deviceId)) {
                if (!LocalRows.isLocal(event.sessionId) || event.videoUri == null) continue;
                if (millis < event.startMillis - slack || millis > event.endMillis + 2000) continue;
                if (best == null || event.startMillis > best.startMillis) best = event;
            }
        }
        if (best == null || !EventStore.isPlayable(new File(best.folder, "video.mp4"))) return null;
        return best;
    }

    /** Makes the player load its current request again, with this saved event's clip. */
    private static boolean reload(Object player, SavedEvent target) throws Exception {
        Object request;
        synchronized (requests) {
            request = requests.get(player);
        }
        if (request == null) return false;
        // The player skips a request equal to its current one (field J): clear it first.
        Field current = null;
        for (Field field : player.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
            field.setAccessible(true);
            if (field.get(player) == request) current = field;
        }
        Method load = null;
        for (Method method : player.getClass().getDeclaredMethods()) {
            if (method.getName().equals("ar") && method.getParameterTypes().length == 1
                    && method.getParameterTypes()[0].isInstance(request)) load = method;
        }
        if (current == null || load == null) return false;
        forced = target;
        try {
            current.set(player, null);
            load.setAccessible(true);
            load.invoke(player, request);
        } finally {
            forced = null;
        }
        return playing == target;
    }

    /** The saved event whose clip plays, and one to load instead of the closest (see reload). */
    private static volatile SavedEvent playing;
    private static volatile SavedEvent forced;

    /** Injection point. Called with the player's playback request (a time range or live). */
    public static void onRequest(Object player, Object request) {
        synchronized (requests) {
            requests.put(player, request);
        }
    }

    /** Injection point. Called with the media source made for the request. Returns the one to play. */
    public static Object source(Object player, Object source) {
        try {
            Object request;
            synchronized (requests) {
                request = requests.get(player);
            }
            localStart = 0;
            playing = null;
            long[] range = range(request);
            if (range == null) return source;
            File clip = clipFor(range[0], range[1]);
            if (clip == null) return source;
            ClassLoader loader = source.getClass().getClassLoader();
            Context context = Utils.getContext();
            Class<?> dataSourceFactory = Class.forName(DATA_SOURCE_FACTORY, true, loader);
            Object dataSource = dataSourceFactory.getConstructor(Context.class).newInstance(context);
            Class<?> progressiveFactory = Class.forName(PROGRESSIVE_FACTORY, true, loader);
            Object factory = null;
            for (java.lang.reflect.Constructor<?> constructor : progressiveFactory.getConstructors()) {
                if (constructor.getParameterTypes().length == 1) factory = constructor.newInstance(dataSource);
            }
            Class<?> mediaItemClass = Class.forName(MEDIA_ITEM, true, loader);
            Object item = mediaItemClass.getMethod("a", Uri.class).invoke(null, Uri.fromFile(clip));
            for (Method method : progressiveFactory.getMethods()) {
                if (method.getParameterTypes().length == 1 && method.getParameterTypes()[0] == mediaItemClass
                        && method.getReturnType() != Object.class && !method.isBridge()) {
                    Object local = method.invoke(factory, item);
                    localStart = clipStart;
                    playing = clipEvent;
                    return local;
                }
            }
        } catch (Exception ex) {
            Logger.printException(() -> "LocalPlayback failure", ex);
        }
        return source;
    }

    private static volatile long clipStart;
    private static volatile SavedEvent clipEvent;

    /** The saved clip of a local event in [start, end], or null. */
    private static File clipFor(long start, long end) {
        Context context = Utils.getContext();
        String deviceId = EventSaver.lastDeviceId();
        if (context == null || deviceId == null) return null;
        // The local event starting closest to the range's start (within a few seconds).
        SavedEvent best = forced;
        if (best != null && (best.startMillis < start - 30_000 || best.startMillis > end)) best = null;
        if (best == null) for (SavedEvent event : EventStore.forDevice(context, deviceId)) {
            if (!LocalRows.isLocal(event.sessionId) || event.videoUri == null) continue;
            if (event.startMillis < start - 30_000 || event.startMillis > end) continue;
            // The player asks for the event with 30 minutes around it.
            long distance = Math.abs(event.startMillis - (start + 30 * 60_000L));
            if (best == null || distance < Math.abs(best.startMillis - (start + 30 * 60_000L))) best = event;
        }
        if (best != null) {
            File clip = new File(best.folder, "video.mp4");
            if (EventStore.isPlayable(clip)) {
                clipStart = best.startMillis;
                clipEvent = best;
                return clip;
            }
        }
        return null;
    }

    /** A time range request's (start, end) millis: its range field holds two Instants. */
    private static long[] range(Object request) throws Exception {
        if (request == null) return null;
        for (Field field : request.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            field.setAccessible(true);
            Object range = field.get(request);
            if (range == null) continue;
            long[] times = new long[2];
            int found = 0;
            for (Field inner : range.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(inner.getModifiers()) || !inner.getType().getName().endsWith("time.Instant")) continue;
                inner.setAccessible(true);
                Object instant = inner.get(range);
                if (instant == null || found == 2) continue;
                times[found++] = (Long) instant.getClass().getMethod("toEpochMilli").invoke(instant);
            }
            if (found == 2) return times;
        }
        return null;
    }
}
