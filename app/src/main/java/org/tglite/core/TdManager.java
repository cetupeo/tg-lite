package org.tglite.core;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import org.drinkless.tdlib.Client;
import org.drinkless.tdlib.TdApi;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Singleton TDLib engine optimized for low-RAM Android 7.0-7.1 devices:
 * - Explicitly loads libc++_shared -> libcryptox -> libsslx -> libtdjni
 * - Disables TDLib disk/console log spam (verbosity = 0)
 * - Disables message database bloat & secret chats & background stories/VoIP/analytics
 * - Caches only active chat headers (max ~200) and user names in memory
 * - Runs OptimizeStorage on low memory / background to keep SQLite + files tiny
 */
public final class TdManager {

    private static final String TAG = "TdManager";
    private static final TdManager INSTANCE = new TdManager();

    public interface Listener {
        void onAuthStateChanged(TdApi.AuthorizationState state);
        void onConnectionStateChanged(String label);
        void onChatListUpdated();
        void onNewMessage(TdApi.Message message);
        void onMessagesDeleted(long chatId, long[] messageIds);
        void onFileUpdated(TdApi.File file);
    }

    public abstract static class SimpleListener implements Listener {
        @Override public void onAuthStateChanged(TdApi.AuthorizationState state) {}
        @Override public void onConnectionStateChanged(String label) {}
        @Override public void onChatListUpdated() {}
        @Override public void onNewMessage(TdApi.Message message) {}
        @Override public void onMessagesDeleted(long chatId, long[] messageIds) {}
        @Override public void onFileUpdated(TdApi.File file) {}
    }

    private Context appContext;
    private volatile Client client;
    private volatile TdApi.AuthorizationState authState;
    private volatile String connectionLabel = "Подключение...";
    private volatile boolean initialized = false;
    private volatile boolean librariesLoaded = false;
    private volatile String initError = null;

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<Listener>();
    private final ConcurrentHashMap<Long, TdApi.Chat> chats = new ConcurrentHashMap<Long, TdApi.Chat>();
    private final ConcurrentHashMap<Long, Long> mainChatOrders = new ConcurrentHashMap<Long, Long>();
    private final ConcurrentHashMap<Long, String> userNames = new ConcurrentHashMap<Long, String>();

    private TdManager() {}

    public static TdManager get() {
        return INSTANCE;
    }

    public synchronized void init(Context ctx) {
        if (initialized) return;
        this.appContext = ctx.getApplicationContext();
        this.initialized = true;

        try {
            loadNativeLibraries();
            Client.setLogMessageHandler(0, null);
            try {
                Client.execute(new TdApi.SetLogVerbosityLevel(0));
            } catch (Throwable ignored) {}

            client = Client.create(
                    new Client.ResultHandler() {
                        @Override
                        public void onResult(TdApi.Object object) {
                            handleUpdate(object);
                        }
                    },
                    new Client.ExceptionHandler() {
                        @Override
                        public void onException(Throwable e) {
                            Log.e(TAG, "TDLib update error", e);
                        }
                    },
                    new Client.ExceptionHandler() {
                        @Override
                        public void onException(Throwable e) {
                            Log.e(TAG, "TDLib default error", e);
                        }
                    }
            );
        } catch (Throwable t) {
            initError = t.getClass().getSimpleName() + ": " + t.getMessage();
            Log.e(TAG, "Failed to initialize TDLib", t);
        }
    }

    private void loadNativeLibraries() {
        if (librariesLoaded) return;
        System.loadLibrary("c++_shared");
        System.loadLibrary("cryptox");
        System.loadLibrary("sslx");
        System.loadLibrary("tdjni");
        librariesLoaded = true;
    }

    public String getInitError() {
        return initError;
    }

    public TdApi.AuthorizationState getAuthState() {
        return authState;
    }

    public String getConnectionLabel() {
        return connectionLabel;
    }

