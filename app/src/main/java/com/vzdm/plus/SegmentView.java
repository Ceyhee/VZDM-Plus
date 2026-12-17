package com.vzdm.plus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import java.util.ArrayList;
import java.util.List;

/**
 * Customizable multi-segment / continuous / hairline progress visualizer.
 */
public final class SegmentView extends View {
    private List<ChunkPlanner.Chunk> chunks;
    private boolean hls;
    private int overridePercent = -1;
    private boolean continuousMode = false;

    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint donePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    public SegmentView(Context context) {
        super(context);
        refreshTheme(context);
    }

    public void refreshTheme(Context context) {
        int acc = Ui.accent(context);
        this.track.setColor(Ui.cardAlt(context));
        this.donePaint.setColor(acc);
        this.activePaint.setColor(Ui.isLight(context) ? Ui.blend(acc, 0xFF000000, 0.12f) : Ui.lighten(acc, 0.30f));
        String style = Settings.progressStyle(context);
        this.continuousMode = "Halus".equals(style) || "Tipis".equals(style);
    }

    public void setData(List<ChunkPlanner.Chunk> chunks, boolean hls, int overridePercent) {
        this.chunks = chunks != null ? new ArrayList<>(chunks) : null;
        this.hls = hls;
        this.overridePercent = overridePercent;
        invalidate();
    }

    public void setData(List<ChunkPlanner.Chunk> chunks, boolean hls) {
        setData(chunks, hls, -1);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float r = h / 2.0f;
        this.rect.set(0.0f, 0.0f, w, h);
        canvas.drawRoundRect(this.rect, r, r, this.track);

        if (this.overridePercent >= 0) {
            float fillW = (w * Math.min(100, this.overridePercent)) / 100.0f;
            if (fillW > 0.0f) {
                this.rect.set(0.0f, 0.0f, Math.max(h, fillW), h);
                canvas.drawRoundRect(this.rect, r, r, this.donePaint);
            }
            return;
        }

        List<ChunkPlanner.Chunk> list = this.chunks;
        if (list == null || list.isEmpty()) {
            return;
        }

        if (this.continuousMode) {
            long total = 0L;
            long done = 0L;
            for (int i = 0; i < list.size(); i++) {
                ChunkPlanner.Chunk c = list.get(i);
                if (this.hls) {
                    total += 1L;
                    if (c.downloaded > 0) done += 1L;
                } else {
                    long sz = Math.max(1L, c.size());
                    total += sz;
                    done += Math.min(sz, Math.max(0L, c.downloaded));
                }
            }
            if (total > 0 && done > 0) {
                float fillW = (w * Math.min(1.0f, (float) done / (float) total));
                this.rect.set(0.0f, 0.0f, Math.max(h, fillW), h);
                canvas.drawRoundRect(this.rect, r, r, this.donePaint);
            }
            return;
        }

        long totalWeight = 0L;
        for (int i = 0; i < list.size(); i++) {
            ChunkPlanner.Chunk c = list.get(i);
            totalWeight += this.hls ? 1L : Math.max(1L, c.size());
        }
        if (totalWeight <= 0L) {
            return;
        }

        float gap = list.size() > 1 && list.size() <= 64 ? 2.0f : (list.size() > 64 ? 0.5f : 0.0f);
        float x = 0.0f;

        for (int i = 0; i < list.size(); i++) {
            ChunkPlanner.Chunk c = list.get(i);
            long weight = this.hls ? 1L : Math.max(1L, c.size());
            float segW = (weight * w) / totalWeight;
            float frac;
            if (this.hls) {
                frac = c.downloaded > 0 ? 1.0f : 0.0f;
            } else {
                long sz = c.size();
                frac = sz > 0 ? Math.min(1.0f, (float) c.downloaded / (float) sz) : 0.0f;
            }
            if (frac > 0.0f) {
                float drawW = Math.max(2.0f, (segW - gap) * frac);
                float right = Math.min(w, x + drawW);
                this.rect.set(x, 0.0f, right, h);
                Paint p = (frac >= 1.0f || c.state != ChunkPlanner.STATE_ACTIVE)
                        ? this.donePaint
                        : this.activePaint;
                canvas.drawRoundRect(this.rect, r, r, p);
            } else if (c.state == ChunkPlanner.STATE_ACTIVE) {
                float right = Math.min(w, x + Math.max(3.0f, Math.min(segW - gap, h)));
                this.rect.set(x, 0.0f, right, h);
                canvas.drawRoundRect(this.rect, r, r, this.activePaint);
            }
            x += segW;
        }
    }
}
