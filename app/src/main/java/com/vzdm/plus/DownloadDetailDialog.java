package com.vzdm.plus;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Arrays;
import java.util.List;

public final class DownloadDetailDialog {
    private DownloadDetailDialog() {
    }

    public static void show(final Activity act, final DownloadItem item, final Runnable onMutated) {
        final DownloadEngine engine = DownloadEngine.get(act);
        LinearLayout sheet = AppDialog.sheet(act, null, null);

        LinearLayout hdr = new LinearLayout(act);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        FileIcons.Badge badge = new FileIcons.Badge(act, 46);
        badge.bind(act, item.fileName, item.mimeType, item.isHls);
        hdr.addView(badge.root, new LinearLayout.LayoutParams(Ui.dp(act, 46), Ui.dp(act, 46)));

        LinearLayout titleCol = new LinearLayout(act);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(Ui.dp(act, 12), 0, 0, 0);
        TextView titleTv = Ui.text(act, item.fileName != null ? item.fileName : "Detail", 16.5f, Ui.text(act), true);
        titleTv.setMaxLines(2);
        titleTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        titleCol.addView(titleTv);
        TextView subTv = Ui.text(act, statusText(item), 12.0f, Ui.muted(act), false);
        subTv.setSingleLine(true);
        subTv.setEllipsize(TextUtils.TruncateAt.END);
        subTv.setPadding(0, Ui.dp(act, 2), 0, 0);
        titleCol.addView(subTv);
        hdr.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        sheet.addView(hdr);

        LinearLayout infoBox = new LinearLayout(act);
        infoBox.setOrientation(LinearLayout.VERTICAL);
        infoBox.setBackground(Ui.rounded(Ui.cardAlt(act), Ui.smallRadius(act), act));
        infoBox.setPadding(Ui.dp(act, 14), Ui.dp(act, 10), Ui.dp(act, 14), Ui.dp(act, 10));
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.topMargin = Ui.dp(act, 12);

        String sizeStr = Fmt.bytes(item.downloadedBytes())
                + (item.totalBytes > 0 ? " / " + Fmt.bytes(item.totalBytes) : "");
        row(act, infoBox, "Ukuran", sizeStr);
        row(act, infoBox, "Tipe", item.mimeType != null ? item.mimeType : "-");
        row(act, infoBox, "Thread", item.threads
                + (item.status == DownloadItem.Status.DOWNLOADING
                ? " (" + item.activeWorkers + " aktif"
                + (item.allowedWorkers > 0 && item.allowedWorkers < item.threads
                ? ", limit " + item.allowedWorkers : "") + ")"
                : ""));
        if (item.stealCount > 0) {
            row(act, infoBox, "Work-steal", item.stealCount + "x");
        }
        if (item.peakSpeedBps > 0 || item.avgSpeedBps > 0) {
            row(act, infoBox, "Kecepatan", Fmt.speed(item.avgSpeedBps) + " · maks " + Fmt.speed(item.peakSpeedBps));
        }
        String modeStr = item.isHls
                ? ("HLS " + (item.hlsFmp4 ? "fMP4" : "TS") + (item.hlsEncrypted ? " · AES-128" : ""))
                : (item.useSingleFile ? "Single-File" : "Stream");
        row(act, infoBox, "Mode", modeStr);
        if (item.etag != null && !item.etag.isEmpty()) {
            row(act, infoBox, "ETag", item.etag);
        }
        if (item.savedRelativePath != null && !item.savedRelativePath.isEmpty()) {
            row(act, infoBox, "Lokasi", item.savedRelativePath);
        }
        if (item.createdAt > 0L) {
            row(act, infoBox, "Dimulai", Fmt.dateTimeFull(item.createdAt));
        }
        if (item.completedAt > 0L) {
            row(act, infoBox, "Selesai", Fmt.dateTimeFull(item.completedAt));
        }
        String shaStr;
        if (item.computedSha256 != null) {
            shaStr = item.computedSha256.substring(0, Math.min(18, item.computedSha256.length())) + "..."
                    + (Boolean.TRUE.equals(item.checksumMatched) ? " (cocok)"
                    : Boolean.FALSE.equals(item.checksumMatched) ? " (beda)" : "");
        } else {
            shaStr = "-";
        }
        final TextView shaVal = row(act, infoBox, "SHA-256", shaStr);
        sheet.addView(infoBox, boxLp);

        TextView urlText = Ui.text(act, item.url != null ? item.url : "-", 11.5f, Ui.muted(act), false);
        urlText.setBackground(Ui.rounded(Ui.cardAlt(act), Ui.smallRadius(act), act));
        urlText.setPadding(Ui.dp(act, 12), Ui.dp(act, 8), Ui.dp(act, 12), Ui.dp(act, 8));
        urlText.setMaxLines(2);
        urlText.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ulp.topMargin = Ui.dp(act, 10);
        sheet.addView(urlText, ulp);

        List<String> logs = item.copyLogs();
        if (!logs.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            int start = Math.max(0, logs.size() - 5);
            for (int i = start; i < logs.size(); i++) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(logs.get(i));
            }
            TextView logView = Ui.text(act, sb.toString(), 11.0f, Ui.muted(act), false);
            logView.setBackground(Ui.rounded(Ui.cardAlt(act), Ui.smallRadius(act), act));
            logView.setPadding(Ui.dp(act, 12), Ui.dp(act, 8), Ui.dp(act, 12), Ui.dp(act, 8));
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = Ui.dp(act, 8);
            sheet.addView(logView, llp);
        }

