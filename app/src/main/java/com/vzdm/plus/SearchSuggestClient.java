package com.vzdm.plus;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.json.JSONArray;

/**
 * Lightweight, cancellable live search autocomplete client for VZDM+ Browser.
 * Uses the unified DoH-enabled OkHttp DNS resolver, supports all 8 search engines,
 * and gracefully cancels superseded requests as the user types.
 */
public final class SearchSuggestClient {
    private static volatile OkHttpClient sharedClient;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicInteger seq = new AtomicInteger(0);
    private volatile Call inFlightCall;

    private static OkHttpClient client() {
        OkHttpClient c = sharedClient;
        if (c == null) {
            synchronized (SearchSuggestClient.class) {
                c = sharedClient;
                if (c == null) {
                    c = new OkHttpClient.Builder()
                            .dns(HttpCore.sharedDns())
                            .connectTimeout(2500, TimeUnit.MILLISECONDS)
                            .readTimeout(2500, TimeUnit.MILLISECONDS)
                            .callTimeout(3200, TimeUnit.MILLISECONDS)
                            .retryOnConnectionFailure(false)
                            .build();
                    sharedClient = c;
                }
            }
        }
        return c;
    }

    public void cancel() {
        seq.incrementAndGet();
        Call c = inFlightCall;
        inFlightCall = null;
        if (c != null) {
            try {
                c.cancel();
            } catch (Exception ignored) {
            }
        }
    }

    public void fetch(Context ctx, String engineName, String query, int maxItems, Consumer<List<String>> callback) {
        if (ctx == null || callback == null) return;
        final String trimmed = query != null ? query.trim() : "";
        if (trimmed.isEmpty() || trimmed.length() > 140 || looksLikeExplicitUrl(trimmed)) {
            cancel();
            main.post(() -> callback.accept(Collections.emptyList()));
            return;
        }

        final int reqToken = seq.incrementAndGet();
        Call prev = inFlightCall;
        if (prev != null) {
            try {
                prev.cancel();
            } catch (Exception ignored) {
            }
        }

        HttpCore.syncDohSettings(ctx);
        final String url = buildSuggestUrl(engineName, trimmed);
        final int limit = Math.max(1, Math.min(12, maxItems));

        Request req = new Request.Builder()
                .url(url)
                .header("User-Agent", BrowserEngine.MOBILE_COMPAT_UA)
                .header("Accept", "application/json, text/plain, */*")
                .header("Accept-Language", "id-ID,id;q=0.9,en-US;q=0.8,en;q=0.7")
                .get()
                .build();

        Call call = client().newCall(req);
        inFlightCall = call;

        new Thread(() -> {
            List<String> parsed = Collections.emptyList();
            try (Response resp = call.execute()) {
                if (reqToken != seq.get()) return;
                if (resp.isSuccessful()) {
                    ResponseBody body = resp.body();
                    String txt = body != null ? body.string() : "";
                    parsed = parseOpenSearchJson(txt, trimmed, limit);
                }
            } catch (Exception ignored) {
            } finally {
                if (inFlightCall == call) {
                    inFlightCall = null;
                }
            }
            if (reqToken != seq.get()) return;
            final List<String> result = parsed;
            main.post(() -> {
                if (reqToken == seq.get()) {
                    callback.accept(result);
                }
            });
        }, "vzdm-suggest").start();
    }

    private static boolean looksLikeExplicitUrl(String q) {
        String low = q.toLowerCase(Locale.US);
        return low.startsWith("http://") || low.startsWith("https://")
                || low.startsWith("about:") || low.startsWith("moz-extension:")
                || low.startsWith("file://") || low.startsWith("javascript:")
                || low.startsWith("data:");
    }

    private static String buildSuggestUrl(String engineName, String query) {
        String enc;
        try {
            enc = URLEncoder.encode(query, "UTF-8");
        } catch (Exception e) {
            enc = query;
        }
        String eng = engineName != null ? engineName : "Google";
        switch (eng) {
            case "DuckDuckGo":
                return "https://duckduckgo.com/ac/?q=" + enc + "&type=list";
            case "Bing":
                return "https://api.bing.com/osjson.aspx?query=" + enc;
            case "Brave":
                return "https://search.brave.com/api/suggest?q=" + enc;
            case "Yandex":
                return "https://suggest.yandex.com/suggest-ff.cgi?part=" + enc;
            case "Yahoo":
                return "https://search.yahoo.com/sugg/ff?command=" + enc + "&output=fxjson";
            case "Ecosia":
                return "https://ac.ecosia.org/autocomplete?q=" + enc + "&type=list";
            case "Startpage":
                return "https://www.startpage.com/osuggestions?q=" + enc;
            default:
                return "https://suggestqueries.google.com/complete/search?client=firefox&hl=id&q=" + enc;
        }
    }

    private static List<String> parseOpenSearchJson(String raw, String query, int limit) {
        if (raw == null) return Collections.emptyList();
        String s = raw.trim();
        if (s.isEmpty() || !s.startsWith("[")) return Collections.emptyList();
        try {
            JSONArray root = new JSONArray(s);
            if (root.length() < 2) return Collections.emptyList();
            JSONArray arr = root.optJSONArray(1);
            if (arr == null || arr.length() == 0) return Collections.emptyList();

            Set<String> seen = new LinkedHashSet<>();
            String qLow = query.toLowerCase(Locale.US);
            List<String> out = new ArrayList<>();
            for (int i = 0; i < arr.length() && out.size() < limit; i++) {
                String item = arr.optString(i, "").trim();
                if (item.isEmpty()) continue;
                String low = item.toLowerCase(Locale.US);
                if (low.equals(qLow) || !seen.add(low)) continue;
                out.add(item);
            }
            return out;
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }
}
