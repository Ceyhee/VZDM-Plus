package com.vzdm.plus;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

public final class Settings {
    public static final String[] THEME_OPTIONS = {
            "AMOLED", "Hitam Pekat", "Gelap", "Tengah Malam", "Nord", "Abu", "Sepia", "Terang"
    };
    public static final String[] ACCENT_OPTIONS = {
            "Putih", "Perak", "Teal", "Cyan", "Biru Langit", "Biru", "Cobalt", "Indigo",
            "Ungu", "Lavender", "Magenta", "Pink", "Mawar", "Merah", "Koral", "Oranye",
            "Amber", "Kuning", "Limau", "Hijau", "Zamrud", "Monokrom"
    };
    public static final String[] TOOLBAR_BG_PRESETS = {
            "Auto", "#000000", "#08080A", "#121216", "#0A1020", "#161E2E",
            "#071812", "#160B24", "#1F0A0E", "#1C1610", "#FFFFFF", "#EEF2F7"
    };
    public static final String[] TOOLBAR_PILL_PRESETS = {
            "Auto", "#000000", "#0E0E10", "#18181D", "#121B30", "#222C40",
            "#0E241C", "#221336", "#2C1218", "#292118", "#E6ECF4", "#FFFFFF"
    };
    public static final String[] TOOLBAR_ICON_PRESETS = {
            "Auto", "Aksen", "#FFFFFF", "#C8D0DC", "#00E5FF", "#3D9BFF",
            "#35D461", "#FFB454", "#FF5C8A", "#C084FC", "#F43F5E", "#11161F"
    };
    public static final String[] TOOLBAR_BORDER_PRESETS = {
            "Auto", "Mati", "Aksen", "#1A1A1A", "#2E2E36", "#3D9BFF", "#CBD5E1"
    };
    public static final String[] CARD_STYLES = {"Solid", "Garis", "Tinted"};
    public static final String[] RADIUS_STYLES = {"Tajam", "Standar", "Bulat"};
    public static final String[] DENSITY_STYLES = {"Ringkas", "Normal", "Lega"};
    public static final String[] TEXT_SCALES = {"Kecil", "Normal", "Besar"};
    public static final String[] UI_SCALES = {"85%", "95%", "100%", "110%", "120%", "130%"};
    public static final String[] PROGRESS_STYLES = {"Segmen", "Halus", "Tipis"};
    public static final String[] PROGRESS_HEIGHTS = {"Tipis", "Sedang", "Tebal"};
    public static final String[] SORT_MODES = {
            "Status", "Terbaru", "Terlama", "Nama A-Z", "Nama Z-A", "Terbesar", "Terkecil", "Progres"
    };
    public static final String[] STATUS_FILTERS = {
            "Semua", "Mengunduh", "Antre", "Dijeda", "Gagal", "Selesai"
    };
    public static final String[] FORMAT_FILTERS = {
            "Semua", "Video", "Audio", "Gambar", "Arsip", "Aplikasi", "Dokumen", "Lainnya"
    };
    public static final String[] SEARCH_ENGINES = {
            "Google", "DuckDuckGo", "Brave", "Bing", "Startpage", "Yandex", "Yahoo", "Ecosia"
    };
    public static final String[] EXTERNAL_APP_MODES = {
            "Tanyakan", "Menu browser saja", "Otomatis skema khusus"
    };
    public static final String[] SEARCH_SUGGEST_MAX_OPTS = {"4", "6", "8", "10"};
    public static final String[] ETP_MODES = {"Standar", "Ketat", "Mati"};
    public static final String[] HTTPS_ONLY_MODES = {"Semua", "Privat", "Mati"};
    public static final String[] COOKIE_MODES = {"Blokir tracker", "Blokir pihak ke-3", "Izinkan semua"};
    public static final String[] WEB_THEME_MODES = {"Ikuti app", "Gelap", "Terang"};
    public static final String[] WEB_FONT_SCALES = {"85%", "100%", "115%", "130%"};
    public static final String[] DOH_MODES = {"Mati", "Default", "Ketat"};
    public static final String[] DOH_PROVIDERS = {
            "Cloudflare", "Cloudflare Security", "AdGuard DNS", "Quad9",
            "Google", "NextDNS", "Mullvad", "Control D", "Kustom"
    };
    public static final String[] PLAYER_INTERCEPT_MODES = {"Tombol mengambang", "Otomatis", "Manual"};
    public static final String[] PLAYER_SPEEDS = {"0.25x", "0.5x", "0.75x", "1.0x", "1.25x", "1.5x", "1.75x", "2.0x", "2.5x", "3.0x"};
    public static final String[] PLAYER_ASPECTS = {"Fit", "Fill", "Zoom", "16:9", "4:3"};
    public static final String[] PLAYER_SEEK_STEPS = {"5 dtk", "10 dtk", "15 dtk", "30 dtk"};
    public static final String[] PLAYER_ORIENTATIONS = {"Otomatis", "Lanskap", "Potret"};
    public static final String[] PLAYER_FILTER_PRESETS = {
            "Normal", "Vivid", "Bioskop", "Anime", "Hangat", "Sejuk", "Malam", "Monokrom"
    };
    public static final String[] PLAYER_AUDIO_BOOSTS = {"100%", "125%", "150%", "175%", "200%"};

    public static final String[] ADDRESS_BAR_POS = {"Bawah", "Atas"};
    public static final String[] ADDRESS_BAR_STYLES = {"Kapsul", "Kotak", "Minimal"};
    public static final String[] ADDR_QUICK_MODES = {"Otomatis", "Selalu", "Mati"};
    public static final String[] BAR_SIZES = {"Ringkas", "Normal", "Besar", "Ekstra"};
    public static final String[] DOCK2_MODES = {"Mati", "Atas", "Bawah"};
    public static final String[] SEARCH_BAR_STYLES = {"Kapsul", "Kotak", "Garis"};
    public static final String[] SHORTCUT_COLS = {"3", "4", "5", "6"};
    public static final String[] ICON_SIZES = {"Kecil", "Sedang", "Besar", "Ekstra"};
    public static final String[] MENU_ICON_SIZES = {"Kecil", "Normal", "Besar", "Ekstra"};
    public static final String[] MENU_COLS = {"3", "4", "5"};
    public static final String[] ICON_SHAPES = {"Squircle", "Bulat", "Kotak"};
    public static final String[] WALLPAPER_MODES = {"Tema", "Hitam", "Gradien", "Gambar"};
    public static final String[] TAB_BACK_MODES = {
            "Pindah ke tab sebelumnya",
            "Tutup tab & kembali",
            "Tampilkan Beranda",
            "Konfirmasi keluar"
    };
    public static final String[] NEW_TAB_POS_MODES = {"Di sebelah tab aktif", "Di akhir daftar"};
    public static final String[] CLOSE_TAB_RETURN_MODES = {"Tab sebelumnya", "Tab di sebelah"};
    public static final String[] MEDIA_PREVIEW_MODES = {"Otomatis (WiFi)", "Selalu", "Hemat Kuota"};

    public static final String[] TOOLBAR_ACTION_IDS = {
            "home", "add_home", "back", "forward", "reload", "ublock",
            "new_tab", "private_tab", "tabs", "bookmark", "history",
            "desktop", "find", "media", "images", "downloads", "copy_link", "open_app", "share",
            "menu", "settings"
    };

    public static String toolbarActionLabel(String id) {
        if (id == null) return "";
        switch (id) {
            case "home": return "Beranda";
            case "add_home": return "Tambah ke Beranda";
            case "back": return "Mundur";
            case "forward": return "Maju";
            case "reload": return "Muat ulang";
            case "ublock": return "Toggle uBlock";
            case "new_tab": return "Tab baru";
            case "private_tab": return "Tab privat";
            case "tabs": return "Daftar tab";
            case "bookmark": return "Bookmark";
            case "history": return "Riwayat";
            case "desktop": return "Situs desktop";
            case "find": return "Cari di halaman";
            case "media": return "Deteksi media";
            case "images": return "Gambar HD";
            case "downloads": return "Unduhan";
            case "copy_link": return "Salin tautan";
            case "open_app": return "Buka di aplikasi";
            case "share": return "Bagikan";
            case "menu": return "Menu browser";
            case "settings": return "Setelan";
            default: return id;
        }
    }

    public static final String DEFAULT_DOCK1_TOOLS =
            "new_tab,tabs,downloads,menu";

