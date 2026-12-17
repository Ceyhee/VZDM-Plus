package com.vzdm.plus;

import android.app.Activity;
import android.app.Dialog;
import android.app.PictureInPictureParams;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.RenderEffect;
import android.media.AudioManager;
import android.media.audiofx.LoudnessEnhancer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Rational;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.dash.DashMediaSource;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.MergingMediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import okhttp3.ConnectionPool;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Flagship VZDM+ Streaming Video Player powered by Media3 ExoPlayer (HLS + DASH + Progressive + Dual-Track).
 * Features: real-time hardware ColorMatrix & Blue-Light Video Filters, quality/track switcher,
 * LoudnessEnhancer Audio Boost, Sleep Timer, Flip/Mirror, gestures, PiP, and 1-tap download.
 */
public final class VzdmPlayerActivity extends Activity {
    public static final String EXTRA_URL = "player_url";
    public static final String EXTRA_AUDIO_URL = "player_audio_url";
    public static final String EXTRA_TITLE = "player_title";
    public static final String EXTRA_HEADERS = "player_headers";
    public static final String EXTRA_START_POS_MS = "player_start_pos_ms";
    public static final String EXTRA_IS_YOUTUBE = "player_is_youtube";
    public static final String EXTRA_IS_HLS = "player_is_hls";
    public static final String EXTRA_IS_DASH = "player_is_dash";
    public static final String EXTRA_MIME = "player_mime";
    public static final String EXTRA_PAGE_URL = "player_page_url";
    public static final String EXTRA_ALT_URLS = "player_alt_urls";
    public static final String EXTRA_ALT_AUDIOS = "player_alt_audios";
    public static final String EXTRA_ALT_LABELS = "player_alt_labels";
    public static final String EXTRA_ALT_UAS = "player_alt_uas";

    private static final int MODE_AUTO = 0;
    private static final int MODE_HLS = 1;
    private static final int MODE_DASH = 2;
    private static final int MODE_PROGRESSIVE = 3;

    private static final ExecutorService PROBE_EXEC = Executors.newCachedThreadPool();
    private static final Pattern HTML_MEDIA_RE = Pattern.compile(
            "https?:(?:\\\\/|/){2}(?:\\\\/|[^\\s\"'<>`])+?\\.(?:m3u8|mpd|mp4|webm)(?:\\?(?:\\\\/|[^\\s\"'<>`])*)?",
            Pattern.CASE_INSENSITIVE);

    public static void launch(Context ctx, String url, String title, Map<String, String> headers) {
        launch(ctx, url, null, title, headers, 0L, false, false, false, "", "", null, null, null, null);
    }

    public static void launch(
            Context ctx,
            String url,
            String audioUrl,
            String title,
            Map<String, String> headers,
            long startPosMs,
            boolean isYoutube,
            ArrayList<String> altUrls,
            ArrayList<String> altAudios,
            ArrayList<String> altLabels
    ) {
        launch(ctx, url, audioUrl, title, headers, startPosMs, isYoutube,
                HlsPlaylist.isHlsUrl(url), DashPlaylist.isDashUrl(url), "", "",
                altUrls, altAudios, altLabels, null);
    }