        final Dialog[] dlgRef = new Dialog[1];
        LinearLayout actions = new LinearLayout(act);
        actions.setOrientation(LinearLayout.VERTICAL);
        actions.setPadding(0, Ui.dp(act, 12), 0, 0);

        if (item.status != DownloadItem.Status.COMPLETED) {
            LinearLayout refreshBtn = Ui.iconTextButton(act, Icons.Kind.LINK, "Perbarui link", true);
            refreshBtn.setOnClickListener(v -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                showRefreshUrlDialog(act, item, onMutated);
            });
            actions.addView(refreshBtn, fullLp(act, 8));

            LinearLayout row2 = new LinearLayout(act);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout threadsBtn = Ui.iconTextButton(act, Icons.Kind.SLIDERS, "Thread (" + item.threads + ")", false);
            threadsBtn.setOnClickListener(v -> {
                List<String> opts = Arrays.asList("1", "2", "4", "8", "16", "32");
                AppDialog.list(act, "Jumlah thread", null, opts, idx -> {
                    engine.updateThreads(item.id, Integer.parseInt(opts.get(idx)));
                    if (dlgRef[0] != null) dlgRef[0].dismiss();
                    if (onMutated != null) onMutated.run();
                });
            });
            LinearLayout prioBtn = Ui.iconTextButton(act, Icons.Kind.SORT_UP, "Prioritaskan", false);
            prioBtn.setOnClickListener(v -> {
                engine.prioritize(item.id);
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                if (onMutated != null) onMutated.run();
            });
            row2.addView(threadsBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            LinearLayout.LayoutParams p2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
            p2.leftMargin = Ui.dp(act, 8);
            row2.addView(prioBtn, p2);
            actions.addView(row2, fullLp(act, 8));
        } else {
            LinearLayout shaBtn = Ui.iconTextButton(act, Icons.Kind.SHIELD,
                    item.computedSha256 != null ? "Salin SHA-256" : "Hitung SHA-256", false);
            shaBtn.setOnClickListener(v -> {
                if (item.computedSha256 != null) {
                    copyText(act, "sha256", item.computedSha256, "SHA-256 disalin");
                    return;
                }
                shaBtn.setEnabled(false);
                new Thread(() -> {
                    try {
                        String hash = engine.computeSha256ForCompleted(item);
                        act.runOnUiThread(() -> {
                            shaVal.setText(hash.substring(0, 18) + "...");
                            shaBtn.setEnabled(true);
                            Toast.makeText(act, "SHA-256 selesai", Toast.LENGTH_SHORT).show();
                        });
                    } catch (Exception e) {
                        act.runOnUiThread(() -> {
                            shaBtn.setEnabled(true);
                            Toast.makeText(act, "Gagal menghitung", Toast.LENGTH_SHORT).show();
                        });
                    }
                }, "dm-sha").start();
            });
            actions.addView(shaBtn, fullLp(act, 8));
        }