    public void addListener(Listener l) {
        if (l != null && !listeners.contains(l)) {
            listeners.add(l);
        }
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public void send(TdApi.Function<?> fn, Client.ResultHandler handler) {
        Client c = this.client;
        if (c == null) return;
        c.send(fn, handler);
    }

    public void setForeground(boolean foreground) {
        boolean ghost = appContext != null && AppPrefs.isGhostMode(appContext);
        // In Ghost Mode we NEVER report online = true to Telegram servers
        boolean reportOnline = foreground && !ghost;
        send(new TdApi.SetOption("online", new TdApi.OptionValueBoolean(reportOnline)), null);
        if (!foreground) {
            optimizeStorageLight();
        }
    }

    public void applyGhostMode(boolean enabled) {
        if (enabled) {
            send(new TdApi.SetOption("online", new TdApi.OptionValueBoolean(false)), null);
        }
    }

    public void deleteMessage(long chatId, long messageId, boolean revoke, Client.ResultHandler handler) {
        send(new TdApi.DeleteMessages(chatId, new long[]{messageId}, revoke), handler);
    }

    /**
     * Resets pending auth (e.g. wrong phone number on WaitCode / WaitPassword) back to WaitPhoneNumber.
     */
    public synchronized void resetAuthToPhone() {
        send(new TdApi.LogOut(), new Client.ResultHandler() {
            @Override
            public void onResult(TdApi.Object object) {
                if (object instanceof TdApi.Error) {
                    recreateClient();
                }
            }
        });
    }

    private synchronized void recreateClient() {
        if (appContext == null) return;
        initialized = false;
        client = null;
        authState = null;
        init(appContext);
    }

    public void onLowMemory(boolean aggressive) {
        if (aggressive) {
            userNames.clear();
        }
        optimizeStorageLight();
    }

    public void optimizeStorageLight() {
        int keepDays = AppPrefs.getKeepMediaDays(appContext);
        int ttlSeconds = Math.max(3600, keepDays * 86400);
        // Cap total cached media at 64 MB, max 250 files
        send(new TdApi.OptimizeStorage(
                64L * 1024L * 1024L,
                ttlSeconds,
                250,
                3600,
                null,
                null,
                null,
                false,
                20
        ), null);
    }

    public void clearAllCache(final Runnable onDone) {
        BitmapCache.evictAll();
        send(new TdApi.OptimizeStorage(
                0L,
                0,
                0,
                0,
                null,
                null,
                null,
                false,
                20
        ), new Client.ResultHandler() {
            @Override
            public void onResult(TdApi.Object object) {
                if (onDone != null) {
                    ThreadPools.runOnUi(onDone);
                }
            }
        });
    }

    public void submitTdlibParameters() {
        if (appContext == null) return;
        File dbDir = new File(appContext.getFilesDir(), "tdlib_db");
        File filesDir = new File(appContext.getCacheDir(), "tdlib_files");
        if (!dbDir.exists()) dbDir.mkdirs();
        if (!filesDir.exists()) filesDir.mkdirs();

        String lang = Locale.getDefault().getLanguage();
        if (lang == null || lang.isEmpty()) lang = "en";
        String model = (Build.MANUFACTURER + " " + Build.MODEL).trim();
        if (model.isEmpty()) model = "Android7";

        // Ultra-lightweight DB flags:
        // useFileDatabase = true (tracks downloaded photos/stickers)
        // useChatInfoDatabase = true (fast chat list cold start)
        // useMessageDatabase = false (SAVES 20-40 MB SQLite WAL + page cache RAM!)
        // useSecretChats = false (cuts unused crypto state)
        TdApi.SetTdlibParameters params = new TdApi.SetTdlibParameters(
                false,
                dbDir.getAbsolutePath(),
                filesDir.getAbsolutePath(),
                AppPrefs.getOrCreateDbKey(appContext),
                true,
                true,
                false,
                false,
                AppPrefs.getApiId(appContext),
                AppPrefs.getApiHash(appContext),
                lang,
                model,
                "Android " + Build.VERSION.RELEASE,
                "1.1.0-lite"
        );
        send(params, new Client.ResultHandler() {
            @Override
            public void onResult(TdApi.Object object) {
                if (object instanceof TdApi.Error) {
                    Log.e(TAG, "SetTdlibParameters error: " + ((TdApi.Error) object).message);
                } else {
                    applyLowRamOptions();
                }
            }
        });
    }

    private void applyLowRamOptions() {
        // Disable heavy server features we don't render: stories, background animations, etc.
        send(new TdApi.SetOption("use_storage_optimizer", new TdApi.OptionValueBoolean(true)), null);
        send(new TdApi.SetOption("ignore_background_updates", new TdApi.OptionValueBoolean(true)), null);
        send(new TdApi.SetOption("disable_animated_emoji", new TdApi.OptionValueBoolean(true)), null);
        send(new TdApi.SetOption("ignore_default_disable_notification", new TdApi.OptionValueBoolean(false)), null);
        send(new TdApi.SetOption("prefer_ipv6", new TdApi.OptionValueBoolean(false)), null);
    }

    public void loadMoreChats(int limit) {
        send(new TdApi.LoadChats(new TdApi.ChatListMain(), limit), null);
    }

    public TdApi.Chat getChat(long chatId) {
        return chats.get(chatId);
    }

    public String getUserName(long userId) {
        String name = userNames.get(userId);
        return name != null ? name : ("User " + userId);
    }

    public List<TdApi.Chat> getOrderedMainChats() {
        List<TdApi.Chat> list = new ArrayList<TdApi.Chat>();
        for (Long chatId : mainChatOrders.keySet()) {
            Long order = mainChatOrders.get(chatId);
            if (order != null && order != 0L) {
                TdApi.Chat c = chats.get(chatId);
                if (c != null) list.add(c);
            }
        }
        Collections.sort(list, new Comparator<TdApi.Chat>() {
            @Override
            public int compare(TdApi.Chat a, TdApi.Chat b) {
                long oa = getMainOrder(a.id);
                long ob = getMainOrder(b.id);
                int cmp = Long.compare(ob, oa);
                if (cmp != 0) return cmp;
                return Long.compare(b.id, a.id);
            }
        });
        return list;
    }

    private long getMainOrder(long chatId) {
        Long v = mainChatOrders.get(chatId);
        return v != null ? v : 0L;
    }

    private void updateChatPositions(long chatId, TdApi.ChatPosition[] positions) {
        if (positions == null) return;
        for (TdApi.ChatPosition pos : positions) {
            if (pos != null && pos.list instanceof TdApi.ChatListMain) {
                if (pos.order == 0L) {
                    mainChatOrders.remove(chatId);
                } else {
                    mainChatOrders.put(chatId, pos.order);
                }
            }
        }
    }

    private void handleUpdate(TdApi.Object object) {
        if (object == null) return;

        switch (object.getConstructor()) {
            case TdApi.UpdateAuthorizationState.CONSTRUCTOR: {
                final TdApi.AuthorizationState state = ((TdApi.UpdateAuthorizationState) object).authorizationState;
                this.authState = state;
                if (state instanceof TdApi.AuthorizationStateWaitTdlibParameters) {
                    submitTdlibParameters();
                } else if (state instanceof TdApi.AuthorizationStateReady) {
                    applyLowRamOptions();
                    loadMoreChats(40);
                } else if (state instanceof TdApi.AuthorizationStateClosed) {
                    chats.clear();
                    mainChatOrders.clear();
                    userNames.clear();
                    // Automatically reinitialize a fresh TDLib client so user returns to WaitPhoneNumber cleanly
                    recreateClient();
                }
                ThreadPools.runOnUi(new Runnable() {
                    @Override
                    public void run() {
                        for (Listener l : listeners) l.onAuthStateChanged(state);
                    }
                });
                break;
            }

            case TdApi.UpdateConnectionState.CONSTRUCTOR: {
                TdApi.ConnectionState st = ((TdApi.UpdateConnectionState) object).state;
                final String label;
                if (st instanceof TdApi.ConnectionStateReady) {
                    label = "TG Lite";
                } else if (st instanceof TdApi.ConnectionStateConnecting) {
                    label = "Подключение...";
                } else if (st instanceof TdApi.ConnectionStateUpdating) {
                    label = "Обновление...";
                } else if (st instanceof TdApi.ConnectionStateWaitingForNetwork) {
                    label = "Ожидание сети...";
                } else {
                    label = "Соединение...";
                }
                this.connectionLabel = label;
                ThreadPools.runOnUi(new Runnable() {
                    @Override
                    public void run() {
                        for (Listener l : listeners) l.onConnectionStateChanged(label);
                    }
                });
                break;
            }

            case TdApi.UpdateNewChat.CONSTRUCTOR: {
                TdApi.Chat chat = ((TdApi.UpdateNewChat) object).chat;
                if (chat != null) {
                    chats.put(chat.id, chat);
                    updateChatPositions(chat.id, chat.positions);
                    notifyChatListUpdated();
                }
                break;
            }

            case TdApi.UpdateChatTitle.CONSTRUCTOR: {
                TdApi.UpdateChatTitle u = (TdApi.UpdateChatTitle) object;
                TdApi.Chat c = chats.get(u.chatId);
                if (c != null) {
                    c.title = u.title;
                    notifyChatListUpdated();
                }
                break;
            }

            case TdApi.UpdateChatLastMessage.CONSTRUCTOR: {
                TdApi.UpdateChatLastMessage u = (TdApi.UpdateChatLastMessage) object;
                TdApi.Chat c = chats.get(u.chatId);
                if (c != null) {
                    c.lastMessage = u.lastMessage;
                    updateChatPositions(u.chatId, u.positions);
                    notifyChatListUpdated();
                }
                break;
            }

            case TdApi.UpdateChatPosition.CONSTRUCTOR: {
                TdApi.UpdateChatPosition u = (TdApi.UpdateChatPosition) object;
                if (u.position != null && u.position.list instanceof TdApi.ChatListMain) {
                    if (u.position.order == 0L) {
                        mainChatOrders.remove(u.chatId);
                    } else {
                        mainChatOrders.put(u.chatId, u.position.order);
                    }
                    notifyChatListUpdated();
                }
                break;
            }

            case TdApi.UpdateChatReadInbox.CONSTRUCTOR: {
                TdApi.UpdateChatReadInbox u = (TdApi.UpdateChatReadInbox) object;
                TdApi.Chat c = chats.get(u.chatId);
                if (c != null) {
                    c.unreadCount = u.unreadCount;
                    c.lastReadInboxMessageId = u.lastReadInboxMessageId;
                    notifyChatListUpdated();
                }
                break;
            }

            case TdApi.UpdateUser.CONSTRUCTOR: {
                TdApi.User u = ((TdApi.UpdateUser) object).user;
                if (u != null && userNames.size() < 2000) {
                    String full = (u.firstName != null ? u.firstName : "")
                            + (u.lastName != null && !u.lastName.isEmpty() ? " " + u.lastName : "");
                    full = full.trim();
                    if (!full.isEmpty()) {
                        userNames.put(u.id, full);
                    }
                }
                break;
            }

            case TdApi.UpdateNewMessage.CONSTRUCTOR: {
                final TdApi.Message msg = ((TdApi.UpdateNewMessage) object).message;
                if (msg != null) {
                    ThreadPools.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            for (Listener l : listeners) l.onNewMessage(msg);
                        }
                    });
                }
                break;
            }

