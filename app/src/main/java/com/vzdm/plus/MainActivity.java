package com.vzdm.plus;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class MainActivity extends Activity {
    private static final int REQ_PICK_WALLPAPER = 4042;
    private static final int REQ_BACKUP_EXPORT = 4043;
    private static final int REQ_BACKUP_IMPORT = 4044;
    private BackupManager.ExportOptions pendingBackupOpts = new BackupManager.ExportOptions();

    private enum NavTab {
        BROWSER,
        DOWNLOADS,
        SETTINGS
    }

    private enum DownloadSubTab {
        ALL,
        ACTIVE,
        DONE
    }

    private DownloadStore store;
    private DownloadEngine engine;
    private DownloadAdapter adapter;
    private SettingsView settingsView;
    private BrowserView browserView;
    private boolean browserFullscreen = false;

    private NavTab currentTab = NavTab.BROWSER;
    private NavTab lastNonSettingsTab = NavTab.BROWSER;
    private DownloadSubTab currentDownloadSub = DownloadSubTab.ALL;
    private boolean selectionMode = false;
    private final Set<String> selectedIds = new HashSet<>();

    // Unified Downloads Segmented Bar (Semua · Aktif · Selesai)
    private final TextView[] dlSegTabs = new TextView[3];

    private LinearLayout shellRoot;
    private FrameLayout headerOuter;
    private FrameLayout headerStack;
    private FrameLayout bodyOuterRef;
    private FrameLayout browserPane;
    private FrameLayout bodyInner;
    private FrameLayout downloadsPane;
    private FrameLayout settingsPane;
    private LinearLayout emptyPane;
    private TextView emptyLabelTv;
    private LinearLayout activeFilterBar;
    private TextView activeFilterTv;

    // Normal header views
    private LinearLayout normalHeader;
    private LinearLayout headerBackBtn;
    private TextView headerTitleTv;
    private LinearLayout speedPill;
    private TextView speedPillTv;
    private LinearLayout headerFilterBtn;
    private ImageView headerFilterIcon;
    private LinearLayout headerSelectBtn;
    private LinearLayout headerPauseResumeBtn;
    private ImageView headerPauseResumeIcon;
    private LinearLayout headerRetryBtn;

    // Contextual selection header views
    private LinearLayout selectionHeader;
    private TextView selectionCountTv;
    private LinearLayout selectAllToggleBtn;
    private ImageView selectAllToggleIcon;
    private TextView selectAllToggleTv;

    // Bottom safe inset & contextual selection action bar
    private View bottomBorder;
    private LinearLayout bottomSlotOuter;
    private FrameLayout selectionBarOuter;
    private LinearLayout selPauseBtn;
    private LinearLayout selResumeBtn;
    private LinearLayout selDeleteBtn;
    private TextView selDeleteTv;

    private LinearLayout fabBtn;
    private final Set<String> knownCompleted = new HashSet<>();
    private final android.os.Handler uiHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private IncomingRequest pendingIncoming = null;
    private boolean exitedCleanly = false;

    private static final class IncomingRequest {
        final List<String> urls;
        final Map<String, String> headers;
        final String suggestedName;
        final boolean openInBrowser;

        IncomingRequest(List<String> urls, Map<String, String> headers, String suggestedName, boolean openInBrowser) {
            this.urls = urls;
            this.headers = headers;
            this.suggestedName = suggestedName;
            this.openInBrowser = openInBrowser;
        }
    }

    private final DownloadStore.Listener listener = () -> runOnUiThread(() -> {
        refreshDownloadsUi();
        if (!Settings.openAfterComplete(MainActivity.this)) {
            for (DownloadItem item : store.items()) {
                if (item.status == DownloadItem.Status.COMPLETED) {
                    knownCompleted.add(item.id);
                }
            }
            return;
        }
        for (DownloadItem item : store.items()) {
            if (item.status == DownloadItem.Status.COMPLETED && knownCompleted.add(item.id)) {
                openCompleted(item);
                return;
            }
        }
    });

    private static final class CardHolder {
        LinearLayout card;
        LinearLayout selectCheckBox;
        ImageView selectCheckIcon;
        FileIcons.Badge fileBadge;
        TextView nameTv;
        TextView statusTv;
        TextView modeTv;
        SegmentView segmentView;
        TextView progressTv;
        TextView speedTv;
        TextView errorTv;
        LinearLayout btnRow;
        LinearLayout primaryBtn;
        ImageView primaryIcon;
        TextView primaryText;
        LinearLayout secondaryBtn;
        ImageView secondaryIcon;
        LinearLayout deleteBtn;
        ImageView deleteIcon;
    }

    private final class DownloadAdapter extends BaseAdapter {
        private List<DownloadItem> visible = new ArrayList<>();

        void reload() {
            String statusF = Settings.statusFilter(MainActivity.this);
            String formatF = Settings.formatFilter(MainActivity.this);
            String sortM = Settings.sortMode(MainActivity.this);

            List<DownloadItem> next = new ArrayList<>();
            for (DownloadItem item : store.items()) {
                boolean done = item.status == DownloadItem.Status.COMPLETED;
                if (currentDownloadSub == DownloadSubTab.DONE && !done) continue;
                if (currentDownloadSub == DownloadSubTab.ACTIVE && done) continue;
                if (!matchesStatusFilter(item, statusF)) continue;
                if (!matchesFormatFilter(item, formatF)) continue;
                next.add(item);
            }
            sortItems(next, sortM);
            this.visible = next;
            notifyDataSetChanged();
        }

        List<DownloadItem> visibleItems() {
            return this.visible;
        }

        @Override
        public int getCount() {
            return this.visible.size();
        }

        @Override
        public DownloadItem getItem(int pos) {
            return this.visible.get(pos);
        }

        @Override
        public long getItemId(int pos) {
            return this.visible.get(pos).id.hashCode();
        }

        @Override
        public boolean hasStableIds() {
            return true;
        }

        @Override
        public View getView(int pos, View convertView, ViewGroup parent) {
            CardHolder h;
            if (convertView == null) {
                h = createHolder();
                convertView = h.card;
                convertView.setTag(h);
            } else {
                h = (CardHolder) convertView.getTag();
            }
            bindHolder(h, this.visible.get(pos));
            return convertView;
        }

        private CardHolder createHolder() {
            CardHolder h = new CardHolder();
            MainActivity act = MainActivity.this;

            LinearLayout card = new LinearLayout(act);
            card.setOrientation(LinearLayout.VERTICAL);
            h.card = card;

            LinearLayout top = new LinearLayout(act);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);

            // Multi-select vector checkbox (visible only in selectionMode)
            LinearLayout checkBox = new LinearLayout(act);
            checkBox.setGravity(Gravity.CENTER);
            checkBox.setVisibility(View.GONE);
            ImageView checkIcon = Icons.view(act, Icons.Kind.CHECK, 13, Ui.onAccent(act));
            checkBox.addView(checkIcon, new LinearLayout.LayoutParams(Ui.dp(act, 13), Ui.dp(act, 13)));
            LinearLayout.LayoutParams cblp = new LinearLayout.LayoutParams(Ui.dp(act, 22), Ui.dp(act, 22));
            cblp.rightMargin = Ui.dp(act, 10);
            top.addView(checkBox, cblp);
            h.selectCheckBox = checkBox;
            h.selectCheckIcon = checkIcon;

            FileIcons.Badge badge = new FileIcons.Badge(act, 46);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(act, 46), Ui.dp(act, 46));
            blp.rightMargin = Ui.dp(act, 12);
            top.addView(badge.root, blp);
            h.fileBadge = badge;

            LinearLayout meta = new LinearLayout(act);
            meta.setOrientation(LinearLayout.VERTICAL);

            TextView nameTv = Ui.text(act, "", 14.5f, Ui.text(act), true);
            nameTv.setMaxLines(2);
            nameTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            meta.addView(nameTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            h.nameTv = nameTv;

            LinearLayout subRow = new LinearLayout(act);
            subRow.setOrientation(LinearLayout.HORIZONTAL);
            subRow.setGravity(Gravity.CENTER_VERTICAL);
            subRow.setPadding(0, Ui.dp(act, 2), 0, 0);

            TextView statusTv = Ui.text(act, "", 12.0f, Ui.muted(act), false);
            statusTv.setSingleLine(true);
            statusTv.setEllipsize(TextUtils.TruncateAt.END);
            subRow.addView(statusTv, Ui.wrapParams());
            h.statusTv = statusTv;

            TextView modeTv = Ui.text(act, "", 11.0f, Ui.muted(act), false);
            modeTv.setPadding(Ui.dp(act, 6), 0, 0, 0);
            modeTv.setSingleLine(true);
            modeTv.setEllipsize(TextUtils.TruncateAt.END);
            subRow.addView(modeTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            h.modeTv = modeTv;

            meta.addView(subRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            top.addView(meta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            card.addView(top);

            SegmentView seg = new SegmentView(act);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(act, Settings.progressHeightDp(act)));
            slp.topMargin = Ui.dp(act, 10);
            card.addView(seg, slp);
            h.segmentView = seg;

            LinearLayout progRow = new LinearLayout(act);
            progRow.setOrientation(LinearLayout.HORIZONTAL);
            progRow.setPadding(0, Ui.dp(act, 7), 0, 0);
            TextView progTv = Ui.text(act, "", 11.5f, Ui.muted(act), false);
            progTv.setSingleLine(true);
            progTv.setEllipsize(TextUtils.TruncateAt.END);
            progTv.setPadding(0, 0, Ui.dp(act, 8), 0);
            TextView spdTv = Ui.text(act, "", 11.5f, Ui.muted(act), false);
            spdTv.setSingleLine(true);
            progRow.addView(progTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            progRow.addView(spdTv, Ui.wrapParams());
            card.addView(progRow);
            h.progressTv = progTv;
            h.speedTv = spdTv;

            TextView errTv = Ui.text(act, "", 11.5f, Ui.danger(act), false);
            errTv.setPadding(0, Ui.dp(act, 5), 0, 0);
            errTv.setMaxLines(2);
            errTv.setVisibility(View.GONE);
            card.addView(errTv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            h.errorTv = errTv;

            LinearLayout btnRow = new LinearLayout(act);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            btnRow.setGravity(Gravity.CENTER_VERTICAL);
            btnRow.setPadding(0, Ui.dp(act, 10), 0, 0);
            h.btnRow = btnRow;

            LinearLayout pBtn = new LinearLayout(act);
            pBtn.setOrientation(LinearLayout.HORIZONTAL);
            pBtn.setGravity(Gravity.CENTER);
            pBtn.setPadding(Ui.dp(act, 12), Ui.dp(act, 7), Ui.dp(act, 14), Ui.dp(act, 7));
            pBtn.setMinimumHeight(Ui.dp(act, 36));
            ImageView pIcon = Icons.view(act, Icons.Kind.PLAY, 15, Ui.onAccent(act));
            pBtn.addView(pIcon, new LinearLayout.LayoutParams(Ui.dp(act, 15), Ui.dp(act, 15)));
            TextView pText = Ui.text(act, "", 12.5f, Ui.onAccent(act), true);
            pText.setSingleLine(true);
            pText.setIncludeFontPadding(false);
            pText.setPadding(Ui.dp(act, 6), 0, 0, 0);
            pBtn.addView(pText, Ui.wrapParams());
            btnRow.addView(pBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            h.primaryBtn = pBtn;
            h.primaryIcon = pIcon;
            h.primaryText = pText;

            LinearLayout sBtn = new LinearLayout(act);
            sBtn.setGravity(Gravity.CENTER);
            ImageView sIcon = Icons.view(act, Icons.Kind.INFO, 17, Ui.text(act));
            sBtn.addView(sIcon, new LinearLayout.LayoutParams(Ui.dp(act, 17), Ui.dp(act, 17)));
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(Ui.dp(act, 40), Ui.dp(act, 36));
            sLp.leftMargin = Ui.dp(act, 8);
            btnRow.addView(sBtn, sLp);
            h.secondaryBtn = sBtn;
            h.secondaryIcon = sIcon;

            LinearLayout dBtn = new LinearLayout(act);
            dBtn.setGravity(Gravity.CENTER);
            ImageView dIcon = Icons.view(act, Icons.Kind.DELETE, 17, Ui.danger(act));
            dBtn.addView(dIcon, new LinearLayout.LayoutParams(Ui.dp(act, 17), Ui.dp(act, 17)));
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(Ui.dp(act, 40), Ui.dp(act, 36));
            dLp.leftMargin = Ui.dp(act, 8);
            btnRow.addView(dBtn, dLp);
            h.deleteBtn = dBtn;
            h.deleteIcon = dIcon;

            card.addView(btnRow);
            return h;
        }

        private void bindHolder(CardHolder h, final DownloadItem item) {
            MainActivity act = MainActivity.this;
            int acc = Ui.accent(act);
            int smallR = Ui.smallRadius(act);
            boolean isSelected = selectionMode && selectedIds.contains(item.id);

            if (isSelected) {
                int selBg = Ui.blend(Ui.card(act), acc, Ui.isLight(act) ? 0.10f : 0.14f);
                h.card.setBackground(Ui.ripple(act, Ui.outlined(selBg, acc, 1, Ui.radius(act), act)));
            } else {
                h.card.setBackground(Ui.ripple(act, Ui.cardDrawable(act)));
            }
            h.card.setPadding(Ui.padH(act), Ui.padV(act), Ui.padH(act), Ui.padV(act));

            if (selectionMode) {
                h.selectCheckBox.setVisibility(View.VISIBLE);
                if (isSelected) {
                    h.selectCheckBox.setBackground(Ui.rounded(acc, 6, act));
                    h.selectCheckIcon.setImageDrawable(Icons.of(act, Icons.Kind.CHECK, 13, Ui.onAccent(act)));
                    h.selectCheckIcon.setVisibility(View.VISIBLE);
                } else {
                    h.selectCheckBox.setBackground(Ui.outlined(Color.TRANSPARENT, Ui.muted(act), 1, 6, act));
                    h.selectCheckIcon.setVisibility(View.INVISIBLE);
                }
            } else {
                h.selectCheckBox.setVisibility(View.GONE);
            }

            if (Settings.showExtBadge(act)) {
                h.fileBadge.root.setVisibility(View.VISIBLE);
                h.fileBadge.bind(act, item.fileName, item.mimeType, item.isHls);
            } else {
                h.fileBadge.root.setVisibility(View.GONE);
            }

            h.nameTv.setText(item.fileName != null ? item.fileName : "Menyiapkan...");
            h.nameTv.setTextColor(Ui.text(act));
            h.nameTv.setTextSize(Ui.sp(act, 14.5f));

            h.statusTv.setText(statusLine(item));
            h.statusTv.setTextColor(statusColor(item));
            h.statusTv.setTextSize(Ui.sp(act, 12.0f));

            if (Settings.showModeTag(act) && item.status != DownloadItem.Status.COMPLETED) {
                String tag = item.resumeLabel();
                if (item.status == DownloadItem.Status.DOWNLOADING && item.createdAt > 0L) {
                    tag = tag + " · " + Fmt.dateTimeShort(item.createdAt);
                }
                h.modeTv.setVisibility(View.VISIBLE);
                h.modeTv.setText("· " + tag);
                h.modeTv.setTextColor(Ui.muted(act));
            } else if (item.status == DownloadItem.Status.COMPLETED && Boolean.FALSE.equals(item.checksumMatched)) {
                h.modeTv.setVisibility(View.VISIBLE);
                h.modeTv.setText("· SHA-256 beda");
                h.modeTv.setTextColor(Ui.danger(act));
            } else {
                h.modeTv.setVisibility(View.GONE);
            }

            ViewGroup.LayoutParams slp = h.segmentView.getLayoutParams();
            int targetH = Ui.dp(act, Settings.progressHeightDp(act));
            if (slp != null && slp.height != targetH) {
                slp.height = targetH;
                h.segmentView.setLayoutParams(slp);
            }
            h.segmentView.refreshTheme(act);
            if (item.status == DownloadItem.Status.MERGING) {
                h.segmentView.setData(item.chunks, item.isHls, item.mergePercent);
            } else if (item.status == DownloadItem.Status.COMPLETED) {
                h.segmentView.setData(item.chunks, item.isHls, 100);
            } else {
                h.segmentView.setData(item.chunks, item.isHls, -1);
            }

            h.progressTv.setText(progressLine(item));
            h.progressTv.setTextColor(Ui.muted(act));
            h.speedTv.setText(speedLine(item));
            h.speedTv.setTextColor(Ui.muted(act));

            if (item.status == DownloadItem.Status.FAILED && item.error != null) {
                h.errorTv.setVisibility(View.VISIBLE);
                h.errorTv.setText(item.error);
                h.errorTv.setTextColor(Ui.danger(act));
            } else if (item.status != DownloadItem.Status.COMPLETED
                    && item.statusDetail != null && !item.statusDetail.isEmpty()) {
                h.errorTv.setVisibility(View.VISIBLE);
                h.errorTv.setText(item.statusDetail);
                String lower = item.statusDetail.toLowerCase(Locale.US);
                boolean isWarn = lower.contains("tanpa range")
                        || lower.contains("tolak range")
                        || lower.contains("batas server")
                        || lower.contains("kedaluwarsa")
                        || lower.contains("berubah")
                        || lower.contains("macet")
                        || lower.contains("putus")
                        || lower.contains("menunggu");
                h.errorTv.setTextColor(isWarn ? Ui.warning(act) : Ui.accent(act));
            } else if (item.status == DownloadItem.Status.PAUSED
                    && item.resumeLimited() && item.downloadedBytes() > 0L) {
                h.errorTv.setVisibility(View.VISIBLE);
                h.errorTv.setText("Server tanpa Range · lanjut perlu baca ulang dari 0% sebelum meneruskan");
                h.errorTv.setTextColor(Ui.warning(act));
            } else {
                h.errorTv.setVisibility(View.GONE);
            }

            // Hide single-item buttons during selection mode for ultra-clean multi-tap selection
            h.btnRow.setVisibility(selectionMode ? View.GONE : View.VISIBLE);

            if (!selectionMode) {
                switch (item.status) {
                    case DOWNLOADING:
                        bindPrimary(h, Icons.Kind.PAUSE, "Jeda", true);
                        h.primaryBtn.setOnClickListener(v -> requestPauseItem(item));
                        break;
                    case MERGING:
                        bindPrimary(h, Icons.Kind.DOWNLOAD, "Menyimpan", false);
                        h.primaryBtn.setOnClickListener(null);
                        break;
                    case QUEUED:
                    case WAITING_NETWORK:
                        bindPrimary(h, Icons.Kind.PAUSE, "Jeda", false);
                        h.primaryBtn.setOnClickListener(v -> requestPauseItem(item));
                        break;
                    case PAUSED:
                        bindPrimary(h, Icons.Kind.PLAY, "Lanjut", true);
                        h.primaryBtn.setOnClickListener(v -> requestResumeItem(item));
                        break;
                    case FAILED:
                        bindPrimary(h, Icons.Kind.RETRY, "Ulang", true);
                        h.primaryBtn.setOnClickListener(v -> requestResumeItem(item));
                        break;
                    case COMPLETED:
                    default:
                        bindPrimary(h, Icons.Kind.OPEN, "Buka", true);
                        h.primaryBtn.setOnClickListener(v -> openCompleted(item));
                        break;
                }

                h.secondaryBtn.setBackground(Ui.ripple(act, Ui.rounded(Ui.cardAlt(act), smallR, act)));
                if (item.status == DownloadItem.Status.COMPLETED) {
                    h.secondaryIcon.setImageDrawable(Icons.of(act, Icons.Kind.SHARE, 17, Ui.text(act)));
                    h.secondaryBtn.setOnClickListener(v -> shareCompleted(item));
                } else {
                    h.secondaryIcon.setImageDrawable(Icons.of(act, Icons.Kind.INFO, 17, Ui.text(act)));
                    h.secondaryBtn.setOnClickListener(v -> DownloadDetailDialog.show(act, item, MainActivity.this::refreshDownloadsUi));
                }

                h.deleteBtn.setBackground(Ui.ripple(act, Ui.rounded(Ui.cardAlt(act), smallR, act)));
                h.deleteIcon.setImageDrawable(Icons.of(act, Icons.Kind.DELETE, 17, Ui.danger(act)));
                h.deleteBtn.setOnClickListener(v -> showDeleteDialog(item));
            }

            h.card.setOnClickListener(v -> {
                if (selectionMode) {
                    toggleSelect(item.id, v);
                    return;
                }
                if (item.status == DownloadItem.Status.COMPLETED) {
                    openCompleted(item);
                } else {
                    DownloadDetailDialog.show(act, item, MainActivity.this::refreshDownloadsUi);
                }
            });
            h.card.setOnLongClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                if (!selectionMode) {
                    enterSelectionMode(item.id);
                } else {
                    toggleSelect(item.id, v);
                }
                return true;
            });
        }

        private void bindPrimary(CardHolder h, Icons.Kind icon, String label, boolean primary) {
            MainActivity act = MainActivity.this;
            int fg = primary ? Ui.onAccent(act) : Ui.text(act);
            int bg = primary ? Ui.accent(act) : Ui.cardAlt(act);
            h.primaryBtn.setBackground(Ui.ripple(act, Ui.rounded(bg, Ui.smallRadius(act), act)));
            h.primaryIcon.setImageDrawable(Icons.of(act, icon, 15, fg));
            h.primaryText.setText(label);
            h.primaryText.setTextColor(fg);
        }

        private String progressLine(DownloadItem item) {
            if (item.status == DownloadItem.Status.MERGING) {
                return "Menyimpan " + item.mergePercent + "%";
            }
            if (item.isHls && item.status != DownloadItem.Status.COMPLETED && item.totalHlsSegments() > 0) {
                int pct = item.percent();
                return Fmt.bytes(item.downloadedCache)
                        + " · " + item.completedHlsSegments() + "/" + item.totalHlsSegments()
                        + (pct >= 0 ? " (" + pct + "%)" : "");
            }
            int pct = item.percent();
            String s = Fmt.bytes(item.downloadedBytes());
            if (item.totalBytes > 0) {
                s += " / " + Fmt.bytes(item.totalBytes);
            }
            return pct >= 0 ? (s + " · " + pct + "%") : s;
        }

        private String speedLine(DownloadItem item) {
            if (item.status == DownloadItem.Status.DOWNLOADING) {
                String spd = Fmt.speed(item.speedBps);
                long eta = item.etaSeconds();
                return eta >= 0 ? (spd + " · " + Fmt.eta(eta)) : spd;
            }
            long ts = (item.status == DownloadItem.Status.COMPLETED && item.completedAt > 0L)
                    ? item.completedAt
                    : item.createdAt;
            return ts > 0L ? Fmt.dateTimeShort(ts) : "";
        }

        private int statusColor(DownloadItem item) {
            switch (item.status) {
                case DOWNLOADING:
                case MERGING:
                    return Ui.accent(MainActivity.this);
                case PAUSED:
                case WAITING_NETWORK:
                    return Ui.warning(MainActivity.this);
                case FAILED:
                    return Ui.danger(MainActivity.this);
                case COMPLETED:
                    return Ui.success(MainActivity.this);
                default:
                    return Ui.muted(MainActivity.this);
            }
        }

        private String statusLine(DownloadItem item) {
            switch (item.status) {
                case DOWNLOADING: {
                    if (item.activeWorkers <= 0 && item.speedBps <= 0L) {
                        return item.downloadedBytes() > 0L ? "Melanjutkan" : "Menyambung";
                    }
                    int w = item.activeWorkers > 0 ? item.activeWorkers : item.threads;
                    String s = (item.allowedWorkers > 0 && item.allowedWorkers < item.threads)
                            ? (w + "/" + item.allowedWorkers + " thread")
                            : (w + " thread");
                    if (item.stealCount > 0) {
                        s += " · " + item.stealCount + "x split";
                    }
                    return s;
                }
                case MERGING:
                    return "Menyimpan";
                case WAITING_NETWORK:
                    return Settings.wifiOnly(MainActivity.this) && !engine.isOnWifi()
                            ? "Menunggu WiFi"
                            : "Menunggu jaringan";
                case QUEUED: {
                    if (Settings.wifiOnly(MainActivity.this) && !engine.isOnWifi()) {
                        return "Menunggu WiFi";
                    }
                    int pos = engine.queuePosition(item.id);
                    String base = item.priority > 0 ? "Prioritas" : "Antre";
                    return pos > 0 ? (base + " #" + pos) : base;
                }
                case PAUSED:
                    return "Dijeda";
                case FAILED:
                    return "Gagal";
                case COMPLETED: {
                    String path = item.savedRelativePath;
                    if (path == null || path.isEmpty()) {
                        String sub = Settings.subfolder(MainActivity.this);
                        path = "Download" + (sub.isEmpty() ? "" : "/" + sub);
                    }
                    return path;
                }
                default:
                    return "";
            }
        }
    }

    // === Multi-Select State Transitions ===

    private void enterSelectionMode(String initialId) {
        this.selectionMode = true;
        this.selectedIds.clear();
        if (initialId != null) {
            this.selectedIds.add(initialId);
        }
        updateSelectionUi();
        if (this.adapter != null) this.adapter.notifyDataSetChanged();
    }

    private void exitSelectionMode() {
        if (!this.selectionMode && this.selectedIds.isEmpty()) return;
        this.selectionMode = false;
        this.selectedIds.clear();
        updateSelectionUi();
        if (this.adapter != null) this.adapter.notifyDataSetChanged();
    }

    private void toggleSelect(String id, View hapticView) {
        if (id == null) return;
        if (hapticView != null) {
            hapticView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        if (!this.selectedIds.add(id)) {
            this.selectedIds.remove(id);
        }
        updateSelectionUi();
        if (this.adapter != null) this.adapter.notifyDataSetChanged();
    }

    private void toggleSelectAllVisible() {
        if (this.adapter == null) return;
        List<DownloadItem> visible = this.adapter.visibleItems();
        if (visible.isEmpty()) return;

        boolean allSelected = areAllVisibleSelected(visible);
        if (allSelected) {
            for (DownloadItem it : visible) {
                this.selectedIds.remove(it.id);
            }
        } else {
            for (DownloadItem it : visible) {
                this.selectedIds.add(it.id);
            }
        }
        updateSelectionUi();
        this.adapter.notifyDataSetChanged();
    }

    private boolean areAllVisibleSelected(List<DownloadItem> visible) {
        if (visible.isEmpty()) return false;
        for (DownloadItem it : visible) {
            if (!this.selectedIds.contains(it.id)) return false;
        }
        return true;
    }

    private List<DownloadItem> selectedItemsList() {
        List<DownloadItem> result = new ArrayList<>();
        if (this.adapter == null) return result;
        for (DownloadItem it : this.adapter.visibleItems()) {
            if (this.selectedIds.contains(it.id)) {
                result.add(it);
            }
        }
        return result;
    }

    private void updateSelectionUi() {
        if (this.normalHeader == null || this.selectionHeader == null) return;
        boolean isBrowser = (this.currentTab == NavTab.BROWSER);
        boolean inSel = this.selectionMode && this.currentTab == NavTab.DOWNLOADS;

        this.normalHeader.setVisibility(inSel ? View.GONE : View.VISIBLE);
        this.selectionHeader.setVisibility(inSel ? View.VISIBLE : View.GONE);
        if (this.fabBtn != null) {
            this.fabBtn.setVisibility(inSel ? View.GONE : View.VISIBLE);
        }

        this.selectionBarOuter.setVisibility(inSel ? View.VISIBLE : View.GONE);
        this.bottomBorder.setVisibility(inSel ? View.VISIBLE : View.GONE);
        if (this.bottomSlotOuter != null) {
            int bg = inSel ? Ui.card(this) : (isBrowser ? Ui.navBg(this) : Ui.bg(this));
            this.bottomSlotOuter.setBackgroundColor(bg);
        }

        if (!inSel) return;

        List<DownloadItem> visible = this.adapter != null ? this.adapter.visibleItems() : new ArrayList<>();
        List<DownloadItem> selected = selectedItemsList();
        int count = selected.size();
        boolean allSelected = areAllVisibleSelected(visible);

        this.selectionCountTv.setText(count > 0 ? (count + " dipilih") : "Pilih unduhan");

        // Update Select All / Deselect All toggle pill
        int togFg = allSelected ? Ui.accent(this) : Ui.text(this);
        int togBg = allSelected ? Ui.accentSoft(this) : Ui.cardAlt(this);
        this.selectAllToggleBtn.setBackground(Ui.ripple(this, Ui.rounded(togBg, Ui.smallRadius(this), this)));
        this.selectAllToggleIcon.setImageDrawable(Icons.of(this,
                allSelected ? Icons.Kind.DESELECT_ALL : Icons.Kind.SELECT_ALL, 15, togFg));
        this.selectAllToggleTv.setText(allSelected ? "Batal pilih" : "Pilih semua");
        this.selectAllToggleTv.setTextColor(togFg);

        boolean canPause = false;
        boolean canResume = false;
        for (DownloadItem it : selected) {
            if (it.status == DownloadItem.Status.DOWNLOADING
                    || it.status == DownloadItem.Status.QUEUED
                    || it.status == DownloadItem.Status.WAITING_NETWORK) {
                canPause = true;
            } else if (it.status == DownloadItem.Status.PAUSED || it.status == DownloadItem.Status.FAILED) {
                canResume = true;
            }
        }

        this.selPauseBtn.setVisibility(canPause ? View.VISIBLE : View.GONE);
        this.selResumeBtn.setVisibility(canResume ? View.VISIBLE : View.GONE);

        int danger = Ui.danger(this);
        boolean enabled = count > 0;
        this.selDeleteBtn.setEnabled(enabled);
        this.selDeleteBtn.setAlpha(enabled ? 1.0f : 0.42f);
        this.selDeleteBtn.setBackground(Ui.ripple(this, Ui.rounded(danger, Ui.smallRadius(this), this)));
        this.selDeleteTv.setText(count > 0 ? ("Hapus (" + count + ")") : "Hapus");
    }

    private void rebuildRootUi() {
        // Safely detach active GeckoSession before replacing views so browser state stays intact
        boolean hadBrowser = (this.browserView != null) || BrowserEngine.get(this).isInitialized();
        if (this.browserView != null) {
            this.browserView.detach();
            this.browserView = null;
        }
        if (BrowserEngine.get(this).isInitialized()) {
            BrowserEngine.get(this).applyRuntimeSettings();
        }

        Ui.applyWindowChrome(this);
        SettingsView.Folder savedFolder = this.settingsView != null
                ? this.settingsView.currentFolder()
                : SettingsView.Folder.ROOT;

        int hMargin = Ui.dp(this, Ui.screenMarginDp(this));

        LinearLayout shell = new LinearLayout(this);
        this.shellRoot = shell;
        shell.setTag(this.browserFullscreen);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(Ui.bg(this));

        // 1. Top Header Container (hosts safe status-bar inset + normalHeader + selectionHeader)
        this.headerOuter = new FrameLayout(this);
        this.headerOuter.setBackgroundColor(Ui.bg(this));

        this.headerStack = new FrameLayout(this);

        // 1A. Normal Header (Browser-First Integrated Header for Downloads & Settings)
        this.normalHeader = new LinearLayout(this);
        this.normalHeader.setOrientation(LinearLayout.HORIZONTAL);
        this.normalHeader.setGravity(Gravity.CENTER_VERTICAL);
        this.normalHeader.setPadding(hMargin, Ui.dp(this, 10), hMargin, Ui.dp(this, 8));

        this.headerBackBtn = Ui.iconButton(this, Icons.Kind.BACK, 18, Ui.text(this), Ui.cardAlt(this), Ui.smallRadius(this));
        this.headerBackBtn.setOnClickListener(v -> selectTab(NavTab.BROWSER));
        this.normalHeader.addView(this.headerBackBtn, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));

        this.headerTitleTv = Ui.text(this, "Unduhan", 18.0f, Ui.text(this), true);
        this.headerTitleTv.setSingleLine(true);
        this.headerTitleTv.setIncludeFontPadding(false);
        this.headerTitleTv.setPadding(Ui.dp(this, 11), 0, 0, 0);
        this.normalHeader.addView(this.headerTitleTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        this.speedPill = new LinearLayout(this);
        this.speedPill.setOrientation(LinearLayout.HORIZONTAL);
        this.speedPill.setGravity(Gravity.CENTER_VERTICAL);
        this.speedPill.setBackground(Ui.rounded(Ui.accentSoft(this), 20, this));
        this.speedPill.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
        this.speedPill.setVisibility(View.GONE);
        this.speedPill.addView(Icons.view(this, Icons.Kind.SPEED, 13, Ui.accent(this)),
                new LinearLayout.LayoutParams(Ui.dp(this, 13), Ui.dp(this, 13)));
        this.speedPillTv = Ui.text(this, "", 11.5f, Ui.accent(this), true);
        this.speedPillTv.setSingleLine(true);
        this.speedPillTv.setIncludeFontPadding(false);
        this.speedPillTv.setPadding(Ui.dp(this, 4), 0, 0, 0);
        this.speedPill.addView(this.speedPillTv, Ui.wrapParams());
        this.normalHeader.addView(this.speedPill, Ui.wrapParams());

        // Filter & Sort button (shown in download tabs)
        this.headerFilterBtn = new LinearLayout(this);
        this.headerFilterBtn.setGravity(Gravity.CENTER);
        this.headerFilterBtn.setBackground(Ui.ripple(this, Ui.rounded(Ui.cardAlt(this), Ui.smallRadius(this), this)));
        this.headerFilterIcon = Icons.view(this, Icons.Kind.FILTER, 16, Ui.text(this));
        this.headerFilterBtn.addView(this.headerFilterIcon,
                new LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16)));
        this.headerFilterBtn.setOnClickListener(v -> showFilterSheet());
        LinearLayout.LayoutParams fltBtnLp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        fltBtnLp.leftMargin = Ui.dp(this, 8);
        this.normalHeader.addView(this.headerFilterBtn, fltBtnLp);

        // 1-Tap Select Mode trigger button (shown when list has items)
        this.headerSelectBtn = Ui.iconButton(this, Icons.Kind.SELECT_ALL, 16, Ui.text(this), Ui.cardAlt(this), Ui.smallRadius(this));
        this.headerSelectBtn.setVisibility(View.GONE);
        this.headerSelectBtn.setOnClickListener(v -> enterSelectionMode(null));
        LinearLayout.LayoutParams selBtnLp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        selBtnLp.leftMargin = Ui.dp(this, 8);
        this.normalHeader.addView(this.headerSelectBtn, selBtnLp);

        this.headerPauseResumeBtn = new LinearLayout(this);
        this.headerPauseResumeBtn.setGravity(Gravity.CENTER);
        this.headerPauseResumeBtn.setBackground(Ui.ripple(this, Ui.rounded(Ui.cardAlt(this), Ui.smallRadius(this), this)));
        this.headerPauseResumeBtn.setVisibility(View.GONE);
        this.headerPauseResumeIcon = Icons.view(this, Icons.Kind.PAUSE, 16, Ui.text(this));
        this.headerPauseResumeBtn.addView(this.headerPauseResumeIcon,
                new LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16)));
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        prLp.leftMargin = Ui.dp(this, 8);
        this.normalHeader.addView(this.headerPauseResumeBtn, prLp);

        this.headerRetryBtn = Ui.iconButton(this, Icons.Kind.RETRY, 16, Ui.warning(this), Ui.cardAlt(this), Ui.smallRadius(this));
        this.headerRetryBtn.setVisibility(View.GONE);
        this.headerRetryBtn.setOnClickListener(v -> {
            int n = engine.retryAllFailed();
            if (n > 0) Toast.makeText(this, "Mengulang " + n + " unduhan", Toast.LENGTH_SHORT).show();
        });
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36));
        rLp.leftMargin = Ui.dp(this, 8);
        this.normalHeader.addView(this.headerRetryBtn, rLp);

        headerStack.addView(this.normalHeader, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 1B. Contextual Selection Header
        this.selectionHeader = new LinearLayout(this);
        this.selectionHeader.setOrientation(LinearLayout.HORIZONTAL);
        this.selectionHeader.setGravity(Gravity.CENTER_VERTICAL);
        this.selectionHeader.setPadding(hMargin, Ui.dp(this, 10), hMargin, Ui.dp(this, 8));
        this.selectionHeader.setVisibility(View.GONE);

        LinearLayout closeSelBtn = Ui.iconButton(this, Icons.Kind.CLOSE, 17, Ui.text(this), Ui.cardAlt(this), Ui.smallRadius(this));
        closeSelBtn.setOnClickListener(v -> exitSelectionMode());
        this.selectionHeader.addView(closeSelBtn, new LinearLayout.LayoutParams(Ui.dp(this, 36), Ui.dp(this, 36)));

        this.selectionCountTv = Ui.text(this, "Pilih unduhan", 16.5f, Ui.text(this), true);
        this.selectionCountTv.setSingleLine(true);
        this.selectionCountTv.setIncludeFontPadding(false);
        this.selectionCountTv.setPadding(Ui.dp(this, 12), 0, Ui.dp(this, 8), 0);
        this.selectionHeader.addView(this.selectionCountTv,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        this.selectAllToggleBtn = new LinearLayout(this);
        this.selectAllToggleBtn.setOrientation(LinearLayout.HORIZONTAL);
        this.selectAllToggleBtn.setGravity(Gravity.CENTER_VERTICAL);
        this.selectAllToggleBtn.setPadding(Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        this.selectAllToggleIcon = Icons.view(this, Icons.Kind.SELECT_ALL, 15, Ui.text(this));
        this.selectAllToggleBtn.addView(this.selectAllToggleIcon,
                new LinearLayout.LayoutParams(Ui.dp(this, 15), Ui.dp(this, 15)));
        this.selectAllToggleTv = Ui.text(this, "Pilih semua", 12.0f, Ui.text(this), true);
        this.selectAllToggleTv.setSingleLine(true);
        this.selectAllToggleTv.setIncludeFontPadding(false);
        this.selectAllToggleTv.setPadding(Ui.dp(this, 6), 0, 0, 0);
        this.selectAllToggleBtn.addView(this.selectAllToggleTv, Ui.wrapParams());
        this.selectAllToggleBtn.setOnClickListener(v -> toggleSelectAllVisible());
        this.selectionHeader.addView(this.selectAllToggleBtn, Ui.wrapParams());

        headerStack.addView(this.selectionHeader, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams hdrInnerLp = new FrameLayout.LayoutParams(
                Ui.responsiveMaxWidthPx(this), ViewGroup.LayoutParams.WRAP_CONTENT);
        hdrInnerLp.gravity = Gravity.CENTER_HORIZONTAL;
        headerOuter.addView(headerStack, hdrInnerLp);
        shell.addView(headerOuter, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 2. Main Responsive Content Body
        FrameLayout bodyOuter = new FrameLayout(this);
        this.bodyOuterRef = bodyOuter;
        this.browserPane = new FrameLayout(this);
        this.browserPane.setVisibility(View.GONE);
        bodyOuter.addView(this.browserPane, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        this.bodyInner = new FrameLayout(this);
        this.downloadsPane = new FrameLayout(this);

        LinearLayout dlCol = new LinearLayout(this);
        dlCol.setOrientation(LinearLayout.VERTICAL);

        // Unified Downloads Segmented Bar (Semua · Aktif · Selesai)
        LinearLayout segBar = new LinearLayout(this);
        segBar.setOrientation(LinearLayout.HORIZONTAL);
        segBar.setGravity(Gravity.CENTER_VERTICAL);
        segBar.setBackground(Ui.outlined(Ui.cardAlt(this), Ui.border(this), 1, Ui.smallRadius(this), this));
        segBar.setPadding(Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3), Ui.dp(this, 3));
        String[] segLabels = {"Semua", "Aktif", "Selesai"};
        DownloadSubTab[] segTargets = {DownloadSubTab.ALL, DownloadSubTab.ACTIVE, DownloadSubTab.DONE};
        for (int i = 0; i < 3; i++) {
            final DownloadSubTab targetSub = segTargets[i];
            TextView tv = Ui.text(this, segLabels[i], 12.5f, Ui.muted(this), false);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setIncludeFontPadding(false);
            tv.setPadding(Ui.dp(this, 8), Ui.dp(this, 7), Ui.dp(this, 8), Ui.dp(this, 7));
            tv.setOnClickListener(v -> {
                if (this.selectionMode) exitSelectionMode();
                this.currentDownloadSub = targetSub;
                refreshDownloadsUi();
            });
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            if (i > 0) slp.leftMargin = Ui.dp(this, 3);
            segBar.addView(tv, slp);
            this.dlSegTabs[i] = tv;
        }
        LinearLayout.LayoutParams segBarLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segBarLp.setMargins(hMargin, Ui.dp(this, 2), hMargin, Ui.dp(this, 8));
        dlCol.addView(segBar, segBarLp);

        // Compact active filter indicator bar (hidden when default)
        this.activeFilterBar = new LinearLayout(this);
        this.activeFilterBar.setOrientation(LinearLayout.HORIZONTAL);
        this.activeFilterBar.setGravity(Gravity.CENTER_VERTICAL);
        this.activeFilterBar.setBackground(Ui.outlined(Ui.accentSoft(this), Ui.withAlpha(Ui.accent(this), 70), 1, Ui.smallRadius(this), this));
        this.activeFilterBar.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 8), Ui.dp(this, 7));
        this.activeFilterBar.setVisibility(View.GONE);
        this.activeFilterBar.addView(Icons.view(this, Icons.Kind.FILTER, 13, Ui.accent(this)),
                new LinearLayout.LayoutParams(Ui.dp(this, 13), Ui.dp(this, 13)));
        this.activeFilterTv = Ui.text(this, "", 11.5f, Ui.accent(this), true);
        this.activeFilterTv.setSingleLine(true);
        this.activeFilterTv.setEllipsize(TextUtils.TruncateAt.END);
        this.activeFilterTv.setPadding(Ui.dp(this, 7), 0, Ui.dp(this, 8), 0);
        this.activeFilterBar.addView(this.activeFilterTv,
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        LinearLayout clearFilterBtn = Ui.iconButton(this, Icons.Kind.CLOSE, 13, Ui.accent(this), Color.TRANSPARENT, 8);
        clearFilterBtn.setOnClickListener(v -> {
            Settings.setSortMode(this, "Status");
            Settings.setStatusFilter(this, "Semua");
            Settings.setFormatFilter(this, "Semua");
            refreshDownloadsUi();
        });
        this.activeFilterBar.addView(clearFilterBtn, new LinearLayout.LayoutParams(Ui.dp(this, 24), Ui.dp(this, 24)));
        this.activeFilterBar.setOnClickListener(v -> showFilterSheet());
        LinearLayout.LayoutParams aflp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        aflp.setMargins(hMargin, Ui.dp(this, 2), hMargin, Ui.dp(this, 6));
        dlCol.addView(this.activeFilterBar, aflp);

        FrameLayout listStack = new FrameLayout(this);
        ListView lv = new ListView(this);
        lv.setDivider(null);
        lv.setDividerHeight(Ui.dp(this, "Ringkas".equals(Settings.densityStyle(this)) ? 8 : 10));
        lv.setPadding(hMargin, Ui.dp(this, 4), hMargin, Ui.dp(this, 88));
        lv.setClipToPadding(false);
        this.adapter = new DownloadAdapter();
        lv.setAdapter(this.adapter);
        listStack.addView(lv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        this.emptyPane = new LinearLayout(this);
        this.emptyPane.setOrientation(LinearLayout.VERTICAL);
        this.emptyPane.setGravity(Gravity.CENTER);
        this.emptyPane.setPadding(Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24), Ui.dp(this, 24));

        LinearLayout emptyIconBox = Ui.iconButton(this, Icons.Kind.DOWNLOAD, 26, Ui.muted(this), Ui.card(this), 16);
        this.emptyPane.addView(emptyIconBox, new LinearLayout.LayoutParams(Ui.dp(this, 60), Ui.dp(this, 60)));

        this.emptyLabelTv = Ui.text(this, "Belum ada unduhan", 14.0f, Ui.muted(this), false);
        this.emptyLabelTv.setGravity(Gravity.CENTER);
        this.emptyLabelTv.setPadding(0, Ui.dp(this, 14), 0, 0);
        LinearLayout.LayoutParams elp = Ui.wrapParams();
        elp.gravity = Gravity.CENTER_HORIZONTAL;
        this.emptyPane.addView(this.emptyLabelTv, elp);

        listStack.addView(this.emptyPane, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        dlCol.addView(listStack, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        this.downloadsPane.addView(dlCol, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        this.fabBtn = Ui.iconButton(this, Icons.Kind.ADD, 24, Ui.onAccent(this), Ui.accent(this),
                Math.min(28, Ui.radius(this) + 4));
        this.fabBtn.setElevation(Ui.dp(this, 6));
        this.fabBtn.setOnClickListener(v -> showUrlSheet(
                Settings.autoProbeClipboard(this) ? clipboardTextWithUrl() : null));
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(Ui.dp(this, 56), Ui.dp(this, 56));
        flp.gravity = Gravity.END | Gravity.BOTTOM;
        flp.setMargins(0, 0, hMargin, Ui.dp(this, 16));
        this.downloadsPane.addView(this.fabBtn, flp);

        bodyInner.addView(this.downloadsPane, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        this.settingsPane = new FrameLayout(this);
        this.settingsView = new SettingsView(this, this::rebuildRootUi,
                () -> openDownloads(DownloadSubTab.ACTIVE),
                () -> {
                    selectTab(NavTab.BROWSER);
                    BrowserEngine.get(this).openUblockDashboardWhenReady();
                },
                () -> {
                    if (this.browserView != null) {
                        this.browserView.refreshLayoutPrefs();
                    }
                    applyTabVisibility();
                },
                this::launchWallpaperPicker,
                this::showBackupExportSheet,
                this::launchBackupImportPicker);
        this.settingsView.setOnFolderChanged(this::syncHeaderVisibility);
        this.settingsView.openFolder(savedFolder);
        this.settingsPane.addView(this.settingsView.view(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        this.bodyInner.addView(this.settingsPane, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        FrameLayout.LayoutParams bodyInnerLp = new FrameLayout.LayoutParams(
                Ui.responsiveMaxWidthPx(this), ViewGroup.LayoutParams.MATCH_PARENT);
        bodyInnerLp.gravity = Gravity.CENTER_HORIZONTAL;
        bodyOuter.addView(this.bodyInner, bodyInnerLp);

        shell.addView(bodyOuter, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        // 3. Bottom Safe Inset & Contextual Selection Action Bar (zero redundant app nav bar!)
        this.bottomBorder = new View(this);
        this.bottomBorder.setBackgroundColor(Ui.border(this));
        this.bottomBorder.setVisibility(View.GONE);
        shell.addView(this.bottomBorder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 1)));

        this.bottomSlotOuter = new LinearLayout(this);
        this.bottomSlotOuter.setOrientation(LinearLayout.VERTICAL);
        this.bottomSlotOuter.setBackgroundColor(Ui.navBg(this));

        this.selectionBarOuter = buildSelectionActionBar(hMargin);
        this.selectionBarOuter.setVisibility(View.GONE);
        this.bottomSlotOuter.addView(this.selectionBarOuter, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        shell.addView(this.bottomSlotOuter, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(shell);
        Ui.applySafeInsets(shell, this.headerOuter, this.bottomSlotOuter, bodyOuter);

        if (hadBrowser || this.currentTab == NavTab.BROWSER) {
            ensureBrowserView();
        }
        applyTabVisibility();
        refreshDownloadsUi();
    }

    private void ensureBrowserView() {
        if (this.browserView != null || this.browserPane == null) return;
        this.browserView = new BrowserView(this, new BrowserView.HostCallbacks() {
            @Override
            public void onRequestDownload(String url, String suggestedName, Map<String, String> headers) {
                showAddDialog(url, suggestedName, headers);
            }

            @Override
            public void onOpenBrowserSettings() {
                selectTab(NavTab.SETTINGS);
                if (settingsView != null) {
                    settingsView.openFolder(SettingsView.Folder.BROWSER_PRIVACY);
                }
            }

            @Override
            public void onOpenBrowserUiSettings() {
                selectTab(NavTab.SETTINGS);
                if (settingsView != null) {
                    settingsView.openFolder(SettingsView.Folder.BROWSER_UI);
                }
            }

            @Override
            public void onOpenBrowserHomeSettings() {
                selectTab(NavTab.SETTINGS);
                if (settingsView != null) {
                    settingsView.openFolder(SettingsView.Folder.BROWSER_HOME);
                }
            }

            @Override
            public void onOpenPlayerSettings() {
                selectTab(NavTab.SETTINGS);
                if (settingsView != null) {
                    settingsView.openFolder(SettingsView.Folder.PLAYER);
                }
            }

            @Override
            public void onSwitchToDownloads() {
                selectTab(NavTab.DOWNLOADS);
            }

            @Override
            public void onSwitchToSettings() {
                selectTab(NavTab.SETTINGS);
            }

            @Override
            public void onFullscreenChanged(boolean fullscreen) {
                applyBrowserFullscreen(fullscreen);
            }

            @Override
            public void onExitApp(int clearMask) {
                exitedCleanly = true;
                if (clearMask != 0) {
                    BrowserEngine.get(MainActivity.this).clearBrowserData(clearMask, false,
                            MainActivity.this::finishAndRemoveTask);
                } else {
                    finishAndRemoveTask();
                }
            }
        });
        this.browserPane.removeAllViews();
        this.browserPane.addView(this.browserView.view(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void applyBrowserFullscreen(boolean fullscreen) {
        this.browserFullscreen = fullscreen;
        if (this.shellRoot != null) {
            this.shellRoot.setTag(fullscreen);
        }
        if (this.headerOuter != null) {
            this.headerOuter.setVisibility(fullscreen ? View.GONE : View.VISIBLE);
        }
        if (this.bottomBorder != null && fullscreen) {
            this.bottomBorder.setVisibility(View.GONE);
        }
        if (this.bottomSlotOuter != null) {
            this.bottomSlotOuter.setVisibility(fullscreen ? View.GONE : View.VISIBLE);
        }
        if (fullscreen && this.bodyOuterRef != null) {
            this.bodyOuterRef.setPadding(0, 0, 0, 0);
        }
        Window win = getWindow();
        if (win != null && Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams wlp = win.getAttributes();
            wlp.layoutInDisplayCutoutMode = fullscreen
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
            win.setAttributes(wlp);
        }
        View decor = win != null ? win.getDecorView() : null;
        if (decor != null) {
            if (fullscreen) {
                if (Build.VERSION.SDK_INT >= 30) {
                    WindowInsetsController ic = win.getInsetsController();
                    if (ic != null) {
                        ic.hide(WindowInsets.Type.systemBars());
                        ic.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    }
                }
                decor.setSystemUiVisibility(
                        View.SYSTEM_UI_FLAG_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
            } else {
                if (Build.VERSION.SDK_INT >= 30) {
                    WindowInsetsController ic = win.getInsetsController();
                    if (ic != null) {
                        ic.show(WindowInsets.Type.systemBars());
                    }
                }
                decor.setSystemUiVisibility(0);
                Ui.applyWindowChrome(this);
            }
        }
        if (this.shellRoot != null) {
            this.shellRoot.requestApplyInsets();
        }
    }

    private FrameLayout buildSelectionActionBar(int hMargin) {
        FrameLayout outer = new FrameLayout(this);
        outer.setBackgroundColor(Ui.card(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(hMargin, Ui.dp(this, 10), hMargin, Ui.dp(this, 10));

        this.selPauseBtn = Ui.iconTextButton(this, Icons.Kind.PAUSE, "Jeda", false);
        this.selPauseBtn.setOnClickListener(v -> {
            List<DownloadItem> targets = selectedItemsList();
            requestPauseBatch(targets, () -> {
                engine.pauseBatch(targets);
                exitSelectionMode();
            });
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f);
        plp.rightMargin = Ui.dp(this, 8);
        bar.addView(this.selPauseBtn, plp);

        this.selResumeBtn = Ui.iconTextButton(this, Icons.Kind.PLAY, "Lanjut", false);
        this.selResumeBtn.setOnClickListener(v -> {
            List<DownloadItem> targets = selectedItemsList();
            requestResumeBatch(targets, () -> {
                engine.resumeBatch(targets);
                exitSelectionMode();
            });
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f);
        rlp.rightMargin = Ui.dp(this, 8);
        bar.addView(this.selResumeBtn, rlp);

        this.selDeleteBtn = new LinearLayout(this);
        this.selDeleteBtn.setOrientation(LinearLayout.HORIZONTAL);
        this.selDeleteBtn.setGravity(Gravity.CENTER);
        this.selDeleteBtn.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 16), Ui.dp(this, 10));
        this.selDeleteBtn.setMinimumHeight(Ui.dp(this, 40));
        this.selDeleteBtn.addView(Icons.view(this, Icons.Kind.DELETE, 16, Color.WHITE),
                new LinearLayout.LayoutParams(Ui.dp(this, 16), Ui.dp(this, 16)));
        this.selDeleteTv = Ui.text(this, "Hapus", 13.5f, Color.WHITE, true);
        this.selDeleteTv.setSingleLine(true);
        this.selDeleteTv.setIncludeFontPadding(false);
        this.selDeleteTv.setPadding(Ui.dp(this, 7), 0, 0, 0);
        this.selDeleteBtn.addView(this.selDeleteTv, Ui.wrapParams());
        this.selDeleteBtn.setOnClickListener(v -> triggerBatchDelete());
        bar.addView(this.selDeleteBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.25f));

        FrameLayout.LayoutParams innerLp = new FrameLayout.LayoutParams(
                Ui.responsiveMaxWidthPx(this), ViewGroup.LayoutParams.WRAP_CONTENT);
        innerLp.gravity = Gravity.CENTER_HORIZONTAL;
        outer.addView(bar, innerLp);
        return outer;
    }

    private void requestPauseItem(final DownloadItem item) {
        if (item == null) return;
        if (item.resumeLimited() && item.downloadedBytes() > 0L) {
            int pct = item.percent();
            String progressInfo = Fmt.bytes(item.downloadedBytes()) + (pct >= 0 ? (" (" + pct + "%)") : "");
            String msg = "Server berkas \"" + (item.fileName != null ? item.fileName : "unduhan ini")
                    + "\" tidak mendukung fitur Range/Jeda.\n\n"
                    + "Progres saat ini sudah " + progressInfo + ". Jika dijeda lalu dilanjutkan nanti, "
                    + "server akan memaksa mengirim ulang dari 0% (memakai kuota internet lagi).\n\nTetap jeda sekarang?";
            AppDialog.confirm(this, "Server tidak mendukung jeda", msg, "Batal", "Tetap Jeda",
                    () -> engine.pause(item.id));
            return;
        }
        engine.pause(item.id);
    }

    private void requestResumeItem(final DownloadItem item) {
        if (item == null) return;
        if (item.resumeLimited() && item.downloadedBytes() > 0L) {
            int pct = item.percent();
            String progressInfo = Fmt.bytes(item.downloadedBytes()) + (pct >= 0 ? (" (" + pct + "%)") : "");
            String msg = "Server berkas \"" + (item.fileName != null ? item.fileName : "unduhan ini")
                    + "\" menolak fitur Range.\n\n"
                    + "Untuk melanjutkan dari " + progressInfo + ", server memaksa mengunduh ulang "
                    + progressInfo + " dari byte ke-0 (memakai kuota internet) sebelum meneruskan sisanya.\n\nLanjutkan sekarang?";
            AppDialog.confirm(this, "Lanjutkan unduhan Non-Range?", msg, "Batal", "Lanjutkan",
                    () -> engine.resume(item.id));
            return;
        }
        engine.resume(item.id);
    }

    private void requestPauseBatch(List<DownloadItem> items, Runnable proceed) {
        int nonRangeCount = 0;
        long bytesAtRisk = 0L;
        if (items != null) {
            for (DownloadItem it : items) {
                if ((it.status == DownloadItem.Status.DOWNLOADING
                        || it.status == DownloadItem.Status.QUEUED
                        || it.status == DownloadItem.Status.WAITING_NETWORK)
                        && it.resumeLimited() && it.downloadedBytes() > 0L) {
                    nonRangeCount++;
                    bytesAtRisk += it.downloadedBytes();
                }
            }
        }
        if (nonRangeCount > 0) {
            String msg = "Ada " + nonRangeCount + " unduhan Non-Range (" + Fmt.bytes(bytesAtRisk)
                    + " sudah terunduh). Jika dijeda lalu dilanjutkan nanti, server memaksa unduh ulang dari 0% (memakai kuota internet lagi). Tetap jeda?";
            AppDialog.confirm(this, "Peringatan unduhan Non-Range", msg, "Batal", "Tetap Jeda", proceed);
            return;
        }
        proceed.run();
    }

    private void requestResumeBatch(List<DownloadItem> items, Runnable proceed) {
        int nonRangeCount = 0;
        long bytesToRedownload = 0L;
        if (items != null) {
            for (DownloadItem it : items) {
                if ((it.status == DownloadItem.Status.PAUSED
                        || it.status == DownloadItem.Status.FAILED
                        || it.status == DownloadItem.Status.WAITING_NETWORK)
                        && it.resumeLimited() && it.downloadedBytes() > 0L) {
                    nonRangeCount++;
                    bytesToRedownload += it.downloadedBytes();
                }
            }
        }
        if (nonRangeCount > 0) {
            String msg = "Ada " + nonRangeCount + " unduhan Non-Range. Server akan mengirim ulang "
                    + Fmt.bytes(bytesToRedownload) + " dari 0% (memakai kuota internet) sebelum meneruskan sisanya. Lanjutkan sekarang?";
            AppDialog.confirm(this, "Lanjutkan unduhan Non-Range?", msg, "Batal", "Lanjutkan", proceed);
            return;
        }
        proceed.run();
    }

    private void triggerBatchDelete() {
        final List<DownloadItem> selected = selectedItemsList();
        if (selected.isEmpty()) return;
        if (!Settings.confirmBeforeDelete(this)) {
            this.engine.deleteBatch(selected, false);
            exitSelectionMode();
            refreshDownloadsUi();
            return;
        }
        AppDialog.deleteBatchDownloads(this, selected, deleteFiles -> {
            this.engine.deleteBatch(selected, deleteFiles);
            exitSelectionMode();
            refreshDownloadsUi();
        });
    }

    private void syncHeaderVisibility() {
        if (this.headerStack == null) return;
        boolean isBrowser = (this.currentTab == NavTab.BROWSER);
        boolean inSettingsSub = (this.currentTab == NavTab.SETTINGS)
                && this.settingsView != null
                && this.settingsView.currentFolder() != SettingsView.Folder.ROOT;
        this.headerStack.setVisibility((isBrowser || inSettingsSub) ? View.GONE : View.VISIBLE);
        if (this.headerTitleTv != null) {
            this.headerTitleTv.setText(this.currentTab == NavTab.SETTINGS ? "Setelan" : "Unduhan");
        }
    }

    private void openDownloads(DownloadSubTab sub) {
        this.currentDownloadSub = sub != null ? sub : DownloadSubTab.ALL;
        selectTab(NavTab.DOWNLOADS);
    }

    private void selectTab(NavTab tab) {
        if (this.selectionMode) {
            exitSelectionMode();
        }
        if (tab == NavTab.SETTINGS && this.currentTab == NavTab.SETTINGS && this.settingsView != null) {
            this.settingsView.openFolder(SettingsView.Folder.ROOT);
            return;
        }
        if (tab != NavTab.SETTINGS) {
            this.lastNonSettingsTab = tab;
        }
        this.currentTab = tab;
        if (tab == NavTab.BROWSER) {
            ensureBrowserView();
        } else if (this.browserFullscreen) {
            applyBrowserFullscreen(false);
        }
        if (tab == NavTab.SETTINGS && this.settingsView != null) {
            this.settingsView.render();
        }
        applyTabVisibility();
        if (tab == NavTab.BROWSER && this.browserView != null) {
            this.browserView.onTabBecameVisible();
        }
        refreshDownloadsUi();
    }

    private void applyTabVisibility() {
        boolean isBrowser = (this.currentTab == NavTab.BROWSER);
        boolean isSettings = (this.currentTab == NavTab.SETTINGS);
        syncHeaderVisibility();
        if (this.browserPane != null) {
            this.browserPane.setVisibility(isBrowser ? View.VISIBLE : View.GONE);
        }
        if (BrowserEngine.get(this).isInitialized()) {
            BrowserEngine.get(this).setBrowserVisible(isBrowser);
        }
        if (this.bodyInner != null) {
            this.bodyInner.setVisibility(isBrowser ? View.GONE : View.VISIBLE);
        }
        this.downloadsPane.setVisibility((isBrowser || isSettings) ? View.GONE : View.VISIBLE);
        this.settingsPane.setVisibility(isSettings ? View.VISIBLE : View.GONE);
        updateSelectionUi();
    }

    private void refreshDownloadsUi() {
        if (this.adapter == null) return;

        List<DownloadItem> all = this.store.items();
        int activeCount = 0;
        int pausedCount = 0;
        int failedCount = 0;
        long totalBps = 0L;
        Set<String> existingIds = new HashSet<>();
        for (DownloadItem it : all) {
            existingIds.add(it.id);
            if (it.status == DownloadItem.Status.DOWNLOADING || it.status == DownloadItem.Status.MERGING) {
                activeCount++;
                totalBps += it.speedBps;
            } else if (it.status == DownloadItem.Status.QUEUED || it.status == DownloadItem.Status.WAITING_NETWORK) {
                activeCount++;
            } else if (it.status == DownloadItem.Status.PAUSED) {
                pausedCount++;
            } else if (it.status == DownloadItem.Status.FAILED) {
                failedCount++;
            }
        }

        // Prune stale selected IDs if items disappeared
        if (this.selectionMode) {
            Iterator<String> it = this.selectedIds.iterator();
            while (it.hasNext()) {
                if (!existingIds.contains(it.next())) {
                    it.remove();
                }
            }
        }

        boolean showSpeed = Settings.showHeaderSpeed(this) && totalBps > 0;
        this.speedPill.setVisibility(showSpeed ? View.VISIBLE : View.GONE);
        if (showSpeed) {
            this.speedPillTv.setText(Fmt.speed(totalBps));
        }

        boolean isDownloadTab = (this.currentTab == NavTab.DOWNLOADS);
        if (isDownloadTab && (activeCount > 0 || pausedCount > 0)) {
            this.headerPauseResumeBtn.setVisibility(View.VISIBLE);
            if (activeCount > 0) {
                this.headerPauseResumeIcon.setImageDrawable(Icons.of(this, Icons.Kind.PAUSE, 16, Ui.text(this)));
                this.headerPauseResumeBtn.setOnClickListener(v ->
                        requestPauseBatch(store.items(), () -> engine.pauseAll()));
            } else {
                this.headerPauseResumeIcon.setImageDrawable(Icons.of(this, Icons.Kind.PLAY, 16, Ui.accent(this)));
                this.headerPauseResumeBtn.setOnClickListener(v ->
                        requestResumeBatch(store.items(), () -> engine.resumeAll()));
            }
        } else {
            this.headerPauseResumeBtn.setVisibility(View.GONE);
        }

        this.headerRetryBtn.setVisibility(
                (isDownloadTab && failedCount > 0) ? View.VISIBLE : View.GONE);

        if (this.browserView != null) {
            this.browserView.setActiveDownloadCount(activeCount);
        }

        // Update unified downloads segmented pill bar (Semua · Aktif · Selesai)
        int doneCount = 0;
        for (DownloadItem it : all) {
            if (it.status == DownloadItem.Status.COMPLETED) doneCount++;
        }
        String[] segTexts = {
                "Semua" + (all.isEmpty() ? "" : (" (" + all.size() + ")")),
                "Aktif" + (activeCount > 0 ? (" (" + activeCount + ")") : ""),
                "Selesai" + (doneCount > 0 ? (" (" + doneCount + ")") : "")
        };
        DownloadSubTab[] segKinds = {DownloadSubTab.ALL, DownloadSubTab.ACTIVE, DownloadSubTab.DONE};
        int segR = Math.max(6, Ui.smallRadius(this) - 2);
        for (int i = 0; i < 3; i++) {
            if (this.dlSegTabs[i] == null) continue;
            boolean sel = (segKinds[i] == this.currentDownloadSub);
            this.dlSegTabs[i].setText(segTexts[i]);
            this.dlSegTabs[i].setTextColor(sel ? Ui.onAccent(this) : Ui.muted(this));
            this.dlSegTabs[i].setTypeface(null, sel ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            this.dlSegTabs[i].setBackground(sel ? Ui.rounded(Ui.accent(this), segR, this) : null);
        }

        this.adapter.reload();
        int visibleCount = this.adapter.getCount();
        boolean hasCustomFilter = isCustomFilterActive();

        if (this.headerFilterBtn != null) {
            this.headerFilterBtn.setVisibility(isDownloadTab ? View.VISIBLE : View.GONE);
            int fBg = hasCustomFilter ? Ui.accentSoft(this) : Ui.cardAlt(this);
            int fFg = hasCustomFilter ? Ui.accent(this) : Ui.text(this);
            this.headerFilterBtn.setBackground(Ui.ripple(this, Ui.rounded(fBg, Ui.smallRadius(this), this)));
            this.headerFilterIcon.setImageDrawable(Icons.of(this, Icons.Kind.FILTER, 16, fFg));
        }

        if (this.activeFilterBar != null) {
            if (hasCustomFilter && isDownloadTab) {
                this.activeFilterBar.setVisibility(View.VISIBLE);
                this.activeFilterTv.setText(activeFilterSummary());
            } else {
                this.activeFilterBar.setVisibility(View.GONE);
            }
        }

        if (this.emptyLabelTv != null) {
            this.emptyLabelTv.setText(hasCustomFilter && !all.isEmpty()
                    ? "Tidak ada hasil filter"
                    : "Belum ada unduhan");
        }
        this.emptyPane.setVisibility(visibleCount == 0 ? View.VISIBLE : View.GONE);
        this.headerSelectBtn.setVisibility(
                (isDownloadTab && visibleCount > 0) ? View.VISIBLE : View.GONE);

        if (this.selectionMode && visibleCount == 0) {
            exitSelectionMode();
        } else if (this.selectionMode) {
            updateSelectionUi();
        }
    }

    private boolean isCustomFilterActive() {
        return !"Status".equals(Settings.sortMode(this))
                || !"Semua".equals(Settings.statusFilter(this))
                || !"Semua".equals(Settings.formatFilter(this));
    }

    private String activeFilterSummary() {
        StringBuilder sb = new StringBuilder();
        String sortM = Settings.sortMode(this);
        String statusF = Settings.statusFilter(this);
        String formatF = Settings.formatFilter(this);
        if (!"Status".equals(sortM)) {
            sb.append("Urut: ").append(sortM);
        }
        if (!"Semua".equals(statusF)) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(statusF);
        }
        if (!"Semua".equals(formatF)) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(formatF);
        }
        return sb.toString();
    }

    private static boolean matchesStatusFilter(DownloadItem item, String filter) {
        if (filter == null || "Semua".equals(filter)) return true;
        switch (filter) {
            case "Mengunduh":
                return item.status == DownloadItem.Status.DOWNLOADING || item.status == DownloadItem.Status.MERGING;
            case "Antre":
                return item.status == DownloadItem.Status.QUEUED || item.status == DownloadItem.Status.WAITING_NETWORK;
            case "Dijeda":
                return item.status == DownloadItem.Status.PAUSED;
            case "Gagal":
                return item.status == DownloadItem.Status.FAILED;
            case "Selesai":
                return item.status == DownloadItem.Status.COMPLETED;
            default:
                return true;
        }
    }

    private static boolean matchesFormatFilter(DownloadItem item, String filter) {
        if (filter == null || "Semua".equals(filter)) return true;
        String cat = item.isHls ? "Video" : Fmt.categoryFor(item.fileName, item.mimeType);
        return filter.equals(cat);
    }

    private static int statusSortRank(DownloadItem.Status status) {
        switch (status) {
            case DOWNLOADING: return 0;
            case MERGING: return 1;
            case QUEUED: return 2;
            case WAITING_NETWORK: return 3;
            case PAUSED: return 4;
            case FAILED: return 5;
            case COMPLETED: return 6;
            default: return 7;
        }
    }

    private static long effectiveSortSize(DownloadItem item) {
        return item.totalBytes > 0 ? item.totalBytes : item.downloadedBytes();
    }

    private static String safeName(DownloadItem item) {
        return item.fileName != null ? item.fileName.toLowerCase(Locale.US) : "";
    }

    private static void sortItems(List<DownloadItem> list, String mode) {
        if (list.size() <= 1) return;
        Collections.sort(list, (a, b) -> {
            if ("Terbaru".equals(mode)) {
                return Long.compare(b.createdAt, a.createdAt);
            }
            if ("Terlama".equals(mode)) {
                return Long.compare(a.createdAt, b.createdAt);
            }
            if ("Nama A-Z".equals(mode)) {
                int c = safeName(a).compareTo(safeName(b));
                return c != 0 ? c : Long.compare(b.createdAt, a.createdAt);
            }
            if ("Nama Z-A".equals(mode)) {
                int c = safeName(b).compareTo(safeName(a));
                return c != 0 ? c : Long.compare(b.createdAt, a.createdAt);
            }
            if ("Terbesar".equals(mode)) {
                int c = Long.compare(effectiveSortSize(b), effectiveSortSize(a));
                return c != 0 ? c : Long.compare(b.createdAt, a.createdAt);
            }
            if ("Terkecil".equals(mode)) {
                int c = Long.compare(effectiveSortSize(a), effectiveSortSize(b));
                return c != 0 ? c : Long.compare(b.createdAt, a.createdAt);
            }
            if ("Progres".equals(mode)) {
                int c = Integer.compare(b.percent(), a.percent());
                if (c != 0) return c;
                return Integer.compare(statusSortRank(a.status), statusSortRank(b.status));
            }
            // Default "Status": DOWNLOADING paling atas -> MERGING -> QUEUED (berurutan) -> WAITING -> PAUSED -> FAILED -> COMPLETED
            int r = Integer.compare(statusSortRank(a.status), statusSortRank(b.status));
            if (r != 0) return r;
            if (a.status == DownloadItem.Status.QUEUED) {
                int p = Integer.compare(b.priority, a.priority);
                if (p != 0) return p;
                return Long.compare(DownloadEngine.effectiveQueueOrder(a), DownloadEngine.effectiveQueueOrder(b));
            }
            if (a.status == DownloadItem.Status.COMPLETED) {
                long ta = a.completedAt > 0 ? a.completedAt : a.createdAt;
                long tb = b.completedAt > 0 ? b.completedAt : b.createdAt;
                return Long.compare(tb, ta);
            }
            return Long.compare(b.createdAt, a.createdAt);
        });
    }

    private void showFilterSheet() {
        LinearLayout sheet = AppDialog.sheet(this, "Filter & Urutkan", "Atur urutan dan tampilan daftar unduhan");
        final Dialog[] dlgRef = new Dialog[1];

        final LinearLayout sortWrap = new LinearLayout(this);
        sortWrap.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout statusWrap = new LinearLayout(this);
        statusWrap.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout formatWrap = new LinearLayout(this);
        formatWrap.setOrientation(LinearLayout.VERTICAL);

        final Runnable[] repaintRef = new Runnable[1];
        repaintRef[0] = () -> {
            buildFilterChipGroup(sortWrap, "Urutkan", Settings.SORT_MODES, Settings.sortMode(this), val -> {
                Settings.setSortMode(this, val);
                repaintRef[0].run();
                refreshDownloadsUi();
            });
            buildFilterChipGroup(statusWrap, "Status", Settings.STATUS_FILTERS, Settings.statusFilter(this), val -> {
                Settings.setStatusFilter(this, val);
                repaintRef[0].run();
                refreshDownloadsUi();
            });
            buildFilterChipGroup(formatWrap, "Format", Settings.FORMAT_FILTERS, Settings.formatFilter(this), val -> {
                Settings.setFormatFilter(this, val);
                repaintRef[0].run();
                refreshDownloadsUi();
            });
        };
        repaintRef[0].run();

        sheet.addView(sortWrap);
        sheet.addView(statusWrap);
        sheet.addView(formatWrap);

        Button resetBtn = AppDialog.secondaryButton(this, "Reset");
        Button doneBtn = AppDialog.primaryButton(this, "Selesai");
        sheet.addView(AppDialog.buttonRow(this, resetBtn, doneBtn));

        dlgRef[0] = AppDialog.show(this, sheet, true);
        resetBtn.setOnClickListener(v -> {
            Settings.setSortMode(this, "Status");
            Settings.setStatusFilter(this, "Semua");
            Settings.setFormatFilter(this, "Semua");
            repaintRef[0].run();
            refreshDownloadsUi();
        });
        doneBtn.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
        });
    }

    private void buildFilterChipGroup(
            LinearLayout container,
            String title,
            String[] options,
            String selected,
            java.util.function.Consumer<String> onSelect
    ) {
        container.removeAllViews();
        TextView label = Ui.text(this, title, 12.0f, Ui.muted(this), true);
        label.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 7));
        container.addView(label);

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < options.length; i++) {
            final String opt = options[i];
            boolean sel = opt.equals(selected);
            TextView chip = Ui.text(this, opt, 12.5f, sel ? Ui.onAccent(this) : Ui.text(this), sel);
            chip.setSingleLine(true);
            chip.setIncludeFontPadding(false);
            chip.setGravity(Gravity.CENTER);
            chip.setBackground(Ui.ripple(this, Ui.rounded(sel ? Ui.accent(this) : Ui.cardAlt(this), Ui.smallRadius(this), this)));
            chip.setPadding(Ui.dp(this, 13), Ui.dp(this, 8), Ui.dp(this, 13), Ui.dp(this, 8));
            chip.setOnClickListener(v -> onSelect.accept(opt));
            LinearLayout.LayoutParams lp = Ui.wrapParams();
            if (i > 0) lp.leftMargin = Ui.dp(this, 8);
            row.addView(chip, lp);
        }
        hsv.addView(row);
        container.addView(hsv);
    }

    private String clipboardTextWithUrl() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null
                    || cm.getPrimaryClip().getItemCount() <= 0) {
                return null;
            }
            CharSequence txt = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            if (txt == null) return null;
            List<String> urls = HttpCore.extractAllUrls(txt.toString());
            if (urls.isEmpty()) return null;
            if (urls.size() == 1) return urls.get(0);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < urls.size(); i++) {
                if (i > 0) sb.append('\n');
                sb.append(urls.get(i));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean looksLikeDirectDownload(String url) {
        if (url == null) return false;
        if (HlsPlaylist.isHlsUrl(url)) return true;
        String lower = url.toLowerCase(Locale.US);
        int q = lower.indexOf('?');
        String path = q >= 0 ? lower.substring(0, q) : lower;
        int h = path.indexOf('#');
        if (h >= 0) path = path.substring(0, h);
        return path.endsWith(".mp4") || path.endsWith(".mkv") || path.endsWith(".webm")
                || path.endsWith(".avi") || path.endsWith(".mov") || path.endsWith(".mp3")
                || path.endsWith(".m4a") || path.endsWith(".flac") || path.endsWith(".wav")
                || path.endsWith(".zip") || path.endsWith(".rar") || path.endsWith(".7z")
                || path.endsWith(".tar") || path.endsWith(".gz") || path.endsWith(".apk")
                || path.endsWith(".xapk") || path.endsWith(".pdf") || path.endsWith(".iso")
                || path.endsWith(".bin") || path.endsWith(".exe") || path.endsWith(".dmg")
                || path.endsWith(".obb") || path.endsWith(".apks") || path.endsWith(".dat");
    }

    private static String normalizeDirectUri(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.startsWith("http://") || s.startsWith("https://")) {
            return s.replace(" ", "%20");
        }
        return null;
    }

    private static void addUrlIfValid(List<String> dst, String candidate) {
        if (candidate == null) return;
        String direct = normalizeDirectUri(candidate);
        if (direct != null) {
            if (!dst.contains(direct)) dst.add(direct);
            return;
        }
        for (String u : HttpCore.extractAllUrls(candidate)) {
            if (!dst.contains(u)) dst.add(u);
        }
    }

    private static void extractHeaderString(Bundle extras, Map<String, String> out, String headerName, String... keys) {
        if (extras == null || out.containsKey(headerName)) return;
        for (String k : keys) {
            Object val = extras.get(k);
            if (val != null) {
                String s = val.toString().trim();
                if (!s.isEmpty()) {
                    out.put(headerName, s);
                    return;
                }
            }
        }
    }

    private static void extractHeadersFromIntent(Intent intent, Map<String, String> out) {
        Bundle extras = intent.getExtras();
        if (extras == null) return;

        // 1. Standard browser headers Bundle (com.android.browser.headers / headers / android.webkit.extra.HEADERS)
        String[] bundleKeys = {"com.android.browser.headers", "headers", "extra_headers", "android.webkit.extra.HEADERS"};
        for (String bk : bundleKeys) {
            Object obj = extras.get(bk);
            if (obj instanceof Bundle) {
                Bundle hb = (Bundle) obj;
                for (String hk : hb.keySet()) {
                    Object hv = hb.get(hk);
                    if (hv != null && !hv.toString().trim().isEmpty()) {
                        out.put(hk, hv.toString().trim());
                    }
                }
            } else if (obj instanceof String[]) {
                for (String line : (String[]) obj) {
                    if (line == null) continue;
                    int idx = line.indexOf(':');
                    if (idx > 0) {
                        out.put(line.substring(0, idx).trim(), line.substring(idx + 1).trim());
                    }
                }
            }
        }

        // 2. Direct single-header extras sent by external browsers (Firefox, Kiwi, Soul, Via, UC, ADM/1DM style)
        extractHeaderString(extras, out, "Cookie", "Cookie", "cookie", "cookies", "EXTRA_COOKIE", "extra_cookie");
        extractHeaderString(extras, out, "Referer", "Referer", "referer", "referrer",
                Intent.EXTRA_REFERRER_NAME, Intent.EXTRA_REFERRER, "extra_referer", "page_url");
        extractHeaderString(extras, out, "User-Agent", "User-Agent", "user-agent", "userAgent", "user_agent", "EXTRA_USER_AGENT");
        extractHeaderString(extras, out, "Authorization", "Authorization", "authorization");
    }

    private static String extractSuggestedFileName(Intent intent) {
        Bundle extras = intent.getExtras();
        if (extras == null) return null;
        String[] keys = {"filename", "file_name", "extra_filename", "fileName", "android.intent.extra.TITLE", "title", "name"};
        for (String k : keys) {
            Object val = extras.get(k);
            if (val instanceof CharSequence) {
                String s = val.toString().trim();
                if (!s.isEmpty() && !s.startsWith("http://") && !s.startsWith("https://") && s.length() < 180) {
                    return s;
                }
            }
        }
        return null;
    }

    private void captureIncomingIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_MAIN.equals(action) && intent.getData() == null
                && (intent.getExtras() == null || intent.getExtras().isEmpty())) {
            return;
        }

        List<String> urls = new ArrayList<>();

        // 1. Primary data URI (exact, preserves parentheses/brackets/query tokens)
        if (intent.getDataString() != null && !intent.getDataString().trim().isEmpty()) {
            addUrlIfValid(urls, intent.getDataString());
        } else if (intent.getData() != null) {
            addUrlIfValid(urls, intent.getData().toString());
        }

        // 2. Standard text / process-text extras
        if (Intent.ACTION_SEND.equals(action)) {
            addUrlIfValid(urls, intent.getStringExtra(Intent.EXTRA_TEXT));
        } else if (Intent.ACTION_PROCESS_TEXT.equals(action)) {
            CharSequence cs = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT);
            if (cs != null) addUrlIfValid(urls, cs.toString());
        }

        // 3. Common external-browser downloader extras
        Bundle extras = intent.getExtras();
        if (urls.isEmpty() && extras != null) {
            String[] urlKeys = {
                    Intent.EXTRA_TEXT, Intent.EXTRA_STREAM, "url", "URL", "uri", "URI", "link",
                    "download_url", "downloadUrl", "extra_url", "file_url",
                    "target_url", "source_url", "android.intent.extra.URL",
                    "com.dv.adm.EXTRA_URL"
            };
            for (String k : urlKeys) {
                Object val = extras.get(k);
                if (val != null) {
                    addUrlIfValid(urls, val.toString());
                    if (!urls.isEmpty()) break;
                }
            }
        }

        // 4. ClipData fallback (used by some Android browsers)
        if (urls.isEmpty() && intent.getClipData() != null) {
            ClipData cd = intent.getClipData();
            for (int i = 0; i < cd.getItemCount(); i++) {
                ClipData.Item item = cd.getItemAt(i);
                if (item.getUri() != null) addUrlIfValid(urls, item.getUri().toString());
                if (item.getText() != null) addUrlIfValid(urls, item.getText().toString());
            }
        }

        if (urls.isEmpty()) return;

        Map<String, String> headers = new java.util.LinkedHashMap<>();
        extractHeadersFromIntent(intent, headers);
        String suggestedName = extractSuggestedFileName(intent);

        String compName = intent.getComponent() != null ? intent.getComponent().getClassName() : "";
        boolean viaBrowserAlias = compName.endsWith("BrowserLinkActivity");
        boolean openInBrowser = viaBrowserAlias
                && intent.getType() == null
                && urls.size() == 1
                && !looksLikeDirectDownload(urls.get(0));

        this.pendingIncoming = new IncomingRequest(
                urls,
                headers.isEmpty() ? null : headers,
                suggestedName,
                openInBrowser
        );
        // Clear intent so rotation/resume does not re-trigger
        setIntent(new Intent(Intent.ACTION_MAIN));
    }

    private void dispatchPendingIncoming() {
        final IncomingRequest req = this.pendingIncoming;
        if (req == null || isFinishing() || isDestroyed()) return;
        this.pendingIncoming = null;

        uiHandler.postDelayed(() -> {
            if (isFinishing() || isDestroyed()) return;
            if (req.urls.size() > 1) {
                AddDownloadDialog.showBatch(this, req.urls, () -> openDownloads(DownloadSubTab.ACTIVE));
            } else if (req.openInBrowser) {
                selectTab(NavTab.BROWSER);
                if (this.browserView != null) {
                    this.browserView.openUrl(req.urls.get(0));
                }
            } else {
                // Always show download popup when invoked as external downloader
                AddDownloadDialog.show(this, req.urls.get(0), req.suggestedName, req.headers,
                        () -> openDownloads(DownloadSubTab.ACTIVE));
            }
        }, 90L);
    }

    private void openCompleted(DownloadItem item) {
        if (item.completedUri == null) {
            Toast.makeText(this, "Berkas tersimpan di folder Download", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(Uri.parse(item.completedUri),
                    item.mimeType != null ? item.mimeType : "*/*");
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Buka dengan"));
        } catch (Exception e) {
            Toast.makeText(this, "Tidak ada aplikasi pembuka", Toast.LENGTH_SHORT).show();
        }
    }

    private void shareCompleted(DownloadItem item) {
        if (item.completedUri == null) return;
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType(item.mimeType != null ? item.mimeType : "*/*");
            intent.putExtra(Intent.EXTRA_STREAM, Uri.parse(item.completedUri));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Bagikan"));
        } catch (Exception e) {
            Toast.makeText(this, "Gagal membagikan", Toast.LENGTH_SHORT).show();
        }
    }

    private void showDeleteDialog(final DownloadItem item) {
        if (!Settings.confirmBeforeDelete(this)) {
            this.engine.delete(item, false);
            refreshDownloadsUi();
            return;
        }
        String meta;
        if (item.status == DownloadItem.Status.COMPLETED) {
            meta = (item.totalBytes > 0 ? Fmt.bytes(item.totalBytes) + " · " : "") + "Selesai";
        } else {
            String progress = Fmt.bytes(item.downloadedBytes())
                    + (item.totalBytes > 0 ? " / " + Fmt.bytes(item.totalBytes) : "");
            meta = progress + " · " + statusLabelShort(item);
        }
        AppDialog.deleteDownload(this, item, meta, deleteFile -> {
            this.engine.delete(item, deleteFile);
            refreshDownloadsUi();
        });
    }

    private String statusLabelShort(DownloadItem item) {
        switch (item.status) {
            case DOWNLOADING: return "Mengunduh";
            case MERGING: return "Menyimpan";
            case QUEUED: return "Antre";
            case WAITING_NETWORK: return "Menunggu jaringan";
            case PAUSED: return "Dijeda";
            case FAILED: return "Gagal";
            default: return "Selesai";
        }
    }

    private void showUrlSheet(String prefill) {
        LinearLayout sheet = AppDialog.sheet(this, "Tambah URL", "Satu atau banyak URL (pisah baris)");

        final EditText input = new EditText(this);
        input.setHint("https://...");
        input.setTextColor(Ui.text(this));
        input.setHintTextColor(Ui.muted(this));
        input.setMinLines(2);
        input.setMaxLines(6);
        input.setBackground(Ui.rounded(Ui.cardAlt(this), Ui.smallRadius(this), this));
        input.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
        if (prefill != null) {
            input.setText(prefill);
            input.setSelection(prefill.length());
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 12);
        sheet.addView(input, lp);

        LinearLayout pasteBtn = Ui.iconTextButton(this, Icons.Kind.CLIPBOARD, "Tempel clipboard", false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(this, 8);
        pasteBtn.setOnClickListener(v -> {
            String clip = clipboardTextWithUrl();
            if (clip == null) {
                Toast.makeText(this, "Clipboard kosong", Toast.LENGTH_SHORT).show();
            } else {
                input.setText(clip);
                input.setSelection(clip.length());
            }
        });
        sheet.addView(pasteBtn, plp);

        Button cancel = AppDialog.secondaryButton(this, "Batal");
        Button next = AppDialog.primaryButton(this, "Periksa");
        sheet.addView(AppDialog.buttonRow(this, cancel, next));

        final Dialog dlg = AppDialog.show(this, sheet, true);
        cancel.setOnClickListener(v -> dlg.dismiss());
        next.setOnClickListener(v -> {
            List<String> urls = HttpCore.extractAllUrls(input.getText().toString());
            if (urls.isEmpty()) {
                Toast.makeText(this, "URL tidak valid", Toast.LENGTH_SHORT).show();
                return;
            }
            dlg.dismiss();
            if (urls.size() > 1) {
                AddDownloadDialog.showBatch(this, urls, () -> openDownloads(DownloadSubTab.ACTIVE));
            } else {
                showAddDialog(urls.get(0), null);
            }
        });
    }

    public void showAddDialog(String url, Map<String, String> headers) {
        showAddDialog(url, null, headers);
    }

    public void showAddDialog(String url, String suggestedName, Map<String, String> headers) {
        if (url == null) {
            showUrlSheet(null);
            return;
        }
        if (Settings.confirmBeforeDownload(this)) {
            AddDownloadDialog.show(this, url, suggestedName, headers, () -> openDownloads(DownloadSubTab.ACTIVE));
            return;
        }
        this.engine.add(url, suggestedName, Settings.defaultThreads(this), headers);
        openDownloads(DownloadSubTab.ACTIVE);
    }

    private void launchWallpaperPicker() {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("image/*");
            startActivityForResult(pick, REQ_PICK_WALLPAPER);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                fallback.setType("image/*");
                startActivityForResult(fallback, REQ_PICK_WALLPAPER);
            } catch (Exception ignored) {
                Toast.makeText(this, "Tidak dapat membuka galeri", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showBackupExportSheet() {
        final BackupManager.ExportOptions opts = new BackupManager.ExportOptions();
        BrowserStore bs = BrowserStore.get(this);
        int homeCount = bs.homeNodes().size();
        int bmCount = bs.bookmarks().size();
        int wlCount = bs.whitelistedHosts().size();
        int histCount = bs.history().size();
        int dlCount = this.store.items().size();

        LinearLayout sheet = AppDialog.sheet(this, "Cadangkan & Ekspor Preset",
                "Semua 100+ kustomisasi UI, warna, dock, menu & setelan ikut diekspor penuh");
        final Dialog[] dlgRef = new Dialog[1];

        // Mode switcher: Cadangan Lengkap vs Preset Setelan Default
        final LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams mrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mrLp.topMargin = Ui.dp(this, 10);
        sheet.addView(modeRow, mrLp);

        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(0, Ui.dp(this, 8), 0, 0);
        sheet.addView(listBox);

        final Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            modeRow.removeAllViews();
            int smallR = Ui.smallRadius(this);
            String[] modes = {"Cadangan Lengkap", "Preset Setelan Default"};
            for (int i = 0; i < 2; i++) {
                final boolean isPreset = (i == 1);
                boolean active = (opts.defaultPresetMode == isPreset);
                TextView pill = Ui.text(this, modes[i], 12.0f,
                        active ? Ui.onAccent(this) : Ui.text(this), active);
                pill.setSingleLine(true);
                pill.setGravity(Gravity.CENTER);
                pill.setIncludeFontPadding(false);
                pill.setBackground(Ui.ripple(this, Ui.outlined(
                        active ? Ui.accent(this) : Ui.cardAlt(this),
                        active ? Ui.accent(this) : Ui.border(this), 1, smallR, this)));
                pill.setPadding(Ui.dp(this, 10), Ui.dp(this, 9), Ui.dp(this, 10), Ui.dp(this, 9));
                pill.setOnClickListener(v -> {
                    opts.defaultPresetMode = isPreset;
                    if (isPreset) {
                        opts.settings = true;
                        opts.home = true;
                        opts.bookmarks = false;
                        opts.history = false;
                        opts.downloads = false;
                        opts.includeWallpaper = false;
                    } else {
                        opts.settings = true;
                        opts.home = true;
                        opts.bookmarks = true;
                        opts.history = true;
                        opts.downloads = true;
                        opts.includeWallpaper = true;
                    }
                    paint[0].run();
                });
                LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
                if (i > 0) plp.leftMargin = Ui.dp(this, 6);
                modeRow.addView(pill, plp);
            }

            listBox.removeAllViews();
            listBox.addView(backupCheckRow("Semua Setelan & Kustomisasi UI",
                    "Tema, warna toolbar, dock, menu CC, beranda, uBlock, DoH, player & engine", opts.settings, () -> {
                        opts.settings = !opts.settings;
                        paint[0].run();
                    }));
            if (opts.settings && !Settings.homeWallpaperPath(this).isEmpty()) {
                listBox.addView(backupCheckRow("Sertakan Gambar Wallpaper",
                        "Sematkan wallpaper beranda (<= 4 MB) ke dalam JSON", opts.includeWallpaper, () -> {
                            opts.includeWallpaper = !opts.includeWallpaper;
                            paint[0].run();
                        }));
            }
            listBox.addView(backupCheckRow("Beranda & Pintasan",
                    homeCount + " pintasan & folder 2x2", opts.home, () -> {
                        opts.home = !opts.home;
                        paint[0].run();
                    }));
            listBox.addView(backupCheckRow("Bookmark & Daftar Putih",
                    bmCount + " bookmark · " + wlCount + " izin munculan", opts.bookmarks, () -> {
                        opts.bookmarks = !opts.bookmarks;
                        paint[0].run();
                    }));
            listBox.addView(backupCheckRow("Riwayat Browser",
                    histCount + " riwayat kunjungan", opts.history, () -> {
                        opts.history = !opts.history;
                        paint[0].run();
                    }));
            listBox.addView(backupCheckRow("Daftar Unduhan",
                    dlCount + " entri metadata unduhan", opts.downloads, () -> {
                        opts.downloads = !opts.downloads;
                        paint[0].run();
                    }));
        };
        paint[0].run();

        Button copyShareBtn = AppDialog.secondaryButton(this, "Salin JSON");
        Button saveBtn = AppDialog.primaryButton(this, "Simpan .json");
        sheet.addView(AppDialog.buttonRow(this, copyShareBtn, saveBtn));

        dlgRef[0] = AppDialog.show(this, sheet, true);
        copyShareBtn.setOnClickListener(v -> {
            if (!opts.settings && !opts.home && !opts.bookmarks && !opts.history && !opts.downloads) {
                Toast.makeText(this, "Pilih minimal 1 kategori", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                // Skip large wallpaper base64 when copying to clipboard so clipboard never overflows
                BackupManager.ExportOptions clipOpts = new BackupManager.ExportOptions();
                clipOpts.settings = opts.settings;
                clipOpts.home = opts.home;
                clipOpts.bookmarks = opts.bookmarks;
                clipOpts.history = opts.history;
                clipOpts.downloads = opts.downloads;
                clipOpts.includeWallpaper = false;
                clipOpts.defaultPresetMode = opts.defaultPresetMode;
                String json = BackupManager.createBackupJson(this, clipOpts);
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("VZDM+ Preset JSON", json));
                    Toast.makeText(this, "JSON preset disalin ke papan klip", Toast.LENGTH_SHORT).show();
                }
                dlgRef[0].dismiss();
            } catch (Exception e) {
                Toast.makeText(this, "Gagal membuat JSON: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
        saveBtn.setOnClickListener(v -> {
            if (!opts.settings && !opts.home && !opts.bookmarks && !opts.history && !opts.downloads) {
                Toast.makeText(this, "Pilih minimal 1 kategori untuk dicadangkan", Toast.LENGTH_SHORT).show();
                return;
            }
            this.pendingBackupOpts = opts;
            dlgRef[0].dismiss();
            try {
                Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                create.addCategory(Intent.CATEGORY_OPENABLE);
                create.setType("application/json");
                create.putExtra(Intent.EXTRA_TITLE, BackupManager.suggestedFileName(opts.defaultPresetMode));
                startActivityForResult(create, REQ_BACKUP_EXPORT);
            } catch (Exception e) {
                Toast.makeText(this, "Tidak dapat membuka pemilih penyimpanan", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void launchBackupImportPicker() {
        try {
            Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            pick.setType("*/*");
            pick.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
            startActivityForResult(pick, REQ_BACKUP_IMPORT);
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Intent.ACTION_GET_CONTENT);
                fallback.setType("*/*");
                startActivityForResult(fallback, REQ_BACKUP_IMPORT);
            } catch (Exception ignored) {
                Toast.makeText(this, "Tidak dapat membuka pemilih berkas", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showBackupRestoreSheet(final BackupManager.ParsedBackup backup) {
        final boolean[] selSettings = {backup.settingsCount > 0};
        final boolean[] selHome = {backup.homeNodeCount > 0};
        final boolean[] selBookmarks = {backup.bookmarkCount > 0 || backup.whitelistCount > 0};
        final boolean[] selHistory = {backup.historyCount > 0};
        final boolean[] selDownloads = {backup.downloadCount > 0};

        String sub = "VZDM+ " + backup.appVersion
                + (backup.createdAt > 0L ? (" · " + Fmt.dateTimeShort(backup.createdAt)) : "");
        LinearLayout sheet = AppDialog.sheet(this, "Pulihkan dari cadangan", sub);
        final Dialog[] dlgRef = new Dialog[1];

        final LinearLayout listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(0, Ui.dp(this, 10), 0, 0);
        sheet.addView(listBox);

        final Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            listBox.removeAllViews();
            if (backup.settingsCount > 0) {
                String stSub = backup.settingsCount + " preferensi"
                        + (backup.hasWallpaper ? " + gambar wallpaper" : "");
                listBox.addView(backupCheckRow("Setelan & Tampilan", stSub, selSettings[0], () -> {
                    selSettings[0] = !selSettings[0];
                    paint[0].run();
                }));
            }
            if (backup.homeNodeCount > 0) {
                listBox.addView(backupCheckRow("Beranda & Pintasan",
                        backup.homeNodeCount + " pintasan & folder 2x2", selHome[0], () -> {
                            selHome[0] = !selHome[0];
                            paint[0].run();
                        }));
            }
            if (backup.bookmarkCount > 0 || backup.whitelistCount > 0) {
                listBox.addView(backupCheckRow("Bookmark & Daftar Putih",
                        backup.bookmarkCount + " bookmark · " + backup.whitelistCount + " izin munculan",
                        selBookmarks[0], () -> {
                            selBookmarks[0] = !selBookmarks[0];
                            paint[0].run();
                        }));
            }
            if (backup.historyCount > 0) {
                listBox.addView(backupCheckRow("Riwayat Browser",
                        backup.historyCount + " riwayat kunjungan", selHistory[0], () -> {
                            selHistory[0] = !selHistory[0];
                            paint[0].run();
                        }));
            }
            if (backup.downloadCount > 0) {
                listBox.addView(backupCheckRow("Daftar Unduhan",
                        backup.downloadCount + " entri unduhan", selDownloads[0], () -> {
                            selDownloads[0] = !selDownloads[0];
                            paint[0].run();
                        }));
            }
        };
        paint[0].run();

        Button cancelBtn = AppDialog.secondaryButton(this, "Batal");
        Button restoreBtn = AppDialog.primaryButton(this, "Pulihkan");
        sheet.addView(AppDialog.buttonRow(this, cancelBtn, restoreBtn));

        dlgRef[0] = AppDialog.show(this, sheet, true);
        cancelBtn.setOnClickListener(v -> dlgRef[0].dismiss());
        restoreBtn.setOnClickListener(v -> {
            if (!selSettings[0] && !selHome[0] && !selBookmarks[0] && !selHistory[0] && !selDownloads[0]) {
                Toast.makeText(this, "Pilih minimal 1 kategori untuk dipulihkan", Toast.LENGTH_SHORT).show();
                return;
            }
            dlgRef[0].dismiss();
            try {
                String msg = BackupManager.applyBackup(
                        this, backup,
                        selSettings[0], selHome[0], selBookmarks[0], selHistory[0], selDownloads[0]);
                rebuildRootUi();
                if (this.browserView != null) {
                    this.browserView.refreshLayoutPrefs();
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Gagal memulihkan: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });
    }

    private LinearLayout backupCheckRow(String title, String subtitle, boolean checked, Runnable onToggle) {
        int smallR = Ui.smallRadius(this);
        int acc = Ui.accent(this);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.ripple(this, checked
                ? Ui.outlined(Ui.accentSoft(this), acc, 1, smallR, this)
                : Ui.outlined(Ui.cardAlt(this), Ui.border(this), 1, smallR, this)));
        row.setPadding(Ui.dp(this, 12), Ui.dp(this, 10), Ui.dp(this, 12), Ui.dp(this, 10));

        LinearLayout box = new LinearLayout(this);
        box.setGravity(Gravity.CENTER);
        box.setBackground(checked
                ? Ui.rounded(acc, 6, this)
                : Ui.outlined(Color.TRANSPARENT, Ui.muted(this), 1, 6, this));
        ImageView check = Icons.view(this, Icons.Kind.CHECK, 13, Ui.onAccent(this));
        check.setVisibility(checked ? View.VISIBLE : View.INVISIBLE);
        box.addView(check, new LinearLayout.LayoutParams(Ui.dp(this, 13), Ui.dp(this, 13)));
        row.addView(box, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(this, 11), 0, 0, 0);
        col.addView(Ui.text(this, title, 13.5f, Ui.text(this), checked));
        TextView sub = Ui.text(this, subtitle, 11.5f, Ui.muted(this), false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        col.addView(sub);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        row.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            onToggle.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(this, 7);
        row.setLayoutParams(lp);
        return row;
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_PICK_WALLPAPER) {
            try {
                File outFile = new File(getFilesDir(), "home_wallpaper.jpg");
                try (InputStream is = getContentResolver().openInputStream(uri);
                     FileOutputStream fos = new FileOutputStream(outFile)) {
                    if (is != null) {
                        byte[] buf = new byte[16384];
                        int n;
                        while ((n = is.read(buf)) > 0) {
                            fos.write(buf, 0, n);
                        }
                    }
                }
                Settings.setHomeWallpaperPath(this, outFile.getAbsolutePath());
                Settings.setHomeWallpaperMode(this, "Gambar");
                if (this.browserView != null) {
                    this.browserView.refreshLayoutPrefs();
                }
                if (this.settingsView != null) {
                    this.settingsView.render();
                }
                Toast.makeText(this, "Wallpaper beranda diperbarui", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Gagal memuat gambar latar", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQ_BACKUP_EXPORT) {
            try {
                String json = BackupManager.createBackupJson(this, this.pendingBackupOpts);
                BackupManager.writeTextToUri(this, uri, json);
                Toast.makeText(this, "Cadangan VZDM+ berhasil disimpan", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Gagal menyimpan cadangan: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQ_BACKUP_IMPORT) {
            try {
                String text = BackupManager.readTextFromUri(this, uri);
                BackupManager.ParsedBackup parsed = BackupManager.inspectBackup(text);
                if (!parsed.hasAnyData()) {
                    Toast.makeText(this, "Berkas cadangan tidak berisi data", Toast.LENGTH_SHORT).show();
                    return;
                }
                showBackupRestoreSheet(parsed);
            } catch (Exception e) {
                Toast.makeText(this, "Gagal membaca cadangan: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    private void requestPermissionsIfNeeded() {
        List<String> perms = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0) {
            perms.add("android.permission.POST_NOTIFICATIONS");
        }
        if (Build.VERSION.SDK_INT < 29
                && checkSelfPermission("android.permission.WRITE_EXTERNAL_STORAGE") != 0) {
            perms.add("android.permission.WRITE_EXTERNAL_STORAGE");
        }
        if (!perms.isEmpty()) {
            requestPermissions(perms.toArray(new String[0]), 1);
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (BrowserEngine.get(this).isInitialized()) {
            BrowserEngine.get(this).notifyConfigurationChanged(newConfig);
        }
        // Keep GeckoView attached intact across rotation so fullscreen video never resets or loses surface!
        int maxW = Ui.responsiveMaxWidthPx(this);
        if (this.headerStack != null && this.headerStack.getLayoutParams() != null) {
            this.headerStack.getLayoutParams().width = maxW;
            this.headerStack.requestLayout();
        }
        if (this.bodyInner != null && this.bodyInner.getLayoutParams() != null) {
            this.bodyInner.getLayoutParams().width = maxW;
            this.bodyInner.requestLayout();
        }
        if (this.browserView != null) {
            this.browserView.onConfigurationChanged();
        }
        applyBrowserFullscreen(this.browserFullscreen);
    }

    private void handleAppExitRequest() {
        if (!Settings.confirmBeforeExit(this)) {
            exitedCleanly = true;
            if (Settings.browserClearOnExit(this)) {
                BrowserEngine.get(this).clearOnExitIfEnabled(this::finishAndRemoveTask);
            } else {
                finishAndRemoveTask();
            }
            return;
        }
        showExitConfirmDialog();
    }

    private void showExitConfirmDialog() {
        final boolean[] clearChecked = {Settings.browserClearOnExit(this)};
        final int[] exitMask = {Settings.browserClearOnExitMask(this)};
        int danger = Ui.danger(this);
        int smallR = Ui.smallRadius(this);

        LinearLayout sheet = AppDialog.sheet(this, "Keluar dari VZDM+?",
                "Pastikan tidak ada unduhan aktif yang ingin dilanjutkan");

        final LinearLayout toggleCard = new LinearLayout(this);
        toggleCard.setOrientation(LinearLayout.HORIZONTAL);
        toggleCard.setGravity(Gravity.CENTER_VERTICAL);
        toggleCard.setPadding(Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12), Ui.dp(this, 12));

        final LinearLayout checkBox = new LinearLayout(this);
        checkBox.setGravity(Gravity.CENTER);
        final ImageView checkMark = Icons.view(this, Icons.Kind.CHECK, 13, Color.WHITE);
        checkBox.addView(checkMark, new LinearLayout.LayoutParams(Ui.dp(this, 13), Ui.dp(this, 13)));
        toggleCard.addView(checkBox, new LinearLayout.LayoutParams(Ui.dp(this, 22), Ui.dp(this, 22)));

        LinearLayout tCol = new LinearLayout(this);
        tCol.setOrientation(LinearLayout.VERTICAL);
        tCol.setPadding(Ui.dp(this, 10), 0, Ui.dp(this, 8), 0);
        tCol.addView(Ui.text(this, "Hapus data penjelajahan saat keluar", 13.0f, Ui.text(this), false));
        final TextView tSub = Ui.text(this, "", 11.5f, Ui.muted(this), false);
        tCol.addView(tSub);
        toggleCard.addView(tCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        final TextView editPill = Ui.text(this, "Pilih", 11.5f, Ui.accent(this), true);
        editPill.setSingleLine(true);
        editPill.setIncludeFontPadding(false);
        editPill.setBackground(Ui.ripple(this, Ui.rounded(Ui.accentSoft(this), 8, this)));
        editPill.setPadding(Ui.dp(this, 10), Ui.dp(this, 5), Ui.dp(this, 10), Ui.dp(this, 5));
        toggleCard.addView(editPill, Ui.wrapParams());

        Button cancelBtn = AppDialog.secondaryButton(this, "Batal");
        final Button exitBtn = AppDialog.primaryButton(this, "Keluar");

        final Runnable paintToggle = () -> {
            boolean on = clearChecked[0];
            int count = Settings.countClearFlags(exitMask[0]);
            tSub.setText(count > 0 ? (count + " kategori dipilih") : "Tidak ada data dipilih");
            toggleCard.setBackground(Ui.ripple(this, on
                    ? Ui.outlined(Ui.withAlpha(danger, 20), Ui.withAlpha(danger, 95), 1, smallR, this)
                    : Ui.outlined(Ui.cardAlt(this), Ui.border(this), 1, smallR, this)));
            checkBox.setBackground(on
                    ? Ui.rounded(danger, 6, this)
                    : Ui.outlined(Color.TRANSPARENT, Ui.muted(this), 1, 6, this));
            checkMark.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            editPill.setVisibility(on ? View.VISIBLE : View.GONE);
            exitBtn.setText(on && count > 0 ? "Hapus & Keluar" : "Keluar");
            exitBtn.setBackground(Ui.ripple(this, Ui.rounded(on ? danger : Ui.accent(this), smallR, this)));
            exitBtn.setTextColor(on ? Color.WHITE : Ui.onAccent(this));
        };
        paintToggle.run();

        toggleCard.setOnClickListener(v -> {
            clearChecked[0] = !clearChecked[0];
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            paintToggle.run();
        });

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(this, 12);
        sheet.addView(toggleCard, tlp);
        sheet.addView(AppDialog.buttonRow(this, cancelBtn, exitBtn));

        final Dialog dlg = AppDialog.show(this, sheet, true);
        editPill.setOnClickListener(v -> AppDialog.browserDataPicker(
                this,
                "Data dihapus saat keluar",
                "Pilih data yang dibersihkan otomatis saat keluar",
                "Simpan",
                exitMask[0],
                false,
                newMask -> {
                    exitMask[0] = newMask;
                    Settings.setBrowserClearOnExitMask(this, newMask);
                    paintToggle.run();
                }));

        cancelBtn.setOnClickListener(v -> dlg.dismiss());
        exitBtn.setOnClickListener(v -> {
            dlg.dismiss();
            exitedCleanly = true;
            int maskToClear = clearChecked[0] ? exitMask[0] : 0;
            if (maskToClear != 0 && BrowserEngine.get(this).isInitialized()) {
                BrowserEngine.get(this).clearBrowserData(maskToClear, false, this::finishAndRemoveTask);
            } else {
                finishAndRemoveTask();
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (this.selectionMode) {
            exitSelectionMode();
            return;
        }
        if (this.currentTab == NavTab.BROWSER) {
            if (this.browserView != null && this.browserView.handleBackPressed()) {
                return;
            }
            // Do NOT jump to Downloads on Back from Browser; show Exit Confirmation instead!
            handleAppExitRequest();
            return;
        }
        if (this.currentTab == NavTab.SETTINGS) {
            if (this.settingsView != null && this.settingsView.navigateBack()) {
                return;
            }
            selectTab(this.lastNonSettingsTab != null ? this.lastNonSettingsTab : NavTab.BROWSER);
            return;
        }
        if (this.currentTab == NavTab.DOWNLOADS) {
            selectTab(NavTab.BROWSER);
            return;
        }
        handleAppExitRequest();
    }

    @Override
    protected void onDestroy() {
        if (this.browserView != null) {
            this.browserView.detach();
            this.browserView = null;
        }
        if (isFinishing() && !exitedCleanly && Settings.browserClearOnExit(this)) {
            exitedCleanly = true;
            BrowserEngine.get(this).clearOnExitIfEnabled(null);
        }
        super.onDestroy();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashLog.install(this);
        Settings.ensureV35Defaults(this);
        Settings.ensureV36Defaults(this);
        Settings.ensureV41Defaults(this);
        Settings.ensureV49Defaults(this);
        HttpCore.ignoreSslErrors = Settings.ignoreSslErrors(this);
        HttpCore.syncDohSettings(this);
        this.store = DownloadStore.get(this);
        this.engine = DownloadEngine.get(this);

        for (DownloadItem item : this.store.items()) {
            if (item.status == DownloadItem.Status.COMPLETED) {
                this.knownCompleted.add(item.id);
            }
        }

        rebuildRootUi();
        captureIncomingIntent(getIntent());

        final String crash = CrashLog.readAndClear(this);
        if (crash != null && !crash.isEmpty()) {
            String snippet = crash.length() > 1000 ? crash.substring(0, 1000) : crash;
            AppDialog.confirm(this, "Laporan error", snippet, "Tutup", "Salin", () -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("crash", crash));
                }
            });
        }

        if (this.pendingIncoming == null) {
            requestPermissionsIfNeeded();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        captureIncomingIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        this.store.addListener(this.listener);
        Ui.applyWindowChrome(this);
        if (BrowserEngine.get(this).isInitialized()) {
            BrowserEngine.get(this).setBrowserVisible(this.currentTab == NavTab.BROWSER);
        }
        refreshDownloadsUi();
        dispatchPendingIncoming();
    }

    @Override
    protected void onPause() {
        this.store.removeListener(this.listener);
        if (BrowserEngine.get(this).isInitialized()) {
            BrowserEngine.get(this).setBrowserVisible(false);
        }
        super.onPause();
    }
}
