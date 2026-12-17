package com.vzdm.plus;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;

/**
 * Full Firefox (GeckoView) Browser UI for VZDM+.
 * Features Soul-Browser-style customizable homepage with shortcuts & 2x2 folders,
 * real center search bar, custom wallpaper, top/bottom address bar, tab strip,
 * unified single bottom navigation bar, 1-tap uBlock toggle with auto-reload,
 * native VZDM Player handoff, rich Media Sniffer previews, and "Munculan diblokir" banner.
 */
public final class BrowserView {
    public interface HostCallbacks {
        void onRequestDownload(String url, String suggestedName, Map<String, String> headers);
        void onOpenBrowserSettings();
        void onOpenBrowserUiSettings();
        void onOpenBrowserHomeSettings();
        void onOpenPlayerSettings();
        void onSwitchToDownloads();
        void onSwitchToSettings();
        void onFullscreenChanged(boolean fullscreen);
        void onExitApp(int clearMask);
    }

    private final Activity act;
    private final BrowserEngine engine;
    private final HostCallbacks callbacks;
    private final Handler main = new Handler(Looper.getMainLooper());

    private final LinearLayout root;

    // Dock 1: Full-width Address / Searchbar Dock (zero side clutter)
    private final LinearLayout topBar;
    private final LinearLayout urlPill;
    private final LinearLayout addrEngineBtn;
    private final ImageView addrEngineLogoIv;
    private final ImageView addrEngineArrow;
    private final LinearLayout shieldBtn;
    private final ImageView shieldIcon;
    private final TextView ublockCountTv;
    private final EditText urlInput;
    private final LinearLayout reloadBtn;
    private final ImageView reloadIcon;
    private final LinearLayout addrQuickRow;
    private final LinearLayout addrNewTabBtn;
    private final ImageView addrNewTabIcon;
    private final LinearLayout addrTabsBtn;
    private final ImageView addrTabsIcon;
    private final LinearLayout addrMenuBtn;
    private final ImageView addrMenuIcon;
    private final LinearLayout addrExtAppBtn;
    private final ImageView addrExtAppIcon;
    private String lastAddrExtAppPkg = "";

    // Dock 2 & Optional Dock 3: Separate customizable Action Docks (22dp crisp icons)
    private final LinearLayout dock1Bar;
    private final LinearLayout dock2Bar;
    private int activeDownloadCount = 0;

    // Floating draggable & hideable "Media terdeteksi" button + drop-to-hide zone
    private final LinearLayout mediaFloatBtn;
    private final ImageView mediaFloatIcon;
    private final TextView mediaFloatCountTv;
    private final LinearLayout mediaHideZone;
    private final ImageView mediaHideIcon;
    private final TextView mediaHideTv;
    private boolean mediaFloatDragging = false;
    private Runnable activeMediaSheetRefresh = null;

    // Optional Soul-style Horizontal Tab Strip ([Tab x] ...) + [+]
    private final LinearLayout tabStripBar;
    private final HorizontalScrollView tabStripScroll;
    private final LinearLayout tabStripContainer;
    private final ImageView stripAddIcon;

    // Progress line
    private final FrameLayout progressTrack;
    private final View progressFill;

    // Find-in-page bar
    private final LinearLayout findBar;
    private final EditText findInput;
    private final TextView findCountTv;

    // Web area + overlays + Pull-to-Refresh indicator
    private final FrameLayout webArea;
    private final GeckoView geckoView;
    private final FrameLayout homeFrame;
    private final ImageView homeWallpaperImg;
    private final View homeWallpaperDim;
    private final ScrollView homeScroll;
    private final LinearLayout homeContent;
    private final LinearLayout homeEditBar;
    private final TextView homeEditCountTv;
    private final TextView homeSelectAllBtn;
    private final LinearLayout homeEditBtn;
    private final LinearLayout homeFolderBtn;
    private final LinearLayout homeDeleteBtn;
    private final TextView homeDeleteTv;
    private boolean homeEditMode = false;
    private final java.util.LinkedHashSet<String> selectedHomeIds = new java.util.LinkedHashSet<>();
    private final LinearLayout pullIndicator;
    private final ImageView pullIndicatorIcon;
    private boolean pullRefreshingAnim = false;

    // Floating "Munculan diblokir" banner
    private final LinearLayout popupBanner;
    private final TextView bannerDomainTv;
    private final LinearLayout bannerOpenTabBtn;
    private final LinearLayout bannerMenuBtn;
    private BrowserEngine.BlockedPopup activeBannerPopup;
    private final Runnable hideBannerTask = this::hidePopupBanner;

    // Floating non-intrusive "Buka dengan [Aplikasi]?" banner (prevents surprise external app jumps!)
    private final LinearLayout extAppBanner;
    private final ImageView extAppBannerIcon;
    private final TextView extAppBannerTitleTv;
    private final TextView extAppBannerSubTv;
    private final TextView extAppBannerOpenPill;
    private List<ExternalAppHelper.AppTarget> activeExtTargets;
    private final Runnable hideExtAppBannerTask = this::hideExternalAppBanner;

    // Real-time Search Suggestions overlay (for Address Bar) + inline Home suggestions
    private final SearchSuggestClient suggestClient = new SearchSuggestClient();
    private final FrameLayout suggestOverlay;
    private final LinearLayout suggestCard;
    private final ImageView suggestHeaderLogo;
    private final TextView suggestHeaderTv;
    private final LinearLayout suggestListBox;
    private LinearLayout activeHomeSuggestBox;
    private EditText activeHomeSearchEt;
    private String lastSuggestQuery = "";
    private List<String> lastRemoteSuggestions = new ArrayList<>();
    private Runnable pendingSuggestTask;
    private String lastEngineLogoKey = "";

    // Floating VZDM Player pill when streaming video plays
    private final LinearLayout playerFloatPill;
    private final TextView playerFloatSubTv;
    private BrowserEngine.SniffedMedia activeFloatMedia;
    private final Runnable hidePlayerFloatTask = this::hidePlayerFloatPill;

    // Auto Fullscreen Streaming Suggestion Banner (shown over fullscreen web video)
    private final LinearLayout fullscreenPromptBar;
    private final TextView fsPromptSubTv;
    private BrowserEngine.SniffedMedia activeFsMedia;
    private boolean inWebFullscreen = false;
    private boolean fsPromptDismissedForSession = false;
    private final Runnable hideFsPromptTask = this::hideFullscreenPrompt;

    private String lastAutoPlayedUrl = "";
    private long lastAutoPlayedAt = 0L;

    private GeckoSession attachedSession;
    private boolean detached = false;
    private boolean suppressUrlSync = false;
    private String lastHomeSignature = "";
    private String lastTabStripSignature = "";
    private String lastDockSignature = "";
    private String lastArrangementSignature = "";
    private String lastWallpaperPathLoaded = "";
    private Bitmap loadedWallpaperBitmap;
    private int lastProgressPct = -1;
    private boolean lastProgressLoading = false;
    private long lastImageSheetAt = 0L;
    private long lastLinkSheetAt = 0L;
    private Dialog activeContextDlg = null;
    private boolean activeContextIsImage = false;

    private final BrowserEngine.Listener engineListener = new BrowserEngine.Listener() {
        @Override
        public void onBrowserStateChanged() {
            if (!detached) {
                main.post(() -> syncUi());
            }
        }

        @Override
        public void onProgressChanged(int progress, boolean loading) {
            if (!detached) {
                main.post(() -> updateProgressOnly(progress, loading));
            }
        }

        @Override
        public void onPopupBlocked(BrowserEngine.BlockedPopup popup) {
            if (!detached && popup != null) {
                main.post(() -> showPopupBanner(popup));
            }
        }

        @Override
        public void onDownloadRequested(String url, String suggestedName, Map<String, String> headers) {
            if (!detached && callbacks != null) {
                main.post(() -> callbacks.onRequestDownload(url, suggestedName, headers));
            }
        }

        @Override
        public void onVideoPlaying(BrowserEngine.SniffedMedia media) {
            if (!detached && media != null) {
                main.post(() -> handleVideoPlaying(media));
            }
        }

        @Override
        public void onMediaScanUpdated() {
            if (!detached) {
                main.post(() -> {
                    if (detached) return;
                    if (activeMediaSheetRefresh != null) {
                        activeMediaSheetRefresh.run();
                    }
                    if (inWebFullscreen && !fsPromptDismissedForSession
                            && Settings.playerSuggestOnFullscreen(act)
                            && fullscreenPromptBar.getVisibility() != View.VISIBLE) {
                        BrowserEngine.SniffedMedia best = bestPlayableVideoForTab(engine.activeTab());
                        if (best != null) {
                            showFullscreenPrompt(best);
                        }
                    }
                });
            }
        }

        @Override
        public void onFullscreenChanged(boolean fullscreen) {
            if (!detached) {
                main.post(() -> {
                    inWebFullscreen = fullscreen;
                    int vis = fullscreen ? View.GONE : View.VISIBLE;
                    topBar.setVisibility(vis);
                    tabStripBar.setVisibility(!fullscreen && Settings.browserShowTabStrip(act) ? View.VISIBLE : View.GONE);
                    progressTrack.setVisibility(!fullscreen && Settings.browserShowProgressBar(act) ? View.VISIBLE : View.GONE);
                    dock1Bar.setVisibility(!fullscreen && isActionDockVisible() ? View.VISIBLE : View.GONE);
                    dock2Bar.setVisibility(!fullscreen && !"Mati".equals(Settings.browserDock2Mode(act)) ? View.VISIBLE : View.GONE);
                    if (fullscreen) {
                        fsPromptDismissedForSession = false;
                        findBar.setVisibility(View.GONE);
                        mediaFloatBtn.setVisibility(View.GONE);
                        mediaHideZone.setVisibility(View.GONE);
                        hidePlayerFloatPill();
                        hidePopupBanner();
                        hideExternalAppBanner();
                        hideSuggestionsOverlay();
                        if (Settings.playerSuggestOnFullscreen(act)
                                || "Otomatis".equals(Settings.playerInterceptMode(act))) {
                            triggerFullscreenPlayerPrompt();
                        }
                    } else {
                        fsPromptDismissedForSession = false;
                        hideFullscreenPrompt();
                        syncUi();
                    }
                    if (callbacks != null) callbacks.onFullscreenChanged(fullscreen);
                });
            }
        }

        @Override
        public void onContextMenuRequested(GeckoSession.ContentDelegate.ContextElement element) {
            if (!detached && element != null) {
                main.post(() -> showContextMenuSheet(element));
            }
        }

        @Override
        public void onDeepImageHold(BrowserEngine.DeepImageHit hit) {
            if (!detached && hit != null) {
                main.post(() -> handleDeepImageHold(hit));
            }
        }

        @Override
        public void onExternalAppDetected(List<ExternalAppHelper.AppTarget> apps, String pageUrl, boolean fromCustomScheme) {
            if (!detached && apps != null && !apps.isEmpty()) {
                main.post(() -> showExternalAppBanner(apps, pageUrl, fromCustomScheme));
            }
        }
    };

    public BrowserView(Activity activity, HostCallbacks callbacks) {
        this.act = activity;
        this.callbacks = callbacks;
        this.engine = BrowserEngine.get(activity);
        this.engine.attachActivity(activity);
        this.engine.ensureInitialized();

        int smallR = Ui.smallRadius(act);

        this.root = new LinearLayout(act);
        this.root.setOrientation(LinearLayout.VERTICAL);
        this.root.setBackgroundColor(Ui.bg(act));

        // === 1. Dock 1: Full-Width Searchbar / Address Bar Dock (Clean, Spacious, Large Icons) ===
        this.topBar = new LinearLayout(act);
        this.topBar.setOrientation(LinearLayout.HORIZONTAL);
        this.topBar.setGravity(Gravity.CENTER_VERTICAL);
        this.topBar.setBackgroundColor(Ui.toolbarBg(act));
        this.topBar.setPadding(Ui.dp(act, 12), Ui.dp(act, 8), Ui.dp(act, 12), Ui.dp(act, 6));

        this.urlPill = new LinearLayout(act);
        this.urlPill.setOrientation(LinearLayout.HORIZONTAL);
        this.urlPill.setGravity(Gravity.CENTER_VERTICAL);
        this.urlPill.setPadding(Ui.dp(act, 8), Ui.dp(act, 4), Ui.dp(act, 6), Ui.dp(act, 4));
        this.urlPill.setMinimumHeight(Ui.dp(act, 48));

        // Search engine quick-switcher [ Logo v ] with authentic vector brand logo
        this.addrEngineBtn = new LinearLayout(act);
        this.addrEngineBtn.setOrientation(LinearLayout.HORIZONTAL);
        this.addrEngineBtn.setGravity(Gravity.CENTER_VERTICAL);
        this.addrEngineBtn.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 16, act)));
        this.addrEngineBtn.setPadding(Ui.dp(act, 4), Ui.dp(act, 4), Ui.dp(act, 6), Ui.dp(act, 4));
        this.addrEngineLogoIv = Icons.searchEngineLogoView(act, Settings.browserSearchEngine(act), 26);
        this.addrEngineBtn.addView(this.addrEngineLogoIv, new LinearLayout.LayoutParams(Ui.dp(act, 26), Ui.dp(act, 26)));
        this.addrEngineArrow = Icons.view(act, Icons.Kind.CHEVRON_DOWN, 12, Ui.toolbarMuted(act));
        LinearLayout.LayoutParams arrLp = new LinearLayout.LayoutParams(Ui.dp(act, 12), Ui.dp(act, 12));
        arrLp.leftMargin = Ui.dp(act, 3);
        this.addrEngineBtn.addView(this.addrEngineArrow, arrLp);
        this.addrEngineBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            showSearchEnginePicker();
        });
        this.urlPill.addView(this.addrEngineBtn, Ui.wrapParams());

        // Shield / HTTPS / uBlock button (20dp icon, spacious 38dp hit area)
        this.shieldBtn = new LinearLayout(act);
        this.shieldBtn.setOrientation(LinearLayout.HORIZONTAL);
        this.shieldBtn.setGravity(Gravity.CENTER_VERTICAL);
        this.shieldBtn.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 12, act)));
        this.shieldBtn.setPadding(Ui.dp(act, 7), Ui.dp(act, 7), Ui.dp(act, 7), Ui.dp(act, 7));
        this.shieldIcon = Icons.view(act, Icons.Kind.SHIELD, 20, Ui.accent(act));
        this.shieldBtn.addView(this.shieldIcon, new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));
        this.ublockCountTv = Ui.text(act, "", 11.0f, Ui.accent(act), true);
        this.ublockCountTv.setSingleLine(true);
        this.ublockCountTv.setIncludeFontPadding(false);
        this.ublockCountTv.setPadding(Ui.dp(act, 4), 0, 0, 0);
        this.ublockCountTv.setVisibility(View.GONE);
        this.shieldBtn.addView(this.ublockCountTv, Ui.wrapParams());
        this.shieldBtn.setOnClickListener(v -> showShieldSheet());
        this.shieldBtn.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            engine.toggleUblockAndReload(this::toast);
            return true;
        });
        this.urlPill.addView(this.shieldBtn, Ui.wrapParams());

        // URL / Search EditText (large, readable 15sp)
        this.urlInput = new EditText(act);
        this.urlInput.setHint("Cari atau masukkan alamat");
        this.urlInput.setTextColor(Ui.toolbarIcon(act));
        this.urlInput.setHintTextColor(Ui.toolbarMuted(act));
        this.urlInput.setTextSize(Ui.sp(act, 15.0f));
        this.urlInput.setSingleLine(true);
        this.urlInput.setEllipsize(TextUtils.TruncateAt.END);
        this.urlInput.setBackground(null);
        this.urlInput.setSelectAllOnFocus(true);
        this.urlInput.setImeOptions(EditorInfo.IME_ACTION_GO);
        this.urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        this.urlInput.setPadding(Ui.dp(act, 6), Ui.dp(act, 8), Ui.dp(act, 6), Ui.dp(act, 8));
        this.urlInput.setOnFocusChangeListener((v, hasFocus) -> {
            styleUrlPill(hasFocus);
            BrowserEngine.BrowserTab cur = engine.activeTab();
            if (hasFocus) {
                hideExternalAppBanner();
                suppressUrlSync = true;
                if (cur != null && !cur.isShowingHome()) {
                    this.urlInput.setText(cur.url);
                    this.urlInput.selectAll();
                } else {
                    this.urlInput.setText("");
                }
                suppressUrlSync = false;
                openSuggestionsOverlay(this.urlInput.getText().toString(), true);
            } else {
                hideSuggestionsOverlay();
                syncUrlDisplay(cur);
            }
            updateReloadButtonIcon(cur, hasFocus);
            syncAddrQuickButtons(cur, hasFocus);
        });
        this.urlInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (suppressUrlSync || !urlInput.hasFocus()) return;
                openSuggestionsOverlay(s != null ? s.toString() : "", false);
            }
        });
        View.OnLongClickListener urlBarLongClick = v -> {
            if (urlInput.hasFocus()) {
                return false;
            }
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            BrowserEngine.BrowserTab cur = engine.activeTab();
            if (cur != null && !cur.isHomePage() && !cur.isShowingHome()
                    && cur.url != null && !cur.url.startsWith("moz-extension:")) {
                showCopyLinkSheet(cur.url, cur.displayTitle());
            } else {
                showEmptySearchBarLongPressAction();
            }
            return true;
        };
        this.urlPill.setOnLongClickListener(urlBarLongClick);
        this.urlInput.setOnLongClickListener(urlBarLongClick);
        this.urlInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_GO
                    || actionId == EditorInfo.IME_ACTION_SEARCH
                    || actionId == EditorInfo.IME_ACTION_DONE
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                submitUrlInput();
                return true;
            }
            return false;
        });
        this.urlPill.addView(this.urlInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        // Detected External App Icon inside Address Bar (with confirmation dialog to prevent accidental taps)
        this.addrExtAppBtn = new LinearLayout(act);
        this.addrExtAppBtn.setGravity(Gravity.CENTER);
        this.addrExtAppBtn.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 14, act)));
        this.addrExtAppBtn.setVisibility(View.GONE);
        this.addrExtAppIcon = new ImageView(act);
        this.addrExtAppIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        this.addrExtAppBtn.addView(this.addrExtAppIcon, new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));
        this.addrExtAppBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            hideExternalAppBanner();
            openActivePageInExternalApp(true);
        });
        this.urlPill.addView(this.addrExtAppBtn, new LinearLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 38)));

        // Reload / Stop / Clear button inside pill (20dp icon, 40x40dp hit area)
        this.reloadBtn = new LinearLayout(act);
        this.reloadBtn.setGravity(Gravity.CENTER);
        this.reloadBtn.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 14, act)));
        this.reloadIcon = Icons.view(act, Icons.Kind.RETRY, 20, Ui.toolbarMuted(act));
        this.reloadBtn.addView(this.reloadIcon, new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));
        this.reloadBtn.setOnClickListener(v -> {
            if (urlInput.hasFocus()) {
                urlInput.setText("");
                return;
            }
            BrowserEngine.BrowserTab cur = engine.activeTab();
            if (cur == null || cur.isShowingHome()) return;
            if (cur.loading) {
                cur.session.stop();
            } else {
                cur.session.reload();
            }
        });
        this.urlPill.addView(this.reloadBtn, new LinearLayout.LayoutParams(Ui.dp(act, 40), Ui.dp(act, 40)));

        this.topBar.addView(this.urlPill, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        // Quick Searchbar Action Buttons ([ + ] [ N ] [ Menu ]) — auto-shown when Action Dock is hidden or set to Selalu
        this.addrQuickRow = new LinearLayout(act);
        this.addrQuickRow.setOrientation(LinearLayout.HORIZONTAL);
        this.addrQuickRow.setGravity(Gravity.CENTER_VERTICAL);
        this.addrQuickRow.setPadding(Ui.dp(act, 4), 0, 0, 0);

        this.addrNewTabBtn = new LinearLayout(act);
        this.addrNewTabBtn.setGravity(Gravity.CENTER);
        this.addrNewTabBtn.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 12, act)));
        this.addrNewTabIcon = Icons.view(act, Icons.Kind.ADD, 20, Ui.toolbarIcon(act));
        this.addrNewTabBtn.addView(this.addrNewTabIcon, new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));
        this.addrNewTabBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            createTabAnimated(false);
        });
        this.addrNewTabBtn.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            createTabAnimated(true);
            toast("Tab privat baru");
            return true;
        });
        this.addrQuickRow.addView(this.addrNewTabBtn, new LinearLayout.LayoutParams(Ui.dp(act, 36), Ui.dp(act, 40)));

        this.addrTabsBtn = new LinearLayout(act);
        this.addrTabsBtn.setGravity(Gravity.CENTER);
        this.addrTabsBtn.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 12, act)));
        this.addrTabsIcon = Icons.tabCountView(act, 1, 20, Ui.toolbarIcon(act));
        this.addrTabsBtn.addView(this.addrTabsIcon, new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));
        this.addrTabsBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            showTabsSheet();
        });
        this.addrTabsBtn.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            createTabAnimated(false);
            return true;
        });
        LinearLayout.LayoutParams atLp = new LinearLayout.LayoutParams(Ui.dp(act, 36), Ui.dp(act, 40));
        atLp.leftMargin = Ui.dp(act, 1);
        this.addrQuickRow.addView(this.addrTabsBtn, atLp);

        this.addrMenuBtn = new LinearLayout(act);
        this.addrMenuBtn.setGravity(Gravity.CENTER);
        this.addrMenuBtn.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 12, act)));
        this.addrMenuIcon = Icons.view(act, Icons.Kind.MENU, 20, Ui.toolbarIcon(act));
        this.addrMenuBtn.addView(this.addrMenuIcon, new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));
        this.addrMenuBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            showBrowserMenu();
        });
        this.addrMenuBtn.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            if (callbacks != null) callbacks.onSwitchToSettings();
            return true;
        });
        LinearLayout.LayoutParams amLp = new LinearLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 40));
        amLp.leftMargin = Ui.dp(act, 1);
        this.addrQuickRow.addView(this.addrMenuBtn, amLp);

        this.topBar.addView(this.addrQuickRow, Ui.wrapParams());

        // === 2. Optional Soul-Style Tab Strip ([Home/Tab x] ...) + [+] ===
        this.tabStripBar = new LinearLayout(act);
        this.tabStripBar.setOrientation(LinearLayout.HORIZONTAL);
        this.tabStripBar.setGravity(Gravity.CENTER_VERTICAL);
        this.tabStripBar.setBackgroundColor(Ui.toolbarBg(act));
        this.tabStripBar.setPadding(Ui.dp(act, 10), Ui.dp(act, 2), Ui.dp(act, 8), Ui.dp(act, 6));

        this.tabStripScroll = new HorizontalScrollView(act);
        this.tabStripScroll.setHorizontalScrollBarEnabled(false);
        this.tabStripScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        this.tabStripContainer = new LinearLayout(act);
        this.tabStripContainer.setOrientation(LinearLayout.HORIZONTAL);
        this.tabStripContainer.setGravity(Gravity.CENTER_VERTICAL);
        this.tabStripScroll.addView(this.tabStripContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        this.tabStripBar.addView(this.tabStripScroll, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        LinearLayout stripAddBtn = new LinearLayout(act);
        stripAddBtn.setGravity(Gravity.CENTER);
        stripAddBtn.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 10, act)));
        this.stripAddIcon = Icons.view(act, Icons.Kind.ADD, 17, Ui.toolbarIcon(act));
        stripAddBtn.addView(this.stripAddIcon, new LinearLayout.LayoutParams(Ui.dp(act, 17), Ui.dp(act, 17)));
        stripAddBtn.setOnClickListener(v -> createTabAnimated(false));
        stripAddBtn.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            createTabAnimated(true);
            toast("Tab privat baru");
            return true;
        });
        LinearLayout.LayoutParams saLp = new LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32));
        saLp.leftMargin = Ui.dp(act, 4);
        this.tabStripBar.addView(stripAddBtn, saLp);

        // === 3. Accent Progress Line ===
        this.progressTrack = new FrameLayout(act);
        this.progressTrack.setBackgroundColor(Ui.toolbarBorder(act));
        this.progressFill = new View(act);
        this.progressFill.setBackgroundColor(Ui.accent(act));
        this.progressTrack.addView(this.progressFill, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));

        // === 4. Collapsible Find-in-Page Bar ===
        this.findBar = new LinearLayout(act);
        this.findBar.setOrientation(LinearLayout.HORIZONTAL);
        this.findBar.setGravity(Gravity.CENTER_VERTICAL);
        this.findBar.setBackgroundColor(Ui.card(act));
        this.findBar.setPadding(Ui.dp(act, 10), Ui.dp(act, 6), Ui.dp(act, 10), Ui.dp(act, 6));
        this.findBar.setVisibility(View.GONE);

        this.findInput = new EditText(act);
        this.findInput.setHint("Cari di halaman...");
        this.findInput.setTextColor(Ui.text(act));
        this.findInput.setHintTextColor(Ui.muted(act));
        this.findInput.setTextSize(Ui.sp(act, 13.5f));
        this.findInput.setSingleLine(true);
        this.findInput.setBackground(Ui.rounded(Ui.cardAlt(act), smallR, act));
        this.findInput.setPadding(Ui.dp(act, 10), Ui.dp(act, 7), Ui.dp(act, 10), Ui.dp(act, 7));
        this.findInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                runFind(s.toString(), GeckoSession.FINDER_FIND_FORWARD);
            }
        });
        this.findBar.addView(this.findInput, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        this.findCountTv = Ui.text(act, "", 11.5f, Ui.muted(act), false);
        this.findCountTv.setPadding(Ui.dp(act, 8), 0, Ui.dp(act, 6), 0);
        this.findBar.addView(this.findCountTv, Ui.wrapParams());

        LinearLayout findPrev = Ui.iconButton(act, Icons.Kind.CHEVRON_UP, 16, Ui.text(act), Ui.cardAlt(act), 8);
        findPrev.setOnClickListener(v -> runFind(findInput.getText().toString(), GeckoSession.FINDER_FIND_BACKWARDS));
        this.findBar.addView(findPrev, new LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32)));

        LinearLayout findNext = Ui.iconButton(act, Icons.Kind.CHEVRON_DOWN, 16, Ui.text(act), Ui.cardAlt(act), 8);
        findNext.setOnClickListener(v -> runFind(findInput.getText().toString(), GeckoSession.FINDER_FIND_FORWARD));
        LinearLayout.LayoutParams fnLp = new LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32));
        fnLp.leftMargin = Ui.dp(act, 4);
        this.findBar.addView(findNext, fnLp);

        LinearLayout findClose = Ui.iconButton(act, Icons.Kind.CLOSE, 15, Ui.muted(act), Ui.cardAlt(act), 8);
        findClose.setOnClickListener(v -> closeFindBar());
        LinearLayout.LayoutParams fcLp = new LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32));
        fcLp.leftMargin = Ui.dp(act, 4);
        this.findBar.addView(findClose, fcLp);

        // === 5. Main Web Area (Pull-to-Refresh Wrapper + GeckoView + Home Frame + Floating Banners) ===
        this.webArea = new PullRefreshFrameLayout(act);
        this.webArea.setBackgroundColor(Ui.bg(act));

        this.geckoView = new GeckoView(act);
        // GeckoView defaults to hardware SurfaceView with its SurfaceHolder.Callback attached.
        // Do NOT call setViewBackend(BACKEND_SURFACE_VIEW).
        this.webArea.addView(this.geckoView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Opaque Home Screen container with Wallpaper + Dim + ScrollView
        this.homeFrame = new FrameLayout(act);
        this.homeFrame.setBackgroundColor(Ui.bg(act));

        this.homeWallpaperImg = new ImageView(act);
        this.homeWallpaperImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        this.homeWallpaperImg.setVisibility(View.GONE);
        this.homeFrame.addView(this.homeWallpaperImg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        this.homeWallpaperDim = new View(act);
        this.homeWallpaperDim.setVisibility(View.GONE);
        this.homeFrame.addView(this.homeWallpaperDim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Docked Select/Edit Bar + ScrollView stacked vertically inside homeFrame (never overlaps tiles, never gets stuck!)
        LinearLayout homeBodyCol = new LinearLayout(act);
        homeBodyCol.setOrientation(LinearLayout.VERTICAL);
        homeBodyCol.setBackgroundColor(Color.TRANSPARENT);

        this.homeEditBar = new LinearLayout(act);
        this.homeEditBar.setOrientation(LinearLayout.VERTICAL);
        this.homeEditBar.setBackgroundColor(Ui.navBg(act));
        this.homeEditBar.setVisibility(View.GONE);

        LinearLayout editTopRow = new LinearLayout(act);
        editTopRow.setOrientation(LinearLayout.HORIZONTAL);
        editTopRow.setGravity(Gravity.CENTER_VERTICAL);
        editTopRow.setPadding(Ui.dp(act, 12), Ui.dp(act, 8), Ui.dp(act, 12), Ui.dp(act, 6));

        LinearLayout exitEditBtn = Ui.iconButton(act, Icons.Kind.CLOSE, 17, Ui.text(act), Ui.cardAlt(act), Ui.smallRadius(act));
        exitEditBtn.setOnClickListener(v -> exitHomeEditMode());
        editTopRow.addView(exitEditBtn, new LinearLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 34)));

        LinearLayout editTitleCol = new LinearLayout(act);
        editTitleCol.setOrientation(LinearLayout.VERTICAL);
        editTitleCol.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 8), 0);
        this.homeEditCountTv = Ui.text(act, "Pilih pintasan", 14.0f, Ui.text(act), true);
        this.homeEditCountTv.setSingleLine(true);
        editTitleCol.addView(this.homeEditCountTv);
        TextView editHintTv = Ui.text(act, "Ketuk pilih · Tahan & geser untuk urutkan", 11.0f, Ui.muted(act), false);
        editHintTv.setSingleLine(true);
        editHintTv.setEllipsize(TextUtils.TruncateAt.END);
        editTitleCol.addView(editHintTv);
        editTopRow.addView(editTitleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        this.homeSelectAllBtn = Ui.text(act, "Pilih semua", 11.5f, Ui.accent(act), true);
        this.homeSelectAllBtn.setSingleLine(true);
        this.homeSelectAllBtn.setIncludeFontPadding(false);
        this.homeSelectAllBtn.setBackground(Ui.ripple(act, Ui.rounded(Ui.accentSoft(act), Ui.smallRadius(act), act)));
        this.homeSelectAllBtn.setPadding(Ui.dp(act, 10), Ui.dp(act, 7), Ui.dp(act, 10), Ui.dp(act, 7));
        this.homeSelectAllBtn.setOnClickListener(v -> toggleSelectAllHomeNodes());
        editTopRow.addView(this.homeSelectAllBtn, Ui.wrapParams());
        this.homeEditBar.addView(editTopRow);

        LinearLayout editActRow = new LinearLayout(act);
        editActRow.setOrientation(LinearLayout.HORIZONTAL);
        editActRow.setGravity(Gravity.CENTER_VERTICAL);
        editActRow.setPadding(Ui.dp(act, 12), Ui.dp(act, 2), Ui.dp(act, 12), Ui.dp(act, 9));

        this.homeEditBtn = buildHomeEditActionPill(Icons.Kind.EDIT, "Edit", Ui.text(act), Ui.cardAlt(act));
        this.homeEditBtn.setOnClickListener(v -> onHomeEditSelectedAction());
        editActRow.addView(this.homeEditBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        this.homeFolderBtn = buildHomeEditActionPill(Icons.Kind.FOLDER_ADD, "Folder", Ui.accent(act), Ui.accentSoft(act));
        this.homeFolderBtn.setOnClickListener(v -> onHomeFolderSelectedAction());
        LinearLayout.LayoutParams hfbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        hfbLp.leftMargin = Ui.dp(act, 7);
        editActRow.addView(this.homeFolderBtn, hfbLp);

        this.homeDeleteBtn = new LinearLayout(act);
        this.homeDeleteBtn.setOrientation(LinearLayout.HORIZONTAL);
        this.homeDeleteBtn.setGravity(Gravity.CENTER);
        this.homeDeleteBtn.setBackground(Ui.ripple(act, Ui.rounded(Ui.withAlpha(Ui.danger(act), 26), Ui.smallRadius(act), act)));
        this.homeDeleteBtn.setPadding(Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 8));
        this.homeDeleteBtn.addView(Icons.view(act, Icons.Kind.DELETE, 15, Ui.danger(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 15), Ui.dp(act, 15)));
        this.homeDeleteTv = Ui.text(act, "Hapus", 12.0f, Ui.danger(act), true);
        this.homeDeleteTv.setSingleLine(true);
        this.homeDeleteTv.setIncludeFontPadding(false);
        this.homeDeleteTv.setPadding(Ui.dp(act, 5), 0, 0, 0);
        this.homeDeleteBtn.addView(this.homeDeleteTv, Ui.wrapParams());
        this.homeDeleteBtn.setOnClickListener(v -> onHomeDeleteSelectedAction());
        LinearLayout.LayoutParams hdbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        hdbLp.leftMargin = Ui.dp(act, 7);
        editActRow.addView(this.homeDeleteBtn, hdbLp);

        this.homeEditBar.addView(editActRow);
        View editBarDiv = new View(act);
        editBarDiv.setBackgroundColor(Ui.border(act));
        this.homeEditBar.addView(editBarDiv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 1)));
        homeBodyCol.addView(this.homeEditBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        this.homeScroll = new ScrollView(act);
        this.homeScroll.setBackgroundColor(Color.TRANSPARENT);
        this.homeScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        this.homeScroll.setFillViewport(true);
        this.homeScroll.setDescendantFocusability(ViewGroup.FOCUS_BEFORE_DESCENDANTS);
        this.homeContent = new LinearLayout(act);
        this.homeContent.setOrientation(LinearLayout.VERTICAL);
        this.homeContent.setFocusable(true);
        this.homeContent.setFocusableInTouchMode(true);
        this.homeScroll.addView(this.homeContent, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        homeBodyCol.addView(this.homeScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        this.homeFrame.addView(homeBodyCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        this.webArea.addView(this.homeFrame, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // === 5B. Native Pull-to-Refresh Floating Indicator ===
        int pullSz = Ui.dp(act, 42);
        this.pullIndicator = new LinearLayout(act);
        this.pullIndicator.setGravity(Gravity.CENTER);
        this.pullIndicator.setBackground(Ui.outlined(Ui.card(act), Ui.border(act), 1, 21, act));
        this.pullIndicator.setElevation(Ui.dp(act, 10));
        this.pullIndicator.setVisibility(View.GONE);
        this.pullIndicatorIcon = Icons.view(act, Icons.Kind.RETRY, 20, Ui.text(act));
        this.pullIndicator.addView(this.pullIndicatorIcon,
                new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));
        FrameLayout.LayoutParams pullLp = new FrameLayout.LayoutParams(pullSz, pullSz);
        pullLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        pullLp.topMargin = Ui.dp(act, 8);
        this.webArea.addView(this.pullIndicator, pullLp);

        // === 6. Floating "Munculan diblokir" Banner (Swipe Left/Right/Down to Dismiss) ===
        this.popupBanner = new SwipeDismissLinearLayout(act);
        this.popupBanner.setOrientation(LinearLayout.VERTICAL);
        int bannerBg = Ui.isLight(act) ? Ui.card(act) : Ui.blend(Ui.card(act), Color.BLACK, 0.22f);
        int bannerBorder = Ui.isLight(act) ? Ui.border(act) : Ui.withAlpha(Ui.text(act), 42);
        this.popupBanner.setBackground(Ui.outlined(bannerBg, bannerBorder, 1, Ui.radius(act), act));
        this.popupBanner.setElevation(Ui.dp(act, 10));
        this.popupBanner.setVisibility(View.GONE);
        this.popupBanner.setClickable(true);

        LinearLayout bTop = new LinearLayout(act);
        bTop.setOrientation(LinearLayout.HORIZONTAL);
        bTop.setGravity(Gravity.CENTER_VERTICAL);
        bTop.setPadding(Ui.dp(act, 16), Ui.dp(act, 13), Ui.dp(act, 16), Ui.dp(act, 12));
        bTop.addView(Icons.view(act, Icons.Kind.BLOCK, 20, Ui.text(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));
        TextView bTitle = Ui.text(act, "Munculan diblokir", 15.0f, Ui.text(act), true);
        bTitle.setSingleLine(true);
        bTitle.setIncludeFontPadding(false);
        bTitle.setPadding(Ui.dp(act, 14), 0, 0, 0);
        bTop.addView(bTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        bTop.setOnClickListener(v -> hidePopupBanner());
        this.popupBanner.addView(bTop);

        View bDiv = new View(act);
        bDiv.setBackgroundColor(Ui.isLight(act) ? Ui.border(act) : Ui.withAlpha(Ui.text(act), 30));
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 1));
        divLp.leftMargin = Ui.dp(act, 14);
        divLp.rightMargin = Ui.dp(act, 14);
        this.popupBanner.addView(bDiv, divLp);

        LinearLayout bBot = new LinearLayout(act);
        bBot.setOrientation(LinearLayout.HORIZONTAL);
        bBot.setGravity(Gravity.CENTER_VERTICAL);
        bBot.setPadding(Ui.dp(act, 16), Ui.dp(act, 9), Ui.dp(act, 10), Ui.dp(act, 10));
        bBot.addView(Icons.view(act, Icons.Kind.GLOBE, 20, Ui.text(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));

        this.bannerDomainTv = Ui.text(act, "", 15.0f, Ui.text(act), true);
        this.bannerDomainTv.setSingleLine(true);
        this.bannerDomainTv.setEllipsize(TextUtils.TruncateAt.END);
        this.bannerDomainTv.setIncludeFontPadding(false);
        this.bannerDomainTv.setPadding(Ui.dp(act, 14), 0, Ui.dp(act, 8), 0);
        bBot.addView(this.bannerDomainTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        this.bannerOpenTabBtn = new LinearLayout(act);
        this.bannerOpenTabBtn.setGravity(Gravity.CENTER);
        this.bannerOpenTabBtn.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 8, act)));
        this.bannerOpenTabBtn.addView(Icons.view(act, Icons.Kind.OPEN_TAB, 21, Ui.text(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 21), Ui.dp(act, 21)));
        this.bannerOpenTabBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            BrowserEngine.BlockedPopup p = activeBannerPopup;
            hidePopupBanner();
            if (p != null) {
                engine.allowUrlTemporarily(p.url);
                BrowserEngine.BrowserTab cur = engine.activeTab();
                engine.createTab(p.url, cur != null && cur.isPrivate, true);
            }
        });
        bBot.addView(this.bannerOpenTabBtn, new LinearLayout.LayoutParams(Ui.dp(act, 40), Ui.dp(act, 38)));

        this.bannerMenuBtn = new LinearLayout(act);
        this.bannerMenuBtn.setGravity(Gravity.CENTER);
        this.bannerMenuBtn.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 8, act)));
        this.bannerMenuBtn.addView(Icons.view(act, Icons.Kind.MENU, 21, Ui.text(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 21), Ui.dp(act, 21)));
        this.bannerMenuBtn.setOnClickListener(v -> {
            main.removeCallbacks(hideBannerTask);
            if (activeBannerPopup != null) {
                showBlockedPopupActionSheet(activeBannerPopup);
            }
        });
        LinearLayout.LayoutParams bmLp = new LinearLayout.LayoutParams(Ui.dp(act, 40), Ui.dp(act, 38));
        bmLp.leftMargin = Ui.dp(act, 4);
        bBot.addView(this.bannerMenuBtn, bmLp);
        this.popupBanner.addView(bBot);

        int maxBannerW = Math.min(act.getResources().getDisplayMetrics().widthPixels - Ui.dp(act, 28), Ui.dp(act, 420));
        FrameLayout.LayoutParams bannerLp = new FrameLayout.LayoutParams(
                maxBannerW, ViewGroup.LayoutParams.WRAP_CONTENT);
        bannerLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        bannerLp.bottomMargin = Ui.dp(act, 14);
        this.webArea.addView(this.popupBanner, bannerLp);

        // === 6B. Floating "Buka di [Aplikasi]?" Consent Banner (Never hijacks browsing automatically) ===
        this.extAppBanner = new LinearLayout(act);
        this.extAppBanner.setOrientation(LinearLayout.HORIZONTAL);
        this.extAppBanner.setGravity(Gravity.CENTER_VERTICAL);
        this.extAppBanner.setBackground(Ui.outlined(bannerBg, Ui.accent(act), 1, Ui.radius(act), act));
        this.extAppBanner.setElevation(Ui.dp(act, 12));
        this.extAppBanner.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 10));
        this.extAppBanner.setVisibility(View.GONE);
        this.extAppBanner.setClickable(true);

        this.extAppBannerIcon = new ImageView(act);
        this.extAppBannerIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        this.extAppBanner.addView(this.extAppBannerIcon, new LinearLayout.LayoutParams(Ui.dp(act, 28), Ui.dp(act, 28)));

        LinearLayout extCol = new LinearLayout(act);
        extCol.setOrientation(LinearLayout.VERTICAL);
        extCol.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 8), 0);
        this.extAppBannerTitleTv = Ui.text(act, "Buka di aplikasi?", 13.5f, Ui.text(act), true);
        this.extAppBannerTitleTv.setSingleLine(true);
        this.extAppBannerTitleTv.setEllipsize(TextUtils.TruncateAt.END);
        extCol.addView(this.extAppBannerTitleTv);
        this.extAppBannerSubTv = Ui.text(act, "Tautan aplikasi eksternal ditahan", 11.0f, Ui.muted(act), false);
        this.extAppBannerSubTv.setSingleLine(true);
        this.extAppBannerSubTv.setEllipsize(TextUtils.TruncateAt.END);
        extCol.addView(this.extAppBannerSubTv);
        this.extAppBanner.addView(extCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        this.extAppBannerOpenPill = Ui.text(act, "Buka", 12.0f, Ui.onAccent(act), true);
        this.extAppBannerOpenPill.setSingleLine(true);
        this.extAppBannerOpenPill.setIncludeFontPadding(false);
        this.extAppBannerOpenPill.setBackground(Ui.ripple(act, Ui.rounded(Ui.accent(act), 14, act)));
        this.extAppBannerOpenPill.setPadding(Ui.dp(act, 13), Ui.dp(act, 7), Ui.dp(act, 13), Ui.dp(act, 7));
        this.extAppBannerOpenPill.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            List<ExternalAppHelper.AppTarget> targets = activeExtTargets;
            hideExternalAppBanner();
            if (targets != null && !targets.isEmpty()) {
                if (targets.size() == 1) {
                    ExternalAppHelper.AppTarget primary = targets.get(0);
                    if (!ExternalAppHelper.launchTarget(act, primary)) {
                        toast("Gagal membuka " + primary.label);
                    }
                } else {
                    showExternalAppsPickerSheet(targets);
                }
            }
        });
        this.extAppBanner.addView(this.extAppBannerOpenPill, Ui.wrapParams());

        LinearLayout extCloseBtn = Ui.iconButton(act, Icons.Kind.CLOSE, 14, Ui.muted(act), Color.TRANSPARENT, 10);
        extCloseBtn.setOnClickListener(v -> hideExternalAppBanner());
        LinearLayout.LayoutParams extCloseLp = new LinearLayout.LayoutParams(Ui.dp(act, 30), Ui.dp(act, 30));
        extCloseLp.leftMargin = Ui.dp(act, 4);
        this.extAppBanner.addView(extCloseBtn, extCloseLp);

        FrameLayout.LayoutParams extBannerLp = new FrameLayout.LayoutParams(
                maxBannerW, ViewGroup.LayoutParams.WRAP_CONTENT);
        extBannerLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        extBannerLp.bottomMargin = Ui.dp(act, 14);
        this.webArea.addView(this.extAppBanner, extBannerLp);

        // === 6C. Real-Time Search Suggestions Overlay (Anchored to Address Bar Top/Bottom) ===
        this.suggestOverlay = new FrameLayout(act);
        this.suggestOverlay.setBackgroundColor(Color.argb(120, 0, 0, 0));
        this.suggestOverlay.setElevation(Ui.dp(act, 16));
        this.suggestOverlay.setVisibility(View.GONE);
        this.suggestOverlay.setClickable(true);
        this.suggestOverlay.setOnClickListener(v -> {
            hideSuggestionsOverlay();
            urlInput.clearFocus();
            hideKeyboard(urlInput);
        });

        this.suggestCard = new LinearLayout(act);
        this.suggestCard.setOrientation(LinearLayout.VERTICAL);
        this.suggestCard.setBackground(Ui.outlined(Ui.card(act), Ui.border(act), 1, Ui.radius(act), act));
        this.suggestCard.setElevation(Ui.dp(act, 12));
        this.suggestCard.setClickable(true);

        LinearLayout sugHeader = new LinearLayout(act);
        sugHeader.setOrientation(LinearLayout.HORIZONTAL);
        sugHeader.setGravity(Gravity.CENTER_VERTICAL);
        sugHeader.setPadding(Ui.dp(act, 12), Ui.dp(act, 9), Ui.dp(act, 10), Ui.dp(act, 8));
        this.suggestHeaderLogo = Icons.searchEngineLogoView(act, Settings.browserSearchEngine(act), 18);
        sugHeader.addView(this.suggestHeaderLogo, new LinearLayout.LayoutParams(Ui.dp(act, 18), Ui.dp(act, 18)));
        this.suggestHeaderTv = Ui.text(act, "Saran pencarian", 11.5f, Ui.muted(act), true);
        this.suggestHeaderTv.setSingleLine(true);
        this.suggestHeaderTv.setEllipsize(TextUtils.TruncateAt.END);
        this.suggestHeaderTv.setPadding(Ui.dp(act, 8), 0, Ui.dp(act, 6), 0);
        sugHeader.addView(this.suggestHeaderTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView sugSwitchEng = Ui.text(act, "Ganti", 11.0f, Ui.accent(act), true);
        sugSwitchEng.setSingleLine(true);
        sugSwitchEng.setIncludeFontPadding(false);
        sugSwitchEng.setBackground(Ui.ripple(act, Ui.rounded(Ui.accentSoft(act), 10, act)));
        sugSwitchEng.setPadding(Ui.dp(act, 9), Ui.dp(act, 4), Ui.dp(act, 9), Ui.dp(act, 4));
        sugSwitchEng.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            showSearchEnginePicker();
        });
        sugHeader.addView(sugSwitchEng, Ui.wrapParams());
        this.suggestCard.addView(sugHeader);

        View sugDiv = new View(act);
        sugDiv.setBackgroundColor(Ui.border(act));
        this.suggestCard.addView(sugDiv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 1)));

        ScrollView sugScroll = new ScrollView(act);
        sugScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        this.suggestListBox = new LinearLayout(act);
        this.suggestListBox.setOrientation(LinearLayout.VERTICAL);
        this.suggestListBox.setPadding(Ui.dp(act, 6), Ui.dp(act, 4), Ui.dp(act, 6), Ui.dp(act, 6));
        sugScroll.addView(this.suggestListBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        this.suggestCard.addView(sugScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams scardLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scardLp.setMargins(Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 10), Ui.dp(act, 8));
        this.suggestOverlay.addView(this.suggestCard, scardLp);

        this.webArea.addView(this.suggestOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // === 7. Floating "Putar di VZDM Player" Pill ===
        this.playerFloatPill = new LinearLayout(act);
        this.playerFloatPill.setOrientation(LinearLayout.HORIZONTAL);
        this.playerFloatPill.setGravity(Gravity.CENTER_VERTICAL);
        this.playerFloatPill.setBackground(Ui.outlined(Ui.card(act), Ui.accent(act), 1, 24, act));
        this.playerFloatPill.setElevation(Ui.dp(act, 8));
        this.playerFloatPill.setPadding(Ui.dp(act, 12), Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 8));
        this.playerFloatPill.setVisibility(View.GONE);
        this.playerFloatPill.addView(Icons.view(act, Icons.Kind.VIDEO, 18, Ui.accent(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 18), Ui.dp(act, 18)));

        LinearLayout pfCol = new LinearLayout(act);
        pfCol.setOrientation(LinearLayout.VERTICAL);
        pfCol.setPadding(Ui.dp(act, 9), 0, Ui.dp(act, 8), 0);
        pfCol.addView(Ui.text(act, "Putar di VZDM Player", 12.5f, Ui.text(act), true));
        this.playerFloatSubTv = Ui.text(act, "", 10.5f, Ui.muted(act), false);
        this.playerFloatSubTv.setSingleLine(true);
        this.playerFloatSubTv.setEllipsize(TextUtils.TruncateAt.END);
        pfCol.addView(this.playerFloatSubTv);
        this.playerFloatPill.addView(pfCol, Ui.wrapParams());

        LinearLayout pfClose = Ui.iconButton(act, Icons.Kind.CLOSE, 13, Ui.muted(act), Color.TRANSPARENT, 12);
        pfClose.setOnClickListener(v -> hidePlayerFloatPill());
        this.playerFloatPill.addView(pfClose, new LinearLayout.LayoutParams(Ui.dp(act, 28), Ui.dp(act, 28)));
        this.playerFloatPill.setOnClickListener(v -> {
            BrowserEngine.SniffedMedia m = activeFloatMedia;
            hidePlayerFloatPill();
            if (m != null) launchVzdmPlayer(m);
        });

        FrameLayout.LayoutParams pfLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pfLp.gravity = Gravity.BOTTOM | Gravity.START;
        pfLp.setMargins(Ui.dp(act, 14), 0, 0, Ui.dp(act, 16));
        this.webArea.addView(this.playerFloatPill, pfLp);

        // === 7A. Auto Fullscreen Streaming Prompt ("Tonton di VZDM Player?") ===
        this.fullscreenPromptBar = new LinearLayout(act);
        this.fullscreenPromptBar.setOrientation(LinearLayout.HORIZONTAL);
        this.fullscreenPromptBar.setGravity(Gravity.CENTER_VERTICAL);
        this.fullscreenPromptBar.setBackground(Ui.outlined(
                Color.argb(232, 10, 10, 12), Ui.accent(act), 1, 24, act));
        this.fullscreenPromptBar.setElevation(Ui.dp(act, 14));
        this.fullscreenPromptBar.setPadding(Ui.dp(act, 14), Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 8));
        this.fullscreenPromptBar.setVisibility(View.GONE);
        this.fullscreenPromptBar.setClickable(true);
        this.fullscreenPromptBar.addView(Icons.view(act, Icons.Kind.VIDEO, 18, Ui.accent(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 18), Ui.dp(act, 18)));

        LinearLayout fsCol = new LinearLayout(act);
        fsCol.setOrientation(LinearLayout.VERTICAL);
        fsCol.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 10), 0);
        TextView fsTitleTv = Ui.text(act, "Tonton di VZDM Player?", 12.5f, Color.WHITE, true);
        fsTitleTv.setSingleLine(true);
        fsCol.addView(fsTitleTv);
        this.fsPromptSubTv = Ui.text(act, "Stream HD dengan filter & kontrol penuh", 10.5f, Color.parseColor("#B8C4D4"), false);
        this.fsPromptSubTv.setSingleLine(true);
        this.fsPromptSubTv.setEllipsize(TextUtils.TruncateAt.END);
        this.fsPromptSubTv.setMaxWidth(Ui.dp(act, 175));
        fsCol.addView(this.fsPromptSubTv);
        this.fullscreenPromptBar.addView(fsCol, Ui.wrapParams());

        TextView fsPlayBtn = Ui.text(act, "Putar", 12.0f, Ui.onAccent(act), true);
        fsPlayBtn.setSingleLine(true);
        fsPlayBtn.setIncludeFontPadding(false);
        fsPlayBtn.setBackground(Ui.ripple(act, Ui.rounded(Ui.accent(act), 16, act)));
        fsPlayBtn.setPadding(Ui.dp(act, 13), Ui.dp(act, 7), Ui.dp(act, 13), Ui.dp(act, 7));
        fsPlayBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            BrowserEngine.SniffedMedia m = activeFsMedia;
            hideFullscreenPrompt();
            BrowserEngine.BrowserTab cur = engine.activeTab();
            if (cur != null && cur.isFullscreen) {
                cur.session.exitFullScreen();
            }
            if (m != null) {
                launchVzdmPlayer(m);
            }
        });
        this.fullscreenPromptBar.addView(fsPlayBtn, Ui.wrapParams());

        LinearLayout fsClose = Ui.iconButton(act, Icons.Kind.CLOSE, 13, Color.parseColor("#B8C4D4"), Color.TRANSPARENT, 12);
        fsClose.setOnClickListener(v -> {
            fsPromptDismissedForSession = true;
            hideFullscreenPrompt();
        });
        LinearLayout.LayoutParams fscLp = new LinearLayout.LayoutParams(Ui.dp(act, 28), Ui.dp(act, 28));
        fscLp.leftMargin = Ui.dp(act, 4);
        this.fullscreenPromptBar.addView(fsClose, fscLp);

        FrameLayout.LayoutParams fsBarLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fsBarLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        fsBarLp.bottomMargin = Ui.dp(act, 68);
        this.webArea.addView(this.fullscreenPromptBar, fsBarLp);

        // === 7B. Drop-to-Hide Zone for Floating Media Pill ===
        this.mediaHideZone = new LinearLayout(act);
        this.mediaHideZone.setOrientation(LinearLayout.HORIZONTAL);
        this.mediaHideZone.setGravity(Gravity.CENTER);
        this.mediaHideZone.setBackground(Ui.outlined(Ui.card(act), Ui.border(act), 1, 24, act));
        this.mediaHideZone.setElevation(Ui.dp(act, 11));
        this.mediaHideZone.setPadding(Ui.dp(act, 16), Ui.dp(act, 10), Ui.dp(act, 18), Ui.dp(act, 10));
        this.mediaHideZone.setVisibility(View.GONE);
        this.mediaHideIcon = Icons.view(act, Icons.Kind.CLOSE, 16, Ui.muted(act));
        this.mediaHideZone.addView(this.mediaHideIcon,
                new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));
        this.mediaHideTv = Ui.text(act, "Sembunyikan", 12.5f, Ui.text(act), true);
        this.mediaHideTv.setSingleLine(true);
        this.mediaHideTv.setIncludeFontPadding(false);
        this.mediaHideTv.setPadding(Ui.dp(act, 7), 0, 0, 0);
        this.mediaHideZone.addView(this.mediaHideTv, Ui.wrapParams());
        FrameLayout.LayoutParams mhzLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mhzLp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        mhzLp.bottomMargin = Ui.dp(act, 22);
        this.webArea.addView(this.mediaHideZone, mhzLp);

        // === 7C. Floating Draggable & Hideable "Media Terdeteksi" Pill ===
        this.mediaFloatBtn = new LinearLayout(act);
        this.mediaFloatBtn.setOrientation(LinearLayout.HORIZONTAL);
        this.mediaFloatBtn.setGravity(Gravity.CENTER);
        this.mediaFloatBtn.setBackground(Ui.ripple(act, Ui.outlined(
                Ui.accent(act), Ui.withAlpha(Color.WHITE, 55), 1, 24, act)));
        this.mediaFloatBtn.setElevation(Ui.dp(act, 12));
        this.mediaFloatBtn.setPadding(Ui.dp(act, 14), Ui.dp(act, 10), Ui.dp(act, 14), Ui.dp(act, 10));
        this.mediaFloatBtn.setMinimumHeight(Ui.dp(act, 46));
        this.mediaFloatBtn.setVisibility(View.GONE);
        this.mediaFloatIcon = Icons.view(act, Icons.Kind.VIDEO, 20, Ui.onAccent(act));
        this.mediaFloatBtn.addView(this.mediaFloatIcon,
                new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));
        this.mediaFloatCountTv = Ui.text(act, "1", 13.0f, Ui.onAccent(act), true);
        this.mediaFloatCountTv.setSingleLine(true);
        this.mediaFloatCountTv.setIncludeFontPadding(false);
        this.mediaFloatCountTv.setPadding(Ui.dp(act, 6), 0, 0, 0);
        this.mediaFloatBtn.addView(this.mediaFloatCountTv, Ui.wrapParams());
        FrameLayout.LayoutParams mfLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mfLp.gravity = Gravity.TOP | Gravity.START;
        this.webArea.addView(this.mediaFloatBtn, mfLp);
        setupMediaFloatDrag();
        this.webArea.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (!mediaFloatDragging && mediaFloatBtn.getVisibility() == View.VISIBLE
                    && ((r - l) != (or - ol) || (b - t) != (ob - ot))) {
                positionMediaFloatBtn(false);
            }
        });

        // === 8. Dock 2 (Main Customizable Action Dock) & Dock 3 (Optional Secondary Dock) ===
        this.dock1Bar = new LinearLayout(act);
        this.dock1Bar.setOrientation(LinearLayout.HORIZONTAL);
        this.dock1Bar.setGravity(Gravity.CENTER_VERTICAL);
        this.dock1Bar.setBackgroundColor(Ui.toolbarBg(act));
        this.dock1Bar.setPadding(Ui.dp(act, 8), Ui.dp(act, 4), Ui.dp(act, 8), Ui.dp(act, 6));

        this.dock2Bar = new LinearLayout(act);
        this.dock2Bar.setOrientation(LinearLayout.HORIZONTAL);
        this.dock2Bar.setGravity(Gravity.CENTER_VERTICAL);
        this.dock2Bar.setBackgroundColor(Ui.toolbarBg(act));
        this.dock2Bar.setPadding(Ui.dp(act, 8), Ui.dp(act, 3), Ui.dp(act, 8), Ui.dp(act, 3));

        applyBarSizes();
        applyLayoutArrangement();
        this.engine.addListener(this.engineListener);
        syncUi();
    }

    private void applyBarSizes() {
        int addrPadV = Ui.dp(act, Settings.browserAddrBarPadVDp(act));
        topBar.setPadding(Ui.dp(act, 12), addrPadV, Ui.dp(act, 12), Math.max(Ui.dp(act, 3), addrPadV - Ui.dp(act, 1)));
        urlPill.setMinimumHeight(Ui.dp(act, Settings.browserAddrBarHeightDp(act)));
        urlInput.setTextSize(Ui.sp(act, Settings.browserAddrBarTextSp(act)));

        int engDp = Settings.browserAddrBarEngineDp(act);
        int engPx = Ui.dp(act, engDp);
        ViewGroup.LayoutParams engLp = addrEngineLogoIv.getLayoutParams();
        if (engLp != null) {
            engLp.width = engPx;
            engLp.height = engPx;
            addrEngineLogoIv.setLayoutParams(engLp);
        }
        String engName = Settings.browserSearchEngine(act);
        lastEngineLogoKey = engName + "|" + engDp;
        addrEngineLogoIv.setImageDrawable(Icons.searchEngineLogo(act, engName, engDp));

        int addrIconDp = Settings.browserAddrBarIconDp(act);
        int addrIconPx = Ui.dp(act, addrIconDp);
        ViewGroup.LayoutParams shLp = shieldIcon.getLayoutParams();
        if (shLp != null) {
            shLp.width = addrIconPx;
            shLp.height = addrIconPx;
            shieldIcon.setLayoutParams(shLp);
        }
        ViewGroup.LayoutParams rlIconLp = reloadIcon.getLayoutParams();
        if (rlIconLp != null) {
            rlIconLp.width = addrIconPx;
            rlIconLp.height = addrIconPx;
            reloadIcon.setLayoutParams(rlIconLp);
        }
        int rlHitPx = Ui.dp(act, Math.max(34, Settings.browserAddrBarHeightDp(act) - 6));
        ViewGroup.LayoutParams rlBtnLp = reloadBtn.getLayoutParams();
        if (rlBtnLp != null) {
            rlBtnLp.width = rlHitPx;
            rlBtnLp.height = rlHitPx;
            reloadBtn.setLayoutParams(rlBtnLp);
        }

        int quickIconDp = Math.max(21, addrIconDp + 2);
        int quickIconPx = Ui.dp(act, quickIconDp);
        int qBtnW = Ui.dp(act, Math.max(36, quickIconDp + 14));
        int qBtnH = Ui.dp(act, Math.max(38, Settings.browserAddrBarHeightDp(act) - 2));
        resizeQuickBtn(addrNewTabBtn, addrNewTabIcon, qBtnW, qBtnH, quickIconPx);
        resizeQuickBtn(addrTabsBtn, addrTabsIcon, qBtnW, qBtnH, quickIconPx);
        resizeQuickBtn(addrMenuBtn, addrMenuIcon, Math.max(Ui.dp(act, 34), qBtnW - Ui.dp(act, 2)), qBtnH, quickIconPx);

        int dockPadV = Ui.dp(act, Settings.browserDockPadVDp(act));
        dock1Bar.setPadding(Ui.dp(act, 8), dockPadV, Ui.dp(act, 8), dockPadV + Ui.dp(act, 1));
        int dock2PadV = Ui.dp(act, Settings.browserDock2PadVDp(act));
        dock2Bar.setPadding(Ui.dp(act, 8), dock2PadV, Ui.dp(act, 8), dock2PadV);
    }

    private void resizeQuickBtn(LinearLayout btn, ImageView icon, int wPx, int hPx, int iconPx) {
        if (btn != null && btn.getLayoutParams() != null) {
            ViewGroup.LayoutParams lp = btn.getLayoutParams();
            lp.width = wPx;
            lp.height = hPx;
            btn.setLayoutParams(lp);
        }
        if (icon != null && icon.getLayoutParams() != null) {
            ViewGroup.LayoutParams ilp = icon.getLayoutParams();
            ilp.width = iconPx;
            ilp.height = iconPx;
            icon.setLayoutParams(ilp);
        }
    }

    private boolean isActionDockVisible() {
        return Settings.browserDock1Enabled(act);
    }

    private boolean shouldShowAddrQuickBtns(boolean urlFocused) {
        if (urlFocused) return false;
        String m = Settings.browserAddrQuickBtnsMode(act);
        if ("Selalu".equals(m)) return true;
        if ("Mati".equals(m)) return false;
        return !isActionDockVisible();
    }

    private void syncAddrQuickButtons(BrowserEngine.BrowserTab cur, boolean urlFocused) {
        boolean show = shouldShowAddrQuickBtns(urlFocused);
        addrQuickRow.setVisibility(show ? View.VISIBLE : View.GONE);
        int addrPadV = Ui.dp(act, Settings.browserAddrBarPadVDp(act));
        topBar.setPadding(Ui.dp(act, show ? 10 : 12), addrPadV,
                Ui.dp(act, show ? 6 : 12), Math.max(Ui.dp(act, 3), addrPadV - Ui.dp(act, 1)));
        if (!show) return;
        int iconDp = Math.max(21, Settings.browserAddrBarIconDp(act) + 2);
        int tabCount = engine.tabs().size();
        boolean isPriv = cur != null && cur.isPrivate;
        int tbIcon = Ui.toolbarIcon(act);
        int tabColor = isPriv ? Ui.accent(act) : tbIcon;
        addrNewTabIcon.setImageDrawable(Icons.of(act, Icons.Kind.ADD, iconDp, tbIcon));
        addrTabsIcon.setImageDrawable(Icons.tabCount(act, tabCount, iconDp, tabColor));
        addrMenuIcon.setImageDrawable(Icons.of(act, Icons.Kind.MENU, iconDp, tbIcon));
    }

    private TextView miniBadgeTv() {
        TextView tv = Ui.text(act, "", 9.5f, Ui.onAccent(act), true);
        tv.setSingleLine(true);
        tv.setIncludeFontPadding(false);
        tv.setGravity(Gravity.CENTER);
        tv.setMinWidth(Ui.dp(act, 15));
        tv.setPadding(Ui.dp(act, 4), Ui.dp(act, 1), Ui.dp(act, 4), Ui.dp(act, 1));
        tv.setBackground(Ui.rounded(Ui.accent(act), 10, act));
        tv.setVisibility(View.GONE);
        return tv;
    }

    private void applyToolbarColors() {
        int tbBg = Ui.toolbarBg(act);
        int tbIcon = Ui.toolbarIcon(act);
        int tbMuted = Ui.toolbarMuted(act);
        int tbBorder = Ui.toolbarBorder(act);
        topBar.setBackgroundColor(tbBg);
        dock1Bar.setBackgroundColor(tbBg);
        dock2Bar.setBackgroundColor(tbBg);
        tabStripBar.setBackgroundColor(tbBg);
        homeEditBar.setBackgroundColor(tbBg);
        urlInput.setTextColor(tbIcon);
        urlInput.setHintTextColor(tbMuted);
        if (addrEngineArrow != null) {
            addrEngineArrow.setImageDrawable(Icons.of(act, Icons.Kind.CHEVRON_DOWN, 12, tbMuted));
        }
        if (stripAddIcon != null) {
            stripAddIcon.setImageDrawable(Icons.of(act, Icons.Kind.ADD, 17, tbIcon));
        }
        progressTrack.setBackgroundColor(tbBorder);
    }

    private void applyLayoutArrangement() {
        boolean bottomAddr = "Bawah".equals(Settings.browserAddressBarPos(act));
        boolean showStrip = Settings.browserShowTabStrip(act);
        boolean showProg = Settings.browserShowProgressBar(act);
        boolean showDock1 = isActionDockVisible();
        String dock2Mode = Settings.browserDock2Mode(act);
        boolean dock2Top = "Atas".equals(dock2Mode);
        boolean dock2Bottom = "Bawah".equals(dock2Mode);

        applyToolbarColors();
        styleUrlPill(urlInput.hasFocus());
        int tbBorder = Ui.toolbarBorder(act);
        tabStripBar.setVisibility(showStrip ? View.VISIBLE : View.GONE);
        progressTrack.setVisibility(showProg ? View.VISIBLE : View.GONE);
        dock1Bar.setVisibility(showDock1 ? View.VISIBLE : View.GONE);
        dock2Bar.setVisibility((dock2Top || dock2Bottom) ? View.VISIBLE : View.GONE);

        // Only detach/re-attach root views (including webArea/GeckoView/homeFrame) when the structural
        // toolbar arrangement actually changed! Toggling homepage logo/title/shortcuts must NEVER detach GeckoView!
        String arrSig = bottomAddr + "|" + showStrip + "|" + showProg + "|" + showDock1
                + "|" + dock2Mode + "|" + (tbBorder != Color.TRANSPARENT) + "|" + tbBorder;
        if (arrSig.equals(lastArrangementSignature) && root.getChildCount() > 0) {
            return;
        }
        lastArrangementSignature = arrSig;
        root.removeAllViews();

        LinearLayout.LayoutParams matchWrap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        LinearLayout.LayoutParams progLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 2));
        LinearLayout.LayoutParams webLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);

        if (!bottomAddr) {
            // Searchbar Dock on Top + Separate Action Dock on Bottom
            root.addView(topBar, matchWrap);
            root.addView(tabStripBar, matchWrap);
            if (dock2Top) root.addView(dock2Bar, matchWrap);
            root.addView(progressTrack, progLp);
            root.addView(findBar, matchWrap);
            root.addView(webArea, webLp);
            if ((dock2Bottom || showDock1) && tbBorder != Color.TRANSPARENT) {
                View sep = new View(act);
                sep.setBackgroundColor(tbBorder);
                root.addView(sep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 1)));
            }
            if (dock2Bottom) root.addView(dock2Bar, matchWrap);
            root.addView(dock1Bar, matchWrap);
        } else {
            // 2-Dock Bottom Architecture (Firefox/Fenix Reference Style):
            // Full-width Searchbar Dock + Separate Spacious Action Dock right underneath!
            root.addView(tabStripBar, matchWrap);
            if (dock2Top) root.addView(dock2Bar, matchWrap);
            root.addView(findBar, matchWrap);
            root.addView(webArea, webLp);
            root.addView(progressTrack, progLp);
            if (tbBorder != Color.TRANSPARENT) {
                View topSep = new View(act);
                topSep.setBackgroundColor(tbBorder);
                root.addView(topSep, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 1)));
            }
            root.addView(topBar, matchWrap);
            if (dock2Bottom) root.addView(dock2Bar, matchWrap);
            root.addView(dock1Bar, matchWrap);
        }
    }

    private void styleUrlPill(boolean focused) {
        String style = Settings.browserAddressBarStyle(act);
        int radius;
        int borderColor;
        int fillColor = Ui.toolbarPillBg(act);
        int baseBorder = Ui.toolbarBorder(act);
        if ("Kotak".equals(style)) {
            radius = 10;
            borderColor = focused ? Ui.accent(act) : baseBorder;
        } else if ("Minimal".equals(style)) {
            radius = 16;
            borderColor = focused ? Ui.accent(act) : Color.TRANSPARENT;
            fillColor = Ui.withAlpha(fillColor, 195);
        } else {
            radius = 26;
            borderColor = focused ? Ui.accent(act) : baseBorder;
        }
        urlPill.setBackground(Ui.outlined(fillColor, borderColor, 1, radius, act));
    }

    public View view() {
        return this.root;
    }

    public void setActiveDownloadCount(int count) {
        this.activeDownloadCount = Math.max(0, count);
        if (!detached) {
            main.post(() -> {
                lastDockSignature = "";
                syncDocks(engine.activeTab());
            });
        }
    }

    public void onConfigurationChanged() {
        if (detached) return;
        if (popupBanner != null && popupBanner.getLayoutParams() != null) {
            int maxBannerW = Math.min(act.getResources().getDisplayMetrics().widthPixels - Ui.dp(act, 28), Ui.dp(act, 420));
            popupBanner.getLayoutParams().width = maxBannerW;
            popupBanner.requestLayout();
            if (extAppBanner != null && extAppBanner.getLayoutParams() != null) {
                extAppBanner.getLayoutParams().width = maxBannerW;
                extAppBanner.requestLayout();
            }
        }
        main.post(() -> {
            if (!detached && !mediaFloatDragging && mediaFloatBtn.getVisibility() == View.VISIBLE) {
                positionMediaFloatBtn(false);
            }
        });
    }

    public void refreshLayoutPrefs() {
        if (detached) return;
        lastHomeSignature = "";
        lastTabStripSignature = "";
        lastDockSignature = "";
        applyBarSizes();
        applyLayoutArrangement();
        applyHomeWallpaper();
        syncUi();
    }

    public void onTabBecameVisible() {
        if (detached) return;
        lastHomeSignature = "";
        syncUi();
        if (homeFrame != null && homeFrame.getVisibility() == View.VISIBLE) {
            homeFrame.requestLayout();
            homeScroll.requestLayout();
            homeContent.requestLayout();
        }
    }

    public void openUrl(String url) {
        if (url == null || url.trim().isEmpty()) return;
        engine.loadUrlInActiveTab(url);
        syncUi();
    }

    public void openTabsSheet() {
        if (!detached) {
            showTabsSheet();
        }
    }

    private void setupMediaFloatDrag() {
        final float touchSlop = ViewConfiguration.get(act).getScaledTouchSlop();
        final float[] downRaw = new float[2];
        final float[] startPos = new float[2];
        final boolean[] hoverHide = {false};

        mediaFloatBtn.setOnTouchListener((v, ev) -> {
            int action = ev.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    downRaw[0] = ev.getRawX();
                    downRaw[1] = ev.getRawY();
                    startPos[0] = v.getX();
                    startPos[1] = v.getY();
                    mediaFloatDragging = false;
                    hoverHide[0] = false;
                    v.animate().cancel();
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getRawX() - downRaw[0];
                    float dy = ev.getRawY() - downRaw[1];
                    if (!mediaFloatDragging && Math.hypot(dx, dy) > touchSlop) {
                        mediaFloatDragging = true;
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        v.animate().scaleX(1.07f).scaleY(1.07f).setDuration(110L).start();
                        showMediaHideZone(true);
                    }
                    if (mediaFloatDragging) {
                        int parentW = webArea.getWidth();
                        int parentH = webArea.getHeight();
                        int bw = Math.max(v.getWidth(), Ui.dp(act, 56));
                        int bh = Math.max(v.getHeight(), Ui.dp(act, 46));
                        int pad = Ui.dp(act, 8);
                        float nx = Math.max(pad, Math.min(Math.max(pad, parentW - bw - pad), startPos[0] + dx));
                        float ny = Math.max(pad, Math.min(Math.max(pad, parentH - bh - pad), startPos[1] + dy));
                        v.setX(nx);
                        v.setY(ny);

                        boolean nowHover = isOverMediaHideZone(nx + bw * 0.5f, ny + bh * 0.5f);
                        if (nowHover != hoverHide[0]) {
                            hoverHide[0] = nowHover;
                            if (nowHover) v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                            styleMediaHideZone(nowHover);
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (!mediaFloatDragging) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        BrowserEngine.BrowserTab cur = engine.activeTab();
                        boolean openImages = cur != null && cur.sniffedMedia.isEmpty() && !cur.sniffedImages.isEmpty();
                        showMediaSnifferSheet(openImages);
                        return true;
                    }
                    mediaFloatDragging = false;
                    showMediaHideZone(false);
                    if (hoverHide[0]) {
                        hoverHide[0] = false;
                        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                        BrowserEngine.BrowserTab cur = engine.activeTab();
                        if (cur != null) cur.mediaFloatHidden = true;
                        v.animate().scaleX(0.4f).scaleY(0.4f).alpha(0f).setDuration(150L).withEndAction(() -> {
                            v.setVisibility(View.GONE);
                            v.setScaleX(1f);
                            v.setScaleY(1f);
                            v.setAlpha(1f);
                            updatePopupBannerPosition();
                        }).start();
                        toast("Tombol media disembunyikan · Buka dari Menu → Media");
                    } else {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(120L).start();
                        snapAndSaveMediaFloatPos();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    mediaFloatDragging = false;
                    hoverHide[0] = false;
                    showMediaHideZone(false);
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                    positionMediaFloatBtn(true);
                    return true;
                default:
                    return false;
            }
        });
    }

    private void showMediaHideZone(boolean show) {
        mediaHideZone.animate().cancel();
        if (show) {
            styleMediaHideZone(false);
            mediaHideZone.setVisibility(View.VISIBLE);
            mediaHideZone.setAlpha(0f);
            mediaHideZone.setTranslationY(Ui.dp(act, 24));
            mediaHideZone.animate().alpha(1f).translationY(0f).setDuration(160L)
                    .setInterpolator(new DecelerateInterpolator(2.0f)).start();
        } else if (mediaHideZone.getVisibility() == View.VISIBLE) {
            mediaHideZone.animate().alpha(0f).translationY(Ui.dp(act, 20)).setDuration(140L)
                    .withEndAction(() -> mediaHideZone.setVisibility(View.GONE)).start();
        }
    }

    private void styleMediaHideZone(boolean active) {
        int danger = Ui.danger(act);
        if (active) {
            mediaHideZone.setBackground(Ui.outlined(Ui.blend(Ui.card(act), danger, 0.25f), danger, 2, 24, act));
            mediaHideIcon.setImageDrawable(Icons.of(act, Icons.Kind.CLOSE, 16, danger));
            mediaHideTv.setTextColor(danger);
            mediaHideZone.animate().scaleX(1.08f).scaleY(1.08f).setDuration(100L).start();
        } else {
            mediaHideZone.setBackground(Ui.outlined(Ui.card(act), Ui.border(act), 1, 24, act));
            mediaHideIcon.setImageDrawable(Icons.of(act, Icons.Kind.CLOSE, 16, Ui.muted(act)));
            mediaHideTv.setTextColor(Ui.text(act));
            mediaHideZone.animate().scaleX(1.0f).scaleY(1.0f).setDuration(100L).start();
        }
    }

    private boolean isOverMediaHideZone(float cx, float cy) {
        if (mediaHideZone.getVisibility() != View.VISIBLE) return false;
        int slop = Ui.dp(act, 30);
        float left = mediaHideZone.getLeft() - slop;
        float right = mediaHideZone.getRight() + slop;
        float top = mediaHideZone.getTop() - slop;
        float bottom = mediaHideZone.getBottom() + slop;
        return cx >= left && cx <= right && cy >= top && cy <= bottom;
    }

    private void snapAndSaveMediaFloatPos() {
        int parentW = webArea.getWidth();
        int parentH = webArea.getHeight();
        if (parentW <= 0 || parentH <= 0) return;
        int bw = Math.max(mediaFloatBtn.getWidth(), Ui.dp(act, 56));
        int bh = Math.max(mediaFloatBtn.getHeight(), Ui.dp(act, 46));
        float cx = mediaFloatBtn.getX() + bw * 0.5f;
        boolean snapRight = cx >= parentW * 0.5f;
        int marginX = Ui.dp(act, 14);
        int minY = Ui.dp(act, 14);
        int maxY = Math.max(minY, parentH - bh - Ui.dp(act, 16));
        float clampedY = Math.max(minY, Math.min(maxY, mediaFloatBtn.getY()));
        float fracY = (maxY > minY) ? ((clampedY - minY) / (float) (maxY - minY)) : 0.84f;

        Settings.setBrowserMediaFloatRight(act, snapRight);
        Settings.setBrowserMediaFloatPosY(act, fracY);

        float targetX = snapRight ? Math.max(marginX, parentW - bw - marginX) : marginX;
        mediaFloatBtn.animate()
                .x(targetX)
                .y(clampedY)
                .setDuration(180L)
                .setInterpolator(new DecelerateInterpolator(2.0f))
                .withEndAction(this::updatePopupBannerPosition)
                .start();
    }

    private void positionMediaFloatBtn(boolean animate) {
        int parentW = webArea.getWidth();
        int parentH = webArea.getHeight();
        if (parentW <= 0 || parentH <= 0) return;
        int bw = mediaFloatBtn.getWidth();
        int bh = mediaFloatBtn.getHeight();
        if (bw <= 0 || bh <= 0) {
            mediaFloatBtn.measure(
                    View.MeasureSpec.makeMeasureSpec(parentW, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(parentH, View.MeasureSpec.AT_MOST));
            bw = Math.max(mediaFloatBtn.getMeasuredWidth(), Ui.dp(act, 56));
            bh = Math.max(mediaFloatBtn.getMeasuredHeight(), Ui.dp(act, 46));
        }
        int marginX = Ui.dp(act, 14);
        int minY = Ui.dp(act, 14);
        int maxY = Math.max(minY, parentH - bh - Ui.dp(act, 16));
        boolean onRight = Settings.browserMediaFloatRight(act);
        float fracY = Settings.browserMediaFloatPosY(act);
        float tx = onRight ? Math.max(marginX, parentW - bw - marginX) : marginX;
        float ty = minY + fracY * (maxY - minY);
        if (animate) {
            mediaFloatBtn.animate().x(tx).y(ty).setDuration(160L)
                    .setInterpolator(new DecelerateInterpolator(2.0f)).start();
        } else {
            mediaFloatBtn.setX(tx);
            mediaFloatBtn.setY(ty);
        }
    }

    public void openUrlInNewTab(String url, boolean privateMode) {
        if (url == null || url.trim().isEmpty()) return;
        engine.allowUrlTemporarily(url);
        boolean switchNow = Settings.browserSwitchToNewTab(act);
        engine.createTab(url, privateMode, switchNow);
        if (!switchNow) {
            toast("Dibuka di tab latar belakang");
        }
        syncUi();
    }

    public boolean handleBackPressed() {
        BrowserEngine.BrowserTab cur = engine.activeTab();
        if (cur != null && cur.isFullscreen) {
            cur.session.exitFullScreen();
            return true;
        }
        if (findBar.getVisibility() == View.VISIBLE) {
            closeFindBar();
            return true;
        }
        if (popupBanner.getVisibility() == View.VISIBLE) {
            hidePopupBanner();
            return true;
        }
        if (extAppBanner.getVisibility() == View.VISIBLE) {
            hideExternalAppBanner();
            return true;
        }
        if (suggestOverlay.getVisibility() == View.VISIBLE) {
            hideSuggestionsOverlay();
            urlInput.clearFocus();
            hideKeyboard(urlInput);
            return true;
        }
        if (playerFloatPill.getVisibility() == View.VISIBLE) {
            hidePlayerFloatPill();
            return true;
        }
        if (urlInput.hasFocus()) {
            urlInput.clearFocus();
            hideKeyboard(urlInput);
            return true;
        }
        if (homeEditMode) {
            exitHomeEditMode();
            return true;
        }
        // If user opened Home overlay manually from an active webpage, Back returns straight to that page
        if (cur != null && cur.showingHomeOverlay && !cur.isHomePage() && cur.homeOpenedManually) {
            cur.showingHomeOverlay = false;
            cur.homeOpenedManually = false;
            syncUi();
            return true;
        }
        if (cur != null && cur.canGoBack) {
            cur.session.goBack();
            return true;
        }
        if (cur != null) {
            String backMode = Settings.browserTabBackAction(act);
            if ("Tutup tab & kembali".equals(backMode)) {
                if (engine.tabs().size() > 1) {
                    engine.closeTab(engine.activeIndex());
                    return true;
                }
                // Protect last tab: fall through to Exit Confirmation instead of wiping it!
                return false;
            }
            if ("Tampilkan Beranda".equals(backMode)) {
                if (!cur.isShowingHome()) {
                    cur.showingHomeOverlay = true;
                    cur.homeOpenedManually = false;
                    hidePlayerFloatPill();
                    lastHomeSignature = "";
                    syncUi();
                    return true;
                }
                return false;
            }
            if ("Konfirmasi keluar".equals(backMode)) {
                return false;
            }
            // Default: "Pindah ke tab sebelumnya" — returns to previous/parent tab WITHOUT closing current tab!
            if (engine.switchToPreviousTab()) {
                return true;
            }
        }
        return false;
    }

    private void createTabAnimated(final boolean privateMode) {
        if (detached) return;
        webArea.animate().cancel();
        webArea.setPivotX(webArea.getWidth() > 0 ? webArea.getWidth() * 0.5f : 0f);
        webArea.setPivotY(webArea.getHeight() > 0 ? webArea.getHeight() * 0.5f : 0f);
        webArea.animate()
                .scaleX(0.90f)
                .scaleY(0.90f)
                .alpha(0.60f)
                .setDuration(90L)
                .setInterpolator(new DecelerateInterpolator(1.5f))
                .withEndAction(() -> {
                    if (detached) return;
                    engine.createTab(null, privateMode, true);
                    webArea.animate()
                            .scaleX(1.0f)
                            .scaleY(1.0f)
                            .alpha(1.0f)
                            .setDuration(220L)
                            .setInterpolator(new DecelerateInterpolator(2.0f))
                            .start();
                })
                .start();
        if (dock1Bar != null && dock1Bar.getVisibility() == View.VISIBLE) {
            dock1Bar.animate().cancel();
            dock1Bar.setScaleX(0.97f);
            dock1Bar.setScaleY(0.97f);
            dock1Bar.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .setDuration(220L)
                    .setInterpolator(new DecelerateInterpolator(2.0f))
                    .start();
        }
    }

    private final class PullRefreshFrameLayout extends FrameLayout {
        private final float touchSlop;
        private final float thresholdPx;
        private final float maxPullPx;
        private float downX;
        private float downY;
        private boolean pullCandidate = false;
        private boolean pulling = false;
        private boolean reachedThreshold = false;
        private float currentPullPx = 0f;

        PullRefreshFrameLayout(Context ctx) {
            super(ctx);
            this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
            this.thresholdPx = Ui.dp(ctx, 72);
            this.maxPullPx = Ui.dp(ctx, 118);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            if (!detached && !pullRefreshingAnim) {
                BrowserEngine.BrowserTab cur = engine.activeTab();
                int action = ev.getActionMasked();
                switch (action) {
                    case MotionEvent.ACTION_DOWN:
                        downX = ev.getX();
                        downY = ev.getY();
                        pulling = false;
                        reachedThreshold = false;
                        currentPullPx = 0f;
                        pullCandidate = (cur != null && !cur.isShowingHome() && !cur.isFullscreen && cur.scrollY <= 2);
                        break;
                    case MotionEvent.ACTION_POINTER_DOWN:
                        if (pulling) {
                            resetPullIndicator(false);
                        }
                        pullCandidate = false;
                        pulling = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (pullCandidate && cur != null && !cur.isShowingHome() && !cur.isFullscreen) {
                            float dx = ev.getX() - downX;
                            float dy = ev.getY() - downY;
                            if (!pulling) {
                                if (cur.scrollY > 4 || dy < -touchSlop) {
                                    pullCandidate = false;
                                } else if (dy > touchSlop * 1.4f && dy > Math.abs(dx) * 1.6f && cur.scrollY <= 2) {
                                    pulling = true;
                                }
                            }
                            if (pulling) {
                                if (dy <= 0f) {
                                    resetPullIndicator(false);
                                    pulling = false;
                                } else {
                                    float pulled = Math.min(maxPullPx, (dy - touchSlop) * 0.52f);
                                    currentPullPx = Math.max(0f, pulled);
                                    updatePullVisual(currentPullPx);
                                }
                            }
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (pulling) {
                            boolean trigger = (action == MotionEvent.ACTION_UP)
                                    && currentPullPx >= thresholdPx
                                    && cur != null
                                    && !cur.isShowingHome();
                            if (trigger) {
                                triggerPullRefresh(cur);
                            } else {
                                resetPullIndicator(true);
                            }
                        }
                        pullCandidate = false;
                        pulling = false;
                        reachedThreshold = false;
                        currentPullPx = 0f;
                        break;
                }
            }
            return super.dispatchTouchEvent(ev);
        }

        private void updatePullVisual(float pulledPx) {
            float progress = Math.min(1.0f, pulledPx / thresholdPx);
            pullIndicator.animate().cancel();
            if (pullIndicator.getVisibility() != View.VISIBLE) {
                pullIndicator.setVisibility(View.VISIBLE);
            }
            pullIndicator.setTranslationY(pulledPx - Ui.dp(act, 36));
            pullIndicator.setAlpha(Math.min(1.0f, progress * 1.35f));
            float scale = 0.72f + 0.28f * progress;
            pullIndicator.setScaleX(scale);
            pullIndicator.setScaleY(scale);
            pullIndicatorIcon.setRotation(pulledPx * 2.8f);

            boolean nowReady = pulledPx >= thresholdPx;
            if (nowReady && !reachedThreshold) {
                reachedThreshold = true;
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                pullIndicator.setBackground(Ui.outlined(Ui.card(act), Ui.accent(act), 2, 21, act));
                pullIndicatorIcon.setImageDrawable(Icons.of(act, Icons.Kind.RETRY, 20, Ui.accent(act)));
            } else if (!nowReady && reachedThreshold) {
                reachedThreshold = false;
                pullIndicator.setBackground(Ui.outlined(Ui.card(act), Ui.border(act), 1, 21, act));
                pullIndicatorIcon.setImageDrawable(Icons.of(act, Icons.Kind.RETRY, 20, Ui.text(act)));
            }
        }

        private void triggerPullRefresh(BrowserEngine.BrowserTab cur) {
            pullRefreshingAnim = true;
            cur.session.reload();
            pullIndicator.animate().cancel();
            pullIndicator.animate()
                    .translationY(Ui.dp(act, 14))
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .alpha(1.0f)
                    .setDuration(140L)
                    .start();
            pullIndicatorIcon.animate().cancel();
            pullIndicatorIcon.animate()
                    .rotationBy(360f)
                    .setDuration(520L)
                    .setInterpolator(new DecelerateInterpolator(1.2f))
                    .withEndAction(() -> {
                        pullRefreshingAnim = false;
                        resetPullIndicator(true);
                    })
                    .start();
        }

        private void resetPullIndicator(boolean animate) {
            pullIndicator.animate().cancel();
            pullIndicatorIcon.animate().cancel();
            if (!animate || pullIndicator.getVisibility() != View.VISIBLE) {
                pullIndicator.setVisibility(View.GONE);
                pullIndicator.setAlpha(0f);
                pullIndicator.setTranslationY(-Ui.dp(act, 42));
                pullIndicator.setBackground(Ui.outlined(Ui.card(act), Ui.border(act), 1, 21, act));
                pullIndicatorIcon.setImageDrawable(Icons.of(act, Icons.Kind.RETRY, 20, Ui.text(act)));
                pullIndicatorIcon.setRotation(0f);
                return;
            }
            pullIndicator.animate()
                    .translationY(-Ui.dp(act, 42))
                    .alpha(0f)
                    .scaleX(0.75f)
                    .scaleY(0.75f)
                    .setDuration(170L)
                    .setInterpolator(new DecelerateInterpolator(1.6f))
                    .withEndAction(() -> {
                        pullIndicator.setVisibility(View.GONE);
                        pullIndicator.setBackground(Ui.outlined(Ui.card(act), Ui.border(act), 1, 21, act));
                        pullIndicatorIcon.setImageDrawable(Icons.of(act, Icons.Kind.RETRY, 20, Ui.text(act)));
                        pullIndicatorIcon.setRotation(0f);
                    })
                    .start();
        }
    }

    public void detach() {
        detached = true;
        activeMediaSheetRefresh = null;
        suggestClient.cancel();
        if (pendingSuggestTask != null) {
            main.removeCallbacks(pendingSuggestTask);
            pendingSuggestTask = null;
        }
        main.removeCallbacks(hideBannerTask);
        main.removeCallbacks(hideExtAppBannerTask);
        main.removeCallbacks(hidePlayerFloatTask);
        main.removeCallbacks(hideFsPromptTask);
        engine.removeListener(engineListener);
        if (attachedSession != null) {
            try {
                geckoView.releaseSession();
            } catch (Exception ignored) {
            }
            attachedSession = null;
        }
    }

    private void goHomeCurrentTab() {
        BrowserEngine.BrowserTab cur = engine.activeTab();
        if (cur == null) return;
        String home = Settings.browserHomeUrl(act);
        if (home.isEmpty()) {
            if (!cur.isHomePage()) {
                // Non-destructive Home overlay: preserves live webpage & session in tab!
                cur.showingHomeOverlay = !cur.showingHomeOverlay;
                cur.homeOpenedManually = cur.showingHomeOverlay;
                if (cur.showingHomeOverlay) {
                    hidePlayerFloatPill();
                }
                lastHomeSignature = "";
                syncUi();
            } else {
                cur.showingHomeOverlay = false;
                cur.homeOpenedManually = false;
                syncUi();
            }
        } else {
            cur.showingHomeOverlay = false;
            engine.loadUrlInTab(cur, home);
        }
    }

    // === UI Synchronization ===

    private void syncUi() {
        if (detached) return;
        BrowserEngine.BrowserTab cur = engine.activeTab();

        GeckoSession targetSession = cur != null ? cur.session : null;
        if (attachedSession != targetSession) {
            if (attachedSession != null) {
                try {
                    geckoView.releaseSession();
                } catch (Exception ignored) {
                }
            }
            attachedSession = targetSession;
            if (targetSession != null) {
                geckoView.setSession(targetSession);
            }
        }

        // Toggle Home Screen overlay (keep GeckoView VISIBLE underneath so SurfaceHolder stays alive!)
        boolean isHome = cur == null || cur.isShowingHome();
        if (!isHome && homeEditMode) {
            homeEditMode = false;
            selectedHomeIds.clear();
            homeEditBar.setVisibility(View.GONE);
        }
        homeFrame.setVisibility(isHome ? View.VISIBLE : View.GONE);
        if (isHome) {
            applyHomeWallpaper();
            BrowserStore bStore = BrowserStore.get(act);
            if (homeEditMode) {
                pruneHomeSelection(bStore);
                updateHomeEditBarState(bStore);
            } else {
                homeEditBar.setVisibility(View.GONE);
            }
            String sig = buildHomeSignature(cur, bStore);
            if (!sig.equals(lastHomeSignature)) {
                lastHomeSignature = sig;
                renderHomeScreen(cur);
            }
        }

        // Optional Horizontal Tab Strip
        if (Settings.browserShowTabStrip(act)) {
            syncTabStrip();
        }

        // Address bar sync + Search Engine [G v] + Spacious Shield & Reload
        if (!urlInput.hasFocus()) {
            syncUrlDisplay(cur);
        }
        boolean showQuickBtns = shouldShowAddrQuickBtns(urlInput.hasFocus());
        boolean showShield = Settings.browserAddrShowShield(act);
        boolean showEngChip = Settings.browserAddrShowEngine(act)
                && (!showQuickBtns || isHome || urlInput.hasFocus() || !showShield);
        addrEngineBtn.setVisibility(showEngChip ? View.VISIBLE : View.GONE);
        String curEng = Settings.browserSearchEngine(act);
        if (showEngChip) {
            int engDp = Settings.browserAddrBarEngineDp(act);
            String key = curEng + "|" + engDp;
            if (!key.equals(lastEngineLogoKey)) {
                lastEngineLogoKey = key;
                addrEngineLogoIv.setImageDrawable(Icons.searchEngineLogo(act, curEng, engDp));
            }
        }
        urlInput.setHint(showQuickBtns ? "Cari atau ketik URL" : "Cari atau masukkan alamat");

        // Shield / Private / HTTPS / uBlock badge (scales cleanly with address bar size)
        boolean ublockOn = Settings.browserUblockEnabled(act);
        // On homepage when engine badge is shown, keep searchbar super clean like Firefox reference!
        boolean shieldVis = showShield && (!isHome || !showEngChip);
        shieldBtn.setVisibility(shieldVis ? View.VISIBLE : View.GONE);
        if (shieldVis) {
            int addrIconDp = Settings.browserAddrBarIconDp(act);
            if (cur != null && cur.isPrivate) {
                shieldIcon.setImageDrawable(Icons.of(act, Icons.Kind.INCOGNITO, addrIconDp, Ui.accent(act)));
            } else if (cur != null && !isHome && cur.isSecure) {
                shieldIcon.setImageDrawable(Icons.of(act, Icons.Kind.LOCK, Math.max(16, addrIconDp - 1), Ui.success(act)));
            } else {
                shieldIcon.setImageDrawable(Icons.of(act, Icons.Kind.SHIELD, addrIconDp,
                        ublockOn ? Ui.accent(act) : Ui.toolbarMuted(act)));
            }
            String badge = (cur != null && ublockOn && !isHome && cur.ublockBadge != null) ? cur.ublockBadge.trim() : "";
            if (!badge.isEmpty() && !"0".equals(badge)) {
                ublockCountTv.setText(badge);
                ublockCountTv.setVisibility(View.VISIBLE);
            } else {
                ublockCountTv.setVisibility(View.GONE);
            }
        }

        // 1-Tap Detected External App Icon inside Address Bar (e.g. YouTube / Shopee)
        List<ExternalAppHelper.AppTarget> tabExtApps = (!isHome && cur != null)
                ? cur.detectedExternalApps
                : java.util.Collections.emptyList();
        boolean showAddrExt = !isHome && !urlInput.hasFocus() && tabExtApps != null && !tabExtApps.isEmpty();
        addrExtAppBtn.setVisibility(showAddrExt ? View.VISIBLE : View.GONE);
        if (showAddrExt) {
            ExternalAppHelper.AppTarget primaryExt = tabExtApps.get(0);
            String pkgKey = primaryExt.packageName != null ? primaryExt.packageName : "";
            if (!pkgKey.equals(lastAddrExtAppPkg)) {
                lastAddrExtAppPkg = pkgKey;
                if (primaryExt.icon != null) {
                    addrExtAppIcon.setImageDrawable(primaryExt.icon);
                } else {
                    addrExtAppIcon.setImageDrawable(Icons.of(act, Icons.Kind.EXTERNAL_APP, 19, Ui.accent(act)));
                }
            }
            addrExtAppBtn.setContentDescription("Buka dengan " + primaryExt.label);
        } else {
            lastAddrExtAppPkg = "";
            if (isHome) {
                hideExternalAppBanner();
            }
        }

        // Reload button (hidden on homepage unless focused, or disabled in settings)
        boolean showReload = Settings.browserAddrShowReload(act) && (!isHome || urlInput.hasFocus());
        reloadBtn.setVisibility(showReload ? View.VISIBLE : View.GONE);
        if (showReload) {
            updateReloadButtonIcon(cur, urlInput.hasFocus());
        }
        syncAddrQuickButtons(cur, urlInput.hasFocus());

        // Floating draggable & hideable "Media / Gambar HD terdeteksi" pill
        int mediaCount = cur != null ? cur.sniffedMedia.size() : 0;
        int imgCount = cur != null ? cur.sniffedImages.size() : 0;
        int totalCount = mediaCount + imgCount;
        boolean floatEnabled = Settings.browserMediaFloatButton(act);
        boolean hiddenOnTab = cur != null && cur.mediaFloatHidden;
        if (floatEnabled && !hiddenOnTab && totalCount > 0 && !isHome && (cur == null || !cur.isFullscreen)) {
            boolean wasHidden = mediaFloatBtn.getVisibility() != View.VISIBLE;
            mediaFloatBtn.setVisibility(View.VISIBLE);
            boolean showImgIcon = (mediaCount == 0 && imgCount > 0);
            mediaFloatIcon.setImageDrawable(Icons.of(act,
                    showImgIcon ? Icons.Kind.IMAGE : Icons.Kind.VIDEO, 20, Ui.onAccent(act)));
            mediaFloatCountTv.setText(String.valueOf(showImgIcon ? imgCount : totalCount));
            if (wasHidden && !mediaFloatDragging) {
                webArea.post(() -> {
                    if (!detached && !mediaFloatDragging) {
                        positionMediaFloatBtn(false);
                        updatePopupBannerPosition();
                    }
                });
            }
        } else if (!mediaFloatDragging) {
            mediaFloatBtn.setVisibility(View.GONE);
            mediaHideZone.setVisibility(View.GONE);
        }
        updatePopupBannerPosition();

        syncDocks(cur);
        updateProgressOnly(cur != null ? cur.progress : 0, cur != null && cur.loading);
    }

    private void syncDocks(BrowserEngine.BrowserTab cur) {
        String d1Raw = Settings.browserDock1ToolsRaw(act);
        String d2Mode = Settings.browserDock2Mode(act);
        String d2Raw = Settings.browserDock2ToolsRaw(act);
        boolean isHome = cur == null || cur.isShowingHome();
        boolean ublockOn = Settings.browserUblockEnabled(act);
        String ubBadge = (cur != null && ublockOn && !isHome && cur.ublockBadge != null) ? cur.ublockBadge.trim() : "";
        int tabCount = engine.tabs().size();
        boolean isPriv = cur != null && cur.isPrivate;
        boolean canBack = cur != null && (cur.canGoBack
                || (cur.showingHomeOverlay && !cur.isHomePage() && cur.homeOpenedManually)
                || engine.tabs().size() > 1);
        boolean canFwd = cur != null && cur.canGoForward;
        boolean desk = cur != null && cur.desktopMode;
        boolean bm = !isHome && BrowserStore.get(act).isBookmarked(cur.url);

        String dockSize = Settings.browserDockSize(act);
        String dock2Size = Settings.browserDock2Size(act);
        String sig = d1Raw + "|" + d2Mode + "|" + d2Raw + "|" + dockSize + "|" + dock2Size + "|" + isHome + "|" + ublockOn + "|" + ubBadge
                + "|" + tabCount + "|" + isPriv + "|" + activeDownloadCount + "|" + canBack + "|" + canFwd
                + "|" + desk + "|" + bm;
        if (sig.equals(lastDockSignature)) return;
        lastDockSignature = sig;

        if (isActionDockVisible()) {
            List<String> d1 = Settings.parseToolList(d1Raw);
            if (d1.isEmpty()) d1 = Settings.parseToolList("home,ublock,new_tab,tabs,downloads,menu");
            renderDockBar(dock1Bar, d1, Settings.browserDockHeightDp(act), Settings.browserDockIconDp(act),
                    cur, isHome, ublockOn, ubBadge, tabCount, isPriv, canBack, canFwd, desk, bm);
        }
        if (!"Mati".equals(d2Mode)) {
            List<String> d2 = Settings.parseToolList(d2Raw);
            renderDockBar(dock2Bar, d2, Settings.browserDock2HeightDp(act), Settings.browserDock2IconDp(act),
                    cur, isHome, ublockOn, ubBadge, tabCount, isPriv, canBack, canFwd, desk, bm);
        }
    }

    private void renderDockBar(LinearLayout bar, List<String> actions, int heightDp, int iconDp,
                               BrowserEngine.BrowserTab cur,
                               boolean isHome, boolean ublockOn, String ubBadge, int tabCount,
                               boolean isPriv, boolean canBack, boolean canFwd, boolean desk, boolean bm) {
        bar.removeAllViews();
        if (actions.isEmpty()) {
            bar.setVisibility(View.GONE);
            return;
        }
        int maxCount = Math.min(6, actions.size());
        int slotH = Ui.dp(act, heightDp);
        for (int i = 0; i < maxCount; i++) {
            final String id = actions.get(i);
            View slot = buildDockSlot(id, iconDp, isHome, ublockOn, ubBadge, tabCount, isPriv, canBack, canFwd, desk, bm);
            bar.addView(slot, new LinearLayout.LayoutParams(0, slotH, 1.0f));
        }
    }

    private View buildDockSlot(final String id, int iconDp, boolean isHome, boolean ublockOn, String ubBadge,
                               int tabCount, boolean isPriv, boolean canBack, boolean canFwd,
                               boolean desk, boolean bm) {
        LinearLayout wrap = new LinearLayout(act);
        wrap.setGravity(Gravity.CENTER);
        wrap.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 12, act)));

        int iconPx = Ui.dp(act, iconDp);
        int boxW = Ui.dp(act, Math.max(36, iconDp + 18));
        int boxH = Ui.dp(act, Math.max(30, iconDp + 12));

        if ("tabs".equals(id)) {
            // Vector tab counter drawn on exact same 24x24 grid & 1.85px stroke as all other dock icons
            int tabColor = isPriv ? Ui.accent(act) : Ui.toolbarIcon(act);
            FrameLayout f = new FrameLayout(act);
            ImageView iv = Icons.tabCountView(act, tabCount, iconDp, tabColor);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconPx, iconPx);
            ilp.gravity = Gravity.CENTER;
            f.addView(iv, ilp);
            wrap.addView(f, new LinearLayout.LayoutParams(boxW, boxH));
        } else {
            Icons.Kind kind = iconForToolbarAction(id, bm);
            int tint = tintForToolbarAction(id, ublockOn, !isHome, canBack, canFwd, desk, bm);
            if ("home".equals(id) && isHome) tint = Ui.accent(act);
            if ("downloads".equals(id) && activeDownloadCount > 0) tint = Ui.accent(act);

            String badgeText = null;
            if ("ublock".equals(id) && !ubBadge.isEmpty() && !"0".equals(ubBadge)) {
                badgeText = ubBadge;
            } else if ("downloads".equals(id) && activeDownloadCount > 0) {
                badgeText = activeDownloadCount > 99 ? "99" : String.valueOf(activeDownloadCount);
            }

            FrameLayout f = new FrameLayout(act);
            ImageView iv = Icons.view(act, kind, iconDp, tint);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(iconPx, iconPx);
            ilp.gravity = Gravity.CENTER;
            f.addView(iv, ilp);
            if (badgeText != null) {
                TextView b = miniBadgeTv();
                b.setText(badgeText);
                b.setVisibility(View.VISIBLE);
                FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.gravity = Gravity.TOP | Gravity.END;
                f.addView(b, blp);
            }
            wrap.addView(f, new LinearLayout.LayoutParams(boxW, boxH));
        }

        wrap.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            runToolbarAction(id);
        });
        wrap.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            runDockLongPress(id);
            return true;
        });
        return wrap;
    }

    private void runDockLongPress(String id) {
        switch (id) {
            case "home":
                showHistorySheet();
                break;
            case "ublock":
                showShieldSheet();
                break;
            case "tabs":
                createTabAnimated(false);
                break;
            case "downloads":
                showMediaSnifferSheet();
                break;
            case "menu":
                if (callbacks != null) callbacks.onSwitchToSettings();
                break;
            default:
                if (callbacks != null) callbacks.onOpenBrowserUiSettings();
                break;
        }
    }

    private void syncTabStrip() {
        List<BrowserEngine.BrowserTab> all = engine.tabs();
        int activeIdx = engine.activeIndex();
        StringBuilder sb = new StringBuilder();
        sb.append(activeIdx).append('|');
        for (BrowserEngine.BrowserTab t : all) {
            sb.append(t.id).append(':').append(t.displayTitle()).append(':').append(t.isPrivate).append(';');
        }
        String sig = sb.toString();
        if (sig.equals(lastTabStripSignature)) return;
        lastTabStripSignature = sig;

        tabStripContainer.removeAllViews();
        int smallR = Ui.smallRadius(act);
        for (int i = 0; i < all.size(); i++) {
            final int idx = i;
            BrowserEngine.BrowserTab t = all.get(i);
            boolean sel = (i == activeIdx);

            LinearLayout chip = new LinearLayout(act);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            int tbPill = Ui.toolbarPillBg(act);
            int tbIcon = Ui.toolbarIcon(act);
            int tbMuted = Ui.toolbarMuted(act);
            int tbBorder = Ui.toolbarBorder(act);
            chip.setBackground(Ui.ripple(act, Ui.outlined(
                    sel ? Ui.card(act) : tbPill,
                    sel ? Ui.accent(act) : (tbBorder == Color.TRANSPARENT ? Ui.border(act) : tbBorder),
                    1, smallR, act)));
            chip.setPadding(Ui.dp(act, 10), Ui.dp(act, 5), Ui.dp(act, 6), Ui.dp(act, 5));

            Icons.Kind ik = t.isPrivate ? Icons.Kind.INCOGNITO : (t.isHomePage() ? Icons.Kind.HOME : Icons.Kind.GLOBE);
            chip.addView(Icons.view(act, ik, 13, sel ? Ui.accent(act) : tbMuted),
                    new LinearLayout.LayoutParams(Ui.dp(act, 13), Ui.dp(act, 13)));

            TextView titleTv = Ui.text(act, t.displayTitle(), 12.0f, sel ? tbIcon : tbMuted, sel);
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            titleTv.setMaxWidth(Ui.dp(act, 118));
            titleTv.setIncludeFontPadding(false);
            titleTv.setPadding(Ui.dp(act, 6), 0, Ui.dp(act, 6), 0);
            chip.addView(titleTv, Ui.wrapParams());

            LinearLayout closeBtn = new LinearLayout(act);
            closeBtn.setGravity(Gravity.CENTER);
            closeBtn.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 8, act)));
            closeBtn.addView(Icons.view(act, Icons.Kind.CLOSE, 11, tbMuted),
                    new LinearLayout.LayoutParams(Ui.dp(act, 11), Ui.dp(act, 11)));
            closeBtn.setOnClickListener(v -> {
                if (!engine.closeTab(idx)) {
                    toast("Tab terakhir dilindungi");
                }
            });
            chip.addView(closeBtn, new LinearLayout.LayoutParams(Ui.dp(act, 22), Ui.dp(act, 22)));

            chip.setOnClickListener(v -> {
                t.showingHomeOverlay = false;
                engine.selectTab(idx);
            });

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(act, 30));
            if (i > 0) clp.leftMargin = Ui.dp(act, 6);
            tabStripContainer.addView(chip, clp);
        }
    }

    private void updateProgressOnly(int progress, boolean loading) {
        if (detached) return;
        if (!Settings.browserShowProgressBar(act)) {
            progressTrack.setVisibility(View.GONE);
            return;
        }
        if (loading && progress > 0 && progress < 100) {
            if (lastProgressLoading && Math.abs(progress - lastProgressPct) < 3) return;
            lastProgressPct = progress;
            lastProgressLoading = true;
            progressFill.setVisibility(View.VISIBLE);
            int totalW = progressTrack.getWidth();
            if (totalW > 0) {
                ViewGroup.LayoutParams lp = progressFill.getLayoutParams();
                lp.width = Math.max(Ui.dp(act, 16), (int) (totalW * (progress / 100.0f)));
                progressFill.setLayoutParams(lp);
            }
        } else {
            lastProgressPct = 0;
            lastProgressLoading = false;
            progressFill.setVisibility(View.INVISIBLE);
        }
    }

    private void syncUrlDisplay(BrowserEngine.BrowserTab cur) {
        if (suppressUrlSync) return;
        suppressUrlSync = true;
        if (cur == null || cur.isShowingHome()) {
            urlInput.setText("");
        } else if (cur.url.startsWith("moz-extension:")) {
            urlInput.setText("uBlock Origin");
        } else {
            String host = BrowserStore.normalizeHost(cur.url);
            urlInput.setText(!host.isEmpty() ? host : cur.url);
        }
        suppressUrlSync = false;
    }

    private void updateReloadButtonIcon(BrowserEngine.BrowserTab cur, boolean focused) {
        int addrIconDp = Settings.browserAddrBarIconDp(act);
        if (focused) {
            reloadIcon.setImageDrawable(Icons.of(act, Icons.Kind.CLOSE, Math.max(16, addrIconDp - 1), Ui.toolbarMuted(act)));
        } else if (cur != null && cur.loading) {
            reloadIcon.setImageDrawable(Icons.of(act, Icons.Kind.CLOSE, Math.max(16, addrIconDp - 1), Ui.accent(act)));
        } else {
            reloadIcon.setImageDrawable(Icons.of(act, Icons.Kind.RETRY, addrIconDp, Ui.toolbarMuted(act)));
        }
    }

    private void submitUrlInput() {
        String text = urlInput.getText().toString().trim();
        hideSuggestionsOverlay();
        urlInput.clearFocus();
        hideKeyboard(urlInput);
        if (!text.isEmpty()) {
            engine.loadUrlInActiveTab(text);
        }
    }

    private void hideKeyboard(View v) {
        try {
            InputMethodManager imm = (InputMethodManager) act.getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        } catch (Exception ignored) {
        }
    }

    // === Homepage Wallpaper ===

    private void applyHomeWallpaper() {
        String mode = Settings.homeWallpaperMode(act);
        if ("Hitam".equals(mode)) {
            homeFrame.setBackgroundColor(Color.BLACK);
            homeWallpaperImg.setVisibility(View.GONE);
            homeWallpaperDim.setVisibility(View.GONE);
            return;
        }
        if ("Gradien".equals(mode)) {
            int top = Ui.blend(Ui.bg(act), Ui.accent(act), Ui.isLight(act) ? 0.14f : 0.22f);
            int bot = Ui.bg(act);
            GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bot});
            homeFrame.setBackground(gd);
            homeWallpaperImg.setVisibility(View.GONE);
            homeWallpaperDim.setVisibility(View.GONE);
            return;
        }
        if ("Gambar".equals(mode)) {
            String path = Settings.homeWallpaperPath(act);
            File f = path != null && !path.isEmpty() ? new File(path) : null;
            if (f != null && f.exists()) {
                if (!path.equals(lastWallpaperPathLoaded) || loadedWallpaperBitmap == null) {
                    try {
                        BitmapFactory.Options opts = new BitmapFactory.Options();
                        opts.inPreferredConfig = Bitmap.Config.RGB_565;
                        loadedWallpaperBitmap = BitmapFactory.decodeFile(f.getAbsolutePath(), opts);
                        lastWallpaperPathLoaded = path;
                    } catch (Throwable ignored) {
                        loadedWallpaperBitmap = null;
                    }
                }
                if (loadedWallpaperBitmap != null) {
                    homeFrame.setBackgroundColor(Color.BLACK);
                    homeWallpaperImg.setImageBitmap(loadedWallpaperBitmap);
                    homeWallpaperImg.setVisibility(View.VISIBLE);
                    int dimPct = Settings.homeWallpaperDim(act);
                    int alpha = Math.max(0, Math.min(230, (int) (dimPct * 2.55f)));
                    homeWallpaperDim.setBackgroundColor(Color.argb(alpha, 0, 0, 0));
                    homeWallpaperDim.setVisibility(View.VISIBLE);
                    return;
                }
            }
        }
        // Default: Tema
        homeFrame.setBackgroundColor(Ui.bg(act));
        homeWallpaperImg.setVisibility(View.GONE);
        homeWallpaperDim.setVisibility(View.GONE);
    }

    // === Soul-Browser-Style Customizable Home Screen ===

    private String buildHomeSignature(BrowserEngine.BrowserTab cur, BrowserStore bStore) {
        List<BrowserStore.HomeNode> nodes = bStore.homeNodes();
        StringBuilder nSig = new StringBuilder();
        for (BrowserStore.HomeNode n : nodes) {
            nSig.append(n.id).append(':').append(n.title).append(':').append(n.url).append(':').append(n.children.size()).append(',');
        }
        return (cur != null && cur.isPrivate)
                + "|" + (cur != null && cur.showingHomeOverlay)
                + "|" + (cur != null ? cur.displayTitle() : "")
                + "|" + (cur != null && cur.url != null ? cur.url : "")
                + "|" + Settings.browserUblockEnabled(act)
                + "|" + Settings.browserBlockPopups(act)
                + "|" + Settings.browserSearchEngine(act)
                + "|" + Settings.homeShowLogo(act)
                + "|" + Settings.homeCustomTitle(act)
                + "|" + Settings.homeShowStatusPill(act)
                + "|" + Settings.homeShowSearchBar(act)
                + "|" + Settings.homeSearchBarStyle(act)
                + "|" + Settings.homeShowShortcuts(act)
                + "|" + Settings.homeShowShortcutsTitle(act)
                + "|" + Settings.homeShortcutColumns(act)
                + "|" + Settings.homeShortcutIconSize(act)
                + "|" + Settings.homeShortcutIconShape(act)
                + "|" + Settings.homeShowShortcutLabels(act)
                + "|" + Settings.homeShowQuickActions(act)
                + "|" + Settings.homeShowBookmarks(act)
                + "|" + Settings.homeShowHistory(act)
                + "|" + Settings.homeWallpaperMode(act)
                + "|" + bStore.bookmarks().size()
                + "|" + bStore.history().size()
                + "|" + homeEditMode
                + "|" + selectedHomeIds
                + "|" + nSig;
    }

    private void renderHomeScreen(BrowserEngine.BrowserTab tab) {
        homeContent.removeAllViews();
        int hMargin = Ui.dp(act, Ui.screenMarginDp(act));
        boolean hasCustomBg = "Gambar".equals(Settings.homeWallpaperMode(act))
                && loadedWallpaperBitmap != null;
        int primaryTxt = hasCustomBg ? Color.WHITE : Ui.text(act);
        int mutedTxt = hasCustomBg ? Color.argb(200, 235, 240, 246) : Ui.muted(act);
        int cardFill = hasCustomBg ? Color.argb(165, 18, 22, 28) : Ui.card(act);
        int cardBorder = hasCustomBg ? Color.argb(70, 255, 255, 255) : Ui.border(act);

        homeContent.setPadding(hMargin, Ui.dp(act, 16), hMargin, Ui.dp(act, 28));

        // 0. Non-destructive Resume Banner when Home overlay is opened over an active webpage
        if (tab != null && tab.showingHomeOverlay && !tab.isHomePage()) {
            LinearLayout resumeBar = new LinearLayout(act);
            resumeBar.setOrientation(LinearLayout.HORIZONTAL);
            resumeBar.setGravity(Gravity.CENTER_VERTICAL);
            resumeBar.setBackground(Ui.ripple(act, Ui.outlined(cardFill, Ui.accent(act), 1, Ui.smallRadius(act), act)));
            resumeBar.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 12), Ui.dp(act, 10));
            resumeBar.addView(Icons.view(act, Icons.Kind.BACK, 16, Ui.accent(act)),
                    new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));
            LinearLayout rCol = new LinearLayout(act);
            rCol.setOrientation(LinearLayout.VERTICAL);
            rCol.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 8), 0);
            TextView rTitle = Ui.text(act, "Kembali ke: " + tab.displayTitle(), 13.0f, primaryTxt, true);
            rTitle.setSingleLine(true);
            rTitle.setEllipsize(TextUtils.TruncateAt.END);
            rCol.addView(rTitle);
            TextView rHost = Ui.text(act, BrowserStore.normalizeHost(tab.url), 11.0f, mutedTxt, false);
            rHost.setSingleLine(true);
            rHost.setEllipsize(TextUtils.TruncateAt.END);
            rCol.addView(rHost);
            resumeBar.addView(rCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            resumeBar.addView(Icons.view(act, Icons.Kind.CHEVRON_RIGHT, 15, Ui.accent(act)),
                    new LinearLayout.LayoutParams(Ui.dp(act, 15), Ui.dp(act, 15)));
            resumeBar.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                tab.showingHomeOverlay = false;
                syncUi();
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Ui.dp(act, 12);
            homeContent.addView(resumeBar, rlp);
        }

        // 1. Optional Logo + Title + Status Pill
        boolean showLogo = Settings.homeShowLogo(act);
        String customTitle = Settings.homeCustomTitle(act).trim();
        boolean showPill = Settings.homeShowStatusPill(act);
        boolean isPriv = tab != null && tab.isPrivate;

        if (showLogo || !customTitle.isEmpty() || showPill || isPriv) {
            LinearLayout hero = new LinearLayout(act);
            hero.setOrientation(LinearLayout.VERTICAL);
            hero.setGravity(Gravity.CENTER_HORIZONTAL);
            hero.setPadding(0, Ui.dp(act, 6), 0, Ui.dp(act, 4));

            if (showLogo) {
                ImageView logo = Icons.logoView(act, 48, Ui.accent(act), primaryTxt);
                hero.addView(logo, new LinearLayout.LayoutParams(Ui.dp(act, 48), Ui.dp(act, 48)));
            }

            String titleText = isPriv ? "Tab Privat" : customTitle;
            if (!titleText.isEmpty()) {
                TextView brand = Ui.text(act, titleText, 18.0f, primaryTxt, true);
                brand.setGravity(Gravity.CENTER);
                brand.setMaxLines(2);
                brand.setEllipsize(TextUtils.TruncateAt.END);
                brand.setPadding(0, Ui.dp(act, showLogo ? 8 : 2), 0, 0);
                LinearLayout.LayoutParams brLp = Ui.wrapParams();
                brLp.gravity = Gravity.CENTER_HORIZONTAL;
                hero.addView(brand, brLp);
            }

            if (showPill) {
                LinearLayout pill = new LinearLayout(act);
                pill.setOrientation(LinearLayout.HORIZONTAL);
                pill.setGravity(Gravity.CENTER_VERTICAL);
                pill.setBackground(Ui.ripple(act, Ui.rounded(
                        hasCustomBg ? Color.argb(165, 15, 25, 26) : Ui.accentSoft(act), 20, act)));
                pill.setPadding(Ui.dp(act, 12), Ui.dp(act, 5), Ui.dp(act, 12), Ui.dp(act, 5));
                boolean ubOn = Settings.browserUblockEnabled(act);
                pill.addView(Icons.view(act, isPriv ? Icons.Kind.INCOGNITO : Icons.Kind.SHIELD,
                        13, ubOn ? Ui.accent(act) : mutedTxt),
                        new LinearLayout.LayoutParams(Ui.dp(act, 13), Ui.dp(act, 13)));
                String statusStr = (ubOn ? "uBlock aktif" : "uBlock mati")
                        + (Settings.browserBlockPopups(act) ? " · Blokir munculan" : "");
                TextView pillTv = Ui.text(act, statusStr, 11.5f, ubOn ? Ui.accent(act) : mutedTxt, true);
                pillTv.setSingleLine(true);
                pillTv.setIncludeFontPadding(false);
                pillTv.setPadding(Ui.dp(act, 6), 0, 0, 0);
                pill.addView(pillTv, Ui.wrapParams());
                pill.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    engine.toggleUblockAndReload(this::toast);
                });
                LinearLayout.LayoutParams plp = Ui.wrapParams();
                plp.gravity = Gravity.CENTER_HORIZONTAL;
                plp.topMargin = Ui.dp(act, 8);
                hero.addView(pill, plp);
            }

            homeContent.addView(hero, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // 2. REAL Interactive Center Search Bar with Authentic Search Engine Logo & Inline Suggestions
        activeHomeSuggestBox = null;
        activeHomeSearchEt = null;
        if (Settings.homeShowSearchBar(act)) {
            String sStyle = Settings.homeSearchBarStyle(act);
            int sRad = "Kotak".equals(sStyle) ? 10 : ("Garis".equals(sStyle) ? 14 : 26);
            int sBorder = "Garis".equals(sStyle) ? Ui.accent(act) : cardBorder;
            int sFill = "Garis".equals(sStyle) ? Color.TRANSPARENT : cardFill;

            final LinearLayout searchBox = new LinearLayout(act);
            searchBox.setOrientation(LinearLayout.HORIZONTAL);
            searchBox.setGravity(Gravity.CENTER_VERTICAL);
            searchBox.setBackground(Ui.outlined(sFill, sBorder, 1, sRad, act));
            searchBox.setPadding(Ui.dp(act, 8), Ui.dp(act, 4), Ui.dp(act, 6), Ui.dp(act, 4));
            searchBox.setMinimumHeight(Ui.dp(act, 48));

            // Search engine quick-picker chip with real vector brand logo
            String curEng = Settings.browserSearchEngine(act);
            LinearLayout engChip = new LinearLayout(act);
            engChip.setOrientation(LinearLayout.HORIZONTAL);
            engChip.setGravity(Gravity.CENTER_VERTICAL);
            engChip.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, 18, act)));
            engChip.setPadding(Ui.dp(act, 4), Ui.dp(act, 4), Ui.dp(act, 6), Ui.dp(act, 4));
            engChip.addView(Icons.searchEngineLogoView(act, curEng, 26),
                    new LinearLayout.LayoutParams(Ui.dp(act, 26), Ui.dp(act, 26)));
            ImageView engArr = Icons.view(act, Icons.Kind.CHEVRON_DOWN, 11, mutedTxt);
            LinearLayout.LayoutParams eaLp = new LinearLayout.LayoutParams(Ui.dp(act, 11), Ui.dp(act, 11));
            eaLp.leftMargin = Ui.dp(act, 3);
            engChip.addView(engArr, eaLp);
            engChip.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                showSearchEnginePicker();
            });
            searchBox.addView(engChip, Ui.wrapParams());

            final EditText homeSearchEt = new EditText(act);
            homeSearchEt.setHint("Cari di " + curEng + " atau URL");
            homeSearchEt.setTextColor(primaryTxt);
            homeSearchEt.setHintTextColor(mutedTxt);
            homeSearchEt.setTextSize(Ui.sp(act, 14.0f));
            homeSearchEt.setSingleLine(true);
            homeSearchEt.setBackground(null);
            homeSearchEt.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            homeSearchEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
            homeSearchEt.setPadding(Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 6), Ui.dp(act, 8));
            activeHomeSearchEt = homeSearchEt;

            final LinearLayout homeSugCard = new LinearLayout(act);
            homeSugCard.setOrientation(LinearLayout.VERTICAL);
            homeSugCard.setBackground(Ui.outlined(cardFill, cardBorder, 1, Ui.smallRadius(act), act));
            homeSugCard.setPadding(Ui.dp(act, 6), Ui.dp(act, 4), Ui.dp(act, 6), Ui.dp(act, 4));
            homeSugCard.setVisibility(View.GONE);
            activeHomeSuggestBox = homeSugCard;

            final Runnable submitHomeSearch = () -> {
                String q = homeSearchEt.getText().toString().trim();
                homeSugCard.setVisibility(View.GONE);
                suggestClient.cancel();
                homeSearchEt.clearFocus();
                hideKeyboard(homeSearchEt);
                if (!q.isEmpty()) {
                    engine.loadUrlInActiveTab(q);
                }
            };

            homeSearchEt.setOnFocusChangeListener((v, focused) -> {
                searchBox.setBackground(Ui.outlined(sFill, focused ? Ui.accent(act) : sBorder, 1, sRad, act));
                if (!focused) {
                    main.postDelayed(() -> {
                        if (!homeSearchEt.hasFocus() && activeHomeSuggestBox == homeSugCard) {
                            homeSugCard.setVisibility(View.GONE);
                        }
                    }, 180L);
                } else {
                    String q = homeSearchEt.getText().toString();
                    if (!q.trim().isEmpty()) {
                        triggerHomeSuggestions(q);
                    }
                }
            });
            homeSearchEt.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                @Override public void afterTextChanged(Editable s) {}
                @Override
                public void onTextChanged(CharSequence s, int a, int b, int c) {
                    if (!homeSearchEt.hasFocus()) return;
                    triggerHomeSuggestions(s != null ? s.toString() : "");
                }
            });
            homeSearchEt.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_SEARCH
                        || actionId == EditorInfo.IME_ACTION_GO
                        || actionId == EditorInfo.IME_ACTION_DONE
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    submitHomeSearch.run();
                    return true;
                }
                return false;
            });
            searchBox.addView(homeSearchEt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            LinearLayout goBtn = Ui.iconButton(act, Icons.Kind.SEARCH, 17, Ui.onAccent(act), Ui.accent(act),
                    "Kotak".equals(sStyle) ? 8 : 18);
            goBtn.setOnClickListener(v -> submitHomeSearch.run());
            searchBox.addView(goBtn, new LinearLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 34)));

            LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sclp.topMargin = Ui.dp(act, 14);
            homeContent.addView(searchBox, sclp);

            LinearLayout.LayoutParams hSugLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hSugLp.topMargin = Ui.dp(act, 6);
            homeContent.addView(homeSugCard, hSugLp);
        }

        // 3. Soul-Style Shortcuts Grid + 2x2 Folder Mosaic
        if (Settings.homeShowShortcuts(act)) {
            renderShortcutsGrid(primaryTxt, mutedTxt, cardFill, cardBorder);
        }

        // 4. Optional Quick Actions Row
        if (Settings.homeShowQuickActions(act)) {
            LinearLayout qRow = new LinearLayout(act);
            qRow.setOrientation(LinearLayout.HORIZONTAL);
            qRow.addView(quickTile(Icons.Kind.BOOKMARK, "Bookmark", primaryTxt, cardFill, cardBorder, this::showBookmarksSheet),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            LinearLayout q2 = quickTile(Icons.Kind.HISTORY, "Riwayat", primaryTxt, cardFill, cardBorder, this::showHistorySheet);
            LinearLayout.LayoutParams q2Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            q2Lp.leftMargin = Ui.dp(act, 7);
            qRow.addView(q2, q2Lp);
            LinearLayout q3 = quickTile(Icons.Kind.SHIELD, "uBlock", primaryTxt, cardFill, cardBorder, this::openUblockDashboard);
            LinearLayout.LayoutParams q3Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            q3Lp.leftMargin = Ui.dp(act, 7);
            qRow.addView(q3, q3Lp);
            LinearLayout q4 = quickTile(Icons.Kind.GRID, "Beranda", primaryTxt, cardFill, cardBorder, () -> {
                if (callbacks != null) callbacks.onOpenBrowserHomeSettings();
            });
            LinearLayout.LayoutParams q4Lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            q4Lp.leftMargin = Ui.dp(act, 7);
            qRow.addView(q4, q4Lp);

            LinearLayout.LayoutParams qrlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            qrlp.topMargin = Ui.dp(act, 16);
            homeContent.addView(qRow, qrlp);
        }

        // 5. Optional Bookmarks Section
        if (Settings.homeShowBookmarks(act)) {
            List<BrowserStore.Entry> bms = BrowserStore.get(act).bookmarks();
            if (!bms.isEmpty()) {
                homeSectionHeader("BOOKMARK", mutedTxt);
                LinearLayout bmBox = new LinearLayout(act);
                bmBox.setOrientation(LinearLayout.VERTICAL);
                bmBox.setBackground(Ui.outlined(cardFill, cardBorder, 1, Ui.radius(act), act));
                int limit = Math.min(6, bms.size());
                for (int i = 0; i < limit; i++) {
                    if (i > 0) bmBox.addView(thinDivider());
                    bmBox.addView(entryRow(Icons.Kind.BOOKMARK_FILLED, Ui.accent(act), primaryTxt, mutedTxt, bms.get(i)));
                }
                homeContent.addView(bmBox);
            }
        }

        // 6. Optional Recent History Section
        if (Settings.homeShowHistory(act) && !isPriv) {
            List<BrowserStore.Entry> hist = BrowserStore.get(act).history();
            if (!hist.isEmpty()) {
                homeSectionHeader("TERAKHIR DIKUNJUNGI", mutedTxt);
                LinearLayout hBox = new LinearLayout(act);
                hBox.setOrientation(LinearLayout.VERTICAL);
                hBox.setBackground(Ui.outlined(cardFill, cardBorder, 1, Ui.radius(act), act));
                int limit = Math.min(5, hist.size());
                for (int i = 0; i < limit; i++) {
                    if (i > 0) hBox.addView(thinDivider());
                    hBox.addView(entryRow(Icons.Kind.GLOBE, mutedTxt, primaryTxt, mutedTxt, hist.get(i)));
                }
                homeContent.addView(hBox);
            }
        }

        homeContent.requestLayout();
        homeScroll.requestLayout();
    }

    private void showSearchEnginePicker() {
        showSearchEnginePicker(act, () -> {
            lastHomeSignature = "";
            lastEngineLogoKey = "";
            syncUi();
            if (suggestOverlay.getVisibility() == View.VISIBLE && urlInput.hasFocus()) {
                openSuggestionsOverlay(urlInput.getText().toString(), false);
            }
        });
    }

    public static void showSearchEnginePicker(final Activity act, final Runnable onPicked) {
        final String curEng = Settings.browserSearchEngine(act);
        final LinearLayout sheet = AppDialog.sheet(act, "Mesin pencari",
                "Pilih mesin pencari untuk bilah alamat, beranda & saran");
        final Dialog[] dlgRef = new Dialog[1];
        int smallR = Ui.smallRadius(act);

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, Ui.dp(act, 10), 0, 0);

        for (final String eng : Settings.SEARCH_ENGINES) {
            boolean sel = eng.equals(curEng);
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.ripple(act, Ui.outlined(
                    sel ? Ui.accentSoft(act) : Ui.cardAlt(act),
                    sel ? Ui.accent(act) : Ui.border(act),
                    1, smallR, act)));
            row.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 12), Ui.dp(act, 10));

            row.addView(Icons.searchEngineLogoView(act, eng, 30),
                    new LinearLayout.LayoutParams(Ui.dp(act, 30), Ui.dp(act, 30)));

            LinearLayout col = new LinearLayout(act);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(Ui.dp(act, 12), 0, Ui.dp(act, 8), 0);
            col.addView(Ui.text(act, eng, 14.0f, sel ? Ui.accent(act) : Ui.text(act), sel));
            TextView tagTv = Ui.text(act, Settings.searchEngineTagline(eng), 11.5f, Ui.muted(act), false);
            tagTv.setSingleLine(true);
            tagTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(tagTv);
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            if (sel) {
                row.addView(Icons.view(act, Icons.Kind.CHECK, 18, Ui.accent(act)),
                        new LinearLayout.LayoutParams(Ui.dp(act, 18), Ui.dp(act, 18)));
            }

            row.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                Settings.setBrowserSearchEngine(act, eng);
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                Toast.makeText(act, "Mesin pencari: " + eng, Toast.LENGTH_SHORT).show();
                if (onPicked != null) onPicked.run();
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Ui.dp(act, 7);
            box.addView(row, rlp);
        }
        sheet.addView(box);

        Button close = AppDialog.secondaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private Icons.Kind iconForToolbarAction(String id, boolean bookmarked) {
        switch (id) {
            case "home": return Icons.Kind.HOME;
            case "add_home": return Icons.Kind.HOME_ADD;
            case "back": return Icons.Kind.BACK;
            case "forward": return Icons.Kind.FORWARD;
            case "reload": return Icons.Kind.RETRY;
            case "ublock": return Icons.Kind.SHIELD;
            case "new_tab": return Icons.Kind.ADD;
            case "private_tab": return Icons.Kind.INCOGNITO;
            case "tabs": return Icons.Kind.TABS;
            case "bookmark": return bookmarked ? Icons.Kind.BOOKMARK_FILLED : Icons.Kind.BOOKMARK;
            case "history": return Icons.Kind.HISTORY;
            case "desktop": return Icons.Kind.DESKTOP;
            case "find": return Icons.Kind.SEARCH;
            case "media": return Icons.Kind.VIDEO;
            case "images": return Icons.Kind.IMAGE;
            case "downloads": return Icons.Kind.DOWNLOAD;
            case "copy_link": return Icons.Kind.COPY;
            case "open_app": return Icons.Kind.EXTERNAL_APP;
            case "share": return Icons.Kind.SHARE;
            case "settings": return Icons.Kind.SETTINGS;
            default: return Icons.Kind.MENU;
        }
    }

    private int tintForToolbarAction(String id, boolean ublockOn, boolean hasPage,
                                     boolean canBack, boolean canFwd, boolean desk, boolean bm) {
        int fg = Ui.toolbarIcon(act);
        int muted = Ui.toolbarMuted(act);
        if ("ublock".equals(id)) return ublockOn ? Ui.accent(act) : muted;
        if ("back".equals(id)) return canBack ? fg : Ui.withAlpha(muted, 110);
        if ("forward".equals(id)) return canFwd ? fg : Ui.withAlpha(muted, 110);
        if ("desktop".equals(id)) return desk ? Ui.accent(act) : fg;
        if ("bookmark".equals(id)) return bm ? Ui.accent(act) : fg;
        if (("reload".equals(id) || "find".equals(id) || "share".equals(id)
                || "copy_link".equals(id) || "open_app".equals(id)) && !hasPage) {
            return Ui.withAlpha(muted, 110);
        }
        return fg;
    }

    private void runToolbarAction(String id) {
        BrowserEngine.BrowserTab cur = engine.activeTab();
        boolean hasPage = cur != null && !cur.isHomePage();
        boolean showingWeb = cur != null && !cur.isShowingHome();
        switch (id) {
            case "home":
                goHomeCurrentTab();
                break;
            case "add_home":
                if (cur != null && hasPage && showingWeb) {
                    showAddCurrentPageToHomeDialog(cur.displayTitle(), cur.url);
                } else {
                    showAddHomeItemSheet();
                }
                break;
            case "back":
                if (cur != null && cur.canGoBack) {
                    cur.session.goBack();
                } else {
                    handleBackPressed();
                }
                break;
            case "forward":
                if (cur != null && cur.canGoForward) cur.session.goForward();
                break;
            case "reload":
                if (cur != null && showingWeb) {
                    if (cur.loading) cur.session.stop();
                    else cur.session.reload();
                }
                break;
            case "ublock":
                engine.toggleUblockAndReload(this::toast);
                break;
            case "new_tab":
                createTabAnimated(false);
                break;
            case "private_tab":
                createTabAnimated(true);
                break;
            case "tabs":
                showTabsSheet();
                break;
            case "bookmark":
                if (cur != null && hasPage) {
                    boolean added = BrowserStore.get(act).toggleBookmark(cur.displayTitle(), cur.url);
                    toast(added ? "Disimpan ke bookmark" : "Dihapus dari bookmark");
                    lastDockSignature = "";
                    syncUi();
                } else {
                    showBookmarksSheet();
                }
                break;
            case "history":
                showHistorySheet();
                break;
            case "desktop":
                if (cur != null) engine.toggleDesktopMode(cur);
                break;
            case "find":
                if (showingWeb) openFindBar();
                break;
            case "media":
                showMediaSnifferSheet(false);
                break;
            case "images":
                showMediaSnifferSheet(true);
                break;
            case "downloads":
                if (callbacks != null) callbacks.onSwitchToDownloads();
                break;
            case "copy_link":
                if (cur != null && hasPage && !cur.url.startsWith("moz-extension:")) {
                    showCopyLinkSheet(cur.url, cur.displayTitle());
                } else {
                    toast("Belum ada tautan halaman aktif");
                }
                break;
            case "open_app":
                openActivePageInExternalApp();
                break;
            case "share":
                if (cur != null && hasPage) {
                    try {
                        Intent sh = new Intent(Intent.ACTION_SEND);
                        sh.setType("text/plain");
                        sh.putExtra(Intent.EXTRA_SUBJECT, cur.displayTitle());
                        sh.putExtra(Intent.EXTRA_TEXT, cur.url);
                        act.startActivity(Intent.createChooser(sh, "Bagikan"));
                    } catch (Exception ignored) {
                    }
                }
                break;
            case "settings":
                if (callbacks != null) callbacks.onSwitchToSettings();
                break;
            default:
                showBrowserMenu();
                break;
        }
    }

    private void renderShortcutsGrid(int primaryTxt, int mutedTxt, int cardFill, int cardBorder) {
        if (Settings.homeShowShortcutsTitle(act)) {
            TextView label = Ui.text(act, "PINTASAN", 11.0f, mutedTxt, true);
            label.setPadding(Ui.dp(act, 2), Ui.dp(act, 16), 0, Ui.dp(act, 8));
            homeContent.addView(label);
        } else {
            View topGap = new View(act);
            homeContent.addView(topGap, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 14)));
        }

        List<BrowserStore.HomeNode> nodes = BrowserStore.get(act).homeNodes();
        int cols = Settings.homeShortcutColumns(act);
        int iconDp = resolveShortcutIconDp(cols);
        int iconRadiusDp = resolveShortcutRadiusDp(iconDp);
        boolean showLabels = Settings.homeShowShortcutLabels(act);

        int totalItems = homeEditMode ? nodes.size() : (nodes.size() + 1); // hide Add tile cleanly during edit mode
        int rows = (totalItems + cols - 1) / cols;

        for (int r = 0; r < rows; r++) {
            LinearLayout rowView = new LinearLayout(act);
            rowView.setOrientation(LinearLayout.HORIZONTAL);
            rowView.setGravity(Gravity.TOP);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Ui.dp(act, showLabels ? 14 : 11);

            for (int c = 0; c < cols; c++) {
                final int idx = r * cols + c;
                View cell;
                if (idx < nodes.size()) {
                    final BrowserStore.HomeNode node = nodes.get(idx);
                    final boolean isSelected = homeEditMode && selectedHomeIds.contains(node.id);
                    if (node.isFolder) {
                        cell = buildFolderTile(node, iconDp, iconRadiusDp, showLabels, primaryTxt, cardFill, cardBorder,
                                homeEditMode, isSelected);
                    } else {
                        cell = buildShortcutTile(node.title, node.url, iconDp, iconRadiusDp, showLabels,
                                primaryTxt, cardFill, cardBorder, homeEditMode, isSelected,
                                () -> engine.loadUrlInActiveTab(node.url), null);
                    }
                    wireHomeNodeInteractions(cell, node, idx);
                } else if (!homeEditMode && idx == nodes.size()) {
                    cell = buildAddTile(iconDp, iconRadiusDp, showLabels, mutedTxt, cardFill, cardBorder);
                } else {
                    cell = new View(act);
                }
                rowView.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            }
            homeContent.addView(rowView, rlp);
        }
    }

    private LinearLayout buildHomeEditActionPill(Icons.Kind icon, String label, int fgColor, int bgColor) {
        LinearLayout pill = new LinearLayout(act);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER);
        pill.setBackground(Ui.ripple(act, Ui.rounded(bgColor, Ui.smallRadius(act), act)));
        pill.setPadding(Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 8));
        pill.addView(Icons.view(act, icon, 15, fgColor),
                new LinearLayout.LayoutParams(Ui.dp(act, 15), Ui.dp(act, 15)));
        TextView tv = Ui.text(act, label, 12.0f, fgColor, true);
        tv.setSingleLine(true);
        tv.setIncludeFontPadding(false);
        tv.setPadding(Ui.dp(act, 5), 0, 0, 0);
        pill.addView(tv, Ui.wrapParams());
        return pill;
    }

    private void enterHomeEditMode(String initialNodeId) {
        homeEditMode = true;
        selectedHomeIds.clear();
        if (initialNodeId != null) {
            selectedHomeIds.add(initialNodeId);
        }
        BrowserStore bStore = BrowserStore.get(act);
        updateHomeEditBarState(bStore);
        lastHomeSignature = "";
        syncUi();
    }

    private void exitHomeEditMode() {
        if (!homeEditMode && selectedHomeIds.isEmpty()) return;
        homeEditMode = false;
        selectedHomeIds.clear();
        homeEditBar.setVisibility(View.GONE);
        lastHomeSignature = "";
        syncUi();
    }

    private void toggleHomeSelection(String nodeId) {
        if (nodeId == null) return;
        if (!selectedHomeIds.add(nodeId)) {
            selectedHomeIds.remove(nodeId);
        }
        BrowserStore bStore = BrowserStore.get(act);
        updateHomeEditBarState(bStore);
        lastHomeSignature = "";
        syncUi();
    }

    private void toggleSelectAllHomeNodes() {
        BrowserStore bStore = BrowserStore.get(act);
        List<BrowserStore.HomeNode> nodes = bStore.homeNodes();
        if (nodes.isEmpty()) return;
        if (selectedHomeIds.size() >= nodes.size()) {
            selectedHomeIds.clear();
        } else {
            selectedHomeIds.clear();
            for (BrowserStore.HomeNode n : nodes) {
                selectedHomeIds.add(n.id);
            }
        }
        updateHomeEditBarState(bStore);
        lastHomeSignature = "";
        syncUi();
    }

    private void pruneHomeSelection(BrowserStore bStore) {
        java.util.Set<String> valid = new java.util.HashSet<>();
        for (BrowserStore.HomeNode n : bStore.homeNodes()) {
            valid.add(n.id);
        }
        selectedHomeIds.retainAll(valid);
    }

    private List<BrowserStore.HomeNode> selectedHomeNodesList(BrowserStore bStore) {
        List<BrowserStore.HomeNode> out = new java.util.ArrayList<>();
        for (BrowserStore.HomeNode n : bStore.homeNodes()) {
            if (selectedHomeIds.contains(n.id)) out.add(n);
        }
        return out;
    }

    private List<String> selectedShortcutNodeIds(BrowserStore bStore) {
        List<String> out = new java.util.ArrayList<>();
        for (BrowserStore.HomeNode n : bStore.homeNodes()) {
            if (!n.isFolder && selectedHomeIds.contains(n.id)) out.add(n.id);
        }
        return out;
    }

    private void updateHomeEditBarState(BrowserStore bStore) {
        if (!homeEditMode) {
            homeEditBar.setVisibility(View.GONE);
            return;
        }
        homeEditBar.setVisibility(View.VISIBLE);
        List<BrowserStore.HomeNode> all = bStore.homeNodes();
        int selCount = selectedHomeIds.size();
        int shortcutCount = selectedShortcutNodeIds(bStore).size();

        homeEditCountTv.setText(selCount > 0 ? (selCount + " dipilih") : "Pilih pintasan");
        boolean allSel = !all.isEmpty() && selCount >= all.size();
        homeSelectAllBtn.setText(allSel ? "Batal pilih" : "Pilih semua");

        boolean canEdit = (selCount == 1);
        homeEditBtn.setEnabled(canEdit);
        homeEditBtn.setAlpha(canEdit ? 1.0f : 0.36f);

        boolean canFolder = (shortcutCount >= 1);
        homeFolderBtn.setEnabled(canFolder);
        homeFolderBtn.setAlpha(canFolder ? 1.0f : 0.36f);

        boolean canDelete = (selCount >= 1);
        homeDeleteBtn.setEnabled(canDelete);
        homeDeleteBtn.setAlpha(canDelete ? 1.0f : 0.36f);
        homeDeleteTv.setText(selCount > 1 ? ("Hapus (" + selCount + ")") : "Hapus");
    }

    private void onHomeEditSelectedAction() {
        BrowserStore bStore = BrowserStore.get(act);
        List<BrowserStore.HomeNode> sel = selectedHomeNodesList(bStore);
        if (sel.size() != 1) return;
        BrowserStore.HomeNode target = sel.get(0);
        exitHomeEditMode();
        if (target.isFolder) {
            showEditFolderDialog(target);
        } else {
            showEditShortcutDialog(new BrowserStore.Shortcut(target.id, target.title, target.url), null);
        }
    }

    private void onHomeFolderSelectedAction() {
        BrowserStore bStore = BrowserStore.get(act);
        List<String> scIds = selectedShortcutNodeIds(bStore);
        if (scIds.isEmpty()) return;
        showPickFolderForShortcuts(scIds);
    }

    private void onHomeDeleteSelectedAction() {
        BrowserStore bStore = BrowserStore.get(act);
        final List<BrowserStore.HomeNode> sel = selectedHomeNodesList(bStore);
        if (sel.isEmpty()) return;
        final List<String> ids = new java.util.ArrayList<>();
        boolean hasNonEmptyFolder = false;
        for (BrowserStore.HomeNode n : sel) {
            ids.add(n.id);
            if (n.isFolder && !n.children.isEmpty()) hasNonEmptyFolder = true;
        }
        Runnable doDelete = () -> {
            int removed = BrowserStore.get(act).removeNodesBatch(ids, true);
            exitHomeEditMode();
            if (removed > 0) {
                toast(removed == 1 ? "Pintasan dihapus" : (removed + " item dihapus"));
            }
        };
        if (sel.size() == 1 && !hasNonEmptyFolder) {
            doDelete.run();
        } else {
            String msg = hasNonEmptyFolder
                    ? "Hapus " + sel.size() + " item terpilih? Isi folder akan dipindahkan ke Beranda."
                    : "Hapus " + sel.size() + " pintasan terpilih dari Beranda?";
            AppDialog.confirm(act, "Hapus pintasan?", msg, "Batal", "Hapus", doDelete);
        }
    }

    private void wireHomeNodeInteractions(final View cell, final BrowserStore.HomeNode node, final int nodeIdx) {
        final int smallR = Ui.smallRadius(act);

        if (!homeEditMode) {
            cell.setOnTouchListener(null);
            cell.setOnDragListener(null);
            cell.setOnClickListener(v -> {
                if (node.isFolder) {
                    showFolderContentsDialog(node);
                } else {
                    engine.loadUrlInActiveTab(node.url);
                }
            });
            cell.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                enterHomeEditMode(node.id);
                return true;
            });
            return;
        }

        // Edit/Select mode: Tap = Select/Deselect, Hold 220ms & Drag = Reorder or Drop onto Folder!
        final float touchSlop = ViewConfiguration.get(act).getScaledTouchSlop();
        final float[] downPos = new float[2];
        final boolean[] dragStarted = {false};
        final boolean[] movedTooFar = {false};
        final Runnable holdToDrag = () -> {
            if (!homeEditMode || movedTooFar[0]) return;
            dragStarted[0] = true;
            cell.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            cell.setAlpha(0.35f);
            ClipData cd = ClipData.newPlainText("vzdm_home_node", node.id);
            View.DragShadowBuilder shadow = new View.DragShadowBuilder(cell);
            boolean ok = Build.VERSION.SDK_INT >= 24
                    ? cell.startDragAndDrop(cd, shadow, node, 0)
                    : cell.startDrag(cd, shadow, node, 0);
            if (!ok) {
                cell.setAlpha(1f);
                dragStarted[0] = false;
            }
        };

        cell.setOnClickListener(null);
        cell.setOnLongClickListener(null);
        cell.setOnTouchListener((v, ev) -> {
            int action = ev.getActionMasked();
            switch (action) {
                case MotionEvent.ACTION_DOWN:
                    downPos[0] = ev.getX();
                    downPos[1] = ev.getY();
                    dragStarted[0] = false;
                    movedTooFar[0] = false;
                    main.removeCallbacks(holdToDrag);
                    main.postDelayed(holdToDrag, 220L);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragStarted[0] && Math.hypot(ev.getX() - downPos[0], ev.getY() - downPos[1]) > touchSlop) {
                        movedTooFar[0] = true;
                        main.removeCallbacks(holdToDrag);
                    }
                    return false;
                case MotionEvent.ACTION_UP:
                    main.removeCallbacks(holdToDrag);
                    if (!dragStarted[0] && !movedTooFar[0]) {
                        v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                        toggleHomeSelection(node.id);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    main.removeCallbacks(holdToDrag);
                    return false;
                default:
                    return false;
            }
        });

        cell.setOnDragListener((v, ev) -> {
            Object local = ev.getLocalState();
            if (!(local instanceof BrowserStore.HomeNode)) return false;
            BrowserStore.HomeNode dragged = (BrowserStore.HomeNode) local;
            switch (ev.getAction()) {
                case DragEvent.ACTION_DRAG_STARTED:
                    return true;
                case DragEvent.ACTION_DRAG_ENTERED:
                    if (!dragged.id.equals(node.id)) {
                        boolean intoFolder = node.isFolder && !dragged.isFolder;
                        v.setBackground(Ui.outlined(
                                intoFolder ? Ui.accentSoft(act) : Ui.withAlpha(Ui.accent(act), 24),
                                Ui.accent(act), intoFolder ? 2 : 1, smallR, act));
                        v.setScaleX(intoFolder ? 1.07f : 0.96f);
                        v.setScaleY(intoFolder ? 1.07f : 0.96f);
                    }
                    return true;
                case DragEvent.ACTION_DRAG_EXITED:
                    v.setBackground(null);
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                    return true;
                case DragEvent.ACTION_DROP:
                    v.setBackground(null);
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                    if (dragged.id.equals(node.id)) {
                        return true;
                    }
                    v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    BrowserStore bStore = BrowserStore.get(act);
                    if (node.isFolder && !dragged.isFolder) {
                        List<String> batchIds = selectedHomeIds.contains(dragged.id)
                                ? selectedShortcutNodeIds(bStore)
                                : java.util.Collections.singletonList(dragged.id);
                        if (batchIds.isEmpty()) batchIds = java.util.Collections.singletonList(dragged.id);
                        int moved = bStore.moveShortcutsToFolderBatch(batchIds, node.id);
                        selectedHomeIds.removeAll(batchIds);
                        updateHomeEditBarState(bStore);
                        lastHomeSignature = "";
                        syncUi();
                        toast(moved > 1 ? (moved + " pintasan dimasukkan ke " + node.title)
                                : ("Dimasukkan ke " + node.title));
                    } else {
                        bStore.moveNodeToIndex(dragged.id, nodeIdx);
                        lastHomeSignature = "";
                        syncUi();
                    }
                    return true;
                case DragEvent.ACTION_DRAG_ENDED:
                    v.setBackground(null);
                    v.setScaleX(1f);
                    v.setScaleY(1f);
                    v.setAlpha(1f);
                    return true;
                default:
                    return true;
            }
        });
    }

    private int resolveShortcutIconDp(int cols) {
        int base = Settings.homeShortcutIconDp(act); // Kecil=52, Sedang=60, Besar=68, Ekstra=76
        int colBonus = (cols <= 3) ? 10 : (cols == 4 ? 6 : (cols >= 6 ? -6 : 0));
        int desired = base + colBonus;
        // Clamp safely so icons stay big & bold without ever clipping column width
        int usableDp = Math.max(280, Ui.screenWidthDp(act) - (Ui.screenMarginDp(act) * 2));
        float uiScale = Settings.uiScale(act);
        int maxAllowed = (int) (((usableDp / (float) Math.max(1, cols)) - 10.0f) / Math.max(0.85f, uiScale));
        return Math.max(42, Math.min(desired, Math.max(46, maxAllowed)));
    }

    private int resolveShortcutRadiusDp(int iconDp) {
        String shape = Settings.homeShortcutIconShape(act);
        if ("Bulat".equals(shape)) return iconDp / 2;
        if ("Kotak".equals(shape)) return 9;
        return Math.max(14, iconDp / 4); // Squircle scaled cleanly to icon size
    }

    private LinearLayout buildSelectBadge(boolean selected) {
        LinearLayout badge = new LinearLayout(act);
        badge.setGravity(Gravity.CENTER);
        if (selected) {
            badge.setBackground(Ui.outlined(Ui.accent(act), Ui.bg(act), 1, 10, act));
            badge.addView(Icons.view(act, Icons.Kind.CHECK, 11, Ui.onAccent(act)),
                    new LinearLayout.LayoutParams(Ui.dp(act, 11), Ui.dp(act, 11)));
        } else {
            badge.setBackground(Ui.outlined(Color.argb(170, 14, 18, 24), Color.argb(180, 255, 255, 255), 1, 10, act));
        }
        return badge;
    }

    private LinearLayout buildShortcutTile(String title, String url, int iconDp, int radiusDp,
                                           boolean showLabel, int primaryTxt, int cardFill, int cardBorder,
                                           boolean selectMode, boolean selected,
                                           Runnable onClick, Runnable onLongClick) {
        LinearLayout cell = new LinearLayout(act);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(Ui.dp(act, 3), Ui.dp(act, 2), Ui.dp(act, 3), Ui.dp(act, 2));

        FrameLayout outerBox = new FrameLayout(act);
        int sizePx = Ui.dp(act, iconDp);

        FrameLayout iconBox = new FrameLayout(act);
        int borderCol = selected ? Ui.accent(act) : cardBorder;
        iconBox.setBackground(Ui.ripple(act, Ui.outlined(cardFill, borderCol, selected ? 2 : 1, radiusDp, act)));
        iconBox.setClipToOutline(true);

        // Monogram fallback underneath
        String letter = monogramFor(title, url);
        int tint = monogramColor(url);
        TextView mono = Ui.text(act, letter, Math.max(14.0f, iconDp * 0.36f), Color.WHITE, true);
        mono.setGravity(Gravity.CENTER);
        mono.setIncludeFontPadding(false);
        mono.setBackground(Ui.rounded(tint, radiusDp, act));
        iconBox.addView(mono, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ImageView favImg = new ImageView(act);
        favImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        favImg.setVisibility(View.GONE);
        iconBox.addView(favImg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FaviconCache.loadFavicon(act, url, bmp -> {
            if (bmp != null && !detached) {
                favImg.setImageBitmap(bmp);
                favImg.setVisibility(View.VISIBLE);
                mono.setVisibility(View.GONE);
            }
        });

        outerBox.addView(iconBox, new FrameLayout.LayoutParams(sizePx, sizePx));

        if (selectMode) {
            LinearLayout badge = buildSelectBadge(selected);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20));
            blp.gravity = Gravity.TOP | Gravity.END;
            blp.setMargins(0, Ui.dp(act, 3), Ui.dp(act, 3), 0);
            outerBox.addView(badge, blp);
        }

        cell.addView(outerBox, new LinearLayout.LayoutParams(sizePx, sizePx));

        if (showLabel) {
            TextView tv = Ui.text(act, title != null && !title.isEmpty() ? title : BrowserStore.normalizeHost(url),
                    12.0f, selected ? Ui.accent(act) : primaryTxt, selected);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setGravity(Gravity.CENTER);
            tv.setIncludeFontPadding(false);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(act, 6);
            cell.addView(tv, tlp);
        }

        if (onClick != null) {
            cell.setOnClickListener(v -> onClick.run());
        }
        if (onLongClick != null) {
            cell.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                onLongClick.run();
                return true;
            });
        }
        return cell;
    }

    /**
     * Soul-Browser-style Folder Tile showing a crisp 2x2 mini-icon mosaic of up to 4 children.
     */
    private LinearLayout buildFolderTile(final BrowserStore.HomeNode folder, int iconDp, int radiusDp,
                                         boolean showLabel, int primaryTxt, int cardFill, int cardBorder,
                                         boolean selectMode, boolean selected) {
        LinearLayout cell = new LinearLayout(act);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(Ui.dp(act, 3), Ui.dp(act, 2), Ui.dp(act, 3), Ui.dp(act, 2));

        int sizePx = Ui.dp(act, iconDp);
        int padPx = Ui.dp(act, 6);
        int gapPx = Ui.dp(act, 4);
        int miniPx = Math.max(Ui.dp(act, 14), (sizePx - padPx * 2 - gapPx) / 2);

        FrameLayout outerBox = new FrameLayout(act);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(padPx, padPx, padPx, padPx);
        int borderCol = selected ? Ui.accent(act) : cardBorder;
        box.setBackground(Ui.ripple(act, Ui.outlined(cardFill, borderCol, selected ? 2 : 1, radiusDp, act)));

        if (folder.children.isEmpty()) {
            box.addView(Icons.view(act, Icons.Kind.FOLDER, 24, Ui.accent(act)),
                    new LinearLayout.LayoutParams(Ui.dp(act, 24), Ui.dp(act, 24)));
        } else {
            for (int r = 0; r < 2; r++) {
                LinearLayout subRow = new LinearLayout(act);
                subRow.setOrientation(LinearLayout.HORIZONTAL);
                subRow.setGravity(Gravity.CENTER);
                LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, miniPx);
                if (r > 0) srlp.topMargin = gapPx;

                for (int c = 0; c < 2; c++) {
                    int idx = r * 2 + c;
                    FrameLayout mini = new FrameLayout(act);
                    LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(miniPx, miniPx);
                    if (c > 0) mlp.leftMargin = gapPx;

                    if (idx < folder.children.size()) {
                        BrowserStore.Shortcut sc = folder.children.get(idx);
                        int mRad = Math.max(5, radiusDp / 3);
                        mini.setBackground(Ui.rounded(monogramColor(sc.url), mRad, act));
                        mini.setClipToOutline(true);

                        TextView mLet = Ui.text(act, monogramFor(sc.title, sc.url), 10.5f, Color.WHITE, true);
                        mLet.setGravity(Gravity.CENTER);
                        mLet.setIncludeFontPadding(false);
                        mini.addView(mLet, new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                        ImageView mImg = new ImageView(act);
                        mImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        mImg.setVisibility(View.GONE);
                        mini.addView(mImg, new FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

                        FaviconCache.loadFavicon(act, sc.url, bmp -> {
                            if (bmp != null && !detached) {
                                mImg.setImageBitmap(bmp);
                                mImg.setVisibility(View.VISIBLE);
                                mLet.setVisibility(View.GONE);
                            }
                        });
                    }
                    subRow.addView(mini, mlp);
                }
                box.addView(subRow, srlp);
            }
        }

        outerBox.addView(box, new FrameLayout.LayoutParams(sizePx, sizePx));

        if (selectMode) {
            LinearLayout badge = buildSelectBadge(selected);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20));
            blp.gravity = Gravity.TOP | Gravity.END;
            blp.setMargins(0, Ui.dp(act, 3), Ui.dp(act, 3), 0);
            outerBox.addView(badge, blp);
        }

        cell.addView(outerBox, new LinearLayout.LayoutParams(sizePx, sizePx));

        if (showLabel) {
            TextView tv = Ui.text(act, folder.title, 12.0f, selected ? Ui.accent(act) : primaryTxt, selected);
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setGravity(Gravity.CENTER);
            tv.setIncludeFontPadding(false);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(act, 6);
            cell.addView(tv, tlp);
        }
        return cell;
    }

    private LinearLayout buildAddTile(int iconDp, int radiusDp, boolean showLabel,
                                      int mutedTxt, int cardFill, int cardBorder) {
        LinearLayout cell = new LinearLayout(act);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(Ui.dp(act, 3), Ui.dp(act, 2), Ui.dp(act, 3), Ui.dp(act, 2));

        int sizePx = Ui.dp(act, iconDp);
        LinearLayout box = new LinearLayout(act);
        box.setGravity(Gravity.CENTER);
        box.setBackground(Ui.ripple(act, Ui.outlined(Ui.withAlpha(cardFill, 140), cardBorder, 1, radiusDp, act)));
        box.addView(Icons.view(act, Icons.Kind.ADD, 24, mutedTxt),
                new LinearLayout.LayoutParams(Ui.dp(act, 24), Ui.dp(act, 24)));
        cell.addView(box, new LinearLayout.LayoutParams(sizePx, sizePx));

        if (showLabel) {
            TextView tv = Ui.text(act, "Tambah", 12.0f, mutedTxt, false);
            tv.setSingleLine(true);
            tv.setGravity(Gravity.CENTER);
            tv.setIncludeFontPadding(false);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(act, 6);
            cell.addView(tv, tlp);
        }

        cell.setOnClickListener(v -> showAddHomeItemSheet());
        return cell;
    }

    private String monogramFor(String title, String url) {
        String base = (title != null && !title.trim().isEmpty()) ? title.trim() : BrowserStore.normalizeHost(url);
        if (base == null || base.isEmpty()) return "W";
        return base.substring(0, 1).toUpperCase(Locale.US);
    }

    private int monogramColor(String url) {
        int[] palette = {
                0xFF2563EB, 0xFF0D9488, 0xFF7C3AED, 0xFFDB2777,
                0xFFD97706, 0xFF059669, 0xFFDC2626, 0xFF4F46E5, 0xFF0284C7
        };
        int h = Math.abs((url != null ? url : "vzdm").hashCode());
        return palette[h % palette.length];
    }

    // === Folder Popup & Shortcut / Folder Management Dialogs ===

    private void showAddHomeItemSheet() {
        LinearLayout sheet = AppDialog.sheet(act, "Tambah ke Beranda", "Pintasan situs atau folder kelompok");
        final Dialog[] dlgRef = new Dialog[1];

        addSheetAction(sheet, Icons.Kind.ADD, "Tambah pintasan web", "Simpan situs favorit di beranda", () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            showEditShortcutDialog(null, null);
        });
        addSheetAction(sheet, Icons.Kind.FOLDER_ADD, "Buat folder pintasan", "Kelompokkan beberapa situs dalam 1 ikon", () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            showEditFolderDialog(null);
        });
        addSheetAction(sheet, Icons.Kind.GRID, "Kustomisasi beranda & pintasan", "Kolom, ukuran, bentuk ikon, wallpaper", () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            if (callbacks != null) callbacks.onOpenBrowserHomeSettings();
        });

        Button close = AppDialog.secondaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private void showFolderContentsDialog(final BrowserStore.HomeNode folder) {
        final String folderId = folder.id;
        final LinearLayout sheet = AppDialog.sheet(act, folder.title,
                folder.children.size() + " pintasan · Tahan pintasan untuk pilih & atur");
        final Dialog[] dlgRef = new Dialog[1];
        final int smallR = Ui.smallRadius(act);

        final boolean[] folderEditMode = {false};
        final java.util.LinkedHashSet<String> selectedChildIds = new java.util.LinkedHashSet<>();

        // Clean docked edit/select bar inside Folder Dialog (never floats or sticks!)
        final LinearLayout fEditBar = new LinearLayout(act);
        fEditBar.setOrientation(LinearLayout.VERTICAL);
        fEditBar.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act));
        fEditBar.setPadding(Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 10), Ui.dp(act, 8));
        fEditBar.setVisibility(View.GONE);

        LinearLayout feTop = new LinearLayout(act);
        feTop.setOrientation(LinearLayout.HORIZONTAL);
        feTop.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout feClose = Ui.iconButton(act, Icons.Kind.CLOSE, 15, Ui.text(act), Ui.card(act), 8);
        feTop.addView(feClose, new LinearLayout.LayoutParams(Ui.dp(act, 30), Ui.dp(act, 30)));

        final TextView feCountTv = Ui.text(act, "Pilih pintasan", 13.0f, Ui.text(act), true);
        feCountTv.setSingleLine(true);
        feCountTv.setPadding(Ui.dp(act, 9), 0, Ui.dp(act, 6), 0);
        feTop.addView(feCountTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        final TextView feSelAll = Ui.text(act, "Pilih semua", 11.0f, Ui.accent(act), true);
        feSelAll.setSingleLine(true);
        feSelAll.setIncludeFontPadding(false);
        feSelAll.setBackground(Ui.ripple(act, Ui.rounded(Ui.accentSoft(act), 8, act)));
        feSelAll.setPadding(Ui.dp(act, 9), Ui.dp(act, 5), Ui.dp(act, 9), Ui.dp(act, 5));
        feTop.addView(feSelAll, Ui.wrapParams());
        fEditBar.addView(feTop);

        LinearLayout feActs = new LinearLayout(act);
        feActs.setOrientation(LinearLayout.HORIZONTAL);
        feActs.setPadding(0, Ui.dp(act, 8), 0, 0);

        final LinearLayout feEditBtn = buildHomeEditActionPill(Icons.Kind.EDIT, "Edit", Ui.text(act), Ui.card(act));
        feActs.addView(feEditBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        final LinearLayout feOutBtn = buildHomeEditActionPill(Icons.Kind.HOME, "Keluarkan", Ui.accent(act), Ui.accentSoft(act));
        LinearLayout.LayoutParams foLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        foLp.leftMargin = Ui.dp(act, 6);
        feActs.addView(feOutBtn, foLp);

        final LinearLayout feDelBtn = buildHomeEditActionPill(Icons.Kind.DELETE, "Hapus", Ui.danger(act), Ui.withAlpha(Ui.danger(act), 26));
        LinearLayout.LayoutParams fdLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        fdLp.leftMargin = Ui.dp(act, 6);
        feActs.addView(feDelBtn, fdLp);
        fEditBar.addView(feActs);

        sheet.addView(fEditBar, topMarginLp(10));

        final LinearLayout gridWrap = new LinearLayout(act);
        gridWrap.setOrientation(LinearLayout.VERTICAL);
        gridWrap.setPadding(0, Ui.dp(act, 12), 0, Ui.dp(act, 6));
        sheet.addView(gridWrap);

        final LinearLayout actionRow = new LinearLayout(act);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setPadding(0, Ui.dp(act, 6), 0, 0);

        LinearLayout addBtn = Ui.iconTextButton(act, Icons.Kind.ADD, "Tambah", true);
        addBtn.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            showEditShortcutDialog(null, folderId);
        });
        actionRow.addView(addBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        LinearLayout editFolderBtn = Ui.iconTextButton(act, Icons.Kind.EDIT, "Ubah nama", false);
        editFolderBtn.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            BrowserStore.HomeNode curF = BrowserStore.get(act).findNodeById(folderId);
            if (curF != null) showEditFolderDialog(curF);
        });
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        elp.leftMargin = Ui.dp(act, 8);
        actionRow.addView(editFolderBtn, elp);
        sheet.addView(actionRow);

        final int cols = 4;
        final int iconDp = Math.min(62, resolveShortcutIconDp(cols));
        final int radDp = resolveShortcutRadiusDp(iconDp);

        final Runnable[] renderFolderGrid = new Runnable[1];
        renderFolderGrid[0] = () -> {
            BrowserStore bStore = BrowserStore.get(act);
            BrowserStore.HomeNode curFolder = bStore.findNodeById(folderId);
            List<BrowserStore.Shortcut> children = (curFolder != null)
                    ? new java.util.ArrayList<>(curFolder.children)
                    : java.util.Collections.emptyList();

            // Prune stale IDs
            java.util.Set<String> validIds = new java.util.HashSet<>();
            for (BrowserStore.Shortcut s : children) validIds.add(s.id);
            selectedChildIds.retainAll(validIds);
            if (children.isEmpty()) {
                folderEditMode[0] = false;
                selectedChildIds.clear();
            }

            boolean editOn = folderEditMode[0];
            fEditBar.setVisibility(editOn ? View.VISIBLE : View.GONE);
            actionRow.setVisibility(editOn ? View.GONE : View.VISIBLE);

            if (editOn) {
                int selN = selectedChildIds.size();
                feCountTv.setText(selN > 0 ? (selN + " dipilih · Geser untuk urutkan") : "Pilih pintasan");
                feSelAll.setText(selN >= children.size() ? "Batal pilih" : "Pilih semua");
                feEditBtn.setEnabled(selN == 1);
                feEditBtn.setAlpha(selN == 1 ? 1.0f : 0.36f);
                feOutBtn.setEnabled(selN >= 1);
                feOutBtn.setAlpha(selN >= 1 ? 1.0f : 0.36f);
                feDelBtn.setEnabled(selN >= 1);
                feDelBtn.setAlpha(selN >= 1 ? 1.0f : 0.36f);
            }

            gridWrap.removeAllViews();
            if (children.isEmpty()) {
                TextView empty = Ui.text(act, "Folder masih kosong", 13.0f, Ui.muted(act), false);
                empty.setPadding(0, Ui.dp(act, 10), 0, Ui.dp(act, 12));
                gridWrap.addView(empty);
                return;
            }

            int total = children.size();
            int rows = (total + cols - 1) / cols;
            final float touchSlop = ViewConfiguration.get(act).getScaledTouchSlop();
            for (int r = 0; r < rows; r++) {
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = Ui.dp(act, 12);
                for (int c = 0; c < cols; c++) {
                    final int idx = r * cols + c;
                    if (idx < total) {
                        final BrowserStore.Shortcut sc = children.get(idx);
                        boolean isSel = editOn && selectedChildIds.contains(sc.id);
                        final LinearLayout tile = buildShortcutTile(
                                sc.title, sc.url, iconDp, radDp, true,
                                Ui.text(act), Ui.cardAlt(act), Ui.border(act),
                                editOn, isSel, null, null);

                        if (!editOn) {
                            tile.setOnClickListener(v -> {
                                if (dlgRef[0] != null) dlgRef[0].dismiss();
                                engine.loadUrlInActiveTab(sc.url);
                            });
                            tile.setOnLongClickListener(v -> {
                                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                                folderEditMode[0] = true;
                                selectedChildIds.clear();
                                selectedChildIds.add(sc.id);
                                renderFolderGrid[0].run();
                                return true;
                            });
                        } else {
                            final float[] downPos = new float[2];
                            final boolean[] dragStarted = {false};
                            final boolean[] movedTooFar = {false};
                            final Runnable holdDrag = () -> {
                                if (!folderEditMode[0] || movedTooFar[0]) return;
                                dragStarted[0] = true;
                                tile.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                                tile.setAlpha(0.35f);
                                ClipData cd = ClipData.newPlainText("vzdm_folder_child", sc.id);
                                View.DragShadowBuilder shadow = new View.DragShadowBuilder(tile);
                                boolean ok = Build.VERSION.SDK_INT >= 24
                                        ? tile.startDragAndDrop(cd, shadow, sc, 0)
                                        : tile.startDrag(cd, shadow, sc, 0);
                                if (!ok) {
                                    tile.setAlpha(1f);
                                    dragStarted[0] = false;
                                }
                            };
                            tile.setOnTouchListener((v, ev) -> {
                                switch (ev.getActionMasked()) {
                                    case MotionEvent.ACTION_DOWN:
                                        downPos[0] = ev.getX();
                                        downPos[1] = ev.getY();
                                        dragStarted[0] = false;
                                        movedTooFar[0] = false;
                                        main.removeCallbacks(holdDrag);
                                        main.postDelayed(holdDrag, 220L);
                                        return true;
                                    case MotionEvent.ACTION_MOVE:
                                        if (!dragStarted[0] && Math.hypot(ev.getX() - downPos[0], ev.getY() - downPos[1]) > touchSlop) {
                                            movedTooFar[0] = true;
                                            main.removeCallbacks(holdDrag);
                                        }
                                        return false;
                                    case MotionEvent.ACTION_UP:
                                        main.removeCallbacks(holdDrag);
                                        if (!dragStarted[0] && !movedTooFar[0]) {
                                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                                            if (!selectedChildIds.add(sc.id)) selectedChildIds.remove(sc.id);
                                            renderFolderGrid[0].run();
                                        }
                                        return true;
                                    case MotionEvent.ACTION_CANCEL:
                                        main.removeCallbacks(holdDrag);
                                        return false;
                                    default:
                                        return false;
                                }
                            });
                            tile.setOnDragListener((v, ev) -> {
                                Object local = ev.getLocalState();
                                if (!(local instanceof BrowserStore.Shortcut)) return false;
                                BrowserStore.Shortcut dragged = (BrowserStore.Shortcut) local;
                                switch (ev.getAction()) {
                                    case DragEvent.ACTION_DRAG_STARTED:
                                        return true;
                                    case DragEvent.ACTION_DRAG_ENTERED:
                                        if (!dragged.id.equals(sc.id)) {
                                            v.setBackground(Ui.outlined(Ui.accentSoft(act), Ui.accent(act), 1, smallR, act));
                                        }
                                        return true;
                                    case DragEvent.ACTION_DRAG_EXITED:
                                        v.setBackground(null);
                                        return true;
                                    case DragEvent.ACTION_DROP:
                                        v.setBackground(null);
                                        if (!dragged.id.equals(sc.id)) {
                                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                                            BrowserStore.get(act).moveFolderChildToIndex(folderId, dragged.id, idx);
                                            lastHomeSignature = "";
                                            syncUi();
                                            renderFolderGrid[0].run();
                                        }
                                        return true;
                                    case DragEvent.ACTION_DRAG_ENDED:
                                        v.setBackground(null);
                                        v.setAlpha(1f);
                                        return true;
                                    default:
                                        return true;
                                }
                            });
                        }
                        row.addView(tile, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
                    } else {
                        row.addView(new View(act), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
                    }
                }
                gridWrap.addView(row, rlp);
            }
        };

        feClose.setOnClickListener(v -> {
            folderEditMode[0] = false;
            selectedChildIds.clear();
            renderFolderGrid[0].run();
        });
        feSelAll.setOnClickListener(v -> {
            BrowserStore.HomeNode curF = BrowserStore.get(act).findNodeById(folderId);
            if (curF == null || curF.children.isEmpty()) return;
            if (selectedChildIds.size() >= curF.children.size()) {
                selectedChildIds.clear();
            } else {
                selectedChildIds.clear();
                for (BrowserStore.Shortcut s : curF.children) selectedChildIds.add(s.id);
            }
            renderFolderGrid[0].run();
        });
        feEditBtn.setOnClickListener(v -> {
            if (selectedChildIds.size() != 1) return;
            String targetId = selectedChildIds.iterator().next();
            BrowserStore.HomeNode curF = BrowserStore.get(act).findNodeById(folderId);
            if (curF == null) return;
            for (BrowserStore.Shortcut s : curF.children) {
                if (targetId.equals(s.id)) {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    showEditShortcutDialog(s, folderId);
                    return;
                }
            }
        });
        feOutBtn.setOnClickListener(v -> {
            if (selectedChildIds.isEmpty()) return;
            List<String> ids = new java.util.ArrayList<>(selectedChildIds);
            int moved = BrowserStore.get(act).moveFolderChildrenOutBatch(folderId, ids);
            selectedChildIds.clear();
            folderEditMode[0] = false;
            lastHomeSignature = "";
            syncUi();
            renderFolderGrid[0].run();
            if (moved > 0) {
                toast(moved == 1 ? "Dikeluarkan ke Beranda" : (moved + " pintasan dikeluarkan ke Beranda"));
            }
        });
        feDelBtn.setOnClickListener(v -> {
            if (selectedChildIds.isEmpty()) return;
            List<String> ids = new java.util.ArrayList<>(selectedChildIds);
            int removed = BrowserStore.get(act).removeFolderChildrenBatch(folderId, ids);
            selectedChildIds.clear();
            folderEditMode[0] = false;
            lastHomeSignature = "";
            syncUi();
            renderFolderGrid[0].run();
            if (removed > 0) {
                toast(removed == 1 ? "Pintasan dihapus" : (removed + " pintasan dihapus"));
            }
        });

        renderFolderGrid[0].run();

        Button close = AppDialog.secondaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private void showPickFolderForShortcuts(final List<String> shortcutIds) {
        if (shortcutIds == null || shortcutIds.isEmpty()) return;
        BrowserStore bStore = BrowserStore.get(act);
        List<BrowserStore.HomeNode> folders = bStore.foldersOnly();
        String sub = shortcutIds.size() == 1 ? "Pilih folder tujuan" : (shortcutIds.size() + " pintasan dipilih");
        LinearLayout sheet = AppDialog.sheet(act, "Masukkan ke folder", sub);
        final Dialog[] dlgRef = new Dialog[1];

        for (final BrowserStore.HomeNode f : folders) {
            addSheetAction(sheet, Icons.Kind.FOLDER, f.title, f.children.size() + " pintasan", () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                int moved = bStore.moveShortcutsToFolderBatch(shortcutIds, f.id);
                exitHomeEditMode();
                if (moved > 0) {
                    toast(moved == 1 ? ("Dipindahkan ke " + f.title) : (moved + " pintasan dipindahkan ke " + f.title));
                }
            });
        }
        addSheetAction(sheet, Icons.Kind.FOLDER_ADD, "Buat folder baru...", null, () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            showCreateFolderWithShortcutsDialog(shortcutIds);
        });

        Button close = AppDialog.secondaryButton(act, "Batal");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private void showCreateFolderWithShortcutsDialog(final List<String> shortcutIds) {
        if (shortcutIds == null || shortcutIds.isEmpty()) return;
        String sub = shortcutIds.size() == 1
                ? "Masukkan pintasan ke folder baru"
                : ("Masukkan " + shortcutIds.size() + " pintasan ke folder baru");
        LinearLayout sheet = AppDialog.sheet(act, "Folder baru", sub);
        EditText et = styledInput("Nama folder", "");
        sheet.addView(et, topMarginLp(12));
        Button cancel = AppDialog.secondaryButton(act, "Batal");
        Button ok = AppDialog.primaryButton(act, "Buat");
        sheet.addView(AppDialog.buttonRow(act, cancel, ok));
        Dialog dlg = AppDialog.show(act, sheet, true);
        cancel.setOnClickListener(v -> dlg.dismiss());
        ok.setOnClickListener(v -> {
            String name = et.getText().toString().trim();
            if (name.isEmpty()) name = "Folder";
            BrowserStore bStore = BrowserStore.get(act);
            BrowserStore.HomeNode f = bStore.createFolder(name);
            int moved = bStore.moveShortcutsToFolderBatch(shortcutIds, f.id);
            dlg.dismiss();
            exitHomeEditMode();
            if (moved > 0) {
                toast(moved == 1 ? ("Dimasukkan ke " + f.title) : (moved + " pintasan dimasukkan ke " + f.title));
            }
        });
    }

    private void showEditFolderDialog(final BrowserStore.HomeNode existing) {
        LinearLayout sheet = AppDialog.sheet(act, existing == null ? "Buat folder" : "Ubah nama folder", null);
        EditText et = styledInput("Nama folder (mis. Film, Sosial, Tools)", existing != null ? existing.title : "");
        sheet.addView(et, topMarginLp(12));
        Button cancel = AppDialog.secondaryButton(act, "Batal");
        Button save = AppDialog.primaryButton(act, "Simpan");
        sheet.addView(AppDialog.buttonRow(act, cancel, save));
        Dialog dlg = AppDialog.show(act, sheet, true);
        cancel.setOnClickListener(v -> dlg.dismiss());
        save.setOnClickListener(v -> {
            String name = et.getText().toString().trim();
            if (name.isEmpty()) {
                toast("Nama folder kosong");
                return;
            }
            BrowserStore bStore = BrowserStore.get(act);
            if (existing == null) {
                bStore.createFolder(name);
            } else {
                bStore.renameFolder(existing.id, name);
            }
            dlg.dismiss();
            lastHomeSignature = "";
            syncUi();
        });
    }

    private void showEditShortcutDialog(final BrowserStore.Shortcut existing, final String folderId) {
        showEditShortcutDialogPrefilled(existing, folderId,
                existing != null ? existing.title : "",
                existing != null ? existing.url : "");
    }

    private void showEditShortcutDialogPrefilled(final BrowserStore.Shortcut existing, final String folderId,
                                                 String initTitle, String initUrl) {
        LinearLayout sheet = AppDialog.sheet(act,
                existing == null ? "Tambah pintasan" : "Edit pintasan",
                folderId != null ? "Disimpan ke dalam folder" : "Tampil di halaman utama");

        EditText titleEt = styledInput("Nama situs", initTitle);
        sheet.addView(titleEt, topMarginLp(12));

        EditText urlEt = styledInput("https://contoh.com", initUrl);
        urlEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        sheet.addView(urlEt, topMarginLp(8));

        Button cancel = AppDialog.secondaryButton(act, "Batal");
        Button save = AppDialog.primaryButton(act, "Simpan");
        sheet.addView(AppDialog.buttonRow(act, cancel, save));
        Dialog dlg = AppDialog.show(act, sheet, true);
        cancel.setOnClickListener(v -> dlg.dismiss());
        save.setOnClickListener(v -> {
            String rawUrl = urlEt.getText().toString().trim();
            if (rawUrl.isEmpty()) {
                toast("URL wajib diisi");
                return;
            }
            if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) {
                rawUrl = "https://" + rawUrl;
            }
            String title = titleEt.getText().toString().trim();
            if (title.isEmpty()) {
                title = BrowserStore.normalizeHost(rawUrl);
            }
            BrowserStore bStore = BrowserStore.get(act);
            if (existing == null) {
                if (folderId != null) {
                    bStore.addShortcutToFolder(folderId, title, rawUrl);
                } else {
                    bStore.addShortcut(title, rawUrl);
                }
            } else {
                if (folderId != null) {
                    bStore.editFolderShortcut(folderId, existing.id, title, rawUrl);
                } else {
                    bStore.editShortcut(existing.id, title, rawUrl);
                }
            }
            dlg.dismiss();
            lastHomeSignature = "";
            syncUi();
            toast("Pintasan disimpan");
        });
    }

    private void showAddCurrentPageToHomeDialog(final String pageTitle, final String pageUrl) {
        BrowserStore bStore = BrowserStore.get(act);
        List<BrowserStore.HomeNode> folders = bStore.foldersOnly();
        if (folders.isEmpty()) {
            showEditShortcutDialogPrefilled(null, null, pageTitle, pageUrl);
            return;
        }
        LinearLayout sheet = AppDialog.sheet(act, "Tambah ke Beranda", pageTitle);
        final Dialog[] dlgRef = new Dialog[1];

        addSheetAction(sheet, Icons.Kind.HOME, "Halaman utama", "Tampil langsung di grid beranda", () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            showEditShortcutDialogPrefilled(null, null, pageTitle, pageUrl);
        });
        for (final BrowserStore.HomeNode f : folders) {
            addSheetAction(sheet, Icons.Kind.FOLDER, "Folder: " + f.title, f.children.size() + " pintasan", () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                showEditShortcutDialogPrefilled(null, f.id, pageTitle, pageUrl);
            });
        }
        Button cancel = AppDialog.secondaryButton(act, "Batal");
        sheet.addView(AppDialog.buttonRow(act, cancel, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        cancel.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private EditText styledInput(String hint, String value) {
        EditText et = new EditText(act);
        et.setHint(hint);
        et.setText(value != null ? value : "");
        et.setTextColor(Ui.text(act));
        et.setHintTextColor(Ui.muted(act));
        et.setTextSize(Ui.sp(act, 14.0f));
        et.setSingleLine(true);
        et.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, Ui.smallRadius(act), act));
        et.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 12), Ui.dp(act, 10));
        return et;
    }

    private LinearLayout.LayoutParams topMarginLp(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(act, dp);
        return lp;
    }

    private LinearLayout quickTile(Icons.Kind icon, String label, int primaryTxt,
                                   int cardFill, int cardBorder, Runnable action) {
        LinearLayout tile = new LinearLayout(act);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setBackground(Ui.ripple(act, Ui.outlined(cardFill, cardBorder, 1, Ui.smallRadius(act), act)));
        tile.setPadding(Ui.dp(act, 6), Ui.dp(act, 13), Ui.dp(act, 6), Ui.dp(act, 12));
        tile.addView(Icons.view(act, icon, 21, Ui.accent(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 21), Ui.dp(act, 21)));
        TextView tv = Ui.text(act, label, 12.0f, primaryTxt, false);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setIncludeFontPadding(false);
        tv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams tlp = Ui.wrapParams();
        tlp.gravity = Gravity.CENTER_HORIZONTAL;
        tlp.topMargin = Ui.dp(act, 5);
        tile.addView(tv, tlp);
        tile.setOnClickListener(v -> action.run());
        return tile;
    }

    private void homeSectionHeader(String title, int color) {
        TextView tv = Ui.text(act, title, 11.0f, color, true);
        tv.setPadding(Ui.dp(act, 4), Ui.dp(act, 18), 0, Ui.dp(act, 7));
        homeContent.addView(tv);
    }

    private View thinDivider() {
        View d = new View(act);
        d.setBackgroundColor(Ui.border(act));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 1));
        lp.leftMargin = Ui.dp(act, 14);
        lp.rightMargin = Ui.dp(act, 14);
        d.setLayoutParams(lp);
        return d;
    }

    private LinearLayout entryRow(Icons.Kind icon, int iconTint, int primaryTxt, int mutedTxt,
                                  final BrowserStore.Entry entry) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, Ui.smallRadius(act), act)));
        row.setPadding(Ui.dp(act, 14), Ui.dp(act, 11), Ui.dp(act, 14), Ui.dp(act, 11));
        row.addView(Icons.view(act, icon, 16, iconTint),
                new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(act, 12), 0, Ui.dp(act, 8), 0);
        TextView t = Ui.text(act, entry.title, 13.5f, primaryTxt, false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(t);
        TextView u = Ui.text(act, BrowserStore.normalizeHost(entry.url), 11.5f, mutedTxt, false);
        u.setSingleLine(true);
        u.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(u);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        row.setOnClickListener(v -> engine.loadUrlInActiveTab(entry.url));
        return row;
    }

    // === VZDM Player Video Intercept & Fullscreen Streaming Prompt ===

    private void handleVideoPlaying(BrowserEngine.SniffedMedia media) {
        if (media == null || media.url == null || !media.url.startsWith("http")) return;
        if (BrowserEngine.isSegmentOrJunkMediaUrl(media.url, media.mime)) return;

        if (inWebFullscreen) {
            if ("Otomatis".equals(Settings.playerInterceptMode(act))) {
                long now = System.currentTimeMillis();
                if (!media.url.equals(lastAutoPlayedUrl) || (now - lastAutoPlayedAt) >= 5000L) {
                    lastAutoPlayedUrl = media.url;
                    lastAutoPlayedAt = now;
                    BrowserEngine.BrowserTab cur = engine.activeTab();
                    if (cur != null && cur.isFullscreen) cur.session.exitFullScreen();
                    launchVzdmPlayer(media);
                }
                return;
            }
            if (Settings.playerSuggestOnFullscreen(act) && !fsPromptDismissedForSession) {
                BrowserEngine.SniffedMedia best = bestPlayableVideoForTab(engine.activeTab());
                showFullscreenPrompt(best != null ? best : media);
            }
            return;
        }

        String mode = Settings.playerInterceptMode(act);
        if ("Manual".equals(mode) || "Mati".equals(mode)) return;

        if ("Otomatis".equals(mode)) {
            long now = System.currentTimeMillis();
            if (media.url.equals(lastAutoPlayedUrl) && (now - lastAutoPlayedAt) < 5000L) {
                return;
            }
            lastAutoPlayedUrl = media.url;
            lastAutoPlayedAt = now;
            launchVzdmPlayer(media);
            return;
        }
        showPlayerFloatPill(media);
    }

    private BrowserEngine.SniffedMedia bestPlayableVideoForTab(BrowserEngine.BrowserTab tab) {
        if (tab == null) return null;
        if (tab.sniffedMedia != null && !tab.sniffedMedia.isEmpty()) {
            BrowserEngine.SniffedMedia fallback = null;
            for (BrowserEngine.SniffedMedia m : tab.sniffedMedia) {
                if (m == null || m.url == null || !m.url.startsWith("http")) continue;
                if (BrowserEngine.isSegmentOrJunkMediaUrl(m.url, m.mime)) continue;
                if (m.isVideoLike()) return m;
                if (fallback == null) fallback = m;
            }
            if (fallback != null) return fallback;
        }
        // Instant YouTube fallback even before Innertube resolveAsync finishes!
        if (tab.url != null) {
            String ytId = YoutubeStreamExtractor.extractVideoId(tab.url);
            if (ytId != null) {
                Map<String, String> h = new LinkedHashMap<>();
                h.put("User-Agent", YoutubeStreamExtractor.UA_ANDROID);
                String t = (tab.title != null && !tab.title.isEmpty()) ? tab.title.replace(" - YouTube", "").trim() : "YouTube Video";
                return new BrowserEngine.SniffedMedia(
                        "https://www.youtube.com/watch?v=" + ytId, "", "video/mp4", -1L,
                        "youtube_" + ytId + ".mp4", false, false, true, "HD",
                        h, System.currentTimeMillis(), "https://i.ytimg.com/vi/" + ytId + "/hqdefault.jpg",
                        t, 1280, 720, 0L);
            }
        }
        return null;
    }

    private void triggerFullscreenPlayerPrompt() {
        BrowserEngine.BrowserTab cur = engine.activeTab();
        BrowserEngine.SniffedMedia best = bestPlayableVideoForTab(cur);
        if (best != null) {
            if ("Otomatis".equals(Settings.playerInterceptMode(act))) {
                long now = System.currentTimeMillis();
                if (!best.url.equals(lastAutoPlayedUrl) || (now - lastAutoPlayedAt) >= 5000L) {
                    lastAutoPlayedUrl = best.url;
                    lastAutoPlayedAt = now;
                    if (cur != null && cur.isFullscreen) cur.session.exitFullScreen();
                    launchVzdmPlayer(best);
                    return;
                }
            }
            showFullscreenPrompt(best);
        }
        // Always trigger an on-demand scan in case manifest/YouTube player response just loaded
        engine.requestMediaScan(true);
        main.postDelayed(() -> {
            if (detached || !inWebFullscreen || fsPromptDismissedForSession) return;
            if (fullscreenPromptBar.getVisibility() == View.VISIBLE) return;
            BrowserEngine.SniffedMedia found = bestPlayableVideoForTab(engine.activeTab());
            if (found != null) showFullscreenPrompt(found);
        }, 450L);
        main.postDelayed(() -> {
            if (detached || !inWebFullscreen || fsPromptDismissedForSession) return;
            if (fullscreenPromptBar.getVisibility() == View.VISIBLE) return;
            BrowserEngine.SniffedMedia found = bestPlayableVideoForTab(engine.activeTab());
            if (found != null) showFullscreenPrompt(found);
        }, 1450L);
    }

    private String formatMediaPillSubtitle(BrowserEngine.SniffedMedia media) {
        if (media == null) return "";
        String kind = media.streamKindBadge();
        String q = media.qualityLabel();
        String dur = media.durationLabel();
        StringBuilder sb = new StringBuilder();
        if (!kind.isEmpty()) sb.append(kind);
        if (!q.isEmpty() && !q.equals(kind)) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(q);
        }
        if (!dur.isEmpty()) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(dur);
        }
        if (sb.length() == 0) sb.append(media.fileName);
        return sb.toString();
    }

    private void showFullscreenPrompt(BrowserEngine.SniffedMedia media) {
        if (media == null || !inWebFullscreen || fsPromptDismissedForSession) return;
        this.activeFsMedia = media;
        String sub = formatMediaPillSubtitle(media);
        fsPromptSubTv.setText(sub.isEmpty() ? "Stream HD dengan filter & kontrol penuh" : (sub + " · Filter & kontrol penuh"));

        main.removeCallbacks(hideFsPromptTask);
        fullscreenPromptBar.animate().cancel();
        if (fullscreenPromptBar.getVisibility() != View.VISIBLE) {
            fullscreenPromptBar.setVisibility(View.VISIBLE);
            fullscreenPromptBar.setAlpha(0.0f);
            fullscreenPromptBar.setTranslationY(Ui.dp(act, 18));
            fullscreenPromptBar.animate()
                    .alpha(1.0f)
                    .translationY(0.0f)
                    .setDuration(190L)
                    .setInterpolator(new DecelerateInterpolator(2.0f))
                    .start();
        }
        main.postDelayed(hideFsPromptTask, 5200L);
    }

    private void hideFullscreenPrompt() {
        main.removeCallbacks(hideFsPromptTask);
        if (fullscreenPromptBar == null || fullscreenPromptBar.getVisibility() != View.VISIBLE) return;
        fullscreenPromptBar.animate()
                .alpha(0.0f)
                .translationY(Ui.dp(act, 16))
                .setDuration(150L)
                .withEndAction(() -> {
                    fullscreenPromptBar.setVisibility(View.GONE);
                    activeFsMedia = null;
                })
                .start();
    }

    private void showPlayerFloatPill(BrowserEngine.SniffedMedia media) {
        this.activeFloatMedia = media;
        playerFloatSubTv.setText(formatMediaPillSubtitle(media));

        main.removeCallbacks(hidePlayerFloatTask);
        playerFloatPill.animate().cancel();
        if (playerFloatPill.getVisibility() != View.VISIBLE) {
            playerFloatPill.setVisibility(View.VISIBLE);
            playerFloatPill.setAlpha(0.0f);
            playerFloatPill.setTranslationY(Ui.dp(act, 18));
            playerFloatPill.animate()
                    .alpha(1.0f)
                    .translationY(0.0f)
                    .setDuration(180L)
                    .setInterpolator(new DecelerateInterpolator(2.0f))
                    .start();
        }
        main.postDelayed(hidePlayerFloatTask, 9000L);
        updatePopupBannerPosition();
    }

    private void hidePlayerFloatPill() {
        main.removeCallbacks(hidePlayerFloatTask);
        if (playerFloatPill.getVisibility() != View.VISIBLE) return;
        playerFloatPill.animate()
                .alpha(0.0f)
                .translationY(Ui.dp(act, 14))
                .setDuration(140L)
                .withEndAction(() -> {
                    playerFloatPill.setVisibility(View.GONE);
                    activeFloatMedia = null;
                    updatePopupBannerPosition();
                })
                .start();
    }

    private Map<String, String> buildMediaRequestHeaders(BrowserEngine.SniffedMedia media) {
        Map<String, String> hdrs = new LinkedHashMap<>();
        if (media != null && media.isYoutube) {
            String ua = BrowserEngine.getHeaderIgnoreCase(media.headers, "User-Agent");
            if (ua == null || !YoutubeStreamExtractor.isNativeYoutubeClientUa(ua)) {
                ua = YoutubeStreamExtractor.UA_ANDROID;
            }
            hdrs.put("User-Agent", ua);
            return hdrs;
        }
        if (media != null && media.headers != null) {
            for (Map.Entry<String, String> e : media.headers.entrySet()) {
                BrowserEngine.putHeaderCanonical(hdrs, e.getKey(), e.getValue());
            }
        }
        BrowserEngine.BrowserTab cur = engine.activeTab();
        String pageUrl = (cur != null && cur.url != null && cur.url.startsWith("http")) ? cur.url : null;
        if (pageUrl != null && BrowserEngine.getHeaderIgnoreCase(hdrs, "Referer") == null) {
            hdrs.put("Referer", pageUrl);
        }
        if (BrowserEngine.getHeaderIgnoreCase(hdrs, "User-Agent") == null) {
            hdrs.put("User-Agent", engine.userAgentForTab(cur));
        }
        return hdrs;
    }

    private void launchVzdmPlayer(BrowserEngine.SniffedMedia media) {
        if (media == null || media.url == null || !media.url.startsWith("http")) return;
        engine.pauseWebVideos();
        final Map<String, String> hdrs = buildMediaRequestHeaders(media);
        final BrowserEngine.BrowserTab cur = engine.activeTab();
        final String curPageUrl = (cur != null && cur.url != null) ? cur.url : "";
        final long startPosMs = (cur != null && cur.lastVideoTimeMs > 1500L) ? cur.lastVideoTimeMs : 0L;

        // Gather alternate qualities detected on the current tab for in-player quality switching
        final ArrayList<String> altUrls = new ArrayList<>();
        final ArrayList<String> altAudios = new ArrayList<>();
        final ArrayList<String> altLabels = new ArrayList<>();
        final ArrayList<String> altUas = new ArrayList<>();
        if (cur != null && cur.sniffedMedia != null && !cur.sniffedMedia.isEmpty()) {
            for (BrowserEngine.SniffedMedia cand : cur.sniffedMedia) {
                if (cand == null || cand.url == null || !cand.url.startsWith("http")) continue;
                if (!cand.isVideoLike()) continue;
                if (BrowserEngine.isSegmentOrJunkMediaUrl(cand.url, cand.mime)) continue;
                if (media.isYoutube != cand.isYoutube && !altUrls.isEmpty()) continue;
                if (altUrls.contains(cand.url)) continue;
                String lbl = cand.isYoutube && !cand.qualityHint.isEmpty()
                        ? cand.qualityHint
                        : formatMediaPillSubtitle(cand);
                if (lbl.isEmpty()) lbl = cand.fileName;
                String candUa = BrowserEngine.getHeaderIgnoreCase(cand.headers, "User-Agent");
                altUrls.add(cand.url);
                altAudios.add(cand.audioUrl != null ? cand.audioUrl : "");
                altLabels.add(lbl);
                altUas.add(candUa != null ? candUa : "");
                if (altUrls.size() >= 10) break;
            }
        }
        if (!altUrls.contains(media.url)) {
            String lbl = media.isYoutube && !media.qualityHint.isEmpty()
                    ? media.qualityHint
                    : formatMediaPillSubtitle(media);
            String mUa = BrowserEngine.getHeaderIgnoreCase(media.headers, "User-Agent");
            altUrls.add(0, media.url);
            altAudios.add(0, media.audioUrl != null ? media.audioUrl : "");
            altLabels.add(0, lbl.isEmpty() ? media.fileName : lbl);
            altUas.add(0, mUa != null ? mUa : "");
        }

        if (media.isYoutube) {
            VzdmPlayerActivity.launch(
                    act,
                    media.url,
                    media.audioUrl,
                    media.displayTitle(),
                    hdrs,
                    startPosMs,
                    true,
                    media.isHls,
                    media.isDash,
                    media.mime,
                    curPageUrl,
                    altUrls,
                    altAudios,
                    altLabels,
                    altUas
            );
            return;
        }

        engine.fetchCookiesForUrl(media.url, cookie -> {
            if (cookie != null && !cookie.isEmpty()) {
                String existing = BrowserEngine.getHeaderIgnoreCase(hdrs, "Cookie");
                if (existing == null || existing.length() < cookie.length()) {
                    BrowserEngine.putHeaderCanonical(hdrs, "Cookie", cookie);
                }
            }
            VzdmPlayerActivity.launch(
                    act,
                    media.url,
                    media.audioUrl,
                    media.displayTitle(),
                    hdrs,
                    startPosMs,
                    false,
                    media.isHls,
                    media.isDash,
                    media.mime,
                    curPageUrl,
                    altUrls,
                    altAudios,
                    altLabels,
                    altUas
            );
        });
    }

    // === Floating "Munculan diblokir" Banner (Swipe-to-Dismiss + Zero FAB Overlap) ===

    private void updatePopupBannerPosition() {
        if (popupBanner == null || !(popupBanner.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
        boolean mediaNearBottom = false;
        if (mediaFloatBtn != null && mediaFloatBtn.getVisibility() == View.VISIBLE) {
            int wh = webArea != null ? webArea.getHeight() : 0;
            mediaNearBottom = (wh <= 0) || (mediaFloatBtn.getY() >= wh * 0.62f);
        }
        boolean bottomFabVisible = mediaNearBottom
                || (playerFloatPill != null && playerFloatPill.getVisibility() == View.VISIBLE);
        int targetMargin = Ui.dp(act, bottomFabVisible ? 74 : 14);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) popupBanner.getLayoutParams();
        if (lp.bottomMargin != targetMargin) {
            lp.bottomMargin = targetMargin;
            popupBanner.setLayoutParams(lp);
        }
        if (extAppBanner != null && extAppBanner.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            int extMargin = targetMargin;
            if (popupBanner.getVisibility() == View.VISIBLE) {
                extMargin += Ui.dp(act, 92);
            }
            FrameLayout.LayoutParams elp = (FrameLayout.LayoutParams) extAppBanner.getLayoutParams();
            if (elp.bottomMargin != extMargin) {
                elp.bottomMargin = extMargin;
                extAppBanner.setLayoutParams(elp);
            }
        }
    }

    private final class SwipeDismissLinearLayout extends LinearLayout {
        private final float touchSlop;
        private float startRawX;
        private float startRawY;
        private boolean dragging = false;
        private boolean horizDrag = false;

        SwipeDismissLinearLayout(Context ctx) {
            super(ctx);
            this.touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            int actCode = ev.getActionMasked();
            if (actCode == MotionEvent.ACTION_DOWN) {
                startRawX = ev.getRawX();
                startRawY = ev.getRawY();
                dragging = false;
                horizDrag = false;
                return false;
            }
            if (actCode == MotionEvent.ACTION_MOVE) {
                float dx = ev.getRawX() - startRawX;
                float dy = ev.getRawY() - startRawY;
                if (Math.abs(dx) > touchSlop && Math.abs(dx) >= Math.abs(dy)) {
                    dragging = true;
                    horizDrag = true;
                    main.removeCallbacks(hideBannerTask);
                    return true;
                }
                if (dy > touchSlop * 1.4f && dy > Math.abs(dx) * 1.3f) {
                    dragging = true;
                    horizDrag = false;
                    main.removeCallbacks(hideBannerTask);
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int actCode = ev.getActionMasked();
            float dx = ev.getRawX() - startRawX;
            float dy = ev.getRawY() - startRawY;
            switch (actCode) {
                case MotionEvent.ACTION_DOWN:
                    startRawX = ev.getRawX();
                    startRawY = ev.getRawY();
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging) {
                        if (Math.abs(dx) > touchSlop && Math.abs(dx) >= Math.abs(dy)) {
                            dragging = true;
                            horizDrag = true;
                            main.removeCallbacks(hideBannerTask);
                        } else if (dy > touchSlop * 1.4f && dy > Math.abs(dx) * 1.3f) {
                            dragging = true;
                            horizDrag = false;
                            main.removeCallbacks(hideBannerTask);
                        }
                    }
                    if (dragging) {
                        if (horizDrag) {
                            setTranslationX(dx);
                            float w = Math.max(1f, getWidth());
                            setAlpha(Math.max(0.15f, 1.0f - Math.abs(dx) / (w * 0.85f)));
                        } else {
                            float down = Math.max(0f, dy);
                            setTranslationY(down);
                            setAlpha(Math.max(0.15f, 1.0f - down / Math.max(1f, Ui.dp(act, 110))));
                        }
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (dragging) {
                        float w = Math.max(1f, getWidth());
                        boolean dismissX = horizDrag && Math.abs(dx) > w * 0.28f;
                        boolean dismissY = !horizDrag && dy > Ui.dp(act, 42);
                        if (dismissX || dismissY) {
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                            float endX = dismissX ? (dx >= 0 ? w * 1.05f : -w * 1.05f) : getTranslationX();
                            float endY = dismissY ? Ui.dp(act, 90) : getTranslationY();
                            animate()
                                    .translationX(endX)
                                    .translationY(endY)
                                    .alpha(0.0f)
                                    .setDuration(150L)
                                    .withEndAction(() -> {
                                        setVisibility(View.GONE);
                                        setTranslationX(0f);
                                        setTranslationY(0f);
                                        setAlpha(1.0f);
                                        activeBannerPopup = null;
                                    })
                                    .start();
                        } else {
                            animate()
                                    .translationX(0f)
                                    .translationY(0f)
                                    .alpha(1.0f)
                                    .setDuration(150L)
                                    .start();
                            main.postDelayed(hideBannerTask, 5000L);
                        }
                        dragging = false;
                        return true;
                    }
                    return super.onTouchEvent(ev);
            }
            return super.onTouchEvent(ev);
        }
    }

    private void showPopupBanner(BrowserEngine.BlockedPopup popup) {
        this.activeBannerPopup = popup;
        this.bannerDomainTv.setText(popup.host);
        main.removeCallbacks(hideBannerTask);
        updatePopupBannerPosition();

        popupBanner.animate().cancel();
        popupBanner.setTranslationX(0.0f);
        if (popupBanner.getVisibility() != View.VISIBLE) {
            popupBanner.setVisibility(View.VISIBLE);
            popupBanner.setAlpha(0.0f);
            popupBanner.setTranslationY(Ui.dp(act, 22));
            popupBanner.animate()
                    .alpha(1.0f)
                    .translationY(0.0f)
                    .setDuration(190L)
                    .setInterpolator(new DecelerateInterpolator(2.0f))
                    .start();
        } else {
            popupBanner.setAlpha(1.0f);
            popupBanner.setTranslationY(0.0f);
        }
        main.postDelayed(hideBannerTask, 6500L);
    }

    private void hidePopupBanner() {
        main.removeCallbacks(hideBannerTask);
        if (popupBanner.getVisibility() != View.VISIBLE) return;
        popupBanner.animate()
                .alpha(0.0f)
                .translationY(Ui.dp(act, 16))
                .setDuration(150L)
                .withEndAction(() -> {
                    popupBanner.setVisibility(View.GONE);
                    popupBanner.setTranslationX(0.0f);
                    popupBanner.setTranslationY(0.0f);
                    activeBannerPopup = null;
                })
                .start();
    }

    private void showBlockedPopupActionSheet(final BrowserEngine.BlockedPopup popup) {
        LinearLayout sheet = AppDialog.sheet(act, "Munculan diblokir", popup.url);
        final Dialog[] dlgRef = new Dialog[1];

        addSheetAction(sheet, Icons.Kind.OPEN_TAB, "Buka di tab baru", popup.host, () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            hidePopupBanner();
            engine.allowUrlTemporarily(popup.url);
            BrowserEngine.BrowserTab cur = engine.activeTab();
            engine.createTab(popup.url, cur != null && cur.isPrivate, true);
        });

        addSheetAction(sheet, Icons.Kind.OPEN, "Buka di tab ini", "Ganti halaman saat ini", () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            hidePopupBanner();
            engine.loadUrlInActiveTab(popup.url);
        });

        addSheetAction(sheet, Icons.Kind.DOWNLOAD, "Unduh dengan VZDM+", "Kirim URL langsung ke downloader", () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            hidePopupBanner();
            BrowserEngine.BrowserTab cur = engine.activeTab();
            final Map<String, String> hdrs = new LinkedHashMap<>();
            if (popup.sourceUrl != null && popup.sourceUrl.startsWith("http")) {
                hdrs.put("Referer", popup.sourceUrl);
            }
            hdrs.put("User-Agent", engine.userAgentForTab(cur));
            engine.fetchCookiesForUrl(popup.url, popup.sourceUrl, cur != null && cur.isPrivate, ck -> {
                if (ck != null && !ck.isEmpty()) hdrs.put("Cookie", ck);
                if (callbacks != null) callbacks.onRequestDownload(popup.url, null, hdrs);
            });
        });

        addSheetAction(sheet, Icons.Kind.COPY, "Salin tautan", null, () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            copyText(popup.url);
        });

        final String allowHost = !popup.sourceUrl.isEmpty()
                ? BrowserStore.normalizeHost(popup.sourceUrl)
                : popup.host;
        if (!allowHost.isEmpty()) {
            addSheetAction(sheet, Icons.Kind.SHIELD, "Izinkan munculan dari " + allowHost,
                    "Tambahkan ke daftar putih", () -> {
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        hidePopupBanner();
                        BrowserStore.get(act).allowPopupHost(allowHost);
                        engine.pushHelperConfig();
                        toast("Diizinkan untuk " + allowHost);
                    });
        }

        addSheetAction(sheet, Icons.Kind.BLOCK, "Riwayat munculan diblokir",
                engine.globalBlockedLog().size() + " tercatat", () -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    showBlockedLogSheet();
                });

        Button close = AppDialog.secondaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    // === 1-Tap uBlock Origin Quick Toggle Card (used in Shield Sheet & Browser Menu) ===

    private LinearLayout buildUblockQuickToggleCard(final Dialog[] dlgRef) {
        boolean on = Settings.browserUblockEnabled(act);
        BrowserEngine.BrowserTab cur = engine.activeTab();
        int smallR = Ui.smallRadius(act);

        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.ripple(act, Ui.outlined(
                on ? Ui.accentSoft(act) : Ui.cardAlt(act),
                on ? Ui.accent(act) : Ui.border(act),
                1, smallR, act)));
        card.setPadding(Ui.dp(act, 13), Ui.dp(act, 11), Ui.dp(act, 10), Ui.dp(act, 11));

        card.addView(Icons.view(act, Icons.Kind.SHIELD, 20, on ? Ui.accent(act) : Ui.muted(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20)));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(act, 11), 0, Ui.dp(act, 8), 0);
        col.addView(Ui.text(act, "uBlock Origin", 14.0f, Ui.text(act), true));
        String sub = on
                ? ("Aktif" + (cur != null && !cur.ublockBadge.isEmpty() ? " · " + cur.ublockBadge + " diblokir" : "") + " · Ketuk untuk matikan")
                : "Nonaktif · Ketuk untuk aktifkan";
        TextView subTv = Ui.text(act, sub, 11.5f, on ? Ui.accent(act) : Ui.muted(act), false);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(subTv);
        card.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        // Visual switch pill
        TextView pill = Ui.text(act, on ? "ON" : "OFF", 11.0f, on ? Ui.onAccent(act) : Ui.muted(act), true);
        pill.setSingleLine(true);
        pill.setIncludeFontPadding(false);
        pill.setBackground(Ui.rounded(on ? Ui.accent(act) : Ui.border(act), 14, act));
        pill.setPadding(Ui.dp(act, 10), Ui.dp(act, 5), Ui.dp(act, 10), Ui.dp(act, 5));
        card.addView(pill, Ui.wrapParams());

        // Dashboard shortcut icon button right beside toggle
        LinearLayout dashBtn = Ui.iconButton(act, Icons.Kind.SETTINGS, 15, Ui.text(act),
                Ui.withAlpha(Ui.card(act), 180), 8);
        dashBtn.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            openUblockDashboard();
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32));
        dlp.leftMargin = Ui.dp(act, 6);
        card.addView(dashBtn, dlp);

        card.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            engine.toggleUblockAndReload(this::toast);
        });
        return card;
    }

    // === Bottom Sheets: Shield, Media Sniffer (with Thumbnail & VZDM Player), Tabs, Browser Menu ===

    private void showShieldSheet() {
        BrowserEngine.BrowserTab cur = engine.activeTab();
        String host = (cur != null && !cur.isHomePage()) ? BrowserStore.normalizeHost(cur.url) : "VZDM+ Browser";
        String sub = (cur != null && cur.isSecure) ? "Koneksi aman (HTTPS)" : "Proteksi Firefox GeckoView";
        LinearLayout sheet = AppDialog.sheet(act, host, sub);
        final Dialog[] dlgRef = new Dialog[1];

        // iOS Control Center 2-column Bento Quick Toggles (uBlock + Popup Protection)
        boolean ubOn = Settings.browserUblockEnabled(act);
        boolean popOn = Settings.browserBlockPopups(act);
        boolean isWl = (cur != null && !cur.isHomePage() && !host.isEmpty())
                && BrowserStore.get(act).isPopupWhitelisted(host);
        boolean popActiveForSite = popOn && !isWl;

        LinearLayout bento = new LinearLayout(act);
        bento.setOrientation(LinearLayout.HORIZONTAL);
        bento.addView(buildControlCenterBentoTile(
                Icons.Kind.SHIELD,
                "uBlock Origin",
                ubOn ? (engine.isUblockReady() ? "Aktif" : "Memuat...") : "Nonaktif",
                ubOn,
                () -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    engine.toggleUblockAndReload(this::toast);
                },
                () -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    openUblockDashboard();
                }),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        LinearLayout popTile = buildControlCenterBentoTile(
                Icons.Kind.BLOCK,
                "Blokir Popup",
                popActiveForSite
                        ? ((cur != null ? cur.blockedPopups.size() : 0) + " diblokir")
                        : (isWl ? "Diizinkan di situs" : "Nonaktif"),
                popActiveForSite,
                () -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    if (cur != null && !cur.isHomePage() && !host.isEmpty()) {
                        if (isWl) {
                            BrowserStore.get(act).removePopupHost(host);
                            toast("Blokir munculan aktif untuk " + host);
                        } else {
                            BrowserStore.get(act).allowPopupHost(host);
                            toast("Munculan diizinkan untuk " + host);
                        }
                        engine.pushHelperConfig();
                    } else {
                        Settings.setBrowserBlockPopups(act, !popOn);
                        engine.pushHelperConfig();
                        toast(!popOn ? "Blokir munculan aktif" : "Blokir munculan nonaktif");
                    }
                },
                () -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    showBlockedLogSheet();
                });
        LinearLayout.LayoutParams ptlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        ptlp.leftMargin = Ui.dp(act, 8);
        bento.addView(popTile, ptlp);
        sheet.addView(bento, topMarginLp(12));

        String dohMode = Settings.browserDohMode(act);
        String dohSub = "Mati".equals(dohMode)
                ? "Nonaktif (DNS sistem)"
                : (Settings.browserDohProvider(act) + " · " + dohMode);
        addSheetAction(sheet, Icons.Kind.DNS, "DNS over HTTPS", dohSub, () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            if (callbacks != null) callbacks.onOpenBrowserSettings();
        });

        addSheetAction(sheet, Icons.Kind.BLOCK, "Log munculan diblokir",
                (cur != null ? cur.blockedPopups.size() : 0) + " di tab ini · " + engine.globalBlockedLog().size() + " total",
                () -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    showBlockedLogSheet();
                });

        addSheetAction(sheet, Icons.Kind.SETTINGS, "Setelan Browser & Privasi", "Privasi, pemblokir, dan DNS", () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            if (callbacks != null) callbacks.onOpenBrowserSettings();
        });

        Button close = AppDialog.secondaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private void showMediaSnifferSheet() {
        showMediaSnifferSheet(false);
    }

    /**
     * Unified 2-Tab Media & HD Image Sniffer Sheet:
     * - Tab 1: Video & Audio streams with Thumbnail/Poster, quality, duration, VZDM Player & Download.
     * - Tab 2: HD / Original Images (ORI/4K/FHD/HD) with live 2-column visual previews, filter & batch download.
     */
    private void showMediaSnifferSheet(final boolean startOnImages) {
        engine.requestMediaScan(true);
        final BrowserEngine.BrowserTab cur = engine.activeTab();
        final boolean autoStartImages = startOnImages
                || (cur != null && cur.sniffedMedia.isEmpty() && !cur.sniffedImages.isEmpty());
        final boolean[] onImages = {autoStartImages};
        final boolean[] userSwitchedTab = {startOnImages};
        final boolean[] hdOnly = {false};
        final boolean[] autoPreview = {Settings.shouldAutoLoadMediaPreview(act)};
        final int[] imgPageLimit = {8};
        final Dialog[] dlgRef = new Dialog[1];

        LinearLayout sheet = AppDialog.sheet(act, "Deteksi Media & Gambar HD",
                "Video, audio, dan gambar HD asli di halaman ini");

        // Compact Floating Button Visibility Control Strip (always reachable even when FAB is disabled!)
        final LinearLayout floatCtrlRow = new LinearLayout(act);
        floatCtrlRow.setOrientation(LinearLayout.HORIZONTAL);
        floatCtrlRow.setGravity(Gravity.CENTER_VERTICAL);
        floatCtrlRow.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, Ui.smallRadius(act), act));
        floatCtrlRow.setPadding(Ui.dp(act, 11), Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 8));
        final TextView floatStatusTv = Ui.text(act, "", 12.0f, Ui.text(act), false);
        floatStatusTv.setSingleLine(true);
        floatStatusTv.setEllipsize(TextUtils.TruncateAt.END);
        floatCtrlRow.addView(floatStatusTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        final TextView floatActionPill = Ui.text(act, "", 11.0f, Ui.accent(act), true);
        floatActionPill.setSingleLine(true);
        floatActionPill.setIncludeFontPadding(false);
        floatActionPill.setPadding(Ui.dp(act, 10), Ui.dp(act, 5), Ui.dp(act, 10), Ui.dp(act, 5));
        floatCtrlRow.addView(floatActionPill, Ui.wrapParams());

        final Runnable paintFloatCtrl = () -> {
            boolean enabled = Settings.browserMediaFloatButton(act);
            boolean hiddenTab = cur != null && cur.mediaFloatHidden;
            if (!enabled) {
                floatStatusTv.setText("Tombol mengambang: Nonaktif");
                floatStatusTv.setTextColor(Ui.muted(act));
                floatActionPill.setText("Aktifkan");
                floatActionPill.setTextColor(Ui.onAccent(act));
                floatActionPill.setBackground(Ui.ripple(act, Ui.rounded(Ui.accent(act), 12, act)));
            } else if (hiddenTab) {
                floatStatusTv.setText("Tombol mengambang: Disembunyikan");
                floatStatusTv.setTextColor(Ui.muted(act));
                floatActionPill.setText("Tampilkan");
                floatActionPill.setTextColor(Ui.onAccent(act));
                floatActionPill.setBackground(Ui.ripple(act, Ui.rounded(Ui.accent(act), 12, act)));
            } else {
                floatStatusTv.setText("Tombol mengambang: Aktif (bisa digeser)");
                floatStatusTv.setTextColor(Ui.text(act));
                floatActionPill.setText("Matikan");
                floatActionPill.setTextColor(Ui.accent(act));
                floatActionPill.setBackground(Ui.ripple(act, Ui.rounded(Ui.accentSoft(act), 12, act)));
            }
        };
        paintFloatCtrl.run();
        floatActionPill.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            boolean enabled = Settings.browserMediaFloatButton(act);
            boolean hiddenTab = cur != null && cur.mediaFloatHidden;
            if (!enabled) {
                Settings.setBrowserMediaFloatButton(act, true);
                if (cur != null) cur.mediaFloatHidden = false;
                toast("Tombol mengambang diaktifkan");
            } else if (hiddenTab) {
                cur.mediaFloatHidden = false;
                toast("Tombol mengambang ditampilkan kembali");
            } else {
                Settings.setBrowserMediaFloatButton(act, false);
                toast("Tombol mengambang dimatikan · Deteksi tetap aktif di Menu");
            }
            paintFloatCtrl.run();
            syncUi();
        });
        sheet.addView(floatCtrlRow, topMarginLp(10));

        // Top 2-Tab Segmented Switcher: [ Video (N) | Gambar HD (M) ]
        LinearLayout tabBar = new LinearLayout(act);
        tabBar.setOrientation(LinearLayout.HORIZONTAL);
        tabBar.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, Ui.smallRadius(act), act));
        tabBar.setPadding(Ui.dp(act, 3), Ui.dp(act, 3), Ui.dp(act, 3), Ui.dp(act, 3));

        final TextView vidTabTv = Ui.text(act, "Video & Audio", 12.5f, Ui.text(act), true);
        vidTabTv.setGravity(Gravity.CENTER);
        vidTabTv.setSingleLine(true);
        vidTabTv.setIncludeFontPadding(false);
        vidTabTv.setPadding(Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 8));
        tabBar.addView(vidTabTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        final TextView imgTabTv = Ui.text(act, "Gambar HD", 12.5f, Ui.text(act), true);
        imgTabTv.setGravity(Gravity.CENTER);
        imgTabTv.setSingleLine(true);
        imgTabTv.setIncludeFontPadding(false);
        imgTabTv.setPadding(Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 8));
        LinearLayout.LayoutParams itLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        itLp.leftMargin = Ui.dp(act, 3);
        tabBar.addView(imgTabTv, itLp);

        sheet.addView(tabBar, topMarginLp(8));

        final LinearLayout bodyBox = new LinearLayout(act);
        bodyBox.setOrientation(LinearLayout.VERTICAL);
        bodyBox.setPadding(0, Ui.dp(act, 10), 0, 0);
        sheet.addView(bodyBox);

        final int smallR = Ui.smallRadius(act);
        final int segR = Math.max(6, smallR - 2);

        final Runnable[] renderBody = new Runnable[1];
        renderBody[0] = () -> {
            bodyBox.removeAllViews();
            List<BrowserEngine.SniffedMedia> videos = cur != null ? cur.sniffedMedia : java.util.Collections.emptyList();
            List<BrowserEngine.SniffedImage> allImgs = cur != null ? cur.sniffedImages : java.util.Collections.emptyList();

            if (!userSwitchedTab[0] && videos.isEmpty() && !allImgs.isEmpty()) {
                onImages[0] = true;
            }

            vidTabTv.setText("Video (" + videos.size() + ")");
            imgTabTv.setText("Gambar HD (" + allImgs.size() + ")");
            boolean imgMode = onImages[0];
            vidTabTv.setBackground(!imgMode ? Ui.rounded(Ui.accent(act), segR, act) : null);
            vidTabTv.setTextColor(!imgMode ? Ui.onAccent(act) : Ui.muted(act));
            imgTabTv.setBackground(imgMode ? Ui.rounded(Ui.accent(act), segR, act) : null);
            imgTabTv.setTextColor(imgMode ? Ui.onAccent(act) : Ui.muted(act));

            if (!imgMode) {
                renderSniffedVideosList(bodyBox, videos, autoPreview[0], dlgRef);
            } else {
                renderSniffedImagesGrid(bodyBox, allImgs, hdOnly, autoPreview, imgPageLimit, dlgRef, renderBody[0]);
            }
        };

        vidTabTv.setOnClickListener(v -> {
            userSwitchedTab[0] = true;
            onImages[0] = false;
            renderBody[0].run();
        });
        imgTabTv.setOnClickListener(v -> {
            userSwitchedTab[0] = true;
            onImages[0] = true;
            engine.requestMediaScan(true);
            renderBody[0].run();
        });

        renderBody[0].run();

        Button close = AppDialog.secondaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        activeMediaSheetRefresh = () -> {
            if (!detached && dlgRef[0] != null && dlgRef[0].isShowing()) {
                renderBody[0].run();
            }
        };
        dlgRef[0].setOnDismissListener(d -> activeMediaSheetRefresh = null);
        close.setOnClickListener(v -> dlgRef[0].dismiss());

        // Secondary refresh after on-demand DOM scan completes
        main.postDelayed(() -> {
            if (!detached && dlgRef[0] != null && dlgRef[0].isShowing()) {
                renderBody[0].run();
            }
        }, 550L);
    }

    private void renderSniffedVideosList(LinearLayout box, List<BrowserEngine.SniffedMedia> list,
                                         boolean allowPreview, final Dialog[] dlgRef) {
        if (list == null || list.isEmpty()) {
            TextView empty = Ui.text(act, "Belum ada video/audio terdeteksi. Putar video di halaman untuk mendeteksi stream.",
                    13.0f, Ui.muted(act), false);
            empty.setPadding(0, Ui.dp(act, 8), 0, Ui.dp(act, 6));
            box.addView(empty);
            return;
        }
        int smallR = Ui.smallRadius(act);
        for (final BrowserEngine.SniffedMedia m : list) {
            LinearLayout card = new LinearLayout(act);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act));
            card.setPadding(Ui.dp(act, 10), Ui.dp(act, 10), Ui.dp(act, 10), Ui.dp(act, 10));

            LinearLayout topRow = new LinearLayout(act);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            FrameLayout thumbFrame = new FrameLayout(act);
            thumbFrame.setBackground(Ui.rounded(Ui.card(act), 8, act));
            thumbFrame.setClipToOutline(true);

            FileIcons.Badge badge = new FileIcons.Badge(act, 36);
            badge.bind(act, m.fileName, m.mime, m.isHls || m.isDash);
            FrameLayout.LayoutParams fblp = new FrameLayout.LayoutParams(Ui.dp(act, 36), Ui.dp(act, 36));
            fblp.gravity = Gravity.CENTER;
            thumbFrame.addView(badge.root, fblp);

            ImageView thumbImg = new ImageView(act);
            thumbImg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumbImg.setVisibility(View.GONE);
            thumbFrame.addView(thumbImg, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            String qBadge = m.qualityLabel();
            String kindBadge = m.streamKindBadge();
            if (qBadge.isEmpty()) qBadge = kindBadge;
            if (!qBadge.isEmpty()) {
                TextView qTv = Ui.text(act, qBadge, 9.0f, Color.WHITE, true);
                qTv.setSingleLine(true);
                qTv.setIncludeFontPadding(false);
                qTv.setBackground(Ui.rounded(Color.argb(195, 0, 0, 0), 4, act));
                qTv.setPadding(Ui.dp(act, 4), Ui.dp(act, 1), Ui.dp(act, 4), Ui.dp(act, 1));
                FrameLayout.LayoutParams qlp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                qlp.gravity = Gravity.TOP | Gravity.START;
                qlp.setMargins(Ui.dp(act, 4), Ui.dp(act, 4), 0, 0);
                thumbFrame.addView(qTv, qlp);
            }

            String dur = m.durationLabel();
            if (!dur.isEmpty()) {
                TextView dTv = Ui.text(act, dur, 9.0f, Color.WHITE, true);
                dTv.setSingleLine(true);
                dTv.setIncludeFontPadding(false);
                dTv.setBackground(Ui.rounded(Color.argb(200, 0, 0, 0), 4, act));
                dTv.setPadding(Ui.dp(act, 4), Ui.dp(act, 1), Ui.dp(act, 4), Ui.dp(act, 1));
                FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                dlp.gravity = Gravity.BOTTOM | Gravity.END;
                dlp.setMargins(0, 0, Ui.dp(act, 4), Ui.dp(act, 4));
                thumbFrame.addView(dTv, dlp);
            }

            if (allowPreview || (m.posterUrl != null && !m.posterUrl.isEmpty())) {
                FaviconCache.loadMediaThumbnail(act, m.url, m.posterUrl, m.isHls || m.isDash, m.isVideoLike(), allowPreview, m.headers, bmp -> {
                    if (bmp != null && !detached) {
                        thumbImg.setImageBitmap(bmp);
                        thumbImg.setVisibility(View.VISIBLE);
                        badge.root.setVisibility(View.GONE);
                    }
                });
            }

            LinearLayout.LayoutParams tfLp = new LinearLayout.LayoutParams(Ui.dp(act, 88), Ui.dp(act, 54));
            tfLp.rightMargin = Ui.dp(act, 10);
            topRow.addView(thumbFrame, tfLp);

            LinearLayout col = new LinearLayout(act);
            col.setOrientation(LinearLayout.VERTICAL);

            TextView titleTv = Ui.text(act, m.displayTitle(), 13.0f, Ui.text(act), true);
            titleTv.setMaxLines(1);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(titleTv);

            if (!m.fileName.equals(m.displayTitle())) {
                TextView fnTv = Ui.text(act, m.fileName, 11.5f, Ui.muted(act), false);
                fnTv.setMaxLines(1);
                fnTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                col.addView(fnTv);
            }

            StringBuilder details = new StringBuilder();
            if (m.isYoutube) {
                details.append((m.audioUrl != null && !m.audioUrl.isEmpty())
                        ? "YouTube HD (Video+Audio)"
                        : "YouTube Stream");
            } else if (m.isHls) {
                details.append("HLS Stream");
            } else if (m.isDash) {
                details.append("DASH Stream");
            } else {
                details.append(m.size > 0 ? Fmt.bytes(m.size) : "Stream");
            }
            if (m.width > 0 && m.height > 0) {
                details.append(" · ").append(m.width).append("x").append(m.height);
            } else if (!qBadge.isEmpty() && !qBadge.equals(kindBadge)) {
                details.append(" · ").append(qBadge);
            }
            if (!m.isHls && !m.isDash && m.mime != null && !m.mime.isEmpty()) {
                String shortMime = m.mime.contains("/") ? m.mime.substring(m.mime.indexOf('/') + 1).toUpperCase(Locale.US) : m.mime;
                if (shortMime.length() <= 10) {
                    details.append(" · ").append(shortMime);
                }
            }
            TextView detailTv = Ui.text(act, details.toString(), 11.0f, Ui.accent(act), false);
            detailTv.setSingleLine(true);
            detailTv.setEllipsize(TextUtils.TruncateAt.END);
            detailTv.setPadding(0, Ui.dp(act, 2), 0, 0);
            col.addView(detailTv);

            TextView hostTv = Ui.text(act, BrowserStore.normalizeHost(m.url), 10.5f, Ui.muted(act), false);
            hostTv.setSingleLine(true);
            hostTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(hostTv);

            topRow.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            card.addView(topRow);

            LinearLayout actRow = new LinearLayout(act);
            actRow.setOrientation(LinearLayout.HORIZONTAL);
            actRow.setGravity(Gravity.CENTER_VERTICAL);
            actRow.setPadding(0, Ui.dp(act, 9), 0, 0);

            boolean ytDualTrack = m.isYoutube && m.audioUrl != null && !m.audioUrl.isEmpty();
            boolean ytWatchPlaceholder = m.isYoutube && YoutubeStreamExtractor.extractVideoId(m.url) != null;
            boolean hideDirectDownload = ytDualTrack || ytWatchPlaceholder;

            if (m.isVideoLike() || m.isAudioLike()) {
                LinearLayout playBtn = Ui.iconTextButton(act, Icons.Kind.PLAY,
                        m.isYoutube ? "Putar di VZDM" : "Putar", m.isYoutube);
                playBtn.setOnClickListener(v -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    launchVzdmPlayer(m);
                });
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                if (!hideDirectDownload) plp.rightMargin = Ui.dp(act, 7);
                actRow.addView(playBtn, plp);
            }

            if (!hideDirectDownload) {
                LinearLayout dlBtn = Ui.iconTextButton(act, Icons.Kind.DOWNLOAD, "Unduh", !m.isYoutube);
                dlBtn.setOnClickListener(v -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    final Map<String, String> hdrs = buildMediaRequestHeaders(m);
                    if (m.isYoutube) {
                        if (callbacks != null) {
                            callbacks.onRequestDownload(m.url, m.fileName, hdrs);
                        }
                        return;
                    }
                    engine.fetchCookiesForUrl(m.url, cookie -> {
                        if (cookie != null && !cookie.isEmpty()) {
                            String existing = BrowserEngine.getHeaderIgnoreCase(hdrs, "Cookie");
                            if (existing == null || existing.length() < cookie.length()) {
                                BrowserEngine.putHeaderCanonical(hdrs, "Cookie", cookie);
                            }
                        }
                        if (callbacks != null) {
                            callbacks.onRequestDownload(m.url, m.fileName, hdrs);
                        }
                    });
                });
                actRow.addView(dlBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            }

            LinearLayout copyBtn = Ui.iconButton(act, Icons.Kind.COPY, 15, Ui.muted(act), Ui.card(act), 8);
            copyBtn.setOnClickListener(v -> copyText(m.url));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(Ui.dp(act, 36), Ui.dp(act, 36));
            clp.leftMargin = Ui.dp(act, 7);
            actRow.addView(copyBtn, clp);

            card.addView(actRow);

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Ui.dp(act, 9);
            box.addView(card, rlp);
        }
    }

    private void renderSniffedImagesGrid(LinearLayout box, List<BrowserEngine.SniffedImage> allImgs,
                                         final boolean[] hdOnly, final boolean[] autoPreview,
                                         final int[] imgPageLimit, final Dialog[] dlgRef, final Runnable repaint) {
        int smallR = Ui.smallRadius(act);

        // Filter & Action Toolbar: [ Semua ] [ HD / Ori ]   [ Pratinjau ] [ Pindai ]
        LinearLayout ctrlRow = new LinearLayout(act);
        ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
        ctrlRow.setGravity(Gravity.CENTER_VERTICAL);
        ctrlRow.setPadding(0, 0, 0, Ui.dp(act, 8));

        TextView allChip = Ui.text(act, "Semua", 11.5f, !hdOnly[0] ? Ui.onAccent(act) : Ui.text(act), !hdOnly[0]);
        allChip.setSingleLine(true);
        allChip.setIncludeFontPadding(false);
        allChip.setBackground(Ui.ripple(act, Ui.rounded(!hdOnly[0] ? Ui.accent(act) : Ui.cardAlt(act), 14, act)));
        allChip.setPadding(Ui.dp(act, 11), Ui.dp(act, 6), Ui.dp(act, 11), Ui.dp(act, 6));
        allChip.setOnClickListener(v -> {
            hdOnly[0] = false;
            imgPageLimit[0] = 8;
            repaint.run();
        });
        ctrlRow.addView(allChip, Ui.wrapParams());

        TextView hdChip = Ui.text(act, "HD / Ori", 11.5f, hdOnly[0] ? Ui.onAccent(act) : Ui.text(act), hdOnly[0]);
        hdChip.setSingleLine(true);
        hdChip.setIncludeFontPadding(false);
        hdChip.setBackground(Ui.ripple(act, Ui.rounded(hdOnly[0] ? Ui.accent(act) : Ui.cardAlt(act), 14, act)));
        hdChip.setPadding(Ui.dp(act, 11), Ui.dp(act, 6), Ui.dp(act, 11), Ui.dp(act, 6));
        hdChip.setOnClickListener(v -> {
            hdOnly[0] = true;
            imgPageLimit[0] = 8;
            repaint.run();
        });
        LinearLayout.LayoutParams hdLp = Ui.wrapParams();
        hdLp.leftMargin = Ui.dp(act, 6);
        ctrlRow.addView(hdChip, hdLp);

        ctrlRow.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1.0f));

        // 1-Tap Quota-Saver Preview toggle right inside the sheet
        TextView prevChip = Ui.text(act, autoPreview[0] ? "Pratinjau ON" : "Hemat kuota",
                11.0f, autoPreview[0] ? Ui.accent(act) : Ui.muted(act), true);
        prevChip.setSingleLine(true);
        prevChip.setIncludeFontPadding(false);
        prevChip.setBackground(Ui.ripple(act, Ui.outlined(
                autoPreview[0] ? Ui.accentSoft(act) : Ui.cardAlt(act),
                autoPreview[0] ? Ui.accent(act) : Ui.border(act), 1, 12, act)));
        prevChip.setPadding(Ui.dp(act, 9), Ui.dp(act, 5), Ui.dp(act, 9), Ui.dp(act, 5));
        prevChip.setOnClickListener(v -> {
            autoPreview[0] = !autoPreview[0];
            repaint.run();
        });
        ctrlRow.addView(prevChip, Ui.wrapParams());

        LinearLayout scanBtn = Ui.iconButton(act, Icons.Kind.RETRY, 15, Ui.text(act), Ui.cardAlt(act), 10);
        scanBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            engine.requestMediaScan(true);
            toast("Memindai media & gambar HD...");
            main.postDelayed(() -> {
                if (!detached && dlgRef[0] != null && dlgRef[0].isShowing()) repaint.run();
            }, 600L);
        });
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32));
        scLp.leftMargin = Ui.dp(act, 6);
        ctrlRow.addView(scanBtn, scLp);
        box.addView(ctrlRow);

        List<BrowserEngine.SniffedImage> filtered = new java.util.ArrayList<>();
        if (allImgs != null) {
            for (BrowserEngine.SniffedImage img : allImgs) {
                if (!hdOnly[0] || img.isHdOrOri()) {
                    filtered.add(img);
                }
            }
        }

        if (filtered.isEmpty()) {
            TextView empty = Ui.text(act,
                    hdOnly[0] ? "Belum ada gambar beresolusi HD/Ori. Coba pilih 'Semua' atau gulir halaman lalu pindai ulang."
                            : "Belum ada gambar terdeteksi. Gulir halaman agar gambar dimuat, lalu ketuk pindai ulang.",
                    13.0f, Ui.muted(act), false);
            empty.setPadding(0, Ui.dp(act, 8), 0, Ui.dp(act, 6));
            box.addView(empty);
            return;
        }

        if (filtered.size() > 1) {
            LinearLayout batchBtn = Ui.iconTextButton(act, Icons.Kind.DOWNLOAD,
                    "Unduh gambar HD sekaligus (" + Math.min(20, filtered.size()) + ")", false);
            batchBtn.setOnClickListener(v -> showBatchImageConfirmSheet(filtered, dlgRef));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.bottomMargin = Ui.dp(act, 10);
            box.addView(batchBtn, blp);
        }

        // Paginated 2-Column Visual Gallery Grid (8 items per page to save data!)
        int maxItems = Math.min(imgPageLimit[0], filtered.size());
        for (int i = 0; i < maxItems; i += 2) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < 2; c++) {
                int idx = i + c;
                if (idx < maxItems) {
                    final BrowserEngine.SniffedImage img = filtered.get(idx);
                    LinearLayout card = buildSniffedImageCard(img, smallR, autoPreview[0], dlgRef);
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                    if (c > 0) clp.leftMargin = Ui.dp(act, 8);
                    row.addView(card, clp);
                } else {
                    LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, 1, 1.0f);
                    slp.leftMargin = Ui.dp(act, 8);
                    row.addView(new View(act), slp);
                }
            }
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Ui.dp(act, 8);
            box.addView(row, rlp);
        }

        int remaining = filtered.size() - maxItems;
        if (remaining > 0) {
            int nextBatch = Math.min(8, remaining);
            LinearLayout moreBtn = Ui.iconTextButton(act, Icons.Kind.CHEVRON_DOWN,
                    "Muat " + nextBatch + " gambar lagi (sisa " + remaining + ")", false);
            moreBtn.setOnClickListener(v -> {
                imgPageLimit[0] += 8;
                repaint.run();
            });
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.topMargin = Ui.dp(act, 4);
            mlp.bottomMargin = Ui.dp(act, 4);
            box.addView(moreBtn, mlp);
        }
    }

    private void showBatchImageConfirmSheet(final List<BrowserEngine.SniffedImage> filtered, final Dialog[] parentDlgRef) {
        final int totalAvail = filtered.size();
        final int[] chosenCount = {Math.min(10, totalAvail)};
        String subFolder = Settings.subfolder(act);
        String dest = "Download" + (subFolder.isEmpty() ? "" : ("/" + subFolder));

        LinearLayout sheet = AppDialog.sheet(act, "Konfirmasi unduhan massal",
                totalAvail + " gambar HD tersedia · Simpan ke " + dest);
        final Dialog[] dlgRef = new Dialog[1];

        TextView countLabel = Ui.text(act, "PILIH JUMLAH GAMBAR", 11.0f, Ui.muted(act), true);
        countLabel.setPadding(0, Ui.dp(act, 12), 0, Ui.dp(act, 7));
        sheet.addView(countLabel);

        final LinearLayout chipRow = new LinearLayout(act);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        sheet.addView(chipRow);

        Button cancelBtn = AppDialog.secondaryButton(act, "Batal");
        final Button startBtn = AppDialog.primaryButton(act, "Unduh (" + chosenCount[0] + ")");

        final int[] presets = {5, 10, 20, totalAvail};
        final java.util.List<Integer> options = new java.util.ArrayList<>();
        for (int p : presets) {
            if (p <= totalAvail && !options.contains(p)) options.add(p);
        }
        if (options.isEmpty()) options.add(totalAvail);

        final Runnable[] paintChips = new Runnable[1];
        paintChips[0] = () -> {
            chipRow.removeAllViews();
            int sr = Ui.smallRadius(act);
            for (int i = 0; i < options.size(); i++) {
                final int val = options.get(i);
                boolean sel = (val == chosenCount[0]);
                String lbl = (val == totalAvail) ? ("Semua (" + val + ")") : String.valueOf(val);
                TextView ch = Ui.text(act, lbl, 12.5f, sel ? Ui.onAccent(act) : Ui.text(act), sel);
                ch.setSingleLine(true);
                ch.setIncludeFontPadding(false);
                ch.setGravity(Gravity.CENTER);
                ch.setBackground(Ui.ripple(act, Ui.rounded(sel ? Ui.accent(act) : Ui.cardAlt(act), sr, act)));
                ch.setPadding(Ui.dp(act, 12), Ui.dp(act, 8), Ui.dp(act, 12), Ui.dp(act, 8));
                ch.setOnClickListener(v -> {
                    chosenCount[0] = val;
                    paintChips[0].run();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                if (i > 0) lp.leftMargin = Ui.dp(act, 6);
                chipRow.addView(ch, lp);
            }
            startBtn.setText("Unduh (" + chosenCount[0] + ")");
        };
        paintChips[0].run();

        sheet.addView(AppDialog.buttonRow(act, cancelBtn, startBtn));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        cancelBtn.setOnClickListener(v -> dlgRef[0].dismiss());
        startBtn.setOnClickListener(v -> {
            dlgRef[0].dismiss();
            if (parentDlgRef != null && parentDlgRef[0] != null) parentDlgRef[0].dismiss();
            downloadImagesBatch(filtered, chosenCount[0]);
        });
    }

    private LinearLayout buildSniffedImageCard(final BrowserEngine.SniffedImage img, int smallR,
                                               boolean autoLoadPreview, final Dialog[] dlgRef) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act));
        card.setPadding(Ui.dp(act, 6), Ui.dp(act, 6), Ui.dp(act, 6), Ui.dp(act, 6));

        FrameLayout thumbBox = new FrameLayout(act);
        thumbBox.setBackground(Ui.rounded(Ui.card(act), Math.max(6, smallR - 3), act));
        thumbBox.setClipToOutline(true);

        LinearLayout phCol = new LinearLayout(act);
        phCol.setOrientation(LinearLayout.VERTICAL);
        phCol.setGravity(Gravity.CENTER);
        phCol.addView(Icons.view(act, Icons.Kind.IMAGE, 24, Ui.muted(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 24), Ui.dp(act, 24)));
        final TextView tapHintTv = Ui.text(act, autoLoadPreview ? "" : "Ketuk pratinjau", 10.0f, Ui.muted(act), false);
        tapHintTv.setPadding(0, Ui.dp(act, 4), 0, 0);
        tapHintTv.setVisibility(autoLoadPreview ? View.GONE : View.VISIBLE);
        phCol.addView(tapHintTv, Ui.wrapParams());
        FrameLayout.LayoutParams phLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        phLp.gravity = Gravity.CENTER;
        thumbBox.addView(phCol, phLp);

        final ImageView iv = new ImageView(act);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setVisibility(View.GONE);
        thumbBox.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final boolean[] loaded = {false};
        final Runnable loadThumb = () -> {
            if (loaded[0]) return;
            loaded[0] = true;
            tapHintTv.setText("Memuat...");
            FaviconCache.loadMediaThumbnail(act, img.url, img.previewUrl, false, false, false, img.headers, bmp -> {
                if (bmp != null && !detached) {
                    iv.setImageBitmap(bmp);
                    iv.setVisibility(View.VISIBLE);
                    phCol.setVisibility(View.GONE);
                } else if (!detached) {
                    tapHintTv.setText("File besar / HD");
                }
            });
        };
        if (autoLoadPreview) {
            loadThumb.run();
        }

        // Top-left Quality/ORI badge
        String qTag = img.qualityBadge();
        boolean isOri = "ORI".equals(qTag) || "4K".equals(qTag) || "FHD".equals(qTag) || "HD".equals(qTag);
        TextView qTv = Ui.text(act, qTag, 9.5f, isOri ? Ui.onAccent(act) : Color.WHITE, true);
        qTv.setSingleLine(true);
        qTv.setIncludeFontPadding(false);
        qTv.setBackground(Ui.rounded(isOri ? Ui.accent(act) : Color.argb(190, 0, 0, 0), 5, act));
        qTv.setPadding(Ui.dp(act, 5), Ui.dp(act, 2), Ui.dp(act, 5), Ui.dp(act, 2));
        FrameLayout.LayoutParams qlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.gravity = Gravity.TOP | Gravity.START;
        qlp.setMargins(Ui.dp(act, 5), Ui.dp(act, 5), 0, 0);
        thumbBox.addView(qTv, qlp);

        // Bottom-right Resolution / Size badge
        TextView resTv = Ui.text(act, img.resolutionLabel(), 9.0f, Color.WHITE, true);
        resTv.setSingleLine(true);
        resTv.setIncludeFontPadding(false);
        resTv.setBackground(Ui.rounded(Color.argb(195, 0, 0, 0), 5, act));
        resTv.setPadding(Ui.dp(act, 5), Ui.dp(act, 2), Ui.dp(act, 5), Ui.dp(act, 2));
        FrameLayout.LayoutParams resLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        resLp.gravity = Gravity.BOTTOM | Gravity.END;
        resLp.setMargins(0, 0, Ui.dp(act, 5), Ui.dp(act, 5));
        thumbBox.addView(resTv, resLp);

        thumbBox.setOnClickListener(v -> {
            if (!loaded[0]) {
                loadThumb.run();
            } else {
                showImageDetailSheet(img, dlgRef);
            }
        });
        card.addView(thumbBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, 118)));

        // Action bar under thumbnail: [ Unduh HD ] + [ Opsi ]
        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, Ui.dp(act, 6), 0, 0);

        LinearLayout dlBtn = new LinearLayout(act);
        dlBtn.setOrientation(LinearLayout.HORIZONTAL);
        dlBtn.setGravity(Gravity.CENTER);
        dlBtn.setBackground(Ui.ripple(act, Ui.rounded(Ui.accent(act), 8, act)));
        dlBtn.setPadding(Ui.dp(act, 8), Ui.dp(act, 7), Ui.dp(act, 8), Ui.dp(act, 7));
        dlBtn.addView(Icons.view(act, Icons.Kind.DOWNLOAD, 14, Ui.onAccent(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 14), Ui.dp(act, 14)));
        TextView dlTv = Ui.text(act, "ORI".equals(qTag) ? "Unduh Ori" : "Unduh HD", 11.5f, Ui.onAccent(act), true);
        dlTv.setSingleLine(true);
        dlTv.setIncludeFontPadding(false);
        dlTv.setPadding(Ui.dp(act, 5), 0, 0, 0);
        dlBtn.addView(dlTv, Ui.wrapParams());
        dlBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            downloadImageWithHeaders(img.url, img.suggestedFileName(), img.headers);
        });
        bar.addView(dlBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        LinearLayout moreBtn = Ui.iconButton(act, Icons.Kind.OPEN, 14, Ui.text(act), Ui.card(act), 8);
        moreBtn.setOnClickListener(v -> showImageDetailSheet(img, dlgRef));
        LinearLayout.LayoutParams mlLp = new LinearLayout.LayoutParams(Ui.dp(act, 30), Ui.dp(act, 30));
        mlLp.leftMargin = Ui.dp(act, 5);
        bar.addView(moreBtn, mlLp);

        card.addView(bar);
        return card;
    }

    private void showImageDetailSheet(final BrowserEngine.SniffedImage img, final Dialog[] parentDlgRef) {
        String sub = img.resolutionLabel() + " · " + BrowserStore.normalizeHost(img.url);
        LinearLayout sheet = AppDialog.sheet(act, "Opsi Gambar HD", sub);
        final Dialog[] dlgRef = new Dialog[1];

        addSheetAction(sheet, Icons.Kind.DOWNLOAD,
                "Unduh versi " + img.qualityBadge() + " / Asli", img.suggestedFileName(), () -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    if (parentDlgRef != null && parentDlgRef[0] != null) parentDlgRef[0].dismiss();
                    downloadImageWithHeaders(img.url, img.suggestedFileName(), img.headers);
                });
        if (!img.fallbackUrl.equals(img.url)) {
            addSheetAction(sheet, Icons.Kind.IMAGE, "Unduh ukuran tampil halaman",
                    BrowserStore.normalizeHost(img.fallbackUrl), () -> {
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        if (parentDlgRef != null && parentDlgRef[0] != null) parentDlgRef[0].dismiss();
                        downloadImageWithHeaders(img.fallbackUrl, null, img.headers);
                    });
        }
        addSheetAction(sheet, Icons.Kind.OPEN_TAB, "Buka gambar di tab baru", null, () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            if (parentDlgRef != null && parentDlgRef[0] != null) parentDlgRef[0].dismiss();
            openUrlInNewTab(img.url, false);
        });
        addSheetAction(sheet, Icons.Kind.COPY, "Salin URL gambar HD", null, () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            copyText(img.url);
        });

        Button close = AppDialog.secondaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private void downloadImagesBatch(List<BrowserEngine.SniffedImage> imgs, int limit) {
        if (imgs == null || imgs.isEmpty()) return;
        final BrowserEngine.BrowserTab cur = engine.activeTab();
        final String pageRef = (cur != null && cur.url != null && cur.url.startsWith("http")) ? cur.url : "";
        final int count = Math.min(limit, imgs.size());
        final String firstUrl = imgs.get(0).url;
        engine.fetchCookiesForUrl(firstUrl, cookie -> {
            DownloadEngine dl = DownloadEngine.get(act);
            int threads = Math.min(4, Settings.defaultThreads(act));
            for (int i = 0; i < count; i++) {
                BrowserEngine.SniffedImage img = imgs.get(i);
                Map<String, String> hdrs = new LinkedHashMap<>(img.headers);
                if (!pageRef.isEmpty() && !hdrs.containsKey("Referer")) hdrs.put("Referer", pageRef);
                hdrs.put("User-Agent", BrowserEngine.MOBILE_COMPAT_UA);
                hdrs.put("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8");
                if (cookie != null && !cookie.isEmpty() && !hdrs.containsKey("Cookie")) {
                    hdrs.put("Cookie", cookie);
                }
                dl.add(img.url, img.suggestedFileName(), threads, hdrs);
            }
            toast("Mengunduh " + count + " gambar HD");
            if (callbacks != null) callbacks.onSwitchToDownloads();
        });
    }

    private void showTabsSheet() {
        final List<BrowserEngine.BrowserTab> all = engine.tabs();
        final int activeIdx = engine.activeIndex();
        LinearLayout sheet = AppDialog.sheet(act, "Tab (" + all.size() + ")", null);
        final Dialog[] dlgRef = new Dialog[1];
        final int smallR = Ui.smallRadius(act);

        LinearLayout topBtns = new LinearLayout(act);
        topBtns.setOrientation(LinearLayout.HORIZONTAL);
        topBtns.setPadding(0, Ui.dp(act, 10), 0, Ui.dp(act, 8));

        LinearLayout newNorm = Ui.iconTextButton(act, Icons.Kind.ADD, "Tab baru", true);
        newNorm.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            createTabAnimated(false);
        });
        topBtns.addView(newNorm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        LinearLayout newPriv = Ui.iconTextButton(act, Icons.Kind.INCOGNITO, "Privat", false);
        newPriv.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            createTabAnimated(true);
        });
        LinearLayout.LayoutParams npLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        npLp.leftMargin = Ui.dp(act, 8);
        topBtns.addView(newPriv, npLp);
        sheet.addView(topBtns);

        final LinearLayout listBox = new LinearLayout(act);
        listBox.setOrientation(LinearLayout.VERTICAL);

        final java.util.function.Consumer<String> renderTabs = query -> {
            listBox.removeAllViews();
            String q = query != null ? query.trim().toLowerCase(Locale.US) : "";
            int shown = 0;
            for (int i = 0; i < all.size(); i++) {
                final int idx = i;
                final BrowserEngine.BrowserTab t = all.get(i);
                String ttlStr = t.displayTitle();
                String host = t.isHomePage() ? (t.isPrivate ? "Mode penyamaran" : "Beranda") : BrowserStore.normalizeHost(t.url);
                if (!q.isEmpty()) {
                    String hay = (ttlStr + " " + host + " " + (t.url != null ? t.url : "")).toLowerCase(Locale.US);
                    if (!hay.contains(q)) continue;
                }
                boolean sel = (i == activeIdx);
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(Ui.ripple(act, Ui.outlined(
                        sel ? Ui.accentSoft(act) : Ui.cardAlt(act),
                        sel ? Ui.accent(act) : Ui.border(act),
                        1, smallR, act)));
                row.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 10));

                row.addView(Icons.view(act, t.isPrivate ? Icons.Kind.INCOGNITO : Icons.Kind.GLOBE, 17,
                        sel ? Ui.accent(act) : Ui.muted(act)),
                        new LinearLayout.LayoutParams(Ui.dp(act, 17), Ui.dp(act, 17)));

                LinearLayout col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 8), 0);
                TextView ttl = Ui.text(act, ttlStr, 13.5f, sel ? Ui.accent(act) : Ui.text(act), sel);
                ttl.setSingleLine(true);
                ttl.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(ttl);
                TextView sub = Ui.text(act, host, 11.5f, Ui.muted(act), false);
                sub.setSingleLine(true);
                sub.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(sub);
                row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                LinearLayout closeTab = Ui.iconButton(act, Icons.Kind.CLOSE, 14, Ui.muted(act), Color.TRANSPARENT, 8);
                closeTab.setOnClickListener(v -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    if (!engine.closeTab(idx)) {
                        toast("Tab terakhir dilindungi");
                    }
                });
                row.addView(closeTab, new LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32)));

                row.setOnClickListener(v -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    t.showingHomeOverlay = false;
                    engine.selectTab(idx);
                });

                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.bottomMargin = Ui.dp(act, 7);
                listBox.addView(row, rlp);
                shown++;
            }
            if (shown == 0) {
                TextView emp = Ui.text(act, "Tidak ada tab yang cocok", 12.5f, Ui.muted(act), false);
                emp.setPadding(Ui.dp(act, 4), Ui.dp(act, 8), 0, Ui.dp(act, 8));
                listBox.addView(emp);
            }
        };

        if (all.size() >= 3) {
            sheet.addView(buildInlineSearchFilter("Cari tab terbuka...", renderTabs), topMarginLp(0));
            listBox.setPadding(0, Ui.dp(act, 8), 0, 0);
        }
        renderTabs.accept("");
        sheet.addView(listBox);

        Button closeAll = AppDialog.secondaryButton(act, "Tutup semua");
        Button done = AppDialog.primaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, closeAll, done));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        closeAll.setOnClickListener(v -> {
            dlgRef[0].dismiss();
            engine.closeAllTabs();
        });
        done.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    /**
     * iOS Control Center-inspired Browser Menu (v5.0+):
     * - Compact header strip with 1-tap Unified Browser Search & 1-tap Drag-and-Drop Customizer
     * - Rounded translucent-feel Bento Control Center modules (uBlock + External App / Quick Toggle)
     * - Soft squircle Control Center action tiles with circular icon wells, active accent glow & badges
     */
    private void showBrowserMenu() {
        final BrowserEngine.BrowserTab cur = engine.activeTab();
        final boolean hasPage = cur != null && !cur.isHomePage() && !cur.isShowingHome();
        final boolean bookmarked = hasPage && BrowserStore.get(act).isBookmarked(cur.url);
        final int mediaCount = cur != null ? cur.sniffedMedia.size() : 0;
        final int imgCount = cur != null ? cur.sniffedImages.size() : 0;
        final int totalMedia = mediaCount + imgCount;
        final int blockedCount = engine.globalBlockedLog().size();
        List<ExternalAppHelper.AppTarget> resolvedExt = java.util.Collections.emptyList();
        if (cur != null && (hasPage || !cur.pendingExternalUri.isEmpty())) {
            if (cur.detectedExternalApps != null && !cur.detectedExternalApps.isEmpty()
                    && (cur.url == null || cur.url.equals(cur.detectedExternalAppsUrl))) {
                resolvedExt = cur.detectedExternalApps;
            } else {
                resolvedExt = ExternalAppHelper.findAppsForUrl(act, hasPage ? cur.url : "", cur.pendingExternalUri);
                cur.detectedExternalApps = resolvedExt;
                cur.detectedExternalAppsUrl = cur.url != null ? cur.url : "";
            }
        }
        final List<ExternalAppHelper.AppTarget> extApps = resolvedExt;
        final LinearLayout sheet = AppDialog.sheet(act, null, null);
        final Dialog[] dlgRef = new Dialog[1];

        // 0. Sleek Control Center Header Strip (Site/Title + Quick Search + Quick Edit)
        LinearLayout ccHeader = new LinearLayout(act);
        ccHeader.setOrientation(LinearLayout.HORIZONTAL);
        ccHeader.setGravity(Gravity.CENTER_VERTICAL);
        ccHeader.setPadding(Ui.dp(act, 2), 0, Ui.dp(act, 2), Ui.dp(act, 10));

        LinearLayout ccTitleCol = new LinearLayout(act);
        ccTitleCol.setOrientation(LinearLayout.VERTICAL);
        String hdrTitle = hasPage
                ? (!BrowserStore.normalizeHost(cur.url).isEmpty() ? BrowserStore.normalizeHost(cur.url) : cur.displayTitle())
                : "Pusat Kontrol";
        String hdrSub = engine.tabs().size() + " tab"
                + (cur != null && cur.desktopMode ? " · Desktop" : " · Mobile")
                + (cur != null && cur.isPrivate ? " · Privat" : "");
        TextView ccTitleTv = Ui.text(act, hdrTitle, 15.5f, Ui.text(act), true);
        ccTitleTv.setSingleLine(true);
        ccTitleTv.setEllipsize(TextUtils.TruncateAt.END);
        ccTitleCol.addView(ccTitleTv);
        TextView ccSubTv = Ui.text(act, hdrSub, 11.0f, Ui.muted(act), false);
        ccSubTv.setSingleLine(true);
        ccTitleCol.addView(ccSubTv);
        ccHeader.addView(ccTitleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        // 1-Tap Unified Browser Search pill
        LinearLayout searchPill = new LinearLayout(act);
        searchPill.setGravity(Gravity.CENTER);
        searchPill.setBackground(Ui.ripple(act, Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 18, act)));
        searchPill.addView(Icons.view(act, Icons.Kind.SEARCH, 16, Ui.text(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));
        searchPill.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            showBrowserSearchSheet();
        });
        ccHeader.addView(searchPill, new LinearLayout.LayoutParams(Ui.dp(act, 36), Ui.dp(act, 36)));

        // 1-Tap Drag-and-Drop Menu Editor pill
        LinearLayout editPill = new LinearLayout(act);
        editPill.setOrientation(LinearLayout.HORIZONTAL);
        editPill.setGravity(Gravity.CENTER);
        editPill.setBackground(Ui.ripple(act, Ui.outlined(Ui.accentSoft(act), Ui.withAlpha(Ui.accent(act), 95), 1, 18, act)));
        editPill.setPadding(Ui.dp(act, 11), Ui.dp(act, 7), Ui.dp(act, 12), Ui.dp(act, 7));
        editPill.addView(Icons.view(act, Icons.Kind.EDIT, 14, Ui.accent(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 14), Ui.dp(act, 14)));
        TextView editLbl = Ui.text(act, "Atur", 12.0f, Ui.accent(act), true);
        editLbl.setSingleLine(true);
        editLbl.setIncludeFontPadding(false);
        editLbl.setPadding(Ui.dp(act, 5), 0, 0, 0);
        editPill.addView(editLbl, Ui.wrapParams());
        editPill.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            showMenuCustomizerSheet(act, this::showBrowserMenu);
        });
        LinearLayout.LayoutParams epLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(act, 36));
        epLp.leftMargin = Ui.dp(act, 7);
        ccHeader.addView(editPill, epLp);
        sheet.addView(ccHeader);

        // 1. iOS Control Center Bento Modules Row (uBlock + Contextual App/Desktop/Private Module)
        boolean showUblock = Settings.browserMenuShowUblockCard(act);
        boolean showExtCard = !extApps.isEmpty();
        if (showUblock) {
            LinearLayout bentoRow = new LinearLayout(act);
            bentoRow.setOrientation(LinearLayout.HORIZONTAL);

            boolean ubOn = Settings.browserUblockEnabled(act);
            String ubSub = ubOn
                    ? ((cur != null && cur.ublockBadge != null && !cur.ublockBadge.isEmpty() && !"0".equals(cur.ublockBadge))
                        ? ("Aktif · " + cur.ublockBadge + " blok")
                        : (blockedCount > 0 ? ("Aktif · " + blockedCount + " popup") : "Aktif"))
                    : "Nonaktif";
            LinearLayout ubTile = buildControlCenterBentoTile(
                    Icons.Kind.SHIELD,
                    "uBlock",
                    ubSub,
                    ubOn,
                    () -> {
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        engine.toggleUblockAndReload(this::toast);
                    },
                    () -> {
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        openUblockDashboard();
                    });
            bentoRow.addView(ubTile, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            LinearLayout rightTile;
            if (showExtCard) {
                final ExternalAppHelper.AppTarget primary = extApps.get(0);
                String extTitle = extApps.size() == 1 ? primary.label : (primary.label + " +" + (extApps.size() - 1));
                rightTile = buildControlCenterAppBentoTile(primary.icon, extTitle, "Buka di aplikasi", () -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    if (extApps.size() == 1) {
                        if (!ExternalAppHelper.launchTarget(act, primary)) {
                            toast("Gagal membuka " + primary.label);
                        }
                    } else {
                        showExternalAppsPickerSheet(extApps);
                    }
                });
            } else if (hasPage && totalMedia > 0) {
                rightTile = buildControlCenterBentoTile(
                        Icons.Kind.VIDEO,
                        "Media (" + totalMedia + ")",
                        "Stream & unduh HD",
                        true,
                        () -> {
                            if (dlgRef[0] != null) dlgRef[0].dismiss();
                            boolean openImgs = cur != null && cur.sniffedMedia.isEmpty() && !cur.sniffedImages.isEmpty();
                            showMediaSnifferSheet(openImgs);
                        },
                        null);
            } else if (hasPage) {
                boolean desk = cur != null && cur.desktopMode;
                rightTile = buildControlCenterBentoTile(
                        Icons.Kind.DESKTOP,
                        "Mode Desktop",
                        desk ? "Aktif" : "Tampilan HP",
                        desk,
                        () -> {
                            if (dlgRef[0] != null) dlgRef[0].dismiss();
                            if (cur != null) engine.toggleDesktopMode(cur);
                        },
                        null);
            } else {
                boolean isPriv = cur != null && cur.isPrivate;
                rightTile = buildControlCenterBentoTile(
                        Icons.Kind.INCOGNITO,
                        "Tab Privat",
                        isPriv ? "Sedang aktif" : "Buka penyamaran",
                        isPriv,
                        () -> {
                            if (dlgRef[0] != null) dlgRef[0].dismiss();
                            createTabAnimated(true);
                        },
                        null);
            }
            LinearLayout.LayoutParams rtlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            rtlp.leftMargin = Ui.dp(act, 8);
            bentoRow.addView(rightTile, rtlp);
            sheet.addView(bentoRow, topMarginLp(0));
        } else if (showExtCard) {
            sheet.addView(buildExternalAppMenuCard(extApps, hasPage ? cur.url : "", dlgRef), topMarginLp(0));
        }

        // 2. Dynamic iOS Control Center Action Grid
        List<String> tools = Settings.parseToolList(Settings.browserMenuToolsRaw(act));
        if (tools.isEmpty()) {
            tools = Settings.parseToolList(Settings.DEFAULT_BROWSER_MENU_TOOLS);
        }
        int cols = Settings.browserMenuColumns(act);
        int iconDp = Settings.browserMenuIconDp(act);
        float textSp = Settings.browserMenuTextSp(act);
        int padVDp = Settings.browserMenuPadVDp(act);

        for (int i = 0; i < tools.size(); i += cols) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int c = 0; c < cols; c++) {
                int idx = i + c;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                if (c > 0) lp.leftMargin = Ui.dp(act, 8);
                if (idx < tools.size()) {
                    View tile = buildCustomMenuTile(tools.get(idx), cur, hasPage, bookmarked,
                            totalMedia, imgCount, blockedCount, extApps, iconDp, textSp, padVDp, dlgRef);
                    row.addView(tile, lp);
                } else {
                    row.addView(new View(act), lp);
                }
            }
            int topGap = (i == 0) ? ((showUblock || showExtCard) ? 10 : 2) : 8;
            sheet.addView(row, topMarginLp(topGap));
        }

        dlgRef[0] = AppDialog.show(act, sheet, true);
    }

    private LinearLayout buildControlCenterBentoTile(Icons.Kind icon, String title, String subtitle,
                                                     boolean active, Runnable onClick, Runnable onLongClick) {
        int cardBg = active
                ? Ui.blend(Ui.cardAlt(act), Ui.accent(act), Ui.isLight(act) ? 0.14f : 0.22f)
                : Ui.cardAlt(act);
        int border = active ? Ui.withAlpha(Ui.accent(act), 115) : Ui.border(act);

        LinearLayout tile = new LinearLayout(act);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setBackground(Ui.ripple(act, Ui.outlined(cardBg, border, 1, 20, act)));
        tile.setPadding(Ui.dp(act, 11), Ui.dp(act, 11), Ui.dp(act, 10), Ui.dp(act, 11));

        LinearLayout circle = new LinearLayout(act);
        circle.setGravity(Gravity.CENTER);
        int circleBg = active ? Ui.accent(act) : Ui.withAlpha(Ui.text(act), Ui.isLight(act) ? 18 : 26);
        int iconFg = active ? Ui.onAccent(act) : Ui.text(act);
        circle.setBackground(Ui.rounded(circleBg, 18, act));
        circle.addView(Icons.view(act, icon, 18, iconFg),
                new LinearLayout.LayoutParams(Ui.dp(act, 18), Ui.dp(act, 18)));
        tile.addView(circle, new LinearLayout.LayoutParams(Ui.dp(act, 36), Ui.dp(act, 36)));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(act, 9), 0, 0, 0);
        TextView ttl = Ui.text(act, title, 13.0f, Ui.text(act), true);
        ttl.setSingleLine(true);
        ttl.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(ttl);
        TextView sub = Ui.text(act, subtitle, 10.5f, active ? Ui.accent(act) : Ui.muted(act), active);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(sub);
        tile.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (onClick != null) onClick.run();
        });
        if (onLongClick != null) {
            tile.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                onLongClick.run();
                return true;
            });
        }
        return tile;
    }

    private LinearLayout buildControlCenterAppBentoTile(Drawable appIcon, String title, String subtitle, Runnable onClick) {
        int cardBg = Ui.blend(Ui.cardAlt(act), Ui.accent(act), Ui.isLight(act) ? 0.10f : 0.16f);
        LinearLayout tile = new LinearLayout(act);
        tile.setOrientation(LinearLayout.HORIZONTAL);
        tile.setGravity(Gravity.CENTER_VERTICAL);
        tile.setBackground(Ui.ripple(act, Ui.outlined(cardBg, Ui.withAlpha(Ui.accent(act), 115), 1, 20, act)));
        tile.setPadding(Ui.dp(act, 11), Ui.dp(act, 11), Ui.dp(act, 10), Ui.dp(act, 11));

        LinearLayout iconWrap = new LinearLayout(act);
        iconWrap.setGravity(Gravity.CENTER);
        iconWrap.setBackground(Ui.rounded(Ui.card(act), 12, act));
        ImageView iv = new ImageView(act);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (appIcon != null) {
            iv.setImageDrawable(appIcon);
        } else {
            iv.setImageDrawable(Icons.of(act, Icons.Kind.EXTERNAL_APP, 20, Ui.accent(act)));
        }
        iconWrap.addView(iv, new LinearLayout.LayoutParams(Ui.dp(act, 24), Ui.dp(act, 24)));
        tile.addView(iconWrap, new LinearLayout.LayoutParams(Ui.dp(act, 36), Ui.dp(act, 36)));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(act, 9), 0, 0, 0);
        TextView ttl = Ui.text(act, title, 13.0f, Ui.text(act), true);
        ttl.setSingleLine(true);
        ttl.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(ttl);
        TextView sub = Ui.text(act, subtitle, 10.5f, Ui.accent(act), true);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(sub);
        tile.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        tile.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (onClick != null) onClick.run();
        });
        return tile;
    }

    private LinearLayout buildCustomMenuTile(
            final String id,
            final BrowserEngine.BrowserTab cur,
            final boolean hasPage,
            final boolean bookmarked,
            final int totalMedia,
            final int imgCount,
            final int blockedCount,
            final List<ExternalAppHelper.AppTarget> extApps,
            int iconDp,
            float textSp,
            int padVDp,
            final Dialog[] dlgRef
    ) {
        Icons.Kind icon = menuActionIcon(id);
        String label = Settings.menuActionShortLabel(id);
        String badge = null;
        boolean enabled = true;
        boolean active = false;
        boolean danger = false;
        Runnable action;

        switch (id) {
            case "new_tab":
                action = () -> createTabAnimated(false);
                break;
            case "private_tab":
                active = cur != null && cur.isPrivate;
                action = () -> createTabAnimated(true);
                break;
            case "tabs":
                int tCount = engine.tabs().size();
                badge = tCount > 0 ? String.valueOf(tCount) : null;
                action = this::showTabsSheet;
                break;
            case "bookmark":
                int bmCount = BrowserStore.get(act).bookmarks().size();
                badge = bmCount > 0 ? String.valueOf(bmCount) : null;
                action = this::showBookmarksSheet;
                break;
            case "bookmark_page":
                icon = bookmarked ? Icons.Kind.BOOKMARK_FILLED : Icons.Kind.BOOKMARK;
                label = bookmarked ? "Tersimpan" : "Simpan BM";
                enabled = hasPage;
                active = bookmarked;
                action = () -> {
                    if (cur != null && hasPage) {
                        boolean added = BrowserStore.get(act).toggleBookmark(cur.displayTitle(), cur.url);
                        toast(added ? "Disimpan ke bookmark" : "Dihapus dari bookmark");
                        lastDockSignature = "";
                        syncUi();
                    }
                };
                break;
            case "history":
                action = this::showHistorySheet;
                break;
            case "downloads":
                badge = activeDownloadCount > 0 ? String.valueOf(activeDownloadCount) : null;
                active = activeDownloadCount > 0;
                action = () -> {
                    if (callbacks != null) callbacks.onSwitchToDownloads();
                };
                break;
            case "media":
                badge = (hasPage && totalMedia > 0) ? String.valueOf(totalMedia) : null;
                enabled = hasPage;
                active = hasPage && totalMedia > 0;
                action = () -> {
                    boolean openImgs = cur != null && cur.sniffedMedia.isEmpty() && !cur.sniffedImages.isEmpty();
                    showMediaSnifferSheet(openImgs);
                };
                break;
            case "images":
                badge = (hasPage && imgCount > 0) ? String.valueOf(imgCount) : null;
                enabled = hasPage;
                active = hasPage && imgCount > 0;
                action = () -> showMediaSnifferSheet(true);
                break;
            case "desktop":
                enabled = cur != null;
                active = cur != null && cur.desktopMode;
                action = () -> {
                    if (cur != null) engine.toggleDesktopMode(cur);
                };
                break;
            case "find":
                enabled = true;
                action = () -> {
                    if (hasPage) {
                        openFindBar();
                    } else {
                        showBrowserSearchSheet();
                    }
                };
                break;
            case "copy_link":
                enabled = hasPage && cur != null && !cur.url.startsWith("moz-extension:");
                action = () -> {
                    if (cur != null && hasPage && !cur.url.startsWith("moz-extension:")) {
                        showCopyLinkSheet(cur.url, cur.displayTitle());
                    }
                };
                break;
            case "open_app":
                enabled = hasPage || (extApps != null && !extApps.isEmpty());
                active = extApps != null && !extApps.isEmpty();
                if (extApps != null && extApps.size() == 1) {
                    label = extApps.get(0).label;
                } else if (extApps != null && extApps.size() > 1) {
                    badge = String.valueOf(extApps.size());
                }
                action = () -> {
                    if (extApps != null && extApps.size() == 1) {
                        if (!ExternalAppHelper.launchTarget(act, extApps.get(0))) {
                            toast("Gagal membuka " + extApps.get(0).label);
                        }
                    } else if (extApps != null && extApps.size() > 1) {
                        showExternalAppsPickerSheet(extApps);
                    } else {
                        openActivePageInExternalApp();
                    }
                };
                break;
            case "add_home":
                icon = hasPage ? Icons.Kind.HOME_ADD : Icons.Kind.ADD;
                label = hasPage ? "Ke Beranda" : "Pintasan+";
                action = () -> {
                    if (hasPage && cur != null) {
                        showAddCurrentPageToHomeDialog(cur.displayTitle(), cur.url);
                    } else {
                        showAddHomeItemSheet();
                    }
                };
                break;
            case "download_url":
                enabled = hasPage;
                action = () -> {
                    if (cur != null && hasPage && callbacks != null) {
                        callbacks.onRequestDownload(cur.url, null, null);
                    }
                };
                break;
            case "share":
                enabled = hasPage;
                action = () -> {
                    if (cur != null && hasPage) {
                        try {
                            Intent sh = new Intent(Intent.ACTION_SEND);
                            sh.setType("text/plain");
                            sh.putExtra(Intent.EXTRA_SUBJECT, cur.displayTitle());
                            sh.putExtra(Intent.EXTRA_TEXT, cur.url);
                            act.startActivity(Intent.createChooser(sh, "Bagikan"));
                        } catch (Exception ignored) {
                        }
                    }
                };
                break;
            case "home":
                active = !hasPage;
                action = this::goHomeCurrentTab;
                break;
            case "back":
                enabled = cur != null && cur.canGoBack;
                action = () -> {
                    if (cur != null && cur.canGoBack) cur.session.goBack();
                };
                break;
            case "forward":
                enabled = cur != null && cur.canGoForward;
                action = () -> {
                    if (cur != null && cur.canGoForward) cur.session.goForward();
                };
                break;
            case "reload":
                enabled = hasPage;
                action = () -> {
                    if (cur != null && hasPage) cur.session.reload();
                };
                break;
            case "ublock_dash":
                active = Settings.browserUblockEnabled(act);
                action = this::openUblockDashboard;
                break;
            case "popups":
                badge = blockedCount > 0 ? String.valueOf(blockedCount) : null;
                active = blockedCount > 0;
                action = this::showBlockedLogSheet;
                break;
            case "clear_data":
                action = this::showSelectiveClearSheet;
                break;
            case "layout":
                action = () -> {
                    if (callbacks != null) callbacks.onOpenBrowserUiSettings();
                };
                break;
            case "home_settings":
                action = () -> {
                    if (callbacks != null) callbacks.onOpenBrowserHomeSettings();
                };
                break;
            case "player_settings":
                action = () -> {
                    if (callbacks != null) callbacks.onOpenPlayerSettings();
                };
                break;
            case "settings":
                action = () -> {
                    if (callbacks != null) callbacks.onSwitchToSettings();
                };
                break;
            case "exit":
                danger = true;
                action = this::showExitAppSheet;
                break;
            default:
                action = () -> {};
                break;
        }

        final Runnable finalAction = action;
        return menuGridTile(icon, label, badge, enabled, active, danger, iconDp, textSp, padVDp, () -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            finalAction.run();
        });
    }

    public static Icons.Kind menuActionIcon(String id) {
        if (id == null) return Icons.Kind.MENU;
        switch (id) {
            case "new_tab": return Icons.Kind.ADD;
            case "private_tab": return Icons.Kind.INCOGNITO;
            case "tabs": return Icons.Kind.TABS;
            case "bookmark": return Icons.Kind.BOOKMARK;
            case "bookmark_page": return Icons.Kind.BOOKMARK_FILLED;
            case "history": return Icons.Kind.HISTORY;
            case "downloads": return Icons.Kind.DOWNLOAD;
            case "media": return Icons.Kind.VIDEO;
            case "images": return Icons.Kind.IMAGE;
            case "desktop": return Icons.Kind.DESKTOP;
            case "find": return Icons.Kind.SEARCH;
            case "copy_link": return Icons.Kind.COPY;
            case "open_app": return Icons.Kind.EXTERNAL_APP;
            case "add_home": return Icons.Kind.HOME_ADD;
            case "download_url": return Icons.Kind.LINK;
            case "share": return Icons.Kind.SHARE;
            case "home": return Icons.Kind.HOME;
            case "back": return Icons.Kind.BACK;
            case "forward": return Icons.Kind.FORWARD;
            case "reload": return Icons.Kind.RETRY;
            case "ublock_dash": return Icons.Kind.SHIELD;
            case "popups": return Icons.Kind.BLOCK;
            case "clear_data": return Icons.Kind.DELETE;
            case "layout": return Icons.Kind.SLIDERS;
            case "home_settings": return Icons.Kind.GRID;
            case "player_settings": return Icons.Kind.PLAY;
            case "settings": return Icons.Kind.SETTINGS;
            case "exit": return Icons.Kind.EXIT;
            default: return Icons.Kind.MENU;
        }
    }

    /**
     * iOS Control Center Visual Drag-and-Drop Menu Customizer (v5.0+):
     * - Live Control Center grid preview: long-press & drag any tile onto another to reorder effortlessly!
     * - Tap the circular remove badge on any tile to remove it cleanly
     * - 1-tap catalog tiles below to add buttons straight into the grid
     * - Inline controls for icon size, column count (3/4/5), and Bento uBlock module
     */
    public static void showMenuCustomizerSheet(final Activity act, final Runnable onSaved) {
        final List<String> selected = new ArrayList<>(Settings.parseToolList(Settings.browserMenuToolsRaw(act)));
        final String[] iconSize = {Settings.browserMenuIconSize(act)};
        final int[] cols = {Settings.browserMenuColumns(act)};
        final boolean[] showUblock = {Settings.browserMenuShowUblockCard(act)};

        LinearLayout sheet = AppDialog.sheet(act, "Atur Pusat Kontrol Menu",
                "Tahan & geser ikon untuk urutkan · Ketuk tanda silang untuk hapus");

        final LinearLayout configBox = new LinearLayout(act);
        configBox.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout activeBox = new LinearLayout(act);
        activeBox.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout catalogBox = new LinearLayout(act);
        catalogBox.setOrientation(LinearLayout.VERTICAL);

        final Runnable[] repaint = new Runnable[1];
        repaint[0] = () -> {
            configBox.removeAllViews();
            activeBox.removeAllViews();
            catalogBox.removeAllViews();
            int smallR = Ui.smallRadius(act);

            // 1. Compact Layout Config Strip (Icon Size + Columns + Bento uBlock)
            TextView szHdr = Ui.text(act, "UKURAN IKON & KOLOM", 10.5f, Ui.muted(act), true);
            szHdr.setPadding(0, Ui.dp(act, 8), 0, Ui.dp(act, 6));
            configBox.addView(szHdr);

            LinearLayout szRow = new LinearLayout(act);
            szRow.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < Settings.MENU_ICON_SIZES.length; i++) {
                final String opt = Settings.MENU_ICON_SIZES[i];
                boolean sel = opt.equals(iconSize[0]);
                TextView ch = Ui.text(act, opt, 11.5f, sel ? Ui.onAccent(act) : Ui.text(act), sel);
                ch.setSingleLine(true);
                ch.setIncludeFontPadding(false);
                ch.setGravity(Gravity.CENTER);
                ch.setBackground(Ui.ripple(act, Ui.rounded(sel ? Ui.accent(act) : Ui.cardAlt(act), 14, act)));
                ch.setPadding(Ui.dp(act, 6), Ui.dp(act, 7), Ui.dp(act, 6), Ui.dp(act, 7));
                ch.setOnClickListener(v -> {
                    iconSize[0] = opt;
                    repaint[0].run();
                });
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                if (i > 0) clp.leftMargin = Ui.dp(act, 5);
                szRow.addView(ch, clp);
            }
            configBox.addView(szRow);

            LinearLayout optRow = new LinearLayout(act);
            optRow.setOrientation(LinearLayout.HORIZONTAL);
            optRow.setGravity(Gravity.CENTER_VERTICAL);
            optRow.setPadding(0, Ui.dp(act, 8), 0, 0);

            TextView colLbl = Ui.text(act, "Kolom:", 11.5f, Ui.muted(act), true);
            colLbl.setPadding(0, 0, Ui.dp(act, 6), 0);
            optRow.addView(colLbl, Ui.wrapParams());

            for (int c = 3; c <= 5; c++) {
                final int cv = c;
                boolean sel = cols[0] == cv;
                TextView ch = Ui.text(act, String.valueOf(cv), 11.5f, sel ? Ui.onAccent(act) : Ui.text(act), sel);
                ch.setSingleLine(true);
                ch.setIncludeFontPadding(false);
                ch.setGravity(Gravity.CENTER);
                ch.setBackground(Ui.ripple(act, Ui.rounded(sel ? Ui.accent(act) : Ui.cardAlt(act), 12, act)));
                ch.setPadding(Ui.dp(act, 11), Ui.dp(act, 6), Ui.dp(act, 11), Ui.dp(act, 6));
                ch.setOnClickListener(v -> {
                    cols[0] = cv;
                    repaint[0].run();
                });
                LinearLayout.LayoutParams clp = Ui.wrapParams();
                if (c > 3) clp.leftMargin = Ui.dp(act, 5);
                optRow.addView(ch, clp);
            }

            optRow.addView(new View(act), new LinearLayout.LayoutParams(0, 1, 1.0f));

            TextView ubChip = Ui.text(act,
                    showUblock[0] ? "Modul Bento: ON" : "Modul Bento: OFF",
                    11.0f, showUblock[0] ? Ui.accent(act) : Ui.muted(act), showUblock[0]);
            ubChip.setSingleLine(true);
            ubChip.setIncludeFontPadding(false);
            ubChip.setBackground(Ui.ripple(act, Ui.outlined(
                    showUblock[0] ? Ui.accentSoft(act) : Ui.cardAlt(act),
                    showUblock[0] ? Ui.accent(act) : Ui.border(act), 1, 12, act)));
            ubChip.setPadding(Ui.dp(act, 10), Ui.dp(act, 6), Ui.dp(act, 10), Ui.dp(act, 6));
            ubChip.setOnClickListener(v -> {
                showUblock[0] = !showUblock[0];
                repaint[0].run();
            });
            optRow.addView(ubChip, Ui.wrapParams());
            configBox.addView(optRow);

            // 2. Live Drag-and-Drop Control Center Grid
            TextView actHdr = Ui.text(act,
                    "GRID AKTIF (" + selected.size() + ") · TAHAN & GESER UNTUK URUTKAN",
                    10.5f, Ui.accent(act), true);
            actHdr.setPadding(0, Ui.dp(act, 12), 0, Ui.dp(act, 7));
            activeBox.addView(actHdr);

            if (selected.isEmpty()) {
                TextView empty = Ui.text(act, "Belum ada tombol. Ketuk tombol di bawah untuk menambahkan.",
                        12.0f, Ui.muted(act), false);
                empty.setPadding(0, Ui.dp(act, 4), 0, Ui.dp(act, 8));
                activeBox.addView(empty);
            } else {
                int cCount = cols[0];
                for (int i = 0; i < selected.size(); i += cCount) {
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    for (int c = 0; c < cCount; c++) {
                        final int idx = i + c;
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                        if (c > 0) lp.leftMargin = Ui.dp(act, 7);

                        if (idx < selected.size()) {
                            final String aid = selected.get(idx);
                            FrameLayout wrap = new FrameLayout(act);

                            LinearLayout tile = new LinearLayout(act);
                            tile.setOrientation(LinearLayout.VERTICAL);
                            tile.setGravity(Gravity.CENTER);
                            tile.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 18, act));
                            tile.setPadding(Ui.dp(act, 4), Ui.dp(act, 10), Ui.dp(act, 4), Ui.dp(act, 9));

                            LinearLayout iconCircle = new LinearLayout(act);
                            iconCircle.setGravity(Gravity.CENTER);
                            iconCircle.setBackground(Ui.rounded(Ui.accentSoft(act), 16, act));
                            iconCircle.addView(Icons.view(act, menuActionIcon(aid), 17, Ui.accent(act)),
                                    new LinearLayout.LayoutParams(Ui.dp(act, 17), Ui.dp(act, 17)));
                            tile.addView(iconCircle, new LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32)));

                            TextView lbl = Ui.text(act, Settings.menuActionShortLabel(aid), 10.5f, Ui.text(act), true);
                            lbl.setSingleLine(true);
                            lbl.setEllipsize(TextUtils.TruncateAt.END);
                            lbl.setGravity(Gravity.CENTER);
                            lbl.setIncludeFontPadding(false);
                            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            llp.topMargin = Ui.dp(act, 5);
                            tile.addView(lbl, llp);

                            FrameLayout.LayoutParams tlp = new FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            tlp.setMargins(0, Ui.dp(act, 4), Ui.dp(act, 2), 0);
                            wrap.addView(tile, tlp);

                            // iOS-style circular remove badge at top-end corner
                            LinearLayout rmBadge = new LinearLayout(act);
                            rmBadge.setGravity(Gravity.CENTER);
                            rmBadge.setBackground(Ui.outlined(Ui.danger(act), Ui.card(act), 1, 10, act));
                            rmBadge.addView(Icons.view(act, Icons.Kind.CLOSE, 10, Color.WHITE),
                                    new LinearLayout.LayoutParams(Ui.dp(act, 10), Ui.dp(act, 10)));
                            rmBadge.setOnClickListener(v -> {
                                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                                selected.remove(aid);
                                repaint[0].run();
                            });
                            FrameLayout.LayoutParams rblp = new FrameLayout.LayoutParams(Ui.dp(act, 20), Ui.dp(act, 20));
                            rblp.gravity = Gravity.TOP | Gravity.END;
                            wrap.addView(rmBadge, rblp);

                            // Drag-and-drop reordering on long-press
                            tile.setOnLongClickListener(v -> {
                                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                                wrap.setAlpha(0.35f);
                                ClipData cd = ClipData.newPlainText("vzdm_menu_tool", aid);
                                View.DragShadowBuilder shadow = new View.DragShadowBuilder(tile);
                                boolean ok = Build.VERSION.SDK_INT >= 24
                                        ? v.startDragAndDrop(cd, shadow, aid, 0)
                                        : v.startDrag(cd, shadow, aid, 0);
                                if (!ok) wrap.setAlpha(1f);
                                return true;
                            });

                            wrap.setOnDragListener((v, ev) -> {
                                Object local = ev.getLocalState();
                                if (!(local instanceof String)) return false;
                                String draggedId = (String) local;
                                switch (ev.getAction()) {
                                    case DragEvent.ACTION_DRAG_STARTED:
                                        return true;
                                    case DragEvent.ACTION_DRAG_ENTERED:
                                        if (!draggedId.equals(aid)) {
                                            tile.setBackground(Ui.outlined(Ui.accentSoft(act), Ui.accent(act), 2, 18, act));
                                            tile.setScaleX(1.05f);
                                            tile.setScaleY(1.05f);
                                        }
                                        return true;
                                    case DragEvent.ACTION_DRAG_EXITED:
                                        tile.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 18, act));
                                        tile.setScaleX(1f);
                                        tile.setScaleY(1f);
                                        return true;
                                    case DragEvent.ACTION_DROP:
                                        tile.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 18, act));
                                        tile.setScaleX(1f);
                                        tile.setScaleY(1f);
                                        int fromIdx = selected.indexOf(draggedId);
                                        int toIdx = selected.indexOf(aid);
                                        if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                                            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                                            String moved = selected.remove(fromIdx);
                                            selected.add(toIdx, moved);
                                            repaint[0].run();
                                        }
                                        return true;
                                    case DragEvent.ACTION_DRAG_ENDED:
                                        wrap.setAlpha(1f);
                                        tile.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 18, act));
                                        tile.setScaleX(1f);
                                        tile.setScaleY(1f);
                                        return true;
                                    default:
                                        return true;
                                }
                            });

                            row.addView(wrap, lp);
                        } else {
                            row.addView(new View(act), lp);
                        }
                    }
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = Ui.dp(act, 6);
                    activeBox.addView(row, rlp);
                }
            }

            // 3. Complete Catalog of Remaining Tools (1-Tap Add)
            List<String> avail = new ArrayList<>();
            for (String aid : Settings.MENU_ACTION_IDS) {
                if (!selected.contains(aid)) avail.add(aid);
            }
            if (!avail.isEmpty()) {
                TextView catHdr = Ui.text(act, "TAMBAH TOMBOL (" + avail.size() + " tersedia)",
                        10.5f, Ui.muted(act), true);
                catHdr.setPadding(0, Ui.dp(act, 10), 0, Ui.dp(act, 6));
                catalogBox.addView(catHdr);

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
                            chip.setBackground(Ui.ripple(act, Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 16, act)));
                            chip.setPadding(Ui.dp(act, 9), Ui.dp(act, 8), Ui.dp(act, 9), Ui.dp(act, 8));

                            LinearLayout plusCircle = new LinearLayout(act);
                            plusCircle.setGravity(Gravity.CENTER);
                            plusCircle.setBackground(Ui.rounded(Ui.accentSoft(act), 12, act));
                            plusCircle.addView(Icons.view(act, menuActionIcon(aid), 14, Ui.accent(act)),
                                    new LinearLayout.LayoutParams(Ui.dp(act, 14), Ui.dp(act, 14)));
                            chip.addView(plusCircle, new LinearLayout.LayoutParams(Ui.dp(act, 24), Ui.dp(act, 24)));

                            TextView ct = Ui.text(act, Settings.menuActionLabel(aid), 11.5f, Ui.text(act), false);
                            ct.setSingleLine(true);
                            ct.setEllipsize(TextUtils.TruncateAt.END);
                            ct.setPadding(Ui.dp(act, 7), 0, Ui.dp(act, 4), 0);
                            chip.addView(ct, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                            chip.addView(Icons.view(act, Icons.Kind.ADD, 13, Ui.accent(act)),
                                    new LinearLayout.LayoutParams(Ui.dp(act, 13), Ui.dp(act, 13)));

                            chip.setOnClickListener(v -> {
                                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                                selected.add(aid);
                                repaint[0].run();
                            });
                            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                            if (c > 0) clp.leftMargin = Ui.dp(act, 6);
                            row.addView(chip, clp);
                        } else {
                            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, 1, 1.0f);
                            slp.leftMargin = Ui.dp(act, 6);
                            row.addView(new View(act), slp);
                        }
                    }
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = Ui.dp(act, 6);
                    catalogBox.addView(row, rlp);
                }
            }
        };
        repaint[0].run();

        sheet.addView(configBox);
        sheet.addView(activeBox);
        sheet.addView(catalogBox);

        Button resetBtn = AppDialog.secondaryButton(act, "Default");
        Button saveBtn = AppDialog.primaryButton(act, "Simpan");
        sheet.addView(AppDialog.buttonRow(act, resetBtn, saveBtn));
        final Dialog dlg = AppDialog.show(act, sheet, true);
        resetBtn.setOnClickListener(v -> {
            selected.clear();
            selected.addAll(Settings.parseToolList(Settings.DEFAULT_BROWSER_MENU_TOOLS));
            iconSize[0] = "Besar";
            cols[0] = 4;
            showUblock[0] = true;
            repaint[0].run();
        });
        saveBtn.setOnClickListener(v -> {
            if (selected.isEmpty()) {
                Toast.makeText(act, "Menu minimal memiliki 1 tombol", Toast.LENGTH_SHORT).show();
                return;
            }
            Settings.setBrowserMenuToolsRaw(act, Settings.joinToolList(selected));
            Settings.setBrowserMenuIconSize(act, iconSize[0]);
            Settings.setBrowserMenuColumns(act, cols[0]);
            Settings.setBrowserMenuShowUblockCard(act, showUblock[0]);
            dlg.dismiss();
            Toast.makeText(act, "Menu Pusat Kontrol diperbarui", Toast.LENGTH_SHORT).show();
            if (onSaved != null) onSaved.run();
        });
    }

    private LinearLayout buildCompactProtectionCard(final Dialog[] dlgRef, int blockedCount) {
        boolean on = Settings.browserUblockEnabled(act);
        BrowserEngine.BrowserTab cur = engine.activeTab();
        int smallR = Ui.smallRadius(act);

        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.ripple(act, Ui.outlined(
                on ? Ui.accentSoft(act) : Ui.cardAlt(act),
                on ? Ui.accent(act) : Ui.border(act),
                1, smallR, act)));
        card.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 10));

        card.addView(Icons.view(act, Icons.Kind.SHIELD, 19, on ? Ui.accent(act) : Ui.muted(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 19), Ui.dp(act, 19)));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 6), 0);
        col.addView(Ui.text(act, "uBlock Origin", 13.5f, Ui.text(act), true));
        StringBuilder sb = new StringBuilder();
        sb.append(on ? "Aktif" : "Nonaktif");
        if (on && cur != null && !cur.ublockBadge.isEmpty() && !"0".equals(cur.ublockBadge)) {
            sb.append(" · ").append(cur.ublockBadge).append(" iklan");
        }
        if (blockedCount > 0) {
            sb.append(" · ").append(blockedCount).append(" munculan");
        }
        TextView subTv = Ui.text(act, sb.toString(), 11.0f, on ? Ui.accent(act) : Ui.muted(act), false);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(subTv);
        card.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView pill = Ui.text(act, on ? "ON" : "OFF", 10.5f, on ? Ui.onAccent(act) : Ui.muted(act), true);
        pill.setSingleLine(true);
        pill.setIncludeFontPadding(false);
        pill.setBackground(Ui.rounded(on ? Ui.accent(act) : Ui.border(act), 12, act));
        pill.setPadding(Ui.dp(act, 9), Ui.dp(act, 4), Ui.dp(act, 9), Ui.dp(act, 4));
        card.addView(pill, Ui.wrapParams());

        LinearLayout popBtn = Ui.iconButton(act, Icons.Kind.BLOCK, 15,
                blockedCount > 0 ? Ui.accent(act) : Ui.muted(act), Ui.withAlpha(Ui.card(act), 185), 8);
        popBtn.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            showBlockedLogSheet();
        });
        LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(Ui.dp(act, 30), Ui.dp(act, 30));
        pLp.leftMargin = Ui.dp(act, 6);
        card.addView(popBtn, pLp);

        LinearLayout dashBtn = Ui.iconButton(act, Icons.Kind.SETTINGS, 15, Ui.text(act),
                Ui.withAlpha(Ui.card(act), 185), 8);
        dashBtn.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            openUblockDashboard();
        });
        LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(Ui.dp(act, 30), Ui.dp(act, 30));
        dLp.leftMargin = Ui.dp(act, 5);
        card.addView(dashBtn, dLp);

        card.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            engine.toggleUblockAndReload(this::toast);
        });
        return card;
    }

    private LinearLayout.LayoutParams gridColLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        lp.leftMargin = Ui.dp(act, 7);
        return lp;
    }

    private LinearLayout menuGridTile(Icons.Kind icon, String label, String badge,
                                      boolean enabled, boolean active, boolean danger,
                                      int iconDp, float textSp, int padVDp, Runnable action) {
        LinearLayout tile = new LinearLayout(act);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        int bg = danger
                ? Ui.withAlpha(Ui.danger(act), Ui.isLight(act) ? 20 : 28)
                : (active
                    ? Ui.blend(Ui.cardAlt(act), Ui.accent(act), Ui.isLight(act) ? 0.14f : 0.22f)
                    : Ui.cardAlt(act));
        int border = danger
                ? Ui.withAlpha(Ui.danger(act), 90)
                : (active ? Ui.withAlpha(Ui.accent(act), 115) : Ui.border(act));
        int fg = !enabled ? Ui.withAlpha(Ui.muted(act), 105)
                : (danger ? Ui.danger(act) : (active ? Ui.accent(act) : Ui.text(act)));
        tile.setBackground(Ui.ripple(act, Ui.outlined(bg, border, 1, 20, act)));
        tile.setPadding(Ui.dp(act, 4), Ui.dp(act, padVDp), Ui.dp(act, 4), Ui.dp(act, Math.max(7, padVDp - 1)));

        int wellDp = iconDp + 16;
        FrameLayout iconBox = new FrameLayout(act);
        LinearLayout well = new LinearLayout(act);
        well.setGravity(Gravity.CENTER);
        int wellBg = !enabled
                ? Ui.withAlpha(Ui.muted(act), 18)
                : (danger
                    ? Ui.withAlpha(Ui.danger(act), 34)
                    : (active ? Ui.accent(act) : Ui.withAlpha(Ui.text(act), Ui.isLight(act) ? 16 : 24)));
        int iconTint = !enabled
                ? Ui.withAlpha(Ui.muted(act), 105)
                : (danger ? Ui.danger(act) : (active ? Ui.onAccent(act) : Ui.text(act)));
        well.setBackground(Ui.rounded(wellBg, wellDp / 2, act));
        well.addView(Icons.view(act, icon, iconDp, iconTint),
                new LinearLayout.LayoutParams(Ui.dp(act, iconDp), Ui.dp(act, iconDp)));

        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(Ui.dp(act, wellDp), Ui.dp(act, wellDp));
        wlp.gravity = Gravity.CENTER;
        iconBox.addView(well, wlp);

        if (badge != null && !badge.isEmpty()) {
            TextView b = miniBadgeTv();
            b.setText(badge.length() > 2 ? "99" : badge);
            b.setVisibility(View.VISIBLE);
            FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.gravity = Gravity.TOP | Gravity.END;
            iconBox.addView(b, blp);
        }
        tile.addView(iconBox, new LinearLayout.LayoutParams(Ui.dp(act, wellDp + 8), Ui.dp(act, wellDp + 4)));

        TextView tv = Ui.text(act, label, textSp, fg, active || danger);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER);
        tv.setIncludeFontPadding(false);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(act, 5);
        tile.addView(tv, tlp);

        tile.setEnabled(enabled);
        if (enabled) {
            tile.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                action.run();
            });
        }
        return tile;
    }

    private void showSelectiveClearSheet() {
        AppDialog.browserDataPicker(
                act,
                "Hapus data browser",
                "Pilih data penjelajahan yang ingin dihapus",
                "Hapus",
                Settings.browserLastClearMask(act),
                true,
                mask -> {
                    Settings.setBrowserLastClearMask(act, mask);
                    engine.clearBrowserData(mask, true, () -> {
                        toast("Data browser terpilih dibersihkan");
                        syncUi();
                    });
                });
    }

    private void showExitAppSheet() {
        final boolean[] clearChecked = {Settings.browserClearOnExit(act)};
        final int[] exitMask = {Settings.browserClearOnExitMask(act)};
        int danger = Ui.danger(act);
        int smallR = Ui.smallRadius(act);

        LinearLayout sheet = AppDialog.sheet(act, "Keluar dari VZDM+?", "Tutup aplikasi dan sesi browser");

        final LinearLayout toggleCard = new LinearLayout(act);
        toggleCard.setOrientation(LinearLayout.HORIZONTAL);
        toggleCard.setGravity(Gravity.CENTER_VERTICAL);
        toggleCard.setPadding(Ui.dp(act, 12), Ui.dp(act, 12), Ui.dp(act, 12), Ui.dp(act, 12));

        final LinearLayout checkBox = new LinearLayout(act);
        checkBox.setGravity(Gravity.CENTER);
        final ImageView checkMark = Icons.view(act, Icons.Kind.CHECK, 13, Color.WHITE);
        checkBox.addView(checkMark, new LinearLayout.LayoutParams(Ui.dp(act, 13), Ui.dp(act, 13)));
        toggleCard.addView(checkBox, new LinearLayout.LayoutParams(Ui.dp(act, 22), Ui.dp(act, 22)));

        LinearLayout tCol = new LinearLayout(act);
        tCol.setOrientation(LinearLayout.VERTICAL);
        tCol.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 8), 0);
        tCol.addView(Ui.text(act, "Hapus data penjelajahan saat keluar", 13.0f, Ui.text(act), false));
        final TextView tSub = Ui.text(act, "", 11.5f, Ui.muted(act), false);
        tCol.addView(tSub);
        toggleCard.addView(tCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        final TextView editPill = Ui.text(act, "Pilih", 11.5f, Ui.accent(act), true);
        editPill.setSingleLine(true);
        editPill.setIncludeFontPadding(false);
        editPill.setBackground(Ui.ripple(act, Ui.rounded(Ui.accentSoft(act), 8, act)));
        editPill.setPadding(Ui.dp(act, 10), Ui.dp(act, 5), Ui.dp(act, 10), Ui.dp(act, 5));
        toggleCard.addView(editPill, Ui.wrapParams());

        Button cancelBtn = AppDialog.secondaryButton(act, "Batal");
        final Button exitBtn = AppDialog.primaryButton(act, "Keluar");

        final Runnable paintToggle = () -> {
            boolean on = clearChecked[0];
            int count = Settings.countClearFlags(exitMask[0]);
            tSub.setText(count > 0 ? (count + " kategori dipilih") : "Tidak ada data dipilih");
            toggleCard.setBackground(Ui.ripple(act, on
                    ? Ui.outlined(Ui.withAlpha(danger, 20), Ui.withAlpha(danger, 95), 1, smallR, act)
                    : Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act)));
            checkBox.setBackground(on
                    ? Ui.rounded(danger, 6, act)
                    : Ui.outlined(Color.TRANSPARENT, Ui.muted(act), 1, 6, act));
            checkMark.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            editPill.setVisibility(on ? View.VISIBLE : View.GONE);
            exitBtn.setText(on && count > 0 ? "Hapus & Keluar" : "Keluar");
            exitBtn.setBackground(Ui.ripple(act, Ui.rounded(on ? danger : Ui.accent(act), smallR, act)));
            exitBtn.setTextColor(on ? Color.WHITE : Ui.onAccent(act));
        };
        paintToggle.run();

        toggleCard.setOnClickListener(v -> {
            clearChecked[0] = !clearChecked[0];
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            paintToggle.run();
        });

        sheet.addView(toggleCard, topMarginLp(12));
        sheet.addView(AppDialog.buttonRow(act, cancelBtn, exitBtn));
        final Dialog dlg = AppDialog.show(act, sheet, true);

        editPill.setOnClickListener(v -> AppDialog.browserDataPicker(
                act,
                "Data dihapus saat keluar",
                "Pilih data yang dibersihkan otomatis saat keluar",
                "Simpan",
                exitMask[0],
                false,
                newMask -> {
                    exitMask[0] = newMask;
                    Settings.setBrowserClearOnExitMask(act, newMask);
                    paintToggle.run();
                }));

        cancelBtn.setOnClickListener(v -> dlg.dismiss());
        exitBtn.setOnClickListener(v -> {
            dlg.dismiss();
            int maskToClear = clearChecked[0] ? exitMask[0] : 0;
            if (callbacks != null) {
                callbacks.onExitApp(maskToClear);
            }
        });
    }

    private LinearLayout buildInlineSearchFilter(String hint, final java.util.function.Consumer<String> onQueryChanged) {
        LinearLayout bar = new LinearLayout(act);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, 18, act));
        bar.setPadding(Ui.dp(act, 11), Ui.dp(act, 3), Ui.dp(act, 6), Ui.dp(act, 3));
        bar.addView(Icons.view(act, Icons.Kind.SEARCH, 16, Ui.muted(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));

        final EditText et = new EditText(act);
        et.setHint(hint);
        et.setTextColor(Ui.text(act));
        et.setHintTextColor(Ui.muted(act));
        et.setTextSize(Ui.sp(act, 13.5f));
        et.setSingleLine(true);
        et.setBackground(null);
        et.setPadding(Ui.dp(act, 8), Ui.dp(act, 7), Ui.dp(act, 6), Ui.dp(act, 7));
        bar.addView(et, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        final LinearLayout clearBtn = Ui.iconButton(act, Icons.Kind.CLOSE, 13, Ui.muted(act), Color.TRANSPARENT, 12);
        clearBtn.setVisibility(View.GONE);
        clearBtn.setOnClickListener(v -> et.setText(""));
        bar.addView(clearBtn, new LinearLayout.LayoutParams(Ui.dp(act, 28), Ui.dp(act, 28)));

        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                String txt = s != null ? s.toString() : "";
                clearBtn.setVisibility(txt.isEmpty() ? View.GONE : View.VISIBLE);
                if (onQueryChanged != null) onQueryChanged.accept(txt);
            }
        });
        return bar;
    }

    /**
     * Unified In-Browser Search Hub (v5.0+):
     * Instantly searches across Open Tabs, Homepage Shortcuts/Folders, Bookmarks, History,
     * plus 1-tap "Find on current page" and "Search on web".
     */
    private void showBrowserSearchSheet() {
        final BrowserEngine.BrowserTab cur = engine.activeTab();
        final boolean hasPage = cur != null && !cur.isHomePage() && !cur.isShowingHome();
        final List<BrowserEngine.BrowserTab> allTabs = engine.tabs();
        final BrowserStore bStore = BrowserStore.get(act);
        final List<BrowserStore.HomeNode> allNodes = bStore.homeNodes();
        final List<BrowserStore.Entry> allBm = bStore.bookmarks();
        final List<BrowserStore.Entry> allHist = bStore.history();

        LinearLayout sheet = AppDialog.sheet(act, "Cari di Browser",
                "Tab terbuka, pintasan, bookmark, riwayat, teks halaman & web");
        final Dialog[] dlgRef = new Dialog[1];
        final int smallR = Ui.smallRadius(act);

        final LinearLayout resultsBox = new LinearLayout(act);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        resultsBox.setPadding(0, Ui.dp(act, 8), 0, 0);

        final java.util.function.Consumer<String> renderResults = rawQ -> {
            resultsBox.removeAllViews();
            String q = rawQ != null ? rawQ.trim() : "";
            String qLow = q.toLowerCase(Locale.US);

            if (!q.isEmpty()) {
                // Quick Action 1: Find in active page
                if (hasPage) {
                    addSheetAction(resultsBox, Icons.Kind.SEARCH,
                            "Cari \"" + q + "\" di halaman ini",
                            "Sorot kata di halaman web aktif", () -> {
                                if (dlgRef[0] != null) dlgRef[0].dismiss();
                                openFindBar(q);
                            });
                }
                // Quick Action 2: Search web with active engine
                String eng = Settings.browserSearchEngine(act);
                addSheetAction(resultsBox, Icons.Kind.GLOBE,
                        "Cari \"" + q + "\" di " + eng,
                        "Buka pencarian langsung di tab aktif", () -> {
                            if (dlgRef[0] != null) dlgRef[0].dismiss();
                            engine.loadUrlInActiveTab(q);
                        });
            } else if (hasPage) {
                addSheetAction(resultsBox, Icons.Kind.SEARCH,
                        "Cari teks di halaman aktif",
                        "Buka bilah pencarian kata pada halaman ini", () -> {
                            if (dlgRef[0] != null) dlgRef[0].dismiss();
                            openFindBar();
                        });
            }

            int matchCount = 0;

            // 1. Open Tabs
            List<Integer> matchedTabs = new ArrayList<>();
            for (int i = 0; i < allTabs.size(); i++) {
                BrowserEngine.BrowserTab t = allTabs.get(i);
                if (t.isHomePage() && qLow.isEmpty()) continue;
                String hay = (t.displayTitle() + " " + (t.url != null ? t.url : "")).toLowerCase(Locale.US);
                if (qLow.isEmpty() || hay.contains(qLow)) {
                    matchedTabs.add(i);
                    if (matchedTabs.size() >= (qLow.isEmpty() ? 3 : 5)) break;
                }
            }
            if (!matchedTabs.isEmpty()) {
                TextView th = Ui.text(act, "TAB TERBUKA", 10.5f, Ui.muted(act), true);
                th.setPadding(Ui.dp(act, 2), Ui.dp(act, 10), 0, Ui.dp(act, 4));
                resultsBox.addView(th);
                for (final int tIdx : matchedTabs) {
                    final BrowserEngine.BrowserTab t = allTabs.get(tIdx);
                    addSheetAction(resultsBox, t.isPrivate ? Icons.Kind.INCOGNITO : Icons.Kind.TABS,
                            t.displayTitle(),
                            t.isHomePage() ? "Beranda" : BrowserStore.normalizeHost(t.url), () -> {
                                if (dlgRef[0] != null) dlgRef[0].dismiss();
                                t.showingHomeOverlay = false;
                                engine.selectTab(tIdx);
                            });
                    matchCount++;
                }
            }

            // 2. Homepage Shortcuts & Folder Children
            List<BrowserStore.Shortcut> matchedSc = new ArrayList<>();
            for (BrowserStore.HomeNode n : allNodes) {
                if (n.isFolder) {
                    for (BrowserStore.Shortcut sc : n.children) {
                        String hay = (sc.title + " " + sc.url + " " + n.title).toLowerCase(Locale.US);
                        if (!qLow.isEmpty() && hay.contains(qLow)) {
                            matchedSc.add(sc);
                        }
                    }
                } else {
                    String hay = (n.title + " " + n.url).toLowerCase(Locale.US);
                    if (qLow.isEmpty() || hay.contains(qLow)) {
                        matchedSc.add(new BrowserStore.Shortcut(n.id, n.title, n.url));
                    }
                }
                if (matchedSc.size() >= (qLow.isEmpty() ? 4 : 6)) break;
            }
            if (!matchedSc.isEmpty()) {
                TextView sh = Ui.text(act, "PINTASAN BERANDA", 10.5f, Ui.muted(act), true);
                sh.setPadding(Ui.dp(act, 2), Ui.dp(act, 10), 0, Ui.dp(act, 4));
                resultsBox.addView(sh);
                for (final BrowserStore.Shortcut sc : matchedSc) {
                    addSheetAction(resultsBox, Icons.Kind.HOME, sc.title, BrowserStore.normalizeHost(sc.url), () -> {
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        engine.loadUrlInActiveTab(sc.url);
                    });
                    matchCount++;
                }
            }

            // 3. Bookmarks
            if (!qLow.isEmpty()) {
                List<BrowserStore.Entry> matchedBm = new ArrayList<>();
                for (BrowserStore.Entry e : allBm) {
                    if (matchesEntry(e, qLow)) {
                        matchedBm.add(e);
                        if (matchedBm.size() >= 6) break;
                    }
                }
                if (!matchedBm.isEmpty()) {
                    TextView bh = Ui.text(act, "BOOKMARK", 10.5f, Ui.muted(act), true);
                    bh.setPadding(Ui.dp(act, 2), Ui.dp(act, 10), 0, Ui.dp(act, 4));
                    resultsBox.addView(bh);
                    for (final BrowserStore.Entry e : matchedBm) {
                        addSheetAction(resultsBox, Icons.Kind.BOOKMARK_FILLED, e.title,
                                BrowserStore.normalizeHost(e.url), () -> {
                                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                                    engine.loadUrlInActiveTab(e.url);
                                });
                        matchCount++;
                    }
                }

                // 4. History
                List<BrowserStore.Entry> matchedHi = new ArrayList<>();
                for (BrowserStore.Entry e : allHist) {
                    if (matchesEntry(e, qLow)) {
                        matchedHi.add(e);
                        if (matchedHi.size() >= 8) break;
                    }
                }
                if (!matchedHi.isEmpty()) {
                    TextView hh = Ui.text(act, "RIWAYAT", 10.5f, Ui.muted(act), true);
                    hh.setPadding(Ui.dp(act, 2), Ui.dp(act, 10), 0, Ui.dp(act, 4));
                    resultsBox.addView(hh);
                    for (final BrowserStore.Entry e : matchedHi) {
                        addSheetAction(resultsBox, Icons.Kind.HISTORY, e.title,
                                BrowserStore.normalizeHost(e.url), () -> {
                                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                                    engine.loadUrlInActiveTab(e.url);
                                });
                        matchCount++;
                    }
                }
            }

            if (matchCount == 0 && !qLow.isEmpty()) {
                TextView none = Ui.text(act, "Tidak ada kecocokan lokal — gunakan tombol Cari di atas.",
                        12.0f, Ui.muted(act), false);
                none.setPadding(Ui.dp(act, 4), Ui.dp(act, 10), 0, Ui.dp(act, 4));
                resultsBox.addView(none);
            }
        };

        LinearLayout searchBar = buildInlineSearchFilter("Ketik kata kunci, situs, tab, atau bookmark...", renderResults);
        sheet.addView(searchBar, topMarginLp(10));
        renderResults.accept("");
        sheet.addView(resultsBox);

        Button close = AppDialog.secondaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private void showBookmarksSheet() {
        final List<BrowserStore.Entry> list = BrowserStore.get(act).bookmarks();
        LinearLayout sheet = AppDialog.sheet(act, "Bookmark", list.size() + " tersimpan");
        final Dialog[] dlgRef = new Dialog[1];

        if (list.isEmpty()) {
            TextView empty = Ui.text(act, "Belum ada bookmark", 13.0f, Ui.muted(act), false);
            empty.setPadding(0, Ui.dp(act, 14), 0, Ui.dp(act, 6));
            sheet.addView(empty);
        } else {
            final LinearLayout box = new LinearLayout(act);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(0, Ui.dp(act, 8), 0, 0);
            final int smallR = Ui.smallRadius(act);

            final java.util.function.Consumer<String> renderBm = q -> {
                box.removeAllViews();
                String qLow = q != null ? q.trim().toLowerCase(Locale.US) : "";
                int shown = 0;
                for (final BrowserStore.Entry e : list) {
                    if (!qLow.isEmpty() && !matchesEntry(e, qLow)) continue;
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setBackground(Ui.ripple(act, Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act)));
                    row.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 10));
                    row.addView(Icons.view(act, Icons.Kind.BOOKMARK_FILLED, 16, Ui.accent(act)),
                            new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));
                    LinearLayout col = new LinearLayout(act);
                    col.setOrientation(LinearLayout.VERTICAL);
                    col.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 6), 0);
                    TextView t = Ui.text(act, e.title, 13.5f, Ui.text(act), false);
                    t.setSingleLine(true);
                    t.setEllipsize(TextUtils.TruncateAt.END);
                    col.addView(t);
                    TextView u = Ui.text(act, BrowserStore.normalizeHost(e.url), 11.5f, Ui.muted(act), false);
                    u.setSingleLine(true);
                    col.addView(u);
                    row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                    LinearLayout del = Ui.iconButton(act, Icons.Kind.DELETE, 15, Ui.danger(act), Color.TRANSPARENT, 8);
                    del.setOnClickListener(v -> {
                        BrowserStore.get(act).removeBookmark(e.url);
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        syncUi();
                        showBookmarksSheet();
                    });
                    row.addView(del, new LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32)));
                    row.setOnClickListener(v -> {
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        engine.loadUrlInActiveTab(e.url);
                    });
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = Ui.dp(act, 7);
                    box.addView(row, rlp);
                    shown++;
                }
                if (shown == 0) {
                    TextView emp = Ui.text(act, "Tidak ada bookmark yang cocok", 12.5f, Ui.muted(act), false);
                    emp.setPadding(Ui.dp(act, 4), Ui.dp(act, 8), 0, Ui.dp(act, 8));
                    box.addView(emp);
                }
            };

            sheet.addView(buildInlineSearchFilter("Cari bookmark...", renderBm), topMarginLp(10));
            renderBm.accept("");
            sheet.addView(box);
        }

        Button close = AppDialog.secondaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private void showHistorySheet() {
        final List<BrowserStore.Entry> list = BrowserStore.get(act).history();
        LinearLayout sheet = AppDialog.sheet(act, "Riwayat", list.size() + " halaman");
        final Dialog[] dlgRef = new Dialog[1];

        if (list.isEmpty()) {
            TextView empty = Ui.text(act, "Belum ada riwayat", 13.0f, Ui.muted(act), false);
            empty.setPadding(0, Ui.dp(act, 14), 0, Ui.dp(act, 6));
            sheet.addView(empty);
        } else {
            final LinearLayout box = new LinearLayout(act);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(0, Ui.dp(act, 8), 0, 0);
            final int smallR = Ui.smallRadius(act);

            final java.util.function.Consumer<String> renderHist = q -> {
                box.removeAllViews();
                String qLow = q != null ? q.trim().toLowerCase(Locale.US) : "";
                int shown = 0;
                int max = qLow.isEmpty() ? 35 : 60;
                for (int i = 0; i < list.size() && shown < max; i++) {
                    final BrowserStore.Entry e = list.get(i);
                    if (!qLow.isEmpty() && !matchesEntry(e, qLow)) continue;
                    LinearLayout row = new LinearLayout(act);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setBackground(Ui.ripple(act, Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act)));
                    row.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 12), Ui.dp(act, 10));
                    row.addView(Icons.view(act, Icons.Kind.GLOBE, 16, Ui.muted(act)),
                            new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));
                    LinearLayout col = new LinearLayout(act);
                    col.setOrientation(LinearLayout.VERTICAL);
                    col.setPadding(Ui.dp(act, 10), 0, 0, 0);
                    TextView t = Ui.text(act, e.title, 13.5f, Ui.text(act), false);
                    t.setSingleLine(true);
                    t.setEllipsize(TextUtils.TruncateAt.END);
                    col.addView(t);
                    String meta = BrowserStore.normalizeHost(e.url)
                            + (e.timestamp > 0 ? (" · " + Fmt.dateTimeShort(e.timestamp)) : "");
                    TextView u = Ui.text(act, meta, 11.0f, Ui.muted(act), false);
                    u.setSingleLine(true);
                    col.addView(u);
                    row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
                    row.setOnClickListener(v -> {
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        engine.loadUrlInActiveTab(e.url);
                    });
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = Ui.dp(act, 7);
                    box.addView(row, rlp);
                    shown++;
                }
                if (shown == 0) {
                    TextView emp = Ui.text(act, "Tidak ada riwayat yang cocok", 12.5f, Ui.muted(act), false);
                    emp.setPadding(Ui.dp(act, 4), Ui.dp(act, 8), 0, Ui.dp(act, 8));
                    box.addView(emp);
                }
            };

            sheet.addView(buildInlineSearchFilter("Cari riwayat kunjungan...", renderHist), topMarginLp(10));
            renderHist.accept("");
            sheet.addView(box);
        }

        Button clear = AppDialog.secondaryButton(act, "Hapus riwayat");
        Button close = AppDialog.primaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, list.isEmpty() ? null : clear, close));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        clear.setOnClickListener(v -> {
            BrowserStore.get(act).clearHistory();
            dlgRef[0].dismiss();
            syncUi();
            toast("Riwayat dibersihkan");
        });
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private void showBlockedLogSheet() {
        List<BrowserEngine.BlockedPopup> log = engine.globalBlockedLog();
        LinearLayout sheet = AppDialog.sheet(act, "Munculan diblokir", log.size() + " tercatat sesi ini");
        final Dialog[] dlgRef = new Dialog[1];

        if (log.isEmpty()) {
            TextView empty = Ui.text(act, "Belum ada munculan yang diblokir", 13.0f, Ui.muted(act), false);
            empty.setPadding(0, Ui.dp(act, 14), 0, Ui.dp(act, 6));
            sheet.addView(empty);
        } else {
            LinearLayout box = new LinearLayout(act);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(0, Ui.dp(act, 10), 0, 0);
            int smallR = Ui.smallRadius(act);
            int max = Math.min(25, log.size());
            for (int i = 0; i < max; i++) {
                final BrowserEngine.BlockedPopup p = log.get(i);
                LinearLayout row = new LinearLayout(act);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(Ui.ripple(act, Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act)));
                row.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 10));
                row.addView(Icons.view(act, Icons.Kind.BLOCK, 16, Ui.danger(act)),
                        new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));
                LinearLayout col = new LinearLayout(act);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 6), 0);
                TextView h = Ui.text(act, p.host, 13.5f, Ui.text(act), true);
                h.setSingleLine(true);
                col.addView(h);
                TextView u = Ui.text(act, Fmt.dateTimeShort(p.timestamp) + " · " + p.url, 11.0f, Ui.muted(act), false);
                u.setSingleLine(true);
                u.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(u);
                row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

                LinearLayout openBtn = Ui.iconButton(act, Icons.Kind.OPEN_TAB, 17, Ui.accent(act), Color.TRANSPARENT, 8);
                openBtn.setOnClickListener(v -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    engine.allowUrlTemporarily(p.url);
                    BrowserEngine.BrowserTab cur = engine.activeTab();
                    engine.createTab(p.url, cur != null && cur.isPrivate, true);
                });
                row.addView(openBtn, new LinearLayout.LayoutParams(Ui.dp(act, 34), Ui.dp(act, 34)));
                row.setOnClickListener(v -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    showBlockedPopupActionSheet(p);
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

    private void handleDeepImageHold(BrowserEngine.DeepImageHit hit) {
        if (detached || hit == null) return;
        BrowserEngine.BrowserTab cur = engine.activeTab();
        if (cur == null || cur.isShowingHome()) return;

        long now = System.currentTimeMillis();
        // If an image context sheet already opened moments ago via native GeckoView, skip duplicate
        if (activeContextIsImage && activeContextDlg != null && activeContextDlg.isShowing()
                && (now - lastImageSheetAt) < 900L) {
            return;
        }
        // If native GeckoView opened a link-only sheet because an <a> overlay covered an <img>, replace it!
        if (!activeContextIsImage && activeContextDlg != null && activeContextDlg.isShowing()
                && (now - lastLinkSheetAt) < 850L) {
            try {
                activeContextDlg.dismiss();
            } catch (Exception ignored) {
            }
            activeContextDlg = null;
        }
        webArea.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        showImageOptionsSheet(hit.srcUrl, hit.hdUrl, hit.tag, hit.linkUrl, hit.width, hit.height);
    }

    private void showImageOptionsSheet(final String rawSrc, final String domHdUrl, final String domTag,
                                       final String rawLink, int domW, int domH) {
        final String srcUri = rawSrc != null ? rawSrc.trim() : "";
        final String linkUri = rawLink != null ? rawLink.trim() : "";
        if (srcUri.isEmpty() && (domHdUrl == null || domHdUrl.isEmpty())) return;

        final BrowserEngine.BrowserTab cur = engine.activeTab();
        BrowserEngine.SniffedImage domMatch = engine.findHdMatchForSrc(cur, srcUri);
        ImageHdResolver.Resolved res = ImageHdResolver.resolve(
                (domHdUrl != null && !domHdUrl.isEmpty()) ? domHdUrl : srcUri, linkUri);

        final String bestImgUrl;
        final String badgeTag;
        if (domHdUrl != null && !domHdUrl.isEmpty() && !domHdUrl.equals(srcUri)
                && ("ORI".equals(domTag) || "HD".equals(domTag) || "SRCSET".equals(domTag))) {
            bestImgUrl = res.hdUrl;
            badgeTag = "ORI".equals(domTag) ? "ORI" : (res.upgraded ? res.tag : domTag);
        } else if (domMatch != null && ("ORI".equals(domMatch.tag) || "HD".equals(domMatch.tag) || "SRCSET".equals(domMatch.tag))) {
            bestImgUrl = domMatch.url;
            badgeTag = domMatch.qualityBadge();
        } else {
            bestImgUrl = res.hdUrl;
            badgeTag = res.upgraded ? res.tag : ImageHdResolver.extFromUrlOrMime(bestImgUrl, null).toUpperCase(Locale.US);
        }
        final boolean hasUpgrade = !bestImgUrl.equals(srcUri) && !srcUri.isEmpty() && !srcUri.startsWith("data:");
        final int w = domW > 0 ? domW : (domMatch != null ? domMatch.width : 0);
        final int h = domH > 0 ? domH : (domMatch != null ? domMatch.height : 0);

        final Dialog[] dlgRef = new Dialog[1];
        LinearLayout sheet = AppDialog.sheet(act, "Opsi gambar",
                bestImgUrl.startsWith("data:image/") ? "Gambar tertanam (Base64)" : BrowserStore.normalizeHost(bestImgUrl));

        // Live thumbnail preview banner (uses disk cache & 1.25 MB cap)
        String previewSrc = srcUri.startsWith("http") ? srcUri : (bestImgUrl.startsWith("http") ? bestImgUrl : "");
        if (!previewSrc.isEmpty()) {
            LinearLayout prevCard = new LinearLayout(act);
            prevCard.setOrientation(LinearLayout.HORIZONTAL);
            prevCard.setGravity(Gravity.CENTER_VERTICAL);
            prevCard.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, Ui.smallRadius(act), act));
            prevCard.setPadding(Ui.dp(act, 10), Ui.dp(act, 10), Ui.dp(act, 12), Ui.dp(act, 10));

            FrameLayout tBox = new FrameLayout(act);
            tBox.setBackground(Ui.rounded(Ui.card(act), 8, act));
            tBox.setClipToOutline(true);
            ImageView ph = Icons.view(act, Icons.Kind.IMAGE, 24, Ui.muted(act));
            FrameLayout.LayoutParams phLp = new FrameLayout.LayoutParams(Ui.dp(act, 24), Ui.dp(act, 24));
            phLp.gravity = Gravity.CENTER;
            tBox.addView(ph, phLp);
            ImageView pv = new ImageView(act);
            pv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pv.setVisibility(View.GONE);
            tBox.addView(pv, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            Map<String, String> pHdrs = new LinkedHashMap<>();
            if (cur != null && cur.url != null && cur.url.startsWith("http")) pHdrs.put("Referer", cur.url);
            FaviconCache.loadMediaThumbnail(act, previewSrc, previewSrc, false, false, false, pHdrs, bmp -> {
                if (bmp != null && !detached) {
                    pv.setImageBitmap(bmp);
                    pv.setVisibility(View.VISIBLE);
                    ph.setVisibility(View.GONE);
                }
            });
            prevCard.addView(tBox, new LinearLayout.LayoutParams(Ui.dp(act, 56), Ui.dp(act, 56)));

            LinearLayout pCol = new LinearLayout(act);
            pCol.setOrientation(LinearLayout.VERTICAL);
            pCol.setPadding(Ui.dp(act, 12), 0, 0, 0);
            pCol.addView(Ui.text(act, hasUpgrade ? ("Versi " + badgeTag + " terdeteksi") : "Gambar asli",
                    13.5f, Ui.text(act), true));
            String metaTxt = (w > 0 && h > 0)
                    ? (w + "x" + h + " · " + badgeTag)
                    : ("Format " + ImageHdResolver.extFromUrlOrMime(bestImgUrl, null).toUpperCase(Locale.US));
            pCol.addView(Ui.text(act, metaTxt, 11.5f, Ui.accent(act), false));
            prevCard.addView(pCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            sheet.addView(prevCard, topMarginLp(10));
        }

        addSheetAction(sheet, Icons.Kind.DOWNLOAD,
                hasUpgrade ? ("Unduh gambar " + badgeTag + " / Asli") : "Unduh gambar (VZDM+)",
                hasUpgrade ? "Resolusi tertinggi yang terdeteksi" : "Simpan langsung sebagai gambar", () -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    if (bestImgUrl.startsWith("data:image/")) {
                        String saved = ImageHdResolver.saveDataUriImage(act, bestImgUrl);
                        toast(saved != null ? ("Disimpan: " + saved) : "Gagal menyimpan gambar");
                    } else {
                        downloadImageWithHeaders(bestImgUrl, null, domMatch != null ? domMatch.headers : null);
                    }
                });

        if (hasUpgrade) {
            addSheetAction(sheet, Icons.Kind.IMAGE, "Unduh gambar ukuran tampil",
                    "Gunakan jika tautan HD tidak tersedia", () -> {
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        downloadImageWithHeaders(srcUri, null, null);
                    });
        }

        addSheetAction(sheet, Icons.Kind.IMAGE, "Deteksi semua gambar HD di halaman",
                "Buka galeri gambar HD / Ori", () -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    showMediaSnifferSheet(true);
                });

        if (bestImgUrl.startsWith("http")) {
            addSheetAction(sheet, Icons.Kind.OPEN_TAB, "Buka gambar di tab baru", null, () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                openUrlInNewTab(bestImgUrl, false);
            });
            addSheetAction(sheet, Icons.Kind.COPY, "Salin URL gambar", null, () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                copyText(bestImgUrl);
            });
        }

        if (!linkUri.isEmpty() && !linkUri.equals(bestImgUrl) && !ImageHdResolver.looksLikeImageUrl(linkUri)) {
            TextView linkHdr = Ui.text(act, "TAUTAN HALAMAN", 10.5f, Ui.muted(act), true);
            linkHdr.setPadding(Ui.dp(act, 2), Ui.dp(act, 12), 0, Ui.dp(act, 2));
            sheet.addView(linkHdr);

            addSheetAction(sheet, Icons.Kind.OPEN_TAB, "Buka tautan di tab baru",
                    BrowserStore.normalizeHost(linkUri), () -> {
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                        openUrlInNewTab(linkUri, false);
                    });
            addSheetAction(sheet, Icons.Kind.COPY, "Salin tautan halaman", null, () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                copyText(linkUri);
            });
        }

        Button close = AppDialog.secondaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        activeContextDlg = dlgRef[0];
        activeContextIsImage = true;
        lastImageSheetAt = System.currentTimeMillis();
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private void showContextMenuSheet(GeckoSession.ContentDelegate.ContextElement el) {
        final String srcUri = el.srcUri != null ? el.srcUri.trim() : "";
        final String linkUri = el.linkUri != null ? el.linkUri.trim() : "";
        final boolean isImage = !srcUri.isEmpty()
                && (el.type == GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE
                || ImageHdResolver.looksLikeImageUrl(srcUri)
                || srcUri.startsWith("data:image/"));
        final boolean isVideoOrAudio = !srcUri.isEmpty()
                && (el.type == GeckoSession.ContentDelegate.ContextElement.TYPE_VIDEO
                || el.type == GeckoSession.ContentDelegate.ContextElement.TYPE_AUDIO);

        long now = System.currentTimeMillis();
        if (isImage) {
            if (activeContextIsImage && activeContextDlg != null && activeContextDlg.isShowing()
                    && (now - lastImageSheetAt) < 900L) {
                return;
            }
            showImageOptionsSheet(srcUri, null, null, linkUri, 0, 0);
            return;
        }

        // If deep image detector already penetrated an overlay over an image moments ago, don't override with link-only menu
        if (!isVideoOrAudio && activeContextIsImage && activeContextDlg != null && activeContextDlg.isShowing()
                && (now - lastImageSheetAt) < 900L) {
            return;
        }

        final Dialog[] dlgRef = new Dialog[1];

        // Standard Link / Video / Audio Context Menu
        String title = !linkUri.isEmpty() ? linkUri : srcUri;
        LinearLayout sheet = AppDialog.sheet(act, isVideoOrAudio ? "Opsi media" : "Opsi tautan", title);

        if (isVideoOrAudio) {
            addSheetAction(sheet, Icons.Kind.VIDEO, "Putar di VZDM Player", null, () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                BrowserEngine.SniffedMedia sm = new BrowserEngine.SniffedMedia(
                        srcUri, "", -1L, HttpCore.fileNameFromUrl(srcUri),
                        HlsPlaylist.isHlsUrl(srcUri), new LinkedHashMap<>(), System.currentTimeMillis());
                launchVzdmPlayer(sm);
            });
            addSheetAction(sheet, Icons.Kind.DOWNLOAD, "Unduh media (VZDM+)", null, () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                downloadWithTabHeaders(srcUri);
            });
            addSheetAction(sheet, Icons.Kind.OPEN_TAB, "Buka media di tab baru", null, () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                openUrlInNewTab(srcUri, false);
            });
            addSheetAction(sheet, Icons.Kind.COPY, "Salin URL media", null, () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                copyText(srcUri);
            });
        }

        if (!linkUri.isEmpty()) {
            addSheetAction(sheet, Icons.Kind.OPEN_TAB, "Buka di tab baru", null, () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                openUrlInNewTab(linkUri, false);
            });
            addSheetAction(sheet, Icons.Kind.INCOGNITO, "Buka di tab privat", null, () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                openUrlInNewTab(linkUri, true);
            });
            addSheetAction(sheet, Icons.Kind.DOWNLOAD, "Unduh tautan dengan VZDM+", null, () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                downloadWithTabHeaders(linkUri);
            });
            addSheetAction(sheet, Icons.Kind.COPY, "Salin tautan", null, () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                copyText(linkUri);
            });
            addSheetAction(sheet, Icons.Kind.LINK, "Pilihan salin lengkap", "Alamat penuh, bersih, atau domain saja", () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                showCopyLinkSheet(linkUri, "");
            });
            List<ExternalAppHelper.AppTarget> linkApps = (linkUri.startsWith("http://") || linkUri.startsWith("https://"))
                    ? ExternalAppHelper.findAppsForUrl(act, linkUri, null)
                    : ExternalAppHelper.findAppsForUrl(act, "", linkUri);
            if (!linkApps.isEmpty()) {
                final ExternalAppHelper.AppTarget primaryApp = linkApps.get(0);
                String appTitle = linkApps.size() == 1
                        ? ("Buka di " + primaryApp.label)
                        : ("Buka di aplikasi (" + linkApps.size() + " tersedia)");
                addSheetAction(sheet, Icons.Kind.EXTERNAL_APP, appTitle,
                        BrowserStore.normalizeHost(linkUri), () -> {
                            if (dlgRef[0] != null) dlgRef[0].dismiss();
                            if (linkApps.size() == 1) {
                                if (!ExternalAppHelper.launchTarget(act, primaryApp)) {
                                    toast("Gagal membuka " + primaryApp.label);
                                }
                            } else {
                                showExternalAppsPickerSheet(linkApps);
                            }
                        });
            }
        }

        Button close = AppDialog.secondaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        activeContextDlg = dlgRef[0];
        activeContextIsImage = false;
        lastLinkSheetAt = System.currentTimeMillis();
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private void downloadImageWithHeaders(String url, String suggestedName, Map<String, String> extraHeaders) {
        if (url == null || url.isEmpty()) return;
        final Map<String, String> hdrs = new LinkedHashMap<>();
        if (extraHeaders != null) hdrs.putAll(extraHeaders);
        BrowserEngine.BrowserTab cur = engine.activeTab();
        if (!hdrs.containsKey("Referer") && cur != null && cur.url != null && cur.url.startsWith("http")) {
            hdrs.put("Referer", cur.url);
        }
        hdrs.put("User-Agent", engine.userAgentForTab(cur));
        hdrs.put("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8");

        String resolvedName = suggestedName;
        if (resolvedName == null || resolvedName.trim().isEmpty()) {
            String fn = HttpCore.fileNameFromUrl(url);
            String ext = ImageHdResolver.extFromUrlOrMime(url, null);
            if (fn == null || fn.isEmpty() || fn.toLowerCase(Locale.US).endsWith(".html")
                    || fn.toLowerCase(Locale.US).endsWith(".php")) {
                fn = "gambar_" + (Math.abs(url.hashCode()) % 100000) + "." + ext;
            } else if (!fn.contains(".")) {
                fn = fn + "." + ext;
            }
            resolvedName = fn;
        }
        final String finalName = resolvedName;

        engine.fetchCookiesForUrl(url, cookie -> {
            if (cookie != null && !cookie.isEmpty()) {
                hdrs.put("Cookie", cookie);
            }
            if (callbacks != null) {
                callbacks.onRequestDownload(url, finalName, hdrs);
            }
        });
    }

    private void downloadWithTabHeaders(String url) {
        final Map<String, String> hdrs = new LinkedHashMap<>();
        BrowserEngine.BrowserTab cur = engine.activeTab();
        if (cur != null && cur.url != null && cur.url.startsWith("http")) {
            hdrs.put("Referer", cur.url);
        }
        hdrs.put("User-Agent", engine.userAgentForTab(cur));
        engine.fetchCookiesForUrl(url, cookie -> {
            if (cookie != null && !cookie.isEmpty()) {
                hdrs.put("Cookie", cookie);
            }
            if (callbacks != null) {
                callbacks.onRequestDownload(url, null, hdrs);
            }
        });
    }

    public void openUblockDashboard() {
        engine.openUblockDashboardWhenReady(this::toast);
    }

    // === Find in Page ===

    private void openFindBar() {
        openFindBar("");
    }

    private void openFindBar(String initialQuery) {
        findBar.setVisibility(View.VISIBLE);
        String q = initialQuery != null ? initialQuery : "";
        findInput.setText(q);
        findInput.setSelection(q.length());
        findCountTv.setText("");
        findInput.requestFocus();
        if (!q.isEmpty()) {
            runFind(q, 0);
        }
    }

    private void closeFindBar() {
        findBar.setVisibility(View.GONE);
        hideKeyboard(findInput);
        BrowserEngine.BrowserTab cur = engine.activeTab();
        if (cur != null) {
            cur.session.getFinder().clear();
        }
    }

    private void runFind(String query, int flags) {
        BrowserEngine.BrowserTab cur = engine.activeTab();
        if (cur == null) return;
        if (query == null || query.isEmpty()) {
            cur.session.getFinder().clear();
            findCountTv.setText("");
            return;
        }
        cur.session.getFinder().find(query, flags).accept(res -> {
            main.post(() -> {
                if (res != null && res.total > 0) {
                    findCountTv.setText(res.current + "/" + res.total);
                } else {
                    findCountTv.setText("0/0");
                }
            });
        });
    }

    // === Helpers ===

    private void addSheetAction(LinearLayout parent, Icons.Kind icon, String title, String subtitle, Runnable action) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.ripple(act, Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, Ui.smallRadius(act), act)));
        row.setPadding(Ui.dp(act, 13), Ui.dp(act, 11), Ui.dp(act, 12), Ui.dp(act, 11));

        row.addView(Icons.view(act, icon, 18, Ui.accent(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 18), Ui.dp(act, 18)));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(act, 12), 0, Ui.dp(act, 8), 0);
        col.addView(Ui.text(act, title, 14.0f, Ui.text(act), false));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = Ui.text(act, subtitle, 11.5f, Ui.muted(act), false);
            sub.setSingleLine(true);
            sub.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(sub);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        row.addView(Icons.view(act, Icons.Kind.CHEVRON_RIGHT, 15, Ui.muted(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 15), Ui.dp(act, 15)));
        row.setOnClickListener(v -> action.run());

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(act, 7);
        parent.addView(row, lp);
    }

    // === External App Detection Banner, Menu Card & Picker ===

    private void showExternalAppBanner(List<ExternalAppHelper.AppTarget> targets, String pageUrl, boolean fromCustomScheme) {
        if (detached || targets == null || targets.isEmpty()) return;
        BrowserEngine.BrowserTab cur = engine.activeTab();
        if (cur == null || cur.isShowingHome() || cur.isFullscreen || urlInput.hasFocus()) return;

        this.activeExtTargets = targets;
        ExternalAppHelper.AppTarget primary = targets.get(0);
        String appName = (primary.label != null && !primary.label.isEmpty())
                ? primary.label : "aplikasi eksternal";
        String title = targets.size() == 1
                ? ("Buka di " + appName + "?")
                : ("Buka di " + appName + " (+" + (targets.size() - 1) + ")?");
        this.extAppBannerTitleTv.setText(title);
        if (fromCustomScheme) {
            this.extAppBannerSubTv.setText("Tautan aplikasi ditahan agar tidak pindah tiba-tiba");
        } else {
            String host = BrowserStore.normalizeHost(pageUrl);
            this.extAppBannerSubTv.setText(!host.isEmpty()
                    ? ("Aplikasi terdeteksi untuk " + host + " · Ketuk Buka")
                    : "Aplikasi terpasang terdeteksi · Ketuk untuk buka");
        }
        this.extAppBannerOpenPill.setText(targets.size() == 1 ? "Buka" : "Pilih");
        if (primary.icon != null) {
            this.extAppBannerIcon.setImageDrawable(primary.icon);
        } else {
            this.extAppBannerIcon.setImageDrawable(Icons.of(act, Icons.Kind.EXTERNAL_APP, 22, Ui.accent(act)));
        }

        main.removeCallbacks(hideExtAppBannerTask);
        updatePopupBannerPosition();
        extAppBanner.animate().cancel();
        if (extAppBanner.getVisibility() != View.VISIBLE) {
            extAppBanner.setVisibility(View.VISIBLE);
            extAppBanner.setAlpha(0f);
            extAppBanner.setTranslationY(Ui.dp(act, 20));
            extAppBanner.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(190L)
                    .setInterpolator(new DecelerateInterpolator(2.0f))
                    .start();
        } else {
            extAppBanner.setAlpha(1f);
            extAppBanner.setTranslationY(0f);
        }
        main.postDelayed(hideExtAppBannerTask, 7500L);
    }

    private void hideExternalAppBanner() {
        main.removeCallbacks(hideExtAppBannerTask);
        if (extAppBanner == null || extAppBanner.getVisibility() != View.VISIBLE) return;
        extAppBanner.animate()
                .alpha(0f)
                .translationY(Ui.dp(act, 16))
                .setDuration(150L)
                .withEndAction(() -> {
                    extAppBanner.setVisibility(View.GONE);
                    extAppBanner.setTranslationY(0f);
                    activeExtTargets = null;
                })
                .start();
    }

    private LinearLayout buildExternalAppMenuCard(final List<ExternalAppHelper.AppTarget> apps,
                                                  final String pageUrl, final Dialog[] dlgRef) {
        final ExternalAppHelper.AppTarget primary = apps.get(0);
        int smallR = Ui.smallRadius(act);

        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setBackground(Ui.ripple(act, Ui.outlined(Ui.cardAlt(act), Ui.accent(act), 1, smallR, act)));
        card.setPadding(Ui.dp(act, 11), Ui.dp(act, 10), Ui.dp(act, 10), Ui.dp(act, 10));

        ImageView iconIv = new ImageView(act);
        iconIv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (primary.icon != null) {
            iconIv.setImageDrawable(primary.icon);
        } else {
            iconIv.setImageDrawable(Icons.of(act, Icons.Kind.EXTERNAL_APP, 22, Ui.accent(act)));
        }
        card.addView(iconIv, new LinearLayout.LayoutParams(Ui.dp(act, 28), Ui.dp(act, 28)));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(act, 10), 0, Ui.dp(act, 8), 0);
        String title = apps.size() == 1
                ? ("Buka dengan " + primary.label)
                : ("Buka dengan " + primary.label + " (+" + (apps.size() - 1) + ")");
        TextView ttlTv = Ui.text(act, title, 13.5f, Ui.text(act), true);
        ttlTv.setSingleLine(true);
        ttlTv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(ttlTv);

        String host = BrowserStore.normalizeHost(pageUrl);
        String sub = !host.isEmpty()
                ? (apps.size() == 1 ? ("Lanjutkan " + host + " di aplikasi") : (apps.size() + " aplikasi terdeteksi untuk " + host))
                : "Aplikasi terpasang terdeteksi";
        TextView subTv = Ui.text(act, sub, 11.0f, Ui.muted(act), false);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(subTv);
        card.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        TextView openPill = Ui.text(act, apps.size() == 1 ? "Buka" : "Pilih", 11.5f, Ui.onAccent(act), true);
        openPill.setSingleLine(true);
        openPill.setIncludeFontPadding(false);
        openPill.setBackground(Ui.rounded(Ui.accent(act), 12, act));
        openPill.setPadding(Ui.dp(act, 11), Ui.dp(act, 5), Ui.dp(act, 11), Ui.dp(act, 5));
        card.addView(openPill, Ui.wrapParams());

        card.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (dlgRef != null && dlgRef[0] != null) dlgRef[0].dismiss();
            if (apps.size() == 1) {
                if (!ExternalAppHelper.launchTarget(act, primary)) {
                    toast("Gagal membuka " + primary.label);
                }
            } else {
                showExternalAppsPickerSheet(apps);
            }
        });
        return card;
    }

    private void openActivePageInExternalApp() {
        openActivePageInExternalApp(false);
    }

    private void openActivePageInExternalApp(boolean confirmSingle) {
        BrowserEngine.BrowserTab cur = engine.activeTab();
        if (cur == null || (cur.isHomePage() && cur.pendingExternalUri.isEmpty())) {
            toast("Belum ada halaman aktif");
            return;
        }
        String pageUrl = cur.isShowingHome() ? "" : cur.url;
        List<ExternalAppHelper.AppTarget> apps = (cur.detectedExternalApps != null && !cur.detectedExternalApps.isEmpty()
                && pageUrl.equals(cur.detectedExternalAppsUrl))
                ? cur.detectedExternalApps
                : ExternalAppHelper.findAppsForUrl(act, pageUrl, cur.pendingExternalUri);
        if (apps.isEmpty()) {
            toast("Tidak ada aplikasi eksternal terpasang untuk halaman ini");
            return;
        }
        cur.detectedExternalApps = apps;
        cur.detectedExternalAppsUrl = pageUrl;
        if (apps.size() == 1) {
            if (confirmSingle) {
                showConfirmExternalAppDialog(apps.get(0), pageUrl);
            } else if (!ExternalAppHelper.launchTarget(act, apps.get(0))) {
                toast("Gagal membuka " + apps.get(0).label);
            }
        } else {
            showExternalAppsPickerSheet(apps);
        }
    }

    private void showConfirmExternalAppDialog(final ExternalAppHelper.AppTarget app, final String pageUrl) {
        if (app == null) return;
        int smallR = Ui.smallRadius(act);
        LinearLayout sheet = AppDialog.sheet(act, null, null);

        // Header with real app icon badge + title
        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout iconBox = new LinearLayout(act);
        iconBox.setGravity(Gravity.CENTER);
        iconBox.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act));
        ImageView iv = new ImageView(act);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (app.icon != null) {
            iv.setImageDrawable(app.icon);
        } else {
            iv.setImageDrawable(Icons.of(act, Icons.Kind.EXTERNAL_APP, 24, Ui.accent(act)));
        }
        iconBox.addView(iv, new LinearLayout.LayoutParams(Ui.dp(act, 28), Ui.dp(act, 28)));
        hdr.addView(iconBox, new LinearLayout.LayoutParams(Ui.dp(act, 44), Ui.dp(act, 44)));

        LinearLayout titleCol = new LinearLayout(act);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(Ui.dp(act, 12), 0, 0, 0);
        TextView ttl = Ui.text(act, "Buka di " + app.label + "?", 17.0f, Ui.text(act), true);
        ttl.setSingleLine(true);
        ttl.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(ttl);
        TextView sub = Ui.text(act, "Pindah ke aplikasi eksternal untuk halaman ini", 12.0f, Ui.muted(act), false);
        sub.setPadding(0, Ui.dp(act, 2), 0, 0);
        titleCol.addView(sub);
        hdr.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        sheet.addView(hdr);

        // Compact URL / host preview card
        String previewUrl = (pageUrl != null && !pageUrl.isEmpty()) ? pageUrl : app.targetUri;
        if (previewUrl != null && !previewUrl.isEmpty()) {
            LinearLayout urlBox = new LinearLayout(act);
            urlBox.setOrientation(LinearLayout.VERTICAL);
            urlBox.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act));
            urlBox.setPadding(Ui.dp(act, 12), Ui.dp(act, 9), Ui.dp(act, 12), Ui.dp(act, 9));

            String host = BrowserStore.normalizeHost(previewUrl);
            if (!host.isEmpty()) {
                TextView hostTv = Ui.text(act, host, 12.5f, Ui.text(act), true);
                hostTv.setSingleLine(true);
                hostTv.setEllipsize(TextUtils.TruncateAt.END);
                urlBox.addView(hostTv);
            }
            TextView rawTv = Ui.text(act, previewUrl, 11.0f, Ui.muted(act), false);
            rawTv.setMaxLines(2);
            rawTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            if (!host.isEmpty()) rawTv.setPadding(0, Ui.dp(act, 2), 0, 0);
            urlBox.addView(rawTv);

            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ulp.topMargin = Ui.dp(act, 12);
            sheet.addView(urlBox, ulp);
        }

        Button stayBtn = AppDialog.secondaryButton(act, "Tetap di Browser");
        Button openBtn = AppDialog.primaryButton(act, "Buka " + app.label);
        sheet.addView(AppDialog.buttonRow(act, stayBtn, openBtn));

        final Dialog dlg = AppDialog.show(act, sheet, true);
        stayBtn.setOnClickListener(v -> dlg.dismiss());
        openBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            dlg.dismiss();
            if (!ExternalAppHelper.launchTarget(act, app)) {
                toast("Gagal membuka " + app.label);
            }
        });
    }

    private void showExternalAppsPickerSheet(final List<ExternalAppHelper.AppTarget> apps) {
        LinearLayout sheet = AppDialog.sheet(act, "Buka dengan aplikasi",
                apps.size() + " aplikasi terpasang mendukung tautan ini");
        final Dialog[] dlgRef = new Dialog[1];
        int smallR = Ui.smallRadius(act);

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, Ui.dp(act, 10), 0, 0);

        for (final ExternalAppHelper.AppTarget app : apps) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(Ui.ripple(act, Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act)));
            row.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 12), Ui.dp(act, 10));

            ImageView iv = new ImageView(act);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            if (app.icon != null) {
                iv.setImageDrawable(app.icon);
            } else {
                iv.setImageDrawable(Icons.of(act, Icons.Kind.EXTERNAL_APP, 22, Ui.accent(act)));
            }
            row.addView(iv, new LinearLayout.LayoutParams(Ui.dp(act, 30), Ui.dp(act, 30)));

            LinearLayout col = new LinearLayout(act);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(Ui.dp(act, 12), 0, Ui.dp(act, 8), 0);
            TextView lblTv = Ui.text(act, app.label, 14.0f, Ui.text(act), true);
            lblTv.setSingleLine(true);
            col.addView(lblTv);
            TextView pkgTv = Ui.text(act, app.packageName, 11.0f, Ui.muted(act), false);
            pkgTv.setSingleLine(true);
            pkgTv.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(pkgTv);
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            row.addView(Icons.view(act, Icons.Kind.EXTERNAL_APP, 16, Ui.accent(act)),
                    new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));

            row.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                if (!ExternalAppHelper.launchTarget(act, app)) {
                    toast("Gagal membuka " + app.label);
                }
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Ui.dp(act, 7);
            box.addView(row, rlp);
        }
        sheet.addView(box);

        Button close = AppDialog.secondaryButton(act, "Batal");
        sheet.addView(AppDialog.buttonRow(act, close, null));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    // === Real-Time Search Suggestions (Address Bar Overlay + Home Inline) ===

    private boolean canFetchRemoteSuggestions() {
        if (!Settings.browserSearchSuggestions(act)) return false;
        BrowserEngine.BrowserTab cur = engine.activeTab();
        if (cur != null && cur.isPrivate && !Settings.browserSearchSuggestionsPrivate(act)) {
            return false;
        }
        return true;
    }

    private void openSuggestionsOverlay(final String rawQuery, final boolean initialFocus) {
        if (detached) return;
        final String q = rawQuery != null ? rawQuery.trim() : "";
        final String eng = Settings.browserSearchEngine(act);

        // Anchor suggestion card right next to Address Bar (Bottom or Top)
        boolean bottomAddr = "Bawah".equals(Settings.browserAddressBarPos(act));
        if (suggestCard.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) suggestCard.getLayoutParams();
            int targetGrav = bottomAddr ? Gravity.BOTTOM : Gravity.TOP;
            if (lp.gravity != targetGrav) {
                lp.gravity = targetGrav;
                suggestCard.setLayoutParams(lp);
            }
        }

        suggestHeaderLogo.setImageDrawable(Icons.searchEngineLogo(act, eng, 18));
        boolean remoteOn = canFetchRemoteSuggestions();
        suggestHeaderTv.setText(remoteOn
                ? ("Saran " + eng)
                : (Settings.browserSearchSuggestLocal(act) ? "Riwayat & bookmark" : "Pencarian cepat (" + eng + ")"));

        if (!q.equals(lastSuggestQuery)) {
            lastRemoteSuggestions = new ArrayList<>();
            lastSuggestQuery = q;
        }

        if (pendingSuggestTask != null) {
            main.removeCallbacks(pendingSuggestTask);
            pendingSuggestTask = null;
        }

        // Render local/current-page/clipboard rows instantly at 0ms
        int rendered = renderSuggestionsInto(suggestListBox, q, lastRemoteSuggestions, true, initialFocus);
        boolean showNow = rendered > 0 || !q.isEmpty();
        suggestOverlay.setVisibility(showNow ? View.VISIBLE : View.GONE);
        if (showNow) {
            suggestOverlay.bringToFront();
        }

        // Schedule live remote autocomplete (debounced 180ms)
        boolean skipBecauseUneditedUrl = initialFocus && (q.startsWith("http://") || q.startsWith("https://"));
        if (remoteOn && !q.isEmpty() && !skipBecauseUneditedUrl) {
            final int maxRemote = Settings.browserSearchSuggestMax(act);
            pendingSuggestTask = () -> {
                if (detached || !urlInput.hasFocus()) return;
                suggestClient.fetch(act, eng, q, maxRemote, items -> {
                    if (detached || !urlInput.hasFocus()) return;
                    if (!q.equals(urlInput.getText().toString().trim())) return;
                    lastRemoteSuggestions = items != null ? items : java.util.Collections.emptyList();
                    int cnt = renderSuggestionsInto(suggestListBox, q, lastRemoteSuggestions, true, false);
                    suggestOverlay.setVisibility(cnt > 0 ? View.VISIBLE : View.GONE);
                });
            };
            main.postDelayed(pendingSuggestTask, 180L);
        } else {
            suggestClient.cancel();
        }
    }

    private void hideSuggestionsOverlay() {
        suggestClient.cancel();
        if (pendingSuggestTask != null) {
            main.removeCallbacks(pendingSuggestTask);
            pendingSuggestTask = null;
        }
        if (suggestOverlay != null) {
            suggestOverlay.setVisibility(View.GONE);
        }
    }

    private void triggerHomeSuggestions(final String rawQuery) {
        if (detached || activeHomeSuggestBox == null || activeHomeSearchEt == null) return;
        final LinearLayout box = activeHomeSuggestBox;
        final EditText et = activeHomeSearchEt;
        final String q = rawQuery != null ? rawQuery.trim() : "";

        if (pendingSuggestTask != null) {
            main.removeCallbacks(pendingSuggestTask);
            pendingSuggestTask = null;
        }
        if (q.isEmpty()) {
            suggestClient.cancel();
            box.setVisibility(View.GONE);
            return;
        }

        int localCount = renderSuggestionsInto(box, q, java.util.Collections.emptyList(), false, false);
        box.setVisibility(localCount > 0 ? View.VISIBLE : View.GONE);

        if (canFetchRemoteSuggestions()) {
            final String eng = Settings.browserSearchEngine(act);
            final int maxRemote = Settings.browserSearchSuggestMax(act);
            pendingSuggestTask = () -> {
                if (detached || activeHomeSuggestBox != box || !et.hasFocus()) return;
                suggestClient.fetch(act, eng, q, maxRemote, items -> {
                    if (detached || activeHomeSuggestBox != box || !et.hasFocus()) return;
                    if (!q.equals(et.getText().toString().trim())) return;
                    int cnt = renderSuggestionsInto(box, q, items, false, false);
                    box.setVisibility(cnt > 0 ? View.VISIBLE : View.GONE);
                });
            };
            main.postDelayed(pendingSuggestTask, 180L);
        } else {
            suggestClient.cancel();
        }
    }

    private int renderSuggestionsInto(LinearLayout targetBox, String query, List<String> remote,
                                      boolean forAddressBar, boolean initialFocus) {
        targetBox.removeAllViews();
        int count = 0;
        int smallR = Ui.smallRadius(act);
        BrowserEngine.BrowserTab cur = engine.activeTab();
        boolean hasPage = cur != null && !cur.isHomePage() && !cur.isShowingHome()
                && cur.url != null && !cur.url.startsWith("moz-extension:");

        // 1. Active Page Quick Copy & Share Card when Address Bar is first focused
        if (forAddressBar && hasPage && (initialFocus || query.isEmpty() || query.equals(cur.url))) {
            LinearLayout pageCard = new LinearLayout(act);
            pageCard.setOrientation(LinearLayout.HORIZONTAL);
            pageCard.setGravity(Gravity.CENTER_VERTICAL);
            pageCard.setBackground(Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, smallR, act));
            pageCard.setPadding(Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 8), Ui.dp(act, 8));

            pageCard.addView(Icons.view(act, cur.isSecure ? Icons.Kind.LOCK : Icons.Kind.GLOBE,
                    16, cur.isSecure ? Ui.success(act) : Ui.muted(act)),
                    new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));

            LinearLayout pCol = new LinearLayout(act);
            pCol.setOrientation(LinearLayout.VERTICAL);
            pCol.setPadding(Ui.dp(act, 9), 0, Ui.dp(act, 6), 0);
            TextView pt = Ui.text(act, cur.displayTitle(), 12.5f, Ui.text(act), true);
            pt.setSingleLine(true);
            pt.setEllipsize(TextUtils.TruncateAt.END);
            pCol.addView(pt);
            TextView pu = Ui.text(act, cur.url, 11.0f, Ui.accent(act), false);
            pu.setSingleLine(true);
            pu.setEllipsize(TextUtils.TruncateAt.END);
            pCol.addView(pu);
            pageCard.addView(pCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            LinearLayout copyBtn = Ui.iconButton(act, Icons.Kind.COPY, 16, Ui.accent(act), Ui.accentSoft(act), 8);
            copyBtn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                hideSuggestionsOverlay();
                urlInput.clearFocus();
                hideKeyboard(urlInput);
                showCopyLinkSheet(cur.url, cur.displayTitle());
            });
            pageCard.addView(copyBtn, new LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32)));

            LinearLayout.LayoutParams pclp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pclp.bottomMargin = Ui.dp(act, 4);
            targetBox.addView(pageCard, pclp);
            count++;
        }

        // 2. Clipboard Paste & Go suggestion when focused initially or empty query
        if (forAddressBar && (initialFocus || query.isEmpty())) {
            final String clipUrl = readClipboardUrl();
            if (clipUrl != null && !clipUrl.isEmpty() && (!hasPage || !clipUrl.equals(cur.url))) {
                LinearLayout clipRow = buildSuggestionRow(
                        Icons.Kind.CLIPBOARD, Ui.accent(act),
                        "Buka tautan dari papan klip", clipUrl, false,
                        () -> {
                            hideSuggestionsOverlay();
                            urlInput.clearFocus();
                            hideKeyboard(urlInput);
                            engine.loadUrlInActiveTab(clipUrl);
                        }, null);
                targetBox.addView(clipRow);
                count++;
            }
        }

        // 3. Local Bookmark & History matches
        if (Settings.browserSearchSuggestLocal(act) && !query.isEmpty()
                && !(initialFocus && hasPage && query.equals(cur.url))) {
            List<BrowserStore.Entry> locals = collectLocalMatches(query, 3);
            BrowserStore bStore = BrowserStore.get(act);
            for (final BrowserStore.Entry entry : locals) {
                boolean isBm = bStore.isBookmarked(entry.url);
                LinearLayout row = buildSuggestionRow(
                        isBm ? Icons.Kind.BOOKMARK_FILLED : Icons.Kind.HISTORY,
                        isBm ? Ui.accent(act) : Ui.muted(act),
                        entry.title,
                        BrowserStore.normalizeHost(entry.url) + " · " + entry.url,
                        true,
                        () -> {
                            hideSuggestionsOverlay();
                            if (forAddressBar) {
                                urlInput.clearFocus();
                                hideKeyboard(urlInput);
                            } else if (activeHomeSearchEt != null) {
                                if (activeHomeSuggestBox != null) activeHomeSuggestBox.setVisibility(View.GONE);
                                activeHomeSearchEt.clearFocus();
                                hideKeyboard(activeHomeSearchEt);
                            }
                            engine.loadUrlInActiveTab(entry.url);
                        },
                        () -> fillSuggestionInput(forAddressBar ? urlInput : activeHomeSearchEt, entry.url));
                targetBox.addView(row);
                count++;
            }
        }

        // 4. Live Online Autocomplete Suggestions
        if (remote != null && !remote.isEmpty()) {
            for (final String suggestion : remote) {
                LinearLayout row = buildSuggestionRow(
                        Icons.Kind.SEARCH, Ui.muted(act),
                        suggestion, null, true,
                        () -> {
                            hideSuggestionsOverlay();
                            if (forAddressBar) {
                                urlInput.clearFocus();
                                hideKeyboard(urlInput);
                            } else if (activeHomeSearchEt != null) {
                                if (activeHomeSuggestBox != null) activeHomeSuggestBox.setVisibility(View.GONE);
                                activeHomeSearchEt.clearFocus();
                                hideKeyboard(activeHomeSearchEt);
                            }
                            engine.loadUrlInActiveTab(suggestion);
                        },
                        () -> fillSuggestionInput(forAddressBar ? urlInput : activeHomeSearchEt, suggestion));
                targetBox.addView(row);
                count++;
            }
        }

        return count;
    }

    private void fillSuggestionInput(EditText et, String text) {
        if (et == null || text == null) return;
        et.setText(text);
        et.setSelection(text.length());
        et.requestFocus();
    }

    private LinearLayout buildSuggestionRow(Icons.Kind icon, int iconTint, String title, String subtitle,
                                            boolean showFillArrow, Runnable onSelect, Runnable onFill) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.ripple(act, Ui.rounded(Color.TRANSPARENT, Ui.smallRadius(act), act)));
        row.setPadding(Ui.dp(act, 10), Ui.dp(act, 9), Ui.dp(act, 6), Ui.dp(act, 9));

        row.addView(Icons.view(act, icon, 16, iconTint),
                new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(act, 11), 0, Ui.dp(act, 6), 0);
        TextView t = Ui.text(act, title, 13.5f, Ui.text(act), false);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = Ui.text(act, subtitle, 11.0f, Ui.muted(act), false);
            s.setSingleLine(true);
            s.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(s);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        if (showFillArrow && onFill != null) {
            LinearLayout fillBtn = Ui.iconButton(act, Icons.Kind.ARROW_TOP_LEFT, 15, Ui.muted(act), Color.TRANSPARENT, 8);
            fillBtn.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                onFill.run();
            });
            row.addView(fillBtn, new LinearLayout.LayoutParams(Ui.dp(act, 32), Ui.dp(act, 32)));
        }

        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (onSelect != null) onSelect.run();
        });
        return row;
    }

    private List<BrowserStore.Entry> collectLocalMatches(String query, int limit) {
        List<BrowserStore.Entry> out = new ArrayList<>();
        if (query == null || query.trim().length() < 2) return out;
        String qLow = query.trim().toLowerCase(Locale.US);
        java.util.Set<String> seen = new java.util.HashSet<>();
        BrowserStore bStore = BrowserStore.get(act);

        for (BrowserStore.Entry bm : bStore.bookmarks()) {
            if (out.size() >= limit) break;
            if (matchesEntry(bm, qLow) && seen.add(bm.url)) {
                out.add(bm);
            }
        }
        for (BrowserStore.Entry h : bStore.history()) {
            if (out.size() >= limit) break;
            if (matchesEntry(h, qLow) && seen.add(h.url)) {
                out.add(h);
            }
        }
        return out;
    }

    private static boolean matchesEntry(BrowserStore.Entry e, String qLow) {
        if (e == null || e.url == null) return false;
        String uLow = e.url.toLowerCase(Locale.US);
        String tLow = e.title != null ? e.title.toLowerCase(Locale.US) : "";
        return uLow.contains(qLow) || tLow.contains(qLow);
    }

    private String readClipboardUrl() {
        try {
            ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip()) return null;
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() <= 0) return null;
            CharSequence cs = clip.getItemAt(0).coerceToText(act);
            if (cs == null) return null;
            String s = cs.toString().trim();
            if ((s.startsWith("http://") || s.startsWith("https://")) && !s.contains(" ") && s.length() <= 2048) {
                return s;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    // === Complete Copy Link Sheet (Long-Press Search Bar & Browser Menu) ===

    private void showEmptySearchBarLongPressAction() {
        final String clipUrl = readClipboardUrl();
        if (clipUrl != null && !clipUrl.isEmpty()) {
            LinearLayout sheet = AppDialog.sheet(act, "Papan klip terdeteksi", clipUrl);
            final Dialog[] dlgRef = new Dialog[1];
            addSheetAction(sheet, Icons.Kind.OPEN, "Tempel & Buka URL", BrowserStore.normalizeHost(clipUrl), () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                engine.loadUrlInActiveTab(clipUrl);
            });
            addSheetAction(sheet, Icons.Kind.LINK, "Pilihan salin tautan papan klip", "Domain, URL bersih, atau penuh", () -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                showCopyLinkSheet(clipUrl, "");
            });
            Button close = AppDialog.secondaryButton(act, "Tutup");
            sheet.addView(AppDialog.buttonRow(act, close, null));
            dlgRef[0] = AppDialog.show(act, sheet, true);
            close.setOnClickListener(v -> dlgRef[0].dismiss());
        } else {
            toast("Buka situs terlebih dahulu untuk menyalin tautan");
        }
    }

    private void showCopyLinkSheet(final String rawUrl, final String rawTitle) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) {
            toast("Tidak ada tautan untuk disalin");
            return;
        }
        final String fullUrl = rawUrl.trim();
        final String cleanTitle = (rawTitle != null
                && !rawTitle.trim().isEmpty()
                && !"Tab baru".equals(rawTitle.trim())
                && !"Beranda".equals(rawTitle.trim()))
                ? rawTitle.trim() : "";

        String fullHost = "";
        String origin = "";
        String baseUrl = "";
        try {
            Uri u = Uri.parse(fullUrl);
            if (u.getHost() != null) fullHost = u.getHost();
            String scheme = u.getScheme() != null ? u.getScheme() : "https";
            if (!fullHost.isEmpty()) {
                int port = u.getPort();
                String auth = port > 0 ? (fullHost + ":" + port) : fullHost;
                origin = scheme + "://" + auth;
                String path = u.getPath() != null ? u.getPath() : "";
                baseUrl = origin + path;
            }
        } catch (Exception ignored) {
        }

        String primaryDomain = extractPrimaryDomain(fullHost);
        String cleanUrl = stripTrackingParams(fullUrl);

        LinearLayout sheet = AppDialog.sheet(act, "Salin tautan",
                !primaryDomain.isEmpty() ? primaryDomain : fullUrl);
        final Dialog[] dlgRef = new Dialog[1];
        java.util.Set<String> addedValues = new java.util.HashSet<>();

        // 1. Full URL
        addCopyOptionRow(sheet, Icons.Kind.LINK, "Alamat lengkap (Full URL)", fullUrl,
                "Alamat lengkap disalin", dlgRef);
        addedValues.add(fullUrl);

        // 2. Clean URL without tracking parameters (utm_*, fbclid, si, gclid, etc.)
        if (!cleanUrl.isEmpty() && !addedValues.contains(cleanUrl)) {
            addCopyOptionRow(sheet, Icons.Kind.SHIELD, "URL bersih (Tanpa pelacak)", cleanUrl,
                    "URL bersih disalin", dlgRef);
            addedValues.add(cleanUrl);
        }

        // 3. Base URL without query parameters / hash
        if (!baseUrl.isEmpty() && !addedValues.contains(baseUrl)
                && (fullUrl.contains("?") || fullUrl.contains("#"))) {
            addCopyOptionRow(sheet, Icons.Kind.COPY, "URL tanpa parameter", baseUrl,
                    "URL tanpa parameter disalin", dlgRef);
            addedValues.add(baseUrl);
        }

        // 4. Domain only (e.g., youtube.com / shopee.co.id)
        if (!primaryDomain.isEmpty() && !addedValues.contains(primaryDomain)) {
            addCopyOptionRow(sheet, Icons.Kind.GLOBE, "Domain saja", primaryDomain,
                    "Domain disalin: " + primaryDomain, dlgRef);
            addedValues.add(primaryDomain);
        }

        // 5. Full Host / Subdomain (e.g., m.youtube.com) if different from primary domain
        if (!fullHost.isEmpty() && !fullHost.equalsIgnoreCase(primaryDomain)
                && !fullHost.equalsIgnoreCase("www." + primaryDomain)
                && !addedValues.contains(fullHost)) {
            addCopyOptionRow(sheet, Icons.Kind.NETWORK, "Host lengkap (Subdomain)", fullHost,
                    "Host disalin: " + fullHost, dlgRef);
            addedValues.add(fullHost);
        }

        // 6. Origin (https://domain)
        if (!origin.isEmpty() && !addedValues.contains(origin)) {
            addCopyOptionRow(sheet, Icons.Kind.LOCK, "Alamat asal (Origin)", origin,
                    "Origin disalin: " + origin, dlgRef);
            addedValues.add(origin);
        }

        // 7. Title + Full URL
        if (!cleanTitle.isEmpty()) {
            String titleAndUrl = cleanTitle + "\n" + fullUrl;
            addCopyOptionRow(sheet, Icons.Kind.CLIPBOARD, "Judul + Alamat lengkap", titleAndUrl,
                    "Judul & alamat disalin", dlgRef);

            String mdLink = "[" + cleanTitle.replace("[", "(").replace("]", ")") + "](" + fullUrl + ")";
            addCopyOptionRow(sheet, Icons.Kind.EDIT, "Format Markdown", mdLink,
                    "Format Markdown disalin", dlgRef);

            if (!cleanTitle.equalsIgnoreCase(fullHost) && !cleanTitle.equalsIgnoreCase(primaryDomain)) {
                addCopyOptionRow(sheet, Icons.Kind.INFO, "Judul halaman saja", cleanTitle,
                        "Judul halaman disalin", dlgRef);
            }
        }

        Button shareBtn = AppDialog.secondaryButton(act, "Bagikan");
        Button closeBtn = AppDialog.primaryButton(act, "Tutup");
        sheet.addView(AppDialog.buttonRow(act, shareBtn, closeBtn));
        dlgRef[0] = AppDialog.show(act, sheet, true);
        shareBtn.setOnClickListener(v -> {
            dlgRef[0].dismiss();
            try {
                Intent sh = new Intent(Intent.ACTION_SEND);
                sh.setType("text/plain");
                if (!cleanTitle.isEmpty()) sh.putExtra(Intent.EXTRA_SUBJECT, cleanTitle);
                sh.putExtra(Intent.EXTRA_TEXT, fullUrl);
                act.startActivity(Intent.createChooser(sh, "Bagikan tautan"));
            } catch (Exception ignored) {
            }
        });
        closeBtn.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private void addCopyOptionRow(LinearLayout parent, Icons.Kind icon, String label,
                                  final String value, final String toastMsg, final Dialog[] dlgRef) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.ripple(act, Ui.outlined(Ui.cardAlt(act), Ui.border(act), 1, Ui.smallRadius(act), act)));
        row.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 10), Ui.dp(act, 10));

        row.addView(Icons.view(act, icon, 17, Ui.accent(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 17), Ui.dp(act, 17)));

        LinearLayout col = new LinearLayout(act);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(act, 11), 0, Ui.dp(act, 8), 0);
        TextView ttl = Ui.text(act, label, 13.0f, Ui.text(act), true);
        ttl.setSingleLine(true);
        col.addView(ttl);

        TextView preview = Ui.text(act, value.replace("\n", " · "), 11.5f, Ui.muted(act), false);
        preview.setMaxLines(2);
        preview.setEllipsize(TextUtils.TruncateAt.END);
        preview.setPadding(0, Ui.dp(act, 2), 0, 0);
        col.addView(preview);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        row.addView(Icons.view(act, Icons.Kind.COPY, 15, Ui.muted(act)),
                new LinearLayout.LayoutParams(Ui.dp(act, 15), Ui.dp(act, 15)));

        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (dlgRef != null && dlgRef[0] != null) dlgRef[0].dismiss();
            copyTextWithMessage(value, toastMsg);
        });

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(act, 7);
        parent.addView(row, lp);
    }

    private static String extractPrimaryDomain(String host) {
        if (host == null || host.trim().isEmpty()) return "";
        String h = host.trim().toLowerCase(Locale.US);
        if (h.startsWith("www.")) h = h.substring(4);
        if (h.startsWith("m.") && h.indexOf('.', 2) > 0) h = h.substring(2);
        if (h.startsWith("mobile.") && h.indexOf('.', 7) > 0) h = h.substring(7);
        return h;
    }

    private static String stripTrackingParams(String url) {
        if (url == null || !url.contains("?")) return url != null ? url : "";
        try {
            Uri u = Uri.parse(url);
            java.util.Set<String> names = u.getQueryParameterNames();
            if (names == null || names.isEmpty()) return url;
            Uri.Builder b = u.buildUpon().clearQuery();
            boolean removedAny = false;
            for (String k : names) {
                if (k == null) continue;
                String low = k.toLowerCase(Locale.US);
                boolean isTracker = low.startsWith("utm_")
                        || low.equals("fbclid") || low.equals("gclid") || low.equals("dclid")
                        || low.equals("msclkid") || low.equals("yclid") || low.equals("gbraid")
                        || low.equals("wbraid") || low.equals("mc_cid") || low.equals("mc_eid")
                        || low.equals("si") || low.equals("igsh") || low.equals("igshid")
                        || low.equals("feature") || low.equals("spm") || low.equals("spm_id_from")
                        || low.equals("xptdk") || low.equals("sp_atk") || low.equals("ref_src")
                        || low.equals("ref_url") || low.equals("is_from_webapp") || low.equals("sender_device")
                        || low.equals("_ga") || low.equals("_gl") || low.equals("tt_medium")
                        || low.equals("tt_content") || low.equals("share_id");
                if (isTracker) {
                    removedAny = true;
                    continue;
                }
                for (String val : u.getQueryParameters(k)) {
                    b.appendQueryParameter(k, val);
                }
            }
            return removedAny ? b.build().toString() : url;
        } catch (Exception e) {
            return url;
        }
    }

    private void copyText(String txt) {
        copyTextWithMessage(txt, "Disalin");
    }

    private void copyTextWithMessage(String txt, String message) {
        try {
            ClipboardManager cm = (ClipboardManager) act.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("url", txt));
            toast(message != null && !message.isEmpty() ? message : "Disalin");
        } catch (Exception ignored) {
        }
    }

    private void toast(String msg) {
        Toast.makeText(act, msg, Toast.LENGTH_SHORT).show();
    }
}
