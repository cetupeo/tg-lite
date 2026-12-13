package org.tglite.ui;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.drinkless.tdlib.TdApi;
import org.tglite.core.TdManager;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Main chat list screen built on pure Android Framework ListView + flat ViewHolder recycling.
 * - Zero Stories bar, zero Mini Apps/Wallet banners, zero Lottie/avatars bloat.
 * - Flat 1-level row layout -> < 1 ms measure/layout on ARMv7 Android 7 CPUs.
 */
public final class MainActivity extends Activity {

    private TextView tvHeaderTitle;
    private TextView tvEmpty;
    private ListView listView;
    private ChatAdapter adapter;
    private boolean loadingMore = false;

    private final TdManager.Listener listener = new TdManager.SimpleListener() {
        @Override
        public void onAuthStateChanged(TdApi.AuthorizationState state) {
            checkAuth(state);
        }

        @Override
        public void onConnectionStateChanged(String label) {
            updateHeaderTitle(label);
        }

        @Override
        public void onChatListUpdated() {
            refreshChats();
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
        updateHeaderTitle(TdManager.get().getConnectionLabel());
        if (checkAuth(TdManager.get().getAuthState())) {
            refreshChats();
        }
    }

    private void updateHeaderTitle(String baseLabel) {
        if (tvHeaderTitle == null) return;
        boolean ghost = org.tglite.core.AppPrefs.isGhostMode(this);
        tvHeaderTitle.setText(ghost ? (baseLabel + " [Невидимка]") : baseLabel);
    }

    @Override
    protected void onStop() {
        super.onStop();
        TdManager.get().removeListener(listener);
    }

    private boolean checkAuth(TdApi.AuthorizationState state) {
        if (TdManager.get().getInitError() != null) {
            openAuth();
            return false;
        }
        if (state instanceof TdApi.AuthorizationStateWaitPhoneNumber
                || state instanceof TdApi.AuthorizationStateWaitCode
                || state instanceof TdApi.AuthorizationStateWaitPassword
                || state instanceof TdApi.AuthorizationStateClosed) {
            openAuth();
            return false;
        }
        return state instanceof TdApi.AuthorizationStateReady;
    }

    private void openAuth() {
        Intent i = new Intent(this, AuthActivity.class);
        startActivity(i);
        finish();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF17212B);

        // Minimal 52dp top toolbar (no Toolbar/AppCompat inflation)
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(0xFF1C2733);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int p16 = UiUtil.dp(this, 16);
        bar.setPadding(p16, 0, p16, 0);

        tvHeaderTitle = new TextView(this);
        tvHeaderTitle.setText("TG Lite");
        tvHeaderTitle.setTextSize(19);
        tvHeaderTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvHeaderTitle.setTextColor(0xFFFFFFFF);
        bar.addView(tvHeaderTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btnSettings = new TextView(this);
        btnSettings.setText("Настройки");
        btnSettings.setTextSize(14);
        btnSettings.setTextColor(0xFF64B5EF);
        btnSettings.setPadding(UiUtil.dp(this, 12), UiUtil.dp(this, 8), UiUtil.dp(this, 4), UiUtil.dp(this, 8));
        btnSettings.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        bar.addView(btnSettings);

        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiUtil.dp(this, 52)));

