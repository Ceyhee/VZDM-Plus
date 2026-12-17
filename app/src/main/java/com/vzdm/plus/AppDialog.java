package com.vzdm.plus;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.List;

public final class AppDialog {
    public interface OnPick {
        void onPick(int index);
    }

    public interface OnDeleteConfirm {
        void onDelete(boolean deleteStorageFile);
    }

    public interface OnMaskConfirm {
        void onConfirm(int mask);
    }

    private AppDialog() {
    }

    public static LinearLayout buttonRow(Context ctx, View secondary, View primary) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Ui.dp(ctx, 16), 0, 0);
        if (secondary != null) {
            row.addView(secondary, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        }
        if (primary != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.35f);
            if (secondary != null) {
                lp.leftMargin = Ui.dp(ctx, 10);
            }
            row.addView(primary, lp);
        }
        return row;
    }

    public static void confirm(Context ctx, String title, String message,
                               String cancelLabel, String okLabel, final Runnable onConfirm) {
        LinearLayout sheet = sheet(ctx, title, message);
        Button cancel = secondaryButton(ctx, cancelLabel);
        Button ok = primaryButton(ctx, okLabel);
        sheet.addView(buttonRow(ctx, cancel, ok));
        final Dialog dlg = show(ctx, sheet, false);
        cancel.setOnClickListener(v -> dlg.dismiss());
        ok.setOnClickListener(v -> {
            dlg.dismiss();
            if (onConfirm != null) {
                onConfirm.run();
            }
        });
    }

    /**
     * Tactile, high-craft Delete Confirmation Bottom Sheet harmonizing with VZDM's card UI.
     * Shows file-format icon preview, contextual metadata, interactive storage-delete toggle
     * for completed files, and clear destructive confirmation button with haptic feedback.
     */
    public static void deleteDownload(
            Context ctx,
            DownloadItem item,
            String statusMeta,
            final OnDeleteConfirm onDelete
    ) {
        final boolean isCompleted = item.status == DownloadItem.Status.COMPLETED;
        final boolean[] deleteFileChecked = {false};
        int dangerColor = Ui.danger(ctx);
        int smallR = Ui.smallRadius(ctx);

        LinearLayout sheet = sheet(ctx, null, null);

        // 1. Header with soft-danger trash badge + title
        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout dangerIconBox = new LinearLayout(ctx);
        dangerIconBox.setGravity(Gravity.CENTER);
        dangerIconBox.setBackground(Ui.outlined(
                Ui.withAlpha(dangerColor, Ui.isLight(ctx) ? 24 : 30),
                Ui.withAlpha(dangerColor, Ui.isLight(ctx) ? 55 : 64),
                1,
                smallR,
                ctx));
        dangerIconBox.addView(Icons.view(ctx, Icons.Kind.DELETE, 20, dangerColor),
                new LinearLayout.LayoutParams(Ui.dp(ctx, 20), Ui.dp(ctx, 20)));
        hdr.addView(dangerIconBox, new LinearLayout.LayoutParams(Ui.dp(ctx, 42), Ui.dp(ctx, 42)));

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(Ui.dp(ctx, 12), 0, 0, 0);
        titleCol.addView(Ui.text(ctx, "Hapus unduhan?", 17.5f, Ui.text(ctx), true));
        TextView sub = Ui.text(ctx,
                isCompleted ? "Pilih cakupan penghapusan" : "Data sementara akan dibersihkan",
                12.0f, Ui.muted(ctx), false);
        sub.setPadding(0, Ui.dp(ctx, 2), 0, 0);
        titleCol.addView(sub);
        hdr.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        sheet.addView(hdr);

        // 2. File Identity Preview Card with format icon
        LinearLayout preview = new LinearLayout(ctx);
        preview.setOrientation(LinearLayout.HORIZONTAL);
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setBackground(Ui.outlined(Ui.cardAlt(ctx), Ui.border(ctx), 1, smallR, ctx));
        preview.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 10), Ui.dp(ctx, 12), Ui.dp(ctx, 10));

        FileIcons.Badge badge = new FileIcons.Badge(ctx, 42);
        badge.bind(ctx, item.fileName, item.mimeType, item.isHls);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(ctx, 42), Ui.dp(ctx, 42));
        blp.rightMargin = Ui.dp(ctx, 12);
        preview.addView(badge.root, blp);

        LinearLayout fileMeta = new LinearLayout(ctx);
        fileMeta.setOrientation(LinearLayout.VERTICAL);
        TextView nameTv = Ui.text(ctx, item.fileName != null ? item.fileName : "Unduhan", 13.5f, Ui.text(ctx), true);
        nameTv.setMaxLines(2);
        nameTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        fileMeta.addView(nameTv);

        TextView metaTv = Ui.text(ctx, statusMeta, 11.5f, Ui.muted(ctx), false);
        metaTv.setSingleLine(true);
        metaTv.setEllipsize(TextUtils.TruncateAt.END);
        metaTv.setPadding(0, Ui.dp(ctx, 2), 0, 0);
        fileMeta.addView(metaTv);
        preview.addView(fileMeta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(ctx, 14);
        sheet.addView(preview, plp);

        // 3. Action Buttons (declared here so toggle updates destructive button label dynamically)
        Button cancelBtn = secondaryButton(ctx, "Batal");

        LinearLayout deleteBtn = new LinearLayout(ctx);
        deleteBtn.setOrientation(LinearLayout.HORIZONTAL);
        deleteBtn.setGravity(Gravity.CENTER);
        deleteBtn.setBackground(Ui.ripple(ctx, Ui.rounded(dangerColor, smallR, ctx)));
        deleteBtn.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 11), Ui.dp(ctx, 16), Ui.dp(ctx, 11));
        deleteBtn.setMinimumHeight(Ui.dp(ctx, 44));

        ImageView delBtnIcon = Icons.view(ctx, Icons.Kind.DELETE, 16, Color.WHITE);
        deleteBtn.addView(delBtnIcon, new LinearLayout.LayoutParams(Ui.dp(ctx, 16), Ui.dp(ctx, 16)));
        final TextView delBtnLabel = Ui.text(ctx, isCompleted ? "Hapus daftar" : "Hapus", 14.0f, Color.WHITE, true);
        delBtnLabel.setSingleLine(true);
        delBtnLabel.setIncludeFontPadding(false);
        delBtnLabel.setPadding(Ui.dp(ctx, 7), 0, 0, 0);
        deleteBtn.addView(delBtnLabel, Ui.wrapParams());

        // 4. Optional Tactile Storage-Delete Toggle for Completed Items
        if (isCompleted) {
            final LinearLayout toggleCard = new LinearLayout(ctx);
            toggleCard.setOrientation(LinearLayout.HORIZONTAL);
            toggleCard.setGravity(Gravity.CENTER_VERTICAL);
            toggleCard.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 12), Ui.dp(ctx, 12), Ui.dp(ctx, 12));

            final LinearLayout checkBox = new LinearLayout(ctx);
            checkBox.setGravity(Gravity.CENTER);
            final ImageView checkMark = Icons.view(ctx, Icons.Kind.CHECK, 13, Color.WHITE);
            checkBox.addView(checkMark, new LinearLayout.LayoutParams(Ui.dp(ctx, 13), Ui.dp(ctx, 13)));
            toggleCard.addView(checkBox, new LinearLayout.LayoutParams(Ui.dp(ctx, 22), Ui.dp(ctx, 22)));

            TextView togLabel = Ui.text(ctx, "Hapus berkas dari penyimpanan", 13.0f, Ui.text(ctx), false);
            togLabel.setPadding(Ui.dp(ctx, 10), 0, Ui.dp(ctx, 8), 0);
            toggleCard.addView(togLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            if (item.totalBytes > 0) {
                TextView szPill = Ui.text(ctx, Fmt.bytes(item.totalBytes), 11.0f, dangerColor, true);
                szPill.setSingleLine(true);
                szPill.setIncludeFontPadding(false);
                szPill.setBackground(Ui.rounded(Ui.withAlpha(dangerColor, 26), 8, ctx));
                szPill.setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 4), Ui.dp(ctx, 8), Ui.dp(ctx, 4));
                toggleCard.addView(szPill, Ui.wrapParams());
            }

            Runnable paintToggle = () -> {
                boolean checked = deleteFileChecked[0];
                toggleCard.setBackground(Ui.ripple(ctx, checked
                        ? Ui.outlined(Ui.withAlpha(dangerColor, 22), Ui.withAlpha(dangerColor, 95), 1, smallR, ctx)
                        : Ui.outlined(Ui.cardAlt(ctx), Ui.border(ctx), 1, smallR, ctx)));
                checkBox.setBackground(checked
                        ? Ui.rounded(dangerColor, 6, ctx)
                        : Ui.outlined(Color.TRANSPARENT, Ui.muted(ctx), 1, 6, ctx));
                checkMark.setVisibility(checked ? View.VISIBLE : View.INVISIBLE);
                delBtnLabel.setText(checked ? "Hapus berkas" : "Hapus daftar");
            };
            paintToggle.run();

            toggleCard.setOnClickListener(v -> {
                deleteFileChecked[0] = !deleteFileChecked[0];
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                paintToggle.run();
            });

            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(ctx, 10);
            sheet.addView(toggleCard, tlp);
        }

        sheet.addView(buttonRow(ctx, cancelBtn, deleteBtn));
        final Dialog dlg = show(ctx, sheet, true);
        cancelBtn.setOnClickListener(v -> dlg.dismiss());
        deleteBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            dlg.dismiss();
            if (onDelete != null) {
                onDelete.onDelete(isCompleted && deleteFileChecked[0]);
            }
        });
    }

    /**
     * Tactile Batch Delete Bottom Sheet harmonizing with deleteDownload().
     * Shows format icon strip for selected files, completed/active breakdown,
     * optional storage-file deletion toggle, and destructive haptic confirmation.
     */
    public static void deleteBatchDownloads(
            Context ctx,
            List<DownloadItem> selected,
            final OnDeleteConfirm onDelete
    ) {
        if (selected == null || selected.isEmpty()) return;
        int count = selected.size();
        int completedCount = 0;
        long completedBytes = 0L;
        long totalBytes = 0L;
        for (DownloadItem it : selected) {
            if (it.status == DownloadItem.Status.COMPLETED) {
                completedCount++;
                if (it.totalBytes > 0) completedBytes += it.totalBytes;
            }
            if (it.totalBytes > 0) totalBytes += it.totalBytes;
            else totalBytes += it.downloadedBytes();
        }
        final boolean hasCompleted = completedCount > 0;
        final boolean[] deleteFilesChecked = {false};
        int dangerColor = Ui.danger(ctx);
        int smallR = Ui.smallRadius(ctx);

        LinearLayout sheet = sheet(ctx, null, null);

        // 1. Header with soft-danger icon + count
        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout dangerIconBox = new LinearLayout(ctx);
        dangerIconBox.setGravity(Gravity.CENTER);
        dangerIconBox.setBackground(Ui.outlined(
                Ui.withAlpha(dangerColor, Ui.isLight(ctx) ? 24 : 30),
                Ui.withAlpha(dangerColor, Ui.isLight(ctx) ? 55 : 64),
                1,
                smallR,
                ctx));
        dangerIconBox.addView(Icons.view(ctx, Icons.Kind.DELETE, 20, dangerColor),
                new LinearLayout.LayoutParams(Ui.dp(ctx, 20), Ui.dp(ctx, 20)));
        hdr.addView(dangerIconBox, new LinearLayout.LayoutParams(Ui.dp(ctx, 42), Ui.dp(ctx, 42)));

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(Ui.dp(ctx, 12), 0, 0, 0);
        titleCol.addView(Ui.text(ctx, "Hapus " + count + " unduhan?", 17.5f, Ui.text(ctx), true));

        StringBuilder subSb = new StringBuilder();
        if (completedCount > 0) subSb.append(completedCount).append(" selesai");
        int otherCount = count - completedCount;
        if (otherCount > 0) {
            if (subSb.length() > 0) subSb.append(" · ");
            subSb.append(otherCount).append(" aktif/jeda");
        }
        if (totalBytes > 0) {
            subSb.append(" · ").append(Fmt.bytes(totalBytes));
        }
        TextView sub = Ui.text(ctx, subSb.toString(), 12.0f, Ui.muted(ctx), false);
        sub.setPadding(0, Ui.dp(ctx, 2), 0, 0);
        titleCol.addView(sub);
        hdr.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
        sheet.addView(hdr);

        // 2. Compact Format Icon Strip Preview (up to 5 file icons + overflow pill)
        LinearLayout preview = new LinearLayout(ctx);
        preview.setOrientation(LinearLayout.HORIZONTAL);
        preview.setGravity(Gravity.CENTER_VERTICAL);
        preview.setBackground(Ui.outlined(Ui.cardAlt(ctx), Ui.border(ctx), 1, smallR, ctx));
        preview.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 10), Ui.dp(ctx, 10), Ui.dp(ctx, 10));

        int maxShow = Math.min(5, count);
        for (int i = 0; i < maxShow; i++) {
            DownloadItem it = selected.get(i);
            FileIcons.Badge badge = new FileIcons.Badge(ctx, 40);
            badge.bind(ctx, it.fileName, it.mimeType, it.isHls);
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(Ui.dp(ctx, 40), Ui.dp(ctx, 40));
            if (i > 0) blp.leftMargin = Ui.dp(ctx, 8);
            preview.addView(badge.root, blp);
        }
        if (count > maxShow) {
            TextView more = Ui.text(ctx, "+" + (count - maxShow), 12.0f, Ui.muted(ctx), true);
            more.setGravity(Gravity.CENTER);
            more.setIncludeFontPadding(false);
            more.setBackground(Ui.outlined(Ui.card(ctx), Ui.border(ctx), 1, smallR, ctx));
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(Ui.dp(ctx, 40), Ui.dp(ctx, 40));
            mlp.leftMargin = Ui.dp(ctx, 8);
            preview.addView(more, mlp);
        }
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = Ui.dp(ctx, 14);
        sheet.addView(preview, plp);

        // 3. Action buttons
        Button cancelBtn = secondaryButton(ctx, "Batal");
        LinearLayout deleteBtn = new LinearLayout(ctx);
        deleteBtn.setOrientation(LinearLayout.HORIZONTAL);
        deleteBtn.setGravity(Gravity.CENTER);
        deleteBtn.setBackground(Ui.ripple(ctx, Ui.rounded(dangerColor, smallR, ctx)));
        deleteBtn.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 11), Ui.dp(ctx, 16), Ui.dp(ctx, 11));
        deleteBtn.setMinimumHeight(Ui.dp(ctx, 44));

        deleteBtn.addView(Icons.view(ctx, Icons.Kind.DELETE, 16, Color.WHITE),
                new LinearLayout.LayoutParams(Ui.dp(ctx, 16), Ui.dp(ctx, 16)));
        final TextView delBtnLabel = Ui.text(ctx, "Hapus (" + count + ")", 14.0f, Color.WHITE, true);
        delBtnLabel.setSingleLine(true);
        delBtnLabel.setIncludeFontPadding(false);
        delBtnLabel.setPadding(Ui.dp(ctx, 7), 0, 0, 0);
        deleteBtn.addView(delBtnLabel, Ui.wrapParams());

        // 4. Optional Storage-Delete Toggle if any selected item is completed
        if (hasCompleted) {
            final LinearLayout toggleCard = new LinearLayout(ctx);
            toggleCard.setOrientation(LinearLayout.HORIZONTAL);
            toggleCard.setGravity(Gravity.CENTER_VERTICAL);
            toggleCard.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 12), Ui.dp(ctx, 12), Ui.dp(ctx, 12));

            final LinearLayout checkBox = new LinearLayout(ctx);
            checkBox.setGravity(Gravity.CENTER);
            final ImageView checkMark = Icons.view(ctx, Icons.Kind.CHECK, 13, Color.WHITE);
            checkBox.addView(checkMark, new LinearLayout.LayoutParams(Ui.dp(ctx, 13), Ui.dp(ctx, 13)));
            toggleCard.addView(checkBox, new LinearLayout.LayoutParams(Ui.dp(ctx, 22), Ui.dp(ctx, 22)));

            TextView togLabel = Ui.text(ctx, "Hapus " + completedCount + " berkas dari penyimpanan", 13.0f, Ui.text(ctx), false);
            togLabel.setPadding(Ui.dp(ctx, 10), 0, Ui.dp(ctx, 8), 0);
            toggleCard.addView(togLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            if (completedBytes > 0) {
                TextView szPill = Ui.text(ctx, Fmt.bytes(completedBytes), 11.0f, dangerColor, true);
                szPill.setSingleLine(true);
                szPill.setIncludeFontPadding(false);
                szPill.setBackground(Ui.rounded(Ui.withAlpha(dangerColor, 26), 8, ctx));
                szPill.setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 4), Ui.dp(ctx, 8), Ui.dp(ctx, 4));
                toggleCard.addView(szPill, Ui.wrapParams());
            }

            Runnable paintToggle = () -> {
                boolean checked = deleteFilesChecked[0];
                toggleCard.setBackground(Ui.ripple(ctx, checked
                        ? Ui.outlined(Ui.withAlpha(dangerColor, 22), Ui.withAlpha(dangerColor, 95), 1, smallR, ctx)
                        : Ui.outlined(Ui.cardAlt(ctx), Ui.border(ctx), 1, smallR, ctx)));
                checkBox.setBackground(checked
                        ? Ui.rounded(dangerColor, 6, ctx)
                        : Ui.outlined(Color.TRANSPARENT, Ui.muted(ctx), 1, 6, ctx));
                checkMark.setVisibility(checked ? View.VISIBLE : View.INVISIBLE);
                delBtnLabel.setText(checked ? "Hapus berkas (" + count + ")" : "Hapus (" + count + ")");
            };
            paintToggle.run();

            toggleCard.setOnClickListener(v -> {
                deleteFilesChecked[0] = !deleteFilesChecked[0];
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                paintToggle.run();
            });

            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = Ui.dp(ctx, 10);
            sheet.addView(toggleCard, tlp);
        }

        sheet.addView(buttonRow(ctx, cancelBtn, deleteBtn));
        final Dialog dlg = show(ctx, sheet, true);
        cancelBtn.setOnClickListener(v -> dlg.dismiss());
        deleteBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            dlg.dismiss();
            if (onDelete != null) {
                onDelete.onDelete(hasCompleted && deleteFilesChecked[0]);
            }
        });
    }

    public static void browserDataPicker(
            Context ctx,
            String title,
            String subtitle,
            String confirmVerb,
            int initialMask,
            boolean destructive,
            final OnMaskConfirm onConfirm
    ) {
        final int[] flags = {
                Settings.CLEAR_TABS,
                Settings.CLEAR_HISTORY,
                Settings.CLEAR_COOKIES,
                Settings.CLEAR_CACHE,
                Settings.CLEAR_SITE_DATA,
                Settings.CLEAR_PERMISSIONS,
                Settings.CLEAR_BLOCKED_LOG
        };
        final String[] titles = {
                "Tab terbuka",
                "Riwayat penjelajahan",
                "Cookie & sesi login",
                "Cache jaringan & gambar",
                "Data situs & penyimpanan",
                "Izin situs",
                "Log munculan diblokir"
        };
        final String[] subs = {
                "Tutup semua tab aktif",
                "Daftar situs yang pernah dikunjungi",
                "Keluarkan akun dari situs web",
                "Berkas sementara halaman & gambar",
                "LocalStorage, IndexedDB, Service Worker",
                "Izin putar otomatis & penyimpanan situs",
                "Catatan popup yang diblokir sesi ini"
        };
        final int[] maskRef = {initialMask};
        final int activeColor = destructive ? Ui.danger(ctx) : Ui.accent(ctx);
        final int onActive = destructive ? Color.WHITE : Ui.onAccent(ctx);
        final int smallR = Ui.smallRadius(ctx);
        final int allMask = Settings.CLEAR_TABS | Settings.CLEAR_HISTORY | Settings.CLEAR_COOKIES
                | Settings.CLEAR_CACHE | Settings.CLEAR_SITE_DATA | Settings.CLEAR_PERMISSIONS
                | Settings.CLEAR_BLOCKED_LOG;

        LinearLayout sheet = sheet(ctx, null, null);

        // Header row with title + Select All / Deselect All pill
        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(Ui.text(ctx, title, 17.5f, Ui.text(ctx), true));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = Ui.text(ctx, subtitle, 12.0f, Ui.muted(ctx), false);
            sub.setPadding(0, Ui.dp(ctx, 2), 0, 0);
            titleCol.addView(sub);
        }
        hdr.addView(titleCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

        final TextView toggleAllBtn = Ui.text(ctx, "Semua", 11.5f, Ui.accent(ctx), true);
        toggleAllBtn.setSingleLine(true);
        toggleAllBtn.setIncludeFontPadding(false);
        toggleAllBtn.setBackground(Ui.ripple(ctx, Ui.rounded(Ui.accentSoft(ctx), 8, ctx)));
        toggleAllBtn.setPadding(Ui.dp(ctx, 10), Ui.dp(ctx, 6), Ui.dp(ctx, 10), Ui.dp(ctx, 6));
        hdr.addView(toggleAllBtn, Ui.wrapParams());
        sheet.addView(hdr);

        // Checkable rows
        LinearLayout listBox = new LinearLayout(ctx);
        listBox.setOrientation(LinearLayout.VERTICAL);
        listBox.setPadding(0, Ui.dp(ctx, 12), 0, 0);

        final LinearLayout[] rowCards = new LinearLayout[flags.length];
        final LinearLayout[] checkBoxes = new LinearLayout[flags.length];
        final ImageView[] checkIcons = new ImageView[flags.length];

        Button cancelBtn = secondaryButton(ctx, "Batal");
        final LinearLayout actionBtn = new LinearLayout(ctx);
        actionBtn.setOrientation(LinearLayout.HORIZONTAL);
        actionBtn.setGravity(Gravity.CENTER);
        actionBtn.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 11), Ui.dp(ctx, 16), Ui.dp(ctx, 11));
        actionBtn.setMinimumHeight(Ui.dp(ctx, 44));
        if (destructive) {
            actionBtn.addView(Icons.view(ctx, Icons.Kind.DELETE, 16, onActive),
                    new LinearLayout.LayoutParams(Ui.dp(ctx, 16), Ui.dp(ctx, 16)));
        }
        final TextView actionLabel = Ui.text(ctx, confirmVerb, 14.0f, onActive, true);
        actionLabel.setSingleLine(true);
        actionLabel.setIncludeFontPadding(false);
        if (destructive) actionLabel.setPadding(Ui.dp(ctx, 7), 0, 0, 0);
        actionBtn.addView(actionLabel, Ui.wrapParams());

        final Runnable paintAll = () -> {
            int m = maskRef[0];
            int count = Settings.countClearFlags(m);
            toggleAllBtn.setText(m == allMask ? "Batal semua" : "Pilih semua");
            for (int i = 0; i < flags.length; i++) {
                boolean checked = (m & flags[i]) != 0;
                rowCards[i].setBackground(Ui.ripple(ctx, checked
                        ? Ui.outlined(Ui.withAlpha(activeColor, 20), Ui.withAlpha(activeColor, 90), 1, smallR, ctx)
                        : Ui.outlined(Ui.cardAlt(ctx), Ui.border(ctx), 1, smallR, ctx)));
                checkBoxes[i].setBackground(checked
                        ? Ui.rounded(activeColor, 6, ctx)
                        : Ui.outlined(Color.TRANSPARENT, Ui.muted(ctx), 1, 6, ctx));
                checkIcons[i].setVisibility(checked ? View.VISIBLE : View.INVISIBLE);
            }
            boolean enabled = !destructive || count > 0;
            actionBtn.setEnabled(enabled);
            actionBtn.setAlpha(enabled ? 1.0f : 0.42f);
            actionBtn.setBackground(Ui.ripple(ctx, Ui.rounded(activeColor, smallR, ctx)));
            actionLabel.setText(count > 0 ? (confirmVerb + " (" + count + ")") : confirmVerb);
        };

        for (int i = 0; i < flags.length; i++) {
            final int bit = flags[i];
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 10), Ui.dp(ctx, 12), Ui.dp(ctx, 10));

            LinearLayout cb = new LinearLayout(ctx);
            cb.setGravity(Gravity.CENTER);
            ImageView ci = Icons.view(ctx, Icons.Kind.CHECK, 13, onActive);
            cb.addView(ci, new LinearLayout.LayoutParams(Ui.dp(ctx, 13), Ui.dp(ctx, 13)));
            row.addView(cb, new LinearLayout.LayoutParams(Ui.dp(ctx, 22), Ui.dp(ctx, 22)));

            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(Ui.dp(ctx, 11), 0, 0, 0);
            col.addView(Ui.text(ctx, titles[i], 13.5f, Ui.text(ctx), false));
            TextView st = Ui.text(ctx, subs[i], 11.5f, Ui.muted(ctx), false);
            st.setSingleLine(true);
            st.setEllipsize(TextUtils.TruncateAt.END);
            col.addView(st);
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));

            row.setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                if ((maskRef[0] & bit) != 0) {
                    maskRef[0] &= ~bit;
                } else {
                    maskRef[0] |= bit;
                }
                paintAll.run();
            });

            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = Ui.dp(ctx, 7);
            listBox.addView(row, rlp);

            rowCards[i] = row;
            checkBoxes[i] = cb;
            checkIcons[i] = ci;
        }
        sheet.addView(listBox);

        toggleAllBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            maskRef[0] = (maskRef[0] == allMask) ? 0 : allMask;
            paintAll.run();
        });

        paintAll.run();
        sheet.addView(buttonRow(ctx, cancelBtn, actionBtn));
        final Dialog dlg = show(ctx, sheet, true);
        cancelBtn.setOnClickListener(v -> dlg.dismiss());
        actionBtn.setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            dlg.dismiss();
            if (onConfirm != null) {
                onConfirm.onConfirm(maskRef[0]);
            }
        });
    }

    public static void list(Context ctx, String title, String subtitle,
                            List<String> items, final OnPick onPick) {
        LinearLayout sheet = sheet(ctx, title, subtitle);
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, Ui.dp(ctx, 12), 0, 0);
        final Dialog[] dlgRef = new Dialog[1];

        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(ctx, 14), Ui.dp(ctx, 13), Ui.dp(ctx, 12), Ui.dp(ctx, 13));
            row.setBackground(Ui.ripple(ctx, Ui.outlined(Ui.cardAlt(ctx), Ui.border(ctx), 1, Ui.smallRadius(ctx), ctx)));

            TextView tv = Ui.text(ctx, items.get(i), 14.0f, Ui.text(ctx), false);
            tv.setMaxLines(2);
            tv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.0f));
            row.addView(Icons.view(ctx, Icons.Kind.CHEVRON_RIGHT, 16, Ui.muted(ctx)),
                    new LinearLayout.LayoutParams(Ui.dp(ctx, 16), Ui.dp(ctx, 16)));

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = Ui.dp(ctx, 8);
            row.setOnClickListener(v -> {
                if (dlgRef[0] != null) dlgRef[0].dismiss();
                if (onPick != null) onPick.onPick(idx);
            });
            box.addView(row, lp);
        }
        sheet.addView(box);

        Button close = secondaryButton(ctx, "Tutup");
        sheet.addView(buttonRow(ctx, close, null));
        dlgRef[0] = show(ctx, sheet, true);
        close.setOnClickListener(v -> {
            if (dlgRef[0] != null) dlgRef[0].dismiss();
        });
    }

    public static Button primaryButton(Context ctx, String label) {
        Button btn = new Button(ctx);
        btn.setText(label);
        btn.setTextSize(Ui.sp(ctx, 14.0f));
        btn.setAllCaps(false);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setIncludeFontPadding(false);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setTextColor(Ui.onAccent(ctx));
        btn.setBackground(Ui.ripple(ctx, Ui.rounded(Ui.accent(ctx), Ui.smallRadius(ctx), ctx)));
        btn.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 8), Ui.dp(ctx, 12), Ui.dp(ctx, 8));
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        btn.setMinHeight(Ui.dp(ctx, 44));
        btn.setMinimumHeight(Ui.dp(ctx, 44));
        return btn;
    }

    public static Button secondaryButton(Context ctx, String label) {
        Button btn = new Button(ctx);
        btn.setText(label);
        btn.setTextSize(Ui.sp(ctx, 14.0f));
        btn.setAllCaps(false);
        btn.setSingleLine(true);
        btn.setEllipsize(TextUtils.TruncateAt.END);
        btn.setIncludeFontPadding(false);
        btn.setTextColor(Ui.text(ctx));
        btn.setBackground(Ui.ripple(ctx, Ui.rounded(Ui.cardAlt(ctx), Ui.smallRadius(ctx), ctx)));
        btn.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 8), Ui.dp(ctx, 12), Ui.dp(ctx, 8));
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        btn.setMinHeight(Ui.dp(ctx, 44));
        btn.setMinimumHeight(Ui.dp(ctx, 44));
        return btn;
    }

    public static LinearLayout sheet(Context ctx, String title, String subtitle) {
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackground(Ui.outlined(Ui.card(ctx), Ui.border(ctx), 1, Math.min(26, Ui.radius(ctx) + 8), ctx));
        int pad = Ui.dp(ctx, 18);
        layout.setPadding(pad, Ui.dp(ctx, 10), pad, pad);
        layout.setLayoutParams(new ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Clean minimalist bottom-sheet handle pill
        View handle = new View(ctx);
        handle.setBackground(Ui.rounded(Ui.withAlpha(Ui.muted(ctx), 85), 4, ctx));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(Ui.dp(ctx, 36), Ui.dp(ctx, 4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = Ui.dp(ctx, 14);
        layout.addView(handle, hlp);

        if (title != null) {
            layout.addView(Ui.text(ctx, title, 18.0f, Ui.text(ctx), true));
        }
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = Ui.text(ctx, subtitle, 12.5f, Ui.muted(ctx), false);
            sub.setPadding(0, Ui.dp(ctx, 4), 0, 0);
            layout.addView(sub);
        }
        return layout;
    }

    public static Dialog show(Context ctx, View content, boolean bottomSheet) {
        ScrollView wrapper = new ScrollView(ctx);
        wrapper.setFillViewport(false);
        wrapper.setOverScrollMode(View.OVER_SCROLL_NEVER);
        wrapper.addView(content);

        Dialog dlg = new Dialog(ctx);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(wrapper);
        Window win = dlg.getWindow();
        if (win != null) {
            win.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            win.setDimAmount(Ui.isLight(ctx) ? 0.38f : 0.68f);
            WindowManager.LayoutParams attrs = win.getAttributes();
            int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            int maxSheetW = Ui.dp(ctx, 520);
            int maxCenterW = Ui.dp(ctx, 460);
            attrs.width = bottomSheet
                    ? Math.min(screenW, maxSheetW)
                    : Math.min((int) (screenW * 0.92f), maxCenterW);
            attrs.height = WindowManager.LayoutParams.WRAP_CONTENT;
            attrs.gravity = bottomSheet ? (Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL) : Gravity.CENTER;
            win.setAttributes(attrs);
            win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            if (bottomSheet) {
                int m = Ui.dp(ctx, 10);
                wrapper.setPadding(m, m, m, Ui.dp(ctx, 12));
            }
            win.setWindowAnimations(android.R.style.Animation_Dialog);
        }
        dlg.show();

        // Subtle smooth slide-up + fade-in micro-animation
        if (bottomSheet) {
            content.setTranslationY(Ui.dp(ctx, 26));
            content.setAlpha(0.0f);
            content.animate()
                    .translationY(0.0f)
                    .alpha(1.0f)
                    .setDuration(200L)
                    .setInterpolator(new DecelerateInterpolator(2.0f))
                    .start();
        }
        return dlg;
    }
}
