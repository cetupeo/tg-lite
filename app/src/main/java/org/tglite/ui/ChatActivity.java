package org.tglite.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import org.drinkless.tdlib.Client;
import org.drinkless.tdlib.TdApi;
import org.tglite.core.AppPrefs;
import org.tglite.core.BitmapCache;
import org.tglite.core.ExternalBrowserRouter;
import org.tglite.core.TdManager;
import org.tglite.core.ThreadPools;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * Lightweight chat screen:
 * - Text messages with clickable URLs routed strictly to external system browser (ZERO WebView).
 * - Photos & static WebP stickers only: NO auto-download by default (tap to load), RGB_565 downsampled decode.
 * - Animated TGS/Lottie & video stickers gracefully fall back to emoji + label (zero RLottie/FFmpeg RAM).
 * - Hard-capped message list window (max 120 messages in RAM) to prevent OOM on Android 7.
 */
public final class ChatActivity extends Activity {

    public static final String EXTRA_CHAT_ID = "chat_id";
    public static final String EXTRA_CHAT_TITLE = "chat_title";
    private static final int MAX_MESSAGES_IN_RAM = 120;

    private long chatId;
    private String chatTitle;

    private ListView listView;
    private EditText etMessage;
    private MsgAdapter adapter;

    private final List<TdApi.Message> messages = new ArrayList<TdApi.Message>();
    private final HashMap<Integer, String> downloadedFiles = new HashMap<Integer, String>();

