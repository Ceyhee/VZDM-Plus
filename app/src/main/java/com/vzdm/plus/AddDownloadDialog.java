package com.vzdm.plus;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import java.net.URL;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class AddDownloadDialog {
    private static final int[] THREAD_OPTIONS = {1, 2, 4, 8, 16, 32};

    private AddDownloadDialog() {
    }

    public static String friendlyName(String url) {
        String name = HttpCore.fileNameFromUrl(url);
        if (name == null || name.length() > 75) {
            return null;
        }
        if (name.contains(".") || name.length() <= 32) {
            return name;
        }
        return null;
    }

    public static String hostOf(String url) {
        try {
            String host = new URL(url).getHost();
            return host != null ? host : "-";
        } catch (Exception e) {
            return "-";
        }
    }

    private static TextView infoRow(Activity act, LinearLayout parent, String label, String value) {
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, Ui.dp(act, 3), 0, Ui.dp(act, 3));
        row.addView(Ui.text(act, label, 12.5f, Ui.muted(act), false),
                new LinearLayout.LayoutParams(Ui.dp(act, 92), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView val = Ui.text(act, value, 12.5f, Ui.text(act), true);
        val.setMaxLines(2);
        val.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(val, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        parent.addView(row);
        return val;
    }

    private static void paintChips(Activity act, Button[] buttons, int selected) {
        for (int i = 0; i < buttons.length; i++) {
            boolean sel = THREAD_OPTIONS[i] == selected;
            buttons[i].setBackground(Ui.rounded(sel ? Ui.accent(act) : Ui.cardAlt(act), Ui.smallRadius(act), act));
            buttons[i].setTextColor(sel ? Ui.onAccent(act) : Ui.text(act));
            buttons[i].setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    public static void showBatch(final Activity act, final List<String> urls, final Runnable onStarted) {
        LinearLayout sheet = AppDialog.sheet(act, "Unduhan batch", urls.size() + " URL");

        StringBuilder preview = new StringBuilder();
        int showCount = Math.min(6, urls.size());
        for (int i = 0; i < showCount; i++) {
            if (i > 0) preview.append('\n');
            String u = urls.get(i);
            String n = friendlyName(u);
            preview.append(i + 1).append(". ").append(n != null ? n : u);
        }
        if (urls.size() > showCount) {
            preview.append("\n+ ").append(urls.size() - showCount).append(" lainnya");
        }
        TextView listTv = Ui.text(act, preview.toString(), 12.5f, Ui.text(act), false);
        listTv.setBackground(Ui.rounded(Ui.cardAlt(act), Ui.smallRadius(act), act));
        listTv.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 12), Ui.dp(act, 10));
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = Ui.dp(act, 12);
        sheet.addView(listTv, llp);

        TextView tLabel = Ui.text(act, "Thread", 12.0f, Ui.muted(act), false);
        tLabel.setPadding(0, Ui.dp(act, 12), 0, Ui.dp(act, 6));
        sheet.addView(tLabel);

        final int[] chosenThreads = {Settings.defaultThreads(act)};
        LinearLayout chipsRow = new LinearLayout(act);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        final Button[] chipBtns = new Button[THREAD_OPTIONS.length];
        for (int i = 0; i < THREAD_OPTIONS.length; i++) {
            final int val = THREAD_OPTIONS[i];
            Button b = new Button(act);
            b.setText(String.valueOf(val));
            b.setTextSize(Ui.sp(act, 13.0f));
            b.setAllCaps(false);
            b.setSingleLine(true);
            b.setIncludeFontPadding(false);
            b.setPadding(0, Ui.dp(act, 6), 0, Ui.dp(act, 6));
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setMinHeight(Ui.dp(act, 38));
            b.setMinimumHeight(Ui.dp(act, 38));
            b.setOnClickListener(v -> {
                chosenThreads[0] = val;
                paintChips(act, chipBtns, val);
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            if (i > 0) clp.leftMargin = Ui.dp(act, 6);
            chipsRow.addView(b, clp);
            chipBtns[i] = b;
        }
        paintChips(act, chipBtns, chosenThreads[0]);
        sheet.addView(chipsRow);

        // 3-button row: Batal · Simpan · Unduh (N)
        LinearLayout btnRow = new LinearLayout(act);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = Ui.dp(act, 16);

        Button cancel = AppDialog.secondaryButton(act, "Batal");
        Button saveLater = AppDialog.secondaryButton(act, "Simpan");
        saveLater.setTextColor(Ui.accent(act));
        saveLater.setBackground(Ui.ripple(act, Ui.outlined(
                Ui.accentSoft(act), Ui.withAlpha(Ui.accent(act), 110), 1, Ui.smallRadius(act), act)));
        Button start = AppDialog.primaryButton(act, "Unduh (" + urls.size() + ")");

        btnRow.addView(cancel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.85f));
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f);
        svLp.leftMargin = Ui.dp(act, 7);
        btnRow.addView(saveLater, svLp);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.25f);
        stLp.leftMargin = Ui.dp(act, 7);
        btnRow.addView(start, stLp);
        sheet.addView(btnRow, brLp);

        final Dialog dlg = AppDialog.show(act, sheet, true);
        cancel.setOnClickListener(v -> dlg.dismiss());
        saveLater.setOnClickListener(v -> {
            int saved = DownloadEngine.get(act).addBatchSaved(urls, chosenThreads[0], null);
            Toast.makeText(act, saved + " disimpan ke daftar unduhan", Toast.LENGTH_SHORT).show();
            dlg.dismiss();
        });
        start.setOnClickListener(v -> {
            int added = DownloadEngine.get(act).addBatch(urls, chosenThreads[0], null);
            Toast.makeText(act, added + " ditambahkan", Toast.LENGTH_SHORT).show();
            dlg.dismiss();
            if (onStarted != null) onStarted.run();
        });
    }

    public static void show(final Activity act, final String initialUrl, Map<String, String> headers, final Runnable onStarted) {
        show(act, initialUrl, null, headers, onStarted);
    }

    public static void show(final Activity act, final String initialUrl, final String prefillFileName, Map<String, String> headers, final Runnable onStarted) {
        HttpCore.timeoutMs = Settings.timeoutSeconds(act) * 1000;
        HttpCore.autoRefererOn403 = Settings.autoReferer(act);
        HttpCore.ignoreSslErrors = Settings.ignoreSslErrors(act);
        HttpCore.syncDohSettings(act);

        final Map<String, String> reqHeaders = new LinkedHashMap<>();
        if (headers != null) {
            reqHeaders.putAll(headers);
        }
        String customUa = Settings.customUserAgent(act);
        if (!customUa.isEmpty() && HttpCore.getHeaderIgnoreCase(reqHeaders, "User-Agent") == null) {
            reqHeaders.put("User-Agent", customUa);
        }

        final String[] targetUrl = {initialUrl};
        final String[] probedFinalUrl = {null};
        final String[] chosenVariantLabel = {null};
        final int[] chosenThreads = {Settings.defaultThreads(act)};
        final long[] probedSize = {-1L};
        final String[] probedMime = {null};
        final Boolean[] probedRange = {null};
        final String[] probedEtag = {null};

        LinearLayout sheet = AppDialog.sheet(act, null, null);

        // Minimalist header
        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        final FileIcons.Badge badge = new FileIcons.Badge(act, 48);
        badge.bind(act, friendlyName(initialUrl), null, HlsPlaylist.isHlsUrl(initialUrl));
        hdr.addView(badge.root, new LinearLayout.LayoutParams(Ui.dp(act, 48), Ui.dp(act, 48)));

        LinearLayout titleCol = new LinearLayout(act);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(Ui.dp(act, 12), 0, 0, 0);
        titleCol.addView(Ui.text(act, "Unduhan baru", 17.5f, Ui.text(act), true));
        final TextView subTitle = Ui.text(act, "Memeriksa...", 12.0f, Ui.muted(act), false);
        titleCol.addView(subTitle);
        hdr.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        final ProgressBar spinner = new ProgressBar(act);
        hdr.addView(spinner, new LinearLayout.LayoutParams(Ui.dp(act, 24), Ui.dp(act, 24)));
        sheet.addView(hdr);

        // Warning row (vector alert icon + concise text)
        final LinearLayout warnRow = new LinearLayout(act);
        warnRow.setOrientation(LinearLayout.HORIZONTAL);
        warnRow.setGravity(Gravity.CENTER_VERTICAL);
        warnRow.setBackground(Ui.rounded(Ui.withAlpha(Ui.warning(act), 28), Ui.smallRadius(act), act));
        warnRow.setPadding(Ui.dp(act, 10), Ui.dp(act, 8), Ui.dp(act, 10), Ui.dp(act, 8));
        final ImageView warnIcon = Icons.view(act, Icons.Kind.ALERT, 16, Ui.warning(act));
        warnRow.addView(warnIcon, new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));
        final TextView warnText = Ui.text(act, "", 12.0f, Ui.warning(act), false);
        warnText.setPadding(Ui.dp(act, 8), 0, 0, 0);
        warnRow.addView(warnText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = Ui.dp(act, 10);
        DownloadItem dup = DownloadEngine.get(act).findDuplicate(initialUrl);
        if (dup != null) {
            warnText.setText("Sudah ada di daftar");
            warnRow.setVisibility(View.VISIBLE);
        } else {
            warnRow.setVisibility(View.GONE);
        }
        sheet.addView(warnRow, wlp);

        // Filename input
        final EditText nameEdit = new EditText(act);
        nameEdit.setHint("Nama berkas");
        nameEdit.setTextColor(Ui.text(act));
        nameEdit.setHintTextColor(Ui.muted(act));
        nameEdit.setTextSize(Ui.sp(act, 14.5f));
        nameEdit.setSingleLine(true);
        nameEdit.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        nameEdit.setBackground(Ui.rounded(Ui.cardAlt(act), Ui.smallRadius(act), act));
        nameEdit.setPadding(Ui.dp(act, 14), Ui.dp(act, 11), Ui.dp(act, 14), Ui.dp(act, 11));
        String initialName = (prefillFileName != null && !prefillFileName.trim().isEmpty())
                ? prefillFileName.trim()
                : friendlyName(initialUrl);
        if (initialName != null) {
            nameEdit.setText(DownloadEngine.get(act).uniqueDisplayName(initialName, null));
        }
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = Ui.dp(act, 12);
        sheet.addView(nameEdit, nlp);

        final boolean[] userEditedName = {false};
        nameEdit.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {
                if (nameEdit.hasFocus()) userEditedName[0] = true;
            }
        });

        // HLS Quality Picker
        final LinearLayout hlsQualityWrap = new LinearLayout(act);
        hlsQualityWrap.setOrientation(LinearLayout.VERTICAL);
        hlsQualityWrap.setVisibility(View.GONE);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = Ui.dp(act, 10);
        TextView hlsQLabel = Ui.text(act, "Kualitas", 12.0f, Ui.muted(act), false);
        hlsQLabel.setPadding(0, 0, 0, Ui.dp(act, 6));
        hlsQualityWrap.addView(hlsQLabel);
        HorizontalScrollView hlsScroll = new HorizontalScrollView(act);
        hlsScroll.setHorizontalScrollBarEnabled(false);
        final LinearLayout hlsQualityChips = new LinearLayout(act);
        hlsQualityChips.setOrientation(LinearLayout.HORIZONTAL);
        hlsScroll.addView(hlsQualityChips);
        hlsQualityWrap.addView(hlsScroll);
        sheet.addView(hlsQualityWrap, hlp);

        // Info card
        LinearLayout infoBox = new LinearLayout(act);
        infoBox.setOrientation(LinearLayout.VERTICAL);
        infoBox.setBackground(Ui.rounded(Ui.cardAlt(act), Ui.smallRadius(act), act));
        infoBox.setPadding(Ui.dp(act, 14), Ui.dp(act, 10), Ui.dp(act, 14), Ui.dp(act, 10));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.topMargin = Ui.dp(act, 10);
        final TextView sizeRow = infoRow(act, infoBox, "Ukuran", "...");
        final TextView typeRow = infoRow(act, infoBox, "Tipe", "...");
        final TextView serverRow = infoRow(act, infoBox, "Server", hostOf(initialUrl));
        final TextView modeRow = infoRow(act, infoBox, "Mode", "...");
        sheet.addView(infoBox, ilp);

        // Thread chips
        TextView tLabel = Ui.text(act, "Thread", 12.0f, Ui.muted(act), false);
        tLabel.setPadding(0, Ui.dp(act, 12), 0, Ui.dp(act, 6));
        sheet.addView(tLabel);

        LinearLayout chipsRow = new LinearLayout(act);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        final Button[] chipBtns = new Button[THREAD_OPTIONS.length];
        for (int i = 0; i < THREAD_OPTIONS.length; i++) {
            final int val = THREAD_OPTIONS[i];
            Button b = new Button(act);
            b.setText(String.valueOf(val));
            b.setTextSize(Ui.sp(act, 13.0f));
            b.setAllCaps(false);
            b.setSingleLine(true);
            b.setIncludeFontPadding(false);
            b.setPadding(0, Ui.dp(act, 6), 0, Ui.dp(act, 6));
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setMinHeight(Ui.dp(act, 38));
            b.setMinimumHeight(Ui.dp(act, 38));
            b.setOnClickListener(v -> {
                chosenThreads[0] = val;
                paintChips(act, chipBtns, val);
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            if (i > 0) clp.leftMargin = Ui.dp(act, 6);
            chipsRow.addView(b, clp);
            chipBtns[i] = b;
        }
        paintChips(act, chipBtns, chosenThreads[0]);
        sheet.addView(chipsRow);

        // Collapsible advanced row with vector chevron
        LinearLayout advToggle = new LinearLayout(act);
        advToggle.setOrientation(LinearLayout.HORIZONTAL);
        advToggle.setGravity(Gravity.CENTER_VERTICAL);
        advToggle.setPadding(0, Ui.dp(act, 12), 0, Ui.dp(act, 4));
        advToggle.addView(Ui.text(act, "Opsi lanjutan", 12.5f, Ui.accent(act), true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        final ImageView advChev = Icons.view(act, Icons.Kind.CHEVRON_DOWN, 16, Ui.accent(act));
        advToggle.addView(advChev, new LinearLayout.LayoutParams(Ui.dp(act, 16), Ui.dp(act, 16)));
        sheet.addView(advToggle);

        final LinearLayout advBox = new LinearLayout(act);
        advBox.setOrientation(LinearLayout.VERTICAL);
        advBox.setVisibility(View.GONE);
        final EditText refererEdit = smallInput(act, "Referer", reqHeaders.get("Referer"));
        final EditText cookieEdit = smallInput(act, "Cookie", reqHeaders.get("Cookie"));
        final EditText shaEdit = smallInput(act, "SHA-256", null);
        advBox.addView(refererEdit, marginTop(act, 6));
        advBox.addView(cookieEdit, marginTop(act, 6));
        advBox.addView(shaEdit, marginTop(act, 6));
        sheet.addView(advBox);

        advToggle.setOnClickListener(v -> {
            boolean open = advBox.getVisibility() == View.VISIBLE;
            advBox.setVisibility(open ? View.GONE : View.VISIBLE);
            advChev.setImageDrawable(Icons.of(act, open ? Icons.Kind.CHEVRON_DOWN : Icons.Kind.CHEVRON_UP, 16, Ui.accent(act)));
        });

        // 3-button row: Batal · Simpan (dijeda untuk nanti) · Unduh
        LinearLayout btnRow = new LinearLayout(act);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = Ui.dp(act, 16);

        Button cancel = AppDialog.secondaryButton(act, "Batal");
        Button saveLaterBtn = AppDialog.secondaryButton(act, "Simpan");
        saveLaterBtn.setTextColor(Ui.accent(act));
        saveLaterBtn.setBackground(Ui.ripple(act, Ui.outlined(
                Ui.accentSoft(act), Ui.withAlpha(Ui.accent(act), 110), 1, Ui.smallRadius(act), act)));
        final Button startBtn = AppDialog.primaryButton(act, "Unduh");

        btnRow.addView(cancel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.8f));
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.95f);
        svLp.leftMargin = Ui.dp(act, 7);
        btnRow.addView(saveLaterBtn, svLp);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f);
        stLp.leftMargin = Ui.dp(act, 7);
        btnRow.addView(startBtn, stLp);
        sheet.addView(btnRow, brLp);

        final Dialog dlg = AppDialog.show(act, sheet, true);
        final HttpCore.Control probeControl = new HttpCore.Control();
        dlg.setOnDismissListener(d -> probeControl.stop(true));
        cancel.setOnClickListener(v -> dlg.dismiss());

        saveLaterBtn.setOnClickListener(v -> {
            String name = nameEdit.getText().toString().trim();
            Map<String, String> finalHeaders = new LinkedHashMap<>(reqHeaders);
            String ref = refererEdit.getText().toString().trim();
            if (!ref.isEmpty()) finalHeaders.put("Referer", ref);
            String ck = cookieEdit.getText().toString().trim();
            if (!ck.isEmpty()) finalHeaders.put("Cookie", ck);
            String expectedSha = shaEdit.getText().toString().trim();

            DownloadEngine.get(act).addProbed(
                    targetUrl[0],
                    probedFinalUrl[0],
                    name.isEmpty() ? null : name,
                    chosenThreads[0],
                    finalHeaders,
                    expectedSha.isEmpty() ? null : expectedSha,
                    chosenVariantLabel[0],
                    probedSize[0],
                    probedMime[0],
                    probedRange[0],
                    probedEtag[0],
                    false
            );
            Toast.makeText(act, "Disimpan ke daftar unduhan", Toast.LENGTH_SHORT).show();
            dlg.dismiss();
        });

        startBtn.setOnClickListener(v -> {
            String name = nameEdit.getText().toString().trim();
            Map<String, String> finalHeaders = new LinkedHashMap<>(reqHeaders);
            String ref = refererEdit.getText().toString().trim();
            if (!ref.isEmpty()) finalHeaders.put("Referer", ref);
            String ck = cookieEdit.getText().toString().trim();
            if (!ck.isEmpty()) finalHeaders.put("Cookie", ck);
            String expectedSha = shaEdit.getText().toString().trim();

            DownloadEngine.get(act).addProbed(
                    targetUrl[0],
                    probedFinalUrl[0],
                    name.isEmpty() ? null : name,
                    chosenThreads[0],
                    finalHeaders,
                    expectedSha.isEmpty() ? null : expectedSha,
                    chosenVariantLabel[0],
                    probedSize[0],
                    probedMime[0],
                    probedRange[0],
                    probedEtag[0],
                    true
            );
            dlg.dismiss();
            if (onStarted != null) onStarted.run();
        });

        new Thread(() -> {
            try {
                String ytId = YoutubeStreamExtractor.extractVideoId(initialUrl);
                if (ytId != null) {
                    probeYoutubeUi(act, ytId, initialUrl, reqHeaders,
                            targetUrl, chosenVariantLabel, probedSize, probedMime,
                            spinner, subTitle, badge, userEditedName, nameEdit,
                            refererEdit, cookieEdit, sizeRow, typeRow, serverRow, modeRow,
                            warnRow, warnIcon, warnText, hlsQualityWrap, hlsQualityChips, startBtn);
                    return;
                }
                boolean isHls = HlsPlaylist.isHlsUrl(initialUrl);
                boolean isDash = DashPlaylist.isDashUrl(initialUrl);
                if (isDash) {
                    probeDashUi(act, initialUrl, reqHeaders, probeControl,
                            targetUrl, chosenVariantLabel, spinner, subTitle, badge,
                            userEditedName, nameEdit, sizeRow, typeRow, serverRow, modeRow,
                            warnRow, warnIcon, warnText, hlsQualityWrap, hlsQualityChips, startBtn);
                } else if (!isHls) {
                    HttpCore.ProbeResult probe = HttpCore.probe(initialUrl, reqHeaders, probeControl);
                    if (probe.autoRefererUsed != null) {
                        reqHeaders.put("Referer", probe.autoRefererUsed);
                    }
                    if (probe.mimeType != null && (probe.mimeType.contains("mpegurl") || probe.mimeType.contains("vnd.apple"))) {
                        probeHlsUi(act, probe.finalUrl, reqHeaders, probeControl,
                                targetUrl, chosenVariantLabel, spinner, subTitle, badge,
                                userEditedName, nameEdit, sizeRow, typeRow, serverRow, modeRow,
                                warnRow, warnIcon, warnText, hlsQualityWrap, hlsQualityChips, startBtn);
                        return;
                    }
                    if (DashPlaylist.isDashMime(probe.mimeType) || DashPlaylist.isDashUrl(probe.finalUrl)) {
                        probeDashUi(act, probe.finalUrl, reqHeaders, probeControl,
                                targetUrl, chosenVariantLabel, spinner, subTitle, badge,
                                userEditedName, nameEdit, sizeRow, typeRow, serverRow, modeRow,
                                warnRow, warnIcon, warnText, hlsQualityWrap, hlsQualityChips, startBtn);
                        return;
                    }
                    String detected = probe.fileName != null ? probe.fileName : HttpCore.fileNameFromUrl(probe.finalUrl);
                    if (detected == null) detected = "download";
                    final String finalName = DownloadEngine.get(act).uniqueDisplayName(
                            HttpCore.ensureExtension(detected, probe.mimeType), null);
                    final long freeAvail = DownloadEngine.get(act).availableStorageBytes(
                            DownloadEngine.get(act).partDir("probe"));

                    probedFinalUrl[0] = probe.finalUrl;
                    probedSize[0] = probe.totalBytes;
                    probedMime[0] = probe.mimeType;
                    probedRange[0] = probe.supportsRange;
                    probedEtag[0] = probe.etag;
                    if (!probe.isHtmlPage && probe.finalUrl != null && !probe.finalUrl.isEmpty()) {
                        targetUrl[0] = probe.finalUrl;
                    }

                    act.runOnUiThread(() -> {
                        spinner.setVisibility(View.GONE);
                        subTitle.setText(probe.isHtmlPage ? "Halaman HTML" : "Siap");
                        if (probe.isHtmlPage) subTitle.setTextColor(Ui.warning(act));
                        badge.bind(act, finalName, probe.mimeType, false);
                        if (!userEditedName[0]) {
                            nameEdit.setText(finalName);
                            nameEdit.setSelection(finalName.length());
                        }
                        sizeRow.setText(probe.totalBytes > 0 ? Fmt.bytes(probe.totalBytes) : "Tidak diketahui");
                        typeRow.setText(probe.mimeType != null ? probe.mimeType : "-");
                        serverRow.setText(hostOf(probe.finalUrl));
                        modeRow.setText(probe.supportsRange
                                ? (chosenThreads[0] + " thread · Work-steal")
                                : "1 koneksi");

                        if (probe.isHtmlPage) {
                            warnText.setText("Respons HTML, bukan berkas langsung");
                            warnRow.setVisibility(View.VISIBLE);
                        } else if (probe.totalBytes > 0 && freeAvail < (probe.totalBytes + 32L * 1024L * 1024L)) {
                            warnText.setText("Ruang tidak cukup (sisa " + Fmt.bytes(freeAvail) + ")");
                            warnText.setTextColor(Ui.danger(act));
                            warnIcon.setImageDrawable(Icons.of(act, Icons.Kind.ALERT, 16, Ui.danger(act)));
                            warnRow.setVisibility(View.VISIBLE);
                        }

                        if (probe.totalBytes > 0) {
                            startBtn.setText("Unduh · " + Fmt.bytes(probe.totalBytes));
                        }
                    });
                } else {
                    probeHlsUi(act, initialUrl, reqHeaders, probeControl,
                            targetUrl, chosenVariantLabel, spinner, subTitle, badge,
                            userEditedName, nameEdit, sizeRow, typeRow, serverRow, modeRow,
                            warnRow, warnIcon, warnText, hlsQualityWrap, hlsQualityChips, startBtn);
                }
            } catch (Exception e) {
                if (probeControl.cancelled.get()) return;
                act.runOnUiThread(() -> {
                    spinner.setVisibility(View.GONE);
                    subTitle.setText("Info terbatas");
                    subTitle.setTextColor(Ui.warning(act));
                    sizeRow.setText("-");
                    typeRow.setText("-");
                    modeRow.setText("Dicek saat mulai");
                });
            }
        }, "dm-probe").start();
    }

    private static void probeHlsUi(
            final Activity act,
            final String hlsUrl,
            final Map<String, String> reqHeaders,
            final HttpCore.Control probeControl,
            final String[] targetUrl,
            final String[] chosenVariantLabel,
            final ProgressBar spinner,
            final TextView subTitle,
            final FileIcons.Badge badge,
            final boolean[] userEditedName,
            final EditText nameEdit,
            final TextView sizeRow,
            final TextView typeRow,
            final TextView serverRow,
            final TextView modeRow,
            final LinearLayout warnRow,
            final ImageView warnIcon,
            final TextView warnText,
            final LinearLayout hlsQualityWrap,
            final LinearLayout hlsQualityChips,
            final Button startBtn
    ) throws Exception {
        HttpCore.MemoryCookieJar jar = new HttpCore.MemoryCookieJar();
        String text = HttpCore.fetchText(hlsUrl, reqHeaders, probeControl, jar);
        final List<HlsPlaylist.Variant> variants = HlsPlaylist.isMasterPlaylist(text)
                ? HlsPlaylist.parseVariants(text, hlsUrl)
                : new ArrayList<>();
        final boolean hasSeparateAudio = HlsPlaylist.hasSeparateAudioTrack(text);

        String mediaUrl = hlsUrl;
        String mediaText = text;
        if (!variants.isEmpty()) {
            HlsPlaylist.Variant best = variants.get(0);
            mediaUrl = best.url;
            targetUrl[0] = best.url;
            chosenVariantLabel[0] = best.label();
            mediaText = HttpCore.fetchText(best.url, reqHeaders, probeControl, jar);
        }

        final HlsPlaylist.MediaPlaylist media = HlsPlaylist.parseMedia(mediaText, mediaUrl);
        String baseName = HttpCore.fileNameFromUrl(hlsUrl);
        if (baseName != null) {
            baseName = baseName.replaceAll("(?i)\\.m3u8?$", "");
        }
        if (baseName == null || baseName.isEmpty() || baseName.length() >= 80) {
            baseName = "video";
        }
        final String suggestedName = DownloadEngine.get(act).uniqueDisplayName(
                baseName + (media.isFmp4 ? ".mp4" : ".ts"), null);

        act.runOnUiThread(() -> {
            spinner.setVisibility(View.GONE);
            subTitle.setText(media.hasEncryption ? "HLS · AES-128" : "HLS");
            badge.bind(act, suggestedName, media.isFmp4 ? "video/mp4" : "video/mp2t", true);
            if (!userEditedName[0]) {
                nameEdit.setText(suggestedName);
                nameEdit.setSelection(suggestedName.length());
            }
            sizeRow.setText(media.segments.size() + " segmen"
                    + (media.totalDurationSec > 0 ? " · " + Fmt.duration(media.totalDurationSec) : ""));
            typeRow.setText(media.isFmp4 ? "fMP4" : "MPEG-TS");
            serverRow.setText(hostOf(hlsUrl));
            modeRow.setText(media.hasEncryption ? "Paralel · AES-128" : "Paralel");
            startBtn.setText("Unduh video");

            if (hasSeparateAudio) {
                warnText.setText("Track audio terpisah (hanya video utama)");
                warnRow.setVisibility(View.VISIBLE);
            }

            if (variants.size() > 1) {
                hlsQualityWrap.setVisibility(View.VISIBLE);
                hlsQualityChips.removeAllViews();
                final Button[] qBtns = new Button[variants.size()];
                for (int i = 0; i < variants.size(); i++) {
                    final int idx = i;
                    final HlsPlaylist.Variant v = variants.get(i);
                    Button qb = new Button(act);
                    qb.setText(v.label());
                    qb.setTextSize(Ui.sp(act, 12.0f));
                    qb.setAllCaps(false);
                    qb.setSingleLine(true);
                    qb.setIncludeFontPadding(false);
                    qb.setMinWidth(0);
                    qb.setMinimumWidth(0);
                    qb.setMinHeight(Ui.dp(act, 36));
                    qb.setMinimumHeight(Ui.dp(act, 36));
                    qb.setPadding(Ui.dp(act, 12), Ui.dp(act, 4), Ui.dp(act, 12), Ui.dp(act, 4));
                    qb.setOnClickListener(view -> {
                        targetUrl[0] = v.url;
                        chosenVariantLabel[0] = v.label();
                        for (int k = 0; k < qBtns.length; k++) {
                            boolean sel = (k == idx);
                            qBtns[k].setBackground(Ui.rounded(sel ? Ui.accent(act) : Ui.cardAlt(act), Ui.smallRadius(act), act));
                            qBtns[k].setTextColor(sel ? Ui.onAccent(act) : Ui.text(act));
                            qBtns[k].setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                        }
                    });
                    LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (i > 0) qlp.leftMargin = Ui.dp(act, 8);
                    hlsQualityChips.addView(qb, qlp);
                    qBtns[i] = qb;
                }
                qBtns[0].setBackground(Ui.rounded(Ui.accent(act), Ui.smallRadius(act), act));
                qBtns[0].setTextColor(Ui.onAccent(act));
                qBtns[0].setTypeface(Typeface.DEFAULT_BOLD);
            }
        });
    }

    private static void probeDashUi(
            final Activity act,
            final String mpdUrl,
            final Map<String, String> reqHeaders,
            final HttpCore.Control probeControl,
            final String[] targetUrl,
            final String[] chosenVariantLabel,
            final ProgressBar spinner,
            final TextView subTitle,
            final FileIcons.Badge badge,
            final boolean[] userEditedName,
            final EditText nameEdit,
            final TextView sizeRow,
            final TextView typeRow,
            final TextView serverRow,
            final TextView modeRow,
            final LinearLayout warnRow,
            final ImageView warnIcon,
            final TextView warnText,
            final LinearLayout hlsQualityWrap,
            final LinearLayout hlsQualityChips,
            final Button startBtn
    ) throws Exception {
        HttpCore.MemoryCookieJar jar = new HttpCore.MemoryCookieJar();
        String xml = HttpCore.fetchText(mpdUrl, reqHeaders, probeControl, jar);
        final DashPlaylist.ParsedMpd parsed = DashPlaylist.parse(xml, mpdUrl);
        if (parsed.videoReps.isEmpty()) {
            throw new java.io.IOException("Tidak ditemukan track video di manifest DASH");
        }
        final DashPlaylist.Representation best = parsed.videoReps.get(0);
        if (best.directBaseUrl != null && best.segments.isEmpty()) {
            targetUrl[0] = best.directBaseUrl;
            chosenVariantLabel[0] = best.label();
        } else {
            targetUrl[0] = mpdUrl;
            chosenVariantLabel[0] = "dash:" + best.id;
        }

        String baseName = HttpCore.fileNameFromUrl(mpdUrl);
        if (baseName != null) {
            baseName = baseName.replaceAll("(?i)\\.mpd$", "");
        }
        if (baseName == null || baseName.isEmpty() || baseName.equalsIgnoreCase("manifest") || baseName.length() >= 80) {
            baseName = "video_dash";
        }
        final String suggestedName = DownloadEngine.get(act).uniqueDisplayName(baseName + ".mp4", null);

        act.runOnUiThread(() -> {
            spinner.setVisibility(View.GONE);
            subTitle.setText("DASH Video");
            badge.bind(act, suggestedName, "video/mp4", true);
            if (!userEditedName[0]) {
                String existing = nameEdit.getText() != null ? nameEdit.getText().toString().trim() : "";
                if (existing.isEmpty() || existing.toLowerCase(java.util.Locale.US).endsWith(".mpd")) {
                    nameEdit.setText(suggestedName);
                    nameEdit.setSelection(suggestedName.length());
                }
            }
            sizeRow.setText(best.segments.isEmpty() ? "MP4 Langsung"
                    : (best.segments.size() + " segmen"
                    + (parsed.durationSec > 0 ? " · " + Fmt.duration(parsed.durationSec) : "")));
            typeRow.setText("DASH fMP4 (.mp4)");
            serverRow.setText(hostOf(mpdUrl));
            modeRow.setText("Paralel · Gabung otomatis");
            startBtn.setText("Unduh video");

            if (parsed.hasSeparateAudio) {
                warnText.setText("Audio terpisah di manifest DASH · Gunakan VZDM Player untuk streaming bersuara");
                warnRow.setVisibility(View.VISIBLE);
            }

            if (parsed.videoReps.size() > 1) {
                hlsQualityWrap.setVisibility(View.VISIBLE);
                hlsQualityChips.removeAllViews();
                final Button[] qBtns = new Button[parsed.videoReps.size()];
                for (int i = 0; i < parsed.videoReps.size(); i++) {
                    final int idx = i;
                    final DashPlaylist.Representation rep = parsed.videoReps.get(i);
                    Button qb = new Button(act);
                    qb.setText(rep.label());
                    qb.setTextSize(Ui.sp(act, 12.0f));
                    qb.setAllCaps(false);
                    qb.setSingleLine(true);
                    qb.setIncludeFontPadding(false);
                    qb.setMinWidth(0);
                    qb.setMinimumWidth(0);
                    qb.setMinHeight(Ui.dp(act, 36));
                    qb.setMinimumHeight(Ui.dp(act, 36));
                    qb.setPadding(Ui.dp(act, 12), Ui.dp(act, 4), Ui.dp(act, 12), Ui.dp(act, 4));
                    qb.setOnClickListener(view -> {
                        if (rep.directBaseUrl != null && rep.segments.isEmpty()) {
                            targetUrl[0] = rep.directBaseUrl;
                            chosenVariantLabel[0] = rep.label();
                        } else {
                            targetUrl[0] = mpdUrl;
                            chosenVariantLabel[0] = "dash:" + rep.id;
                        }
                        for (int k = 0; k < qBtns.length; k++) {
                            boolean sel = (k == idx);
                            qBtns[k].setBackground(Ui.rounded(sel ? Ui.accent(act) : Ui.cardAlt(act), Ui.smallRadius(act), act));
                            qBtns[k].setTextColor(sel ? Ui.onAccent(act) : Ui.text(act));
                            qBtns[k].setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                        }
                    });
                    LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (i > 0) qlp.leftMargin = Ui.dp(act, 8);
                    hlsQualityChips.addView(qb, qlp);
                    qBtns[i] = qb;
                }
                qBtns[0].setBackground(Ui.rounded(Ui.accent(act), Ui.smallRadius(act), act));
                qBtns[0].setTextColor(Ui.onAccent(act));
                qBtns[0].setTypeface(Typeface.DEFAULT_BOLD);
            }
        });
    }

    private static void probeYoutubeUi(
            final Activity act,
            final String videoId,
            final String watchUrl,
            final Map<String, String> reqHeaders,
            final String[] targetUrl,
            final String[] chosenVariantLabel,
            final long[] probedSize,
            final String[] probedMime,
            final ProgressBar spinner,
            final TextView subTitle,
            final FileIcons.Badge badge,
            final boolean[] userEditedName,
            final EditText nameEdit,
            final EditText refererEdit,
            final EditText cookieEdit,
            final TextView sizeRow,
            final TextView typeRow,
            final TextView serverRow,
            final TextView modeRow,
            final LinearLayout warnRow,
            final ImageView warnIcon,
            final TextView warnText,
            final LinearLayout hlsQualityWrap,
            final LinearLayout hlsQualityChips,
            final Button startBtn
    ) {
        final YoutubeStreamExtractor.ResolvedVideo resolved = YoutubeStreamExtractor.resolveBlocking(videoId, false);
        final List<YoutubeStreamExtractor.StreamOption> dlOpts = new ArrayList<>();
        if (resolved != null) {
            for (YoutubeStreamExtractor.StreamOption opt : resolved.streams) {
                if (opt.isMuxed || opt.isHls || opt.isAudioOnly) {
                    dlOpts.add(opt);
                }
            }
        }
        act.runOnUiThread(() -> {
            spinner.setVisibility(View.GONE);
            if (resolved == null || dlOpts.isEmpty()) {
                subTitle.setText("YouTube HD");
                subTitle.setTextColor(Ui.accent(act));
                warnText.setText("Video YouTube ini menggunakan stream HD video+audio terpisah · Tonton langsung di VZDM Player");
                warnRow.setVisibility(View.VISIBLE);
                startBtn.setText("Putar di VZDM Player");
                startBtn.setOnClickListener(v -> {
                    VzdmPlayerActivity.launch(act, watchUrl, resolved != null ? resolved.title : "YouTube", null);
                });
                return;
            }

            final String baseTitle = !resolved.title.isEmpty()
                    ? HttpCore.sanitize(resolved.title)
                    : ("youtube_" + videoId);
            final String cleanBase = (baseTitle != null && baseTitle.length() > 56)
                    ? baseTitle.substring(0, 56)
                    : (baseTitle != null ? baseTitle : ("youtube_" + videoId));

            final Runnable[] applyOpt = new Runnable[dlOpts.size()];
            final Button[] qBtns = new Button[dlOpts.size()];

            hlsQualityWrap.setVisibility(dlOpts.size() > 1 ? View.VISIBLE : View.GONE);
            hlsQualityChips.removeAllViews();

            for (int i = 0; i < dlOpts.size(); i++) {
                final int idx = i;
                final YoutubeStreamExtractor.StreamOption opt = dlOpts.get(i);
                applyOpt[i] = () -> {
                    targetUrl[0] = opt.videoUrl;
                    chosenVariantLabel[0] = opt.label;
                    probedSize[0] = opt.contentLength;
                    probedMime[0] = opt.mime;
                    reqHeaders.clear();
                    reqHeaders.put("User-Agent", opt.userAgent);
                    refererEdit.setText("");
                    cookieEdit.setText("");

                    String ext = opt.isAudioOnly ? ".m4a" : ".mp4";
                    if (!userEditedName[0]) {
                        nameEdit.setText(DownloadEngine.get(act).uniqueDisplayName(cleanBase + ext, null));
                    }
                    badge.bind(act, cleanBase + ext, opt.mime, opt.isHls);
                    subTitle.setText("YouTube · " + opt.label);
                    subTitle.setTextColor(Ui.accent(act));
                    sizeRow.setText(opt.contentLength > 0 ? Fmt.bytes(opt.contentLength)
                            : (resolved.durationSec > 0 ? Fmt.duration((long) (resolved.durationSec * 1000L)) : "Adaptif"));
                    typeRow.setText(opt.isAudioOnly ? "Audio M4A" : (opt.isHls ? "YouTube HLS" : "Video MP4"));
                    serverRow.setText("YouTube");
                    modeRow.setText(opt.isHls ? "Segmen HLS" : "Multi-thread Range");
                    startBtn.setText(opt.isAudioOnly ? "Unduh audio" : "Unduh video");
                };

                if (dlOpts.size() > 1) {
                    Button qb = new Button(act);
                    qb.setText(opt.label);
                    qb.setTextSize(Ui.sp(act, 12.0f));
                    qb.setAllCaps(false);
                    qb.setSingleLine(true);
                    qb.setIncludeFontPadding(false);
                    qb.setMinWidth(0);
                    qb.setMinimumWidth(0);
                    qb.setMinHeight(Ui.dp(act, 36));
                    qb.setMinimumHeight(Ui.dp(act, 36));
                    qb.setPadding(Ui.dp(act, 12), Ui.dp(act, 4), Ui.dp(act, 12), Ui.dp(act, 4));
                    qb.setOnClickListener(v -> {
                        applyOpt[idx].run();
                        for (int k = 0; k < qBtns.length; k++) {
                            boolean sel = (k == idx);
                            qBtns[k].setBackground(Ui.rounded(sel ? Ui.accent(act) : Ui.cardAlt(act), Ui.smallRadius(act), act));
                            qBtns[k].setTextColor(sel ? Ui.onAccent(act) : Ui.text(act));
                            qBtns[k].setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                        }
                    });
                    LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    if (i > 0) qlp.leftMargin = Ui.dp(act, 8);
                    hlsQualityChips.addView(qb, qlp);
                    qBtns[i] = qb;
                    boolean sel = (i == 0);
                    qb.setBackground(Ui.rounded(sel ? Ui.accent(act) : Ui.cardAlt(act), Ui.smallRadius(act), act));
                    qb.setTextColor(sel ? Ui.onAccent(act) : Ui.text(act));
                    qb.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                }
            }
            applyOpt[0].run();
        });
    }

    private static EditText smallInput(Activity act, String hint, String initial) {
        EditText et = new EditText(act);
        et.setHint(hint);
        if (initial != null) et.setText(initial);
        et.setTextColor(Ui.text(act));
        et.setHintTextColor(Ui.muted(act));
        et.setTextSize(Ui.sp(act, 13.0f));
        et.setSingleLine(true);
        et.setBackground(Ui.rounded(Ui.cardAlt(act), Ui.smallRadius(act), act));
        et.setPadding(Ui.dp(act, 12), Ui.dp(act, 10), Ui.dp(act, 12), Ui.dp(act, 10));
        return et;
    }

    private static LinearLayout.LayoutParams marginTop(Activity act, int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(act, dp);
        return lp;
    }
}
