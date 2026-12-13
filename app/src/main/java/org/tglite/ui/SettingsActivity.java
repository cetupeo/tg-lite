package org.tglite.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Debug;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.drinkless.tdlib.TdApi;
import org.tglite.core.AppPrefs;
import org.tglite.core.TdManager;

/**
 * Basic settings + Ghost Mode + live RAM telemetry for TG Lite.
 */
public final class SettingsActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        int p16 = UiUtil.dp(this, 16);
        int p12 = UiUtil.dp(this, 12);
        int p8 = UiUtil.dp(this, 8);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF17212B);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Top bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0xFF1C2733);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(p12, 0, p12, 0);

        TextView btnBack = new TextView(this);
        btnBack.setText("←");
        btnBack.setTextSize(22);
        btnBack.setTextColor(0xFFFFFFFF);
        btnBack.setPadding(0, 0, p12, 0);
        btnBack.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        bar.addView(btnBack);

        TextView title = new TextView(this);
        title.setText("Настройки TG Lite");
        title.setTextSize(18);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(0xFFFFFFFF);
        bar.addView(title);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiUtil.dp(this, 50)));

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(p16, p16, p16, p16);
        root.addView(body);

        // Live RAM telemetry box
        Debug.MemoryInfo mi = new Debug.MemoryInfo();
        Debug.getMemoryInfo(mi);
        long pssMb = mi.getTotalPss() / 1024L;
        long javaMb = (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024L * 1024L);

        TextView tvMem = new TextView(this);
        tvMem.setText("Потребление ОЗУ сейчас:\n"
                + "• Total PSS: " + pssMb + " МБ  |  Java Heap: " + javaMb + " МБ\n"
                + "• БД TDLib: зашифрована (AES-256 SQLCipher)\n"
                + "• Вырезано: Stories, WebView, VoIP, Lottie, Mini Apps, GMS");
        tvMem.setTextColor(0xFFB8C7D6);
        tvMem.setTextSize(12);
        tvMem.setBackground(UiUtil.roundedRect(0xFF1C2733, UiUtil.dp(this, 8)));
        tvMem.setPadding(p12, p12, p12, p12);
        body.addView(tvMem);

        // --- PRIVACY: Ghost Mode ---
        addSectionTitle(body, "Приватность");

        CheckBox cbGhost = new CheckBox(this);
        cbGhost.setText("Режим невидимки (скрыть «В сети» и не отмечать прочитанным)");
        cbGhost.setTextColor(0xFFF5F5F5);
        cbGhost.setChecked(AppPrefs.isGhostMode(this));
        cbGhost.setPadding(0, p8, 0, p8);
        cbGhost.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                AppPrefs.setGhostMode(SettingsActivity.this, isChecked);
                TdManager.get().applyGhostMode(isChecked);
                Toast.makeText(SettingsActivity.this,
                        isChecked ? "Режим невидимки включён" : "Режим невидимки выключен",
                        Toast.LENGTH_SHORT).show();
            }
        });
        body.addView(cbGhost);

        // --- APPEARANCE: Font Size ---
        addSectionTitle(body, "Размер шрифта сообщений");

        RadioGroup rgFont = new RadioGroup(this);
        rgFont.setOrientation(RadioGroup.HORIZONTAL);
        int curFont = AppPrefs.getFontSizeSp(this);
        final int[] sizes = new int[]{12, 14, 17};
        final String[] labels = new String[]{"Мелкий", "Средний", "Крупный"};
        for (int i = 0; i < sizes.length; i++) {
            final int sz = sizes[i];
            RadioButton rb = new RadioButton(this);
            rb.setText(labels[i]);
            rb.setTextColor(0xFFF5F5F5);
            rb.setId(100 + sz);
            rb.setChecked(curFont == sz);
            rb.setPadding(0, 0, p12, 0);
            rgFont.addView(rb);
        }
        rgFont.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                int chosen = checkedId - 100;
                if (chosen >= 11 && chosen <= 22) {
                    AppPrefs.setFontSizeSp(SettingsActivity.this, chosen);
                }
            }
        });
        body.addView(rgFont);

        // --- MEDIA & CACHE ---
        addSectionTitle(body, "Медиа и кэш");

        CheckBox cbAutoDl = new CheckBox(this);
        cbAutoDl.setText("Автозагрузка сжатых фото (выкл. по умолчанию)");
        cbAutoDl.setTextColor(0xFFF5F5F5);
        cbAutoDl.setChecked(AppPrefs.isAutoDownloadPhotos(this));
        cbAutoDl.setPadding(0, p8, 0, p8);
        cbAutoDl.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                AppPrefs.setAutoDownloadPhotos(SettingsActivity.this, isChecked);
            }
        });
        body.addView(cbAutoDl);

        RadioGroup rgDays = new RadioGroup(this);
        rgDays.setOrientation(RadioGroup.HORIZONTAL);
        int curDays = AppPrefs.getKeepMediaDays(this);
        final int[] dayOpts = new int[]{1, 3, 7};
        for (int d : dayOpts) {
            RadioButton rb = new RadioButton(this);
            rb.setText(d + " дн.");
            rb.setTextColor(0xFFF5F5F5);
            rb.setId(200 + d);
            rb.setChecked(curDays == d);
            rb.setPadding(0, 0, p12, 0);
            rgDays.addView(rb);
        }
        rgDays.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                int d = checkedId - 200;
                if (d > 0) AppPrefs.setKeepMediaDays(SettingsActivity.this, d);
            }
        });
        body.addView(rgDays);

        Button btnClear = new Button(this);
        btnClear.setText("Очистить кэш медиа и память");
        btnClear.setTextColor(0xFFFFFFFF);
        btnClear.setBackground(UiUtil.roundedRect(0xFF2B5278, UiUtil.dp(this, 8)));
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiUtil.dp(this, 44));
        clLp.topMargin = p12;
        btnClear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TdManager.get().clearAllCache(new Runnable() {
                    @Override
                    public void run() {
                        Toast.makeText(SettingsActivity.this, "Кэш очищен", Toast.LENGTH_SHORT).show();
                    }
                });
            }
        });
        body.addView(btnClear, clLp);

        // --- API KEYS ---
        addSectionTitle(body, "Свои API ключи (my.telegram.org)");

        final EditText etId = new EditText(this);
        etId.setHint("api_id");
        etId.setInputType(InputType.TYPE_CLASS_NUMBER);
        etId.setTextColor(0xFFFFFFFF);
        etId.setHintTextColor(0xFF6C7883);
        etId.setText(String.valueOf(AppPrefs.getApiId(this)));
        body.addView(etId);

        final EditText etHash = new EditText(this);
        etHash.setHint("api_hash");
        etHash.setTextColor(0xFFFFFFFF);
        etHash.setHintTextColor(0xFF6C7883);
        etHash.setText(AppPrefs.getApiHash(this));
        body.addView(etHash);

        Button btnSaveApi = new Button(this);
        btnSaveApi.setText("Сохранить API ключи");
        btnSaveApi.setTextColor(0xFFFFFFFF);
        btnSaveApi.setBackground(UiUtil.roundedRect(0xFF242F3D, UiUtil.dp(this, 8)));
        btnSaveApi.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    int id = Integer.parseInt(etId.getText().toString().trim());
                    String hash = etHash.getText().toString().trim();
                    if (id <= 0 || hash.length() < 16) {
                        Toast.makeText(SettingsActivity.this, "Некорректные ключи", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    AppPrefs.saveApiCredentials(SettingsActivity.this, id, hash);
                    Toast.makeText(SettingsActivity.this, "Сохранено (применится после перезапуска)", Toast.LENGTH_SHORT).show();
                } catch (NumberFormatException e) {
                    Toast.makeText(SettingsActivity.this, "api_id должен быть числом", Toast.LENGTH_SHORT).show();
                }
            }
        });
        body.addView(btnSaveApi, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiUtil.dp(this, 42)));

        // --- LOGOUT ---
        Button btnLogout = new Button(this);
        btnLogout.setText("Выйти из аккаунта");
        btnLogout.setTextColor(0xFFFFFFFF);
        btnLogout.setBackground(UiUtil.roundedRect(0xFF8B2635, UiUtil.dp(this, 8)));
        LinearLayout.LayoutParams loLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiUtil.dp(this, 46));
        loLp.topMargin = UiUtil.dp(this, 24);
        btnLogout.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                TdManager.get().send(new TdApi.LogOut(), null);
                Intent i = new Intent(SettingsActivity.this, AuthActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(i);
                finish();
            }
        });
        body.addView(btnLogout, loLp);

        setContentView(scroll);
    }

    private void addSectionTitle(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(0xFF64B5EF);
        tv.setTextSize(13);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(0, UiUtil.dp(this, 16), 0, UiUtil.dp(this, 4));
        parent.addView(tv);
    }
}