    public static final String DEFAULT_BROWSER_MENU_TOOLS_V44 =
            "new_tab,private_tab,bookmark,history,downloads,media,images,desktop,"
            + "find,add_home,download_url,share,layout,clear_data,settings,exit";

    public static final String DEFAULT_BROWSER_MENU_TOOLS =
            "new_tab,private_tab,bookmark,history,downloads,media,images,desktop,"
            + "find,copy_link,add_home,download_url,share,layout,clear_data,settings,open_app,exit";

    public static final String[] MENU_ACTION_IDS = {
            "new_tab", "private_tab", "tabs", "bookmark", "bookmark_page", "history",
            "downloads", "media", "images", "desktop", "find",
            "copy_link", "open_app", "add_home", "download_url", "share", "home",
            "back", "forward", "reload",
            "ublock_dash", "popups", "clear_data",
            "layout", "home_settings", "player_settings", "settings", "exit"
    };

    public static String menuActionLabel(String id) {
        if (id == null) return "";
        switch (id) {
            case "new_tab": return "Tab baru";
            case "private_tab": return "Tab privat";
            case "tabs": return "Daftar tab";
            case "bookmark": return "Daftar bookmark";
            case "bookmark_page": return "Simpan bookmark";
            case "history": return "Riwayat";
            case "downloads": return "Unduhan";
            case "media": return "Deteksi media";
            case "images": return "Gambar HD";
            case "desktop": return "Situs desktop";
            case "find": return "Cari di halaman";
            case "copy_link": return "Salin tautan";
            case "open_app": return "Buka di aplikasi";
            case "add_home": return "Tambah ke Beranda";
            case "download_url": return "Unduh URL";
            case "share": return "Bagikan";
            case "home": return "Beranda";
            case "back": return "Mundur";
            case "forward": return "Maju";
            case "reload": return "Muat ulang";
            case "ublock_dash": return "Dashboard uBlock";
            case "popups": return "Munculan diblokir";
            case "clear_data": return "Hapus data";
            case "layout": return "Tata letak";
            case "home_settings": return "Atur beranda";
            case "player_settings": return "Setelan Player";
            case "settings": return "Setelan";
            case "exit": return "Keluar";
            default: return id;
        }
    }

    public static String menuActionShortLabel(String id) {
        if (id == null) return "";
        switch (id) {
            case "new_tab": return "Tab baru";
            case "private_tab": return "Privat";
            case "tabs": return "Tab";
            case "bookmark": return "Bookmark";
            case "bookmark_page": return "Simpan BM";
            case "history": return "Riwayat";
            case "downloads": return "Unduhan";
            case "media": return "Media";
            case "images": return "Gambar HD";
            case "desktop": return "Desktop";
            case "find": return "Cari";
            case "copy_link": return "Salin link";
            case "open_app": return "Buka app";
            case "add_home": return "Ke Beranda";
            case "download_url": return "Unduh URL";
            case "share": return "Bagikan";
            case "home": return "Beranda";
            case "back": return "Mundur";
            case "forward": return "Maju";
            case "reload": return "Muat ulang";
            case "ublock_dash": return "uBlock";
            case "popups": return "Munculan";
            case "clear_data": return "Hapus Data";
            case "layout": return "Tata Letak";
            case "home_settings": return "Atur Home";
            case "player_settings": return "Player";
            case "settings": return "Setelan";
            case "exit": return "Keluar";
            default: return id;
        }
    }

    // Bitmask flags for selective browser data clearing & clear-on-exit
    public static final int CLEAR_TABS = 1 << 0;
    public static final int CLEAR_HISTORY = 1 << 1;
    public static final int CLEAR_COOKIES = 1 << 2;
    public static final int CLEAR_CACHE = 1 << 3;
    public static final int CLEAR_SITE_DATA = 1 << 4;
    public static final int CLEAR_PERMISSIONS = 1 << 5;
    public static final int CLEAR_BLOCKED_LOG = 1 << 6;
    public static final int CLEAR_DEFAULT_MASK =
            CLEAR_TABS | CLEAR_HISTORY | CLEAR_CACHE | CLEAR_PERMISSIONS | CLEAR_BLOCKED_LOG;

    private Settings() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    private static boolean getBool(Context ctx, String k, boolean def) {
        return prefs(ctx).getBoolean(k, def);
    }

    private static int getInt(Context ctx, String k, int def) {
        return prefs(ctx).getInt(k, def);
    }

    private static String getStr(Context ctx, String k, String def) {
        return prefs(ctx).getString(k, def);
    }

    private static void putBool(Context ctx, String k, boolean v) {
        prefs(ctx).edit().putBoolean(k, v).apply();
    }

    private static void putInt(Context ctx, String k, int v) {
        prefs(ctx).edit().putInt(k, v).apply();
    }

    private static void putStr(Context ctx, String k, String v) {
        prefs(ctx).edit().putString(k, v).apply();
    }

    // === Appearance Customization (Super Complete) ===

    public static void ensureV35Defaults(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        if (sp.getBoolean("migrated_v35", false)) return;
        SharedPreferences.Editor ed = sp.edit();
        String curTheme = sp.getString("uiTheme", "AMOLED");
        if ("Gelap".equals(curTheme)) {
            ed.putString("uiTheme", "AMOLED");
        }
        String curAcc = sp.getString("accent", "Putih");
        String curHex = sp.getString("uiCustomAccentHex", "");
        if ("Teal".equals(curAcc) && (curHex == null || curHex.isEmpty())) {
            ed.putString("accent", "Putih");
        }
        String curDock1 = sp.getString("brUiDock1", "");
        if ("home,ublock,tabs,downloads,menu".equals(curDock1)) {
            ed.putString("brUiDock1", DEFAULT_DOCK1_TOOLS);
        }
        ed.putBoolean("migrated_v35", true).apply();
    }

    public static void ensureV36Defaults(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        if (sp.getBoolean("migrated_v36", false)) return;
        SharedPreferences.Editor ed = sp.edit();
        String curDock1 = sp.getString("brUiDock1", "");
        if ("home,ublock,tabs,downloads,menu".equals(curDock1)) {
            ed.putString("brUiDock1", DEFAULT_DOCK1_TOOLS);
        }
        ed.putBoolean("migrated_v36", true).commit();
    }

    public static void ensureV41Defaults(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        if (sp.getBoolean("migrated_v41", false)) return;
        SharedPreferences.Editor ed = sp.edit();
        // Users who previously disabled brMediaSniffer to hide the floating pill now get a dedicated floating-button toggle,
        // while background media/image detection stays ready for Menu -> Deteksi media.
        if (sp.contains("brMediaSniffer") && !sp.getBoolean("brMediaSniffer", true)) {
            ed.putBoolean("brMediaSniffer", true);
            ed.putBoolean("brMediaFloatBtn", false);
        }
        ed.putBoolean("migrated_v41", true).commit();
    }

    public static void ensureV49Defaults(Context ctx) {
        SharedPreferences sp = prefs(ctx);
        if (sp.getBoolean("migrated_v49", false)) return;
        SharedPreferences.Editor ed = sp.edit();
        String curMenu = sp.getString("brUiMenuTools", "");
        if (DEFAULT_BROWSER_MENU_TOOLS_V44.equals(curMenu)) {
            ed.putString("brUiMenuTools", DEFAULT_BROWSER_MENU_TOOLS);
        }
        ed.putBoolean("migrated_v49", true).commit();
    }

    public static String themeName(Context ctx) {
        return getStr(ctx, "uiTheme", "AMOLED");
    }

    public static void setThemeName(Context ctx, String val) {
        putStr(ctx, "uiTheme", val);
    }

    public static String accentName(Context ctx) {
        return getStr(ctx, "accent", "Putih");
    }

    public static void setAccentName(Context ctx, String val) {
        putStr(ctx, "accent", val);
    }

    public static String customAccentHex(Context ctx) {
        return getStr(ctx, "uiCustomAccentHex", "");
    }

    public static void setCustomAccentHex(Context ctx, String hex) {
        if (hex == null) hex = "";
        String clean = hex.trim();
        if (!clean.isEmpty() && !clean.startsWith("#")) {
            clean = "#" + clean;
        }
        putStr(ctx, "uiCustomAccentHex", clean);
    }

