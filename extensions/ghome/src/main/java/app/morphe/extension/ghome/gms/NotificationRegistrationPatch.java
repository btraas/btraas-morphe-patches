package app.morphe.extension.ghome.gms;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Google's notification server knows the app only by its original package name: a registration
 * naming a cloned app's package is rejected (HTTP 400). The request's package names become the
 * original before it is sent.
 */
@SuppressWarnings("unused")
public final class NotificationRegistrationPatch {
    private static final String ORIGINAL = "com.google.android.apps.chromecast.app";

    /** Injection point. A request to Google's notification server, before it is sent. */
    public static void request(Object message) {
        try {
            String clone = Utils.getContext().getPackageName();
            if (!clone.equals(ORIGINAL)) replace(message, clone, new java.util.IdentityHashMap<>());
        } catch (Exception ex) {
            Logger.printException(() -> "Notification registration rewrite failure", ex);
        }
    }

    /** Replaces the clone's package name in a request message and the messages in it. */
    private static void replace(Object message, String clone, java.util.Map<Object, Object> seen) throws Exception {
        if (message == null || seen.put(message, message) != null) return;
        if (message instanceof java.util.List) {
            for (Object item : (java.util.List<?>) message) replace(item, clone, seen);
            return;
        }
        if (!isMessage(message.getClass())) return;
        for (Class<?> type = message.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                Object value = field.get(message);
                if (clone.equals(value)) {
                    field.set(message, ORIGINAL);
                } else if (value != null && !(value instanceof String) && !field.getType().isPrimitive()) {
                    replace(value, clone, seen);
                }
            }
        }
        // Sizes and hashes cached before the change are stale: unset them (immutable messages only).
        for (Class<?> c = message.getClass(); c != null; c = c.getSuperclass()) {
            for (java.lang.reflect.Field field : c.getDeclaredFields()) {
                if (field.getName().equals("memoizedSerializedSize")) {
                    field.setAccessible(true);
                    if (field.getInt(message) >= 0) field.setInt(message, Integer.MAX_VALUE);
                } else if (field.getName().equals("memoizedHashCode")) {
                    field.setAccessible(true);
                    field.setInt(message, 0);
                }
            }
        }
    }

    private static boolean isMessage(Class<?> type) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            if (c.getName().equals("brfi")) return true;
        }
        return false;
    }
}
