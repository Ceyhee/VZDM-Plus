package com.vzdm.plus;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Modular folder-based Settings view.
 * Root displays clean category folders (no single giant scroll list).
 * Tapping a folder opens only that category, including a full live-preview Appearance customizer.
 */
public final class SettingsView {
    public enum Folder {
        ROOT,
        BROWSER,
        BROWSER_PRIVACY,
        BROWSER_UI,
        BROWSER_HOME,
        PLAYER,
        DOWNLOAD,
        ENGINE,
        NETWORK,
        APPEARANCE,
        NOTIFY_BEHAVIOR,
        DATA_SYSTEM
    }

    private final Activity act;
    private final Runnable onThemeChanged;
    private final Runnable onNavigateHome;
    private final Runnable onOpenUblock;
    private final Runnable onBrowserUiChanged;
    private final Runnable onPickWallpaper;
    private final Runnable onBackupExport;
    private final Runnable onBackupImport;
    private Runnable onFolderChanged;
    private final LinearLayout root;
    private final LinearLayout subHeader;
    private final LinearLayout previewHost;
    private final ScrollView scroll;
    private final LinearLayout content;
    private LinearLayout cardGroup;
    private Folder currentFolder = Folder.ROOT;
    private Folder lastRenderedFolder = null;
    private static int uiSubTab = 0;       // 0=Tema & Warna, 1=Toolbar & Menu, 2=Beranda, 3=Kartu Unduhan
    private static int previewMode = 0;    // 0=Beranda, 1=Menu CC, 2=Unduhan
    private static boolean previewExpanded = true;
    private static int browserSubTab = 0;  // 0=Umum & Pencarian, 1=Privasi, uBlock & DNS
    private String rootSearchQuery = "";
    private Bitmap cachedPreviewWp = null;
    private String cachedPreviewWpPath = "";

    public SettingsView(Activity activity, Runnable onThemeChanged, Runnable onNavigateHome, Runnable onOpenUblock) {
        this(activity, onThemeChanged, onNavigateHome, onOpenUblock, null, null);
    }

    public SettingsView(Activity activity, Runnable onThemeChanged, Runnable onNavigateHome,
                        Runnable onOpenUblock, Runnable onBrowserUiChanged, Runnable onPickWallpaper) {
        this(activity, onThemeChanged, onNavigateHome, onOpenUblock, onBrowserUiChanged, onPickWallpaper, null, null);
    }

    public SettingsView(Activity activity, Runnable onThemeChanged, Runnable onNavigateHome,
                        Runnable onOpenUblock, Runnable onBrowserUiChanged, Runnable onPickWallpaper,
                        Runnable onBackupExport, Runnable onBackupImport) {
        this.act = activity;
        this.onThemeChanged = onThemeChanged;
        this.onNavigateHome = onNavigateHome;
        this.onOpenUblock = onOpenUblock;
        this.onBrowserUiChanged = onBrowserUiChanged;
        this.onPickWallpaper = onPickWallpaper;
        this.onBackupExport = onBackupExport;
        this.onBackupImport = onBackupImport;

        this.root = new LinearLayout(activity);
        this.root.setOrientation(LinearLayout.VERTICAL);

        this.subHeader = new LinearLayout(activity);
        this.subHeader.setOrientation(LinearLayout.HORIZONTAL);
        this.subHeader.setGravity(Gravity.CENTER_VERTICAL);
        this.subHeader.setVisibility(View.GONE);
        this.root.addView(this.subHeader);

        this.previewHost = new LinearLayout(activity);
        this.previewHost.setOrientation(LinearLayout.VERTICAL);
        this.previewHost.setVisibility(View.GONE);
        this.root.addView(this.previewHost, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        this.scroll = new ScrollView(activity);
        this.scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        this.content = new LinearLayout(activity);
        this.content.setOrientation(LinearLayout.VERTICAL);
        this.scroll.addView(this.content);
        this.root.addView(this.scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        render();
    }

    public View view() {
        return this.root;
    }

    public Folder currentFolder() {
        return this.currentFolder;
    }

    public void setOnFolderChanged(Runnable cb) {
        this.onFolderChanged = cb;
    }

    public boolean navigateBack() {
        if (this.currentFolder != Folder.ROOT) {
            this.currentFolder = Folder.ROOT;
            render();
            return true;
        }
        return false;
    }

    public void openFolder(Folder folder) {
        if (folder == Folder.BROWSER_UI) {
            this.currentFolder = Folder.APPEARANCE;
            this.uiSubTab = 1;
            this.previewMode = 0;
        } else if (folder == Folder.BROWSER_HOME) {
            this.currentFolder = Folder.APPEARANCE;
            this.uiSubTab = 2;
            this.previewMode = 0;
        } else if (folder == Folder.BROWSER_PRIVACY) {
            this.currentFolder = Folder.BROWSER;
            this.browserSubTab = 1;
        } else if (folder == Folder.ENGINE || folder == Folder.NETWORK || folder == Folder.NOTIFY_BEHAVIOR) {
            this.currentFolder = Folder.DOWNLOAD;
        } else {
            this.currentFolder = folder != null ? folder : Folder.ROOT;
        }
        render();
    }

    public void render() {
        final boolean sameFolder = (this.currentFolder == this.lastRenderedFolder);
        final int savedScrollY = (sameFolder && this.scroll != null) ? this.scroll.getScrollY() : 0;
        this.lastRenderedFolder = this.currentFolder;

        int hMargin = Ui.dp(act, Ui.screenMarginDp(act));
        this.root.setBackgroundColor(Ui.bg(act));
        this.content.removeAllViews();
        this.content.setPadding(hMargin, Ui.dp(act, 6), hMargin, Ui.dp(act, 28));
        this.cardGroup = null;

        if (this.currentFolder == Folder.ROOT) {
            this.subHeader.setVisibility(View.GONE);
            this.previewHost.removeAllViews();
            this.previewHost.setVisibility(View.GONE);
            renderRootFolders();
            if (this.onFolderChanged != null) this.onFolderChanged.run();
            if (this.scroll != null) this.scroll.post(() -> this.scroll.scrollTo(0, savedScrollY));
            return;
        }

        renderSubHeader(titleFor(this.currentFolder));
        if (this.currentFolder == Folder.APPEARANCE) {
            renderStickyUiPreviewHost(hMargin);
        } else {
            this.previewHost.removeAllViews();
            this.previewHost.setVisibility(View.GONE);
        }
        if (this.onFolderChanged != null) this.onFolderChanged.run();
        switch (this.currentFolder) {
            case BROWSER:
                renderUnifiedBrowserFolder();
                break;
            case PLAYER:
                renderPlayerFolder();
                break;
            case DOWNLOAD:
                renderUnifiedDownloadFolder();
                break;
            case APPEARANCE:
                renderUnifiedAppearanceHub();
                break;
            case DATA_SYSTEM:
                renderDataFolder();
                break;
            default:
                renderRootFolders();
                break;
        }
        if (this.scroll != null) {
            this.scroll.post(() -> this.scroll.scrollTo(0, savedScrollY));
        }
    }

    private String titleFor(Folder f) {
        switch (f) {
            case APPEARANCE:
            case BROWSER_UI:
            case BROWSER_HOME:
                return "Tampilan, UI & Tata Letak";
            case BROWSER:
            case BROWSER_PRIVACY:
                return "Browser & Privasi";
            case PLAYER:
                return "VZDM Player";
            case DOWNLOAD:
            case ENGINE:
            case NETWORK:
            case NOTIFY_BEHAVIOR:
                return "Unduhan, Engine & Notifikasi";
            case DATA_SYSTEM:
                return "Cadangkan & Sistem";
            default:
                return "Setelan";
        }
    }

    private void renderSubHeader(String title) {
        int hMargin = Ui.dp(act, Ui.screenMarginDp(act));
        this.subHeader.removeAllViews();
        this.subHeader.setVisibility(View.VISIBLE);
        this.subHeader.setPadding(hMargin, Ui.dp(act, 8), hMargin, Ui.dp(act, 6));

        LinearLayout backBtn = Ui.iconButton(act, Icons.Kind.BACK, 18, Ui.text(act), Ui.cardAlt(act), Ui.smallRadius(act));
        backBtn.setOnClickListener(v -> navigateBack());
        this.subHeader.addView(backBtn, new LinearLayout.LayoutParams(Ui.dp(act, 38), Ui.dp(act, 38)));

        TextView tv = Ui.text(act, title, 17.5f, Ui.text(act), true);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setPadding(Ui.dp(act, 12), 0, 0, 0);
        this.subHeader.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
    }

    private void renderRootFolders() {
        // 0. Quick Settings Search Bar
        LinearLayout searchWrap = new LinearLayout(act);
        searchWrap.setOrientation(LinearLayout.HORIZONTAL);
        searchWrap.setGravity(Gravity.CENTER_VERTICAL);
        searchWrap.setBackground(Ui.outlined(Ui.card(act), Ui.border(act), 1, 18, act));
        searchWrap.setPadding(Ui.dp(act, 12), Ui.dp(act, 4), Ui.dp(act, 8), Ui.dp(act, 4));
        searchWrap.addView(Icons.view(act, Icons.Kind.SEARCH, 16, Ui.muted(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));

        final EditText searchEt = new EditText(act);
        searchEt.setHint("Cari setelan (tema, dock, menu, uBlock, backup...)");
        searchEt.setText(rootSearchQuery);
        searchEt.setSelection(rootSearchQuery.length());
        searchEt.setTextColor(Ui.text(act));
        searchEt.setHintTextColor(Ui.muted(act));
        searchEt.setTextSize(Ui.sp(act, 13.0f));
        searchEt.setSingleLine(true);
        searchEt.setBackground(null);
        searchEt.setPadding(Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 6), Ui.dp(act, 8));
        searchWrap.addView(searchEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        final LinearLayout clearBtn = Ui.iconButton(act, Icons.Kind.CLOSE, 13, Ui.muted(act), Color.TRANSPARENT, 12);
        clearBtn.setVisibility(rootSearchQuery.isEmpty() ? View.GONE : View.VISIBLE);
        clearBtn.setOnClickListener(v -> {
            rootSearchQuery = "";
            searchEt.setText("");
        });
        searchWrap.addView(clearBtn, new LinearLayout.LayoutParams(Ui.dp(act, 28), Ui.dp(act, 28)));

        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swLp.bottomMargin = Ui.dp(act, 10);
        this.content.addView(searchWrap, swLp);

        final LinearLayout bodyList = new LinearLayout(act);
        bodyList.setOrientation(LinearLayout.VERTICAL);
        this.content.addView(bodyList);

        final Runnable paintRootBody = () -> {
            bodyList.removeAllViews();
            String q = rootSearchQuery.trim().toLowerCase(Locale.US);
            if (!q.isEmpty()) {
                renderRootSearchResults(bodyList, q);
                return;
            }

            // Concise 6-hub Settings layout (all UI/UX customization unified into #1!)
            String accLabel = Settings.customAccentHex(act).isEmpty() ? Settings.accentName(act) : Settings.customAccentHex(act);
            int d1Count = Settings.parseToolList(Settings.browserDock1ToolsRaw(act)).size();
            String uiHubSub = Settings.themeName(act) + " · " + accLabel
                    + " · Bilah " + Settings.browserAddressBarPos(act)
                    + " · Dock " + d1Count + " · " + Settings.homeShortcutColumns(act) + " kolom";
            folderItemInto(bodyList, Icons.Kind.PALETTE, "Tampilan, UI & Tata Letak",
                    uiHubSub + " · Pratinjau Live", () -> {
                        this.currentFolder = Folder.APPEARANCE;
                        render();
                    });

            String brSub = Settings.browserSearchEngine(act)
                    + (Settings.browserUblockEnabled(act) ? " · uBlock" : "")
                    + ("Mati".equals(Settings.browserDohMode(act)) ? "" : (" · DoH " + Settings.browserDohProvider(act)))
                    + " · " + Settings.browserExternalAppMode(act);
            folderItemInto(bodyList, Icons.Kind.GLOBE, "Browser & Privasi", brSub, () -> {
                this.currentFolder = Folder.BROWSER;
                render();
            });

            String plFilter = Settings.playerFilterPreset(act);
            String plSub = Settings.playerInterceptMode(act)
                    + " · " + Settings.playerDefaultSpeed(act)
                    + " · " + Settings.playerAspectMode(act)
                    + ("Normal".equals(plFilter) ? "" : (" · " + plFilter));
            folderItemInto(bodyList, Icons.Kind.VIDEO, "VZDM Player", plSub, () -> {
                this.currentFolder = Folder.PLAYER;
                render();
            });

            String dlSub = Settings.defaultThreads(act) + " thread · "
                    + Settings.maxConcurrent(act) + " paralel · "
                    + (Settings.wifiOnly(act) ? "Khusus WiFi" : "Semua jaringan")
                    + (Settings.notifyComplete(act) ? " · Notifikasi" : "");
            folderItemInto(bodyList, Icons.Kind.DOWNLOAD, "Unduhan, Engine & Notifikasi", dlSub, () -> {
                this.currentFolder = Folder.DOWNLOAD;
                render();
            });

            folderItemInto(bodyList, Icons.Kind.SHARE, "Cadangkan & Preset Default",
                    "Ekspor 100+ kustomisasi UI, beranda, bookmark & unduhan (.json)", () -> {
                        if (this.onBackupExport != null) this.onBackupExport.run();
                    });

            String dataSub = "Pulihkan cadangan"
                    + (Settings.autoCategorize(act) ? " · Kategori" : "")
                    + (Settings.autoSha256(act) ? " · SHA-256" : "") + " · v5.1+";
            folderItemInto(bodyList, Icons.Kind.INFO, "Data, Pulihkan & Sistem", dataSub, () -> {
                this.currentFolder = Folder.DATA_SYSTEM;
                render();
            });
        };

        paintRootBody.run();
        searchEt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                rootSearchQuery = s != null ? s.toString() : "";
                clearBtn.setVisibility(rootSearchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                paintRootBody.run();
            }
        });
    }

    private void renderRootSearchResults(LinearLayout dst, String q) {
        int hits = 0;
        hits += maybeSearchHit(dst, q, Icons.Kind.PALETTE, "Tema, Warna & Aksen",
                "AMOLED, warna toolbar, bilah alamat, kartu, sudut & skala UI",
                "tema amoled warna aksen hex toolbar dock latar kartu sudut skala teks gelap terang",
                () -> { uiSubTab = 0; previewMode = 0; currentFolder = Folder.APPEARANCE; render(); });
        hits += maybeSearchHit(dst, q, Icons.Kind.SLIDERS, "Toolbar, Dock & Menu Pusat Kontrol",
                "Posisi bilah alamat, Dock 1/2/3 drag, atur menu browser iOS Control Center",
                "toolbar dock bilah alamat searchbar menu browser control center kolom ikon drag tab strip",
                () -> { uiSubTab = 1; previewMode = 1; currentFolder = Folder.APPEARANCE; render(); });
        hits += maybeSearchHit(dst, q, Icons.Kind.HOME, "Beranda, Logo, Pintasan & Wallpaper",
                "Logo VZDM+, judul beranda, grid pintasan 2x2, pulihkan pintasan, wallpaper",
                "beranda home logo judul nama pintasan shortcut folder kolom wallpaper latar gambar",
                () -> { uiSubTab = 2; previewMode = 0; currentFolder = Folder.APPEARANCE; render(); });
        hits += maybeSearchHit(dst, q, Icons.Kind.DOWNLOAD, "Gaya Kartu & Progress Unduhan",
                "Segmen progress bar, tinggi bar, ikon berkas, tag mode",
                "kartu unduhan progress segmen bar ikon format badge",
                () -> { uiSubTab = 3; previewMode = 2; currentFolder = Folder.APPEARANCE; render(); });
        hits += maybeSearchHit(dst, q, Icons.Kind.GLOBE, "Umum Browser, Pencarian & Aplikasi Eksternal",
                "Mesin pencari, saran pencarian, buka di aplikasi, tab, media sniffer",
                "browser mesin pencari google duckduckgo saran autocomplete aplikasi eksternal youtube shopee tab media sniffer",
                () -> { browserSubTab = 0; currentFolder = Folder.BROWSER; render(); });
        hits += maybeSearchHit(dst, q, Icons.Kind.SHIELD, "Privasi, uBlock Origin, Popup & DoH",
                "uBlock, blokir munculan, ETP, HTTPS-Only, DNS over HTTPS, hapus data",
                "privasi ublock blokir iklan popup munculan etp https cookie dns doh cloudflare adguard hapus data",
                () -> { browserSubTab = 1; currentFolder = Folder.BROWSER; render(); });
        hits += maybeSearchHit(dst, q, Icons.Kind.VIDEO, "VZDM Player & Filter Video",
                "Saran fullscreen, kecepatan, rasio, preset filter warna, audio boost",
                "player video stream fullscreen kecepatan speed filter warna vivid anime audio boost pip",
                () -> { currentFolder = Folder.PLAYER; render(); });
        hits += maybeSearchHit(dst, q, Icons.Kind.ENGINE, "Unduhan, Engine, Jaringan & Notifikasi",
                "Folder simpan, thread, batas kecepatan, WiFi, SSL, konfirmasi & notifikasi",
                "unduhan download folder thread paralel speed kecepatan engine work stealing http wifi ssl user agent notifikasi konfirmasi keluar",
                () -> { currentFolder = Folder.DOWNLOAD; render(); });
        hits += maybeSearchHit(dst, q, Icons.Kind.SHARE, "Cadangkan & Ekspor Preset Default (.json)",
                "Ekspor seluruh kustomisasi VZDM+, beranda, bookmark & unduhan",
                "cadangkan backup ekspor export preset default json salin",
                () -> { if (this.onBackupExport != null) this.onBackupExport.run(); });
        hits += maybeSearchHit(dst, q, Icons.Kind.INFO, "Pulihkan Cadangan, Cache & Info Sistem",
                "Impor cadangan .json, SHA-256, kategori subfolder, bersihkan cache",
                "pulihkan restore impor import cache sha256 kategori sistem versi",
                () -> { currentFolder = Folder.DATA_SYSTEM; render(); });

        if (hits == 0) {
            TextView emp = Ui.text(act, "Tidak ada setelan yang cocok untuk \"" + rootSearchQuery.trim() + "\"",
                    13.0f, Ui.muted(act), false);
            emp.setPadding(Ui.dp(act, 4), Ui.dp(act, 14), 0, 0);
            dst.addView(emp);
        }
    }

    private int maybeSearchHit(LinearLayout dst, String q, Icons.Kind icon, String title, String sub,
                               String keywords, Runnable onClick) {
        String hay = (title + " " + sub + " " + keywords).toLowerCase(Locale.US);
        if (!hay.contains(q)) return 0;
        folderItemInto(dst, icon, title, sub, onClick);
        return 1;
    }

    private void folderItemInto(LinearLayout parent, Icons.Kind icon, String title, String summary, Runnable onClick) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.ripple(act, Ui.cardDrawable(act)));
        card.setPadding(Ui.padH(act), Ui.padV(act), Ui.padH(act), Ui.padV(act));

