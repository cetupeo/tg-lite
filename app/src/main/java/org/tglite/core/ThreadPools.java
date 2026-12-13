package org.tglite.core;

import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Strictly bounded thread pools for dual/quad-core ARMv7/ARM64 Android 7 devices.
 *
 * Each Java thread reserves ~1 MB of virtual stack address space by default; we explicitly set
 * stackSize = 256 KB and cap total background threads to 3 (2 decode + 1 disk I/O) with 15s keepAlive
 * and allowCoreThreadTimeOut(true), saving ~15-25 MB RSS vs standard Executors.newFixedThreadPool().
 */
public final class ThreadPools {

    public static final Handler MAIN = new Handler(Looper.getMainLooper());

    public static final ThreadPoolExecutor IMAGE_DECODER;
    public static final ThreadPoolExecutor IO;

    static {
        IMAGE_DECODER = new ThreadPoolExecutor(
                2, 2,
                15L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<Runnable>(48),
                makeFactory("tg-img-"),
                new ThreadPoolExecutor.DiscardOldestPolicy()
        );
        IMAGE_DECODER.allowCoreThreadTimeOut(true);

        IO = new ThreadPoolExecutor(
                1, 1,
                15L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<Runnable>(64),
                makeFactory("tg-io-"),
                new ThreadPoolExecutor.CallerRunsPolicy()
        );
        IO.allowCoreThreadTimeOut(true);
    }

    private ThreadPools() {}

    private static ThreadFactory makeFactory(final String prefix) {
        final AtomicInteger idx = new AtomicInteger(1);
        return new ThreadFactory() {
            @Override
            public Thread newThread(final Runnable r) {
                Runnable wrapped = new Runnable() {
                    @Override
                    public void run() {
                        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                        r.run();
                    }
                };
                // 256 KB stack instead of 1024 KB default on ART
                Thread t = new Thread(null, wrapped, prefix + idx.getAndIncrement(), 256 * 1024);
                t.setDaemon(true);
                return t;
            }
        };
    }

    public static void runOnUi(Runnable r) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
        } else {
            MAIN.post(r);
        }
    }

    public static void purgeIdle() {
        IMAGE_DECODER.purge();
        IO.purge();
    }
}
