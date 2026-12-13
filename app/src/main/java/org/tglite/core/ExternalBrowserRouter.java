package org.tglite.core;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.Spannable;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.URLSpan;
import android.text.util.Linkify;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Hardened replacement for Telegram's embedded WebView / Mini Apps / InstantView.
 * - Zero android.webkit.* imports anywhere in the app.
 * - Strict URI scheme whitelist: ONLY http:// and https:// are allowed.
 *   Blocks intent://, file://, content://, javascript:, tel:, market:// injection attacks!
 */
public final class ExternalBrowserRouter {

    private ExternalBrowserRouter() {}

    public static void openUrl(Context ctx, String rawUrl) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return;
        String url = rawUrl.trim();
        if (!url.contains("://")) {
            url = "https://" + url;
        }
        Uri uri;
        try {
            uri = Uri.parse(url);
        } catch (Throwable t) {
            return;
        }
        String scheme = uri.getScheme();
        if (scheme == null) return;
        String lower = scheme.toLowerCase(Locale.US);
        if (!"https".equals(lower) && !"http".equals(lower)) {
            Toast.makeText(ctx, "Заблокирована небезопасная ссылка: " + lower, Toast.LENGTH_SHORT).show();
            return;
        }
        String host = uri.getHost();
        if (host == null || host.trim().isEmpty()) return;

        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(ctx, "Нет системного браузера", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(ctx, "Ошибка открытия ссылки", Toast.LENGTH_SHORT).show();
        }
    }

    public static void linkifyToExternalBrowser(final TextView tv) {
        CharSequence text = tv.getText();
        if (text == null || text.length() == 0) return;
        Linkify.addLinks(tv, Linkify.WEB_URLS);
        CharSequence linked = tv.getText();
        if (!(linked instanceof Spannable)) return;

        Spannable span = (Spannable) linked;
        URLSpan[] urls = span.getSpans(0, span.length(), URLSpan.class);
        if (urls == null || urls.length == 0) return;

        for (final URLSpan oldSpan : urls) {
            int start = span.getSpanStart(oldSpan);
            int end = span.getSpanEnd(oldSpan);
            int flags = span.getSpanFlags(oldSpan);
            final String targetUrl = oldSpan.getURL();
            span.removeSpan(oldSpan);
            span.setSpan(new ClickableSpan() {
                @Override
                public void onClick(View widget) {
                    openUrl(widget.getContext(), targetUrl);
                }
            }, start, end, flags != 0 ? flags : Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        tv.setMovementMethod(LinkMovementMethod.getInstance());
    }
}