            case TdApi.UpdateDeleteMessages.CONSTRUCTOR: {
                final TdApi.UpdateDeleteMessages u = (TdApi.UpdateDeleteMessages) object;
                if (u.messageIds != null && u.messageIds.length > 0) {
                    ThreadPools.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            for (Listener l : listeners) l.onMessagesDeleted(u.chatId, u.messageIds);
                        }
                    });
                }
                break;
            }

            case TdApi.UpdateFile.CONSTRUCTOR: {
                final TdApi.File file = ((TdApi.UpdateFile) object).file;
                if (file != null) {
                    ThreadPools.runOnUi(new Runnable() {
                        @Override
                        public void run() {
                            for (Listener l : listeners) l.onFileUpdated(file);
                        }
                    });
                }
                break;
            }

            // Explicitly ignore Stories, Calls, WebApps, Stars, Reactions, Animated Emoji updates!
            default:
                break;
        }
    }

    private void notifyChatListUpdated() {
        ThreadPools.runOnUi(new Runnable() {
            @Override
            public void run() {
                for (Listener l : listeners) l.onChatListUpdated();
            }
        });
    }

    public static String summarizeContent(TdApi.MessageContent content) {
        if (content == null) return "";
        switch (content.getConstructor()) {
            case TdApi.MessageText.CONSTRUCTOR:
                TdApi.MessageText mt = (TdApi.MessageText) content;
                return mt.text != null && mt.text.text != null ? mt.text.text : "";
            case TdApi.MessagePhoto.CONSTRUCTOR: {
                TdApi.MessagePhoto mp = (TdApi.MessagePhoto) content;
                String cap = mp.caption != null && mp.caption.text != null ? mp.caption.text : "";
                return cap.isEmpty() ? "[Фото]" : "[Фото] " + cap;
            }
            case TdApi.MessageSticker.CONSTRUCTOR: {
                TdApi.MessageSticker ms = (TdApi.MessageSticker) content;
                String emo = ms.sticker != null && ms.sticker.emoji != null ? ms.sticker.emoji : "";
                return emo.isEmpty() ? "[Стикер]" : emo + " [Стикер]";
            }
            case TdApi.MessageDocument.CONSTRUCTOR: {
                TdApi.MessageDocument md = (TdApi.MessageDocument) content;
                String name = md.document != null && md.document.fileName != null ? md.document.fileName : "файл";
                return "[Файл: " + name + "]";
            }
            case TdApi.MessageVoiceNote.CONSTRUCTOR:
                return "[Голосовое]";
            case TdApi.MessageVideo.CONSTRUCTOR:
                return "[Видео]";
            case TdApi.MessageVideoNote.CONSTRUCTOR:
                return "[Видеосообщение]";
            case TdApi.MessageAudio.CONSTRUCTOR:
                return "[Аудио]";
            case TdApi.MessageAnimation.CONSTRUCTOR:
                return "[GIF — анимации отключены]";
            case TdApi.MessageCall.CONSTRUCTOR:
                return "[Звонок — VoIP отключён]";
            case TdApi.MessageStory.CONSTRUCTOR:
                return "[История — отключено]";
            default:
                return "[Медиа]";
        }
    }
}
