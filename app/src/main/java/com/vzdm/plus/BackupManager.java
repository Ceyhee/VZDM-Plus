package com.vzdm.plus;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Complete Backup, Restore & Default-Preset Exporter for VZDM+.
 * Exports EVERY VZDM+ customization & setting explicitly (including untouched defaults),
 * plus a clean human-readable grouped profile, optional custom wallpaper (<= 4 MB),
 * homepage shortcuts & 2x2 folders, bookmarks, popup whitelist, history, and download metadata.
 */
public final class BackupManager {
    public static final int FORMAT_VERSION = 2;
    private static final long MAX_WALLPAPER_EMBED_BYTES = 4L * 1024L * 1024L;

    private BackupManager() {
    }

    public static final class ExportOptions {
        public boolean settings = true;
        public boolean home = true;
        public boolean bookmarks = true;
        public boolean history = true;
        public boolean downloads = true;
        public boolean includeWallpaper = true;
        public boolean defaultPresetMode = false;
    }

    public static final class ParsedBackup {
        public String appVersion = "";
        public int formatVersion = 1;
        public long createdAt = 0L;
        public boolean isDefaultPreset = false;
        public JSONObject settingsObj;
        public JSONObject browserObj;
        public JSONObject downloadsObj;
        public String wallpaperBase64;

        public int settingsCount = 0;
        public int homeNodeCount = 0;
        public int bookmarkCount = 0;
        public int whitelistCount = 0;
        public int historyCount = 0;
        public int downloadCount = 0;
        public boolean hasWallpaper = false;

        public boolean hasAnyData() {
            return settingsCount > 0 || homeNodeCount > 0 || bookmarkCount > 0
                    || whitelistCount > 0 || historyCount > 0 || downloadCount > 0;
        }
    }

    public static String suggestedFileName() {
        return suggestedFileName(false);
    }

    public static String suggestedFileName(boolean presetOnly) {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(new Date());
        return presetOnly
                ? ("VZDM-Plus-Preset-Default-" + stamp + ".json")
                : ("VZDM-Plus-Backup-" + stamp + ".json");
    }

    private static void putS(JSONObject dst, String key, String val) throws JSONException {
        JSONObject e = new JSONObject();
        e.put("t", "s");
        e.put("v", val != null ? val : "");
        dst.put(key, e);
    }

    private static void putB(JSONObject dst, String key, boolean val) throws JSONException {
        JSONObject e = new JSONObject();
        e.put("t", "b");
        e.put("v", val);
        dst.put(key, e);
    }

    private static void putI(JSONObject dst, String key, int val) throws JSONException {
        JSONObject e = new JSONObject();
        e.put("t", "i");
        e.put("v", val);
        dst.put(key, e);
    }

    private static void putF(JSONObject dst, String key, float val) throws JSONException {
        JSONObject e = new JSONObject();
        e.put("t", "f");
        e.put("v", (double) val);
        dst.put(key, e);
    }

