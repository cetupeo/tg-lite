package org.tglite.core;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;

import java.security.SecureRandom;

/**
 * Stores API credentials, Ghost Mode, UI settings, and a per-device random SQLite encryption key.
 * All data stays strictly inside app-private MODE_PRIVATE storage (allowBackup="false").
 */
public final class AppPrefs {

    private static final String PREFS_NAME = "tg_lite_prefs";
    private static final String KEY_API_ID = "api_id";
    private static final String KEY_API_HASH = "api_hash";
    private static final String KEY_AUTO_DOWNLOAD_PHOTOS = "auto_dl_photos";
    private static final String KEY_KEEP_MEDIA_DAYS = "keep_media_days";
    private static final String KEY_GHOST_MODE = "ghost_mode";
    private static final String KEY_FONT_SIZE_SP = "font_size_sp";
    private static final String KEY_DB_KEY = "td_db_key_b64";

    // Public reference defaults for quick testing; users publishing forks should supply their own in Settings/Auth
    public static final int DEFAULT_API_ID = 6;
    public static final String DEFAULT_API_HASH = "eb06d4abfb49dc3eeb1aeb98ae0f581e";

    private AppPrefs() {}

    private static SharedPreferences sp(Context ctx) {
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static int getApiId(Context ctx) {
        return sp(ctx).getInt(KEY_API_ID, DEFAULT_API_ID);
    }

    public static String getApiHash(Context ctx) {
        String h = sp(ctx).getString(KEY_API_HASH, DEFAULT_API_HASH);
        return (h == null || h.trim().isEmpty()) ? DEFAULT_API_HASH : h.trim();
    }

    public static void saveApiCredentials(Context ctx, int apiId, String apiHash) {
        sp(ctx).edit()
                .putInt(KEY_API_ID, apiId)
                .putString(KEY_API_HASH, apiHash != null ? apiHash.trim() : "")
                .apply();
    }

    /** Strictly OFF by default: zero background media auto-download. */
    public static boolean isAutoDownloadPhotos(Context ctx) {
        return sp(ctx).getBoolean(KEY_AUTO_DOWNLOAD_PHOTOS, false);
    }

    public static void setAutoDownloadPhotos(Context ctx, boolean enabled) {
        sp(ctx).edit().putBoolean(KEY_AUTO_DOWNLOAD_PHOTOS, enabled).apply();
    }

    /** Ghost Mode: stay offline + do not send read receipts (ViewMessages). */
    public static boolean isGhostMode(Context ctx) {
        return sp(ctx).getBoolean(KEY_GHOST_MODE, false);
    }

    public static void setGhostMode(Context ctx, boolean enabled) {
        sp(ctx).edit().putBoolean(KEY_GHOST_MODE, enabled).apply();
    }

    /** Chat message font size in sp (12 = small, 14 = medium, 17 = large). */
    public static int getFontSizeSp(Context ctx) {
        int v = sp(ctx).getInt(KEY_FONT_SIZE_SP, 14);
        return (v < 11 || v > 22) ? 14 : v;
    }

    public static void setFontSizeSp(Context ctx, int spSize) {
        sp(ctx).edit().putInt(KEY_FONT_SIZE_SP, spSize).apply();
    }

    public static int getKeepMediaDays(Context ctx) {
        return sp(ctx).getInt(KEY_KEEP_MEDIA_DAYS, 3);
    }

    public static void setKeepMediaDays(Context ctx, int days) {
        sp(ctx).edit().putInt(KEY_KEEP_MEDIA_DAYS, days).apply();
    }

    /**
     * Returns a persistent 32-byte random key for TDLib's SQLCipher database encryption.
     * Protects local session/chat metadata at rest on Android 7 devices.
     */
    public static byte[] getOrCreateDbKey(Context ctx) {
        SharedPreferences prefs = sp(ctx);
        String b64 = prefs.getString(KEY_DB_KEY, null);
        if (b64 != null && !b64.isEmpty()) {
            try {
                byte[] decoded = Base64.decode(b64, Base64.NO_WRAP);
                if (decoded != null && decoded.length == 32) return decoded;
            } catch (Throwable ignored) {}
        }
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        prefs.edit().putString(KEY_DB_KEY, Base64.encodeToString(key, Base64.NO_WRAP)).apply();
        return key;
    }
}
