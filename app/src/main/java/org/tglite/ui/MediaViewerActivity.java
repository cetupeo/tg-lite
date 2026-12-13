package org.tglite.ui;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import org.tglite.core.BitmapCache;
import org.tglite.core.ThreadPools;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;

/**
 * Ultra-lightweight in-app photo & video viewer with one-tap "Save to Gallery".
 * Uses native Android VideoView + MediaController (zero ExoPlayer/FFmpeg APK bloat).
 */
public final class MediaViewerActivity extends Activity {

    public static final String EXTRA_PATH = "media_path";
    public static final String EXTRA_IS_VIDEO = "is_video";
    private static final int REQ_STORAGE = 3001;

    private String mediaPath;
    private boolean isVideo;
    private VideoView videoView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mediaPath = getIntent().getStringExtra(EXTRA_PATH);
        isVideo = getIntent().getBooleanExtra(EXTRA_IS_VIDEO, false);

        if (mediaPath == null || mediaPath.isEmpty() || !new File(mediaPath).exists()) {
            Toast.makeText(this, "Файл ещё не загружен", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        if (isVideo) {
            videoView = new VideoView(this);
            FrameLayout.LayoutParams vlp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            vlp.gravity = Gravity.CENTER;
            root.addView(videoView, vlp);

            MediaController mc = new MediaController(this);
            mc.setAnchorView(videoView);
            videoView.setMediaController(mc);
            videoView.setVideoURI(Uri.fromFile(new File(mediaPath)));
            videoView.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                @Override
                public void onPrepared(MediaPlayer mp) {
                    mp.setLooping(false);
                    videoView.start();
                }
            });
            videoView.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                @Override
                public boolean onError(MediaPlayer mp, int what, int extra) {
                    Toast.makeText(MediaViewerActivity.this, "Формат видео не поддерживается устройством", Toast.LENGTH_LONG).show();
                    return true;
                }
            });
        } else {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            root.addView(iv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            BitmapCache.loadFile(mediaPath, iv, 1280, false);
        }

        // Top overlay bar with Back and Save to Gallery
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setBackgroundColor(0x88000000);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        int p12 = UiUtil.dp(this, 12);
        topBar.setPadding(p12, UiUtil.dp(this, 8), p12, UiUtil.dp(this, 8));

        TextView btnClose = new TextView(this);
        btnClose.setText("← Закрыть");
        btnClose.setTextColor(Color.WHITE);
        btnClose.setTextSize(15);
        btnClose.setPadding(0, UiUtil.dp(this, 6), p12, UiUtil.dp(this, 6));
        btnClose.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        topBar.addView(btnClose, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnSave = new TextView(this);
        btnSave.setText("Сохранить в галерею");
        btnSave.setTextColor(0xFF64B5EF);
        btnSave.setTextSize(14);
        btnSave.setPadding(p12, UiUtil.dp(this, 6), 0, UiUtil.dp(this, 6));
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { attemptSaveToGallery(); }
        });
        topBar.addView(btnSave);

        FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.gravity = Gravity.TOP;
        root.addView(topBar, tlp);

        setContentView(root);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (videoView != null && videoView.isPlaying()) {
            videoView.pause();
        }
    }

    private void attemptSaveToGallery() {
        if (Build.VERSION.SDK_INT >= 23 && Build.VERSION.SDK_INT < 29) {
            if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_STORAGE);
                return;
            }
        }
        saveToGalleryAsync();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_STORAGE && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            saveToGalleryAsync();
        } else if (requestCode == REQ_STORAGE) {
            Toast.makeText(this, "Нужно разрешение на память для сохранения", Toast.LENGTH_SHORT).show();
        }
    }

    private void saveToGalleryAsync() {
        Toast.makeText(this, "Сохранение...", Toast.LENGTH_SHORT).show();
        ThreadPools.IO.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    File src = new File(mediaPath);
                    File baseDir = Environment.getExternalStoragePublicDirectory(
                            isVideo ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES);
                    File outDir = new File(baseDir, "TG Lite");
                    if (!outDir.exists()) outDir.mkdirs();

                    String ext = isVideo ? ".mp4" : ".jpg";
                    String name = src.getName();
                    if (!name.contains(".")) name = "tg_" + System.currentTimeMillis() + ext;
                    final File dst = new File(outDir, name);

                    FileInputStream fis = new FileInputStream(src);
                    FileOutputStream fos = new FileOutputStream(dst);
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = fis.read(buf)) > 0) {
                        fos.write(buf, 0, n);
                    }
                    fis.close();
                    fos.flush();
                    fos.close();

                    MediaScannerConnection.scanFile(
                            MediaViewerActivity.this,
                            new String[]{dst.getAbsolutePath()},
                            new String[]{isVideo ? "video/mp4" : "image/jpeg"},
                            null
                    );

                    ThreadPools.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(MediaViewerActivity.this,
                                    "Сохранено в Галерею: " + dst.getName(),
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                } catch (final Throwable t) {
                    ThreadPools.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(MediaViewerActivity.this,
                                    "Ошибка сохранения: " + t.getMessage(),
                                    Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }
        });
    }
}