        LinearLayout bottomRow = new LinearLayout(act);
        bottomRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout copyBtn = Ui.iconTextButton(act, Icons.Kind.COPY, "Salin URL", false);
        copyBtn.setOnClickListener(v -> copyText(act, "url", item.url, "URL disalin"));
        LinearLayout closeBtn = Ui.iconTextButton(act, Icons.Kind.CLOSE, "Tutup", false);
        closeBtn.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
        });
        bottomRow.addView(copyBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f);
        clp.leftMargin = Ui.dp(act, 8);
        bottomRow.addView(closeBtn, clp);
        actions.addView(bottomRow, fullLp(act, 0));

        sheet.addView(actions);
        dlgRef[0] = AppDialog.show(act, sheet, true);
    }

    private static String statusText(DownloadItem item) {
        if (item.statusDetail != null && !item.statusDetail.isEmpty()) {
            return item.status.name() + " · " + item.statusDetail;
        }
        return item.status.name();
    }

    private static void showRefreshUrlDialog(final Activity act, final DownloadItem item, final Runnable onMutated) {
        LinearLayout sheet = AppDialog.sheet(
                act,
                "Perbarui link",
                "Progres " + Fmt.bytes(item.downloadedBytes()) + " tetap dipertahankan"
        );

        final EditText input = new EditText(act);
        input.setHint("https://...");
        input.setTextColor(Ui.text(act));
        input.setHintTextColor(Ui.muted(act));
        input.setMinLines(2);
        input.setBackground(Ui.rounded(Ui.cardAlt(act), Ui.smallRadius(act), act));
        input.setPadding(Ui.dp(act, 14), Ui.dp(act, 12), Ui.dp(act, 14), Ui.dp(act, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(act, 12);
        sheet.addView(input, lp);

        LinearLayout pasteBtn = Ui.iconTextButton(act, Icons.Kind.CLIPBOARD, "Tempel clipboard", false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(act, 8);
        pasteBtn.setOnClickListener(v -> {
            String clip = readClipboardUrl(act);
            if (clip == null) {
                Toast.makeText(act, "Clipboard kosong", Toast.LENGTH_SHORT).show();
            } else {
                input.setText(clip);
                input.setSelection(clip.length());
            }
        });
        sheet.addView(pasteBtn, plp);

        Button cancel = AppDialog.secondaryButton(act, "Batal");
        Button save = AppDialog.primaryButton(act, "Lanjutkan");
        sheet.addView(AppDialog.buttonRow(act, cancel, save));

        final Dialog dlg = AppDialog.show(act, sheet, true);
        cancel.setOnClickListener(v -> dlg.dismiss());
        save.setOnClickListener(v -> {
            List<String> urls = HttpCore.extractAllUrls(input.getText().toString());
            if (urls.isEmpty()) {
                Toast.makeText(act, "URL tidak valid", Toast.LENGTH_SHORT).show();
                return;
            }
            DownloadEngine.get(act).updateUrl(item.id, urls.get(0));
            dlg.dismiss();
            if (onMutated != null) onMutated.run();
        });
    }

    private static String readClipboardUrl(Context ctx) {
        try {
            ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip() == null
                    || cm.getPrimaryClip().getItemCount() <= 0) {
                return null;
            }
            CharSequence txt = cm.getPrimaryClip().getItemAt(0).coerceToText(ctx);
            if (txt == null) return null;
            List<String> urls = HttpCore.extractAllUrls(txt.toString());
            return urls.isEmpty() ? null : urls.get(0);
        } catch (Exception e) {
            return null;
        }
    }

    private static void copyText(Context ctx, String label, String text, String toastMsg) {
        if (text == null) return;
        ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText(label, text));
            Toast.makeText(ctx, toastMsg, Toast.LENGTH_SHORT).show();
        }
    }

    private static TextView row(Activity act, LinearLayout parent, String label, String value) {
        LinearLayout r = new LinearLayout(act);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, Ui.dp(act, 3), 0, Ui.dp(act, 3));
        r.addView(Ui.text(act, label, 12.5f, Ui.muted(act), false),
                new LinearLayout.LayoutParams(Ui.dp(act, 88), ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView val = Ui.text(act, value, 12.5f, Ui.text(act), true);
        val.setMaxLines(2);
        val.setEllipsize(TextUtils.TruncateAt.END);
        r.addView(val, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        parent.addView(r);
        return val;
    }

    private static LinearLayout.LayoutParams fullLp(Activity act, int bottomDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(act, bottomDp);
        return lp;
    }
}