    public static void launch(
            Context ctx,
            String url,
            String audioUrl,
            String title,
            Map<String, String> headers,
            long startPosMs,
            boolean isYoutube,
            boolean isHls,
            boolean isDash,
            String mime,
            String pageUrl,
            ArrayList<String> altUrls,
            ArrayList<String> altAudios,
            ArrayList<String> altLabels,
            ArrayList<String> altUas
    ) {
        if (url == null || url.trim().isEmpty()) return;
        Intent i = new Intent(ctx, VzdmPlayerActivity.class);
        i.putExtra(EXTRA_URL, url);
        if (audioUrl != null && !audioUrl.trim().isEmpty()) {
            i.putExtra(EXTRA_AUDIO_URL, audioUrl.trim());
        }
        if (title != null) i.putExtra(EXTRA_TITLE, title);
        if (startPosMs > 0L) i.putExtra(EXTRA_START_POS_MS, startPosMs);
        i.putExtra(EXTRA_IS_YOUTUBE, isYoutube);
        i.putExtra(EXTRA_IS_HLS, isHls);
        i.putExtra(EXTRA_IS_DASH, isDash);
        if (mime != null) i.putExtra(EXTRA_MIME, mime);
        if (pageUrl != null) i.putExtra(EXTRA_PAGE_URL, pageUrl);
        if (altUrls != null && altLabels != null && !altUrls.isEmpty()) {
            i.putStringArrayListExtra(EXTRA_ALT_URLS, altUrls);
            i.putStringArrayListExtra(EXTRA_ALT_LABELS, altLabels);
            if (altAudios != null) {
                i.putStringArrayListExtra(EXTRA_ALT_AUDIOS, altAudios);
            }
            if (altUas != null) {
                i.putStringArrayListExtra(EXTRA_ALT_UAS, altUas);
            }
        }
        if (headers != null && !headers.isEmpty()) {
            Bundle hb = new Bundle();
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getKey() != null && e.getValue() != null) {
                    hb.putString(e.getKey(), e.getValue());
                }
            }
            i.putExtra(EXTRA_HEADERS, hb);
        }
        if (!(ctx instanceof Activity)) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        ctx.startActivity(i);
    }

    private static volatile OkHttpClient sharedPlayerOkClient;
    private static volatile boolean sharedPlayerPermissiveSsl = true;

    private static OkHttpClient obtainPlayerOkClient(boolean ignoreSsl) {
        if (sharedPlayerOkClient == null || sharedPlayerPermissiveSsl != ignoreSsl) {
            synchronized (VzdmPlayerActivity.class) {
                if (sharedPlayerOkClient == null || sharedPlayerPermissiveSsl != ignoreSsl) {
                    OkHttpClient.Builder okb = new OkHttpClient.Builder()
                            .dns(HttpCore.sharedDns())
                            .connectionPool(new ConnectionPool(12, 2, TimeUnit.MINUTES))
                            .followRedirects(true)
                            .followSslRedirects(true)
                            .connectTimeout(15, TimeUnit.SECONDS)
                            .readTimeout(25, TimeUnit.SECONDS);
                    if (ignoreSsl) {
                        HttpCore.applyPermissiveTls(okb);
                    }
                    sharedPlayerOkClient = okb.build();
                    sharedPlayerPermissiveSsl = ignoreSsl;
                }
            }
        }
        return sharedPlayerOkClient;
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ExoPlayer player;
    private OkHttpClient okClient;
    private YoutubeStreamExtractor.YoutubeChunkedDataSource.Factory dsFactory;
    private AudioManager audioManager;
    private LoudnessEnhancer loudnessEnhancer;

    private String streamUrl = "";
    private String streamAudioUrl = "";
    private String streamTitle = "VZDM Player";
    private String streamMime = "";
    private String pageUrl = "";
    private String originTriggerUrl = "";
    private boolean isYoutubeStream = false;
    private boolean streamIsHls = false;
    private boolean streamIsDash = false;
    private long initialStartPosMs = 0L;
    private final Map<String, String> streamHeaders = new LinkedHashMap<>();
    private final List<String> altUrls = new ArrayList<>();
    private final List<String> altAudios = new ArrayList<>();
    private final List<String> altLabels = new ArrayList<>();
    private final List<String> altUas = new ArrayList<>();
    private final java.util.Set<String> failedUrls = new java.util.HashSet<>();
    private boolean recoveryInFlight = false;
    private boolean ytRefreshTried = false;
    private boolean destroyed = false;

    private FrameLayout root;
    private SurfaceView surfaceView;
    private TextureView textureView;
    private View filterOverlay;
    private boolean usingTextureSurface = false;
    private ProgressBar loadingSpinner;
    private LinearLayout errorBox;
    private TextView errorMsgTv;

    // Controls overlay
    private FrameLayout overlay;
    private LinearLayout topBar;
    private TextView titleTv;
    private TextView metaTv;
    private TextView qualityTopChip;
    private LinearLayout bottomBar;
    private SeekBar seekBar;
    private TextView posTv;
    private TextView durTv;
    private ImageView playPauseIcon;
    private TextView speedChipTv;
    private TextView aspectChipTv;

    // Unlock button when screen is locked
    private LinearLayout unlockBtn;

    // Center gesture HUD
    private LinearLayout hudPill;
    private ImageView hudIcon;
    private TextView hudText;

    private boolean controlsVisible = true;
    private boolean screenLocked = false;
    private boolean userSeeking = false;
    private int videoW = 16;
    private int videoH = 9;
    private String currentAspect = "Fit";
    private float currentSpeed = 1.0f;

    // Live Video Filter State
    private String filterPreset = "Normal";
    private int filterBrightness = 0;   // -50 .. +50
    private int filterContrast = 100;   // 50 .. 150
    private int filterSaturation = 100; // 0 .. 200
    private int filterWarmth = 0;       // -50 .. +50
    private int filterBlueLight = 0;    // 0 .. 80
    private boolean mirrorHorizontal = false;
    private int audioBoostPct = 100;    // 100 .. 200
    private int sleepTimerMin = 0;      // 0 = off

    // Touch gesture state
    private static final int GESTURE_NONE = 0;
    private static final int GESTURE_BRIGHT = 1;
    private static final int GESTURE_VOL = 2;
    private static final int GESTURE_SEEK = 3;
    private int activeGesture = GESTURE_NONE;
    private float downX = 0f;
    private float downY = 0f;
    private float startBright = 0.5f;
    private float lastAppliedBright = -1f;
    private int startVol = 0;
    private int lastAppliedVol = -1;
    private int maxVol = 15;
    private long startSeekPos = 0L;
    private long previewSeekPos = 0L;
    private Icons.Kind lastHudIcon = null;
    private GestureDetector tapDetector;

    private final Runnable hideControlsTask = () -> setControlsVisible(false);
    private final Runnable hideHudTask = () -> {
        if (hudPill != null) hudPill.setVisibility(View.GONE);
    };
    private final Runnable sleepTimerTask = () -> {
        sleepTimerMin = 0;
        if (player != null && player.isPlaying()) {
            player.pause();
            updatePlayPauseIcon();
            showHud(Icons.Kind.PAUSE, "Sleep timer selesai");
        }
    };
    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            if (destroyed || !controlsVisible || userSeeking || player == null) {
                return;
            }
            updateProgressUi();
            if (player.isPlaying()) {
                handler.postDelayed(this, 500L);
            }
        }
    };

    private void syncProgressTicker() {
        handler.removeCallbacks(progressTicker);
        if (!destroyed && controlsVisible && !userSeeking && player != null && player.isPlaying()) {
            handler.postDelayed(progressTicker, 500L);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        HttpCore.ignoreSslErrors = Settings.ignoreSslErrors(this);
        HttpCore.syncDohSettings(this);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        if (Settings.playerKeepScreenOn(this)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        applyPreferredOrientation();

        Intent in = getIntent();
        this.streamUrl = in.getStringExtra(EXTRA_URL);
        String au = in.getStringExtra(EXTRA_AUDIO_URL);
        this.streamAudioUrl = au != null ? au.trim() : "";
        String mm = in.getStringExtra(EXTRA_MIME);
        this.streamMime = mm != null ? mm.trim() : "";
        String pu = in.getStringExtra(EXTRA_PAGE_URL);
        this.pageUrl = pu != null ? pu.trim() : "";
        this.initialStartPosMs = Math.max(0L, in.getLongExtra(EXTRA_START_POS_MS, 0L));
        this.isYoutubeStream = in.getBooleanExtra(EXTRA_IS_YOUTUBE, false)
                || YoutubeStreamExtractor.isYoutubeUrl(this.streamUrl)
                || YoutubeStreamExtractor.isYoutubeUrl(this.pageUrl);
        this.streamIsHls = in.getBooleanExtra(EXTRA_IS_HLS, false)
                || HlsPlaylist.isHlsUrl(this.streamUrl)
                || this.streamMime.toLowerCase(Locale.US).contains("mpegurl");
        this.streamIsDash = in.getBooleanExtra(EXTRA_IS_DASH, false)
                || DashPlaylist.isDashUrl(this.streamUrl)
                || DashPlaylist.isDashMime(this.streamMime);

        ArrayList<String> aUrls = in.getStringArrayListExtra(EXTRA_ALT_URLS);
        ArrayList<String> aAuds = in.getStringArrayListExtra(EXTRA_ALT_AUDIOS);
        ArrayList<String> aLbls = in.getStringArrayListExtra(EXTRA_ALT_LABELS);
        ArrayList<String> aUas = in.getStringArrayListExtra(EXTRA_ALT_UAS);
        if (aUrls != null && aLbls != null) {
            int n = Math.min(aUrls.size(), aLbls.size());
            for (int k = 0; k < n; k++) {
                this.altUrls.add(aUrls.get(k));
                this.altLabels.add(aLbls.get(k));
                this.altAudios.add(aAuds != null && k < aAuds.size() ? aAuds.get(k) : "");
                this.altUas.add(aUas != null && k < aUas.size() ? aUas.get(k) : "");
            }
        }

        String t = in.getStringExtra(EXTRA_TITLE);
        if (t != null && !t.trim().isEmpty()) {
            this.streamTitle = t.trim();
        } else {
            String fn = HttpCore.fileNameFromUrl(this.streamUrl);
            this.streamTitle = fn != null ? fn : "VZDM Player";
        }
        Bundle hb = in.getBundleExtra(EXTRA_HEADERS);
        if (hb != null) {
            for (String k : hb.keySet()) {
                String v = hb.getString(k);
                if (v != null && !v.isEmpty()) this.streamHeaders.put(k, v);
            }
        }
        if (this.streamUrl == null || this.streamUrl.trim().isEmpty()) {
            finish();
            return;
        }

        this.audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (this.audioManager != null) {
            this.maxVol = Math.max(1, this.audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        }
        this.currentAspect = Settings.playerAspectMode(this);
        this.currentSpeed = Settings.playerDefaultSpeedFloat(this);
        loadSavedFilterPrefs();

        buildUi();
        initPlayer();
        applyVideoFilter();
        applyImmersive();
    }

    private void loadSavedFilterPrefs() {
        this.filterPreset = Settings.playerFilterPreset(this);
        this.filterBrightness = Settings.playerFilterBrightness(this);
        this.filterContrast = Settings.playerFilterContrast(this);
        this.filterSaturation = Settings.playerFilterSaturation(this);
        this.filterWarmth = Settings.playerFilterWarmth(this);
        this.filterBlueLight = Settings.playerFilterBlueLight(this);
        this.audioBoostPct = Settings.playerAudioBoostPct(this);
    }

    private void applyPreferredOrientation() {
        String o = Settings.playerOrientation(this);
        if ("Lanskap".equals(o)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        } else if ("Potret".equals(o)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR);
        }
    }

    private void applyImmersive() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void buildUi() {
        int acc = Ui.accent(this);
        this.root = new FrameLayout(this);
        this.root.setBackgroundColor(Color.BLACK);

        // Primary Hardware Composer SurfaceView (zero GPU copy, direct HWC overlay scanout at 60/120fps!)
        this.surfaceView = new SurfaceView(this);
        FrameLayout.LayoutParams hwLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        hwLp.gravity = Gravity.CENTER;
        this.root.addView(this.surfaceView, hwLp);

        // On-demand Hardware TextureView (activated seamlessly only when ColorMatrix filter or Mirror/Flip is enabled)
        this.textureView = new TextureView(this);
        this.textureView.setVisibility(View.GONE);
        FrameLayout.LayoutParams svLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        svLp.gravity = Gravity.CENTER;
        this.root.addView(this.textureView, svLp);

        // Optical filter overlay (kept View.GONE when transparent for zero full-screen alpha overdraw)
        this.filterOverlay = new View(this);
        this.filterOverlay.setClickable(false);
        this.filterOverlay.setFocusable(false);
        this.filterOverlay.setBackgroundColor(Color.TRANSPARENT);
        this.filterOverlay.setVisibility(View.GONE);
        this.root.addView(this.filterOverlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Buffering spinner
        this.loadingSpinner = new ProgressBar(this);
        FrameLayout.LayoutParams spLp = new FrameLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44));
        spLp.gravity = Gravity.CENTER;
        this.root.addView(this.loadingSpinner, spLp);

        // Error overlay
        this.errorBox = new LinearLayout(this);
        this.errorBox.setOrientation(LinearLayout.VERTICAL);
        this.errorBox.setGravity(Gravity.CENTER);
        this.errorBox.setBackground(Ui.outlined(Ui.withAlpha(Color.BLACK, 220), Ui.border(this), 1, 16, this));
        this.errorBox.setPadding(Ui.dp(this, 20), Ui.dp(this, 18), Ui.dp(this, 20), Ui.dp(this, 18));
        this.errorBox.setVisibility(View.GONE);
        this.errorBox.addView(Icons.view(this, Icons.Kind.ALERT, 28, Ui.danger(this)),
                new LinearLayout.LayoutParams(Ui.dp(this, 28), Ui.dp(this, 28)));
        this.errorMsgTv = Ui.text(this, "Gagal memutar video", 13.5f, Color.WHITE, false);
        this.errorMsgTv.setGravity(Gravity.CENTER);
        this.errorMsgTv.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 14));
        this.errorBox.addView(this.errorMsgTv, Ui.wrapParams());
        LinearLayout errBtns = new LinearLayout(this);
        errBtns.setOrientation(LinearLayout.HORIZONTAL);
        Button retryBtn = AppDialog.primaryButton(this, "Coba lagi");
        retryBtn.setOnClickListener(v -> {
            failedUrls.clear();
            recoveryInFlight = false;
            ytRefreshTried = false;
            errorBox.setVisibility(View.GONE);
            loadingSpinner.setVisibility(View.VISIBLE);
            long curPos = player != null ? Math.max(0L, player.getCurrentPosition()) : 0L;
            startPlaybackOrResolve(curPos);
        });
        Button dlErrBtn = AppDialog.secondaryButton(this, "Unduh VZDM+");
        dlErrBtn.setOnClickListener(v -> sendToDownloader());
        errBtns.addView(retryBtn, Ui.wrapParams());
        LinearLayout.LayoutParams elp = Ui.wrapParams();
        elp.leftMargin = Ui.dp(this, 10);
        errBtns.addView(dlErrBtn, elp);
        this.errorBox.addView(errBtns, Ui.wrapParams());
        FrameLayout.LayoutParams ebLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ebLp.gravity = Gravity.CENTER;
        ebLp.setMargins(Ui.dp(this, 24), 0, Ui.dp(this, 24), 0);
        this.root.addView(this.errorBox, ebLp);

        // Center Gesture HUD pill
        this.hudPill = new LinearLayout(this);
        this.hudPill.setOrientation(LinearLayout.HORIZONTAL);
        this.hudPill.setGravity(Gravity.CENTER_VERTICAL);
        this.hudPill.setBackground(Ui.outlined(Ui.withAlpha(Color.BLACK, 195), Ui.withAlpha(Color.WHITE, 45), 1, 20, this));
        this.hudPill.setPadding(Ui.dp(this, 16), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        this.hudPill.setVisibility(View.GONE);
        this.hudIcon = Icons.view(this, Icons.Kind.VOLUME, 18, Color.WHITE);
        this.hudPill.addView(this.hudIcon, new LinearLayout.LayoutParams(Ui.dp(this, 18), Ui.dp(this, 18)));
        this.hudText = Ui.text(this, "", 14.0f, Color.WHITE, true);
        this.hudText.setPadding(Ui.dp(this, 8), 0, 0, 0);
        this.hudPill.addView(this.hudText, Ui.wrapParams());
        FrameLayout.LayoutParams hudLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hudLp.gravity = Gravity.CENTER;
        this.root.addView(this.hudPill, hudLp);

        // Controls overlay
        this.overlay = new FrameLayout(this);

        // Top Bar: Back · Title/Meta · Kualitas · Filter · Unduh · PiP · Settings
        this.topBar = new LinearLayout(this);
        this.topBar.setOrientation(LinearLayout.HORIZONTAL);
        this.topBar.setGravity(Gravity.CENTER_VERTICAL);
        this.topBar.setBackgroundColor(Ui.withAlpha(Color.BLACK, 175));
        this.topBar.setPadding(Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 10));

        LinearLayout backBtn = playerIconBtn(Icons.Kind.BACK, 18, Color.WHITE, this::finish);
        this.topBar.addView(backBtn, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(Ui.dp(this, 8), 0, Ui.dp(this, 6), 0);
        this.titleTv = Ui.text(this, this.streamTitle, 14.0f, Color.WHITE, true);
        this.titleTv.setSingleLine(true);
        this.titleTv.setEllipsize(TextUtils.TruncateAt.END);
        titleCol.addView(this.titleTv);
        this.metaTv = Ui.text(this, streamTypeLabel(), 11.0f, Ui.withAlpha(Color.WHITE, 185), false);
        this.metaTv.setSingleLine(true);
        titleCol.addView(this.metaTv);
        this.topBar.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        this.qualityTopChip = playerChip("Auto", this::showQualityTrackSheet);
        this.topBar.addView(this.qualityTopChip, Ui.wrapParams());

        LinearLayout filterBtn = playerIconBtn(Icons.Kind.PALETTE, 18, Color.WHITE, this::showFilterSheet);
        LinearLayout.LayoutParams fltLp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        fltLp.leftMargin = Ui.dp(this, 4);
        this.topBar.addView(filterBtn, fltLp);

        if (!this.isYoutubeStream) {
            LinearLayout dlBtn = playerIconBtn(Icons.Kind.DOWNLOAD, 18, acc, this::sendToDownloader);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
            dLp.leftMargin = Ui.dp(this, 2);
            this.topBar.addView(dlBtn, dLp);
        }

        if (Build.VERSION.SDK_INT >= 26) {
            LinearLayout pipBtn = playerIconBtn(Icons.Kind.PIP, 18, Color.WHITE, this::enterPipIfPossible);
            LinearLayout.LayoutParams pipLp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
            pipLp.leftMargin = Ui.dp(this, 2);
            this.topBar.addView(pipBtn, pipLp);
        }

        LinearLayout gearBtn = playerIconBtn(Icons.Kind.SETTINGS, 18, Color.WHITE, this::showPlayerSettingsSheet);
        LinearLayout.LayoutParams gLp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        gLp.leftMargin = Ui.dp(this, 2);
        this.topBar.addView(gearBtn, gLp);

        FrameLayout.LayoutParams tbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.gravity = Gravity.TOP;
        this.overlay.addView(this.topBar, tbLp);

        // Bottom Bar
        this.bottomBar = new LinearLayout(this);
        this.bottomBar.setOrientation(LinearLayout.VERTICAL);
        this.bottomBar.setBackgroundColor(Ui.withAlpha(Color.BLACK, 180));
        this.bottomBar.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 12));

        // Seek row
        LinearLayout seekRow = new LinearLayout(this);
        seekRow.setOrientation(LinearLayout.HORIZONTAL);
        seekRow.setGravity(Gravity.CENTER_VERTICAL);
        this.posTv = Ui.text(this, "0:00", 11.5f, Color.WHITE, false);
        seekRow.addView(this.posTv, Ui.wrapParams());

        this.seekBar = new SeekBar(this);
        this.seekBar.setMax(1000);
        this.seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && player != null && player.getDuration() > 0) {
                    long target = (player.getDuration() * progress) / 1000L;
                    posTv.setText(formatMs(target));
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
                userSeeking = true;
                handler.removeCallbacks(hideControlsTask);
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
                userSeeking = false;
                if (player != null && player.getDuration() > 0) {
                    long target = (player.getDuration() * sb.getProgress()) / 1000L;
                    player.seekTo(target);
                }
                scheduleAutoHide();
            }
        });
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        sbLp.leftMargin = Ui.dp(this, 6);
        sbLp.rightMargin = Ui.dp(this, 6);
        seekRow.addView(this.seekBar, sbLp);

        this.durTv = Ui.text(this, "0:00", 11.5f, Ui.withAlpha(Color.WHITE, 190), false);
        seekRow.addView(this.durTv, Ui.wrapParams());
        this.bottomBar.addView(seekRow);

        // Action Buttons Row
        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        actRow.setGravity(Gravity.CENTER_VERTICAL);
        actRow.setPadding(0, Ui.dp(this, 6), 0, 0);

        LinearLayout lockBtn = playerIconBtn(Icons.Kind.LOCK, 17, Color.WHITE, () -> setScreenLocked(true));
        actRow.addView(lockBtn, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));

        this.speedChipTv = playerChip(formatSpeed(this.currentSpeed), this::cycleSpeed);
        LinearLayout.LayoutParams spChipLp = Ui.wrapParams();
        spChipLp.leftMargin = Ui.dp(this, 5);
        actRow.addView(this.speedChipTv, spChipLp);

        View leftSpacer = new View(this);
        actRow.addView(leftSpacer, new LinearLayout.LayoutParams(0, 1, 1.0f));

        LinearLayout rewBtn = playerIconBtn(Icons.Kind.REWIND, 20, Color.WHITE, () -> seekRelative(-Settings.playerSeekStepSec(this)));
        actRow.addView(rewBtn, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));

        LinearLayout ppBtn = new LinearLayout(this);
        ppBtn.setGravity(Gravity.CENTER);
        ppBtn.setBackground(Ui.ripple(this, Ui.rounded(acc, 22, this)));
        this.playPauseIcon = Icons.view(this, Icons.Kind.PAUSE, 22, Ui.onAccent(this));
        ppBtn.addView(this.playPauseIcon, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));
        ppBtn.setOnClickListener(v -> togglePlayPause());
        LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(Ui.dp(this, 46), Ui.dp(this, 46));
        ppLp.leftMargin = Ui.dp(this, 10);
        ppLp.rightMargin = Ui.dp(this, 10);
        actRow.addView(ppBtn, ppLp);

        LinearLayout ffBtn = playerIconBtn(Icons.Kind.FAST_FORWARD, 20, Color.WHITE, () -> seekRelative(Settings.playerSeekStepSec(this)));
        actRow.addView(ffBtn, new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 40)));

        View rightSpacer = new View(this);
        actRow.addView(rightSpacer, new LinearLayout.LayoutParams(0, 1, 1.0f));

        this.aspectChipTv = playerChip(this.currentAspect, this::cycleAspect);
        actRow.addView(this.aspectChipTv, Ui.wrapParams());

        LinearLayout rotBtn = playerIconBtn(Icons.Kind.ROTATE, 17, Color.WHITE, this::toggleOrientation);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        rLp.leftMargin = Ui.dp(this, 5);
        actRow.addView(rotBtn, rLp);

        this.bottomBar.addView(actRow);

        FrameLayout.LayoutParams bbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bbLp.gravity = Gravity.BOTTOM;
        this.overlay.addView(this.bottomBar, bbLp);

        this.root.addView(this.overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Unlock button (visible only when locked)
        this.unlockBtn = new LinearLayout(this);
        this.unlockBtn.setGravity(Gravity.CENTER);
        this.unlockBtn.setBackground(Ui.ripple(this, Ui.outlined(Ui.withAlpha(Color.BLACK, 180), Ui.withAlpha(Color.WHITE, 60), 1, 14, this)));
        this.unlockBtn.addView(Icons.view(this, Icons.Kind.UNLOCK, 20, Color.WHITE),
                new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        this.unlockBtn.setVisibility(View.GONE);
        this.unlockBtn.setOnClickListener(v -> setScreenLocked(false));
        FrameLayout.LayoutParams ulLp = new FrameLayout.LayoutParams(Ui.dp(this, 44), Ui.dp(this, 44));
        ulLp.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
        ulLp.leftMargin = Ui.dp(this, 16);
        this.root.addView(this.unlockBtn, ulLp);

        setupTouchGestures();
        setContentView(this.root);
        scheduleAutoHide();
    }

    private String streamTypeLabel() {
        if (isYoutubeStream) return "YouTube · VZDM Player";
        if (streamIsHls || HlsPlaylist.isHlsUrl(streamUrl)) return "HLS Stream";
        if (streamIsDash || DashPlaylist.isDashUrl(streamUrl)) return "DASH Stream";
        return "Video Stream";
    }

    private LinearLayout playerIconBtn(Icons.Kind icon, int dp, int color, Runnable onClick) {
        LinearLayout b = new LinearLayout(this);
        b.setGravity(Gravity.CENTER);
        b.setBackground(Ui.ripple(this, Ui.rounded(Color.TRANSPARENT, 10, this)));
        b.addView(Icons.view(this, icon, dp, color),
                new LinearLayout.LayoutParams(Ui.dp(this, dp), Ui.dp(this, dp)));
        b.setOnClickListener(v -> {
            scheduleAutoHide();
            onClick.run();
        });
        return b;
    }

    private TextView playerChip(String label, Runnable onClick) {
        TextView tv = Ui.text(this, label, 11.0f, Color.WHITE, true);
        tv.setSingleLine(true);
        tv.setIncludeFontPadding(false);
        tv.setBackground(Ui.ripple(this, Ui.outlined(Ui.withAlpha(Color.WHITE, 26), Ui.withAlpha(Color.WHITE, 55), 1, 8, this)));
        tv.setPadding(Ui.dp(this, 9), Ui.dp(this, 5), Ui.dp(this, 9), Ui.dp(this, 5));
        tv.setOnClickListener(v -> {
            scheduleAutoHide();
            onClick.run();
        });
        return tv;
    }

    private boolean needTextureSurface() {
        boolean isNeutral = (filterBrightness == 0 && filterContrast == 100
                && filterSaturation == 100 && filterWarmth == 0);
        return mirrorHorizontal || (Build.VERSION.SDK_INT >= 31 && !isNeutral);
    }

    private void syncVideoSurface(boolean useTexture) {
        if (surfaceView == null || textureView == null) return;
        if (useTexture) {
            if (!usingTextureSurface || textureView.getVisibility() != View.VISIBLE) {
                usingTextureSurface = true;
                textureView.setVisibility(View.VISIBLE);
                if (player != null) {
                    player.clearVideoSurfaceView(surfaceView);
                    player.setVideoTextureView(textureView);
                }
                surfaceView.setVisibility(View.GONE);
            }
        } else {
            if (usingTextureSurface || surfaceView.getVisibility() != View.VISIBLE) {
                usingTextureSurface = false;
                surfaceView.setVisibility(View.VISIBLE);
                if (player != null) {
                    player.clearVideoTextureView(textureView);
                    player.setVideoSurfaceView(surfaceView);
                }
                textureView.setVisibility(View.GONE);
            }
        }
    }

    private void initPlayer() {
        this.okClient = obtainPlayerOkClient(Settings.ignoreSslErrors(this));

        Map<String, String> props = buildCleanHeaders(this.streamHeaders, this.isYoutubeStream);
        this.dsFactory = new YoutubeStreamExtractor.YoutubeChunkedDataSource.Factory(this.okClient, props);

        DefaultRenderersFactory renderersFactory = new DefaultRenderersFactory(this)
                .setEnableDecoderFallback(true);
        DefaultLoadControl loadControl = new DefaultLoadControl.Builder()
                .setBufferDurationsMs(15_000, 45_000, 850, 1_600)
                .setPrioritizeTimeOverSizeThresholds(true)
                .build();

        this.player = new ExoPlayer.Builder(this, renderersFactory)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(this.dsFactory))
                .setLoadControl(loadControl)
                .build();
        this.player.setSeekParameters(SeekParameters.CLOSEST_SYNC);
        this.usingTextureSurface = needTextureSurface();
        if (this.usingTextureSurface) {
            this.textureView.setVisibility(View.VISIBLE);
            this.surfaceView.setVisibility(View.GONE);
            this.player.setVideoTextureView(this.textureView);
        } else {
            this.surfaceView.setVisibility(View.VISIBLE);
            this.textureView.setVisibility(View.GONE);
            this.player.setVideoSurfaceView(this.surfaceView);
        }
        this.player.setRepeatMode(Settings.playerLoop(this) ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        this.player.setPlaybackParameters(new PlaybackParameters(this.currentSpeed));

        this.player.addListener(new Player.Listener() {
            @Override
            public void onVideoSizeChanged(VideoSize videoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoW = videoSize.width;
                    videoH = videoSize.height;
                    applyAspectRatio();
                    String typeTag = isYoutubeStream ? "YouTube"
                            : ((streamIsHls || HlsPlaylist.isHlsUrl(streamUrl)) ? "HLS"
                            : ((streamIsDash || DashPlaylist.isDashUrl(streamUrl)) ? "DASH" : "Video"));
                    metaTv.setText(videoW + "x" + videoH + " · " + typeTag);
                    qualityTopChip.setText(videoH + "p");
                }
            }

            @Override
            public void onPlaybackStateChanged(int state) {
                loadingSpinner.setVisibility((state == Player.STATE_BUFFERING || recoveryInFlight)
                        ? View.VISIBLE : View.GONE);
                if (state == Player.STATE_READY) {
                    recoveryInFlight = false;
                    errorBox.setVisibility(View.GONE);
                    applyAudioBoost();
                    if (controlsVisible) {
                        updateProgressUi();
                    }
                }
                updatePlayPauseIcon();
                syncProgressTicker();
            }

            @Override
            public void onIsPlayingChanged(boolean isPlaying) {
                updatePlayPauseIcon();
                syncProgressTicker();
            }

            @Override
            public void onPlayerError(PlaybackException error) {
                handlePlaybackError(error);
            }
        });

        long resumePos = this.initialStartPosMs > 0L
                ? this.initialStartPosMs
                : Settings.getPlayerPosition(this, this.streamUrl);
        startPlaybackOrResolve(resumePos > 3000L ? resumePos : 0L);
    }

    private Map<String, String> buildCleanHeaders(Map<String, String> src, boolean youtube) {
        Map<String, String> out = new LinkedHashMap<>();
        String ua = null;
        if (src != null) {
            for (Map.Entry<String, String> e : src.entrySet()) {
                String k = e.getKey();
                String v = e.getValue();
                if (k == null || v == null || v.isEmpty()) continue;
                if (k.equalsIgnoreCase(HttpCore.HDR_ORIGIN_TRIGGER_URL)) {
                    this.originTriggerUrl = v;
                    continue;
                }
                if (k.regionMatches(true, 0, "X-VZDM-", 0, 7)) {
                    continue;
                }
                if (k.equalsIgnoreCase("User-Agent")) {
                    ua = v;
                    continue;
                }
                if (youtube && (k.equalsIgnoreCase("Cookie")
                        || k.equalsIgnoreCase("Origin")
                        || k.equalsIgnoreCase("Referer"))) {
                    continue;
                }
                BrowserEngine.putHeaderCanonical(out, k, v);
            }
        }
        if (youtube) {
            if (ua == null || !YoutubeStreamExtractor.isNativeYoutubeClientUa(ua)) {
                String cParam = null;
                try {
                    cParam = Uri.parse(this.streamUrl).getQueryParameter("c");
                } catch (Exception ignored) {
                }
                ua = "IOS".equalsIgnoreCase(cParam)
                        ? YoutubeStreamExtractor.UA_IOS
                        : YoutubeStreamExtractor.UA_ANDROID;
            }
            out.put("User-Agent", ua);
        } else {
            if (ua == null || ua.isEmpty()) {
                String customUa = Settings.customUserAgent(this);
                ua = customUa.isEmpty() ? BrowserEngine.MOBILE_COMPAT_UA : customUa;
            }
            out.put("User-Agent", ua);
        }
        return out;
    }

    private int detectInitialMode() {
        if (streamIsHls || HlsPlaylist.isHlsUrl(streamUrl)
                || streamMime.toLowerCase(Locale.US).contains("mpegurl")) {
            return MODE_HLS;
        }
        if (streamIsDash || DashPlaylist.isDashUrl(streamUrl)
                || DashPlaylist.isDashMime(streamMime)) {
            return MODE_DASH;
        }
        return MODE_AUTO;
    }

    private void startPlaybackOrResolve(long startPosMs) {
        // Check if streamUrl is a YouTube watch/shorts/embed URL (or broken non-googlevideo YouTube link)
        String ytId = YoutubeStreamExtractor.extractVideoId(this.streamUrl);
        if (ytId == null && this.isYoutubeStream
                && !this.streamUrl.contains("googlevideo.com")) {
            ytId = YoutubeStreamExtractor.extractVideoId(this.pageUrl);
        }
        if (ytId != null) {
            resolveAndPlayYoutube(ytId, false, startPosMs);
            return;
        }
        dsFactory.setDefaultHeaders(buildCleanHeaders(this.streamHeaders, this.isYoutubeStream));
        loadMediaSource(detectInitialMode(), startPosMs);
    }

    private void resolveAndPlayYoutube(final String videoId, final boolean forceRefresh, final long startPosMs) {
        this.recoveryInFlight = true;
        this.isYoutubeStream = true;
        this.loadingSpinner.setVisibility(View.VISIBLE);
        this.errorBox.setVisibility(View.GONE);
        this.metaTv.setText("Memuat stream YouTube HD...");

        YoutubeStreamExtractor.resolveAsync(videoId, forceRefresh, resolved -> {
            if (destroyed) return;
            recoveryInFlight = false;
            if (resolved == null || resolved.streams.isEmpty()) {
                showTerminalError("Gagal memuat stream YouTube. Periksa koneksi internet lalu ketuk Coba lagi.");
                return;
            }
            if (!resolved.title.isEmpty() && ("VZDM Player".equals(this.streamTitle)
                    || this.streamTitle.startsWith("watch") || this.streamTitle.contains("YouTube"))) {
                this.streamTitle = resolved.title;
                this.titleTv.setText(this.streamTitle);
            }

            this.altUrls.clear();
            this.altAudios.clear();
            this.altLabels.clear();
            this.altUas.clear();
            for (YoutubeStreamExtractor.StreamOption opt : resolved.streams) {
                if (opt.isAudioOnly && resolved.streams.size() > 1) continue;
                this.altUrls.add(opt.videoUrl);
                this.altAudios.add(opt.audioUrl);
                this.altLabels.add(opt.label);
                this.altUas.add(opt.userAgent);
            }

            YoutubeStreamExtractor.StreamOption pick = null;
            for (YoutubeStreamExtractor.StreamOption opt : resolved.streams) {
                if (!opt.isAudioOnly && !failedUrls.contains(opt.videoUrl)) {
                    if (pick == null) pick = opt;
                    if (!opt.isHls && opt.height == 720) {
                        pick = opt;
                        break;
                    }
                }
            }
            if (pick == null) pick = resolved.preferredPlaybackStream();
            if (pick == null) {
                showTerminalError("Tidak ada format video YouTube yang kompatibel.");
                return;
            }

            applyYoutubeStreamOption(pick.videoUrl, pick.audioUrl, pick.label, pick.userAgent, pick.isHls, startPosMs);
        });
    }

    private void applyYoutubeStreamOption(String url, String audioUrl, String label,
                                          String ua, boolean isHls, long startPosMs) {
        this.streamUrl = url;
        this.streamAudioUrl = audioUrl != null ? audioUrl : "";
        this.streamIsHls = isHls || HlsPlaylist.isHlsUrl(url);
        this.streamIsDash = false;
        this.isYoutubeStream = true;

        Map<String, String> ytHdrs = new LinkedHashMap<>();
        ytHdrs.put("User-Agent", (ua != null && !ua.isEmpty()) ? ua : YoutubeStreamExtractor.UA_ANDROID);
        this.dsFactory.setDefaultHeaders(ytHdrs);

        if (label != null && !label.isEmpty()) {
            this.qualityTopChip.setText(label);
        }
        this.metaTv.setText("YouTube · " + (label != null ? label : "HD"));
        loadMediaSource(this.streamIsHls ? MODE_HLS : MODE_PROGRESSIVE, startPosMs);
    }

    private void handlePlaybackError(PlaybackException error) {
        if (destroyed || recoveryInFlight) return;
        final long curPos = player != null ? Math.max(0L, player.getCurrentPosition()) : 0L;
        failedUrls.add(this.streamUrl);

        // 1. YouTube automatic failover across alternate streams & fresh Innertube token refresh
        if (this.isYoutubeStream) {
            for (int i = 0; i < altUrls.size(); i++) {
                String candUrl = altUrls.get(i);
                if (candUrl != null && !candUrl.isEmpty() && !failedUrls.contains(candUrl)) {
                    String candAudio = i < altAudios.size() ? altAudios.get(i) : "";
                    String candLbl = i < altLabels.size() ? altLabels.get(i) : "Auto";
                    String candUa = i < altUas.size() ? altUas.get(i) : "";
                    boolean candHls = HlsPlaylist.isHlsUrl(candUrl) || candUrl.contains("/manifest/hls");
                    applyYoutubeStreamOption(candUrl, candAudio, candLbl, candUa, candHls, curPos);
                    return;
                }
            }
            if (!ytRefreshTried) {
                ytRefreshTried = true;
                String vid = YoutubeStreamExtractor.extractVideoId(this.pageUrl);
                if (vid == null) vid = YoutubeStreamExtractor.extractVideoId(this.streamUrl);
                if (vid != null) {
                    failedUrls.clear();
                    resolveAndPlayYoutube(vid, true, curPos);
                    return;
                }
            }
            showTerminalError("Gagal memutar stream YouTube (" + error.getErrorCodeName() + ")");
            return;
        }

        // 2. Hardware codec / AV1 unsupported on device -> immediately switch to H.264 / lower-res alternate stream!
        int ec = error != null ? error.errorCode : 0;
        boolean codecError = (ec == PlaybackException.ERROR_CODE_DECODER_INIT_FAILED
                || ec == PlaybackException.ERROR_CODE_DECODING_FAILED
                || ec == PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED
                || ec == PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES);
        if (codecError && !altUrls.isEmpty()) {
            int bestIdx = -1;
            for (int i = 0; i < altUrls.size(); i++) {
                String cand = altUrls.get(i);
                if (cand == null || cand.isEmpty() || failedUrls.contains(cand)) continue;
                if (bestIdx < 0) bestIdx = i;
                String low = cand.toLowerCase(Locale.US);
                if (!low.contains("av1") && !low.contains("av01")) {
                    bestIdx = i;
                    break;
                }
            }
            if (bestIdx >= 0) {
                String nextUrl = altUrls.get(bestIdx);
                this.streamUrl = nextUrl;
                this.streamAudioUrl = bestIdx < altAudios.size() ? altAudios.get(bestIdx) : "";
                this.streamIsHls = HlsPlaylist.isHlsUrl(nextUrl);
                this.streamIsDash = DashPlaylist.isDashUrl(nextUrl);
                String lbl = bestIdx < altLabels.size() ? altLabels.get(bestIdx) : "";
                if (!lbl.isEmpty()) qualityTopChip.setText(lbl);
                loadMediaSource(detectInitialMode(), curPos);
                return;
            }
        }

        // 3. Non-YouTube intelligent magic-byte & header-profile recovery
        recoverNonYoutubeStreamAsync(curPos, error);
    }

    private void recoverNonYoutubeStreamAsync(final long resumePos, final PlaybackException origError) {
        this.recoveryInFlight = true;
        this.loadingSpinner.setVisibility(View.VISIBLE);
        this.errorBox.setVisibility(View.GONE);
        final String targetUrl = this.streamUrl;
        final Map<String, String> baseHdrs = new LinkedHashMap<>(this.dsFactory.getDefaultHeaders());
        final String tabPage = this.pageUrl;

        PROBE_EXEC.execute(() -> {
            // Build 4 header profiles to heal CORS Origin / Referer / Cookie CDN rejections
            List<Map<String, String>> profiles = new ArrayList<>();
            profiles.add(new LinkedHashMap<>(baseHdrs));

            // Profile 1: Strip Origin (fixes CDNs returning 403 HTML when unsolicited Origin is sent)
            Map<String, String> noOrigin = new LinkedHashMap<>();
            for (Map.Entry<String, String> e : baseHdrs.entrySet()) {
                if (!"Origin".equalsIgnoreCase(e.getKey())) noOrigin.put(e.getKey(), e.getValue());
            }
            profiles.add(noOrigin);

            // Profile 2: Explicit Referer + Origin from Referer or pageUrl
            String ref = BrowserEngine.getHeaderIgnoreCase(baseHdrs, "Referer");
            if ((ref == null || ref.isEmpty()) && !tabPage.isEmpty()) ref = tabPage;
            if (ref != null && ref.startsWith("http")) {
                Map<String, String> withOrigin = new LinkedHashMap<>(noOrigin);
                BrowserEngine.putHeaderCanonical(withOrigin, "Referer", ref);
                String org = HttpCore.originOf(ref);
                if (org != null) {
                    if (org.endsWith("/")) org = org.substring(0, org.length() - 1);
                    BrowserEngine.putHeaderCanonical(withOrigin, "Origin", org);
                }
                profiles.add(withOrigin);
            }

            // Profile 3: Target URL's own origin as Referer, no Origin
            String selfOrg = HttpCore.originOf(targetUrl);
            if (selfOrg != null) {
                Map<String, String> selfRef = new LinkedHashMap<>(noOrigin);
                BrowserEngine.putHeaderCanonical(selfRef, "Referer", selfOrg);
                profiles.add(selfRef);
            }

            int detectedMode = -1;
            Map<String, String> winningHeaders = null;
            String extractedMediaFromHtml = null;
            boolean sawHtmlResponse = false;
            int lastHttpCode = 0;

            for (Map<String, String> prof : profiles) {
                Request.Builder rb = new Request.Builder()
                        .url(targetUrl)
                        .header("Range", "bytes=0-16383")
                        .get();
                for (Map.Entry<String, String> e : prof.entrySet()) {
                    if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) {
                        rb.header(e.getKey(), e.getValue());
                    }
                }
                try (Response resp = okClient.newCall(rb.build()).execute()) {
                    lastHttpCode = resp.code();
                    if (lastHttpCode < 200 || lastHttpCode >= 400) {
                        continue;
                    }
                    String ct = resp.header("Content-Type", "");
                    String ctLow = ct != null ? ct.toLowerCase(Locale.US) : "";
                    ResponseBody body = resp.body();
                    byte[] sample = body != null ? readUpTo(body.byteStream(), 32768) : new byte[0];
                    String headText = new String(sample, java.nio.charset.StandardCharsets.UTF_8)
                            .replace("\uFEFF", "").trim();
                    String headLow = headText.length() > 600
                            ? headText.substring(0, 600).toLowerCase(Locale.US)
                            : headText.toLowerCase(Locale.US);

                    if (headText.startsWith("#EXTM3U") || ctLow.contains("mpegurl") || ctLow.contains("vnd.apple")) {
                        detectedMode = MODE_HLS;
                        winningHeaders = prof;
                        break;
                    }
                    if (headText.contains("<MPD") || headText.contains("<mpd")
                            || ctLow.contains("dash+xml") || ctLow.contains("mpeg.dash.mpd")) {
                        detectedMode = MODE_DASH;
                        winningHeaders = prof;
                        break;
                    }
                    if (ctLow.contains("text/html") || headLow.startsWith("<!doctype html")
                            || headLow.startsWith("<html") || headLow.contains("<head") || headLow.contains("<body")) {
                        sawHtmlResponse = true;
                        if (extractedMediaFromHtml == null) {
                            extractedMediaFromHtml = extractStreamUrlFromHtml(headText, targetUrl);
                        }
                        continue;
                    }
                    if (ctLow.startsWith("video/") || ctLow.startsWith("audio/")
                            || ctLow.contains("octet-stream") || looksLikeBinaryMedia(sample)) {
                        detectedMode = MODE_PROGRESSIVE;
                        winningHeaders = prof;
                        break;
                    }
                } catch (Exception ignored) {
                }
            }

            final int winMode = detectedMode;
            final Map<String, String> winHdrs = winningHeaders;
            final String htmlStream = extractedMediaFromHtml;
            final boolean wasHtml = sawHtmlResponse;
            final int finalHttp = lastHttpCode;

            handler.post(() -> {
                if (destroyed) return;
                recoveryInFlight = false;

                // Case A: Identified true stream format & working header profile!
                if (winMode > 0 && winHdrs != null) {
                    int prevMode = detectInitialMode();
                    boolean headersChanged = !winHdrs.equals(baseHdrs);
                    if (winMode != prevMode || headersChanged) {
                        streamIsHls = (winMode == MODE_HLS);
                        streamIsDash = (winMode == MODE_DASH);
                        dsFactory.setDefaultHeaders(winHdrs);
                        loadMediaSource(winMode, resumePos);
                        return;
                    }
                }

                // Case B: URL was an HTML embed/watch page containing a real .m3u8/.mpd/.mp4 URL!
                if (htmlStream != null && !htmlStream.isEmpty() && !failedUrls.contains(htmlStream)) {
                    Map<String, String> embedHdrs = new LinkedHashMap<>(noOrigin);
                    BrowserEngine.putHeaderCanonical(embedHdrs, "Referer", targetUrl);
                    this.streamUrl = htmlStream;
                    this.streamIsHls = HlsPlaylist.isHlsUrl(htmlStream);
                    this.streamIsDash = DashPlaylist.isDashUrl(htmlStream);
                    dsFactory.setDefaultHeaders(embedHdrs);
                    loadMediaSource(detectInitialMode(), resumePos);
                    return;
                }

                // Case C: Try next untried alternate stream detected on the tab
                for (int i = 0; i < altUrls.size(); i++) {
                    String nextUrl = altUrls.get(i);
                    if (nextUrl != null && !nextUrl.isEmpty() && !failedUrls.contains(nextUrl)) {
                        this.streamUrl = nextUrl;
                        this.streamAudioUrl = i < altAudios.size() ? altAudios.get(i) : "";
                        this.streamIsHls = HlsPlaylist.isHlsUrl(nextUrl);
                        this.streamIsDash = DashPlaylist.isDashUrl(nextUrl);
                        String lbl = i < altLabels.size() ? altLabels.get(i) : "";
                        if (!lbl.isEmpty()) qualityTopChip.setText(lbl);
                        loadMediaSource(detectInitialMode(), resumePos);
                        return;
                    }
                }

                // Case D: Terminal error with clear human-readable diagnostics
                if (wasHtml) {
                    showTerminalError("Tautan mengembalikan halaman web (HTML) atau sesi video kedaluwarsa. Putar video di browser terlebih dahulu lalu ketuk Putar.");
                } else if (finalHttp == 403 || finalHttp == 401) {
                    showTerminalError("Akses stream ditolak server (HTTP " + finalHttp + "). Muat ulang halaman video lalu coba lagi.");
                } else {
                    showTerminalError("Gagal memutar stream: " + origError.getErrorCodeName());
                }
            });
        });
    }

    private static byte[] readUpTo(java.io.InputStream in, int maxBytes) throws java.io.IOException {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        while (total < maxBytes) {
            int r = in.read(buf, 0, Math.min(buf.length, maxBytes - total));
            if (r <= 0) break;
            bos.write(buf, 0, r);
            total += r;
        }
        return bos.toByteArray();
    }

    private static boolean looksLikeBinaryMedia(byte[] b) {
        if (b == null || b.length < 12) return false;
        // MP4 / fMP4: bytes 4..7 == 'ftyp' or 'moov' or 'moof' or 'styp'
        if ((b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p')
                || (b[4] == 's' && b[5] == 't' && b[6] == 'y' && b[7] == 'p')
                || (b[4] == 'm' && b[5] == 'o' && b[6] == 'o' && b[7] == 'v')
                || (b[4] == 'm' && b[5] == 'o' && b[6] == 'o' && b[7] == 'f')) {
            return true;
        }
        // Matroska / WebM EBML header: 0x1A 0x45 0xDF 0xA3
        if ((b[0] & 0xFF) == 0x1A && (b[1] & 0xFF) == 0x45
                && (b[2] & 0xFF) == 0xDF && (b[3] & 0xFF) == 0xA3) {
            return true;
        }
        // Ogg ('OggS'), FLV ('FLV'), ID3 ('ID3'), MPEG-TS sync byte 0x47
        if ((b[0] == 'O' && b[1] == 'g' && b[2] == 'g' && b[3] == 'S')
                || (b[0] == 'F' && b[1] == 'L' && b[2] == 'V')
                || (b[0] == 'I' && b[1] == 'D' && b[2] == '3')
                || ((b[0] & 0xFF) == 0x47 && b.length > 188 && (b[188] & 0xFF) == 0x47)) {
            return true;
        }
        return false;
    }

    private static String extractStreamUrlFromHtml(String html, String baseUrl) {
        if (html == null || html.isEmpty()) return null;
        Matcher m = HTML_MEDIA_RE.matcher(html);
        String bestHlsDash = null;
        String bestDirect = null;
        while (m.find()) {
            String raw = m.group(0)
                    .replace("\\/", "/")
                    .replace("\\u0026", "&")
                    .replace("&amp;", "&");
            if (BrowserEngine.isSegmentOrJunkMediaUrl(raw, "")) continue;
            if (raw.equalsIgnoreCase(baseUrl)) continue;
            if (HlsPlaylist.isHlsUrl(raw) || DashPlaylist.isDashUrl(raw)) {
                bestHlsDash = raw;
                break;
            }
            if (bestDirect == null) {
                bestDirect = raw;
            }
        }
        return bestHlsDash != null ? bestHlsDash : bestDirect;
    }

    private void showTerminalError(String msg) {
        loadingSpinner.setVisibility(View.GONE);
        errorMsgTv.setText(msg);
        errorBox.setVisibility(View.VISIBLE);
    }

    private void loadMediaSource(int forceMode, long startPosMs) {
        if (player == null || dsFactory == null) return;
        MediaSource source = buildMediaSourceFor(this.streamUrl, this.streamAudioUrl, forceMode);
        player.setMediaSource(source);
        if (startPosMs > 0L) {
            player.seekTo(startPosMs);
        }
        player.prepare();
        player.setPlayWhenReady(true);
    }

    private MediaSource buildMediaSourceFor(String url, String audioUrl, int forceMode) {
        MediaItem.Builder mb = new MediaItem.Builder().setUri(Uri.parse(url));
        MediaSource videoSrc;
        if (forceMode == MODE_HLS || (forceMode == MODE_AUTO && (streamIsHls || HlsPlaylist.isHlsUrl(url)))) {
            mb.setMimeType(MimeTypes.APPLICATION_M3U8);
            videoSrc = new HlsMediaSource.Factory(dsFactory).createMediaSource(mb.build());
        } else if (forceMode == MODE_DASH || (forceMode == MODE_AUTO && (streamIsDash || DashPlaylist.isDashUrl(url)))) {
            mb.setMimeType(MimeTypes.APPLICATION_MPD);
            videoSrc = new DashMediaSource.Factory(dsFactory).createMediaSource(mb.build());
        } else if (forceMode == MODE_PROGRESSIVE) {
            videoSrc = new ProgressiveMediaSource.Factory(dsFactory).createMediaSource(mb.build());
        } else {
            videoSrc = new DefaultMediaSourceFactory(dsFactory).createMediaSource(mb.build());
        }

        if (audioUrl != null && !audioUrl.isEmpty() && !audioUrl.equals(url)) {
            MediaSource audioSrc = new ProgressiveMediaSource.Factory(dsFactory)
                    .createMediaSource(MediaItem.fromUri(Uri.parse(audioUrl)));
            return new MergingMediaSource(videoSrc, audioSrc);
        }
        return videoSrc;
    }

    // === Real-Time Video Filter & Color Engine ===

    private void applyFilterPreset(String preset) {
        this.filterPreset = preset;
        switch (preset) {
            case "Vivid":
                filterBrightness = 4; filterContrast = 116; filterSaturation = 138; filterWarmth = 4; filterBlueLight = 0;
                break;
            case "Bioskop":
                filterBrightness = -4; filterContrast = 114; filterSaturation = 92; filterWarmth = 12; filterBlueLight = 8;
                break;
            case "Anime":
                filterBrightness = 6; filterContrast = 112; filterSaturation = 148; filterWarmth = 0; filterBlueLight = 0;
                break;
            case "Hangat":
                filterBrightness = 2; filterContrast = 104; filterSaturation = 108; filterWarmth = 28; filterBlueLight = 16;
                break;
            case "Sejuk":
                filterBrightness = 2; filterContrast = 105; filterSaturation = 104; filterWarmth = -26; filterBlueLight = 0;
                break;
            case "Malam":
                filterBrightness = -10; filterContrast = 96; filterSaturation = 88; filterWarmth = 20; filterBlueLight = 42;
                break;
            case "Monokrom":
                filterBrightness = 0; filterContrast = 115; filterSaturation = 0; filterWarmth = 0; filterBlueLight = 0;
                break;
            default:
                filterBrightness = 0; filterContrast = 100; filterSaturation = 100; filterWarmth = 0; filterBlueLight = 0;
                break;
        }
        applyVideoFilter();
    }

    private void applyVideoFilter() {
        if (textureView == null || surfaceView == null) return;
        boolean isNeutral = (filterBrightness == 0 && filterContrast == 100
                && filterSaturation == 100 && filterWarmth == 0);
        boolean useTexture = needTextureSurface();
        syncVideoSurface(useTexture);
        applyAspectRatio();

        if (useTexture) {
            textureView.setScaleX(mirrorHorizontal ? -1.0f : 1.0f);
            if (Build.VERSION.SDK_INT >= 31) {
                if (isNeutral) {
                    textureView.setRenderEffect(null);
                } else {
                    ColorMatrix cm = new ColorMatrix();
                    ColorMatrix sat = new ColorMatrix();
                    sat.setSaturation(filterSaturation / 100.0f);
                    cm.postConcat(sat);

                    float c = filterContrast / 100.0f;
                    float t = 128.0f * (1.0f - c) + (filterBrightness * 2.2f);
                    float warmR = 1.0f + (filterWarmth > 0 ? filterWarmth * 0.005f : filterWarmth * 0.003f);
                    float warmB = 1.0f - (filterWarmth > 0 ? filterWarmth * 0.005f : filterWarmth * 0.004f);
                    ColorMatrix bcw = new ColorMatrix(new float[]{
                            c * warmR, 0, 0, 0, t,
                            0, c, 0, 0, t,
                            0, 0, c * warmB, 0, t,
                            0, 0, 0, 1, 0
                    });
                    cm.postConcat(bcw);
                    textureView.setRenderEffect(RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(cm)));
                }
            }
        } else if (Build.VERSION.SDK_INT >= 31) {
            textureView.setRenderEffect(null);
        }

        // Universal overlay for Blue-Light Comfort Shield + fallback brightness/warmth on API 26-30
        if (filterOverlay != null) {
            int overlayColor = Color.TRANSPARENT;
            if (filterBlueLight > 0) {
                int alpha = Math.min(145, Math.round(filterBlueLight * 1.65f));
                overlayColor = Color.argb(alpha, 255, 165, 60);
            } else if (Build.VERSION.SDK_INT < 31 && !isNeutral) {
                if (filterBrightness < 0) {
                    int dimA = Math.min(160, Math.round((-filterBrightness) * 2.8f));
                    overlayColor = Color.argb(dimA, 0, 0, 0);
                } else if (filterWarmth > 8) {
                    int wA = Math.min(85, Math.round(filterWarmth * 1.4f));
                    overlayColor = Color.argb(wA, 255, 175, 80);
                } else if (filterWarmth < -8) {
                    int cA = Math.min(80, Math.round((-filterWarmth) * 1.3f));
                    overlayColor = Color.argb(cA, 80, 165, 255);
                }
            }
            if (overlayColor == Color.TRANSPARENT) {
                filterOverlay.setVisibility(View.GONE);
            } else {
                filterOverlay.setBackgroundColor(overlayColor);
                filterOverlay.setVisibility(View.VISIBLE);
            }
        }
    }

    private void applyAudioBoost() {
        if (player == null) return;
        try {
            int sessionId = player.getAudioSessionId();
            if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId == 0) return;
            if (audioBoostPct <= 100) {
                if (loudnessEnhancer != null) {
                    loudnessEnhancer.setEnabled(false);
                }
                return;
            }
            if (loudnessEnhancer == null) {
                loudnessEnhancer = new LoudnessEnhancer(sessionId);
            }
            // 100% -> 0 mB, 200% -> +1200 mB (+12 dB clean boost)
            int gainMb = (audioBoostPct - 100) * 12;
            loudnessEnhancer.setTargetGain(gainMb);
            loudnessEnhancer.setEnabled(true);
        } catch (Exception ignored) {
        }
    }

    private void showFilterSheet() {
        handler.removeCallbacks(hideControlsTask);
        LinearLayout sheet = AppDialog.sheet(this, "Filter & Warna Video",
                Build.VERSION.SDK_INT >= 31
                        ? "Pratinjau langsung secara real-time saat video diputar"
                        : "Filter kenyamanan & warna langsung di pemutar");
        final Dialog[] dlgRef = new Dialog[1];

        final LinearLayout presetsBox = new LinearLayout(this);
        presetsBox.setOrientation(LinearLayout.VERTICAL);
        sheet.addView(presetsBox);

        final LinearLayout slidersBox = new LinearLayout(this);
        slidersBox.setOrientation(LinearLayout.VERTICAL);
        sheet.addView(slidersBox);

        final Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            presetsBox.removeAllViews();
            slidersBox.removeAllViews();

            addChipRow(presetsBox, "Preset Filter", Settings.PLAYER_FILTER_PRESETS, filterPreset, val -> {
                applyFilterPreset(val);
                paint[0].run();
            });

            addFilterSlider(slidersBox, "Kecerahan Video", filterBrightness + 50, 100,
                    (filterBrightness > 0 ? "+" : "") + filterBrightness + "%", p -> {
                        filterBrightness = p - 50;
                        filterPreset = "Kustom";
                        applyVideoFilter();
                    });
            addFilterSlider(slidersBox, "Kontras", filterContrast - 50, 100,
                    filterContrast + "%", p -> {
                        filterContrast = p + 50;
                        filterPreset = "Kustom";
                        applyVideoFilter();
                    });
            addFilterSlider(slidersBox, "Saturasi Warna", filterSaturation, 200,
                    filterSaturation + "%", p -> {
                        filterSaturation = p;
                        filterPreset = "Kustom";
                        applyVideoFilter();
                    });
            addFilterSlider(slidersBox, "Temperatur (Sejuk / Hangat)", filterWarmth + 50, 100,
                    (filterWarmth > 0 ? "+" : "") + filterWarmth, p -> {
                        filterWarmth = p - 50;
                        filterPreset = "Kustom";
                        applyVideoFilter();
                    });
            addFilterSlider(slidersBox, "Filter Cahaya Biru (Malam)", filterBlueLight, 80,
                    filterBlueLight + "%", p -> {
                        filterBlueLight = p;
                        filterPreset = "Kustom";
                        applyVideoFilter();
                    });

            Button flipBtn = AppDialog.secondaryButton(this,
                    "Cermin Horizontal (Flip): " + (mirrorHorizontal ? "Aktif" : "Mati"));
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flp.topMargin = Ui.dp(this, 10);
            flipBtn.setOnClickListener(v -> {
                mirrorHorizontal = !mirrorHorizontal;
                applyVideoFilter();
                paint[0].run();
            });
            slidersBox.addView(flipBtn, flp);
        };
        paint[0].run();

        Button resetBtn = AppDialog.secondaryButton(this, "Reset");
        Button saveBtn = AppDialog.primaryButton(this, "Simpan Default");
        sheet.addView(AppDialog.buttonRow(this, resetBtn, saveBtn));

        dlgRef[0] = AppDialog.show(this, sheet, true);
        // Lighten dialog dim so user sees the live video filter change clearly behind the sheet!
        if (dlgRef[0].getWindow() != null) {
            dlgRef[0].getWindow().setDimAmount(0.25f);
        }
        dlgRef[0].setOnDismissListener(d -> scheduleAutoHide());

        resetBtn.setOnClickListener(v -> {
            mirrorHorizontal = false;
            applyFilterPreset("Normal");
            Settings.resetPlayerFilters(this);
            paint[0].run();
            Toast.makeText(this, "Filter video direset", Toast.LENGTH_SHORT).show();
        });
        saveBtn.setOnClickListener(v -> {
            Settings.setPlayerFilterPreset(this, filterPreset);
            Settings.setPlayerFilterBrightness(this, filterBrightness);
            Settings.setPlayerFilterContrast(this, filterContrast);
            Settings.setPlayerFilterSaturation(this, filterSaturation);
            Settings.setPlayerFilterWarmth(this, filterWarmth);
            Settings.setPlayerFilterBlueLight(this, filterBlueLight);
            Toast.makeText(this, "Filter video disimpan sebagai default", Toast.LENGTH_SHORT).show();
            dlgRef[0].dismiss();
        });
    }

    private void addFilterSlider(LinearLayout parent, String label, int value, int max,
                                 String valText, java.util.function.IntConsumer onChange) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, Ui.dp(this, 8), 0, 0);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.addView(Ui.text(this, label, 12.0f, Ui.text(this), false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        final TextView vTv = Ui.text(this, valText, 12.0f, Ui.accent(this), true);
        hdr.addView(vTv, Ui.wrapParams());
        row.addView(hdr);

        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(Math.max(0, Math.min(max, value)));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                onChange.accept(progress);
                if (label.contains("Kecerahan")) {
                    int b = progress - 50;
                    vTv.setText((b > 0 ? "+" : "") + b + "%");
                } else if (label.contains("Kontras")) {
                    vTv.setText((progress + 50) + "%");
                } else if (label.contains("Temperatur")) {
                    int w = progress - 50;
                    vTv.setText((w > 0 ? "+" : "") + w);
                } else {
                    vTv.setText(progress + "%");
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        row.addView(sb, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(row);
    }

    private void showQualityTrackSheet() {
        handler.removeCallbacks(hideControlsTask);
        LinearLayout sheet = AppDialog.sheet(this, "Kualitas & Track Video",
                "Pilih resolusi stream atau track audio");
        final Dialog[] dlgRef = new Dialog[1];
        int smallR = Ui.smallRadius(this);
        boolean anyOption = false;

        // 1. Alternate streams detected on page (e.g., YouTube 1080p / 720p / 480p / 360p)
        if (altUrls.size() > 1) {
            TextView hdr = Ui.text(this, "KUALITAS STREAM TERDETEKSI", 11.0f, Ui.muted(this), true);
            hdr.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
            sheet.addView(hdr);
            for (int i = 0; i < altUrls.size(); i++) {
                final String u = altUrls.get(i);
                final String au = i < altAudios.size() ? altAudios.get(i) : "";
                final String lbl = altLabels.get(i);
                final String ua = i < altUas.size() ? altUas.get(i) : "";
                boolean active = u.equals(this.streamUrl);
                LinearLayout row = trackRow(lbl, active, smallR, () -> {
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    long curPos = player != null ? Math.max(0L, player.getCurrentPosition()) : 0L;
                    failedUrls.remove(u);
                    errorBox.setVisibility(View.GONE);
                    loadingSpinner.setVisibility(View.VISIBLE);
                    if (isYoutubeStream) {
                        boolean isHlsOpt = HlsPlaylist.isHlsUrl(u) || u.contains("/manifest/hls");
                        applyYoutubeStreamOption(u, au, lbl, ua, isHlsOpt, curPos);
                    } else {
                        this.streamUrl = u;
                        this.streamAudioUrl = au != null ? au : "";
                        this.streamIsHls = HlsPlaylist.isHlsUrl(u);
                        this.streamIsDash = DashPlaylist.isDashUrl(u);
                        loadMediaSource(detectInitialMode(), curPos);
                        qualityTopChip.setText(lbl);
                    }
                    showHud(Icons.Kind.VIDEO, "Kualitas: " + lbl);
                });
                sheet.addView(row);
                anyOption = true;
            }
        }

        // 2. Native ExoPlayer ABR Video Tracks (HLS / DASH manifests)
        if (player != null) {
            Tracks tracks = player.getCurrentTracks();
            List<TrackGroup> videoGroups = new ArrayList<>();
            List<int[]> videoEntries = new ArrayList<>(); // [groupIdx, trackIdx, height, bitrate]
            for (Tracks.Group g : tracks.getGroups()) {
                if (g.getType() == C.TRACK_TYPE_VIDEO && g.length > 0) {
                    int gIdx = videoGroups.size();
                    videoGroups.add(g.getMediaTrackGroup());
                    for (int t = 0; t < g.length; t++) {
                        if (g.isTrackSupported(t)) {
                            Format f = g.getTrackFormat(t);
                            videoEntries.add(new int[]{gIdx, t, f.height, f.bitrate});
                        }
                    }
                }
            }
            if (videoEntries.size() > 1) {
                TextView hdr = Ui.text(this, "RESOLUSI ADAPTIF (HLS / DASH)", 11.0f, Ui.muted(this), true);
                hdr.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
                sheet.addView(hdr);

                boolean isAuto = player.getTrackSelectionParameters().overrides.isEmpty();
                sheet.addView(trackRow("Otomatis (Adaptif)", isAuto, smallR, () -> {
                    player.setTrackSelectionParameters(
                            player.getTrackSelectionParameters().buildUpon()
                                    .clearOverridesOfType(C.TRACK_TYPE_VIDEO).build());
                    qualityTopChip.setText("Auto");
                    showHud(Icons.Kind.VIDEO, "Kualitas: Otomatis");
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                }));

                videoEntries.sort((a, b) -> {
                    int c = Integer.compare(b[2], a[2]);
                    return c != 0 ? c : Integer.compare(b[3], a[3]);
                });
                for (int[] e : videoEntries) {
                    final TrackGroup tg = videoGroups.get(e[0]);
                    final int tIdx = e[1];
                    final int h = e[2];
                    final int br = e[3];
                    String lbl = (h > 0 ? (h + "p") : "Video") + (br > 0 ? (" · " + Fmt.bitrate(br)) : "");
                    boolean sel = !isAuto && h > 0 && h == videoH;
                    sheet.addView(trackRow(lbl, sel, smallR, () -> {
                        player.setTrackSelectionParameters(
                                player.getTrackSelectionParameters().buildUpon()
                                        .setOverrideForType(new TrackSelectionOverride(tg, tIdx)).build());
                        qualityTopChip.setText(h > 0 ? (h + "p") : "Manual");
                        showHud(Icons.Kind.VIDEO, "Kualitas: " + lbl);
                        if (dlgRef[0] != null) dlgRef[0].dismiss();
                    }));
                }
                anyOption = true;
            }
        }

        if (!anyOption) {
            TextView info = Ui.text(this,
                    "Video ini hanya menyediakan 1 resolusi (" + (videoW > 0 ? (videoW + "x" + videoH) : "tunggal") + ").",
                    13.0f, Ui.muted(this), false);
            info.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 4));
            sheet.addView(info);
        }

        Button close = AppDialog.secondaryButton(this, "Tutup");
        sheet.addView(AppDialog.buttonRow(this, close, null));
        dlgRef[0] = AppDialog.show(this, sheet, true);
        dlgRef[0].setOnDismissListener(d -> scheduleAutoHide());
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private LinearLayout trackRow(String label, boolean selected, int smallR, Runnable onTap) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.ripple(this, selected
                ? Ui.outlined(Ui.accentSoft(this), Ui.accent(this), 1, smallR, this)
                : Ui.outlined(Ui.cardAlt(this), Ui.border(this), 1, smallR, this)));
        row.setPadding(Ui.dp(this, 13), Ui.dp(this, 10), Ui.dp(this, 13), Ui.dp(this, 10));
        row.addView(Ui.text(this, label, 13.5f, selected ? Ui.accent(this) : Ui.text(this), selected),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        if (selected) {
            row.addView(Icons.view(this, Icons.Kind.CHECK, 16, Ui.accent(this)),
                    new LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16)));
        }
        row.setOnClickListener(v -> onTap.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 6);
        row.setLayoutParams(lp);
        return row;
    }

    private void setupTouchGestures() {
        this.tapDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                if (screenLocked) {
                    unlockBtn.setVisibility(unlockBtn.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
                    return true;
                }
                setControlsVisible(!controlsVisible);
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (screenLocked) return true;
                int step = Settings.playerSeekStepSec(VzdmPlayerActivity.this);
                boolean left = e.getX() < (root.getWidth() / 2.0f);
                seekRelative(left ? -step : step);
                return true;
            }
        });

        this.root.setOnTouchListener((v, ev) -> {
            tapDetector.onTouchEvent(ev);
            if (screenLocked) return true;

            int w = Math.max(1, root.getWidth());
            int h = Math.max(1, root.getHeight());
            int slop = Ui.dp(this, 18);

            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = ev.getX();
                    downY = ev.getY();
                    activeGesture = GESTURE_NONE;
                    WindowManager.LayoutParams lp = getWindow().getAttributes();
                    startBright = lp.screenBrightness < 0 ? 0.5f : lp.screenBrightness;
                    lastAppliedBright = startBright;
                    startVol = audioManager != null ? audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) : 0;
                    lastAppliedVol = startVol;
                    startSeekPos = player != null ? player.getCurrentPosition() : 0L;
                    previewSeekPos = startSeekPos;
                    return true;

                case MotionEvent.ACTION_MOVE: {
                    float dx = ev.getX() - downX;
                    float dy = ev.getY() - downY;
                    if (activeGesture == GESTURE_NONE) {
                        if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.3f && Settings.playerGestureSeek(this)) {
                            activeGesture = GESTURE_SEEK;
                        } else if (Math.abs(dy) > slop && Math.abs(dy) > Math.abs(dx) * 1.3f && Settings.playerGesturesBrightVol(this)) {
                            activeGesture = (downX < w * 0.5f) ? GESTURE_BRIGHT : GESTURE_VOL;
                        }
                    }
                    if (activeGesture == GESTURE_BRIGHT) {
                        float delta = (-dy) / (h * 0.65f);
                        float next = Math.max(0.02f, Math.min(1.0f, startBright + delta));
                        if (Math.abs(next - lastAppliedBright) >= 0.015f) {
                            lastAppliedBright = next;
                            WindowManager.LayoutParams wlp = getWindow().getAttributes();
                            wlp.screenBrightness = next;
                            getWindow().setAttributes(wlp);
                        }
                        showHud(Icons.Kind.BRIGHTNESS, Math.round(next * 100) + "%");
                    } else if (activeGesture == GESTURE_VOL && audioManager != null) {
                        float delta = (-dy) / (h * 0.65f);
                        int next = Math.max(0, Math.min(maxVol, Math.round(startVol + delta * maxVol)));
                        if (next != lastAppliedVol) {
                            lastAppliedVol = next;
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0);
                        }
                        showHud(Icons.Kind.VOLUME, Math.round((next * 100f) / maxVol) + "%");
                    } else if (activeGesture == GESTURE_SEEK && player != null && player.getDuration() > 0) {
                        long dur = player.getDuration();
                        long deltaMs = (long) ((dx / w) * Math.min(dur, 120_000L));
                        previewSeekPos = Math.max(0L, Math.min(dur, startSeekPos + deltaMs));
                        String sign = deltaMs >= 0 ? "+" : "-";
                        showHud(deltaMs >= 0 ? Icons.Kind.FAST_FORWARD : Icons.Kind.REWIND,
                                formatMs(previewSeekPos) + " (" + sign + Math.abs(deltaMs / 1000L) + "d)");
                    }
                    return true;
                }

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (activeGesture == GESTURE_SEEK && player != null) {
                        player.seekTo(previewSeekPos);
                    }
                    activeGesture = GESTURE_NONE;
                    return true;
            }
            return true;
        });
    }

    private void showHud(Icons.Kind icon, String text) {
        handler.removeCallbacks(hideHudTask);
        if (lastHudIcon != icon) {
            lastHudIcon = icon;
            hudIcon.setImageDrawable(Icons.of(this, icon, 18, Color.WHITE));
        }
        hudText.setText(text);
        if (hudPill.getVisibility() != View.VISIBLE) {
            hudPill.setVisibility(View.VISIBLE);
        }
        handler.postDelayed(hideHudTask, 950L);
    }

    private void setControlsVisible(boolean visible) {
        this.controlsVisible = visible && !screenLocked;
        this.overlay.setVisibility(this.controlsVisible ? View.VISIBLE : View.GONE);
        if (this.controlsVisible) {
            updateProgressUi();
            syncProgressTicker();
            scheduleAutoHide();
        } else {
            handler.removeCallbacks(hideControlsTask);
            handler.removeCallbacks(progressTicker);
            applyImmersive();
        }
    }

    private void scheduleAutoHide() {
        handler.removeCallbacks(hideControlsTask);
        handler.postDelayed(hideControlsTask, 3800L);
    }

    private void setScreenLocked(boolean locked) {
        this.screenLocked = locked;
        if (locked) {
            this.overlay.setVisibility(View.GONE);
            this.unlockBtn.setVisibility(View.VISIBLE);
            showHud(Icons.Kind.LOCK, "Layar dikunci");
        } else {
            this.unlockBtn.setVisibility(View.GONE);
            setControlsVisible(true);
            showHud(Icons.Kind.UNLOCK, "Kunci dibuka");
        }
    }

    private void togglePlayPause() {
        if (player == null) return;
        if (player.isPlaying()) {
            player.pause();
        } else {
            if (player.getPlaybackState() == Player.STATE_ENDED) {
                player.seekTo(0);
            }
            player.play();
        }
        updatePlayPauseIcon();
        scheduleAutoHide();
    }

    private void updatePlayPauseIcon() {
        if (player == null || playPauseIcon == null) return;
        Icons.Kind k = player.isPlaying() ? Icons.Kind.PAUSE : Icons.Kind.PLAY;
        playPauseIcon.setImageDrawable(Icons.of(this, k, 22, Ui.onAccent(this)));
    }

    private void seekRelative(int deltaSec) {
        if (player == null) return;
        long dur = player.getDuration();
        long next = player.getCurrentPosition() + (deltaSec * 1000L);
        if (dur > 0) next = Math.min(dur, next);
        next = Math.max(0L, next);
        player.seekTo(next);
        showHud(deltaSec >= 0 ? Icons.Kind.FAST_FORWARD : Icons.Kind.REWIND,
                (deltaSec >= 0 ? "+" : "") + deltaSec + " dtk");
        updateProgressUi();
    }

    private void cycleSpeed() {
        float[] speeds = {0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f};
        int idx = 2;
        for (int i = 0; i < speeds.length; i++) {
            if (Math.abs(speeds[i] - currentSpeed) < 0.05f) {
                idx = (i + 1) % speeds.length;
                break;
            }
        }
        setSpeed(speeds[idx]);
    }

    private void setSpeed(float sp) {
        currentSpeed = sp;
        if (player != null) {
            player.setPlaybackParameters(new PlaybackParameters(sp));
        }
        speedChipTv.setText(formatSpeed(sp));
        showHud(Icons.Kind.SPEED, formatSpeed(sp));
    }

    private void cycleAspect() {
        String[] modes = Settings.PLAYER_ASPECTS;
        int idx = 0;
        for (int i = 0; i < modes.length; i++) {
            if (modes[i].equals(currentAspect)) {
                idx = (i + 1) % modes.length;
                break;
            }
        }
        currentAspect = modes[idx];
        aspectChipTv.setText(currentAspect);
        applyAspectRatio();
        showHud(Icons.Kind.ASPECT, currentAspect);
    }

    private void applyAspectRatio() {
        if (root == null) return;
        root.post(() -> {
            if (destroyed || root == null) return;
            int rw = root.getWidth();
            int rh = root.getHeight();
            if (rw <= 0 || rh <= 0) return;

            int tw;
            int th;
            float srcRatio = (videoW > 0 && videoH > 0) ? ((float) videoW / (float) videoH) : (16f / 9f);
            if ("16:9".equals(currentAspect)) srcRatio = 16f / 9f;
            else if ("4:3".equals(currentAspect)) srcRatio = 4f / 3f;

            float viewRatio = (float) rw / (float) rh;
            if ("Fill".equals(currentAspect)) {
                tw = rw;
                th = rh;
            } else if ("Zoom".equals(currentAspect)) {
                if (srcRatio > viewRatio) {
                    th = rh;
                    tw = Math.round(rh * srcRatio);
                } else {
                    tw = rw;
                    th = Math.round(rw / srcRatio);
                }
            } else {
                if (srcRatio > viewRatio) {
                    tw = rw;
                    th = Math.round(rw / srcRatio);
                } else {
                    th = rh;
                    tw = Math.round(rh * srcRatio);
                }
            }
            applyVideoViewSize(surfaceView, tw, th);
            applyVideoViewSize(textureView, tw, th);
        });
    }

    private static void applyVideoViewSize(View v, int tw, int th) {
        if (v == null || !(v.getLayoutParams() instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (lp.width != tw || lp.height != th || lp.gravity != Gravity.CENTER) {
            lp.width = tw;
            lp.height = th;
            lp.gravity = Gravity.CENTER;
            v.setLayoutParams(lp);
        }
    }

    private void toggleOrientation() {
        int cur = getResources().getConfiguration().orientation;
        if (cur == Configuration.ORIENTATION_LANDSCAPE) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT);
        } else {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }
    }

    private void enterPipIfPossible() {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                Rational aspect = (videoW > 0 && videoH > 0)
                        ? new Rational(Math.min(239, Math.max(100, videoW * 100 / Math.max(1, videoH))), 100)
                        : new Rational(16, 9);
                enterPictureInPictureMode(new PictureInPictureParams.Builder().setAspectRatio(aspect).build());
            } catch (Exception ignored) {
            }
        }
    }

    private void sendToDownloader() {
        Intent i = new Intent(this, MainActivity.class);
        i.setAction(Intent.ACTION_VIEW);
        i.setData(Uri.parse(this.streamUrl));
        i.putExtra("filename", this.streamTitle);
        if (!this.streamHeaders.isEmpty()) {
            Bundle hb = new Bundle();
            for (Map.Entry<String, String> e : this.streamHeaders.entrySet()) {
                hb.putString(e.getKey(), e.getValue());
            }
            i.putExtra("headers", hb);
        }
        startActivity(i);
        finish();
    }

    private void showPlayerSettingsSheet() {
        handler.removeCallbacks(hideControlsTask);
        LinearLayout sheet = AppDialog.sheet(this, "Setelan VZDM Player", null);
        final Dialog[] dlgRef = new Dialog[1];

        // Quick shortcuts to Filter & Quality right at top of Player Settings
        LinearLayout quickRow = new LinearLayout(this);
        quickRow.setOrientation(LinearLayout.HORIZONTAL);
        quickRow.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 4));
        LinearLayout filterShortcut = Ui.iconTextButton(this, Icons.Kind.PALETTE, "Filter (" + filterPreset + ")", true);
        filterShortcut.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            showFilterSheet();
        });
        quickRow.addView(filterShortcut, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        LinearLayout qualShortcut = Ui.iconTextButton(this, Icons.Kind.VIDEO, "Kualitas", false);
        qualShortcut.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
            showQualityTrackSheet();
        });
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        qlp.leftMargin = Ui.dp(this, 8);
        quickRow.addView(qualShortcut, qlp);
        sheet.addView(quickRow);

        addChipRow(sheet, "Kecepatan putar", Settings.PLAYER_SPEEDS, formatSpeed(currentSpeed), val -> {
            try {
                float sp = Float.parseFloat(val.replace("x", "").trim());
                setSpeed(sp);
                Settings.setPlayerDefaultSpeed(this, val);
                if (dlgRef[0] != null) dlgRef[0].dismiss();
            } catch (Exception ignored) {
            }
        });

        addChipRow(sheet, "Rasio layar", Settings.PLAYER_ASPECTS, currentAspect, val -> {
            currentAspect = val;
            aspectChipTv.setText(val);
            Settings.setPlayerAspectMode(this, val);
            applyAspectRatio();
            if (dlgRef[0] != null) dlgRef[0].dismiss();
        });

        addChipRow(sheet, "Penguat Audio (Boost)", Settings.PLAYER_AUDIO_BOOSTS, audioBoostPct + "%", val -> {
            try {
                audioBoostPct = Integer.parseInt(val.replace("%", "").trim());
                Settings.setPlayerAudioBoostPct(this, audioBoostPct);
                applyAudioBoost();
                showHud(Icons.Kind.VOLUME, "Audio Boost " + audioBoostPct + "%");
                if (dlgRef[0] != null) dlgRef[0].dismiss();
            } catch (Exception ignored) {
            }
        });

        String[] timerOpts = {"Mati", "15 mnt", "30 mnt", "45 mnt", "60 mnt"};
        String curTimer = sleepTimerMin > 0 ? (sleepTimerMin + " mnt") : "Mati";
        addChipRow(sheet, "Sleep Timer", timerOpts, curTimer, val -> {
            handler.removeCallbacks(sleepTimerTask);
            if ("Mati".equals(val)) {
                sleepTimerMin = 0;
                Toast.makeText(this, "Sleep timer dimatikan", Toast.LENGTH_SHORT).show();
            } else {
                try {
                    sleepTimerMin = Integer.parseInt(val.split(" ")[0]);
                    handler.postDelayed(sleepTimerTask, sleepTimerMin * 60_000L);
                    Toast.makeText(this, "Otomatis jeda dalam " + sleepTimerMin + " menit", Toast.LENGTH_SHORT).show();
                } catch (Exception ignored) {
                }
            }
            if (dlgRef[0] != null) dlgRef[0].dismiss();
        });

        addChipRow(sheet, "Lompat ketuk ganda", Settings.PLAYER_SEEK_STEPS, Settings.playerSeekStepSec(this) + " dtk", val -> {
            try {
                Settings.setPlayerSeekStepSec(this, Integer.parseInt(val.split(" ")[0]));
                if (dlgRef[0] != null) dlgRef[0].dismiss();
            } catch (Exception ignored) {
            }
        });

        boolean loop = Settings.playerLoop(this);
        Button loopBtn = AppDialog.secondaryButton(this, "Putar ulang (Loop): " + (loop ? "Aktif" : "Mati"));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = Ui.dp(this, 12);
        sheet.addView(loopBtn, llp);
        loopBtn.setOnClickListener(v -> {
            boolean next = !Settings.playerLoop(this);
            Settings.setPlayerLoop(this, next);
            if (player != null) {
                player.setRepeatMode(next ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
            }
            Toast.makeText(this, next ? "Loop aktif" : "Loop mati", Toast.LENGTH_SHORT).show();
            if (dlgRef[0] != null) dlgRef[0].dismiss();
        });

        Button close = AppDialog.primaryButton(this, "Tutup");
        sheet.addView(AppDialog.buttonRow(this, null, close));
        dlgRef[0] = AppDialog.show(this, sheet, true);
        dlgRef[0].setOnDismissListener(d -> scheduleAutoHide());
        close.setOnClickListener(v -> dlgRef[0].dismiss());
    }

    private void addChipRow(LinearLayout parent, String label, String[] opts, String selected, java.util.function.Consumer<String> onPick) {
        TextView tv = Ui.text(this, label, 12.0f, Ui.muted(this), true);
        tv.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
        parent.addView(tv);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < opts.length; i++) {
            final String opt = opts[i];
            boolean sel = opt.equals(selected);
            TextView chip = Ui.text(this, opt, 12.0f, sel ? Ui.onAccent(this) : Ui.text(this), sel);
            chip.setSingleLine(true);
            chip.setIncludeFontPadding(false);
            chip.setBackground(Ui.ripple(this, Ui.rounded(sel ? Ui.accent(this) : Ui.cardAlt(this), Ui.smallRadius(this), this)));
            chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
            chip.setOnClickListener(v -> onPick.accept(opt));
            LinearLayout.LayoutParams lp = Ui.wrapParams();
            if (i > 0) lp.leftMargin = Ui.dp(this, 8);
            row.addView(chip, lp);
        }
        hsv.addView(row);
        parent.addView(hsv);
    }

    private void updateProgressUi() {
        if (player == null || userSeeking) return;
        long pos = Math.max(0L, player.getCurrentPosition());
        long dur = Math.max(0L, player.getDuration());
        long buf = Math.max(0L, player.getBufferedPosition());
        posTv.setText(formatMs(pos));
        if (dur > 0) {
            durTv.setText(formatMs(dur));
            seekBar.setProgress((int) ((pos * 1000L) / dur));
            seekBar.setSecondaryProgress((int) ((buf * 1000L) / dur));
        } else {
            durTv.setText("LIVE");
        }
    }

    private static String formatSpeed(float s) {
        return (Math.abs(s - Math.round(s)) < 0.01f)
                ? (String.format(Locale.US, "%.1fx", s))
                : (String.format(Locale.US, "%.2fx", s).replaceAll("0x$", "x"));
    }

    private static String formatMs(long ms) {
        long sec = Math.max(0L, ms / 1000L);
        long h = sec / 3600L;
        long m = (sec % 3600L) / 60L;
        long s = sec % 60L;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%d:%02d", m, s);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        applyAspectRatio();
        applyImmersive();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (Settings.playerAutoPip(this) && player != null && player.isPlaying()) {
            enterPipIfPossible();
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPictureInPictureMode, Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig);
        if (overlay != null) {
            overlay.setVisibility(isInPictureInPictureMode ? View.GONE : (controlsVisible ? View.VISIBLE : View.GONE));
        }
        applyAspectRatio();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (player != null) {
            long pos = player.getCurrentPosition();
            long dur = player.getDuration();
            Settings.savePlayerPosition(this, this.streamUrl, (dur > 0 && pos > dur - 5000L) ? 0L : pos);
            if (Build.VERSION.SDK_INT < 26 || !isInPictureInPictureMode()) {
                player.pause();
            }
        }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        handler.removeCallbacksAndMessages(null);
        if (loudnessEnhancer != null) {
            try {
                loudnessEnhancer.release();
            } catch (Exception ignored) {
            }
            loudnessEnhancer = null;
        }
        if (player != null) {
            player.release();
            player = null;
        }
        super.onDestroy();
    }
}
