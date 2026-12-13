package org.tglite.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.drinkless.tdlib.Client;
import org.drinkless.tdlib.TdApi;
import org.tglite.core.AppPrefs;
import org.tglite.core.TdManager;
import org.tglite.core.ThreadPools;

/**
 * Pure programmatic Android Views authentication screen (Phone -> SMS/TG Code -> 2FA Password).
 * Also allows overriding api_id / api_hash directly on-device if needed.
 */
public final class AuthActivity extends Activity {

    private TextView tvStatus;
    private TextView tvHint;
    private EditText etInput;
    private Button btnNext;
    private TextView btnResendCode;
    private TextView btnChangePhone;
    private LinearLayout apiPanel;
    private EditText etApiId;
    private EditText etApiHash;

    private final TdManager.Listener listener = new TdManager.SimpleListener() {
        @Override
        public void onAuthStateChanged(TdApi.AuthorizationState state) {
            renderState(state);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
    }

    @Override
    protected void onStart() {
        super.onStart();
        TdManager.get().addListener(listener);
        renderState(TdManager.get().getAuthState());
    }

    @Override
    protected void onStop() {
        super.onStop();
        TdManager.get().removeListener(listener);
    }

    private void buildUi() {
        int p16 = UiUtil.dp(this, 16);
        int p12 = UiUtil.dp(this, 12);
        int p8 = UiUtil.dp(this, 8);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF17212B);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(p16, UiUtil.dp(this, 40), p16, p16);
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(this);
        title.setText("TG Lite");
        title.setTextSize(26);
        title.setTextColor(0xFF64B5EF);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("Сверхлёгкий клиент Telegram для Android 7");
        sub.setTextSize(13);
        sub.setTextColor(0xFF8A9AA9);
        sub.setPadding(0, UiUtil.dp(this, 4), 0, UiUtil.dp(this, 24));
        root.addView(sub);

        tvStatus = new TextView(this);
        tvStatus.setTextSize(17);
        tvStatus.setTextColor(0xFFF5F5F5);
        root.addView(tvStatus);

        tvHint = new TextView(this);
        tvHint.setTextSize(13);
        tvHint.setTextColor(0xFF8A9AA9);
        tvHint.setPadding(0, p8, 0, p12);
        root.addView(tvHint);

        etInput = new EditText(this);
        etInput.setTextColor(0xFFFFFFFF);
        etInput.setHintTextColor(0xFF6C7883);
        etInput.setBackground(UiUtil.roundedRect(0xFF242F3D, UiUtil.dp(this, 8)));
        etInput.setPadding(p12, p12, p12, p12);
        etInput.setSingleLine(true);
        root.addView(etInput, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        btnNext = new Button(this);
        btnNext.setText("Продолжить");
        btnNext.setTextColor(0xFFFFFFFF);
        btnNext.setBackground(UiUtil.roundedRect(0xFF2AABEE, UiUtil.dp(this, 8)));
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiUtil.dp(this, 48));
        btnLp.topMargin = p16;
        root.addView(btnNext, btnLp);
        btnNext.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submitCurrentStep();
            }
        });

        btnResendCode = new TextView(this);
        btnResendCode.setText("Отправить код повторно (SMS)");
        btnResendCode.setTextSize(14);
        btnResendCode.setTextColor(0xFF64B5EF);
        btnResendCode.setGravity(Gravity.CENTER_HORIZONTAL);
        btnResendCode.setPadding(0, p12, 0, p8);
        btnResendCode.setVisibility(View.GONE);
        btnResendCode.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                btnResendCode.setEnabled(false);
                TdManager.get().send(new TdApi.ResendAuthenticationCode(null), new Client.ResultHandler() {
                    @Override
                    public void onResult(final TdApi.Object object) {
                        ThreadPools.runOnUi(new Runnable() {
                            @Override
                            public void run() {
                                btnResendCode.setEnabled(true);
                                if (object instanceof TdApi.Error) {
                                    Toast.makeText(AuthActivity.this,
                                            "Повтор не удался: " + ((TdApi.Error) object).message,
                                            Toast.LENGTH_LONG).show();
                                } else {
                                    Toast.makeText(AuthActivity.this, "Код отправлен повторно", Toast.LENGTH_SHORT).show();
                                }
                            }
                        });
                    }
                });
            }
        });
        root.addView(btnResendCode);

        btnChangePhone = new TextView(this);
        btnChangePhone.setText("← Изменить номер телефона");
        btnChangePhone.setTextSize(14);
        btnChangePhone.setTextColor(0xFF64B5EF);
        btnChangePhone.setGravity(Gravity.CENTER_HORIZONTAL);
        btnChangePhone.setPadding(0, p12, 0, p8);
        btnChangePhone.setVisibility(View.GONE);
        btnChangePhone.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                btnChangePhone.setEnabled(false);
                tvStatus.setText("Сброс номера...");
                tvHint.setText("Возврат к вводу номера телефона");
                TdManager.get().resetAuthToPhone();
            }
        });
        root.addView(btnChangePhone);

        TextView toggleApi = new TextView(this);
        toggleApi.setText("Настроить свой API ID / API Hash (my.telegram.org)");
        toggleApi.setTextSize(13);
        toggleApi.setTextColor(0xFF64B5EF);
        toggleApi.setGravity(Gravity.CENTER_HORIZONTAL);
        toggleApi.setPadding(0, UiUtil.dp(this, 24), 0, p8);
        root.addView(toggleApi);

        apiPanel = new LinearLayout(this);
        apiPanel.setOrientation(LinearLayout.VERTICAL);
        apiPanel.setVisibility(View.GONE);
        apiPanel.setBackground(UiUtil.roundedRect(0xFF1C2733, UiUtil.dp(this, 8)));
        apiPanel.setPadding(p12, p12, p12, p12);

        etApiId = new EditText(this);
        etApiId.setHint("api_id (число)");
        etApiId.setInputType(InputType.TYPE_CLASS_NUMBER);
        etApiId.setTextColor(0xFFFFFFFF);
        etApiId.setHintTextColor(0xFF6C7883);
        etApiId.setText(String.valueOf(AppPrefs.getApiId(this)));
        apiPanel.addView(etApiId);

        etApiHash = new EditText(this);
        etApiHash.setHint("api_hash (32 символа)");
        etApiHash.setTextColor(0xFFFFFFFF);
        etApiHash.setHintTextColor(0xFF6C7883);
        etApiHash.setText(AppPrefs.getApiHash(this));
        apiPanel.addView(etApiHash);

        Button btnSaveApi = new Button(this);
        btnSaveApi.setText("Сохранить API и применить");
        btnSaveApi.setTextColor(0xFFFFFFFF);
        btnSaveApi.setBackground(UiUtil.roundedRect(0xFF2B5278, UiUtil.dp(this, 6)));
        btnSaveApi.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    int id = Integer.parseInt(etApiId.getText().toString().trim());
                    String hash = etApiHash.getText().toString().trim();
                    if (id <= 0 || hash.length() < 16) {
                        Toast.makeText(AuthActivity.this, "Проверьте api_id и api_hash", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    AppPrefs.saveApiCredentials(AuthActivity.this, id, hash);
                    TdManager.get().resetAuthToPhone();
                    Toast.makeText(AuthActivity.this, "API ключи сохранены, переподключение...", Toast.LENGTH_SHORT).show();
                } catch (NumberFormatException e) {
                    Toast.makeText(AuthActivity.this, "api_id должен быть числом", Toast.LENGTH_SHORT).show();
                }
            }
        });
        apiPanel.addView(btnSaveApi);
        root.addView(apiPanel);

        toggleApi.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                apiPanel.setVisibility(apiPanel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
            }
        });

        setContentView(scroll);
    }

    private void renderState(TdApi.AuthorizationState state) {
        String initErr = TdManager.get().getInitError();
        if (initErr != null) {
            tvStatus.setText("Ошибка запуска TDLib");
            tvHint.setText(initErr);
            etInput.setVisibility(View.GONE);
            btnNext.setVisibility(View.GONE);
            return;
        }
        if (state == null || state instanceof TdApi.AuthorizationStateWaitTdlibParameters) {
            tvStatus.setText("Инициализация TDLib...");
            tvHint.setText("Подключение к серверам Telegram");
            etInput.setVisibility(View.GONE);
            btnNext.setEnabled(false);
            return;
        }

        if (state instanceof TdApi.AuthorizationStateReady) {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
            finish();
            return;
        }

        etInput.setVisibility(View.VISIBLE);
        btnNext.setVisibility(View.VISIBLE);
        btnNext.setEnabled(true);
        btnResendCode.setVisibility(View.GONE);
        btnChangePhone.setVisibility(View.GONE);
        btnChangePhone.setEnabled(true);

        if (state instanceof TdApi.AuthorizationStateWaitPhoneNumber) {
            tvStatus.setText("Вход по номеру телефона");
            tvHint.setText("Введите номер в международном формате (например, +79991234567)");
            etInput.setInputType(InputType.TYPE_CLASS_PHONE);
            etInput.setHint("+7...");
            etInput.setText("");
            btnNext.setText("Отправить код");
        } else if (state instanceof TdApi.AuthorizationStateWaitCode) {
            TdApi.AuthorizationStateWaitCode wc = (TdApi.AuthorizationStateWaitCode) state;
            tvStatus.setText("Введите код подтверждения");
            tvHint.setText(describeCodeDelivery(wc.codeInfo));
            etInput.setInputType(InputType.TYPE_CLASS_NUMBER);
            etInput.setHint("12345");
            etInput.setText("");
            btnNext.setText("Подтвердить код");
            if (wc.codeInfo != null && wc.codeInfo.nextType != null) {
                btnResendCode.setVisibility(View.VISIBLE);
            }
            btnChangePhone.setVisibility(View.VISIBLE);
        } else if (state instanceof TdApi.AuthorizationStateWaitPassword) {
            TdApi.AuthorizationStateWaitPassword wp = (TdApi.AuthorizationStateWaitPassword) state;
            tvStatus.setText("Облачный пароль (2FA)");
            String hint = wp.passwordHint != null && !wp.passwordHint.isEmpty()
                    ? "Подсказка: " + wp.passwordHint : "Введите пароль двухфакторной аутентификации";
            tvHint.setText(hint);
            etInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            etInput.setHint("Пароль");
            etInput.setText("");
            btnNext.setText("Войти");
            btnChangePhone.setVisibility(View.VISIBLE);
        } else {
            tvStatus.setText("Состояние: " + state.getClass().getSimpleName());
            tvHint.setText("Подождите...");
            etInput.setVisibility(View.GONE);
            btnNext.setEnabled(false);
        }
    }

    private String describeCodeDelivery(TdApi.AuthenticationCodeInfo info) {
        if (info == null || info.type == null) return "Код отправлен в Telegram или по SMS";
        if (info.type instanceof TdApi.AuthenticationCodeTypeTelegramMessage) {
            return "Код отправлен в чат «Telegram» на другом вашем устройстве";
        }
        if (info.type instanceof TdApi.AuthenticationCodeTypeSms) {
            return "Код отправлен по SMS на " + info.phoneNumber;
        }
        if (info.type instanceof TdApi.AuthenticationCodeTypeCall) {
            return "Вам поступит звонок с кодом на " + info.phoneNumber;
        }
        return "Код отправлен (" + info.type.getClass().getSimpleName() + ")";
    }

    private void submitCurrentStep() {
        TdApi.AuthorizationState state = TdManager.get().getAuthState();
        String val = etInput.getText().toString().trim();
        if (val.isEmpty() || state == null) return;

        btnNext.setEnabled(false);
        Client.ResultHandler errHandler = new Client.ResultHandler() {
            @Override
            public void onResult(final TdApi.Object object) {
                if (object instanceof TdApi.Error) {
                    ThreadPools.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            btnNext.setEnabled(true);
                            Toast.makeText(AuthActivity.this,
                                    "Ошибка: " + ((TdApi.Error) object).message,
                                    Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        };

        if (state instanceof TdApi.AuthorizationStateWaitPhoneNumber) {
            TdManager.get().send(new TdApi.SetAuthenticationPhoneNumber(val, null), errHandler);
        } else if (state instanceof TdApi.AuthorizationStateWaitCode) {
            TdManager.get().send(new TdApi.CheckAuthenticationCode(val), errHandler);
        } else if (state instanceof TdApi.AuthorizationStateWaitPassword) {
            TdManager.get().send(new TdApi.CheckAuthenticationPassword(val), errHandler);
        }
    }
}