        tvEmpty = new TextView(this);
        tvEmpty.setText("Загрузка чатов...");
        tvEmpty.setTextColor(0xFF8A9AA9);
        tvEmpty.setTextSize(14);
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setPadding(p16, UiUtil.dp(this, 32), p16, p16);
        root.addView(tvEmpty, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        listView = new ListView(this);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setCacheColorHint(0xFF17212B);
        listView.setScrollingCacheEnabled(false);

        adapter = new ChatAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                TdApi.Chat chat = adapter.getItem(position);
                if (chat != null) {
                    Intent i = new Intent(MainActivity.this, ChatActivity.class);
                    i.putExtra(ChatActivity.EXTRA_CHAT_ID, chat.id);
                    i.putExtra(ChatActivity.EXTRA_CHAT_TITLE, chat.title);
                    startActivity(i);
                }
            }
        });
        listView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView view, int scrollState) {}
            @Override
            public void onScroll(AbsListView view, int firstVisible, int visibleCount, int totalCount) {
                if (!loadingMore && totalCount > 0 && (firstVisible + visibleCount) >= (totalCount - 6)) {
                    loadingMore = true;
                    TdManager.get().loadMoreChats(30);
                }
            }
        });

        root.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private void refreshChats() {
        List<TdApi.Chat> list = TdManager.get().getOrderedMainChats();
        loadingMore = false;
        adapter.setItems(list);
        tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private final class ChatAdapter extends BaseAdapter {
        private List<TdApi.Chat> items = new ArrayList<TdApi.Chat>();
        private final SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());

        void setItems(List<TdApi.Chat> newItems) {
            this.items = newItems;
            notifyDataSetChanged();
        }

        @Override public int getCount() { return items.size(); }
        @Override public TdApi.Chat getItem(int pos) { return items.get(pos); }
        @Override public long getItemId(int pos) { return items.get(pos).id; }
        @Override public boolean hasStableIds() { return true; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Holder h;
            if (convertView == null) {
                int p12 = UiUtil.dp(MainActivity.this, 12);
                int p10 = UiUtil.dp(MainActivity.this, 10);
                int avSize = UiUtil.dp(MainActivity.this, 44);

                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(p12, p10, p12, p10);

                TextView tvAvatar = new TextView(MainActivity.this);
                tvAvatar.setGravity(Gravity.CENTER);
                tvAvatar.setTextColor(0xFFFFFFFF);
                tvAvatar.setTextSize(15);
                tvAvatar.setTypeface(Typeface.DEFAULT_BOLD);
                LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(avSize, avSize);
                avLp.rightMargin = p12;
                row.addView(tvAvatar, avLp);

                LinearLayout col = new LinearLayout(MainActivity.this);
                col.setOrientation(LinearLayout.VERTICAL);

                LinearLayout top = new LinearLayout(MainActivity.this);
                top.setOrientation(LinearLayout.HORIZONTAL);

                TextView tvTitle = new TextView(MainActivity.this);
                tvTitle.setTextColor(0xFFF5F5F5);
                tvTitle.setTextSize(15);
                tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
                tvTitle.setSingleLine(true);
                tvTitle.setEllipsize(TextUtils.TruncateAt.END);
                top.addView(tvTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView tvTime = new TextView(MainActivity.this);
                tvTime.setTextColor(0xFF708499);
                tvTime.setTextSize(12);
                top.addView(tvTime);

                col.addView(top, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout bot = new LinearLayout(MainActivity.this);
                bot.setOrientation(LinearLayout.HORIZONTAL);
                bot.setPadding(0, UiUtil.dp(MainActivity.this, 3), 0, 0);

                TextView tvPreview = new TextView(MainActivity.this);
                tvPreview.setTextColor(0xFF8A9AA9);
                tvPreview.setTextSize(13);
                tvPreview.setSingleLine(true);
                tvPreview.setEllipsize(TextUtils.TruncateAt.END);
                bot.addView(tvPreview, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView tvUnread = new TextView(MainActivity.this);
                tvUnread.setTextColor(0xFFFFFFFF);
                tvUnread.setTextSize(11);
                tvUnread.setTypeface(Typeface.DEFAULT_BOLD);
                tvUnread.setGravity(Gravity.CENTER);
                int p6 = UiUtil.dp(MainActivity.this, 6);
                tvUnread.setPadding(p6, UiUtil.dp(MainActivity.this, 2), p6, UiUtil.dp(MainActivity.this, 2));
                tvUnread.setBackground(UiUtil.roundedRect(0xFF2AABEE, UiUtil.dp(MainActivity.this, 10)));
                bot.addView(tvUnread);

                col.addView(bot, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                row.addView(col, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                h = new Holder(tvAvatar, tvTitle, tvTime, tvPreview, tvUnread);
                row.setTag(h);
                convertView = row;
            } else {
                h = (Holder) convertView.getTag();
            }

            TdApi.Chat c = items.get(position);
            h.tvAvatar.setText(UiUtil.initials(c.title));
            h.tvAvatar.setBackground(UiUtil.circle(UiUtil.avatarColorForId(c.id)));
            h.tvTitle.setText(c.title != null ? c.title : "Чат");

            if (c.lastMessage != null) {
                h.tvPreview.setText(TdManager.summarizeContent(c.lastMessage.content));
                h.tvTime.setText(timeFmt.format(new Date(c.lastMessage.date * 1000L)));
            } else {
                h.tvPreview.setText("");
                h.tvTime.setText("");
            }

            if (c.unreadCount > 0) {
                h.tvUnread.setVisibility(View.VISIBLE);
                h.tvUnread.setText(c.unreadCount > 999 ? "999+" : String.valueOf(c.unreadCount));
            } else {
                h.tvUnread.setVisibility(View.GONE);
            }

            return convertView;
        }
    }

    private static final class Holder {
        final TextView tvAvatar, tvTitle, tvTime, tvPreview, tvUnread;
        Holder(TextView a, TextView t, TextView tm, TextView p, TextView u) {
            this.tvAvatar = a;
            this.tvTitle = t;
            this.tvTime = tm;
            this.tvPreview = p;
            this.tvUnread = u;
        }
    }
}