        LinearLayout iconBox = new LinearLayout(act);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(Ui.rounded(Ui.accentSoft(act), 14, act));
        ImageView iv = Icons.view(act, icon, 20, Ui.accent(act));
        iconBox.addView(iv, new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));
        card.addView(iconBox, new LinearLayout.LayoutParams(Ui.dp(act, 42), Ui.dp(act, 42)));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(act, 12), 0, Ui.dp(act, 8), 0);
        TextView ttl = Ui.text(act, title, 14.5f, Ui.text(act), true);
        ttl.setSingleLine(true);
        ttl.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(ttl);
        TextView sum = Ui.text(act, summary, 11.5f, Ui.muted(act), false);
        sum.setSingleLine(true);
        sum.setEllipsize(TextUtils.TruncateAt.END);
        sum.setPadding(0, Ui.dp(act, 2), 0, 0);
        col.addView(sum);
        card.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        card.addView(Icons.view(act, Icons.Kind.CHEVRON_RIGHT, 16, Ui.muted(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));
        card.setOnClickListener(v -> onClick.run());

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(act, 8);
        parent.addView(card, lp);
    }

    private void rootCategoryHeader(String title, boolean addTopGap) {
        TextView tv = Ui.text(act, title, 11.0f, Ui.muted(act), true);
        tv.setPadding(Ui.dp(act, 4), Ui.dp(act, addTopGap ? 14 : 4), 0, Ui.dp(act, 7));
        this.content.addView(tv);
    }

    private void folderItem(Icons.Kind icon, String title, String summary, Folder target) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.cardDrawable(act));
        card.setPadding(Ui.padH(act), Ui.padV(act), Ui.padH(act), Ui.padV(act));

        LinearLayout iconBox = new LinearLayout(act);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(Ui.rounded(Ui.accentSoft(act), Ui.smallRadius(act), act));
        ImageView iv = Icons.view(act, icon, 20, Ui.accent(act));
        iconBox.addView(iv, new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));
        card.addView(iconBox, new LinearLayout.LayoutParams(Ui.dp(act, 42), Ui.dp(act, 42)));

        LinearLayout textCol = new LinearLayout(act);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setPadding(Ui.dp(act, 14), 0, Ui.dp(act, 8), 0);
        textCol.addView(Ui.text(act, title, 15.0f, Ui.text(act), true));
        TextView sub = Ui.text(act, summary, 12.0f, Ui.muted(act), false);
        sub.setMaxLines(1);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        sub.setPadding(0, Ui.dp(act, 2), 0, 0);
        textCol.addView(sub);
        card.addView(textCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        ImageView chev = Icons.view(act, Icons.Kind.CHEVRON_RIGHT, 18, Ui.muted(act));
        card.addView(chev, new LinearLayout.LayoutParams(Ui.dp(act, 18), Ui.dp(act, 18)));

        card.setOnClickListener(v -> openFolder(target));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(act, 10);
        this.content.addView(card, lp);
    }

    // === Folder 0A: Umum Browser ===
    private void renderBrowserGeneralFolder() {
        groupLabel("Pencarian & Saran");
        beginGroup();
        searchEngineSettingRow();
        boolean suggestOn = Settings.browserSearchSuggestions(act);
        switchRow("Saran pencarian (autocomplete)",
                "Tampilkan saran pencarian otomatis saat mengetik di bilah alamat & beranda",
                suggestOn, v -> {
                    Settings.setBrowserSearchSuggestions(act, v);
                    render();
                });
        if (suggestOn) {
            switchRow("Saran pencarian di Tab Privat",
                    "Izinkan permintaan saran online saat menggunakan mode penyamaran",
                    Settings.browserSearchSuggestionsPrivate(act),
                    v -> Settings.setBrowserSearchSuggestionsPrivate(act, v));
            chipSetting("Jumlah saran maksimal", Settings.SEARCH_SUGGEST_MAX_OPTS,
                    String.valueOf(Settings.browserSearchSuggestMax(act)), val -> {
                        Settings.setBrowserSearchSuggestMax(act, parseInt(val, 6));
                        render();
                    });
        }
        switchRow("Saran dari riwayat & bookmark",
                "Cocokkan situs tersimpan secara lokal saat mengetik alamat",
                Settings.browserSearchSuggestLocal(act),
                v -> Settings.setBrowserSearchSuggestLocal(act, v));

        groupLabel("Tautan Aplikasi Eksternal");
        beginGroup();
        choiceRow("Buka tautan di aplikasi eksternal",
                "Deteksi otomatis aplikasi (YouTube, Shopee, dll.) via banner, ikon bilah alamat, & Menu Browser tanpa lompat tiba-tiba",
                Settings.browserExternalAppMode(act),
                Arrays.asList(Settings.EXTERNAL_APP_MODES),
                s -> Settings.setBrowserExternalAppMode(act, s));

        groupLabel("Navigasi & Halaman");
        beginGroup();
        textRow("URL beranda kustom", "Kosongkan untuk beranda VZDM+",
                Settings.browserHomeUrl(act), false,
                s -> Settings.setBrowserHomeUrl(act, s));
        switchRow("Mode desktop default", "Buka tab baru dalam tampilan desktop",
                Settings.browserDesktopDefault(act), v -> Settings.setBrowserDesktopDefault(act, v));
        switchRow("Simpan riwayat", "Catat situs yang dikunjungi di tab normal",
                Settings.browserSaveHistory(act), v -> Settings.setBrowserSaveHistory(act, v));

        groupLabel("Tab & Navigasi Kembali");
        beginGroup();
        choiceRow("Saat tekan Kembali di awal tab", "Atur aksi jika halaman tidak bisa mundur lagi",
                Settings.browserTabBackAction(act),
                Arrays.asList(Settings.TAB_BACK_MODES),
                s -> Settings.setBrowserTabBackAction(act, s));
        switchRow("Lindungi tab terakhir", "Cegah tab halaman terakhir tertutup tidak sengaja",
                Settings.browserKeepLastTab(act), v -> Settings.setBrowserKeepLastTab(act, v));
        choiceRow("Posisi tab baru", "Lokasi tab saat membuka tautan di tab baru",
                Settings.browserNewTabPos(act),
                Arrays.asList(Settings.NEW_TAB_POS_MODES),
                s -> Settings.setBrowserNewTabPos(act, s));
        switchRow("Beralih otomatis ke tab baru", "Langsung pindah saat membuka tautan di tab baru",
                Settings.browserSwitchToNewTab(act), v -> Settings.setBrowserSwitchToNewTab(act, v));
        choiceRow("Setelah menutup tab, kembali ke", "Tab tujuan saat tab aktif ditutup",
                Settings.browserCloseTabReturn(act),
                Arrays.asList(Settings.CLOSE_TAB_RETURN_MODES),
                s -> Settings.setBrowserCloseTabReturn(act, s));

        groupLabel("Konten & Tampilan Web");
        beginGroup();
        switchRow("JavaScript", "Jalankan skrip halaman web",
                Settings.browserJavascript(act), v -> {
                    Settings.setBrowserJavascript(act, v);
                    BrowserEngine.get(act).applyRuntimeSettings();
                });
        switchRow("Paksa zoom", "Izinkan cubit-zoom di semua situs",
                Settings.browserForceZoom(act), v -> {
                    Settings.setBrowserForceZoom(act, v);
                    BrowserEngine.get(act).applyRuntimeSettings();
                });
        chipSetting("Tema situs web", Settings.WEB_THEME_MODES, Settings.browserWebTheme(act), val -> {
            Settings.setBrowserWebTheme(act, val);
            BrowserEngine.get(act).applyRuntimeSettings();
            render();
        });
        chipSetting("Ukuran teks web", Settings.WEB_FONT_SCALES, Settings.browserWebFontScale(act), val -> {
            Settings.setBrowserWebFontScale(act, val);
            BrowserEngine.get(act).applyRuntimeSettings();
            render();
        });
        switchRow("Putar media otomatis", "Izinkan video/audio berputar otomatis",
                Settings.browserAutoPlayMedia(act), v -> Settings.setBrowserAutoPlayMedia(act, v));

        groupLabel("Deteksi Media & Integrasi Unduhan");
        beginGroup();
        switchRow("Tangkap unduhan otomatis", "Arahkan unduhan browser ke engine VZDM+",
                Settings.browserInterceptDownloads(act), v -> Settings.setBrowserInterceptDownloads(act, v));
        switchRow("Tombol mengambang deteksi media",
                "Tampilkan tombol apung (bisa digeser & disembunyikan). Menu → Media tetap mendeteksi meski mati",
                Settings.browserMediaFloatButton(act), v -> {
                    Settings.setBrowserMediaFloatButton(act, v);
                    notifyBrowserUiChange();
                });
        switchRow("Deteksi media otomatis di latar",
                "Pindai video, HLS & gambar HD otomatis saat halaman dimuat",
                Settings.browserMediaSniffer(act), v -> {
                    Settings.setBrowserMediaSniffer(act, v);
                    BrowserEngine.get(act).pushHelperConfig();
                    notifyBrowserUiChange();
                });
        chipSetting("Pratinjau deteksi media", Settings.MEDIA_PREVIEW_MODES,
                Settings.browserMediaPreviewMode(act), val -> {
                    Settings.setBrowserMediaPreviewMode(act, val);
                    render();
                });
    }

    private void searchEngineSettingRow() {
        String curEng = Settings.browserSearchEngine(act);
        LinearLayout row = rowBase("Mesin pencari", Settings.searchEngineTagline(curEng));

        LinearLayout pill = new LinearLayout(act);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(Ui.rounded(Ui.accentSoft(act), 10, act));
        pill.setPadding(Ui.dp(act, 8), Ui.dp(act, 5), Ui.dp(act, 10), Ui.dp(act, 5));
        pill.addView(Icons.searchEngineLogoView(act, curEng, 18),
                new LinearLayout.LayoutParams(Ui.dp(act, 18), Ui.dp(act, 18)));
        TextView tv = Ui.text(act, curEng, 12.0f, Ui.accent(act), true);
        tv.setSingleLine(true);
        tv.setIncludeFontPadding(false);
        tv.setPadding(Ui.dp(act, 6), 0, 0, 0);
        pill.addView(tv, Ui.wrapParams());

        LinearLayout.LayoutParams plp = Ui.wrapParams();
        plp.leftMargin = Ui.dp(act, 8);
        row.addView(pill, plp);

        row.setOnClickListener(v -> BrowserView.showSearchEnginePicker(act, () -> {
            notifyBrowserUiChange();
            render();
        }));
    }

    // === Folder 0B: Privasi, uBlock & DNS ===
    private void renderBrowserPrivacyFolder() {
        groupLabel("Pemblokir Iklan & Munculan");
        beginGroup();
        switchRow("uBlock Origin", "Pemblokir iklan & pelacak bawaan Firefox",
                Settings.browserUblockEnabled(act), v -> {
                    Settings.setBrowserUblockEnabled(act, v);
                    BrowserEngine.get(act).applyRuntimeSettings();
                });
        actionRow("Dashboard uBlock Origin", "Atur filter, aturan kustom, dan daftar putih", () -> {
            if (this.onOpenUblock != null) {
                this.onOpenUblock.run();
            }
        });
        switchRow("Blokir munculan", "Tahan popup dan tampilkan banner kontrol",
                Settings.browserBlockPopups(act), v -> {
                    Settings.setBrowserBlockPopups(act, v);
                    BrowserEngine.get(act).applyRuntimeSettings();
                });
        switchRow("Blokir redirect iklan", "Tahan pengalihan situs iklan & shortener",
                Settings.browserBlockAdRedirects(act), v -> {
                    Settings.setBrowserBlockAdRedirects(act, v);
                    BrowserEngine.get(act).applyRuntimeSettings();
                });
        List<String> wl = BrowserStore.get(act).whitelistedHosts();
        actionRow("Daftar putih munculan",
                wl.isEmpty() ? "Tidak ada situs" : (wl.size() + " situs diizinkan"),
                this::showPopupWhitelistSheet);

        groupLabel("Privasi & Pelacakan");
        beginGroup();
        chipSetting("Tracking Protection", Settings.ETP_MODES, Settings.browserEtpMode(act), val -> {
            Settings.setBrowserEtpMode(act, val);
            BrowserEngine.get(act).applyRuntimeSettings();
            render();
        });
        chipSetting("Mode HTTPS-Only", Settings.HTTPS_ONLY_MODES, Settings.browserHttpsOnly(act), val -> {
            Settings.setBrowserHttpsOnly(act, val);
            BrowserEngine.get(act).applyRuntimeSettings();
            render();
        });
        switchRow("Do Not Track / GPC", "Kirim sinyal privasi global ke situs",
                Settings.browserDnt(act), v -> {
                    Settings.setBrowserDnt(act, v);
                    BrowserEngine.get(act).applyRuntimeSettings();
                });
        choiceRow("Kebijakan cookie", "Isolasi pelacak lintas situs",
                Settings.browserCookieMode(act),
                Arrays.asList(Settings.COOKIE_MODES),
                s -> {
                    Settings.setBrowserCookieMode(act, s);
                    BrowserEngine.get(act).applyRuntimeSettings();
                });

        groupLabel("DNS over HTTPS (DoH)");
        beginGroup();
        String dohMode = Settings.browserDohMode(act);
        chipSetting("Mode DNS over HTTPS", Settings.DOH_MODES, dohMode, val -> {
            Settings.setBrowserDohMode(act, val);
            BrowserEngine.get(act).applyRuntimeSettings();
            render();
        });
        if (!"Mati".equals(dohMode)) {
            String curProv = Settings.browserDohProvider(act);
            choiceRow("Penyedia DNS", Settings.resolveDohUrl(act),
                    curProv,
                    Arrays.asList(Settings.DOH_PROVIDERS),
                    s -> {
                        Settings.setBrowserDohProvider(act, s);
                        BrowserEngine.get(act).applyRuntimeSettings();
                    });
            if ("Kustom".equals(curProv)) {
                textRow("URL DoH kustom", "Endpoint https://.../dns-query",
                        Settings.browserDohCustomUrl(act), false,
                        s -> {
                            if (!s.isEmpty() && !s.startsWith("https://")) {
                                toast("URL DoH harus diawali https://");
                                return;
                            }
                            Settings.setBrowserDohCustomUrl(act, s);
                            BrowserEngine.get(act).applyRuntimeSettings();
                        });
            }
            switchRow("Pilih otomatis DoH", "Biarkan Firefox memilih resolver terbaik",
                    Settings.browserDohAutoSelect(act), v -> {
                        Settings.setBrowserDohAutoSelect(act, v);
                        BrowserEngine.get(act).applyRuntimeSettings();
                    });
            textRow("Domain dikecualikan", "Pisahkan koma (mis. localhost, local)",
                    Settings.browserDohExcludedDomains(act), false,
                    s -> {
                        Settings.setBrowserDohExcludedDomains(act, s);
                        BrowserEngine.get(act).applyRuntimeSettings();
                    });
        }

        groupLabel("Data Penjelajahan");
        beginGroup();
        actionRow("Hapus data browser", "Pilih tab, riwayat, cookie, cache, atau data situs", () ->
                AppDialog.browserDataPicker(
                        act,
                        "Hapus data browser",
                        "Pilih data penjelajahan yang ingin dihapus",
                        "Hapus",
                        Settings.browserLastClearMask(act),
                        true,
                        mask -> {
                            Settings.setBrowserLastClearMask(act, mask);
                            BrowserEngine.get(act).clearBrowserData(mask, true, () -> {
                                toast("Data browser terpilih dibersihkan");
                                render();
                            });
                        }));
        boolean clearExit = Settings.browserClearOnExit(act);
        switchRow("Hapus data saat keluar", "Bersihkan data penjelajahan otomatis saat keluar",
                clearExit, v -> {
                    Settings.setBrowserClearOnExit(act, v);
                    render();
                });
        if (clearExit) {
            int exitCount = Settings.countClearFlags(Settings.browserClearOnExitMask(act));
            actionRow("Data dihapus saat keluar",
                    exitCount + " kategori dipilih", () ->
                            AppDialog.browserDataPicker(
                                    act,
                                    "Data dihapus saat keluar",
                                    "Otomatis dibersihkan saat keluar dari VZDM+",
                                    "Simpan",
                                    Settings.browserClearOnExitMask(act),
                                    false,
                                    mask -> {
                                        Settings.setBrowserClearOnExitMask(act, mask);
                                        toast("Pilihan hapus saat keluar disimpan");
                                        render();
                                    }));
        }
    }

    private void showPopupWhitelistSheet() {
        List<String> hosts = BrowserStore.get(act).whitelistedHosts();
        LinearLayout sheet = AppDialog.sheet(act, "Daftar putih munculan",
                hosts.isEmpty() ? "Belum ada situs diizinkan" : "Ketuk situs untuk menghapus izin");
        final Dialog[] dlgRef = new Dialog[1];

        if (!hosts.isEmpty()) {
            LinearLayout box = new LinearLayout(act);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(0, Ui.dp(act, 10), 0, 0);
            int smallR = Ui.smallRadius(act);
            for (final String host : hosts) {
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(Ui.ripple(act, Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act)));
                row.setPadding(Ui.dp(act, 12), Ui.dp(act, 11), Ui.dp(act, 10), Ui.dp(act, 11));
                row.addView(Icons.view(act, Icons.Kind.GLOBE, 16, Ui.accent(act)),
                        new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));
                TextView tv = Ui.text(act, host, 13.5f, Ui.text(act), false);
                tv.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 8), 0);
                row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
                row.addView(Icons.view(act, Icons.Kind.DELETE, 16, Ui.danger(act)),
                        new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));
                row.setOnClickListener(v -> {
                    BrowserStore.get(act).removePopupHost(host);
                    BrowserEngine.get(act).pushHelperConfig();
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    render();
                    toast("Dihapus: " + host);
                });
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = Ui.dp(act, 7);
                box.addView(row, rlp);
            }
            sheet.addView(box);
        }

        Button close = AppDialog.secondaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    // === Folder 0C: Tata Letak & 2-Dock Toolbar ===
    private void renderBrowserUiFolder() {
        groupLabel("Dock 1 · Bilah Alamat (Searchbar)");
        beginGroup();
        chipSetting("Posisi bilah alamat", Settings.ADDRESS_BAR_POS, Settings.browserAddressBarPos(act), val -> {
            Settings.setBrowserAddressBarPos(act, val);
            notifyBrowserUiChange();
        });
        chipSetting("Gaya bilah alamat", Settings.ADDRESS_BAR_STYLES, Settings.browserAddressBarStyle(act), val -> {
            Settings.setBrowserAddressBarStyle(act, val);
            notifyBrowserUiChange();
        });
        chipSetting("Ukuran bilah alamat", Settings.BAR_SIZES, Settings.browserAddrBarSize(act), val -> {
            Settings.setBrowserAddrBarSize(act, val);
            notifyBrowserUiChange();
        });
        chipSetting("Tombol cepat bilah alamat (+ · Tab · Menu)", Settings.ADDR_QUICK_MODES, Settings.browserAddrQuickBtnsMode(act), val -> {
            Settings.setBrowserAddrQuickBtnsMode(act, val);
            notifyBrowserUiChange();
        });
        switchRow("Ikon mesin pencari", "Tampilkan tombol ganti mesin pencari di kiri searchbar",
                Settings.browserAddrShowEngine(act), v -> {
                    Settings.setBrowserAddrShowEngine(act, v);
                    notifyBrowserUiChange();
                });
        switchRow("Ikon perisai & gembok", "Tampilkan indikator HTTPS / uBlock di searchbar",
                Settings.browserAddrShowShield(act), v -> {
                    Settings.setBrowserAddrShowShield(act, v);
                    notifyBrowserUiChange();
                });
        switchRow("Tombol muat ulang", "Tampilkan ikon muat ulang / berhenti di kanan searchbar",
                Settings.browserAddrShowReload(act), v -> {
                    Settings.setBrowserAddrShowReload(act, v);
                    notifyBrowserUiChange();
                });

        groupLabel("Dock 2 · Toolbar Aksi Utama");
        beginGroup();
        boolean dock1On = Settings.browserDock1Enabled(act);
        switchRow("Tampilkan Dock 2", "Baris tombol aksi cepat di bawah bilah alamat",
                dock1On, v -> {
                    Settings.setBrowserDock1Enabled(act, v);
                    notifyBrowserUiChange();
                });
        if (dock1On) {
            chipSetting("Ukuran Dock 2", Settings.BAR_SIZES, Settings.browserDockSize(act), val -> {
                Settings.setBrowserDockSize(act, val);
                notifyBrowserUiChange();
            });
            actionRow("Atur tombol Dock 2",
                    summarizeToolbarList(Settings.browserDock1ToolsRaw(act)),
                    () -> showDockCustomizerSheet(true));
        }

        groupLabel("Dock 3 · Toolbar Tambahan (Terpisah)");
        beginGroup();
        String d2Mode = Settings.browserDock2Mode(act);
        chipSetting("Posisi Dock Tambahan", Settings.DOCK2_MODES, d2Mode, val -> {
            Settings.setBrowserDock2Mode(act, val);
            notifyBrowserUiChange();
        });
        if (!"Mati".equals(d2Mode)) {
            chipSetting("Ukuran tombol Dock Tambahan", Settings.BAR_SIZES, Settings.browserDock2Size(act), val -> {
                Settings.setBrowserDock2Size(act, val);
                notifyBrowserUiChange();
            });
            actionRow("Atur tombol Dock Tambahan",
                    summarizeToolbarList(Settings.browserDock2ToolsRaw(act)),
                    () -> showDockCustomizerSheet(false));
        }

        groupLabel("Menu Browser (Dapat Diedit)");
        beginGroup();
        chipSetting("Ukuran ikon menu", Settings.MENU_ICON_SIZES, Settings.browserMenuIconSize(act), val -> {
            Settings.setBrowserMenuIconSize(act, val);
            notifyBrowserUiChange();
        });
        chipSetting("Jumlah kolom menu", Settings.MENU_COLS, String.valueOf(Settings.browserMenuColumns(act)), val -> {
            Settings.setBrowserMenuColumns(act, parseInt(val, 4));
            notifyBrowserUiChange();
        });
        switchRow("Kartu uBlock di menu", "Tampilkan kartu cepat uBlock & munculan di atas menu",
                Settings.browserMenuShowUblockCard(act), v -> {
                    Settings.setBrowserMenuShowUblockCard(act, v);
                    notifyBrowserUiChange();
                });
        int menuBtnCount = Settings.parseToolList(Settings.browserMenuToolsRaw(act)).size();
        actionRow("Atur tombol Menu Browser",
                menuBtnCount + " tombol aktif · " + Settings.browserMenuColumns(act) + " kolom · Ikon " + Settings.browserMenuIconSize(act),
                () -> BrowserView.showMenuCustomizerSheet(act, this::notifyBrowserUiChange));

        groupLabel("Elemen & Skala UI");
        beginGroup();
        switchRow("Baris tab cepat", "Tampilkan strip tab [Tab x] di bagian atas",
                Settings.browserShowTabStrip(act), v -> {
                    Settings.setBrowserShowTabStrip(act, v);
                    notifyBrowserUiChange();
                });
        switchRow("Garis progres halaman", "Tampilkan garis pemuatan tipis",
                Settings.browserShowProgressBar(act), v -> {
                    Settings.setBrowserShowProgressBar(act, v);
                    notifyBrowserUiChange();
                });
        chipSetting("Skala UI Global", Settings.UI_SCALES, Settings.uiScaleName(act), val -> {
            Settings.setUiScaleName(act, val);
            notifyThemeChange();
        });
        actionRow("Reset tata letak & dock", "Kembalikan 2 dock & bilah alamat ke standar", () -> {
            Settings.resetBrowserUi(act);
            notifyBrowserUiChange();
            toast("Tata letak & dock direset");
        });
    }

    private String summarizeToolbarList(String raw) {
        List<String> list = Settings.parseToolList(raw);
        if (list.isEmpty()) return "Kosong (tidak ada tombol)";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(" · ");
            sb.append(Settings.toolbarActionLabel(list.get(i)));
        }
        return sb.toString();
    }

    private void showDockCustomizerSheet(final boolean isDock1) {
        final List<String> selected = new ArrayList<>(Settings.parseToolList(
                isDock1 ? Settings.browserDock1ToolsRaw(act) : Settings.browserDock2ToolsRaw(act)));
        final String title = isDock1 ? "Atur Dock Utama" : "Atur Dock Tambahan";
        final int maxSlots = 6;
        LinearLayout sheet = AppDialog.sheet(act, title,
                "Tahan & geser ikon untuk urutkan · Maksimal " + maxSlots + " tombol");

        final LinearLayout activeBox = new LinearLayout(act);
        activeBox.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout catalogBox = new LinearLayout(act);
        catalogBox.setOrientation(LinearLayout.VERTICAL);

        final Runnable[] repaint = new Runnable[1];
        repaint[0] = () -> {
            activeBox.removeAllViews();
            catalogBox.removeAllViews();
            int smallR = Ui.smallRadius(act);

            TextView actHdr = Ui.text(act, "PRATINJAU DOCK (" + selected.size() + "/" + maxSlots + ") · TAHAN & GESER",
                    10.5f, Ui.accent(act), true);
            actHdr.setPadding(0, Ui.dp(act, 10), 0, Ui.dp(act, 6));
            activeBox.addView(actHdr);

            if (selected.isEmpty()) {
                TextView empty = Ui.text(act, "Belum ada tombol. Ketuk tombol di bawah untuk menambahkan.",
                        12.0f, Ui.muted(act), false);
                empty.setPadding(0, Ui.dp(act, 4), 0, Ui.dp(act, 8));
                activeBox.addView(empty);
            } else {
                LinearLayout dockPreview = new LinearLayout(act);
                dockPreview.setOrientation(LinearLayout.HORIZONTAL);
                dockPreview.setGravity(Gravity.CENTER_VERTICAL);
                dockPreview.setBackground(Ui.outlined(Ui.toolbarBg(act), Ui.border(act), 1, 18, act));
                dockPreview.setPadding(Ui.dp(act, 6), Ui.dp(act, 8), Ui.dp(act, 6), Ui.dp(act, 8));

                for (int i = 0; i < selected.size(); i++) {
                    final String aid = selected.get(i);
                    FrameLayout slotWrap = new FrameLayout(act);

                    LinearLayout slot = new LinearLayout(act);
                    slot.setOrientation(LinearLayout.VERTICAL);
                    slot.setGravity(Gravity.CENTER);
                    slot.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 14, act));
                    slot.setPadding(Ui.dp(act, 2), Ui.dp(act, 8), Ui.dp(act, 2), Ui.dp(act, 6));
                    slot.addView(Icons.view(act, BrowserView.menuActionIcon(aid), 17, Ui.accent(act)),
                            new LinearLayout.LayoutParams(Ui.dp(act, 17), Ui.dp(act, 17)));
                    TextView shortLbl = Ui.text(act, Settings.toolbarActionLabel(aid), 9.0f, Ui.text(act), true);
                    shortLbl.setSingleLine(true);
                    shortLbl.setEllipsize(TextUtils.TruncateAt.END);
                    shortLbl.setGravity(Gravity.CENTER);
                    shortLbl.setPadding(Ui.dp(act, 2), Ui.dp(act, 3), Ui.dp(act, 2), 0);
                    slot.addView(shortLbl, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                    FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    slp.setMargins(0, Ui.dp(act, 4), Ui.dp(act, 2), 0);
                    slotWrap.addView(slot, slp);

                    LinearLayout rmBadge = new LinearLayout(act);
                    rmBadge.setGravity(Gravity.CENTER);
                    rmBadge.setBackground(Ui.outlined(Ui.danger(act), Ui.toolbarBg(act), 1, 9, act));
                    rmBadge.addView(Icons.view(act, Icons.Kind.CLOSE, 9, Color.WHITE),
                            new LinearLayout.LayoutParams(Ui.dp(act, 9), Ui.dp(act, 9)));
                    rmBadge.setOnClickListener(v -> {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        selected.remove(aid);
                        repaint[0].run();
                    });
                    FrameLayout.LayoutParams rblp = new FrameLayout.LayoutParams(Ui.dp(act, 18), Ui.dp(act, 18));
                    rblp.gravity = Gravity.TOP | Gravity.END;
                    slotWrap.addView(rmBadge, rblp);

                    slot.setOnLongClickListener(v -> {
                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        slotWrap.setAlpha(0.35f);
                        ClipData cd = ClipData.newPlainText("vzdm_dock_tool", aid);
                        View.DragShadowBuilder shadow = new View.DragShadowBuilder(slot);
                        boolean ok = Build.VERSION.SDK_INT >= 24
                                ? v.startDragAndDrop(cd, shadow, aid, 0)
                                : v.startDrag(cd, shadow, aid, 0);
                        if (!ok) slotWrap.setAlpha(1f);
                        return true;
                    });
                    slotWrap.setOnDragListener((v, ev) -> {
                        Object local = ev.getLocalState();
                        if (!(local instanceof String)) return false;
                        String draggedId = (String) local;
                        switch (ev.getAction()) {
                            case DragEvent.ACTION_DRAG_STARTED:
                                return true;
                            case DragEvent.ACTION_DRAG_ENTERED:
                                if (!draggedId.equals(aid)) {
                                    slot.setBackground(Ui.outlined(Ui.accentSoft(act), Ui.accent(act), 2, 14, act));
                                    slot.setScaleX(1.06f);
                                    slot.setScaleY(1.06f);
                                }
                                return true;
                            case DragEvent.ACTION_DRAG_EXITED:
                                slot.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 14, act));
                                slot.setScaleX(1f);
                                slot.setScaleY(1f);
                                return true;
                            case DragEvent.ACTION_DROP:
                                slot.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 14, act));
                                slot.setScaleX(1f);
                                slot.setScaleY(1f);
                                int from = selected.indexOf(draggedId);
                                int to = selected.indexOf(aid);
                                if (from >= 0 && to >= 0 && from != to) {
                                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                                    String moved = selected.remove(from);
                                    selected.add(to, moved);
                                    repaint[0].run();
                                }
                                return true;
                            case DragEvent.ACTION_DRAG_ENDED:
                                slotWrap.setAlpha(1f);
                                slot.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 14, act));
                                slot.setScaleX(1f);
                                slot.setScaleY(1f);
                                return true;
                            default:
                                return true;
                        }
                    });

                    LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                    if (i > 0) wlp.leftMargin = Ui.dp(act, 4);
                    dockPreview.addView(slotWrap, wlp);
                }
                activeBox.addView(dockPreview);
            }

            TextView catHdr = Ui.text(act, "TAMBAH TOMBOL", 10.5f, Ui.muted(act), true);
            catHdr.setPadding(0, Ui.dp(act, 12), 0, Ui.dp(act, 6));
            catalogBox.addView(catHdr);

            List<String> avail = new ArrayList<>();
            for (String id : Settings.TOOLBAR_ACTION_IDS) {
                if (!selected.contains(id)) avail.add(id);
            }
            for (int i = 0; i < avail.size(); i += 2) {
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                for (int c = 0; c < 2; c++) {
                    int idx = i + c;
                    if (idx < avail.size()) {
                        final String aid = avail.get(idx);
                        LinearLayout chip = new LinearLayout(act);
                        chip.setOrientation(LinearLayout.HORIZONTAL);
                        chip.setGravity(Gravity.CENTER_VERTICAL);
                        chip.setBackground(Ui.ripple(act, Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act)));
                        chip.setPadding(Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 9), Ui.dp(act, 8));
                        chip.addView(Icons.view(act, BrowserView.menuActionIcon(aid), 14, Ui.accent(act)),
                                new LinearLayout.LayoutParams(Ui.dp(act, 14), Ui.dp(act, 14)));
                        TextView ct = Ui.text(act, Settings.toolbarActionLabel(aid), 11.5f, Ui.text(act), false);
                        ct.setSingleLine(true);
                        ct.setEllipsize(TextUtils.TruncateAt.END);
                        ct.setPadding(Ui.dp(act, 7), 0, Ui.dp(act, 4), 0);
                        chip.addView(ct, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
                        chip.addView(Icons.view(act, Icons.Kind.ADD, 13, Ui.accent(act)),
                                new LinearLayout.LayoutParams(Ui.dp(act, 13), Ui.dp(act, 13)));
                        chip.setOnClickListener(v -> {
                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                            if (selected.size() >= maxSlots) {
                                toast("Maksimal " + maxSlots + " tombol per dock");
                                return;
                            }
                            selected.add(aid);
                            repaint[0].run();
                        });
                        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                        if (c > 0) clp.leftMargin = Ui.dp(act, 6);
                        row.addView(chip, clp);
                    } else {
                        row.addView(new View(act), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
                    }
                }
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = Ui.dp(act, 6);
                catalogBox.addView(row, rlp);
            }
        };
        repaint[0].run();

        sheet.addView(activeBox);
        sheet.addView(catalogBox);

        Button resetBtn = AppDialog.secondaryButton(act, "Default");
        Button saveBtn = AppDialog.primaryButton(act, "Simpan");
        sheet.addView(AppDialog.buttonRow(act, resetBtn, saveBtn));
        final Dialog dlg = AppDialog.show(act, sheet, true);
        resetBtn.setOnClickListener(v -> {
            selected.clear();
            selected.addAll(Settings.parseToolList(
                    isDock1 ? Settings.DEFAULT_DOCK1_TOOLS : "back,forward,reload,add_home,bookmark,new_tab"));
            repaint[0].run();
        });
        saveBtn.setOnClickListener(v -> {
            if (isDock1 && selected.isEmpty()) {
                toast("Dock utama minimal memiliki 1 tombol");
                return;
            }
            String joined = Settings.joinToolList(selected);
            if (isDock1) {
                Settings.setBrowserDock1ToolsRaw(act, joined);
            } else {
                Settings.setBrowserDock2ToolsRaw(act, joined);
            }
            dlg.dismiss();
            notifyBrowserUiChange();
            toast("Tombol dock diperbarui");
        });
    }

    // === Folder 0D: Beranda & Pintasan ===
    private void renderBrowserHomeFolder() {
        groupLabel("Elemen Halaman Utama");
        beginGroup();
        switchRow("Tampilkan logo", "Logo VZDM+ di atas halaman utama",
                Settings.homeShowLogo(act), v -> {
                    Settings.setHomeShowLogo(act, v);
                    notifyBrowserUiChange();
                });
        textRow("Judul beranda", "Kosongkan untuk menyembunyikan judul",
                Settings.homeCustomTitle(act), false, s -> {
                    Settings.setHomeCustomTitle(act, s);
                    notifyBrowserUiChange();
                });
        switchRow("Pil status proteksi", "Tampilkan status uBlock & blokir munculan",
                Settings.homeShowStatusPill(act), v -> {
                    Settings.setHomeShowStatusPill(act, v);
                    notifyBrowserUiChange();
                });
        switchRow("Kotak cari tengah", "Kotak pencarian langsung di halaman utama",
                Settings.homeShowSearchBar(act), v -> {
                    Settings.setHomeShowSearchBar(act, v);
                    notifyBrowserUiChange();
                });
        if (Settings.homeShowSearchBar(act)) {
            chipSetting("Gaya kotak cari", Settings.SEARCH_BAR_STYLES, Settings.homeSearchBarStyle(act), val -> {
                Settings.setHomeSearchBarStyle(act, val);
                notifyBrowserUiChange();
            });
        }
        switchRow("Baris aksi cepat", "Pintasan Bookmark, Riwayat, uBlock, Tata letak",
                Settings.homeShowQuickActions(act), v -> {
                    Settings.setHomeShowQuickActions(act, v);
                    notifyBrowserUiChange();
                });
        switchRow("Daftar bookmark", "Tampilkan bookmark tersimpan di beranda",
                Settings.homeShowBookmarks(act), v -> {
                    Settings.setHomeShowBookmarks(act, v);
                    notifyBrowserUiChange();
                });
        switchRow("Riwayat terakhir", "Tampilkan situs terakhir dikunjungi",
                Settings.homeShowHistory(act), v -> {
                    Settings.setHomeShowHistory(act, v);
                    notifyBrowserUiChange();
                });

        groupLabel("Pintasan & Folder 2x2");
        beginGroup();
        int savedHomeCount = BrowserStore.get(act).homeNodes().size();
        switchRow("Grid pintasan & folder",
                savedHomeCount + " item tersimpan · Tampilkan ikon situs dan folder 2x2 di beranda",
                Settings.homeShowShortcuts(act), v -> {
                    Settings.setHomeShowShortcuts(act, v);
                    notifyBrowserUiChange();
                });
        if (Settings.homeShowShortcuts(act)) {
            switchRow("Judul bagian 'Pintasan'", "Tampilkan atau sembunyikan tulisan PINTASAN di atas grid",
                    Settings.homeShowShortcutsTitle(act), v -> {
                        Settings.setHomeShowShortcutsTitle(act, v);
                        notifyBrowserUiChange();
                    });
            chipSetting("Jumlah kolom", Settings.SHORTCUT_COLS,
                    String.valueOf(Settings.homeShortcutColumns(act)), val -> {
                        Settings.setHomeShortcutColumns(act, parseInt(val, 5));
                        notifyBrowserUiChange();
                    });
            chipSetting("Ukuran ikon", Settings.ICON_SIZES, Settings.homeShortcutIconSize(act), val -> {
                Settings.setHomeShortcutIconSize(act, val);
                notifyBrowserUiChange();
            });
            chipSetting("Bentuk ikon", Settings.ICON_SHAPES, Settings.homeShortcutIconShape(act), val -> {
                Settings.setHomeShortcutIconShape(act, val);
                notifyBrowserUiChange();
            });
            switchRow("Label nama pintasan", "Tampilkan nama situs di bawah ikon",
                    Settings.homeShowShortcutLabels(act), v -> {
                        Settings.setHomeShowShortcutLabels(act, v);
                        notifyBrowserUiChange();
                    });
        }
        actionRow("Pulihkan pintasan bawaan",
                "Tambahkan kembali pintasan standar tanpa menghapus pintasan milik Anda", () -> {
                    int added = BrowserStore.get(act).restoreDefaultShortcuts();
                    Settings.setHomeShowShortcuts(act, true);
                    notifyBrowserUiChange();
                    toast(added > 0 ? (added + " pintasan bawaan dipulihkan") : "Semua pintasan bawaan sudah tersedia");
                });

        groupLabel("Wallpaper Halaman Utama");
        beginGroup();
        String wpMode = Settings.homeWallpaperMode(act);
        chipSetting("Mode latar", Settings.WALLPAPER_MODES, wpMode, val -> {
            Settings.setHomeWallpaperMode(act, val);
            notifyBrowserUiChange();
        });
        String wpPath = Settings.homeWallpaperPath(act);
        actionRow("Pilih gambar dari galeri",
                wpPath.isEmpty() ? "Belum ada gambar dipilih" : "Gambar kustom tersimpan", () -> {
                    if (this.onPickWallpaper != null) {
                        this.onPickWallpaper.run();
                    }
                });
        if ("Gambar".equals(wpMode)) {
            chipSetting("Redup latar", new String[]{"0%", "25%", "45%", "65%", "80%"},
                    Settings.homeWallpaperDim(act) + "%", val -> {
                        Settings.setHomeWallpaperDim(act, parseInt(val.replace("%", ""), 45));
                        notifyBrowserUiChange();
                    });
        }
    }

    // === Folder 0C: VZDM Player ===
    private void renderPlayerFolder() {
        groupLabel("Pemutaran Streaming");
        beginGroup();
        switchRow("Sarankan VZDM Player saat fullscreen",
                "Tampilkan tombol putar otomatis saat menonton video layar penuh",
                Settings.playerSuggestOnFullscreen(act), v -> Settings.setPlayerSuggestOnFullscreen(act, v));
        chipSetting("Buka di VZDM Player", Settings.PLAYER_INTERCEPT_MODES, Settings.playerInterceptMode(act), val -> {
            Settings.setPlayerInterceptMode(act, val);
            render();
        });
        chipSetting("Kecepatan default", Settings.PLAYER_SPEEDS,
                Settings.playerDefaultSpeed(act), val -> {
                    Settings.setPlayerDefaultSpeed(act, val);
                    render();
                });
        chipSetting("Rasio layar", Settings.PLAYER_ASPECTS, Settings.playerAspectMode(act), val -> {
            Settings.setPlayerAspectMode(act, val);
            render();
        });
        chipSetting("Langkah lompat", Settings.PLAYER_SEEK_STEPS,
                Settings.playerSeekStepSec(act) + " dtk", val -> {
                    Settings.setPlayerSeekStepSec(act, parseInt(val.split(" ")[0], 10));
                    render();
                });
        chipSetting("Orientasi layar", Settings.PLAYER_ORIENTATIONS, Settings.playerOrientation(act), val -> {
            Settings.setPlayerOrientation(act, val);
            render();
        });

        groupLabel("Filter Video & Audio");
        beginGroup();
        chipSetting("Filter video default", Settings.PLAYER_FILTER_PRESETS,
                Settings.playerFilterPreset(act), val -> {
                    Settings.setPlayerFilterPreset(act, val);
                    render();
                });
        chipSetting("Penguat audio default", Settings.PLAYER_AUDIO_BOOSTS,
                Settings.playerAudioBoostPct(act) + "%", val -> {
                    Settings.setPlayerAudioBoostPct(act, parseInt(val.replace("%", "").trim(), 100));
                    render();
                });
        actionRow("Reset filter video", "Kembalikan kecerahan, kontras, saturasi & cahaya biru ke Normal", () -> {
            Settings.resetPlayerFilters(act);
            render();
            toast("Filter video direset ke Normal");
        });

        groupLabel("Kontrol & Perilaku");
        beginGroup();
        switchRow("Gestur kecerahan & volume", "Geser kiri kecerahan, geser kanan volume",
                Settings.playerGesturesBrightVol(act), v -> Settings.setPlayerGesturesBrightVol(act, v));
        switchRow("Gestur geser & ketuk ganda", "Geser horizontal atau ketuk ganda lompat waktu",
                Settings.playerGestureSeek(act), v -> Settings.setPlayerGestureSeek(act, v));
        switchRow("Ingat posisi putar", "Lanjutkan video dari menit terakhir",
                Settings.playerRememberPosition(act), v -> Settings.setPlayerRememberPosition(act, v));
        switchRow("Ulangi otomatis (Loop)", "Putar ulang video saat selesai",
                Settings.playerLoop(act), v -> Settings.setPlayerLoop(act, v));
        switchRow("Layar tetap menyala", "Cegah layar tidur saat menonton",
                Settings.playerKeepScreenOn(act), v -> Settings.setPlayerKeepScreenOn(act, v));
        switchRow("Auto Picture-in-Picture", "Masuk jendela kecil saat keluar aplikasi",
                Settings.playerAutoPip(act), v -> Settings.setPlayerAutoPip(act, v));
        actionRow("Hapus riwayat posisi putar", "Reset posisi lanjut semua video", () -> {
            Settings.clearPlaybackPositions(act);
            toast("Riwayat posisi putar dibersihkan");
        });
    }

    // === Folder 1: Unduhan ===
    private void renderDownloadFolder() {
        beginGroup();
        choiceRow("Koneksi default", "Jumlah thread per file",
                String.valueOf(Settings.defaultThreads(act)),
                Arrays.asList("1", "2", "4", "8", "16", "32"),
                s -> Settings.setDefaultThreads(act, Integer.parseInt(s)));
        choiceRow("Unduhan paralel", "Antrean FIFO sesuai urutan ditambahkan",
                String.valueOf(Settings.maxConcurrent(act)),
                Arrays.asList("1", "2", "3", "4", "5"),
                s -> {
                    Settings.setMaxConcurrent(act, Integer.parseInt(s));
                    DownloadEngine.get(act).pump();
                });
        textRow("Batas kecepatan", "KB/s (0 = tanpa batas)",
                String.valueOf(Settings.speedLimitKbps(act)), true,
                s -> Settings.setSpeedLimitKbps(act, parseInt(s, 0)));
        choiceRow("Ukuran chunk", "Otomatis mengikuti work-stealing",
                Settings.chunkSizeMb(act) == 0 ? "Otomatis" : Settings.chunkSizeMb(act) + " MB",
                Arrays.asList("Otomatis", "1 MB", "2 MB", "4 MB", "8 MB", "16 MB"),
                s -> Settings.setChunkSizeMb(act, s.equals("Otomatis") ? 0 : Integer.parseInt(s.split(" ")[0])));
        textRow("Folder simpan", "Subfolder di dalam Download",
                Settings.subfolder(act), false,
                s -> Settings.setSubfolder(act, s));
    }

    // === Folder 2: Engine ===
    private void renderEngineFolder() {
        beginGroup();
        switchRow("Work-stealing dinamis", "Bagi ulang chunk lambat otomatis",
                Settings.workStealing(act), v -> Settings.setWorkStealing(act, v));
        switchRow("Adaptif anti-429", "Turunkan koneksi saat dibatasi server",
                Settings.adaptiveConcurrency(act), v -> Settings.setAdaptiveConcurrency(act, v));
        switchRow("HTTP/1.1 multi-TCP", "Soket TCP terpisah per thread",
                Settings.http11MultiTcp(act), v -> Settings.setHttp11MultiTcp(act, v));
        switchRow("Auto-Referer 403", "Sisipkan Referer asal saat ditolak",
                Settings.autoReferer(act), v -> Settings.setAutoReferer(act, v));
        choiceRow("Percobaan ulang", "Retry otomatis per chunk",
                String.valueOf(Settings.retryCount(act)),
                Arrays.asList("0", "1", "3", "5", "10", "20"),
                s -> Settings.setRetryCount(act, Integer.parseInt(s)));
        choiceRow("Timeout", "Batas tunggu respons server",
                Settings.timeoutSeconds(act) + " dtk",
                Arrays.asList("10 dtk", "15 dtk", "30 dtk", "60 dtk", "120 dtk"),
                s -> Settings.setTimeoutSeconds(act, Integer.parseInt(s.split(" ")[0])));
    }

    // === Folder 3: Jaringan ===
    private void renderNetworkFolder() {
        beginGroup();
        switchRow("Khusus WiFi", "Jeda otomatis saat WiFi putus",
                Settings.wifiOnly(act), v -> {
                    Settings.setWifiOnly(act, v);
                    DownloadEngine.get(act).onNetworkStateChanged();
                });
        switchRow("Auto-resume jaringan", "Lanjut otomatis saat koneksi kembali",
                Settings.autoResumeNetwork(act), v -> Settings.setAutoResumeNetwork(act, v));
        switchRow("Lewati verifikasi SSL unduhan", "Cegah gagal 'hostname not verified' & sertifikat mirror",
                Settings.ignoreSslErrors(act), v -> {
                    Settings.setIgnoreSslErrors(act, v);
                    HttpCore.ignoreSslErrors = v;
                });
        textRow("User-Agent", "Kosongkan untuk standar",
                Settings.customUserAgent(act), false,
                s -> Settings.setCustomUserAgent(act, s));
    }

    // === Unified Hub 1: Tampilan, UI, Tata Letak, Toolbar, Menu & Beranda + Sticky Live Preview ===

    private void renderStickyUiPreviewHost(int hMargin) {
        this.previewHost.removeAllViews();
        this.previewHost.setVisibility(View.VISIBLE);
        this.previewHost.setPadding(hMargin, Ui.dp(act, 2), hMargin, Ui.dp(act, 6));

        // Header strip: "PRATINJAU LIVE" + 3 mode pills + Collapse/Expand button
        LinearLayout topStrip = new LinearLayout(act);
        topStrip.setOrientation(LinearLayout.HORIZONTAL);
        topStrip.setGravity(Gravity.CENTER_VERTICAL);
        topStrip.setPadding(Ui.dp(act, 2), 0, Ui.dp(act, 2), Ui.dp(act, previewExpanded ? 6 : 2));

        String[] pModes = {"Beranda", "Menu CC", "Unduhan"};
        for (int i = 0; i < pModes.length; i++) {
            final int mIdx = i;
            boolean sel = (previewMode == mIdx);
            TextView pill = Ui.text(act, pModes[i], 11.0f, sel ? Ui.onAccent(act) : Ui.muted(act), sel);
            pill.setSingleLine(true);
            pill.setIncludeFontPadding(false);
            pill.setBackground(Ui.ripple(act, Ui.outlined(
                    sel ? Ui.accent(act) : Ui.cardAlt(act),
                    sel ? Ui.accent(act) : Ui.border(act), 1, 14, act)));
            pill.setPadding(Ui.dp(act, 10), Ui.dp(act, 5), Ui.dp(act, 10), Ui.dp(act, 5));
            pill.setOnClickListener(v -> {
                previewMode = mIdx;
                previewExpanded = true;
                renderStickyUiPreviewHost(hMargin);
            });
            LinearLayout.LayoutParams plp = Ui.wrapParams();
            if (i > 0) plp.leftMargin = Ui.dp(act, 6);
            topStrip.addView(pill, plp);
        }

        topStrip.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1.0f));

        LinearLayout toggleBtn = new LinearLayout(act);
        toggleBtn.setOrientation(LinearLayout.HORIZONTAL);
        toggleBtn.setGravity(Gravity.CENTER_VERTICAL);
        toggleBtn.setBackground(Ui.ripple(act, Ui.rounded(Ui.cardAlt(act), 14, act)));
        toggleBtn.setPadding(Ui.dp(act, 9), Ui.dp(act, 5), Ui.dp(act, 8), Ui.dp(act, 5));
        TextView tLbl = Ui.text(act, previewExpanded ? "Tutup" : "Pratinjau", 10.5f, Ui.text(act), true);
        tLbl.setSingleLine(true);
        tLbl.setIncludeFontPadding(false);
        toggleBtn.addView(tLbl, Ui.wrapParams());
        ImageView chv = Icons.view(act, previewExpanded ? Icons.Kind.CHEVRON_UP : Icons.Kind.CHEVRON_DOWN, 12, Ui.muted(act));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(act, 12), Ui.dp(act, 12));
        clp.leftMargin = Ui.dp(act, 3);
        toggleBtn.addView(chv, clp);
        toggleBtn.setOnClickListener(v -> {
            previewExpanded = !previewExpanded;
            renderStickyUiPreviewHost(hMargin);
        });
        topStrip.addView(toggleBtn, Ui.wrapParams());
        this.previewHost.addView(topStrip);

        if (previewExpanded) {
            if (previewMode == 0) {
                this.previewHost.addView(buildMiniBrowserHomePreview());
            } else if (previewMode == 1) {
                this.previewHost.addView(buildMiniControlCenterPreview());
            } else {
                this.previewHost.addView(buildMiniDownloadCardPreview());
            }
        }

        // Subtle separator below sticky preview
        View sep = new View(act);
        sep.setBackgroundColor(Ui.border(act));
        LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 1));
        sepLp.topMargin = Ui.dp(act, 6);
        this.previewHost.addView(sep, sepLp);
    }

    private View buildMiniBrowserHomePreview() {
        int tbBg = Ui.toolbarBg(act);
        int tbPill = Ui.toolbarPillBg(act);
        int tbIcon = Ui.toolbarIcon(act);
        int tbMuted = Ui.toolbarMuted(act);
        int tbBorder = Ui.toolbarBorder(act);
        int accent = Ui.accent(act);
        int appBg = Ui.bg(act);
        int cardFill = Ui.card(act);
        int cardBorder = Ui.border(act);

        boolean bottomAddr = "Bawah".equals(Settings.browserAddressBarPos(act));
        boolean showStrip = Settings.browserShowTabStrip(act);
        boolean showProg = Settings.browserShowProgressBar(act);
        boolean showDock1 = Settings.browserDock1Enabled(act);
        String dock2Mode = Settings.browserDock2Mode(act);

        LinearLayout frame = new LinearLayout(act);
        frame.setOrientation(LinearLayout.VERTICAL);
        frame.setBackground(Ui.outlined(appBg, Ui.border(act), 1, 18, act));
        frame.setClipToOutline(true);

        // Mini Tab Strip
        LinearLayout miniStrip = new LinearLayout(act);
        miniStrip.setOrientation(LinearLayout.HORIZONTAL);
        miniStrip.setGravity(Gravity.CENTER_VERTICAL);
        miniStrip.setBackgroundColor(tbBg);
        miniStrip.setPadding(Ui.dp(act, 8), Ui.dp(act, 4), Ui.dp(act, 8), Ui.dp(act, 4));
        TextView tChip = Ui.text(act, "Beranda  x", 9.0f, tbIcon, true);
        tChip.setSingleLine(true);
        tChip.setBackground(Ui.outlined(tbPill, tbBorder == Color.TRANSPARENT ? Ui.border(act) : tbBorder, 1, 8, act));
        tChip.setPadding(Ui.dp(act, 8), Ui.dp(act, 2), Ui.dp(act, 8), Ui.dp(act, 2));
        miniStrip.addView(tChip, Ui.wrapParams());
        TextView tPlus = Ui.text(act, " + ", 10.0f, tbMuted, true);
        miniStrip.addView(tPlus, Ui.wrapParams());

        // Mini Address Bar
        String addrStyle = Settings.browserAddressBarStyle(act);
        int pillR = "Kotak".equals(addrStyle) ? 6 : ("Minimal".equals(addrStyle) ? 10 : 16);
        int pillStroke = "Minimal".equals(addrStyle) ? Color.TRANSPARENT : (tbBorder == Color.TRANSPARENT ? Ui.border(act) : tbBorder);
        LinearLayout miniAddrWrap = new LinearLayout(act);
        miniAddrWrap.setOrientation(LinearLayout.HORIZONTAL);
        miniAddrWrap.setGravity(Gravity.CENTER_VERTICAL);
        miniAddrWrap.setBackgroundColor(tbBg);
        miniAddrWrap.setPadding(Ui.dp(act, 8), Ui.dp(act, 5), Ui.dp(act, 8), Ui.dp(act, 5));

        LinearLayout miniPill = new LinearLayout(act);
        miniPill.setOrientation(LinearLayout.HORIZONTAL);
        miniPill.setGravity(Gravity.CENTER_VERTICAL);
        miniPill.setBackground(Ui.outlined(tbPill, pillStroke, 1, pillR, act));
        miniPill.setPadding(Ui.dp(act, 7), Ui.dp(act, 4), Ui.dp(act, 7), Ui.dp(act, 4));
        if (Settings.browserAddrShowEngine(act)) {
            miniPill.addView(Icons.searchEngineLogoView(act, Settings.browserSearchEngine(act), 13),
                    new LinearLayout.LayoutParams(Ui.dp(act, 13), Ui.dp(act, 13)));
        }
        if (Settings.browserAddrShowShield(act)) {
            ImageView sh = Icons.view(act, Icons.Kind.SHIELD, 12, accent);
            LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(Ui.dp(act, 12), Ui.dp(act, 12));
            shLp.leftMargin = Ui.dp(act, 5);
            miniPill.addView(sh, shLp);
        }
        TextView urlHint = Ui.text(act, "Cari atau masukkan alamat", 9.5f, tbMuted, false);
        urlHint.setSingleLine(true);
        urlHint.setEllipsize(TextUtils.TruncateAt.END);
        urlHint.setPadding(Ui.dp(act, 6), 0, Ui.dp(act, 4), 0);
        miniPill.addView(urlHint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        if (Settings.browserAddrShowReload(act)) {
            miniPill.addView(Icons.view(act, Icons.Kind.RETRY, 11, tbMuted),
                    new LinearLayout.LayoutParams(Ui.dp(act, 11), Ui.dp(act, 11)));
        }
        miniAddrWrap.addView(miniPill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        String quickMode = Settings.browserAddrQuickBtnsMode(act);
        boolean showQuick = "Selalu".equals(quickMode) || ("Otomatis".equals(quickMode) && !showDock1);
        if (showQuick) {
            Icons.Kind[] qIcons = {Icons.Kind.ADD, Icons.Kind.TABS, Icons.Kind.MENU};
            for (Icons.Kind k : qIcons) {
                ImageView qv = Icons.view(act, k, 12, tbIcon);
                LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(Ui.dp(act, 12), Ui.dp(act, 12));
                qlp.leftMargin = Ui.dp(act, 6);
                miniAddrWrap.addView(qv, qlp);
            }
        }

        // Mini Homepage Viewport (Wallpaper + Logo + Title + Pill + Search + Shortcuts Grid!)
        FrameLayout homeCanvas = new FrameLayout(act);
        String wpMode = Settings.homeWallpaperMode(act);
        boolean hasWpImg = false;
        if ("Hitam".equals(wpMode)) {
            homeCanvas.setBackgroundColor(Color.BLACK);
        } else if ("Gradien".equals(wpMode)) {
            int top = Ui.blend(appBg, accent, Ui.isLight(act) ? 0.16f : 0.24f);
            homeCanvas.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, appBg}));
        } else if ("Gambar".equals(wpMode)) {
            String wpPath = Settings.homeWallpaperPath(act);
            if (wpPath != null && !wpPath.isEmpty() && new File(wpPath).exists()) {
                if (!wpPath.equals(cachedPreviewWpPath) || cachedPreviewWp == null) {
                    try {
                        BitmapFactory.Options bo = new BitmapFactory.Options();
                        bo.inSampleSize = 4;
                        cachedPreviewWp = BitmapFactory.decodeFile(wpPath, bo);
                        cachedPreviewWpPath = wpPath;
                    } catch (Throwable ignored) {
                        cachedPreviewWp = null;
                    }
                }
                if (cachedPreviewWp != null) {
                    hasWpImg = true;
                    ImageView wpIv = new ImageView(act);
                    wpIv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    wpIv.setImageBitmap(cachedPreviewWp);
                    homeCanvas.addView(wpIv, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    View dim = new View(act);
                    int alpha = Math.max(0, Math.min(230, (int) (Settings.homeWallpaperDim(act) * 2.55f)));
                    dim.setBackgroundColor(Color.argb(alpha, 0, 0, 0));
                    homeCanvas.addView(dim, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                }
            }
            if (!hasWpImg) homeCanvas.setBackgroundColor(appBg);
        } else {
            homeCanvas.setBackgroundColor(appBg);
        }

        int pTxt = hasWpImg ? Color.WHITE : Ui.text(act);
        int pMuted = hasWpImg ? Color.argb(200, 235, 240, 246) : Ui.muted(act);
        int pCard = hasWpImg ? Color.argb(160, 18, 22, 28) : cardFill;
        int pBorder = hasWpImg ? Color.argb(75, 255, 255, 255) : cardBorder;

        LinearLayout homeBody = new LinearLayout(act);
        homeBody.setOrientation(LinearLayout.VERTICAL);
        homeBody.setGravity(Gravity.CENTER_HORIZONTAL);
        homeBody.setPadding(Ui.dp(act, 12), Ui.dp(act, 8), Ui.dp(act, 12), Ui.dp(act, 8));

        if (Settings.homeShowLogo(act)) {
            homeBody.addView(Icons.logoView(act, 22, accent, pTxt),
                    new LinearLayout.LayoutParams(Ui.dp(act, 22), Ui.dp(act, 22)));
        }
        String customTitle = Settings.homeCustomTitle(act).trim();
        if (!customTitle.isEmpty()) {
            TextView ttl = Ui.text(act, customTitle, 11.0f, pTxt, true);
            ttl.setSingleLine(true);
            ttl.setEllipsize(TextUtils.TruncateAt.END);
            ttl.setPadding(0, Ui.dp(act, 2), 0, 0);
            homeBody.addView(ttl, Ui.wrapParams());
        }
        if (Settings.homeShowStatusPill(act)) {
            TextView st = Ui.text(act, "uBlock aktif · Blokir munculan", 8.0f, accent, true);
            st.setSingleLine(true);
            st.setBackground(Ui.rounded(hasWpImg ? Color.argb(160, 15, 25, 26) : Ui.accentSoft(act), 10, act));
            st.setPadding(Ui.dp(act, 8), Ui.dp(act, 2), Ui.dp(act, 8), Ui.dp(act, 2));
            LinearLayout.LayoutParams stLp = Ui.wrapParams();
            stLp.topMargin = Ui.dp(act, 3);
            homeBody.addView(st, stLp);
        }
        if (Settings.homeShowSearchBar(act)) {
            String sStyle = Settings.homeSearchBarStyle(act);
            int sRad = "Kotak".equals(sStyle) ? 6 : ("Garis".equals(sStyle) ? 8 : 14);
            LinearLayout sb = new LinearLayout(act);
            sb.setOrientation(LinearLayout.HORIZONTAL);
            sb.setGravity(Gravity.CENTER_VERTICAL);
            sb.setBackground(Ui.outlined("Garis".equals(sStyle) ? Color.TRANSPARENT : pCard,
                    "Garis".equals(sStyle) ? accent : pBorder, 1, sRad, act));
            sb.setPadding(Ui.dp(act, 7), Ui.dp(act, 4), Ui.dp(act, 7), Ui.dp(act, 4));
            sb.addView(Icons.searchEngineLogoView(act, Settings.browserSearchEngine(act), 12),
                    new LinearLayout.LayoutParams(Ui.dp(act, 12), Ui.dp(act, 12)));
            TextView sh = Ui.text(act, "Cari di " + Settings.browserSearchEngine(act), 8.5f, pMuted, false);
            sh.setPadding(Ui.dp(act, 5), 0, 0, 0);
            sb.addView(sh, Ui.wrapParams());
            LinearLayout.LayoutParams sblp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sblp.topMargin = Ui.dp(act, 5);
            homeBody.addView(sb, sblp);
        }
        if (Settings.homeShowShortcuts(act)) {
            int cols = Settings.homeShortcutColumns(act);
            String shape = Settings.homeShortcutIconShape(act);
            boolean showLbl = Settings.homeShowShortcutLabels(act);
            int tileDp = "Kecil".equals(Settings.homeShortcutIconSize(act)) ? 20
                    : ("Besar".equals(Settings.homeShortcutIconSize(act)) ? 26
                    : ("Ekstra".equals(Settings.homeShortcutIconSize(act)) ? 28 : 23));
            int tileR = "Bulat".equals(shape) ? (tileDp / 2) : ("Kotak".equals(shape) ? 4 : Math.max(6, tileDp / 4));
            int[] sampleColors = {0xFF2563EB, 0xFFDC2626, 0xFF1F2937, 0xFF0D9488, 0xFF7C3AED, 0xFFD97706};
            String[] sampleNames = {"Google", "YouTube", "GitHub", "Wiki", "Media", "Shop"};

            LinearLayout gridRow = new LinearLayout(act);
            gridRow.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < cols; c++) {
                LinearLayout cell = new LinearLayout(act);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                TextView sq = Ui.text(act, sampleNames[c % sampleNames.length].substring(0, 1),
                        9.5f, Color.WHITE, true);
                sq.setGravity(Gravity.CENTER);
                sq.setIncludeFontPadding(false);
                sq.setBackground(Ui.rounded(sampleColors[c % sampleColors.length], tileR, act));
                cell.addView(sq, new LinearLayout.LayoutParams(Ui.dp(act, tileDp), Ui.dp(act, tileDp)));
                if (showLbl) {
                    TextView nl = Ui.text(act, sampleNames[c % sampleNames.length], 7.5f, pTxt, false);
                    nl.setSingleLine(true);
                    nl.setPadding(0, Ui.dp(act, 2), 0, 0);
                    cell.addView(nl, Ui.wrapParams());
                }
                gridRow.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            }
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            glp.topMargin = Ui.dp(act, 7);
            homeBody.addView(gridRow, glp);
        }
        homeCanvas.addView(homeBody, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Mini Action Dock 1 & Dock 2 builders
        LinearLayout miniDock1 = buildMiniDockStrip(Settings.browserDock1ToolsRaw(act), tbBg, tbIcon, accent);
        LinearLayout miniDock2 = buildMiniDockStrip(Settings.browserDock2ToolsRaw(act), tbBg, tbIcon, accent);

        View miniProg = new View(act);
        miniProg.setBackgroundColor(accent);

        if (!bottomAddr) {
            frame.addView(miniAddrWrap);
            if (showStrip) frame.addView(miniStrip);
            if ("Atas".equals(dock2Mode)) frame.addView(miniDock2);
            if (showProg) frame.addView(miniProg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 2)));
            frame.addView(homeCanvas);
            if ("Bawah".equals(dock2Mode)) frame.addView(miniDock2);
            if (showDock1) frame.addView(miniDock1);
        } else {
            if (showStrip) frame.addView(miniStrip);
            if ("Atas".equals(dock2Mode)) frame.addView(miniDock2);
            frame.addView(homeCanvas);
            if (showProg) frame.addView(miniProg, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 2)));
            frame.addView(miniAddrWrap);
            if ("Bawah".equals(dock2Mode)) frame.addView(miniDock2);
            if (showDock1) frame.addView(miniDock1);
        }
        return frame;
    }

    private LinearLayout buildMiniDockStrip(String rawTools, int tbBg, int tbIcon, int accent) {
        LinearLayout dock = new LinearLayout(act);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setBackgroundColor(tbBg);
        dock.setPadding(Ui.dp(act, 6), Ui.dp(act, 5), Ui.dp(act, 6), Ui.dp(act, 5));
        List<String> tools = Settings.parseToolList(rawTools);
        if (tools.isEmpty()) tools = Arrays.asList("home", "ublock", "tabs", "menu");
        int count = Math.min(6, tools.size());
        for (int i = 0; i < count; i++) {
            String id = tools.get(i);
            LinearLayout slot = new LinearLayout(act);
            slot.setGravity(Gravity.CENTER);
            int tint = ("home".equals(id) || "ublock".equals(id)) ? accent : tbIcon;
            slot.addView(Icons.view(act, BrowserView.menuActionIcon(id), 13, tint),
                    new LinearLayout.LayoutParams(Ui.dp(act, 13), Ui.dp(act, 13)));
            dock.addView(slot, new LinearLayout.LayoutParams(0, Ui.dp(act, 20), 1.0f));
        }
        return dock;
    }

    private View buildMiniControlCenterPreview() {
        int cols = Settings.browserMenuColumns(act);
        boolean showBento = Settings.browserMenuShowUblockCard(act);
        String sz = Settings.browserMenuIconSize(act);
        int wellDp = "Kecil".equals(sz) ? 20 : ("Besar".equals(sz) ? 26 : ("Ekstra".equals(sz) ? 28 : 23));
        int icDp = Math.max(11, wellDp - 10);

        LinearLayout cc = new LinearLayout(act);
        cc.setOrientation(LinearLayout.VERTICAL);
        cc.setBackground(Ui.outlined(Ui.card(act), Ui.border(act), 1, 18, act));
        cc.setPadding(Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 10), Ui.dp(act, 8));

        if (showBento) {
            LinearLayout bRow = new LinearLayout(act);
            bRow.setOrientation(LinearLayout.HORIZONTAL);
            int activeBg = Ui.blend(Ui.cardAlt(act), Ui.accent(act), Ui.isLight(act) ? 0.14f : 0.22f);
            LinearLayout b1 = new LinearLayout(act);
            b1.setOrientation(LinearLayout.HORIZONTAL);
            b1.setGravity(Gravity.CENTER_VERTICAL);
            b1.setBackground(Ui.outlined(activeBg, Ui.withAlpha(Ui.accent(act), 115), 1, 14, act));
            b1.setPadding(Ui.dp(act, 8), Ui.dp(act, 6), Ui.dp(act, 8), Ui.dp(act, 6));
            LinearLayout c1 = new LinearLayout(act);
            c1.setGravity(Gravity.CENTER);
            c1.setBackground(Ui.rounded(Ui.accent(act), 11, act));
            c1.addView(Icons.view(act, Icons.Kind.SHIELD, 11, Ui.onAccent(act)),
                    new LinearLayout.LayoutParams(Ui.dp(act, 11), Ui.dp(act, 11)));
            b1.addView(c1, new LinearLayout.LayoutParams(Ui.dp(act, 22), Ui.dp(act, 22)));
            TextView t1 = Ui.text(act, "uBlock · Aktif", 9.5f, Ui.text(act), true);
            t1.setPadding(Ui.dp(act, 6), 0, 0, 0);
            b1.addView(t1);
            bRow.addView(b1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            LinearLayout b2 = new LinearLayout(act);
            b2.setOrientation(LinearLayout.HORIZONTAL);
            b2.setGravity(Gravity.CENTER_VERTICAL);
            b2.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 14, act));
            b2.setPadding(Ui.dp(act, 8), Ui.dp(act, 6), Ui.dp(act, 8), Ui.dp(act, 6));
            LinearLayout c2 = new LinearLayout(act);
            c2.setGravity(Gravity.CENTER);
            c2.setBackground(Ui.rounded(Ui.withAlpha(Ui.text(act), 24), 11, act));
            c2.addView(Icons.view(act, Icons.Kind.DESKTOP, 11, Ui.text(act)),
                    new LinearLayout.LayoutParams(Ui.dp(act, 11), Ui.dp(act, 11)));
            b2.addView(c2, new LinearLayout.LayoutParams(Ui.dp(act, 22), Ui.dp(act, 22)));
            TextView t2 = Ui.text(act, "Desktop", 9.5f, Ui.text(act), true);
            t2.setPadding(Ui.dp(act, 6), 0, 0, 0);
            b2.addView(t2);
            LinearLayout.LayoutParams b2lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            b2lp.leftMargin = Ui.dp(act, 6);
            bRow.addView(b2, b2lp);
            cc.addView(bRow);
        }

        List<String> tools = Settings.parseToolList(Settings.browserMenuToolsRaw(act));
        if (tools.isEmpty()) tools = Settings.parseToolList(Settings.DEFAULT_BROWSER_MENU_TOOLS);
        int maxShow = Math.min(tools.size(), cols * 2);
        for (int i = 0; i < maxShow; i += cols) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < cols; c++) {
                int idx = i + c;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                if (c > 0) lp.leftMargin = Ui.dp(act, 5);
                if (idx < maxShow) {
                    String aid = tools.get(idx);
                    LinearLayout tile = new LinearLayout(act);
                    tile.setOrientation(LinearLayout.VERTICAL);
                    tile.setGravity(Gravity.CENTER);
                    tile.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 14, act));
                    tile.setPadding(Ui.dp(act, 2), Ui.dp(act, 6), Ui.dp(act, 2), Ui.dp(act, 5));
                    LinearLayout well = new LinearLayout(act);
                    well.setGravity(Gravity.CENTER);
                    boolean hi = (idx == 0);
                    well.setBackground(Ui.rounded(hi ? Ui.accent(act) : Ui.withAlpha(Ui.text(act), 22), wellDp / 2, act));
                    well.addView(Icons.view(act, BrowserView.menuActionIcon(aid), icDp, hi ? Ui.onAccent(act) : Ui.text(act)),
                            new LinearLayout.LayoutParams(Ui.dp(act, icDp), Ui.dp(act, icDp)));
                    tile.addView(well, new LinearLayout.LayoutParams(Ui.dp(act, wellDp), Ui.dp(act, wellDp)));
                    TextView lt = Ui.text(act, Settings.menuActionShortLabel(aid), 8.0f, Ui.text(act), false);
                    lt.setSingleLine(true);
                    lt.setEllipsize(TextUtils.TruncateAt.END);
                    lt.setGravity(Gravity.CENTER);
                    lt.setPadding(0, Ui.dp(act, 2), 0, 0);
                    tile.addView(lt, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    row.addView(tile, lp);
                } else {
                    row.addView(new View(act), lp);
                }
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = Ui.dp(act, (i == 0 && !showBento) ? 0 : 6);
            cc.addView(row, rlp);
        }
        return cc;
    }

    private View buildMiniDownloadCardPreview() {
        LinearLayout preview = new LinearLayout(act);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.setBackground(Ui.cardDrawable(act));
        preview.setPadding(Ui.padH(act), Ui.dp(act, 10), Ui.padH(act), Ui.dp(act, 10));

        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        if (Settings.showExtBadge(act)) {
            FileIcons.Badge badge = new FileIcons.Badge(act, 40);
            badge.bind(act, "pratinjau-berkas.zip", "application/zip", false);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(act, 40), Ui.dp(act, 40));
            blp.rightMargin = Ui.dp(act, 10);
            top.addView(badge.root, blp);
        }

        LinearLayout meta = new LinearLayout(act);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.addView(Ui.text(act, "pratinjau-berkas.zip", 13.5f, Ui.text(act), true));
        String statusStr = "8 thread" + (Settings.showModeTag(act) ? " · Range" : "");
        meta.addView(Ui.text(act, statusStr, 11.0f, Ui.accent(act), false));
        top.addView(meta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        LinearLayout pauseIcon = Ui.iconButton(act, Icons.Kind.PAUSE, 15, Ui.onAccent(act), Ui.accent(act), Ui.smallRadius(act));
        top.addView(pauseIcon, new LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32)));
        preview.addView(top);

        SegmentView seg = new SegmentView(act);
        List<ChunkPlanner.Chunk> demo = Arrays.asList(
                new ChunkPlanner.Chunk(0, 99, 100),
                new ChunkPlanner.Chunk(100, 199, 75),
                new ChunkPlanner.Chunk(200, 299, 60),
                new ChunkPlanner.Chunk(300, 399, 38)
        );
        demo.get(1).state = ChunkPlanner.STATE_ACTIVE;
        demo.get(2).state = ChunkPlanner.STATE_ACTIVE;
        demo.get(3).state = ChunkPlanner.STATE_ACTIVE;
        seg.setData(demo, false, -1);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, Settings.progressHeightDp(act)));
        slp.topMargin = Ui.dp(act, 8);
        preview.addView(seg, slp);

        LinearLayout foot = new LinearLayout(act);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setPadding(0, Ui.dp(act, 6), 0, 0);
        foot.addView(Ui.text(act, "68.2 MB / 100 MB · 68%", 11.0f, Ui.muted(act), false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        foot.addView(Ui.text(act, "14.2 MB/s · 0:02", 11.0f, Ui.muted(act), false));
        preview.addView(foot);
        return preview;
    }

    private void renderSegmentedTabs(String[] labels, int activeIdx, Consumer<Integer> onPick) {
        HorizontalScrollView hsv = new HorizontalScrollView(act);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Ui.dp(act, 2), 0, Ui.dp(act, 6));
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            boolean sel = (idx == activeIdx);
            TextView tab = Ui.text(act, labels[i], 12.0f, sel ? Ui.onAccent(act) : Ui.text(act), sel);
            tab.setSingleLine(true);
            tab.setIncludeFontPadding(false);
            tab.setGravity(Gravity.CENTER);
            tab.setBackground(Ui.ripple(act, Ui.outlined(
                    sel ? Ui.accent(act) : Ui.cardAlt(act),
                    sel ? Ui.accent(act) : Ui.border(act), 1, 16, act)));
            tab.setPadding(Ui.dp(act, 13), Ui.dp(act, 8), Ui.dp(act, 13), Ui.dp(act, 8));
            tab.setOnClickListener(v -> onPick.accept(idx));
            LinearLayout.LayoutParams lp = Ui.wrapParams();
            if (i > 0) lp.leftMargin = Ui.dp(act, 7);
            row.addView(tab, lp);
        }
        hsv.addView(row);
        this.content.addView(hsv);
    }

    private void renderUnifiedAppearanceHub() {
        String[] tabs = {"Tema & Warna", "Toolbar & Menu", "Beranda & Pintasan", "Kartu Unduhan"};
        renderSegmentedTabs(tabs, uiSubTab, idx -> {
            uiSubTab = idx;
            if (idx == 3) previewMode = 2;
            else if (idx == 2) previewMode = 0;
            this.scroll.scrollTo(0, 0);
            render();
        });

        if (uiSubTab == 0) {
            renderAppearanceThemeSection();
        } else if (uiSubTab == 1) {
            renderBrowserUiFolder();
        } else if (uiSubTab == 2) {
            renderBrowserHomeFolder();
        } else {
            renderAppearanceDownloadSection();
        }
    }

    private void renderUnifiedBrowserFolder() {
        String[] tabs = {"Umum & Pencarian", "Privasi, uBlock & DNS"};
        renderSegmentedTabs(tabs, browserSubTab, idx -> {
            browserSubTab = idx;
            this.scroll.scrollTo(0, 0);
            render();
        });
        if (browserSubTab == 0) {
            renderBrowserGeneralFolder();
        } else {
            renderBrowserPrivacyFolder();
        }
    }

    private void renderUnifiedDownloadFolder() {
        renderDownloadFolder();
        groupLabel("Engine & Kecepatan");
        renderEngineFolder();
        groupLabel("Jaringan & Koneksi");
        renderNetworkFolder();
        groupLabel("Konfirmasi & Notifikasi");
        renderNotifyFolder();
    }

    private void renderAppearanceThemeSection() {
        // 1. Tema & Warna Aksen
        groupLabel("Tema & Warna Dasar");
        beginGroup();
        chipSetting("Tema dasar", Settings.THEME_OPTIONS, Settings.themeName(act), val -> {
            Settings.setThemeName(act, val);
            notifyThemeChange();
        });
        accentSwatchSetting();
        hexColorRow("Latar aplikasi kustom", "Kosongkan untuk ikuti tema dasar",
                Settings.customBgHex(act), "#000000", val -> {
                    Settings.setCustomBgHex(act, val);
                    notifyThemeChange();
                });
        hexColorRow("Warna kartu kustom", "Kosongkan untuk ikuti tema dasar",
                Settings.customCardHex(act), "#050505", val -> {
                    Settings.setCustomCardHex(act, val);
                    notifyThemeChange();
                });

        // 2. Warna Toolbar & Dock Browser
        groupLabel("Warna Toolbar & Dock");
        beginGroup();
        colorSwatchSetting("Latar toolbar & dock", Settings.TOOLBAR_BG_PRESETS,
                Settings.toolbarBgHex(act), "#000000", val -> {
                    Settings.setToolbarBgHex(act, val);
                    notifyThemeChange();
                });
        colorSwatchSetting("Kotak bilah alamat", Settings.TOOLBAR_PILL_PRESETS,
                Settings.toolbarPillHex(act), "#0C0C0C", val -> {
                    Settings.setToolbarPillHex(act, val);
                    notifyThemeChange();
                });
        colorSwatchSetting("Ikon & teks toolbar", Settings.TOOLBAR_ICON_PRESETS,
                Settings.toolbarIconHex(act), "#FFFFFF", val -> {
                    Settings.setToolbarIconHex(act, val);
                    notifyThemeChange();
                });
        colorSwatchSetting("Garis pembatas toolbar", Settings.TOOLBAR_BORDER_PRESETS,
                Settings.toolbarBorderHex(act), "#181818", val -> {
                    Settings.setToolbarBorderHex(act, val);
                    notifyThemeChange();
                });

        // 3. Bentuk, Skala & Gaya Global
        groupLabel("Bentuk, Kepadatan & Skala");
        beginGroup();
        chipSetting("Gaya kartu", Settings.CARD_STYLES, Settings.cardStyle(act), val -> {
            Settings.setCardStyle(act, val);
            notifyThemeChange();
        });
        chipSetting("Sudut", Settings.RADIUS_STYLES, Settings.radiusStyle(act), val -> {
            Settings.setRadiusStyle(act, val);
            notifyThemeChange();
        });
        chipSetting("Kepadatan", Settings.DENSITY_STYLES, Settings.densityStyle(act), val -> {
            Settings.setDensityStyle(act, val);
            notifyThemeChange();
        });
        chipSetting("Ukuran teks", Settings.TEXT_SCALES, Settings.textScaleName(act), val -> {
            Settings.setTextScaleName(act, val);
            notifyThemeChange();
        });
        chipSetting("Skala UI Global", Settings.UI_SCALES, Settings.uiScaleName(act), val -> {
            Settings.setUiScaleName(act, val);
            notifyThemeChange();
        });
        actionRow("Reset warna & tampilan", "Kembalikan tema, warna & skala ke standar", () -> {
            Settings.resetAppearance(act);
            notifyThemeChange();
            toast("Tampilan direset");
        });
    }

    private void renderAppearanceDownloadSection() {
        groupLabel("Progress Unduhan");
        beginGroup();
        chipSetting("Gaya progress", Settings.PROGRESS_STYLES, Settings.progressStyle(act), val -> {
            Settings.setProgressStyle(act, val);
            notifyThemeChange();
        });
        chipSetting("Tinggi bar", Settings.PROGRESS_HEIGHTS, Settings.progressHeightName(act), val -> {
            Settings.setProgressHeightName(act, val);
            notifyThemeChange();
        });

        groupLabel("Elemen Kartu Unduhan");
        beginGroup();
        switchRow("Ikon format berkas", "Tampilkan ikon jenis file di kartu",
                Settings.showExtBadge(act), v -> {
                    Settings.setShowExtBadge(act, v);
                    notifyThemeChange();
                });
        switchRow("Tag mode", "Tampilkan label Range / HLS",
                Settings.showModeTag(act), v -> {
                    Settings.setShowModeTag(act, v);
                    notifyThemeChange();
                });
        switchRow("Kecepatan di header", "Tampilkan indikator speed atas",
                Settings.showHeaderSpeed(act), v -> {
                    Settings.setShowHeaderSpeed(act, v);
                    notifyThemeChange();
                });
    }

    private void renderAppearanceFolder() {
        renderUnifiedAppearanceHub();
    }

    private void renderLivePreviewCard() {
        LinearLayout preview = new LinearLayout(act);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.setBackground(Ui.cardDrawable(act));
        preview.setPadding(Ui.padH(act), Ui.padV(act), Ui.padH(act), Ui.padV(act));

        LinearLayout top = new LinearLayout(act);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        if (Settings.showExtBadge(act)) {
            FileIcons.Badge badge = new FileIcons.Badge(act, 46);
            badge.bind(act, "pratinjau-berkas.zip", "application/zip", false);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(act, 46), Ui.dp(act, 46));
            blp.rightMargin = Ui.dp(act, 12);
            top.addView(badge.root, blp);
        }

        LinearLayout meta = new LinearLayout(act);
        meta.setOrientation(LinearLayout.VERTICAL);
        meta.addView(Ui.text(act, "pratinjau-berkas.zip", 14.5f, Ui.text(act), true));
        String statusStr = "8 thread" + (Settings.showModeTag(act) ? " · Range" : "");
        meta.addView(Ui.text(act, statusStr, 11.5f, Ui.accent(act), false));
        top.addView(meta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        LinearLayout pauseIcon = Ui.iconButton(act, Icons.Kind.PAUSE, 16, Ui.onAccent(act), Ui.accent(act), Ui.smallRadius(act));
        top.addView(pauseIcon, new LinearLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 34)));
        preview.addView(top);

        SegmentView seg = new SegmentView(act);
        List<ChunkPlanner.Chunk> demo = Arrays.asList(
                new ChunkPlanner.Chunk(0, 99, 100),
                new ChunkPlanner.Chunk(100, 199, 75),
                new ChunkPlanner.Chunk(200, 299, 60),
                new ChunkPlanner.Chunk(300, 399, 38)
        );
        demo.get(1).state = ChunkPlanner.STATE_ACTIVE;
        demo.get(2).state = ChunkPlanner.STATE_ACTIVE;
        demo.get(3).state = ChunkPlanner.STATE_ACTIVE;
        seg.setData(demo, false, -1);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, Settings.progressHeightDp(act)));
        slp.topMargin = Ui.dp(act, 10);
        preview.addView(seg, slp);

        LinearLayout foot = new LinearLayout(act);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setPadding(0, Ui.dp(act, 7), 0, 0);
        foot.addView(Ui.text(act, "68.2 MB / 100 MB · 68%", 11.5f, Ui.muted(act), false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        foot.addView(Ui.text(act, "14.2 MB/s · 0:02", 11.5f, Ui.muted(act), false));
        preview.addView(foot);

        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.bottomMargin = Ui.dp(act, 8);
        this.content.addView(preview, plp);
    }

    private void renderToolbarLivePreviewCard() {
        int tbBg = Ui.toolbarBg(act);
        int tbPill = Ui.toolbarPillBg(act);
        int tbIcon = Ui.toolbarIcon(act);
        int tbMuted = Ui.toolbarMuted(act);
        int tbBorder = Ui.toolbarBorder(act);
        int cardR = Ui.radius(act);

        LinearLayout outer = new LinearLayout(act);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackground(Ui.outlined(tbBg,
                tbBorder == Color.TRANSPARENT ? Ui.border(act) : tbBorder, 1, cardR, act));
        outer.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 12), Ui.dp(act, 10));

        TextView cap = Ui.text(act, "PRATINJAU TOOLBAR & DOCK BROWSER", 10.0f, tbMuted, true);
        cap.setPadding(Ui.dp(act, 2), 0, 0, Ui.dp(act, 8));
        outer.addView(cap);

        // Mini address bar pill
        LinearLayout pill = new LinearLayout(act);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(Ui.outlined(tbPill, tbBorder, 1, 20, act));
        pill.setPadding(Ui.dp(act, 10), Ui.dp(act, 7), Ui.dp(act, 10), Ui.dp(act, 7));
        pill.addView(Icons.view(act, Icons.Kind.SHIELD, 15, Ui.accent(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 15), Ui.dp(act, 15)));
        TextView urlTv = Ui.text(act, "vzdm-plus.app", 12.5f, tbIcon, false);
        urlTv.setSingleLine(true);
        urlTv.setPadding(Ui.dp(act, 8), 0, Ui.dp(act, 8), 0);
        pill.addView(urlTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        pill.addView(Icons.view(act, Icons.Kind.RETRY, 14, tbMuted),
                new LinearLayout.LayoutParams(Ui.dp(act, 14), Ui.dp(act, 14)));
        outer.addView(pill, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (tbBorder != Color.TRANSPARENT) {
            View sep = new View(act);
            sep.setBackgroundColor(tbBorder);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 1));
            slp.topMargin = Ui.dp(act, 8);
            outer.addView(sep, slp);
        }

        // Mini action dock row
        LinearLayout dock = new LinearLayout(act);
        dock.setOrientation(LinearLayout.HORIZONTAL);
        dock.setGravity(Gravity.CENTER_VERTICAL);
        dock.setPadding(0, Ui.dp(act, 8), 0, Ui.dp(act, 2));
        Icons.Kind[] demoIcons = {
                Icons.Kind.HOME, Icons.Kind.SHIELD, Icons.Kind.ADD, Icons.Kind.DOWNLOAD, Icons.Kind.MENU
        };
        for (int i = 0; i < demoIcons.length; i++) {
            LinearLayout slot = new LinearLayout(act);
            slot.setGravity(Gravity.CENTER);
            int tint = (i == 0 || i == 1) ? Ui.accent(act) : tbIcon;
            slot.addView(Icons.view(act, demoIcons[i], 18, tint),
                    new LinearLayout.LayoutParams(Ui.dp(act, 18), Ui.dp(act, 18)));
            dock.addView(slot, new LinearLayout.LayoutParams(0, Ui.dp(act, 26), 1.0f));
        }
        outer.addView(dock, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.bottomMargin = Ui.dp(act, 6);
        this.content.addView(outer, olp);
    }

    private void hexColorRow(String title, String subtitle, String currentHex, String placeholder,
                             Consumer<String> onSelect) {
        LinearLayout row = rowBase(title, subtitle);
        boolean hasCustom = currentHex != null && !currentHex.isEmpty();

        LinearLayout badge = new LinearLayout(act);
        badge.setOrientation(LinearLayout.HORIZONTAL);
        badge.setGravity(Gravity.CENTER_VERTICAL);
        badge.setBackground(Ui.rounded(Ui.accentSoft(act), 8, act));
        badge.setPadding(Ui.dp(act, 9), Ui.dp(act, 5), Ui.dp(act, 10), Ui.dp(act, 5));

        if (hasCustom) {
            try {
                int parsed = Color.parseColor(currentHex);
                View dot = new View(act);
                dot.setBackground(Ui.outlined(parsed, Ui.border(act), 1, 7, act));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(act, 14), Ui.dp(act, 14));
                dlp.rightMargin = Ui.dp(act, 6);
                badge.addView(dot, dlp);
            } catch (Exception ignored) {
            }
        }
        TextView tv = Ui.text(act, hasCustom ? currentHex : "Auto", 12.0f, Ui.accent(act), true);
        tv.setSingleLine(true);
        tv.setIncludeFontPadding(false);
        badge.addView(tv, Ui.wrapParams());

        LinearLayout.LayoutParams blp = Ui.wrapParams();
        blp.leftMargin = Ui.dp(act, 8);
        row.addView(badge, blp);

        row.setOnClickListener(v -> showTextEdit(title + " (#RRGGBB)",
                hasCustom ? currentHex : placeholder, false, hex -> {
                    if (hex.isEmpty() || "Auto".equalsIgnoreCase(hex)) {
                        onSelect.accept("");
                        return;
                    }
                    String norm = hex.startsWith("#") ? hex : ("#" + hex);
                    try {
                        Color.parseColor(norm);
                        onSelect.accept(norm);
                    } catch (Exception e) {
                        toast("Format HEX tidak valid");
                    }
                }));
    }

    private void colorSwatchSetting(String label, String[] presets, String currentVal, String defaultHint,
                                    Consumer<String> onSelect) {
        addDividerIfNeeded();
        LinearLayout wrap = new LinearLayout(act);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(Ui.dp(act, 14), Ui.dp(act, 12), Ui.dp(act, 14), Ui.dp(act, 12));

        String cur = currentVal != null ? currentVal.trim() : "";

        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.text(act, label, 14.0f, Ui.text(act), false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        String btnLbl = cur.isEmpty() ? "HEX kustom" : cur;
        TextView hexBtn = Ui.text(act, btnLbl, 12.0f, Ui.accent(act), true);
        hexBtn.setBackground(Ui.rounded(Ui.accentSoft(act), 8, act));
        hexBtn.setPadding(Ui.dp(act, 10), Ui.dp(act, 5), Ui.dp(act, 10), Ui.dp(act, 5));
        hexBtn.setOnClickListener(v -> showTextEdit(label + " (#RRGGBB)",
                cur.startsWith("#") ? cur : defaultHint, false, hex -> {
                    if (hex.isEmpty() || "Auto".equalsIgnoreCase(hex)) {
                        onSelect.accept("");
                        return;
                    }
                    if ("Aksen".equalsIgnoreCase(hex) || "Mati".equalsIgnoreCase(hex)) {
                        onSelect.accept(hex);
                        return;
                    }
                    String norm = hex.startsWith("#") ? hex : ("#" + hex);
                    try {
                        Color.parseColor(norm);
                        onSelect.accept(norm);
                    } catch (Exception e) {
                        toast("Format HEX tidak valid");
                    }
                }));
        head.addView(hexBtn);
        wrap.addView(head);

        HorizontalScrollView hsv = new HorizontalScrollView(act);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(act, 10), 0, Ui.dp(act, 2));

        for (int i = 0; i < presets.length; i++) {
            final String p = presets[i];
            boolean isHex = p.startsWith("#");
            boolean selected = "Auto".equalsIgnoreCase(p) ? cur.isEmpty() : p.equalsIgnoreCase(cur);

            if (!isHex) {
                TextView chip = Ui.text(act, p, 12.0f, selected ? Ui.onAccent(act) : Ui.text(act), selected);
                chip.setSingleLine(true);
                chip.setIncludeFontPadding(false);
                chip.setGravity(Gravity.CENTER);
                chip.setBackground(Ui.outlined(
                        selected ? Ui.accent(act) : Ui.cardAlt(act),
                        selected ? Ui.accent(act) : Ui.border(act),
                        1, Ui.smallRadius(act), act));
                chip.setPadding(Ui.dp(act, 11), Ui.dp(act, 7), Ui.dp(act, 11), Ui.dp(act, 7));
                chip.setOnClickListener(v -> onSelect.accept("Auto".equalsIgnoreCase(p) ? "" : p));
                LinearLayout.LayoutParams clp = Ui.wrapParams();
                if (i > 0) clp.leftMargin = Ui.dp(act, 7);
                row.addView(chip, clp);
            } else {
                int swatchColor = Color.parseColor(p);
                LinearLayout dot = new LinearLayout(act);
                dot.setGravity(Gravity.CENTER);
                if (selected) {
                    dot.setBackground(Ui.outlined(swatchColor, Ui.accent(act), 2, 18, act));
                    int checkColor = luminance(swatchColor) > 0.58 ? Color.parseColor("#0A1216") : Color.WHITE;
                    dot.addView(Icons.view(act, Icons.Kind.CHECK, 15, checkColor),
                            new LinearLayout.LayoutParams(Ui.dp(act, 15), Ui.dp(act, 15)));
                } else {
                    int ringColor = luminance(swatchColor) < 0.08 ? Color.parseColor("#383842") : Ui.border(act);
                    dot.setBackground(Ui.outlined(swatchColor, ringColor, 1, 18, act));
                }
                dot.setOnClickListener(v -> onSelect.accept(p));
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 34));
                if (i > 0) dlp.leftMargin = Ui.dp(act, 8);
                row.addView(dot, dlp);
            }
        }
        hsv.addView(row);
        wrap.addView(hsv);
        this.cardGroup.addView(wrap);
    }

    private void accentSwatchSetting() {
        addDividerIfNeeded();
        LinearLayout wrap = new LinearLayout(act);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(Ui.dp(act, 14), Ui.dp(act, 12), Ui.dp(act, 14), Ui.dp(act, 12));

        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.text(act, "Warna aksen", 14.0f, Ui.text(act), false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        String customHex = Settings.customAccentHex(act);
        TextView hexBtn = Ui.text(act, customHex.isEmpty() ? "HEX kustom" : customHex, 12.0f, Ui.accent(act), true);
        hexBtn.setBackground(Ui.rounded(Ui.accentSoft(act), 8, act));
        hexBtn.setPadding(Ui.dp(act, 10), Ui.dp(act, 5), Ui.dp(act, 10), Ui.dp(act, 5));
        hexBtn.setOnClickListener(v -> showTextEdit("Warna aksen (#RRGGBB)",
                customHex.isEmpty() ? "#00C2A8" : customHex, false, hex -> {
                    if (hex.isEmpty()) {
                        Settings.setCustomAccentHex(act, "");
                        notifyThemeChange();
                        return;
                    }
                    String norm = hex.startsWith("#") ? hex : ("#" + hex);
                    try {
                        Color.parseColor(norm);
                        Settings.setCustomAccentHex(act, norm);
                        notifyThemeChange();
                    } catch (Exception e) {
                        toast("Format HEX tidak valid");
                    }
                }));
        head.addView(hexBtn);
        wrap.addView(head);

        HorizontalScrollView hsv = new HorizontalScrollView(act);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Ui.dp(act, 10), 0, Ui.dp(act, 2));

        String currentName = Settings.accentName(act);
        boolean usingCustom = !customHex.isEmpty();

        for (int i = 0; i < Settings.ACCENT_OPTIONS.length; i++) {
            final String name = Settings.ACCENT_OPTIONS[i];
            int swatchColor = Settings.accentColorForName(act, name);
            boolean selected = !usingCustom && name.equals(currentName);

            LinearLayout dot = new LinearLayout(act);
            dot.setGravity(Gravity.CENTER);
            if (selected) {
                dot.setBackground(Ui.outlined(swatchColor, Ui.text(act), 2, 18, act));
                int checkColor = luminance(swatchColor) > 0.58 ? Color.parseColor("#0A1216") : Color.WHITE;
                dot.addView(Icons.view(act, Icons.Kind.CHECK, 16, checkColor),
                        new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));
            } else {
                dot.setBackground(Ui.outlined(swatchColor, Ui.border(act), 1, 18, act));
            }
            dot.setOnClickListener(v -> {
                Settings.setCustomAccentHex(act, "");
                Settings.setAccentName(act, name);
                notifyThemeChange();
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 34));
            if (i > 0) dlp.leftMargin = Ui.dp(act, 8);
            row.addView(dot, dlp);
        }
        hsv.addView(row);
        wrap.addView(hsv);
        this.cardGroup.addView(wrap);
    }

    private void chipSetting(String label, String[] options, String current, Consumer<String> onSelect) {
        addDividerIfNeeded();
        LinearLayout wrap = new LinearLayout(act);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(Ui.dp(act, 14), Ui.dp(act, 11), Ui.dp(act, 14), Ui.dp(act, 11));
        wrap.addView(Ui.text(act, label, 14.0f, Ui.text(act), false));

        HorizontalScrollView hsv = new HorizontalScrollView(act);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Ui.dp(act, 8), 0, 0);

        for (int i = 0; i < options.length; i++) {
            final String opt = options[i];
            boolean sel = opt.equals(current);
            TextView chip = Ui.text(act, opt, 12.5f, sel ? Ui.onAccent(act) : Ui.text(act), sel);
            chip.setSingleLine(true);
            chip.setIncludeFontPadding(false);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(Ui.rounded(sel ? Ui.accent(act) : Ui.cardAlt(act), Ui.smallRadius(act), act));
            chip.setPadding(Ui.dp(act, 13), Ui.dp(act, 8), Ui.dp(act, 13), Ui.dp(act, 8));
            chip.setOnClickListener(v -> onSelect.accept(opt));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) clp.leftMargin = Ui.dp(act, 8);
            row.addView(chip, clp);
        }
        hsv.addView(row);
        wrap.addView(hsv);
        this.cardGroup.addView(wrap);
    }

    // === Folder 5: Aksi & Notifikasi ===
    private void renderNotifyFolder() {
        beginGroup();
        switchRow("Konfirmasi unduhan", "Tampilkan detail sebelum mulai",
                Settings.confirmBeforeDownload(act), v -> Settings.setConfirmBeforeDownload(act, v));
        switchRow("Konfirmasi hapus", "Minta persetujuan saat menghapus",
                Settings.confirmBeforeDelete(act), v -> Settings.setConfirmBeforeDelete(act, v));
        switchRow("Konfirmasi keluar aplikasi", "Tampilkan dialog saat menekan kembali untuk keluar",
                Settings.confirmBeforeExit(act), v -> Settings.setConfirmBeforeExit(act, v));
        switchRow("Deteksi clipboard", "Isi URL otomatis dari clipboard",
                Settings.autoProbeClipboard(act), v -> Settings.setAutoProbeClipboard(act, v));
        switchRow("Buka setelah selesai", "Buka berkas otomatis saat aplikasi aktif",
                Settings.openAfterComplete(act), v -> Settings.setOpenAfterComplete(act, v));
        switchRow("Notifikasi status", "Beri tahu saat selesai atau gagal",
                Settings.notifyComplete(act), v -> Settings.setNotifyComplete(act, v));
        switchRow("Suara", "Bunyi notifikasi selesai",
                Settings.notifySound(act), v -> Settings.setNotifySound(act, v));
        switchRow("Getar", "Getaran notifikasi selesai",
                Settings.notifyVibrate(act), v -> Settings.setNotifyVibrate(act, v));
    }

    // === Folder 6: Data & Sistem ===
    private void renderDataFolder() {
        groupLabel("Cadangkan & Pulihkan");
        beginGroup();
        actionRow("Cadangkan data & setelan",
                "Ekspor setelan, menu, beranda, bookmark, riwayat & unduhan (.json)", () -> {
                    if (this.onBackupExport != null) {
                        this.onBackupExport.run();
                    }
                });
        actionRow("Pulihkan dari cadangan",
                "Impor berkas cadangan VZDM+ (.json)", () -> {
                    if (this.onBackupImport != null) {
                        this.onBackupImport.run();
                    }
                });

        groupLabel("Penyimpanan & Sistem");
        beginGroup();
        switchRow("Kategori subfolder", "Pisahkan Video, Audio, Dokumen, Arsip",
                Settings.autoCategorize(act), v -> Settings.setAutoCategorize(act, v));
        switchRow("SHA-256 otomatis", "Hitung hash integritas saat selesai",
                Settings.autoSha256(act), v -> Settings.setAutoSha256(act, v));
        long cacheBytes = DownloadEngine.get(act).appCacheSizeBytes();
        String cacheSub = cacheBytes > 0 ? ("Tersimpan " + Fmt.bytes(cacheBytes)) : "Bersih (0 B)";
        actionRow("Hapus cache aplikasi", cacheSub, () -> {
            long freed = DownloadEngine.get(act).clearAppCache();
            toast(freed > 0 ? ("Cache dibersihkan (" + Fmt.bytes(freed) + ")") : "Cache sudah bersih");
            render();
        });
        actionRow("Reset profil host", "Hapus cache batas koneksi server", () -> {
            AdaptiveController.clearHostProfiles();
            toast("Profil host direset");
        });
        actionRow("Tes unduhan 10 MB", "Uji multi-thread ke server publik", () -> {
            DownloadEngine.get(act).add("https://proof.ovh.net/files/10Mb.dat", "tes-10mb.dat",
                    Settings.defaultThreads(act), null);
            toast("Tes unduhan dimulai");
            if (onNavigateHome != null) onNavigateHome.run();
        });

        LinearLayout verRow = new LinearLayout(act);
        verRow.setOrientation(LinearLayout.HORIZONTAL);
        verRow.setGravity(Gravity.CENTER_VERTICAL);
        verRow.setPadding(Ui.dp(act, 4), Ui.dp(act, 16), 0, 0);
        verRow.addView(Icons.logoView(act, 22, Ui.accent(act), Ui.text(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 22), Ui.dp(act, 22)));
        TextView ver = Ui.text(act, "VZDM+ 5.1+ · Firefox GeckoView", 12.0f, Ui.muted(act), false);
        ver.setPadding(Ui.dp(act, 8), 0, 0, 0);
        verRow.addView(ver);
        this.content.addView(verRow);
    }

    // === Helpers ===

    private void notifyBrowserUiChange() {
        if (this.onBrowserUiChanged != null) {
            this.onBrowserUiChanged.run();
        }
        render();
    }

    private void notifyThemeChange() {
        if (this.onThemeChanged != null) {
            this.onThemeChanged.run();
        }
        render();
    }

    private void groupLabel(String label) {
        TextView tv = Ui.text(act, label.toUpperCase(), 11.0f, Ui.muted(act), true);
        tv.setPadding(Ui.dp(act, 4), Ui.dp(act, 14), 0, Ui.dp(act, 6));
        this.content.addView(tv);
    }

    private void beginGroup() {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Ui.cardDrawable(act));
        box.setPadding(0, Ui.dp(act, 2), 0, Ui.dp(act, 2));
        this.cardGroup = box;
        this.content.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addDividerIfNeeded() {
        if (this.cardGroup != null && this.cardGroup.getChildCount() > 0) {
            View div = new View(act);
            div.setBackgroundColor(Ui.border(act));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 1));
            lp.leftMargin = Ui.dp(act, 14);
            lp.rightMargin = Ui.dp(act, 14);
            this.cardGroup.addView(div, lp);
        }
    }

    private LinearLayout rowBase(String title, String subtitle) {
        addDividerIfNeeded();
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(act, 14), Ui.dp(act, 12), Ui.dp(act, 14), Ui.dp(act, 12));

        LinearLayout left = new LinearLayout(act);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(Ui.text(act, title, 14.5f, Ui.text(act), false));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = Ui.text(act, subtitle, 12.0f, Ui.muted(act), false);
            sub.setPadding(0, Ui.dp(act, 2), 0, 0);
            left.addView(sub);
        }
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        this.cardGroup.addView(row);
        return row;
    }

    private void actionRow(String title, String subtitle, Runnable action) {
        LinearLayout row = rowBase(title, subtitle);
        row.addView(Icons.view(act, Icons.Kind.CHEVRON_RIGHT, 18, Ui.muted(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 18), Ui.dp(act, 18)));
        row.setOnClickListener(v -> action.run());
    }

    private void choiceRow(String title, String subtitle, String current, List<String> options, Consumer<String> onSave) {
        LinearLayout row = rowBase(title, subtitle);
        TextView pill = Ui.text(act, current, 12.5f, Ui.accent(act), true);
        pill.setSingleLine(true);
        pill.setIncludeFontPadding(false);
        pill.setBackground(Ui.rounded(Ui.accentSoft(act), 8, act));
        pill.setPadding(Ui.dp(act, 10), Ui.dp(act, 6), Ui.dp(act, 10), Ui.dp(act, 6));
        LinearLayout.LayoutParams plp = Ui.wrapParams();
        plp.leftMargin = Ui.dp(act, 8);
        row.addView(pill, plp);
        row.setOnClickListener(v -> AppDialog.list(act, title, null, options, idx -> {
            onSave.accept(options.get(idx));
            render();
        }));
    }

    private void switchRow(String title, String subtitle, boolean checked, Consumer<Boolean> onToggle) {
        LinearLayout row = rowBase(title, subtitle);
        final Switch sw = new Switch(act);
        sw.setChecked(checked);
        sw.setThumbTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[0]},
                new int[]{Ui.accent(act), Ui.muted(act)}));
        sw.setTrackTintList(new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[0]},
                new int[]{Ui.accentSoft(act), Ui.cardAlt(act)}));
        sw.setOnCheckedChangeListener((b, isChecked) -> onToggle.accept(isChecked));
        row.addView(sw);
        row.setOnClickListener(v -> sw.setChecked(!sw.isChecked()));
    }

    private void textRow(String title, String subtitle, String current, boolean numeric, Consumer<String> onSave) {
        LinearLayout row = rowBase(title, subtitle);
        TextView val = Ui.text(act, (current == null || current.isEmpty()) ? "-" : current,
                13.0f, Ui.accent(act), true);
        val.setSingleLine(true);
        val.setEllipsize(TextUtils.TruncateAt.END);
        val.setGravity(Gravity.END);
        val.setMaxWidth(Ui.dp(act, 130));
        LinearLayout.LayoutParams vlp = Ui.wrapParams();
        vlp.leftMargin = Ui.dp(act, 8);
        row.addView(val, vlp);
        row.setOnClickListener(v -> showTextEdit(title, current, numeric, s -> {
            onSave.accept(s);
            render();
        }));
    }

    private void showTextEdit(String title, String current, boolean numeric, Consumer<String> onSave) {
        LinearLayout sheet = AppDialog.sheet(act, title, null);
        final EditText et = new EditText(act);
        et.setText(current != null ? current : "");
        et.setSelection(et.getText().length());
        et.setTextColor(Ui.text(act));
        et.setHintTextColor(Ui.muted(act));
        et.setBackground(Ui.rounded(Ui.cardAlt(act), Ui.smallRadius(act), act));
        et.setPadding(Ui.dp(act, 14), Ui.dp(act, 12), Ui.dp(act, 14), Ui.dp(act, 12));
        if (numeric) {
            et.setInputType(InputType.TYPE_CLASS_NUMBER);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(act, 14);
        sheet.addView(et, lp);

        Button cancel = AppDialog.secondaryButton(act, "Batal");
        Button save = AppDialog.primaryButton(act, "Simpan");
        sheet.addView(AppDialog.buttonRow(act, cancel, save));

        final Dialog dlg = AppDialog.show(act, sheet, true);
        cancel.setOnClickListener(v -> dlg.dismiss());
        save.setOnClickListener(v -> {
            onSave.accept(et.getText().toString().trim());
            dlg.dismiss();
        });
    }

    private int parseInt(String s, int def) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return def;
        }
    }

    private double luminance(int color) {
        return (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0;
    }

    private void toast(String msg) {
        Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
    }
}