    public static int accentColorForName(Context ctx, String name) {
        if ("Putih".equals(name)) {
            return "Terang".equals(themeName(ctx))
                    ? Color.parseColor("#11161F")
                    : Color.parseColor("#FFFFFF");
        }
        if ("Perak".equals(name)) return Color.parseColor("#CBD5E1");
        if ("Teal".equals(name)) return Color.parseColor("#00C2A8");
        if ("Cyan".equals(name)) return Color.parseColor("#06B6D4");
        if ("Biru Langit".equals(name)) return Color.parseColor("#38BDF8");
        if ("Biru".equals(name)) return Color.parseColor("#3D9BFF");
        if ("Cobalt".equals(name)) return Color.parseColor("#2563EB");
        if ("Indigo".equals(name)) return Color.parseColor("#6366F1");
        if ("Ungu".equals(name)) return Color.parseColor("#9B6BFF");
        if ("Lavender".equals(name)) return Color.parseColor("#C084FC");
        if ("Magenta".equals(name)) return Color.parseColor("#D946EF");
        if ("Pink".equals(name)) return Color.parseColor("#FF5C8A");
        if ("Mawar".equals(name)) return Color.parseColor("#FB7185");
        if ("Merah".equals(name)) return Color.parseColor("#F43F5E");
        if ("Koral".equals(name)) return Color.parseColor("#FF6B4A");
        if ("Oranye".equals(name)) return Color.parseColor("#FF8A3D");
        if ("Amber".equals(name)) return Color.parseColor("#F59E0B");
        if ("Kuning".equals(name)) return Color.parseColor("#EAB308");
        if ("Limau".equals(name)) return Color.parseColor("#84CC16");
        if ("Hijau".equals(name)) return Color.parseColor("#35D461");
        if ("Zamrud".equals(name)) return Color.parseColor("#10B981");
        if ("Monokrom".equals(name)) {
            return "Terang".equals(themeName(ctx))
                    ? Color.parseColor("#181C24")
                    : Color.parseColor("#E4E9F0");
        }
        return "Terang".equals(themeName(ctx))
                ? Color.parseColor("#11161F")
                : Color.parseColor("#FFFFFF");
    }

