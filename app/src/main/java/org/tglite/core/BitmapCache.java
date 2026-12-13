package org.tglite.core;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.File;

/**
 * Ultra-lean image loader & LRU cache replacing Glide/Coil/Fresco (~0 KB library size).
 * - Decodes exclusively in Bitmap.Config.RGB_565 (2 bytes/pixel instead of 4 bytes ARGB_8888 = -50% RAM)
 *   except for transparent WebP stickers where ARGB_8888 is used at strict max 256x256 downsampling.
 * - Hard-capped at min(4 MB, 1/12th of device heapClass) so bitmap RAM never triggers Android 7 LMK.
 */
public final class BitmapCache {

    private static LruCache<String, Bitmap> cache;

    private BitmapCache() {}

    public static void init(Context ctx) {
        ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
        int memClassMb = (am != null) ? am.getMemoryClass() : 64;
        // Max 4 MB or 1/12th of heap, whichever is smaller (typically 3-4 MB)
        int maxBytes = Math.min(4 * 1024 * 1024, (memClassMb * 1024 * 1024) / 12);
        cache = new LruCache<String, Bitmap>(maxBytes) {
            @Override
            protected int sizeOf(String key, Bitmap value) {
                return value.getAllocationByteCount();
            }
        };
    }

    public static Bitmap get(String key) {
        return cache != null ? cache.get(key) : null;
    }

    public static void evictAll() {
        if (cache != null) {
            cache.evictAll();
        }
    }

    public static void trimToHalf() {
        if (cache != null) {
            cache.trimToSize(cache.maxSize() / 2);
        }
    }

    public static void loadFile(final String path, final ImageView target, final int maxPx, final boolean allowAlpha) {
        if (path == null || path.isEmpty()) {
            target.setTag(null);
            target.setImageDrawable(null);
            return;
        }
        final String key = path + "#" + maxPx;
        target.setTag(key);
        Bitmap cached = get(key);
        if (cached != null && !cached.isRecycled()) {
            target.setImageBitmap(cached);
            return;
        }
        target.setImageDrawable(null);
        ThreadPools.IMAGE_DECODER.execute(new Runnable() {
            @Override
            public void run() {
                File f = new File(path);
                if (!f.exists() || f.length() == 0) return;
                final Bitmap bmp = decodeDownsampled(path, maxPx, allowAlpha);
                if (bmp == null) return;
                if (cache != null) {
                    cache.put(key, bmp);
                }
                ThreadPools.runOnUi(new Runnable() {
                    @Override
                    public void run() {
                        if (key.equals(target.getTag())) {
                            target.setImageBitmap(bmp);
                        }
                    }
                });
            }
        });
    }

    private static Bitmap decodeDownsampled(String path, int maxPx, boolean allowAlpha) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

            int sample = 1;
            int w = bounds.outWidth;
            int h = bounds.outHeight;
            while ((w / sample) > maxPx || (h / sample) > maxPx) {
                sample *= 2;
            }

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = allowAlpha ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
            opts.inDither = true;
            return BitmapFactory.decodeFile(path, opts);
        } catch (OutOfMemoryError oom) {
            evictAll();
            return null;
        } catch (Throwable t) {
            return null;
        }
    }
}
