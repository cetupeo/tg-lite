package org.tglite;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentCallbacks2;
import android.os.Bundle;

import org.tglite.core.BitmapCache;
import org.tglite.core.TdManager;
import org.tglite.core.ThreadPools;

/**
 * Ultra-lightweight Application entrypoint for Android 7.0+ (API 24+).
 * - Zero background services, zero Firebase/GMS, zero content providers.
 * - Tracks foreground state to toggle TDLib "online" option & release memory on TRIM_MEMORY_UI_HIDDEN.
 */
public final class TgLiteApp extends Application implements Application.ActivityLifecycleCallbacks {

    private static TgLiteApp instance;
    private int startedActivities = 0;

    public static TgLiteApp get() {
        return instance;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        registerActivityLifecycleCallbacks(this);
        BitmapCache.init(this);
        TdManager.get().init(this);
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
                || level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            // Immediately dump decoded RGB_565 bitmaps so Android 7 LMK spares our process
            BitmapCache.evictAll();
        }
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            TdManager.get().onLowMemory(level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE);
        }
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        BitmapCache.evictAll();
        TdManager.get().onLowMemory(true);
    }

    @Override
    public void onActivityStarted(Activity activity) {
        if (startedActivities == 0) {
            TdManager.get().setForeground(true);
        }
        startedActivities++;
    }

    @Override
    public void onActivityStopped(Activity activity) {
        startedActivities = Math.max(0, startedActivities - 1);
        if (startedActivities == 0) {
            TdManager.get().setForeground(false);
            BitmapCache.trimToHalf();
            ThreadPools.purgeIdle();
        }
    }

    @Override public void onActivityCreated(Activity a, Bundle b) {}
    @Override public void onActivityResumed(Activity a) {}
    @Override public void onActivityPaused(Activity a) {}
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
    @Override public void onActivityDestroyed(Activity a) {}
}