    /**
     * Captures ALL VZDM+ preferences explicitly (both customized and current default values)
     * so restoring or adopting this file as VZDM+ defaults reproduces the exact experience 1:1.
     */
    private static JSONObject exportCompleteSettings(Context ctx) throws JSONException {
        JSONObject s = new JSONObject();

        // 1. Appearance, Theme, Colors & Scales
        putS(s, "uiTheme", Settings.themeName(ctx));
        putS(s, "accent", Settings.accentName(ctx));
        putS(s, "uiCustomAccentHex", Settings.customAccentHex(ctx));
        putS(s, "uiToolbarBgHex", Settings.toolbarBgHex(ctx));
        putS(s, "uiToolbarPillHex", Settings.toolbarPillHex(ctx));
        putS(s, "uiToolbarIconHex", Settings.toolbarIconHex(ctx));
        putS(s, "uiToolbarBorderHex", Settings.toolbarBorderHex(ctx));
        putS(s, "uiCustomBgHex", Settings.customBgHex(ctx));
        putS(s, "uiCustomCardHex", Settings.customCardHex(ctx));
        putS(s, "uiCardStyle", Settings.cardStyle(ctx));
        putS(s, "uiRadiusStyle", Settings.radiusStyle(ctx));
        putS(s, "uiDensity", Settings.densityStyle(ctx));
        putS(s, "uiTextScale", Settings.textScaleName(ctx));
        putS(s, "uiGlobalScale", Settings.uiScaleName(ctx));
        putS(s, "uiProgressStyle", Settings.progressStyle(ctx));
        putS(s, "uiProgressHeight", Settings.progressHeightName(ctx));
        putB(s, "uiShowExtBadge", Settings.showExtBadge(ctx));
        putB(s, "uiShowModeTag", Settings.showModeTag(ctx));
        putB(s, "uiShowHeaderSpeed", Settings.showHeaderSpeed(ctx));
        putS(s, "uiSortMode", Settings.sortMode(ctx));
        putS(s, "uiStatusFilter", Settings.statusFilter(ctx));
        putS(s, "uiFormatFilter", Settings.formatFilter(ctx));

        // 2. Browser Layout, Address Bar, Docks & Control Center Menu
        putS(s, "brUiAddrPos", Settings.browserAddressBarPos(ctx));
        putS(s, "brUiAddrStyle", Settings.browserAddressBarStyle(ctx));
        putS(s, "brUiAddrSize", Settings.browserAddrBarSize(ctx));
        putS(s, "brUiAddrQuick", Settings.browserAddrQuickBtnsMode(ctx));
        putB(s, "brUiAddrEng", Settings.browserAddrShowEngine(ctx));
        putB(s, "brUiAddrShield", Settings.browserAddrShowShield(ctx));
        putB(s, "brUiAddrReload", Settings.browserAddrShowReload(ctx));
        putB(s, "brUiTabStrip", Settings.browserShowTabStrip(ctx));
        putB(s, "brUiProgBar", Settings.browserShowProgressBar(ctx));
        putB(s, "brUiDock1Enabled", Settings.browserDock1Enabled(ctx));
        putS(s, "brUiDockSize", Settings.browserDockSize(ctx));
        putS(s, "brUiDock1", Settings.browserDock1ToolsRaw(ctx));
        putS(s, "brUiDock2Mode", Settings.browserDock2Mode(ctx));
        putS(s, "brUiDock2Size", Settings.browserDock2Size(ctx));
        putS(s, "brUiDock2", Settings.browserDock2ToolsRaw(ctx));
        putS(s, "brUiMenuTools", Settings.browserMenuToolsRaw(ctx));
        putS(s, "brUiMenuIconSize", Settings.browserMenuIconSize(ctx));
        putI(s, "brUiMenuCols", Settings.browserMenuColumns(ctx));
        putB(s, "brUiMenuUblockCard", Settings.browserMenuShowUblockCard(ctx));

        // 3. Homepage, Logo, Title, Shortcuts Grid & Wallpaper Mode
        putB(s, "hmShowLogo", Settings.homeShowLogo(ctx));
        putS(s, "hmTitle", Settings.homeCustomTitle(ctx));
        putB(s, "hmStatusPill", Settings.homeShowStatusPill(ctx));
        putB(s, "hmSearchBar", Settings.homeShowSearchBar(ctx));
        putS(s, "hmSearchStyle", Settings.homeSearchBarStyle(ctx));
        putB(s, "hmShortcuts", Settings.homeShowShortcuts(ctx));
        putB(s, "hmShortcutsTitle", Settings.homeShowShortcutsTitle(ctx));
        putI(s, "hmCols", Settings.homeShortcutColumns(ctx));
        putS(s, "hmIconSize", Settings.homeShortcutIconSize(ctx));
        putS(s, "hmIconShape", Settings.homeShortcutIconShape(ctx));
        putB(s, "hmLabels", Settings.homeShowShortcutLabels(ctx));
        putB(s, "hmQuickAct", Settings.homeShowQuickActions(ctx));
        putB(s, "hmBookmarks", Settings.homeShowBookmarks(ctx));
        putB(s, "hmHistory", Settings.homeShowHistory(ctx));
        putS(s, "hmWpMode", Settings.homeWallpaperMode(ctx));
        putI(s, "hmWpDim", Settings.homeWallpaperDim(ctx));

        // 4. Browser General, Search, External Apps, Tabs, Privacy, uBlock & DoH
        putS(s, "brSearchEngine", Settings.browserSearchEngine(ctx));
        putB(s, "brSearchSuggest", Settings.browserSearchSuggestions(ctx));
        putB(s, "brSearchSuggestPriv", Settings.browserSearchSuggestionsPrivate(ctx));
        putB(s, "brSearchSuggestLocal", Settings.browserSearchSuggestLocal(ctx));
        putI(s, "brSearchSuggestMax", Settings.browserSearchSuggestMax(ctx));
        putS(s, "brExternalAppMode", Settings.browserExternalAppMode(ctx));
        putS(s, "brHomeUrl", Settings.browserHomeUrl(ctx));
        putB(s, "brDesktopDefault", Settings.browserDesktopDefault(ctx));
        putB(s, "brJavascript", Settings.browserJavascript(ctx));
        putB(s, "brForceZoom", Settings.browserForceZoom(ctx));
        putS(s, "brWebTheme", Settings.browserWebTheme(ctx));
        putS(s, "brWebFontScale", Settings.browserWebFontScale(ctx));
        putB(s, "brInterceptDownloads", Settings.browserInterceptDownloads(ctx));
        putB(s, "brMediaSniffer", Settings.browserMediaSniffer(ctx));
        putB(s, "brMediaFloatBtn", Settings.browserMediaFloatButton(ctx));
        putB(s, "brMediaFloatRight", Settings.browserMediaFloatRight(ctx));
        putF(s, "brMediaFloatPosY", Settings.browserMediaFloatPosY(ctx));
        putS(s, "brMediaPreview", Settings.browserMediaPreviewMode(ctx));
        putB(s, "brAutoPlay", Settings.browserAutoPlayMedia(ctx));
        putB(s, "brSaveHistory", Settings.browserSaveHistory(ctx));
        putS(s, "brTabBackAction", Settings.browserTabBackAction(ctx));
        putB(s, "brKeepLastTab", Settings.browserKeepLastTab(ctx));
        putS(s, "brNewTabPos", Settings.browserNewTabPos(ctx));
        putB(s, "brSwitchToNewTab", Settings.browserSwitchToNewTab(ctx));
        putS(s, "brCloseTabReturn", Settings.browserCloseTabReturn(ctx));
        putB(s, "brUblock", Settings.browserUblockEnabled(ctx));
        putB(s, "brBlockPopups", Settings.browserBlockPopups(ctx));
        putB(s, "brBlockAdRedirects", Settings.browserBlockAdRedirects(ctx));
        putS(s, "brEtpMode", Settings.browserEtpMode(ctx));
        putS(s, "brHttpsOnly", Settings.browserHttpsOnly(ctx));
        putB(s, "brDnt", Settings.browserDnt(ctx));
        putS(s, "brCookieMode", Settings.browserCookieMode(ctx));
        putS(s, "brDohMode", Settings.browserDohMode(ctx));
        putS(s, "brDohProvider", Settings.browserDohProvider(ctx));
        putS(s, "brDohCustomUrl", Settings.browserDohCustomUrl(ctx));
        putB(s, "brDohAutoSelect", Settings.browserDohAutoSelect(ctx));
        putS(s, "brDohExcluded", Settings.browserDohExcludedDomains(ctx));
        putI(s, "brLastClearMask", Settings.browserLastClearMask(ctx));
        putB(s, "brClearOnExit", Settings.browserClearOnExit(ctx));
        putI(s, "brClearOnExitMask", Settings.browserClearOnExitMask(ctx));

        // 5. VZDM Player & Live Video Filters
        putS(s, "plInterceptMode", Settings.playerInterceptMode(ctx));
        putS(s, "plDefaultSpeed", Settings.playerDefaultSpeed(ctx));
        putS(s, "plAspect", Settings.playerAspectMode(ctx));
        putI(s, "plSeekStep", Settings.playerSeekStepSec(ctx));
        putS(s, "plOrient", Settings.playerOrientation(ctx));
        putB(s, "plGestBV", Settings.playerGesturesBrightVol(ctx));
        putB(s, "plGestSeek", Settings.playerGestureSeek(ctx));
        putB(s, "plRememberPos", Settings.playerRememberPosition(ctx));
        putB(s, "plLoop", Settings.playerLoop(ctx));
        putB(s, "plKeepOn", Settings.playerKeepScreenOn(ctx));
        putB(s, "plAutoPip", Settings.playerAutoPip(ctx));
        putB(s, "plSuggestFs", Settings.playerSuggestOnFullscreen(ctx));
        putS(s, "plFilterPreset", Settings.playerFilterPreset(ctx));
        putI(s, "plFilterBright", Settings.playerFilterBrightness(ctx));
        putI(s, "plFilterContrast", Settings.playerFilterContrast(ctx));
        putI(s, "plFilterSat", Settings.playerFilterSaturation(ctx));
        putI(s, "plFilterWarm", Settings.playerFilterWarmth(ctx));
        putI(s, "plFilterBlue", Settings.playerFilterBlueLight(ctx));
        putI(s, "plAudioBoost", Settings.playerAudioBoostPct(ctx));

        // 6. Downloader, Engine, Network & Notifications
        putS(s, "subfolder", Settings.subfolder(ctx));
        putI(s, "threads", Settings.defaultThreads(ctx));
        putI(s, "maxConcurrent", Settings.maxConcurrent(ctx));
        putI(s, "chunkSizeMb", Settings.chunkSizeMb(ctx));
        putI(s, "speedLimitKbps", Settings.speedLimitKbps(ctx));
        putI(s, "retryCount", Settings.retryCount(ctx));
        putI(s, "timeoutSeconds", Settings.timeoutSeconds(ctx));
        putB(s, "wifiOnly", Settings.wifiOnly(ctx));
        putB(s, "smartWorkStealing", Settings.workStealing(ctx));
        putB(s, "smartAdaptiveConcurrency", Settings.adaptiveConcurrency(ctx));
        putB(s, "smartAutoResumeNet", Settings.autoResumeNetwork(ctx));
        putB(s, "netIgnoreSsl", Settings.ignoreSslErrors(ctx));
        putB(s, "smartHttp11MultiTcp", Settings.http11MultiTcp(ctx));
        putB(s, "smartAutoReferer", Settings.autoReferer(ctx));
        putB(s, "smartAutoCategorize", Settings.autoCategorize(ctx));
        putB(s, "smartAutoSha256", Settings.autoSha256(ctx));
        putB(s, "autoClipboard", Settings.autoProbeClipboard(ctx));
        putB(s, "confirmDownload", Settings.confirmBeforeDownload(ctx));
        putB(s, "confirmDelete", Settings.confirmBeforeDelete(ctx));
        putB(s, "confirmExit", Settings.confirmBeforeExit(ctx));
        putS(s, "customUa", Settings.customUserAgent(ctx));
        putB(s, "notifyComplete", Settings.notifyComplete(ctx));
        putB(s, "notifySound", Settings.notifySound(ctx));
        putB(s, "notifyVibrate", Settings.notifyVibrate(ctx));
        putB(s, "openAfterComplete", Settings.openAfterComplete(ctx));

        // Merge any additional custom/future SharedPreferences keys not listed above
        SharedPreferences sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE);
        Map<String, ?> all = sp.getAll();
        for (Map.Entry<String, ?> e : all.entrySet()) {
            String k = e.getKey();
            Object v = e.getValue();
            if (k == null || v == null || "hmWpPath".equals(k) || s.has(k)) continue;
            JSONObject entry = new JSONObject();
            if (v instanceof Boolean) {
                entry.put("t", "b");
                entry.put("v", v);
            } else if (v instanceof Integer) {
                entry.put("t", "i");
                entry.put("v", v);
            } else if (v instanceof Long) {
                entry.put("t", "l");
                entry.put("v", v);
            } else if (v instanceof Float) {
                entry.put("t", "f");
                entry.put("v", ((Float) v).doubleValue());
            } else if (v instanceof String) {
                entry.put("t", "s");
                entry.put("v", v);
            } else {
                continue;
            }
            s.put(k, entry);
        }
        return s;
    }

    private static JSONObject buildReadableProfile(Context ctx) throws JSONException {
        JSONObject p = new JSONObject();

        JSONObject app = new JSONObject();
        app.put("theme", Settings.themeName(ctx));
        app.put("accent", Settings.accentName(ctx));
        app.put("customAccentHex", Settings.customAccentHex(ctx));
        app.put("customBgHex", Settings.customBgHex(ctx));
        app.put("customCardHex", Settings.customCardHex(ctx));
        app.put("toolbarBgHex", Settings.toolbarBgHex(ctx));
        app.put("toolbarPillHex", Settings.toolbarPillHex(ctx));
        app.put("toolbarIconHex", Settings.toolbarIconHex(ctx));
        app.put("toolbarBorderHex", Settings.toolbarBorderHex(ctx));
        app.put("cardStyle", Settings.cardStyle(ctx));
        app.put("radiusStyle", Settings.radiusStyle(ctx));
        app.put("density", Settings.densityStyle(ctx));
        app.put("textScale", Settings.textScaleName(ctx));
        app.put("uiScale", Settings.uiScaleName(ctx));
        p.put("appearance", app);

        JSONObject tb = new JSONObject();
        tb.put("addressBarPos", Settings.browserAddressBarPos(ctx));
        tb.put("addressBarStyle", Settings.browserAddressBarStyle(ctx));
        tb.put("addressBarSize", Settings.browserAddrBarSize(ctx));
        tb.put("addrQuickBtns", Settings.browserAddrQuickBtnsMode(ctx));
        tb.put("showTabStrip", Settings.browserShowTabStrip(ctx));
        tb.put("dock1Enabled", Settings.browserDock1Enabled(ctx));
        tb.put("dock1Size", Settings.browserDockSize(ctx));
        tb.put("dock1Tools", Settings.browserDock1ToolsRaw(ctx));
        tb.put("dock2Mode", Settings.browserDock2Mode(ctx));
        tb.put("dock2Tools", Settings.browserDock2ToolsRaw(ctx));
        tb.put("menuTools", Settings.browserMenuToolsRaw(ctx));
        tb.put("menuIconSize", Settings.browserMenuIconSize(ctx));
        tb.put("menuColumns", Settings.browserMenuColumns(ctx));
        tb.put("menuShowUblockCard", Settings.browserMenuShowUblockCard(ctx));
        p.put("toolbarAndMenu", tb);

        JSONObject hm = new JSONObject();
        hm.put("showLogo", Settings.homeShowLogo(ctx));
        hm.put("title", Settings.homeCustomTitle(ctx));
        hm.put("showStatusPill", Settings.homeShowStatusPill(ctx));
        hm.put("showSearchBar", Settings.homeShowSearchBar(ctx));
        hm.put("searchBarStyle", Settings.homeSearchBarStyle(ctx));
        hm.put("showShortcuts", Settings.homeShowShortcuts(ctx));
        hm.put("shortcutColumns", Settings.homeShortcutColumns(ctx));
        hm.put("shortcutIconSize", Settings.homeShortcutIconSize(ctx));
        hm.put("shortcutIconShape", Settings.homeShortcutIconShape(ctx));
        hm.put("showShortcutLabels", Settings.homeShowShortcutLabels(ctx));
        hm.put("wallpaperMode", Settings.homeWallpaperMode(ctx));
        hm.put("wallpaperDim", Settings.homeWallpaperDim(ctx));
        p.put("homepage", hm);

        JSONObject br = new JSONObject();
        br.put("searchEngine", Settings.browserSearchEngine(ctx));
        br.put("searchSuggestions", Settings.browserSearchSuggestions(ctx));
        br.put("externalAppMode", Settings.browserExternalAppMode(ctx));
        br.put("ublock", Settings.browserUblockEnabled(ctx));
        br.put("blockPopups", Settings.browserBlockPopups(ctx));
        br.put("dohMode", Settings.browserDohMode(ctx));
        br.put("dohProvider", Settings.browserDohProvider(ctx));
        p.put("browser", br);

        return p;
    }

    public static String createBackupJson(Context ctx, ExportOptions opts) throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "VZDM+");
        root.put("formatVersion", FORMAT_VERSION);
        root.put("appVersion", "5.1+");
        root.put("profileType", opts.defaultPresetMode ? "default_preset" : "full_backup");
        root.put("createdAt", System.currentTimeMillis());

        if (opts.settings) {
            root.put("settings", exportCompleteSettings(ctx));
            root.put("readableProfile", buildReadableProfile(ctx));

            // Optionally embed custom homepage wallpaper if present and <= 4 MB
            if (opts.includeWallpaper) {
                String wpPath = Settings.homeWallpaperPath(ctx);
                if (wpPath != null && !wpPath.isEmpty()) {
                    File wpFile = new File(wpPath);
                    if (wpFile.exists() && wpFile.isFile() && wpFile.length() > 0
                            && wpFile.length() <= MAX_WALLPAPER_EMBED_BYTES) {
                        byte[] bytes = readFileBytes(wpFile);
                        if (bytes != null && bytes.length > 0) {
                            root.put("wallpaperBase64", Base64.encodeToString(bytes, Base64.NO_WRAP));
                        }
                    }
                }
            }
        }

        if (opts.home || opts.bookmarks || opts.history) {
            JSONObject fullBr = BrowserStore.get(ctx).exportJson();
            JSONObject brOut = new JSONObject();
            if (opts.home && fullBr.has("homeNodes")) {
                brOut.put("homeNodes", fullBr.optJSONArray("homeNodes"));
            }
            if (opts.bookmarks) {
                if (fullBr.has("bookmarks")) brOut.put("bookmarks", fullBr.optJSONArray("bookmarks"));
                if (fullBr.has("whitelist")) brOut.put("whitelist", fullBr.optJSONArray("whitelist"));
            }
            if (opts.history && fullBr.has("history")) {
                brOut.put("history", fullBr.optJSONArray("history"));
            }
            root.put("browser", brOut);
        }

        if (opts.downloads) {
            root.put("downloads", DownloadStore.get(ctx).exportJson());
        }

        return root.toString(2);
    }

    public static ParsedBackup inspectBackup(String jsonText) throws Exception {
        if (jsonText == null || jsonText.trim().isEmpty()) {
            throw new IOException("Berkas cadangan kosong");
        }
        JSONObject root = new JSONObject(jsonText);
        String app = root.optString("app", "");
        if (!"VZDM+".equals(app)) {
            throw new IOException("Format berkas bukan cadangan VZDM+");
        }
        ParsedBackup pb = new ParsedBackup();
        pb.appVersion = root.optString("appVersion", "4.x+");
        pb.formatVersion = root.optInt("formatVersion", 1);
        pb.createdAt = root.optLong("createdAt", 0L);
        pb.isDefaultPreset = "default_preset".equals(root.optString("profileType", ""));

        pb.settingsObj = root.optJSONObject("settings");
        if (pb.settingsObj != null) {
            pb.settingsCount = pb.settingsObj.length();
        }
        String wp = root.optString("wallpaperBase64", "");
        if (!wp.isEmpty()) {
            pb.wallpaperBase64 = wp;
            pb.hasWallpaper = true;
        }

        pb.browserObj = root.optJSONObject("browser");
        if (pb.browserObj != null) {
            JSONArray hn = pb.browserObj.optJSONArray("homeNodes");
            pb.homeNodeCount = hn != null ? hn.length() : 0;
            JSONArray bm = pb.browserObj.optJSONArray("bookmarks");
            pb.bookmarkCount = bm != null ? bm.length() : 0;
            JSONArray wl = pb.browserObj.optJSONArray("whitelist");
            pb.whitelistCount = wl != null ? wl.length() : 0;
            JSONArray hi = pb.browserObj.optJSONArray("history");
            pb.historyCount = hi != null ? hi.length() : 0;
        }

        pb.downloadsObj = root.optJSONObject("downloads");
        if (pb.downloadsObj != null) {
            JSONArray items = pb.downloadsObj.optJSONArray("items");
            pb.downloadCount = items != null ? items.length() : 0;
        }
        return pb;
    }

    public static String applyBackup(
            Context ctx,
            ParsedBackup backup,
            boolean restoreSettings,
            boolean restoreHome,
            boolean restoreBookmarks,
            boolean restoreHistory,
            boolean restoreDownloads
    ) throws Exception {
        StringBuilder summary = new StringBuilder();

        if (restoreSettings && backup.settingsObj != null && backup.settingsObj.length() > 0) {
            SharedPreferences sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE);
            String existingWpPath = sp.getString("hmWpPath", "");
            SharedPreferences.Editor ed = sp.edit();
            ed.clear();
            Iterator<String> keys = backup.settingsObj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                JSONObject entry = backup.settingsObj.optJSONObject(k);
                if (entry == null) continue;
                String t = entry.optString("t", "");
                if ("b".equals(t)) {
                    ed.putBoolean(k, entry.optBoolean("v", false));
                } else if ("i".equals(t)) {
                    ed.putInt(k, entry.optInt("v", 0));
                } else if ("l".equals(t)) {
                    ed.putLong(k, entry.optLong("v", 0L));
                } else if ("f".equals(t)) {
                    ed.putFloat(k, (float) entry.optDouble("v", 0.0));
                } else if ("s".equals(t)) {
                    ed.putString(k, entry.optString("v", ""));
                }
            }
            // Keep migration markers set so defaults don't overwrite restored preferences
            ed.putBoolean("migrated_v35", true);
            ed.putBoolean("migrated_v36", true);
            ed.putBoolean("migrated_v41", true);
            ed.putBoolean("migrated_v49", true);

            if (backup.wallpaperBase64 != null && !backup.wallpaperBase64.isEmpty()) {
                try {
                    byte[] imgBytes = Base64.decode(backup.wallpaperBase64, Base64.DEFAULT);
                    if (imgBytes != null && imgBytes.length > 0) {
                        File wpFile = new File(ctx.getFilesDir(), "home_wallpaper.jpg");
                        try (FileOutputStream fos = new FileOutputStream(wpFile)) {
                            fos.write(imgBytes);
                        }
                        ed.putString("hmWpPath", wpFile.getAbsolutePath());
                    }
                } catch (Exception ignored) {
                }
            } else if (!existingWpPath.isEmpty() && new File(existingWpPath).exists()) {
                ed.putString("hmWpPath", existingWpPath);
            }
            ed.commit();
            HttpCore.ignoreSslErrors = Settings.ignoreSslErrors(ctx);
            appendPart(summary, "Setelan (" + backup.settingsCount + ")");
        }

        if (backup.browserObj != null && (restoreHome || restoreBookmarks || restoreHistory)) {
            BrowserStore.get(ctx).importJson(
                    backup.browserObj,
                    restoreHome,
                    restoreBookmarks,
                    restoreHistory,
                    restoreBookmarks
            );
            if (restoreHome) appendPart(summary, "Beranda");
            if (restoreBookmarks) appendPart(summary, "Bookmark");
            if (restoreHistory) appendPart(summary, "Riwayat");
        }

        if (restoreDownloads && backup.downloadsObj != null) {
            DownloadEngine.get(ctx).pauseAll();
            int n = DownloadStore.get(ctx).importJson(backup.downloadsObj);
            appendPart(summary, n + " unduhan");
        }

        if (BrowserEngine.get(ctx).isInitialized()) {
            BrowserEngine.get(ctx).applyRuntimeSettings();
        }
        return summary.length() > 0 ? ("Dipulihkan: " + summary) : "Tidak ada kategori dipilih";
    }

    public static void writeTextToUri(Context ctx, Uri uri, String content) throws IOException {
        try (OutputStream os = ctx.getContentResolver().openOutputStream(uri, "wt")) {
            if (os == null) {
                throw new IOException("Tidak dapat menulis ke berkas terpilih");
            }
            os.write(content.getBytes(StandardCharsets.UTF_8));
            os.flush();
        }
    }

    public static String readTextFromUri(Context ctx, Uri uri) throws IOException {
        try (InputStream is = ctx.getContentResolver().openInputStream(uri)) {
            if (is == null) {
                throw new IOException("Tidak dapat membuka berkas cadangan");
            }
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int r;
            long total = 0L;
            while ((r = is.read(buf)) >= 0) {
                total += r;
                if (total > 24L * 1024L * 1024L) {
                    throw new IOException("Ukuran berkas cadangan terlalu besar (>24 MB)");
                }
                baos.write(buf, 0, r);
            }
            return new String(baos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static byte[] readFileBytes(File f) {
        try (FileInputStream fis = new FileInputStream(f);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16384];
            int r;
            while ((r = fis.read(buf)) >= 0) {
                baos.write(buf, 0, r);
            }
            return baos.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    private static void appendPart(StringBuilder sb, String part) {
        if (sb.length() > 0) sb.append(", ");
        sb.append(part);
    }
}