    public static String normalizeColorSetting(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty() || "Auto".equalsIgnoreCase(s)) return "";
        if ("Aksen".equalsIgnoreCase(s) || "Mati".equalsIgnoreCase(s)) return s;
        if (!s.startsWith("#")) s = "#" + s;
        return s.toUpperCase(java.util.Locale.US);
    }

    public static String toolbarBgHex(Context ctx) { return getStr(ctx, "uiToolbarBgHex", ""); }
    public static void setToolbarBgHex(Context ctx, String v) { putStr(ctx, "uiToolbarBgHex", normalizeColorSetting(v)); }

    public static String toolbarPillHex(Context ctx) { return getStr(ctx, "uiToolbarPillHex", ""); }
    public static void setToolbarPillHex(Context ctx, String v) { putStr(ctx, "uiToolbarPillHex", normalizeColorSetting(v)); }

    public static String toolbarIconHex(Context ctx) { return getStr(ctx, "uiToolbarIconHex", ""); }
    public static void setToolbarIconHex(Context ctx, String v) { putStr(ctx, "uiToolbarIconHex", normalizeColorSetting(v)); }

    public static String toolbarBorderHex(Context ctx) { return getStr(ctx, "uiToolbarBorderHex", "Mati"); }
    public static void setToolbarBorderHex(Context ctx, String v) { putStr(ctx, "uiToolbarBorderHex", normalizeColorSetting(v)); }

    public static String customBgHex(Context ctx) { return getStr(ctx, "uiCustomBgHex", ""); }
    public static void setCustomBgHex(Context ctx, String v) { putStr(ctx, "uiCustomBgHex", normalizeColorSetting(v)); }

    public static String customCardHex(Context ctx) { return getStr(ctx, "uiCustomCardHex", ""); }
    public static void setCustomCardHex(Context ctx, String v) { putStr(ctx, "uiCustomCardHex", normalizeColorSetting(v)); }

    public static int accentColor(Context ctx) {
        String custom = customAccentHex(ctx);
        if (!custom.isEmpty()) {
            try {
                return Color.parseColor(custom);
            } catch (Exception ignored) {
            }
        }
        return accentColorForName(ctx, accentName(ctx));
    }

    public static String cardStyle(Context ctx) {
        return getStr(ctx, "uiCardStyle", "Garis");
    }

    public static void setCardStyle(Context ctx, String val) {
        putStr(ctx, "uiCardStyle", val);
    }

    public static String radiusStyle(Context ctx) {
        return getStr(ctx, "uiRadiusStyle", "Standar");
    }

    public static void setRadiusStyle(Context ctx, String val) {
        putStr(ctx, "uiRadiusStyle", val);
    }

    public static int cornerRadiusDp(Context ctx) {
        String r = radiusStyle(ctx);
        if ("Tajam".equals(r)) return 6;
        if ("Bulat".equals(r)) return 22;
        return 14;
    }

    public static String densityStyle(Context ctx) {
        return getStr(ctx, "uiDensity", "Normal");
    }

    public static void setDensityStyle(Context ctx, String val) {
        putStr(ctx, "uiDensity", val);
    }

    public static String textScaleName(Context ctx) {
        return getStr(ctx, "uiTextScale", "Normal");
    }

    public static void setTextScaleName(Context ctx, String val) {
        putStr(ctx, "uiTextScale", val);
    }

    public static float textScale(Context ctx) {
        String s = textScaleName(ctx);
        if ("Kecil".equals(s)) return 0.90f;
        if ("Besar".equals(s)) return 1.12f;
        return 1.0f;
    }

    public static String uiScaleName(Context ctx) {
        return getStr(ctx, "uiGlobalScale", "100%");
    }

    public static void setUiScaleName(Context ctx, String val) {
        putStr(ctx, "uiGlobalScale", val);
    }

    public static float uiScale(Context ctx) {
        String s = uiScaleName(ctx);
        if ("85%".equals(s)) return 0.85f;
        if ("95%".equals(s)) return 0.95f;
        if ("110%".equals(s)) return 1.10f;
        if ("120%".equals(s)) return 1.20f;
        if ("130%".equals(s)) return 1.30f;
        return 1.0f;
    }

    public static String progressStyle(Context ctx) {
        return getStr(ctx, "uiProgressStyle", "Tipis");
    }

    public static void setProgressStyle(Context ctx, String val) {
        putStr(ctx, "uiProgressStyle", val);
    }

    public static String progressHeightName(Context ctx) {
        return getStr(ctx, "uiProgressHeight", "Sedang");
    }

    public static void setProgressHeightName(Context ctx, String val) {
        putStr(ctx, "uiProgressHeight", val);
    }

    public static int progressHeightDp(Context ctx) {
        if ("Tipis".equals(progressStyle(ctx))) return 4;
        String h = progressHeightName(ctx);
        if ("Tipis".equals(h)) return 5;
        if ("Tebal".equals(h)) return 12;
        return 8;
    }

    public static boolean showExtBadge(Context ctx) {
        return getBool(ctx, "uiShowExtBadge", true);
    }

    public static void setShowExtBadge(Context ctx, boolean v) {
        putBool(ctx, "uiShowExtBadge", v);
    }

    public static boolean showModeTag(Context ctx) {
        return getBool(ctx, "uiShowModeTag", true);
    }

    public static void setShowModeTag(Context ctx, boolean v) {
        putBool(ctx, "uiShowModeTag", v);
    }

    public static boolean showHeaderSpeed(Context ctx) {
        return getBool(ctx, "uiShowHeaderSpeed", false);
    }

    public static void setShowHeaderSpeed(Context ctx, boolean v) {
        putBool(ctx, "uiShowHeaderSpeed", v);
    }

    public static void resetAppearance(Context ctx) {
        prefs(ctx).edit()
                .putString("uiTheme", "AMOLED")
                .putString("accent", "Putih")
                .putString("uiCustomAccentHex", "")
                .putString("uiToolbarBgHex", "")
                .putString("uiToolbarPillHex", "")
                .putString("uiToolbarIconHex", "")
                .putString("uiToolbarBorderHex", "Mati")
                .putString("uiCustomBgHex", "")
                .putString("uiCustomCardHex", "")
                .putString("uiCardStyle", "Garis")
                .putString("uiRadiusStyle", "Standar")
                .putString("uiDensity", "Normal")
                .putString("uiTextScale", "Normal")
                .putString("uiGlobalScale", "100%")
                .putString("uiProgressStyle", "Tipis")
                .putString("uiProgressHeight", "Sedang")
                .putBoolean("uiShowExtBadge", true)
                .putBoolean("uiShowModeTag", true)
                .putBoolean("uiShowHeaderSpeed", false)
                .apply();
    }

    // === Download & Core Settings ===

    public static boolean autoProbeClipboard(Context ctx) { return getBool(ctx, "autoClipboard", false); }
    public static void setAutoProbeClipboard(Context ctx, boolean v) { putBool(ctx, "autoClipboard", v); }

    public static int chunkSizeMb(Context ctx) { return getInt(ctx, "chunkSizeMb", 0); }
    public static void setChunkSizeMb(Context ctx, int v) { putInt(ctx, "chunkSizeMb", Math.max(0, v)); }

    public static boolean confirmBeforeDelete(Context ctx) { return getBool(ctx, "confirmDelete", true); }
    public static void setConfirmBeforeDelete(Context ctx, boolean v) { putBool(ctx, "confirmDelete", v); }

    public static boolean confirmBeforeDownload(Context ctx) { return getBool(ctx, "confirmDownload", true); }
    public static void setConfirmBeforeDownload(Context ctx, boolean v) { putBool(ctx, "confirmDownload", v); }

    public static String customUserAgent(Context ctx) { return getStr(ctx, "customUa", ""); }
    public static void setCustomUserAgent(Context ctx, String v) { putStr(ctx, "customUa", v == null ? "" : v.trim()); }

    public static int defaultThreads(Context ctx) { return getInt(ctx, "threads", 8); }
    public static void setDefaultThreads(Context ctx, int v) { putInt(ctx, "threads", Math.max(1, Math.min(32, v))); }

    public static int maxConcurrent(Context ctx) { return getInt(ctx, "maxConcurrent", 1); }
    public static void setMaxConcurrent(Context ctx, int v) { putInt(ctx, "maxConcurrent", Math.max(1, Math.min(5, v))); }

    public static boolean notifyComplete(Context ctx) { return getBool(ctx, "notifyComplete", true); }
    public static void setNotifyComplete(Context ctx, boolean v) { putBool(ctx, "notifyComplete", v); }

    public static boolean notifySound(Context ctx) { return getBool(ctx, "notifySound", true); }
    public static void setNotifySound(Context ctx, boolean v) { putBool(ctx, "notifySound", v); }

    public static boolean notifyVibrate(Context ctx) { return getBool(ctx, "notifyVibrate", true); }
    public static void setNotifyVibrate(Context ctx, boolean v) { putBool(ctx, "notifyVibrate", v); }

    public static boolean openAfterComplete(Context ctx) { return getBool(ctx, "openAfterComplete", false); }
    public static void setOpenAfterComplete(Context ctx, boolean v) { putBool(ctx, "openAfterComplete", v); }

    public static int retryCount(Context ctx) { return getInt(ctx, "retryCount", 5); }
    public static void setRetryCount(Context ctx, int v) { putInt(ctx, "retryCount", Math.max(0, Math.min(20, v))); }

    public static int speedLimitKbps(Context ctx) { return getInt(ctx, "speedLimitKbps", 0); }
    public static void setSpeedLimitKbps(Context ctx, int v) { putInt(ctx, "speedLimitKbps", Math.max(0, v)); }

    public static String subfolder(Context ctx) { return getStr(ctx, "subfolder", "VZDM"); }
    public static void setSubfolder(Context ctx, String v) {
        putStr(ctx, "subfolder", v == null ? "" : v.replaceAll("[\\\\/:*?\"<>|]", "_").trim());
    }

    public static int timeoutSeconds(Context ctx) { return getInt(ctx, "timeoutSeconds", 30); }
    public static void setTimeoutSeconds(Context ctx, int v) { putInt(ctx, "timeoutSeconds", Math.max(5, Math.min(180, v))); }

    public static boolean wifiOnly(Context ctx) { return getBool(ctx, "wifiOnly", false); }
    public static void setWifiOnly(Context ctx, boolean v) { putBool(ctx, "wifiOnly", v); }

    // === Smart Engine Settings ===

    public static boolean workStealing(Context ctx) { return getBool(ctx, "smartWorkStealing", true); }
    public static void setWorkStealing(Context ctx, boolean v) { putBool(ctx, "smartWorkStealing", v); }

    public static boolean adaptiveConcurrency(Context ctx) { return getBool(ctx, "smartAdaptiveConcurrency", true); }
    public static void setAdaptiveConcurrency(Context ctx, boolean v) { putBool(ctx, "smartAdaptiveConcurrency", v); }

    public static boolean autoResumeNetwork(Context ctx) { return getBool(ctx, "smartAutoResumeNet", true); }
    public static void setAutoResumeNetwork(Context ctx, boolean v) { putBool(ctx, "smartAutoResumeNet", v); }

    public static boolean ignoreSslErrors(Context ctx) { return getBool(ctx, "netIgnoreSsl", true); }
    public static void setIgnoreSslErrors(Context ctx, boolean v) { putBool(ctx, "netIgnoreSsl", v); }

    public static boolean http11MultiTcp(Context ctx) { return getBool(ctx, "smartHttp11MultiTcp", true); }
    public static void setHttp11MultiTcp(Context ctx, boolean v) { putBool(ctx, "smartHttp11MultiTcp", v); }

    public static boolean autoReferer(Context ctx) { return getBool(ctx, "smartAutoReferer", false); }
    public static void setAutoReferer(Context ctx, boolean v) { putBool(ctx, "smartAutoReferer", v); }

    public static boolean autoCategorize(Context ctx) { return getBool(ctx, "smartAutoCategorize", false); }
    public static void setAutoCategorize(Context ctx, boolean v) { putBool(ctx, "smartAutoCategorize", v); }

    public static boolean autoSha256(Context ctx) { return getBool(ctx, "smartAutoSha256", false); }
    public static void setAutoSha256(Context ctx, boolean v) { putBool(ctx, "smartAutoSha256", v); }

    // === Sort & Filter Preferences ===

    public static String sortMode(Context ctx) { return getStr(ctx, "uiSortMode", "Status"); }
    public static void setSortMode(Context ctx, String v) { putStr(ctx, "uiSortMode", v); }

    public static String statusFilter(Context ctx) { return getStr(ctx, "uiStatusFilter", "Semua"); }
    public static void setStatusFilter(Context ctx, String v) { putStr(ctx, "uiStatusFilter", v); }

    public static String formatFilter(Context ctx) { return getStr(ctx, "uiFormatFilter", "Semua"); }
    public static void setFormatFilter(Context ctx, String v) { putStr(ctx, "uiFormatFilter", v); }

    // === VZDM+ Firefox Browser Settings (Complete) ===

    public static boolean browserUblockEnabled(Context ctx) { return getBool(ctx, "brUblock", true); }
    public static void setBrowserUblockEnabled(Context ctx, boolean v) { putBool(ctx, "brUblock", v); }

    public static boolean browserBlockPopups(Context ctx) { return getBool(ctx, "brBlockPopups", true); }
    public static void setBrowserBlockPopups(Context ctx, boolean v) { putBool(ctx, "brBlockPopups", v); }

    public static boolean browserBlockAdRedirects(Context ctx) { return getBool(ctx, "brBlockAdRedirects", true); }
    public static void setBrowserBlockAdRedirects(Context ctx, boolean v) { putBool(ctx, "brBlockAdRedirects", v); }

    public static String browserEtpMode(Context ctx) { return getStr(ctx, "brEtpMode", "Mati"); }
    public static void setBrowserEtpMode(Context ctx, String v) { putStr(ctx, "brEtpMode", v); }

    public static String browserHttpsOnly(Context ctx) { return getStr(ctx, "brHttpsOnly", "Mati"); }
    public static void setBrowserHttpsOnly(Context ctx, String v) { putStr(ctx, "brHttpsOnly", v); }

    public static boolean browserDnt(Context ctx) { return getBool(ctx, "brDnt", true); }
    public static void setBrowserDnt(Context ctx, boolean v) { putBool(ctx, "brDnt", v); }

    public static String browserCookieMode(Context ctx) { return getStr(ctx, "brCookieMode", "Blokir tracker"); }
    public static void setBrowserCookieMode(Context ctx, String v) { putStr(ctx, "brCookieMode", v); }

    public static String browserSearchEngine(Context ctx) { return getStr(ctx, "brSearchEngine", "Google"); }
    public static void setBrowserSearchEngine(Context ctx, String v) { putStr(ctx, "brSearchEngine", v); }

    public static boolean browserSearchSuggestions(Context ctx) { return getBool(ctx, "brSearchSuggest", true); }
    public static void setBrowserSearchSuggestions(Context ctx, boolean v) { putBool(ctx, "brSearchSuggest", v); }

    public static boolean browserSearchSuggestionsPrivate(Context ctx) { return getBool(ctx, "brSearchSuggestPriv", false); }
    public static void setBrowserSearchSuggestionsPrivate(Context ctx, boolean v) { putBool(ctx, "brSearchSuggestPriv", v); }

    public static boolean browserSearchSuggestLocal(Context ctx) { return getBool(ctx, "brSearchSuggestLocal", false); }
    public static void setBrowserSearchSuggestLocal(Context ctx, boolean v) { putBool(ctx, "brSearchSuggestLocal", v); }

    public static int browserSearchSuggestMax(Context ctx) { return getInt(ctx, "brSearchSuggestMax", 6); }
    public static void setBrowserSearchSuggestMax(Context ctx, int v) { putInt(ctx, "brSearchSuggestMax", Math.max(2, Math.min(12, v))); }

    public static String browserExternalAppMode(Context ctx) { return getStr(ctx, "brExternalAppMode", "Tanyakan"); }
    public static void setBrowserExternalAppMode(Context ctx, String v) { putStr(ctx, "brExternalAppMode", v); }

    public static String searchEngineTagline(String engineName) {
        if (engineName == null) return "";
        switch (engineName) {
            case "Google": return "Hasil cepat & paling relevan";
            case "DuckDuckGo": return "Privasi tinggi tanpa pelacakan";
            case "Brave": return "Indeks mandiri & bebas pelacak";
            case "Bing": return "Mesin pencari Microsoft & visual";
            case "Startpage": return "Hasil Google secara anonim";
            case "Yandex": return "Pencarian luas & gambar tajam";
            case "Yahoo": return "Berita & pencarian cepat";
            case "Ecosia": return "Pencarian ramah lingkungan";
            default: return "Mesin pencari web";
        }
    }

    public static String browserHomeUrl(Context ctx) { return getStr(ctx, "brHomeUrl", ""); }
    public static void setBrowserHomeUrl(Context ctx, String v) { putStr(ctx, "brHomeUrl", v == null ? "" : v.trim()); }

    public static boolean browserDesktopDefault(Context ctx) { return getBool(ctx, "brDesktopDefault", false); }
    public static void setBrowserDesktopDefault(Context ctx, boolean v) { putBool(ctx, "brDesktopDefault", v); }

    public static boolean browserJavascript(Context ctx) { return getBool(ctx, "brJavascript", true); }
    public static void setBrowserJavascript(Context ctx, boolean v) { putBool(ctx, "brJavascript", v); }

    public static boolean browserForceZoom(Context ctx) { return getBool(ctx, "brForceZoom", false); }
    public static void setBrowserForceZoom(Context ctx, boolean v) { putBool(ctx, "brForceZoom", v); }

    public static String browserWebTheme(Context ctx) { return getStr(ctx, "brWebTheme", "Ikuti app"); }
    public static void setBrowserWebTheme(Context ctx, String v) { putStr(ctx, "brWebTheme", v); }

    public static String browserWebFontScale(Context ctx) { return getStr(ctx, "brWebFontScale", "100%"); }
    public static void setBrowserWebFontScale(Context ctx, String v) { putStr(ctx, "brWebFontScale", v); }

    public static boolean browserInterceptDownloads(Context ctx) { return getBool(ctx, "brInterceptDownloads", true); }
    public static void setBrowserInterceptDownloads(Context ctx, boolean v) { putBool(ctx, "brInterceptDownloads", v); }

    public static boolean browserMediaSniffer(Context ctx) { return getBool(ctx, "brMediaSniffer", true); }
    public static void setBrowserMediaSniffer(Context ctx, boolean v) { putBool(ctx, "brMediaSniffer", v); }

    public static boolean browserMediaFloatButton(Context ctx) { return getBool(ctx, "brMediaFloatBtn", false); }
    public static void setBrowserMediaFloatButton(Context ctx, boolean v) { putBool(ctx, "brMediaFloatBtn", v); }

    public static boolean browserMediaFloatRight(Context ctx) { return getBool(ctx, "brMediaFloatRight", true); }
    public static void setBrowserMediaFloatRight(Context ctx, boolean v) { putBool(ctx, "brMediaFloatRight", v); }

    public static float browserMediaFloatPosY(Context ctx) {
        float v = prefs(ctx).getFloat("brMediaFloatPosY", 0.91f);
        return Math.max(0.08f, Math.min(0.92f, v));
    }

    public static void setBrowserMediaFloatPosY(Context ctx, float frac) {
        float clamped = Math.max(0.08f, Math.min(0.92f, frac));
        prefs(ctx).edit().putFloat("brMediaFloatPosY", clamped).apply();
    }

    public static String browserMediaPreviewMode(Context ctx) { return getStr(ctx, "brMediaPreview", "Hemat Kuota"); }
    public static void setBrowserMediaPreviewMode(Context ctx, String v) { putStr(ctx, "brMediaPreview", v); }

    public static boolean shouldAutoLoadMediaPreview(Context ctx) {
        String m = browserMediaPreviewMode(ctx);
        if ("Hemat Kuota".equals(m)) return false;
        if ("Selalu".equals(m)) return true;
        return DownloadEngine.get(ctx).isOnWifi();
    }

    public static boolean browserAutoPlayMedia(Context ctx) { return getBool(ctx, "brAutoPlay", false); }
    public static void setBrowserAutoPlayMedia(Context ctx, boolean v) { putBool(ctx, "brAutoPlay", v); }

    public static boolean browserSaveHistory(Context ctx) { return getBool(ctx, "brSaveHistory", true); }
    public static void setBrowserSaveHistory(Context ctx, boolean v) { putBool(ctx, "brSaveHistory", v); }

    // === Tab & Back Navigation Behavior Settings ===

    public static String browserTabBackAction(Context ctx) { return getStr(ctx, "brTabBackAction", "Pindah ke tab sebelumnya"); }
    public static void setBrowserTabBackAction(Context ctx, String v) { putStr(ctx, "brTabBackAction", v); }

    public static boolean browserKeepLastTab(Context ctx) { return getBool(ctx, "brKeepLastTab", false); }
    public static void setBrowserKeepLastTab(Context ctx, boolean v) { putBool(ctx, "brKeepLastTab", v); }

    public static String browserNewTabPos(Context ctx) { return getStr(ctx, "brNewTabPos", "Di sebelah tab aktif"); }
    public static void setBrowserNewTabPos(Context ctx, String v) { putStr(ctx, "brNewTabPos", v); }

    public static boolean browserSwitchToNewTab(Context ctx) { return getBool(ctx, "brSwitchToNewTab", true); }
    public static void setBrowserSwitchToNewTab(Context ctx, boolean v) { putBool(ctx, "brSwitchToNewTab", v); }

    public static String browserCloseTabReturn(Context ctx) { return getStr(ctx, "brCloseTabReturn", "Tab sebelumnya"); }
    public static void setBrowserCloseTabReturn(Context ctx, String v) { putStr(ctx, "brCloseTabReturn", v); }

    // === DNS over HTTPS (DoH / TRR) Settings ===

    public static String browserDohMode(Context ctx) { return getStr(ctx, "brDohMode", "Ketat"); }
    public static void setBrowserDohMode(Context ctx, String v) { putStr(ctx, "brDohMode", v); }

    public static String browserDohProvider(Context ctx) { return getStr(ctx, "brDohProvider", "Cloudflare"); }
    public static void setBrowserDohProvider(Context ctx, String v) { putStr(ctx, "brDohProvider", v); }

    public static String browserDohCustomUrl(Context ctx) { return getStr(ctx, "brDohCustomUrl", ""); }
    public static void setBrowserDohCustomUrl(Context ctx, String v) { putStr(ctx, "brDohCustomUrl", v == null ? "" : v.trim()); }

    public static boolean browserDohAutoSelect(Context ctx) { return getBool(ctx, "brDohAutoSelect", false); }
    public static void setBrowserDohAutoSelect(Context ctx, boolean v) { putBool(ctx, "brDohAutoSelect", v); }

    public static String browserDohExcludedDomains(Context ctx) { return getStr(ctx, "brDohExcluded", "localhost, local"); }
    public static void setBrowserDohExcludedDomains(Context ctx, String v) { putStr(ctx, "brDohExcluded", v == null ? "" : v.trim()); }

    public static String resolveDohUrl(Context ctx) {
        String p = browserDohProvider(ctx);
        if ("Cloudflare Security".equals(p)) return "https://security.cloudflare-dns.com/dns-query";
        if ("AdGuard DNS".equals(p)) return "https://dns.adguard-dns.com/dns-query";
        if ("Quad9".equals(p)) return "https://dns.quad9.net/dns-query";
        if ("Google".equals(p)) return "https://dns.google/dns-query";
        if ("NextDNS".equals(p)) return "https://dns.nextdns.io";
        if ("Mullvad".equals(p)) return "https://dns.mullvad.net/dns-query";
        if ("Control D".equals(p)) return "https://freedns.controld.com/p2";
        if ("Kustom".equals(p)) {
            String custom = browserDohCustomUrl(ctx);
            if (custom.startsWith("https://")) return custom;
        }
        return "https://mozilla.cloudflare-dns.com/dns-query";
    }

    public static java.util.List<String> dohExcludedList(Context ctx) {
        java.util.List<String> out = new java.util.ArrayList<>();
        String raw = browserDohExcludedDomains(ctx);
        if (raw == null || raw.trim().isEmpty()) return out;
        for (String part : raw.split("[,\\s]+")) {
            String s = part.trim();
            if (!s.isEmpty()) out.add(s);
        }
        return out;
    }

    // === Clear Data & Clear-on-Exit Settings ===

    public static int browserLastClearMask(Context ctx) { return getInt(ctx, "brLastClearMask", CLEAR_DEFAULT_MASK); }
    public static void setBrowserLastClearMask(Context ctx, int mask) { putInt(ctx, "brLastClearMask", mask); }

    public static boolean browserClearOnExit(Context ctx) { return getBool(ctx, "brClearOnExit", true); }
    public static void setBrowserClearOnExit(Context ctx, boolean v) { putBool(ctx, "brClearOnExit", v); }

    public static int browserClearOnExitMask(Context ctx) { return getInt(ctx, "brClearOnExitMask", CLEAR_DEFAULT_MASK); }
    public static void setBrowserClearOnExitMask(Context ctx, int mask) { putInt(ctx, "brClearOnExitMask", mask); }

    public static int countClearFlags(int mask) {
        int c = 0;
        for (int i = 0; i <= 6; i++) {
            if ((mask & (1 << i)) != 0) c++;
        }
        return c;
    }

    // === VZDM+ Streaming Video Player Settings ===

    public static String playerInterceptMode(Context ctx) { return getStr(ctx, "plInterceptMode", "Tombol mengambang"); }
    public static void setPlayerInterceptMode(Context ctx, String v) { putStr(ctx, "plInterceptMode", v); }

    public static String playerDefaultSpeed(Context ctx) { return getStr(ctx, "plDefaultSpeed", "1.0x"); }
    public static void setPlayerDefaultSpeed(Context ctx, String v) { putStr(ctx, "plDefaultSpeed", v); }

    public static float playerDefaultSpeedFloat(Context ctx) {
        try {
            return Float.parseFloat(playerDefaultSpeed(ctx).replace("x", "").trim());
        } catch (Exception e) {
            return 1.0f;
        }
    }

    public static String playerAspectMode(Context ctx) { return getStr(ctx, "plAspect", "Fit"); }
    public static void setPlayerAspectMode(Context ctx, String v) { putStr(ctx, "plAspect", v); }

    public static int playerSeekStepSec(Context ctx) { return getInt(ctx, "plSeekStep", 10); }
    public static void setPlayerSeekStepSec(Context ctx, int sec) { putInt(ctx, "plSeekStep", Math.max(5, Math.min(60, sec))); }

    public static String playerOrientation(Context ctx) { return getStr(ctx, "plOrient", "Otomatis"); }
    public static void setPlayerOrientation(Context ctx, String v) { putStr(ctx, "plOrient", v); }

    public static boolean playerGesturesBrightVol(Context ctx) { return getBool(ctx, "plGestBV", false); }
    public static void setPlayerGesturesBrightVol(Context ctx, boolean v) { putBool(ctx, "plGestBV", v); }

    public static boolean playerGestureSeek(Context ctx) { return getBool(ctx, "plGestSeek", false); }
    public static void setPlayerGestureSeek(Context ctx, boolean v) { putBool(ctx, "plGestSeek", v); }

    public static boolean playerRememberPosition(Context ctx) { return getBool(ctx, "plRememberPos", true); }
    public static void setPlayerRememberPosition(Context ctx, boolean v) { putBool(ctx, "plRememberPos", v); }

    public static boolean playerLoop(Context ctx) { return getBool(ctx, "plLoop", false); }
    public static void setPlayerLoop(Context ctx, boolean v) { putBool(ctx, "plLoop", v); }

    public static boolean playerKeepScreenOn(Context ctx) { return getBool(ctx, "plKeepOn", true); }
    public static void setPlayerKeepScreenOn(Context ctx, boolean v) { putBool(ctx, "plKeepOn", v); }

    public static boolean playerAutoPip(Context ctx) { return getBool(ctx, "plAutoPip", false); }
    public static void setPlayerAutoPip(Context ctx, boolean v) { putBool(ctx, "plAutoPip", v); }

    public static boolean playerSuggestOnFullscreen(Context ctx) { return getBool(ctx, "plSuggestFs", true); }
    public static void setPlayerSuggestOnFullscreen(Context ctx, boolean v) { putBool(ctx, "plSuggestFs", v); }

    public static String playerFilterPreset(Context ctx) { return getStr(ctx, "plFilterPreset", "Normal"); }
    public static void setPlayerFilterPreset(Context ctx, String v) { putStr(ctx, "plFilterPreset", v); }

    public static int playerFilterBrightness(Context ctx) { return getInt(ctx, "plFilterBright", 0); }
    public static void setPlayerFilterBrightness(Context ctx, int v) { putInt(ctx, "plFilterBright", Math.max(-50, Math.min(50, v))); }

    public static int playerFilterContrast(Context ctx) { return getInt(ctx, "plFilterContrast", 100); }
    public static void setPlayerFilterContrast(Context ctx, int v) { putInt(ctx, "plFilterContrast", Math.max(50, Math.min(150, v))); }

    public static int playerFilterSaturation(Context ctx) { return getInt(ctx, "plFilterSat", 100); }
    public static void setPlayerFilterSaturation(Context ctx, int v) { putInt(ctx, "plFilterSat", Math.max(0, Math.min(200, v))); }

    public static int playerFilterWarmth(Context ctx) { return getInt(ctx, "plFilterWarm", 0); }
    public static void setPlayerFilterWarmth(Context ctx, int v) { putInt(ctx, "plFilterWarm", Math.max(-50, Math.min(50, v))); }

    public static int playerFilterBlueLight(Context ctx) { return getInt(ctx, "plFilterBlue", 0); }
    public static void setPlayerFilterBlueLight(Context ctx, int v) { putInt(ctx, "plFilterBlue", Math.max(0, Math.min(80, v))); }

    public static int playerAudioBoostPct(Context ctx) { return getInt(ctx, "plAudioBoost", 100); }
    public static void setPlayerAudioBoostPct(Context ctx, int v) { putInt(ctx, "plAudioBoost", Math.max(100, Math.min(200, v))); }

    public static void resetPlayerFilters(Context ctx) {
        prefs(ctx).edit()
                .putString("plFilterPreset", "Normal")
                .putInt("plFilterBright", 0)
                .putInt("plFilterContrast", 100)
                .putInt("plFilterSat", 100)
                .putInt("plFilterWarm", 0)
                .putInt("plFilterBlue", 0)
                .apply();
    }

    public static long getPlayerPosition(Context ctx, String url) {
        if (url == null || !playerRememberPosition(ctx)) return 0L;
        return ctx.getSharedPreferences("player_pos", Context.MODE_PRIVATE)
                .getLong("p_" + url.hashCode(), 0L);
    }

    public static void savePlayerPosition(Context ctx, String url, long posMs) {
        if (url == null || !playerRememberPosition(ctx)) return;
        ctx.getSharedPreferences("player_pos", Context.MODE_PRIVATE)
                .edit().putLong("p_" + url.hashCode(), Math.max(0L, posMs)).apply();
    }

    public static void clearPlaybackPositions(Context ctx) {
        ctx.getSharedPreferences("player_pos", Context.MODE_PRIVATE).edit().clear().apply();
    }

    // === Browser Layout & Homepage Customization (Super Complete) ===

    public static String browserAddressBarPos(Context ctx) { return getStr(ctx, "brUiAddrPos", "Bawah"); }
    public static void setBrowserAddressBarPos(Context ctx, String v) { putStr(ctx, "brUiAddrPos", v); }

    public static String browserAddressBarStyle(Context ctx) { return getStr(ctx, "brUiAddrStyle", "Kapsul"); }
    public static void setBrowserAddressBarStyle(Context ctx, String v) { putStr(ctx, "brUiAddrStyle", v); }

    public static String browserAddrBarSize(Context ctx) { return getStr(ctx, "brUiAddrSize", "Normal"); }
    public static void setBrowserAddrBarSize(Context ctx, String v) { putStr(ctx, "brUiAddrSize", v); }

    public static int browserAddrBarHeightDp(Context ctx) {
        String s = browserAddrBarSize(ctx);
        if ("Ringkas".equals(s)) return 38;
        if ("Besar".equals(s)) return 52;
        if ("Ekstra".equals(s)) return 58;
        return 46;
    }

    public static float browserAddrBarTextSp(Context ctx) {
        String s = browserAddrBarSize(ctx);
        if ("Ringkas".equals(s)) return 13.0f;
        if ("Besar".equals(s)) return 15.5f;
        if ("Ekstra".equals(s)) return 17.0f;
        return 14.5f;
    }

    public static int browserAddrBarIconDp(Context ctx) {
        String s = browserAddrBarSize(ctx);
        if ("Ringkas".equals(s)) return 17;
        if ("Besar".equals(s)) return 21;
        if ("Ekstra".equals(s)) return 24;
        return 19;
    }

    public static int browserAddrBarEngineDp(Context ctx) {
        String s = browserAddrBarSize(ctx);
        if ("Ringkas".equals(s)) return 24;
        if ("Besar".equals(s)) return 30;
        if ("Ekstra".equals(s)) return 34;
        return 27;
    }

    public static int browserAddrBarPadVDp(Context ctx) {
        String s = browserAddrBarSize(ctx);
        if ("Ringkas".equals(s)) return 4;
        if ("Besar".equals(s)) return 9;
        if ("Ekstra".equals(s)) return 11;
        return 7;
    }

    public static String browserDockSize(Context ctx) { return getStr(ctx, "brUiDockSize", "Besar"); }
    public static void setBrowserDockSize(Context ctx, String v) { putStr(ctx, "brUiDockSize", v); }

    public static int browserDockHeightDp(Context ctx) {
        String s = browserDockSize(ctx);
        if ("Ringkas".equals(s)) return 40;
        if ("Besar".equals(s)) return 54;
        if ("Ekstra".equals(s)) return 62;
        return 46;
    }

    public static int browserDockIconDp(Context ctx) {
        String s = browserDockSize(ctx);
        if ("Ringkas".equals(s)) return 18;
        if ("Besar".equals(s)) return 24;
        if ("Ekstra".equals(s)) return 28;
        return 21;
    }

    public static int browserDockPadVDp(Context ctx) {
        String s = browserDockSize(ctx);
        if ("Ringkas".equals(s)) return 2;
        if ("Besar".equals(s)) return 6;
        if ("Ekstra".equals(s)) return 8;
        return 4;
    }

    public static boolean browserShowTabStrip(Context ctx) { return getBool(ctx, "brUiTabStrip", false); }
    public static void setBrowserShowTabStrip(Context ctx, boolean v) { putBool(ctx, "brUiTabStrip", v); }

    public static boolean browserDock1Enabled(Context ctx) { return getBool(ctx, "brUiDock1Enabled", true); }
    public static void setBrowserDock1Enabled(Context ctx, boolean v) { putBool(ctx, "brUiDock1Enabled", v); }

    public static String browserAddrQuickBtnsMode(Context ctx) { return getStr(ctx, "brUiAddrQuick", "Mati"); }
    public static void setBrowserAddrQuickBtnsMode(Context ctx, String v) { putStr(ctx, "brUiAddrQuick", v); }

    public static boolean browserShowProgressBar(Context ctx) { return getBool(ctx, "brUiProgBar", true); }
    public static void setBrowserShowProgressBar(Context ctx, boolean v) { putBool(ctx, "brUiProgBar", v); }

    public static boolean browserAddrShowEngine(Context ctx) { return getBool(ctx, "brUiAddrEng", true); }
    public static void setBrowserAddrShowEngine(Context ctx, boolean v) { putBool(ctx, "brUiAddrEng", v); }

    public static boolean browserAddrShowShield(Context ctx) { return getBool(ctx, "brUiAddrShield", true); }
    public static void setBrowserAddrShowShield(Context ctx, boolean v) { putBool(ctx, "brUiAddrShield", v); }

    public static boolean browserAddrShowReload(Context ctx) { return getBool(ctx, "brUiAddrReload", true); }
    public static void setBrowserAddrShowReload(Context ctx, boolean v) { putBool(ctx, "brUiAddrReload", v); }

    // Dock 1 (Main Action Dock, separate from Searchbar Dock)
    public static String browserDock1ToolsRaw(Context ctx) { return getStr(ctx, "brUiDock1", DEFAULT_DOCK1_TOOLS); }
    public static void setBrowserDock1ToolsRaw(Context ctx, String v) { putStr(ctx, "brUiDock1", v == null ? "" : v.trim()); }

    // Dock 2 (Optional Secondary Action Dock: Mati / Atas / Bawah)
    public static String browserDock2Mode(Context ctx) { return getStr(ctx, "brUiDock2Mode", "Mati"); }
    public static void setBrowserDock2Mode(Context ctx, String v) { putStr(ctx, "brUiDock2Mode", v); }

    public static String browserDock2ToolsRaw(Context ctx) { return getStr(ctx, "brUiDock2", "back,forward,reload,add_home,bookmark,new_tab"); }
    public static void setBrowserDock2ToolsRaw(Context ctx, String v) { putStr(ctx, "brUiDock2", v == null ? "" : v.trim()); }

    public static String browserDock2Size(Context ctx) { return getStr(ctx, "brUiDock2Size", "Normal"); }
    public static void setBrowserDock2Size(Context ctx, String v) { putStr(ctx, "brUiDock2Size", v); }

    public static int browserDock2HeightDp(Context ctx) {
        String s = browserDock2Size(ctx);
        if ("Ringkas".equals(s)) return 36;
        if ("Besar".equals(s)) return 52;
        if ("Ekstra".equals(s)) return 60;
        return 44;
    }

    public static int browserDock2IconDp(Context ctx) {
        String s = browserDock2Size(ctx);
        if ("Ringkas".equals(s)) return 17;
        if ("Besar".equals(s)) return 24;
        if ("Ekstra".equals(s)) return 28;
        return 20;
    }

    public static int browserDock2PadVDp(Context ctx) {
        String s = browserDock2Size(ctx);
        if ("Ringkas".equals(s)) return 2;
        if ("Besar".equals(s)) return 5;
        if ("Ekstra".equals(s)) return 7;
        return 3;
    }

    // Browser Menu Customization (Editable tools, icon size, columns, uBlock card)
    public static String browserMenuToolsRaw(Context ctx) {
        return getStr(ctx, "brUiMenuTools", DEFAULT_BROWSER_MENU_TOOLS);
    }

    public static void setBrowserMenuToolsRaw(Context ctx, String v) {
        putStr(ctx, "brUiMenuTools", v == null ? "" : v.trim());
    }

    public static String browserMenuIconSize(Context ctx) {
        return getStr(ctx, "brUiMenuIconSize", "Besar");
    }

    public static void setBrowserMenuIconSize(Context ctx, String v) {
        putStr(ctx, "brUiMenuIconSize", v);
    }

    public static int browserMenuIconDp(Context ctx) {
        String s = browserMenuIconSize(ctx);
        if ("Kecil".equals(s)) return 17;
        if ("Besar".equals(s)) return 26;
        if ("Ekstra".equals(s)) return 31;
        return 21;
    }

    public static float browserMenuTextSp(Context ctx) {
        String s = browserMenuIconSize(ctx);
        if ("Kecil".equals(s)) return 10.0f;
        if ("Besar".equals(s)) return 12.0f;
        if ("Ekstra".equals(s)) return 12.5f;
        return 11.0f;
    }

    public static int browserMenuPadVDp(Context ctx) {
        String s = browserMenuIconSize(ctx);
        if ("Kecil".equals(s)) return 7;
        if ("Besar".equals(s)) return 12;
        if ("Ekstra".equals(s)) return 14;
        return 10;
    }

    public static int browserMenuColumns(Context ctx) {
        return getInt(ctx, "brUiMenuCols", 4);
    }

    public static void setBrowserMenuColumns(Context ctx, int cols) {
        putInt(ctx, "brUiMenuCols", Math.max(3, Math.min(5, cols)));
    }

    public static boolean browserMenuShowUblockCard(Context ctx) {
        return getBool(ctx, "brUiMenuUblockCard", true);
    }

    public static void setBrowserMenuShowUblockCard(Context ctx, boolean v) {
        putBool(ctx, "brUiMenuUblockCard", v);
    }

    public static java.util.List<String> parseToolList(String raw) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) return out;
        for (String p : raw.split(",")) {
            String s = p.trim();
            if (!s.isEmpty() && !out.contains(s)) out.add(s);
        }
        return out;
    }

    public static String joinToolList(java.util.List<String> list) {
        if (list == null || list.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i));
        }
        return sb.toString();
    }

    public static boolean confirmBeforeExit(Context ctx) { return getBool(ctx, "confirmExit", true); }
    public static void setConfirmBeforeExit(Context ctx, boolean v) { putBool(ctx, "confirmExit", v); }

    public static boolean homeShowLogo(Context ctx) { return getBool(ctx, "hmShowLogo", false); }
    public static void setHomeShowLogo(Context ctx, boolean v) { putBool(ctx, "hmShowLogo", v); }

    public static String homeCustomTitle(Context ctx) { return getStr(ctx, "hmTitle", ""); }
    public static void setHomeCustomTitle(Context ctx, String v) { putStr(ctx, "hmTitle", v == null ? "" : v.trim()); }

    public static boolean homeShowStatusPill(Context ctx) { return getBool(ctx, "hmStatusPill", false); }
    public static void setHomeShowStatusPill(Context ctx, boolean v) { putBool(ctx, "hmStatusPill", v); }

    public static boolean homeShowSearchBar(Context ctx) { return getBool(ctx, "hmSearchBar", false); }
    public static void setHomeShowSearchBar(Context ctx, boolean v) { putBool(ctx, "hmSearchBar", v); }

    public static String homeSearchBarStyle(Context ctx) { return getStr(ctx, "hmSearchStyle", "Kapsul"); }
    public static void setHomeSearchBarStyle(Context ctx, String v) { putStr(ctx, "hmSearchStyle", v); }

    public static boolean homeShowShortcuts(Context ctx) { return getBool(ctx, "hmShortcuts", true); }
    public static void setHomeShowShortcuts(Context ctx, boolean v) { putBool(ctx, "hmShortcuts", v); }

    public static boolean homeShowShortcutsTitle(Context ctx) { return getBool(ctx, "hmShortcutsTitle", true); }
    public static void setHomeShowShortcutsTitle(Context ctx, boolean v) { putBool(ctx, "hmShortcutsTitle", v); }

    public static int homeShortcutColumns(Context ctx) { return getInt(ctx, "hmCols", 5); }
    public static void setHomeShortcutColumns(Context ctx, int cols) { putInt(ctx, "hmCols", Math.max(3, Math.min(6, cols))); }

    public static String homeShortcutIconSize(Context ctx) { return getStr(ctx, "hmIconSize", "Kecil"); }
    public static void setHomeShortcutIconSize(Context ctx, String v) { putStr(ctx, "hmIconSize", v); }

    public static int homeShortcutIconDp(Context ctx) {
        String s = homeShortcutIconSize(ctx);
        if ("Kecil".equals(s)) return 52;
        if ("Besar".equals(s)) return 68;
        if ("Ekstra".equals(s)) return 76;
        return 60;
    }

    public static String homeShortcutIconShape(Context ctx) { return getStr(ctx, "hmIconShape", "Kotak"); }
    public static void setHomeShortcutIconShape(Context ctx, String v) { putStr(ctx, "hmIconShape", v); }

    public static int homeShortcutCornerDp(Context ctx, int sizeDp) {
        String s = homeShortcutIconShape(ctx);
        if ("Bulat".equals(s)) return sizeDp / 2;
        if ("Kotak".equals(s)) return 6;
        return 14;
    }

    public static boolean homeShowShortcutLabels(Context ctx) { return getBool(ctx, "hmLabels", true); }
    public static void setHomeShowShortcutLabels(Context ctx, boolean v) { putBool(ctx, "hmLabels", v); }

    public static boolean homeShowQuickActions(Context ctx) { return getBool(ctx, "hmQuickAct", false); }
    public static void setHomeShowQuickActions(Context ctx, boolean v) { putBool(ctx, "hmQuickAct", v); }

    public static boolean homeShowBookmarks(Context ctx) { return getBool(ctx, "hmBookmarks", false); }
    public static void setHomeShowBookmarks(Context ctx, boolean v) { putBool(ctx, "hmBookmarks", v); }

    public static boolean homeShowHistory(Context ctx) { return getBool(ctx, "hmHistory", false); }
    public static void setHomeShowHistory(Context ctx, boolean v) { putBool(ctx, "hmHistory", v); }

    public static String homeWallpaperMode(Context ctx) { return getStr(ctx, "hmWpMode", "Tema"); }
    public static void setHomeWallpaperMode(Context ctx, String v) { putStr(ctx, "hmWpMode", v); }

    public static String homeWallpaperPath(Context ctx) { return getStr(ctx, "hmWpPath", ""); }
    public static void setHomeWallpaperPath(Context ctx, String v) { putStr(ctx, "hmWpPath", v == null ? "" : v); }

    public static int homeWallpaperDim(Context ctx) { return getInt(ctx, "hmWpDim", 55); }
    public static void setHomeWallpaperDim(Context ctx, int pct) { putInt(ctx, "hmWpDim", Math.max(0, Math.min(85, pct))); }

    public static void resetBrowserUi(Context ctx) {
        prefs(ctx).edit()
                .putString("brUiAddrPos", "Bawah")
                .putString("brUiAddrStyle", "Kapsul")
                .putString("brUiAddrSize", "Normal")
                .putString("brUiDockSize", "Besar")
                .putBoolean("brUiTabStrip", false)
                .putBoolean("brUiDock1Enabled", true)
                .putString("brUiAddrQuick", "Mati")
                .putBoolean("brUiProgBar", true)
                .putBoolean("brUiAddrEng", true)
                .putBoolean("brUiAddrShield", true)
                .putBoolean("brUiAddrReload", true)
                .putString("brUiDock1", DEFAULT_DOCK1_TOOLS)
                .putString("brUiDock2Mode", "Mati")
                .putString("brUiDock2", "back,forward,reload,add_home,bookmark,new_tab")
                .putString("brUiDock2Size", "Normal")
                .putString("brUiMenuTools", DEFAULT_BROWSER_MENU_TOOLS)
                .putString("brUiMenuIconSize", "Besar")
                .putInt("brUiMenuCols", 4)
                .putBoolean("brUiMenuUblockCard", true)
                .putBoolean("hmShowLogo", false)
                .putString("hmTitle", "")
                .putBoolean("hmStatusPill", false)
                .putBoolean("hmSearchBar", false)
                .putString("hmSearchStyle", "Kapsul")
                .putBoolean("hmShortcuts", true)
                .putBoolean("hmShortcutsTitle", true)
                .putInt("hmCols", 5)
                .putString("hmIconSize", "Kecil")
                .putString("hmIconShape", "Kotak")
                .putBoolean("hmLabels", true)
                .putBoolean("hmQuickAct", false)
                .putBoolean("hmBookmarks", false)
                .putBoolean("hmHistory", false)
                .putString("hmWpMode", "Tema")
                .putInt("hmWpDim", 55)
                .apply();
    }

    public static String buildSearchUrl(Context ctx, String query) {
        String encoded;
        try {
            encoded = java.net.URLEncoder.encode(query, "UTF-8");
        } catch (Exception e) {
            encoded = query;
        }
        String eng = browserSearchEngine(ctx);
        if ("DuckDuckGo".equals(eng)) return "https://duckduckgo.com/?q=" + encoded;
        if ("Brave".equals(eng)) return "https://search.brave.com/search?q=" + encoded;
        if ("Bing".equals(eng)) return "https://www.bing.com/search?q=" + encoded;
        if ("Startpage".equals(eng)) return "https://www.startpage.com/sp/search?query=" + encoded;
        if ("Yandex".equals(eng)) return "https://yandex.com/search/?text=" + encoded;
        if ("Yahoo".equals(eng)) return "https://search.yahoo.com/search?p=" + encoded;
        if ("Ecosia".equals(eng)) return "https://www.ecosia.org/search?q=" + encoded;
        return "https://www.google.com/search?q=" + encoded;
    }
}