    private final TdManager.Listener listener = new TdManager.SimpleListener() {
        @Override
        public void onNewMessage(TdApi.Message message) {
            if (message.chatId == chatId) {
                addOrReplaceMessage(message);
                adapter.notifyDataSetChanged();
                listView.setSelection(adapter.getCount() - 1);
                markViewed(message.id);
            }
        }

        @Override
        public void onMessagesDeleted(long deletedChatId, long[] messageIds) {
            if (deletedChatId != chatId || messageIds == null) return;
            boolean changed = false;
            for (long delId : messageIds) {
                for (int i = messages.size() - 1; i >= 0; i--) {
                    if (messages.get(i).id == delId) {
                        messages.remove(i);
                        changed = true;
                        break;
                    }
                }
            }
            if (changed) {
                adapter.notifyDataSetChanged();
            }
        }

        @Override
        public void onFileUpdated(TdApi.File file) {
            if (file != null && file.local != null && file.local.isDownloadingCompleted
                    && file.local.path != null && !file.local.path.isEmpty()) {
                downloadedFiles.put(file.id, file.local.path);
                adapter.notifyDataSetChanged();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        chatId = getIntent().getLongExtra(EXTRA_CHAT_ID, 0L);
        chatTitle = getIntent().getStringExtra(EXTRA_CHAT_TITLE);
        if (chatTitle == null) chatTitle = "Чат";
        buildUi();
        TdManager.get().send(new TdApi.OpenChat(chatId), null);
        loadHistory(0L);
    }

    @Override
    protected void onStart() {
        super.onStart();
        TdManager.get().addListener(listener);
    }

    @Override
    protected void onStop() {
        super.onStop();
        TdManager.get().removeListener(listener);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        TdManager.get().send(new TdApi.CloseChat(chatId), null);
        messages.clear();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0E1621);

        // Top bar
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0xFF1C2733);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int p12 = UiUtil.dp(this, 12);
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

        TextView tvTitle = new TextView(this);
        tvTitle.setText(chatTitle);
        tvTitle.setTextSize(17);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(0xFFFFFFFF);
        tvTitle.setSingleLine(true);
        bar.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnOlder = new TextView(this);
        btnOlder.setText("История");
        btnOlder.setTextSize(13);
        btnOlder.setTextColor(0xFF64B5EF);
        btnOlder.setPadding(p12, UiUtil.dp(this, 8), 0, UiUtil.dp(this, 8));
        btnOlder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                long oldest = messages.isEmpty() ? 0L : messages.get(0).id;
                loadHistory(oldest);
            }
        });
        bar.addView(btnOlder);

        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiUtil.dp(this, 50)));

        // Message list
        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setTranscriptMode(ListView.TRANSCRIPT_MODE_NORMAL);
        listView.setStackFromBottom(true);
        listView.setScrollingCacheEnabled(false);
        adapter = new MsgAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < messages.size()) {
                    showMessageActions(messages.get(position));
                    return true;
                }
                return false;
            }
        });
        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Composer bar
        LinearLayout inputBar = new LinearLayout(this);
        inputBar.setOrientation(LinearLayout.HORIZONTAL);
        inputBar.setBackgroundColor(0xFF1C2733);
        inputBar.setGravity(Gravity.CENTER_VERTICAL);
        int p8 = UiUtil.dp(this, 8);
        inputBar.setPadding(p8, p8, p8, p8);

        etMessage = new EditText(this);
        etMessage.setHint("Сообщение...");
        etMessage.setTextColor(0xFFFFFFFF);
        etMessage.setHintTextColor(0xFF6C7883);
        etMessage.setBackground(UiUtil.roundedRect(0xFF242F3D, UiUtil.dp(this, 8)));
        etMessage.setPadding(p12, p8, p12, p8);
        etMessage.setMaxLines(4);
        inputBar.addView(etMessage, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button btnSend = new Button(this);
        btnSend.setText("→");
        btnSend.setTextSize(18);
        btnSend.setTextColor(0xFFFFFFFF);
        btnSend.setBackground(UiUtil.roundedRect(0xFF2AABEE, UiUtil.dp(this, 8)));
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                UiUtil.dp(this, 48), UiUtil.dp(this, 42));
        sLp.leftMargin = p8;
        btnSend.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendText(); }
        });
        inputBar.addView(btnSend, sLp);

        root.addView(inputBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
    }

    private void loadHistory(final long fromMessageId) {
        TdManager.get().send(
                new TdApi.GetChatHistory(chatId, fromMessageId, 0, 30, false),
                new Client.ResultHandler() {
                    @Override
                    public void onResult(final TdApi.Object object) {
                        if (!(object instanceof TdApi.Messages)) return;
                        final TdApi.Message[] arr = ((TdApi.Messages) object).messages;
                        if (arr == null || arr.length == 0) return;
                        ThreadPools.runOnUi(new Runnable() {
                            @Override
                            public void run() {
                                for (TdApi.Message m : arr) {
                                    addOrReplaceMessage(m);
                                }
                                Collections.sort(messages, new Comparator<TdApi.Message>() {
                                    @Override
                                    public int compare(TdApi.Message a, TdApi.Message b) {
                                        return Long.compare(a.id, b.id);
                                    }
                                });
                                while (messages.size() > MAX_MESSAGES_IN_RAM) {
                                    messages.remove(0);
                                }
                                adapter.notifyDataSetChanged();
                                if (fromMessageId == 0L && !messages.isEmpty()) {
                                    listView.setSelection(messages.size() - 1);
                                    markViewed(messages.get(messages.size() - 1).id);
                                }
                            }
                        });
                    }
                }
        );
    }

    private void addOrReplaceMessage(TdApi.Message m) {
        for (int i = 0; i < messages.size(); i++) {
            if (messages.get(i).id == m.id) {
                messages.set(i, m);
                return;
            }
        }
        messages.add(m);
        if (messages.size() > MAX_MESSAGES_IN_RAM) {
            messages.remove(0);
        }
    }

    private void markViewed(long messageId) {
        // Ghost Mode: read messages silently without sending read receipts!
        if (AppPrefs.isGhostMode(this)) return;
        TdManager.get().send(new TdApi.ViewMessages(chatId, new long[]{messageId}, null, false), null);
    }

    private void showMessageActions(final TdApi.Message msg) {
        final String textToCopy = TdManager.summarizeContent(msg.content);
        final CharSequence[] actions = new CharSequence[]{
                "Копировать текст",
                "Удалить у меня",
                "Удалить у всех"
        };
        new AlertDialog.Builder(this)
                .setTitle("Действие с сообщением")
                .setItems(actions, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                            if (cm != null && textToCopy != null && !textToCopy.isEmpty()) {
                                cm.setPrimaryClip(ClipData.newPlainText("msg", textToCopy));
                                Toast.makeText(ChatActivity.this, "Скопировано", Toast.LENGTH_SHORT).show();
                            }
                        } else if (which == 1) {
                            deleteMsg(msg.id, false);
                        } else if (which == 2) {
                            deleteMsg(msg.id, true);
                        }
                    }
                })
                .show();
    }

    private void deleteMsg(final long msgId, boolean revoke) {
        TdManager.get().deleteMessage(chatId, msgId, revoke, new Client.ResultHandler() {
            @Override
            public void onResult(final TdApi.Object object) {
                ThreadPools.runOnUi(new Runnable() {
                    @Override
                    public void run() {
                        if (object instanceof TdApi.Error) {
                            Toast.makeText(ChatActivity.this,
                                    "Ошибка удаления: " + ((TdApi.Error) object).message,
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            for (int i = messages.size() - 1; i >= 0; i--) {
                                if (messages.get(i).id == msgId) {
                                    messages.remove(i);
                                    adapter.notifyDataSetChanged();
                                    break;
                                }
                            }
                            Toast.makeText(ChatActivity.this, "Сообщение удалено", Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        });
    }

    private void sendText() {
        String txt = etMessage.getText().toString().trim();
        if (txt.isEmpty()) return;
        etMessage.setText("");

        TdApi.FormattedText ft = new TdApi.FormattedText(txt, null);
        TdApi.InputMessageText content = new TdApi.InputMessageText(ft, null, true);
        TdManager.get().send(
                new TdApi.SendMessage(chatId, null, null, null, null, content),
                new Client.ResultHandler() {
                    @Override
                    public void onResult(final TdApi.Object object) {
                        if (object instanceof TdApi.Error) {
                            ThreadPools.runOnUi(new Runnable() {
                                @Override
                                public void run() {
                                    Toast.makeText(ChatActivity.this,
                                            "Не отправлено: " + ((TdApi.Error) object).message,
                                            Toast.LENGTH_SHORT).show();
                                }
                            });
                        }
                    }
                }
        );
    }

    private void requestDownload(int fileId) {
        TdManager.get().send(new TdApi.DownloadFile(fileId, 16, 0, 0, false), null);
    }

    private final class MsgAdapter extends BaseAdapter {
        private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());

        @Override public int getCount() { return messages.size(); }
        @Override public TdApi.Message getItem(int pos) { return messages.get(pos); }
        @Override public long getItemId(int pos) { return messages.get(pos).id; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            MsgHolder h;
            if (convertView == null) {
                int p10 = UiUtil.dp(ChatActivity.this, 10);
                int p6 = UiUtil.dp(ChatActivity.this, 6);

                LinearLayout wrap = new LinearLayout(ChatActivity.this);
                wrap.setOrientation(LinearLayout.VERTICAL);
                wrap.setPadding(p10, UiUtil.dp(ChatActivity.this, 3), p10, UiUtil.dp(ChatActivity.this, 3));

                LinearLayout bubble = new LinearLayout(ChatActivity.this);
                bubble.setOrientation(LinearLayout.VERTICAL);
                bubble.setPadding(p10, p6, p10, p6);

                TextView tvSender = new TextView(ChatActivity.this);
                tvSender.setTextSize(12);
                tvSender.setTypeface(Typeface.DEFAULT_BOLD);
                tvSender.setTextColor(0xFF64B5EF);
                bubble.addView(tvSender);

                ImageView ivMedia = new ImageView(ChatActivity.this);
                ivMedia.setAdjustViewBounds(true);
                ivMedia.setScaleType(ImageView.ScaleType.FIT_CENTER);
                ivMedia.setMaxWidth(UiUtil.dp(ChatActivity.this, 220));
                ivMedia.setMaxHeight(UiUtil.dp(ChatActivity.this, 220));
                bubble.addView(ivMedia);

                TextView tvLoadBtn = new TextView(ChatActivity.this);
                tvLoadBtn.setTextSize(13);
                tvLoadBtn.setTextColor(0xFF64B5EF);
                tvLoadBtn.setPadding(0, p6, 0, p6);
                bubble.addView(tvLoadBtn);

                TextView tvBody = new TextView(ChatActivity.this);
                tvBody.setTextSize(AppPrefs.getFontSizeSp(ChatActivity.this));
                tvBody.setTextColor(0xFFF5F5F5);
                tvBody.setLinkTextColor(0xFF64B5EF);
                bubble.addView(tvBody);

                TextView tvTime = new TextView(ChatActivity.this);
                tvTime.setTextSize(10);
                tvTime.setTextColor(0xFF7D93A8);
                tvTime.setGravity(Gravity.END);
                bubble.addView(tvTime);

                wrap.addView(bubble, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                h = new MsgHolder(wrap, bubble, tvSender, ivMedia, tvLoadBtn, tvBody, tvTime);
                wrap.setTag(h);
                convertView = wrap;
            } else {
                h = (MsgHolder) convertView.getTag();
            }

            TdApi.Message m = messages.get(position);
            h.wrap.setGravity(m.isOutgoing ? Gravity.END : Gravity.START);
            h.bubble.setBackground(UiUtil.roundedRect(
                    m.isOutgoing ? 0xFF2B5278 : 0xFF182533,
                    UiUtil.dp(ChatActivity.this, 10)));

            // Sender label for incoming messages
            if (!m.isOutgoing && m.senderId instanceof TdApi.MessageSenderUser) {
                long uid = ((TdApi.MessageSenderUser) m.senderId).userId;
                h.tvSender.setVisibility(View.VISIBLE);
                h.tvSender.setText(TdManager.get().getUserName(uid));
            } else {
                h.tvSender.setVisibility(View.GONE);
            }

            h.ivMedia.setVisibility(View.GONE);
            h.ivMedia.setImageDrawable(null);
            h.tvLoadBtn.setVisibility(View.GONE);
            h.tvLoadBtn.setOnClickListener(null);

            TdApi.MessageContent c = m.content;
            if (c instanceof TdApi.MessageText) {
                TdApi.MessageText mt = (TdApi.MessageText) c;
                h.tvBody.setVisibility(View.VISIBLE);
                h.tvBody.setText(mt.text != null ? mt.text.text : "");
                ExternalBrowserRouter.linkifyToExternalBrowser(h.tvBody);
            } else if (c instanceof TdApi.MessagePhoto) {
                bindPhoto(h, (TdApi.MessagePhoto) c);
            } else if (c instanceof TdApi.MessageVideo) {
                bindVideo(h, (TdApi.MessageVideo) c);
            } else if (c instanceof TdApi.MessageSticker) {
                bindSticker(h, (TdApi.MessageSticker) c);
            } else {
                h.tvBody.setVisibility(View.VISIBLE);
                h.tvBody.setText(TdManager.summarizeContent(c));
            }

            h.tvTime.setText(timeFmt.format(new Date(m.date * 1000L)));
            return convertView;
        }

        private void bindPhoto(final MsgHolder h, TdApi.MessagePhoto mp) {
            String cap = mp.caption != null && mp.caption.text != null ? mp.caption.text : "";
            if (!cap.isEmpty()) {
                h.tvBody.setVisibility(View.VISIBLE);
                h.tvBody.setText(cap);
                ExternalBrowserRouter.linkifyToExternalBrowser(h.tvBody);
            } else {
                h.tvBody.setVisibility(View.GONE);
            }

            TdApi.File photoFile = pickSmallestReadablePhoto(mp.photo);
            if (photoFile == null) return;

            final String localPath = resolvePath(photoFile);
            if (localPath != null) {
                h.ivMedia.setVisibility(View.VISIBLE);
                BitmapCache.loadFile(localPath, h.ivMedia, 480, false);
                h.ivMedia.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent i = new Intent(ChatActivity.this, MediaViewerActivity.class);
                        i.putExtra(MediaViewerActivity.EXTRA_PATH, localPath);
                        i.putExtra(MediaViewerActivity.EXTRA_IS_VIDEO, false);
                        startActivity(i);
                    }
                });
            } else if (AppPrefs.isAutoDownloadPhotos(ChatActivity.this)) {
                h.tvLoadBtn.setVisibility(View.VISIBLE);
                h.tvLoadBtn.setText("Загрузка фото...");
                requestDownload(photoFile.id);
            } else {
                h.tvLoadBtn.setVisibility(View.VISIBLE);
                int kb = Math.max(1, (int) (photoFile.expectedSize / 1024L));
                h.tvLoadBtn.setText("[Загрузить фото • ~" + kb + " КБ]");
                final int fid = photoFile.id;
                h.tvLoadBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        h.tvLoadBtn.setText("Загрузка фото...");
                        requestDownload(fid);
                    }
                });
            }
        }

        private void bindVideo(final MsgHolder h, TdApi.MessageVideo mv) {
            String cap = mv.caption != null && mv.caption.text != null ? mv.caption.text : "";
            if (!cap.isEmpty()) {
                h.tvBody.setVisibility(View.VISIBLE);
                h.tvBody.setText(cap);
                ExternalBrowserRouter.linkifyToExternalBrowser(h.tvBody);
            } else {
                h.tvBody.setVisibility(View.GONE);
            }
            if (mv.video == null || mv.video.video == null) return;
            TdApi.File vf = mv.video.video;
            final String localPath = resolvePath(vf);
            h.tvLoadBtn.setVisibility(View.VISIBLE);
            if (localPath != null) {
                h.tvLoadBtn.setText("[▶ Смотреть видео (" + mv.video.duration + "с)]");
                h.tvLoadBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Intent i = new Intent(ChatActivity.this, MediaViewerActivity.class);
                        i.putExtra(MediaViewerActivity.EXTRA_PATH, localPath);
                        i.putExtra(MediaViewerActivity.EXTRA_IS_VIDEO, true);
                        startActivity(i);
                    }
                });
            } else {
                long mb10 = Math.max(1L, vf.expectedSize / (1024L * 102L));
                h.tvLoadBtn.setText("[↓ Скачать видео • ~" + (mb10 / 10.0) + " МБ]");
                final int fid = vf.id;
                h.tvLoadBtn.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        h.tvLoadBtn.setText("Загрузка видео...");
                        requestDownload(fid);
                    }
                });
            }
        }

        private void bindSticker(final MsgHolder h, TdApi.MessageSticker ms) {
            if (ms.sticker == null) return;
            // ONLY static WebP stickers are rendered; TGS (Lottie) & WEBM (video) are skipped to save RAM/CPU!
            if (ms.sticker.format instanceof TdApi.StickerFormatWebp && ms.sticker.sticker != null) {
                h.tvBody.setVisibility(View.GONE);
                String localPath = resolvePath(ms.sticker.sticker);
                if (localPath != null) {
                    h.ivMedia.setVisibility(View.VISIBLE);
                    BitmapCache.loadFile(localPath, h.ivMedia, 256, true);
                } else {
                    h.tvLoadBtn.setVisibility(View.VISIBLE);
                    String emo = ms.sticker.emoji != null ? ms.sticker.emoji : "";
                    h.tvLoadBtn.setText(emo + " [Показать WebP стикер]");
                    final int fid = ms.sticker.sticker.id;
                    h.tvLoadBtn.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            h.tvLoadBtn.setText("Загрузка стикера...");
                            requestDownload(fid);
                        }
                    });
                }
            } else {
                h.tvBody.setVisibility(View.VISIBLE);
                String emo = ms.sticker.emoji != null ? ms.sticker.emoji : "🙂";
                h.tvBody.setText(emo + " [Анимированный стикер отключён]");
            }
        }

        private TdApi.File pickSmallestReadablePhoto(TdApi.Photo photo) {
            if (photo == null || photo.sizes == null || photo.sizes.length == 0) return null;
            // Pick medium size (~320-640px) instead of 4K original to save RAM & mobile data
            TdApi.PhotoSize best = photo.sizes[0];
            for (TdApi.PhotoSize ps : photo.sizes) {
                if (ps.width >= 320 && ps.width <= 800) {
                    best = ps;
                    break;
                }
                if (ps.width > best.width && ps.width <= 800) {
                    best = ps;
                }
            }
            return best.photo;
        }

        private String resolvePath(TdApi.File f) {
            if (f == null) return null;
            if (f.local != null && f.local.isDownloadingCompleted
                    && f.local.path != null && !f.local.path.isEmpty()) {
                return f.local.path;
            }
            return downloadedFiles.get(f.id);
        }
    }

    private static final class MsgHolder {
        final LinearLayout wrap, bubble;
        final TextView tvSender, tvLoadBtn, tvBody, tvTime;
        final ImageView ivMedia;
        MsgHolder(LinearLayout w, LinearLayout b, TextView s, ImageView iv, TextView lb, TextView body, TextView tm) {
            this.wrap = w;
            this.bubble = b;
            this.tvSender = s;
            this.ivMedia = iv;
            this.tvLoadBtn = lb;
            this.tvBody = body;
            this.tvTime = tm;
        }
    }
}
