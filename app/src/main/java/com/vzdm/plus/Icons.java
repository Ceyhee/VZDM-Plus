package com.vzdm.plus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.widget.ImageView;

/**
 * Unified Lucide-inspired minimalist vector icon system for VZDM+.
 * Strict 24x24 optical grid, uniform 1.85px rounded stroke weight, consistent 2.2px corners.
 * Zero emojis, zero mismatched styles across Browser, Downloads, Settings, and Player.
 */
public final class Icons {
    public enum Kind {
        LOGO,
        ADD,
        SETTINGS,
        BACK,
        CHEVRON_RIGHT,
        CHEVRON_DOWN,
        CHEVRON_UP,
        PAUSE,
        PLAY,
        RETRY,
        OPEN,
        SHARE,
        DELETE,
        INFO,
        LINK,
        COPY,
        CLIPBOARD,
        CHECK,
        ALERT,
        CLOSE,
        FOLDER,
        ENGINE,
        DOWNLOAD,
        ACTIVITY,
        CHECK_CIRCLE,
        PALETTE,
        BELL,
        NETWORK,
        SHIELD,
        SPEED,
        SORT_UP,
        SLIDERS,
        SELECT_ALL,
        DESELECT_ALL,
        FILTER,
        GLOBE,
        BLOCK,
        OPEN_TAB,
        MENU,
        FORWARD,
        HOME,
        HOME_ADD,
        LOCK,
        BOOKMARK,
        BOOKMARK_FILLED,
        HISTORY,
        DESKTOP,
        INCOGNITO,
        SEARCH,
        TABS,
        EXIT,
        DNS,
        VIDEO,
        VOLUME,
        BRIGHTNESS,
        UNLOCK,
        ROTATE,
        ASPECT,
        PIP,
        EDIT,
        FOLDER_ADD,
        GRID,
        FAST_FORWARD,
        REWIND,
        IMAGE,
        ARROW_TOP_LEFT,
        EXTERNAL_APP
    }

    private Icons() {
    }

    public static Drawable of(Context ctx, Kind kind, int sizeDp, int color) {
        return new VectorDrawable(kind, Ui.dp(ctx, sizeDp), color, color);
    }

    public static Drawable logo(Context ctx, int sizeDp, int accentColor, int primaryColor) {
        boolean onLightSurface = isDarkText(primaryColor);
        Drawable d = ctx.getResources().getDrawable(
                onLightSurface ? R.drawable.vzdm_logo_card : R.drawable.vzdm_logo_hd,
                ctx.getTheme());
        if (d != null) {
            d.setFilterBitmap(true);
            return d;
        }
        return new VectorDrawable(Kind.LOGO, Ui.dp(ctx, sizeDp), accentColor, primaryColor);
    }

    public static Drawable tabCount(Context ctx, int count, int sizeDp, int color) {
        return new TabCountDrawable(count, Ui.dp(ctx, sizeDp), color);
    }

    public static ImageView view(Context ctx, Kind kind, int sizeDp, int color) {
        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(of(ctx, kind, sizeDp, color));
        iv.setScaleType(ImageView.ScaleType.CENTER);
        return iv;
    }

    public static ImageView tabCountView(Context ctx, int count, int sizeDp, int color) {
        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(tabCount(ctx, count, sizeDp, color));
        iv.setScaleType(ImageView.ScaleType.CENTER);
        return iv;
    }

    public static Drawable searchEngineLogo(Context ctx, String engineName, int sizeDp) {
        return new SearchEngineLogoDrawable(engineName, Ui.dp(ctx, sizeDp));
    }

    public static ImageView searchEngineLogoView(Context ctx, String engineName, int sizeDp) {
        ImageView iv = new ImageView(ctx);
        iv.setImageDrawable(searchEngineLogo(ctx, engineName, sizeDp));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return iv;
    }

    public static ImageView logoView(Context ctx, int sizeDp, int accentColor, int primaryColor) {
        ImageView iv = new ImageView(ctx);
        boolean onLightSurface = isDarkText(primaryColor);
        iv.setImageDrawable(logo(ctx, sizeDp, accentColor, primaryColor));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (onLightSurface) {
            iv.setBackground(Ui.rounded(Color.BLACK, Math.max(8, sizeDp / 4), ctx));
            iv.setClipToOutline(true);
        }
        return iv;
    }

    private static boolean isDarkText(int color) {
        double lum = (0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)) / 255.0;
        return lum < 0.45;
    }

    private static final class VectorDrawable extends Drawable {
        private static final float STROKE_W = 1.85f;
        private final Kind kind;
        private final int sizePx;
        private final int primaryColor;
        private final int secondaryColor;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

        VectorDrawable(Kind kind, int sizePx, int primaryColor, int secondaryColor) {
            this.kind = kind;
            this.sizePx = Math.max(1, sizePx);
            this.primaryColor = primaryColor;
            this.secondaryColor = secondaryColor;

            this.stroke.setStyle(Paint.Style.STROKE);
            this.stroke.setStrokeCap(Paint.Cap.ROUND);
            this.stroke.setStrokeJoin(Paint.Join.ROUND);
            this.stroke.setStrokeWidth(STROKE_W);
            this.stroke.setColor(primaryColor);

            this.fill.setStyle(Paint.Style.FILL);
            this.fill.setColor(primaryColor);
        }

        @Override
        public int getIntrinsicWidth() {
            return sizePx;
        }

        @Override
        public int getIntrinsicHeight() {
            return sizePx;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width() > 0 ? b.width() : sizePx;
            float h = b.height() > 0 ? b.height() : sizePx;
            float s = Math.min(w, h) / 24.0f;
            float ox = b.left + (w - 24.0f * s) * 0.5f;
            float oy = b.top + (h - 24.0f * s) * 0.5f;

            c.save();
            c.translate(ox, oy);
            c.scale(s, s);
            this.stroke.setStrokeWidth(STROKE_W);

            switch (kind) {
                case LOGO:
                    drawLogo(c);
                    break;
                case ADD:
                    c.drawLine(12f, 5f, 12f, 19f, stroke);
                    c.drawLine(5f, 12f, 19f, 12f, stroke);
                    break;
                case SETTINGS:
                    drawGear(c);
                    break;
                case BACK:
                    drawPolyline(c, new float[][]{{15f, 6f}, {9f, 12f}, {15f, 18f}});
                    break;
                case FORWARD:
                    drawPolyline(c, new float[][]{{9f, 6f}, {15f, 12f}, {9f, 18f}});
                    break;
                case CHEVRON_RIGHT:
                    drawPolyline(c, new float[][]{{9.5f, 6.5f}, {15f, 12f}, {9.5f, 17.5f}});
                    break;
                case CHEVRON_DOWN:
                    drawPolyline(c, new float[][]{{6.5f, 9.5f}, {12f, 15f}, {17.5f, 9.5f}});
                    break;
                case CHEVRON_UP:
                    drawPolyline(c, new float[][]{{6.5f, 14.5f}, {12f, 9f}, {17.5f, 14.5f}});
                    break;
                case PAUSE:
                    // Uniform stroke-based rounded pause bars
                    c.drawRoundRect(new RectF(6.5f, 5.2f, 10.0f, 18.8f), 1.3f, 1.3f, stroke);
                    c.drawRoundRect(new RectF(14.0f, 5.2f, 17.5f, 18.8f), 1.3f, 1.3f, stroke);
                    break;
                case PLAY: {
                    // Clean rounded stroke play triangle
                    Path p = new Path();
                    p.moveTo(7.2f, 5.4f);
                    p.lineTo(18.6f, 12.0f);
                    p.lineTo(7.2f, 18.6f);
                    p.close();
                    c.drawPath(p, stroke);
                    break;
                }
                case RETRY: {
                    // Exact arc from -45 deg (top-right) counter-clockwise/clockwise with seamless arrowhead
                    RectF r = new RectF(4.6f, 4.6f, 19.4f, 19.4f);
                    c.drawArc(r, 35f, 290f, false, stroke);
                    // Arrow tip sits precisely at arc end (-35 deg => x=18.06, y=7.75)
                    drawPolyline(c, new float[][]{{14.6f, 7.8f}, {18.6f, 7.8f}, {18.6f, 3.8f}});
                    break;
                }
                case OPEN:
                    drawPolyline(c, new float[][]{{14.5f, 4.8f}, {19.2f, 4.8f}, {19.2f, 9.5f}});
                    c.drawLine(11.0f, 13.0f, 19.0f, 5.0f, stroke);
                    drawRoundedCornerPath(c, new float[][]{
                            {18.5f, 13.5f}, {18.5f, 19.2f}, {4.8f, 19.2f}, {4.8f, 5.5f}, {10.5f, 5.5f}
                    }, 2.2f);
                    break;
                case SHARE:
                    c.drawCircle(17.5f, 5.6f, 2.4f, stroke);
                    c.drawCircle(6.5f, 12.0f, 2.4f, stroke);
                    c.drawCircle(17.5f, 18.4f, 2.4f, stroke);
                    c.drawLine(8.6f, 10.8f, 15.4f, 6.8f, stroke);
                    c.drawLine(8.6f, 13.2f, 15.4f, 17.2f, stroke);
                    break;
                case DELETE: {
                    c.drawLine(4.4f, 6.8f, 19.6f, 6.8f, stroke);
                    Path lid = new Path();
                    lid.moveTo(9.0f, 6.8f);
                    lid.lineTo(9.0f, 5.0f);
                    lid.quadTo(9.0f, 4.0f, 10.2f, 4.0f);
                    lid.lineTo(13.8f, 4.0f);
                    lid.quadTo(15.0f, 4.0f, 15.0f, 5.0f);
                    lid.lineTo(15.0f, 6.8f);
                    c.drawPath(lid, stroke);
                    Path bin = new Path();
                    bin.moveTo(6.4f, 6.8f);
                    bin.lineTo(7.3f, 18.0f);
                    bin.quadTo(7.4f, 19.6f, 9.0f, 19.6f);
                    bin.lineTo(15.0f, 19.6f);
                    bin.quadTo(16.6f, 19.6f, 16.7f, 18.0f);
                    bin.lineTo(17.6f, 6.8f);
                    c.drawPath(bin, stroke);
                    c.drawLine(10.2f, 10.4f, 10.2f, 16.0f, stroke);
                    c.drawLine(13.8f, 10.4f, 13.8f, 16.0f, stroke);
                    break;
                }
                case INFO:
                    c.drawCircle(12f, 12f, 8.6f, stroke);
                    c.drawLine(12f, 11.4f, 12f, 16.2f, stroke);
                    c.drawCircle(12f, 8.0f, 0.95f, fill);
                    break;
                case LINK: {
                    // Clean diagonal 45-degree modern chain link
                    c.save();
                    c.rotate(-45f, 12f, 12f);
                    c.drawArc(new RectF(3.8f, 8.6f, 11.2f, 15.4f), 90f, 180f, false, stroke);
                    c.drawLine(7.5f, 8.6f, 10.5f, 8.6f, stroke);
                    c.drawLine(7.5f, 15.4f, 10.5f, 15.4f, stroke);
                    c.drawArc(new RectF(12.8f, 8.6f, 20.2f, 15.4f), -90f, 180f, false, stroke);
                    c.drawLine(13.5f, 8.6f, 16.5f, 8.6f, stroke);
                    c.drawLine(13.5f, 15.4f, 16.5f, 15.4f, stroke);
                    c.drawLine(9.0f, 12.0f, 15.0f, 12.0f, stroke);
                    c.restore();
                    break;
                }
                case COPY:
                    c.drawRoundRect(new RectF(8.6f, 8.6f, 19.4f, 19.4f), 2.2f, 2.2f, stroke);
                    drawRoundedCornerPath(c, new float[][]{
                            {6.0f, 15.4f}, {4.6f, 15.4f}, {4.6f, 4.6f}, {15.4f, 4.6f}, {15.4f, 6.0f}
                    }, 2.2f);
                    break;
                case CLIPBOARD:
                    c.drawRoundRect(new RectF(5.2f, 5.6f, 18.8f, 19.8f), 2.2f, 2.2f, stroke);
                    c.drawRoundRect(new RectF(8.8f, 3.6f, 15.2f, 7.2f), 1.4f, 1.4f, stroke);
                    c.drawLine(8.8f, 11.6f, 15.2f, 11.6f, stroke);
                    c.drawLine(8.8f, 15.2f, 13.6f, 15.2f, stroke);
                    break;
                case CHECK:
                    drawPolyline(c, new float[][]{{5.0f, 12.6f}, {9.8f, 17.4f}, {19.0f, 7.2f}});
                    break;
                case ALERT: {
                    Path p = new Path();
                    p.moveTo(11.1f, 4.8f);
                    p.quadTo(12.0f, 3.4f, 12.9f, 4.8f);
                    p.lineTo(19.9f, 17.6f);
                    p.quadTo(20.6f, 19.0f, 19.0f, 19.0f);
                    p.lineTo(5.0f, 19.0f);
                    p.quadTo(3.4f, 19.0f, 4.1f, 17.6f);
                    p.close();
                    c.drawPath(p, stroke);
                    c.drawLine(12f, 9.4f, 12f, 13.6f, stroke);
                    c.drawCircle(12f, 16.3f, 0.95f, fill);
                    break;
                }
                case CLOSE:
                    c.drawLine(6.2f, 6.2f, 17.8f, 17.8f, stroke);
                    c.drawLine(17.8f, 6.2f, 6.2f, 17.8f, stroke);
                    break;
                case FOLDER:
                    drawFolderShape(c);
                    break;
                case FOLDER_ADD:
                    drawFolderShape(c);
                    c.drawLine(12.0f, 11.2f, 12.0f, 16.0f, stroke);
                    c.drawLine(9.6f, 13.6f, 14.4f, 13.6f, stroke);
                    break;
                case ENGINE:
                    c.drawRoundRect(new RectF(6.8f, 6.8f, 17.2f, 17.2f), 2.2f, 2.2f, stroke);
                    c.drawRoundRect(new RectF(10.0f, 10.0f, 14.0f, 14.0f), 0.9f, 0.9f, stroke);
                    c.drawLine(9.8f, 3.8f, 9.8f, 6.8f, stroke);
                    c.drawLine(14.2f, 3.8f, 14.2f, 6.8f, stroke);
                    c.drawLine(9.8f, 17.2f, 9.8f, 20.2f, stroke);
                    c.drawLine(14.2f, 17.2f, 14.2f, 20.2f, stroke);
                    c.drawLine(3.8f, 9.8f, 6.8f, 9.8f, stroke);
                    c.drawLine(3.8f, 14.2f, 6.8f, 14.2f, stroke);
                    c.drawLine(17.2f, 9.8f, 20.2f, 9.8f, stroke);
                    c.drawLine(17.2f, 14.2f, 20.2f, 14.2f, stroke);
                    break;
                case DOWNLOAD:
                    c.drawLine(12f, 4.4f, 12f, 14.8f, stroke);
                    drawPolyline(c, new float[][]{{7.6f, 10.6f}, {12f, 15.0f}, {16.4f, 10.6f}});
                    Path tray = new Path();
                    tray.moveTo(4.6f, 16.2f);
                    tray.lineTo(4.6f, 17.8f);
                    tray.quadTo(4.6f, 19.4f, 6.4f, 19.4f);
                    tray.lineTo(17.6f, 19.4f);
                    tray.quadTo(19.4f, 19.4f, 19.4f, 17.8f);
                    tray.lineTo(19.4f, 16.2f);
                    c.drawPath(tray, stroke);
                    break;
                case ACTIVITY:
                    drawPolyline(c, new float[][]{
                            {3.6f, 12.2f}, {7.4f, 12.2f}, {10.0f, 5.8f},
                            {14.0f, 18.2f}, {16.6f, 12.2f}, {20.4f, 12.2f}
                    });
                    break;
                case CHECK_CIRCLE:
                    c.drawCircle(12f, 12f, 8.6f, stroke);
                    drawPolyline(c, new float[][]{{8.4f, 12.2f}, {10.9f, 14.8f}, {16.0f, 9.4f}});
                    break;
                case PALETTE: {
                    // Authentic minimalist artist palette with thumb notch
                    c.drawArc(new RectF(3.6f, 3.6f, 20.4f, 20.4f), 90f, 270f, false, stroke);
                    Path notch = new Path();
                    notch.moveTo(20.4f, 12.0f);
                    notch.cubicTo(20.4f, 14.2f, 18.4f, 14.8f, 16.8f, 14.8f);
                    notch.cubicTo(15.2f, 14.8f, 14.6f, 16.2f, 15.0f, 17.8f);
                    notch.cubicTo(15.3f, 19.3f, 13.8f, 20.4f, 12.0f, 20.4f);
                    c.drawPath(notch, stroke);
                    c.drawCircle(8.4f, 11.4f, 1.05f, fill);
                    c.drawCircle(11.4f, 8.2f, 1.05f, fill);
                    c.drawCircle(15.4f, 9.2f, 1.05f, fill);
                    break;
                }
                case BELL: {
                    Path bell = new Path();
                    bell.moveTo(4.6f, 16.4f);
                    bell.quadTo(6.2f, 15.4f, 6.2f, 12.2f);
                    bell.lineTo(6.2f, 10.4f);
                    bell.cubicTo(6.2f, 6.6f, 8.8f, 4.2f, 12.0f, 4.2f);
                    bell.cubicTo(15.2f, 4.2f, 17.8f, 6.6f, 17.8f, 10.4f);
                    bell.lineTo(17.8f, 12.2f);
                    bell.quadTo(17.8f, 15.4f, 19.4f, 16.4f);
                    bell.close();
                    c.drawPath(bell, stroke);
                    c.drawArc(new RectF(9.6f, 17.2f, 14.4f, 20.4f), 0f, 180f, false, stroke);
                    break;
                }
                case NETWORK:
                    c.drawArc(new RectF(3.2f, 6.0f, 20.8f, 23.6f), 225f, 90f, false, stroke);
                    c.drawArc(new RectF(6.8f, 9.6f, 17.2f, 20.0f), 225f, 90f, false, stroke);
                    c.drawCircle(12f, 17.8f, 1.15f, fill);
                    break;
                case SHIELD: {
                    Path p = new Path();
                    p.moveTo(12.0f, 3.8f);
                    p.lineTo(18.8f, 6.6f);
                    p.lineTo(18.8f, 11.8f);
                    p.cubicTo(18.8f, 16.2f, 15.8f, 18.8f, 12.0f, 20.2f);
                    p.cubicTo(8.2f, 18.8f, 5.2f, 16.2f, 5.2f, 11.8f);
                    p.lineTo(5.2f, 6.6f);
                    p.close();
                    c.drawPath(p, stroke);
                    drawPolyline(c, new float[][]{{9.2f, 12.0f}, {11.1f, 14.0f}, {15.0f, 9.8f}});
                    break;
                }
                case SPEED: {
                    Path p = new Path();
                    p.moveTo(13.2f, 3.8f);
                    p.lineTo(6.2f, 13.0f);
                    p.lineTo(11.6f, 13.0f);
                    p.lineTo(10.8f, 20.2f);
                    p.lineTo(17.8f, 11.0f);
                    p.lineTo(12.4f, 11.0f);
                    p.close();
                    c.drawPath(p, stroke);
                    break;
                }
                case SORT_UP:
                    c.drawLine(12f, 19.0f, 12f, 5.2f, stroke);
                    drawPolyline(c, new float[][]{{7.4f, 9.8f}, {12f, 5.2f}, {16.6f, 9.8f}});
                    break;
                case SLIDERS:
                    c.drawLine(4.4f, 7.2f, 19.6f, 7.2f, stroke);
                    c.drawLine(4.4f, 12.0f, 19.6f, 12.0f, stroke);
                    c.drawLine(4.4f, 16.8f, 19.6f, 16.8f, stroke);
                    c.drawCircle(9.0f, 7.2f, 1.8f, fill);
                    c.drawCircle(15.2f, 12.0f, 1.8f, fill);
                    c.drawCircle(10.6f, 16.8f, 1.8f, fill);
                    break;
                case SELECT_ALL:
                    c.drawRoundRect(new RectF(4.2f, 4.2f, 15.8f, 15.8f), 2.6f, 2.6f, stroke);
                    drawPolyline(c, new float[][]{{7.4f, 10.1f}, {9.4f, 12.1f}, {13.0f, 8.2f}});
                    drawRoundedCornerPath(c, new float[][]{
                            {8.8f, 19.4f}, {19.4f, 19.4f}, {19.4f, 8.8f}
                    }, 2.6f);
                    break;
                case DESELECT_ALL:
                    c.drawRoundRect(new RectF(4.2f, 4.2f, 19.8f, 19.8f), 3.0f, 3.0f, stroke);
                    c.drawLine(8.2f, 12.0f, 15.8f, 12.0f, stroke);
                    break;
                case FILTER: {
                    Path p = new Path();
                    p.moveTo(4.2f, 5.4f);
                    p.lineTo(19.8f, 5.4f);
                    p.lineTo(13.8f, 12.4f);
                    p.lineTo(13.8f, 18.6f);
                    p.lineTo(10.2f, 16.8f);
                    p.lineTo(10.2f, 12.4f);
                    p.close();
                    c.drawPath(p, stroke);
                    break;
                }
                case GLOBE:
                    c.drawCircle(12f, 12f, 8.6f, stroke);
                    c.drawOval(new RectF(8.2f, 3.4f, 15.8f, 20.6f), stroke);
                    c.drawLine(3.8f, 9.2f, 20.2f, 9.2f, stroke);
                    c.drawLine(3.8f, 14.8f, 20.2f, 14.8f, stroke);
                    break;
                case BLOCK:
                    c.drawCircle(12f, 12f, 8.6f, stroke);
                    c.drawLine(6.2f, 6.2f, 17.8f, 17.8f, stroke);
                    break;
                case OPEN_TAB:
                    c.drawRoundRect(new RectF(4.2f, 4.2f, 19.8f, 19.8f), 3.0f, 3.0f, stroke);
                    c.drawLine(12f, 8.4f, 12f, 15.6f, stroke);
                    c.drawLine(8.4f, 12f, 15.6f, 12f, stroke);
                    break;
                case MENU:
                    c.drawLine(4.6f, 6.8f, 19.4f, 6.8f, stroke);
                    c.drawLine(4.6f, 12.0f, 19.4f, 12.0f, stroke);
                    c.drawLine(4.6f, 17.2f, 19.4f, 17.2f, stroke);
                    break;
                case HOME: {
                    // Single seamless minimalist house silhouette with rounded base
                    Path hPath = new Path();
                    hPath.moveTo(4.2f, 10.6f);
                    hPath.lineTo(11.1f, 4.8f);
                    hPath.quadTo(12.0f, 4.1f, 12.9f, 4.8f);
                    hPath.lineTo(19.8f, 10.6f);
                    c.drawPath(hPath, stroke);

                    Path body = new Path();
                    body.moveTo(6.2f, 9.4f);
                    body.lineTo(6.2f, 17.8f);
                    body.quadTo(6.2f, 19.4f, 7.8f, 19.4f);
                    body.lineTo(16.2f, 19.4f);
                    body.quadTo(17.8f, 19.4f, 17.8f, 17.8f);
                    body.lineTo(17.8f, 9.4f);
                    c.drawPath(body, stroke);

                    // Clean minimalist door arch
                    Path door = new Path();
                    door.moveTo(10.0f, 19.4f);
                    door.lineTo(10.0f, 14.4f);
                    door.quadTo(10.0f, 13.4f, 11.0f, 13.4f);
                    door.lineTo(13.0f, 13.4f);
                    door.quadTo(14.0f, 13.4f, 14.0f, 14.4f);
                    door.lineTo(14.0f, 19.4f);
                    c.drawPath(door, stroke);
                    break;
                }
                case HOME_ADD: {
                    Path hPath = new Path();
                    hPath.moveTo(4.2f, 10.6f);
                    hPath.lineTo(11.1f, 4.8f);
                    hPath.quadTo(12.0f, 4.1f, 12.9f, 4.8f);
                    hPath.lineTo(19.8f, 10.6f);
                    c.drawPath(hPath, stroke);

                    Path body = new Path();
                    body.moveTo(6.2f, 9.4f);
                    body.lineTo(6.2f, 17.8f);
                    body.quadTo(6.2f, 19.4f, 7.8f, 19.4f);
                    body.lineTo(16.2f, 19.4f);
                    body.quadTo(17.8f, 19.4f, 17.8f, 17.8f);
                    body.lineTo(17.8f, 9.4f);
                    c.drawPath(body, stroke);

                    // Crisp '+' inside house for "Tambah ke Beranda"
                    c.drawLine(12.0f, 11.0f, 12.0f, 16.4f, stroke);
                    c.drawLine(9.3f, 13.7f, 14.7f, 13.7f, stroke);
                    break;
                }
                case LOCK:
                    c.drawRoundRect(new RectF(5.4f, 10.8f, 18.6f, 19.6f), 2.4f, 2.4f, stroke);
                    c.drawArc(new RectF(8.0f, 4.6f, 16.0f, 13.2f), 180f, 180f, false, stroke);
                    c.drawLine(8.0f, 8.9f, 8.0f, 10.8f, stroke);
                    c.drawLine(16.0f, 8.9f, 16.0f, 10.8f, stroke);
                    break;
                case UNLOCK:
                    c.drawRoundRect(new RectF(5.4f, 10.8f, 18.6f, 19.6f), 2.4f, 2.4f, stroke);
                    c.drawArc(new RectF(8.0f, 4.6f, 16.0f, 13.2f), 180f, 140f, false, stroke);
                    c.drawLine(8.0f, 8.9f, 8.0f, 10.8f, stroke);
                    break;
                case BOOKMARK: {
                    Path p = new Path();
                    p.moveTo(6.4f, 5.8f);
                    p.quadTo(6.4f, 4.4f, 7.8f, 4.4f);
                    p.lineTo(16.2f, 4.4f);
                    p.quadTo(17.6f, 4.4f, 17.6f, 5.8f);
                    p.lineTo(17.6f, 19.6f);
                    p.lineTo(12.0f, 15.8f);
                    p.lineTo(6.4f, 19.6f);
                    p.close();
                    c.drawPath(p, stroke);
                    break;
                }
                case BOOKMARK_FILLED: {
                    Path p = new Path();
                    p.moveTo(6.4f, 5.8f);
                    p.quadTo(6.4f, 4.4f, 7.8f, 4.4f);
                    p.lineTo(16.2f, 4.4f);
                    p.quadTo(17.6f, 4.4f, 17.6f, 5.8f);
                    p.lineTo(17.6f, 19.6f);
                    p.lineTo(12.0f, 15.8f);
                    p.lineTo(6.4f, 19.6f);
                    p.close();
                    c.drawPath(p, fill);
                    c.drawPath(p, stroke);
                    break;
                }
                case HISTORY:
                    c.drawCircle(12f, 12f, 8.6f, stroke);
                    drawPolyline(c, new float[][]{{12f, 7.4f}, {12f, 12.2f}, {15.4f, 14.2f}});
                    break;
                case DESKTOP:
                    c.drawRoundRect(new RectF(3.6f, 4.8f, 20.4f, 15.8f), 2.2f, 2.2f, stroke);
                    c.drawLine(12f, 15.8f, 12f, 19.2f, stroke);
                    c.drawLine(8.2f, 19.2f, 15.8f, 19.2f, stroke);
                    break;
                case INCOGNITO: {
                    // Sleek incognito brim + crown + dual lenses
                    c.drawLine(3.6f, 11.4f, 20.4f, 11.4f, stroke);
                    Path hat = new Path();
                    hat.moveTo(6.4f, 11.4f);
                    hat.lineTo(8.0f, 6.2f);
                    hat.quadTo(8.5f, 5.0f, 9.8f, 5.4f);
                    hat.lineTo(12.0f, 6.4f);
                    hat.lineTo(14.2f, 5.4f);
                    hat.quadTo(15.5f, 5.0f, 16.0f, 6.2f);
                    hat.lineTo(17.6f, 11.4f);
                    c.drawPath(hat, stroke);
                    c.drawCircle(8.4f, 16.4f, 2.4f, stroke);
                    c.drawCircle(15.6f, 16.4f, 2.4f, stroke);
                    c.drawLine(10.8f, 16.4f, 13.2f, 16.4f, stroke);
                    break;
                }
                case SEARCH:
                    c.drawCircle(10.6f, 10.6f, 6.2f, stroke);
                    c.drawLine(15.3f, 15.3f, 19.4f, 19.4f, stroke);
                    break;
                case TABS:
                    // Clean stacked tabs icon (consistent with rounded dock counter)
                    c.drawRoundRect(new RectF(4.2f, 6.6f, 17.4f, 19.8f), 2.6f, 2.6f, stroke);
                    drawRoundedCornerPath(c, new float[][]{
                            {8.0f, 4.2f}, {19.8f, 4.2f}, {19.8f, 16.0f}
                    }, 2.6f);
                    break;
                case EXIT:
                    drawRoundedCornerPath(c, new float[][]{
                            {12.6f, 4.6f}, {5.4f, 4.6f}, {5.4f, 19.4f}, {12.6f, 19.4f}
                    }, 2.2f);
                    c.drawLine(10.2f, 12.0f, 19.4f, 12.0f, stroke);
                    drawPolyline(c, new float[][]{{15.8f, 8.4f}, {19.4f, 12.0f}, {15.8f, 15.6f}});
                    break;
                case DNS:
                    c.drawRoundRect(new RectF(4.0f, 4.8f, 20.0f, 10.2f), 2.2f, 2.2f, stroke);
                    c.drawRoundRect(new RectF(4.0f, 13.8f, 20.0f, 19.2f), 2.2f, 2.2f, stroke);
                    c.drawCircle(7.4f, 7.5f, 0.95f, fill);
                    c.drawCircle(7.4f, 16.5f, 0.95f, fill);
                    c.drawLine(11.0f, 7.5f, 16.8f, 7.5f, stroke);
                    c.drawLine(11.0f, 16.5f, 16.8f, 16.5f, stroke);
                    break;
                case VIDEO: {
                    c.drawRoundRect(new RectF(3.6f, 5.8f, 16.0f, 18.2f), 2.4f, 2.4f, stroke);
                    Path lens = new Path();
                    lens.moveTo(16.0f, 10.2f);
                    lens.lineTo(19.6f, 7.8f);
                    lens.quadTo(20.4f, 7.3f, 20.4f, 8.3f);
                    lens.lineTo(20.4f, 15.7f);
                    lens.quadTo(20.4f, 16.7f, 19.6f, 16.2f);
                    lens.lineTo(16.0f, 13.8f);
                    c.drawPath(lens, stroke);
                    break;
                }
                case VOLUME: {
                    Path spk = new Path();
                    spk.moveTo(4.4f, 9.8f);
                    spk.lineTo(8.0f, 9.8f);
                    spk.lineTo(12.2f, 6.2f);
                    spk.lineTo(12.2f, 17.8f);
                    spk.lineTo(8.0f, 14.2f);
                    spk.lineTo(4.4f, 14.2f);
                    spk.close();
                    c.drawPath(spk, stroke);
                    c.drawArc(new RectF(13.2f, 8.6f, 17.2f, 15.4f), -50f, 100f, false, stroke);
                    c.drawArc(new RectF(14.8f, 6.0f, 20.4f, 18.0f), -52f, 104f, false, stroke);
                    break;
                }
                case BRIGHTNESS:
                    c.drawCircle(12f, 12f, 4.0f, stroke);
                    for (int deg = 0; deg < 360; deg += 45) {
                        double rad = Math.toRadians(deg);
                        c.drawLine((float) (12 + 6.8 * Math.cos(rad)), (float) (12 + 6.8 * Math.sin(rad)),
                                (float) (12 + 9.0 * Math.cos(rad)), (float) (12 + 9.0 * Math.sin(rad)), stroke);
                    }
                    break;
                case ROTATE:
                    c.drawArc(new RectF(4.6f, 4.6f, 19.4f, 19.4f), 35f, 285f, false, stroke);
                    drawPolyline(c, new float[][]{{14.6f, 8.0f}, {18.6f, 8.0f}, {18.6f, 4.0f}});
                    break;
                case ASPECT:
                    c.drawRoundRect(new RectF(3.6f, 5.6f, 20.4f, 18.4f), 2.4f, 2.4f, stroke);
                    drawPolyline(c, new float[][]{{7.0f, 11.2f}, {7.0f, 8.6f}, {9.8f, 8.6f}});
                    drawPolyline(c, new float[][]{{17.0f, 12.8f}, {17.0f, 15.4f}, {14.2f, 15.4f}});
                    break;
                case PIP:
                    c.drawRoundRect(new RectF(3.6f, 5.0f, 20.4f, 19.0f), 2.4f, 2.4f, stroke);
                    c.drawRoundRect(new RectF(11.4f, 11.2f, 18.0f, 16.4f), 1.4f, 1.4f, stroke);
                    break;
                case EDIT: {
                    Path pen = new Path();
                    pen.moveTo(4.6f, 19.4f);
                    pen.lineTo(5.8f, 15.0f);
                    pen.lineTo(15.2f, 5.6f);
                    pen.quadTo(16.4f, 4.4f, 17.6f, 5.6f);
                    pen.lineTo(18.4f, 6.4f);
                    pen.quadTo(19.6f, 7.6f, 18.4f, 8.8f);
                    pen.lineTo(9.0f, 18.2f);
                    pen.close();
                    c.drawPath(pen, stroke);
                    c.drawLine(13.6f, 7.2f, 16.8f, 10.4f, stroke);
                    break;
                }
                case GRID:
                    c.drawRoundRect(new RectF(4.2f, 4.2f, 10.4f, 10.4f), 2.0f, 2.0f, stroke);
                    c.drawRoundRect(new RectF(13.6f, 4.2f, 19.8f, 10.4f), 2.0f, 2.0f, stroke);
                    c.drawRoundRect(new RectF(4.2f, 13.6f, 10.4f, 19.8f), 2.0f, 2.0f, stroke);
                    c.drawRoundRect(new RectF(13.6f, 13.6f, 19.8f, 19.8f), 2.0f, 2.0f, stroke);
                    break;
                case FAST_FORWARD:
                    drawPolyline(c, new float[][]{{5.0f, 6.8f}, {11.2f, 12.0f}, {5.0f, 17.2f}});
                    drawPolyline(c, new float[][]{{12.4f, 6.8f}, {18.6f, 12.0f}, {12.4f, 17.2f}});
                    break;
                case REWIND:
                    drawPolyline(c, new float[][]{{19.0f, 6.8f}, {12.8f, 12.0f}, {19.0f, 17.2f}});
                    drawPolyline(c, new float[][]{{11.6f, 6.8f}, {5.4f, 12.0f}, {11.6f, 17.2f}});
                    break;
                case IMAGE:
                    c.drawRoundRect(new RectF(4.0f, 5.0f, 20.0f, 19.0f), 2.4f, 2.4f, stroke);
                    c.drawCircle(8.8f, 9.6f, 1.3f, fill);
                    drawPolyline(c, new float[][]{{5.0f, 17.2f}, {10.2f, 12.4f}, {13.6f, 15.2f}, {16.2f, 12.8f}, {19.2f, 16.4f}});
                    break;
                case ARROW_TOP_LEFT:
                    c.drawLine(17.2f, 17.2f, 6.8f, 6.8f, stroke);
                    drawPolyline(c, new float[][]{{6.8f, 14.4f}, {6.8f, 6.8f}, {14.4f, 6.8f}});
                    break;
                case EXTERNAL_APP:
                    // App window frame with bold diagonal launch arrow out
                    drawRoundedCornerPath(c, new float[][]{
                            {19.0f, 13.6f}, {19.0f, 19.4f}, {4.6f, 19.4f}, {4.6f, 5.0f}, {10.4f, 5.0f}
                    }, 2.6f);
                    c.drawLine(12.2f, 11.8f, 19.4f, 4.6f, stroke);
                    drawPolyline(c, new float[][]{{14.2f, 4.6f}, {19.4f, 4.6f}, {19.4f, 9.8f}});
                    break;
            }

            c.restore();
        }

        private void drawFolderShape(Canvas c) {
            Path p = new Path();
            p.moveTo(3.8f, 7.2f);
            p.lineTo(3.8f, 17.8f);
            p.quadTo(3.8f, 19.4f, 5.4f, 19.4f);
            p.lineTo(18.6f, 19.4f);
            p.quadTo(20.2f, 19.4f, 20.2f, 17.8f);
            p.lineTo(20.2f, 9.6f);
            p.quadTo(20.2f, 8.0f, 18.6f, 8.0f);
            p.lineTo(11.6f, 8.0f);
            p.lineTo(9.8f, 5.6f);
            p.lineTo(5.4f, 5.6f);
            p.quadTo(3.8f, 5.6f, 3.8f, 7.2f);
            p.close();
            c.drawPath(p, stroke);
        }

        private void drawGear(Canvas c) {
            // Precision minimalist 8-tooth gear matching Lucide / Tabler visual balance
            c.drawCircle(12f, 12f, 3.0f, stroke);
            Path gear = new Path();
            int teeth = 8;
            float rOuter = 9.0f;
            float rInner = 6.8f;
            for (int i = 0; i < teeth; i++) {
                double base = i * (2.0 * Math.PI / teeth);
                double a1 = base - 0.17;
                double a2 = base + 0.17;
                double a3 = base + (Math.PI / teeth) - 0.17;
                double a4 = base + (Math.PI / teeth) + 0.17;
                float x1 = (float) (12.0 + rOuter * Math.cos(a1));
                float y1 = (float) (12.0 + rOuter * Math.sin(a1));
                float x2 = (float) (12.0 + rOuter * Math.cos(a2));
                float y2 = (float) (12.0 + rOuter * Math.sin(a2));
                float x3 = (float) (12.0 + rInner * Math.cos(a3));
                float y3 = (float) (12.0 + rInner * Math.sin(a3));
                float x4 = (float) (12.0 + rInner * Math.cos(a4));
                float y4 = (float) (12.0 + rInner * Math.sin(a4));
                if (i == 0) {
                    gear.moveTo(x1, y1);
                } else {
                    gear.lineTo(x1, y1);
                }
                gear.lineTo(x2, y2);
                gear.lineTo(x3, y3);
                gear.lineTo(x4, y4);
            }
            gear.close();
            c.drawPath(gear, stroke);
        }

        private void drawLogo(Canvas c) {
            Paint acc = new Paint(Paint.ANTI_ALIAS_FLAG);
            acc.setStyle(Paint.Style.FILL);
            acc.setColor(primaryColor);

            Paint fg = new Paint(Paint.ANTI_ALIAS_FLAG);
            fg.setStyle(Paint.Style.FILL);
            fg.setColor(secondaryColor);

            Path outerV = new Path();
            outerV.moveTo(2.4f, 4.8f);
            outerV.lineTo(6.2f, 4.8f);
            outerV.lineTo(10.4f, 14.2f);
            outerV.lineTo(14.6f, 4.8f);
            outerV.lineTo(18.4f, 4.8f);
            outerV.lineTo(11.7f, 18.8f);
            outerV.lineTo(9.1f, 18.8f);
            outerV.close();
            c.drawPath(outerV, acc);

            Path innerTip = new Path();
            innerTip.moveTo(7.8f, 4.8f);
            innerTip.lineTo(13.0f, 4.8f);
            innerTip.lineTo(10.4f, 10.3f);
            innerTip.close();
            c.drawPath(innerTip, fg);

            c.drawRoundRect(new RectF(4.4f, 20.6f, 16.4f, 22.2f), 0.8f, 0.8f, fg);
            c.drawRect(new RectF(18.8f, 2.2f, 20.6f, 9.6f), fg);
            c.drawRect(new RectF(16.0f, 5.0f, 23.4f, 6.8f), fg);
        }

        private void drawPolyline(Canvas c, float[][] pts) {
            Path p = new Path();
            p.moveTo(pts[0][0], pts[0][1]);
            for (int i = 1; i < pts.length; i++) {
                p.lineTo(pts[i][0], pts[i][1]);
            }
            c.drawPath(p, stroke);
        }

        private void drawRoundedCornerPath(Canvas c, float[][] pts, float r) {
            if (pts.length < 2) return;
            Path p = new Path();
            p.moveTo(pts[0][0], pts[0][1]);
            for (int i = 1; i < pts.length - 1; i++) {
                float px = pts[i - 1][0], py = pts[i - 1][1];
                float cx = pts[i][0], cy = pts[i][1];
                float nx = pts[i + 1][0], ny = pts[i + 1][1];
                float dx1 = px - cx, dy1 = py - cy;
                float len1 = (float) Math.hypot(dx1, dy1);
                float dx2 = nx - cx, dy2 = ny - cy;
                float len2 = (float) Math.hypot(dx2, dy2);
                float cr = Math.min(r, Math.min(len1, len2) * 0.45f);
                if (len1 > 0 && len2 > 0) {
                    p.lineTo(cx + dx1 / len1 * cr, cy + dy1 / len1 * cr);
                    p.quadTo(cx, cy, cx + dx2 / len2 * cr, cy + dy2 / len2 * cr);
                } else {
                    p.lineTo(cx, cy);
                }
            }
            p.lineTo(pts[pts.length - 1][0], pts[pts.length - 1][1]);
            c.drawPath(p, stroke);
        }

        @Override
        public void setAlpha(int alpha) {
            stroke.setAlpha(alpha);
            fill.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            stroke.setColorFilter(cf);
            fill.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Tab switcher counter icon drawn on the exact same 24x24 optical grid and 1.85px stroke weight
     * as every other vector icon in Icons.java, so it matches Home / uBlock / + / Downloads / Menu
     * with identical stroke thickness and optical dimensions.
     */
    private static final class TabCountDrawable extends Drawable {
        private static final float STROKE_W = 1.85f;
        private final String label;
        private final int sizePx;
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

        TabCountDrawable(int count, int sizePx, int color) {
            this.label = count > 99 ? "99" : String.valueOf(Math.max(1, count));
            this.sizePx = Math.max(1, sizePx);

            this.stroke.setStyle(Paint.Style.STROKE);
            this.stroke.setStrokeCap(Paint.Cap.ROUND);
            this.stroke.setStrokeJoin(Paint.Join.ROUND);
            this.stroke.setStrokeWidth(STROKE_W);
            this.stroke.setColor(color);

            this.text.setStyle(Paint.Style.FILL);
            this.text.setColor(color);
            this.text.setTextAlign(Paint.Align.CENTER);
            this.text.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));
            this.text.setTextSize(this.label.length() >= 2 ? 9.0f : 10.6f);
        }

        @Override
        public int getIntrinsicWidth() {
            return sizePx;
        }

        @Override
        public int getIntrinsicHeight() {
            return sizePx;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width() > 0 ? b.width() : sizePx;
            float h = b.height() > 0 ? b.height() : sizePx;
            float s = Math.min(w, h) / 24.0f;
            float ox = b.left + (w - 24.0f * s) * 0.5f;
            float oy = b.top + (h - 24.0f * s) * 0.5f;

            c.save();
            c.translate(ox, oy);
            c.scale(s, s);

            // Exact optical match (3.8..20.2) & 1.85px stroke matching +, Home, uBlock, Download, Menu
            c.drawRoundRect(new RectF(3.8f, 3.8f, 20.2f, 20.2f), 3.8f, 3.8f, stroke);

            Paint.FontMetrics fm = text.getFontMetrics();
            float baselineY = 12.0f - (fm.ascent + fm.descent) * 0.5f;
            c.drawText(label, 12.0f, baselineY, text);

            c.restore();
        }

        @Override
        public void setAlpha(int alpha) {
            stroke.setAlpha(alpha);
            text.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            stroke.setColorFilter(cf);
            text.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    /**
     * Crisp vector brand logos for all supported search engines on a 24x24 optical grid.
     * Supports Google, DuckDuckGo, Brave, Bing, Startpage, Yandex, Yahoo, and Ecosia.
     */
    private static final class SearchEngineLogoDrawable extends Drawable {
        private final String engine;
        private final int sizePx;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);

        SearchEngineLogoDrawable(String engineName, int sizePx) {
            this.engine = engineName != null ? engineName : "Google";
            this.sizePx = Math.max(1, sizePx);
            this.paint.setStyle(Paint.Style.FILL);
            this.stroke.setStyle(Paint.Style.STROKE);
            this.stroke.setStrokeCap(Paint.Cap.ROUND);
            this.stroke.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public int getIntrinsicWidth() {
            return sizePx;
        }

        @Override
        public int getIntrinsicHeight() {
            return sizePx;
        }

        @Override
        public void draw(Canvas c) {
            Rect b = getBounds();
            float w = b.width() > 0 ? b.width() : sizePx;
            float h = b.height() > 0 ? b.height() : sizePx;
            float s = Math.min(w, h) / 24.0f;
            float ox = b.left + (w - 24.0f * s) * 0.5f;
            float oy = b.top + (h - 24.0f * s) * 0.5f;

            c.save();
            c.translate(ox, oy);
            c.scale(s, s);

            switch (engine) {
                case "DuckDuckGo":
                    drawDuckDuckGo(c);
                    break;
                case "Brave":
                    drawBrave(c);
                    break;
                case "Bing":
                    drawBing(c);
                    break;
                case "Startpage":
                    drawStartpage(c);
                    break;
                case "Yandex":
                    drawYandex(c);
                    break;
                case "Yahoo":
                    drawYahoo(c);
                    break;
                case "Ecosia":
                    drawEcosia(c);
                    break;
                default:
                    drawGoogle(c);
                    break;
            }

            c.restore();
        }

        private void drawGoogle(Canvas c) {
            // Crisp circular white badge with subtle border for visibility on both AMOLED & Light themes
            paint.setColor(Color.WHITE);
            c.drawCircle(12f, 12f, 11.2f, paint);
            stroke.setColor(Color.argb(38, 0, 0, 0));
            stroke.setStrokeWidth(0.75f);
            c.drawCircle(12f, 12f, 10.9f, stroke);

            // Authentic 4-color Google G arcs
            RectF arc = new RectF(6.2f, 6.2f, 17.8f, 17.8f);
            stroke.setStrokeCap(Paint.Cap.BUTT);
            stroke.setStrokeWidth(2.75f);

            // Red top arc
            stroke.setColor(Color.parseColor("#EA4335"));
            c.drawArc(arc, -142f, 100f, false, stroke);

            // Yellow left arc
            stroke.setColor(Color.parseColor("#FBBC05"));
            c.drawArc(arc, 142f, 78f, false, stroke);

            // Green bottom arc
            stroke.setColor(Color.parseColor("#34A853"));
            c.drawArc(arc, 38f, 106f, false, stroke);

            // Blue right-bottom arc
            stroke.setColor(Color.parseColor("#4285F4"));
            c.drawArc(arc, -4f, 44f, false, stroke);

            // Blue horizontal crossbar of G
            paint.setColor(Color.parseColor("#4285F4"));
            c.drawRoundRect(new RectF(12.0f, 10.75f, 19.15f, 13.35f), 0.7f, 0.7f, paint);
            stroke.setStrokeCap(Paint.Cap.ROUND);
        }

        private void drawDuckDuckGo(Canvas c) {
            // Iconic orange-red badge
            paint.setColor(Color.parseColor("#DE5833"));
            c.drawCircle(12f, 12f, 11.2f, paint);

            // White duck head & neck silhouette
            paint.setColor(Color.WHITE);
            c.drawCircle(11.6f, 9.8f, 4.4f, paint);
            Path neck = new Path();
            neck.moveTo(8.0f, 11.2f);
            neck.quadTo(7.4f, 16.5f, 8.6f, 20.6f);
            neck.lineTo(15.6f, 20.6f);
            neck.quadTo(15.2f, 16.2f, 14.5f, 12.6f);
            neck.close();
            c.drawPath(neck, paint);

            // Tuft on head
            Path tuft = new Path();
            tuft.moveTo(9.8f, 6.2f);
            tuft.quadTo(11.0f, 3.6f, 13.2f, 5.4f);
            tuft.quadTo(11.6f, 5.4f, 11.2f, 6.4f);
            tuft.close();
            c.drawPath(tuft, paint);

            // Golden-orange duck bill
            paint.setColor(Color.parseColor("#F5B82E"));
            Path bill = new Path();
            bill.moveTo(13.6f, 9.7f);
            bill.quadTo(18.6f, 9.5f, 19.0f, 11.1f);
            bill.quadTo(18.5f, 12.9f, 13.8f, 12.6f);
            bill.close();
            c.drawPath(bill, paint);

            // Friendly dark eye
            paint.setColor(Color.parseColor("#1E242B"));
            c.drawCircle(12.2f, 8.9f, 0.85f, paint);
            paint.setColor(Color.WHITE);
            c.drawCircle(12.45f, 8.65f, 0.25f, paint);

            // Signature green bowtie
            paint.setColor(Color.parseColor("#65BC46"));
            Path bowL = new Path();
            bowL.moveTo(12.0f, 17.5f);
            bowL.lineTo(9.0f, 15.8f);
            bowL.lineTo(9.0f, 19.2f);
            bowL.close();
            c.drawPath(bowL, paint);

            Path bowR = new Path();
            bowR.moveTo(12.0f, 17.5f);
            bowR.lineTo(15.0f, 15.8f);
            bowR.lineTo(15.0f, 19.2f);
            bowR.close();
            c.drawPath(bowR, paint);
            c.drawCircle(12.0f, 17.5f, 1.0f, paint);
        }

        private void drawBrave(Canvas c) {
            // Vivid Brave orange-red circle
            paint.setColor(Color.parseColor("#FB542B"));
            c.drawCircle(12f, 12f, 11.2f, paint);

            // Stylized white lion shield
            paint.setColor(Color.WHITE);
            Path mane = new Path();
            mane.moveTo(12.0f, 4.6f);
            mane.lineTo(15.8f, 5.5f);
            mane.lineTo(17.8f, 7.6f);
            mane.lineTo(16.9f, 11.8f);
            mane.lineTo(15.6f, 16.4f);
            mane.lineTo(12.0f, 19.2f);
            mane.lineTo(8.4f, 16.4f);
            mane.lineTo(7.1f, 11.8f);
            mane.lineTo(6.2f, 7.6f);
            mane.lineTo(8.2f, 5.5f);
            mane.close();
            c.drawPath(mane, paint);

            // Geometric orange brow & nose cutouts
            paint.setColor(Color.parseColor("#E32400"));
            Path nose = new Path();
            nose.moveTo(12.0f, 14.9f);
            nose.lineTo(10.4f, 13.0f);
            nose.lineTo(13.6f, 13.0f);
            nose.close();
            c.drawPath(nose, paint);

            stroke.setColor(Color.parseColor("#E32400"));
            stroke.setStrokeWidth(1.35f);
            c.drawLine(8.6f, 9.8f, 10.6f, 10.7f, stroke);
            c.drawLine(15.4f, 9.8f, 13.4f, 10.7f, stroke);
            c.drawLine(10.3f, 16.3f, 12.0f, 17.1f, stroke);
            c.drawLine(13.7f, 16.3f, 12.0f, 17.1f, stroke);
        }

        private void drawBing(Canvas c) {
            // Modern Microsoft Bing teal-blue circle
            paint.setColor(Color.parseColor("#008373"));
            c.drawCircle(12f, 12f, 11.2f, paint);

            // Stylized ribbon 'b' mark
            paint.setColor(Color.WHITE);
            Path stem = new Path();
            stem.moveTo(8.4f, 5.4f);
            stem.lineTo(11.1f, 6.5f);
            stem.lineTo(11.1f, 15.0f);
            stem.lineTo(15.2f, 12.6f);
            stem.lineTo(13.2f, 11.6f);
            stem.lineTo(12.2f, 9.3f);
            stem.lineTo(17.6f, 11.2f);
            stem.lineTo(17.6f, 14.3f);
            stem.lineTo(11.1f, 18.4f);
            stem.lineTo(8.4f, 16.9f);
            stem.close();
            c.drawPath(stem, paint);
        }

        private void drawStartpage(Canvas c) {
            // Startpage royal indigo-blue badge
            paint.setColor(Color.parseColor("#6573FF"));
            c.drawCircle(12f, 12f, 11.2f, paint);

            // Crisp magnifier ring + handle
            stroke.setColor(Color.WHITE);
            stroke.setStrokeWidth(2.2f);
            c.drawCircle(10.7f, 10.7f, 4.3f, stroke);
            c.drawLine(14.1f, 14.1f, 17.5f, 17.5f, stroke);

            // Privacy spark dot inside lens
            paint.setColor(Color.parseColor("#7CF4FF"));
            c.drawCircle(10.7f, 10.7f, 1.55f, paint);
        }

        private void drawYandex(Canvas c) {
            // Yandex bright red badge
            paint.setColor(Color.parseColor("#FC3F1D"));
            c.drawCircle(12f, 12f, 11.2f, paint);

            // Clean geometric white Y mark
            stroke.setColor(Color.WHITE);
            stroke.setStrokeWidth(2.55f);
            c.drawLine(8.0f, 6.4f, 12.0f, 12.2f, stroke);
            c.drawLine(16.0f, 6.4f, 12.0f, 12.2f, stroke);
            c.drawLine(12.0f, 12.2f, 12.0f, 18.0f, stroke);
        }

        private void drawYahoo(Canvas c) {
            // Yahoo signature royal purple badge
            paint.setColor(Color.parseColor("#6001D2"));
            c.drawCircle(12f, 12f, 11.2f, paint);

            // Bold italic 'y' + tilted '!'
            stroke.setColor(Color.WHITE);
            stroke.setStrokeWidth(2.2f);
            c.drawLine(6.4f, 8.2f, 9.6f, 13.6f, stroke);
            c.drawLine(12.8f, 8.2f, 8.4f, 17.6f, stroke);

            // Tilted exclamation mark
            stroke.setStrokeWidth(2.3f);
            c.drawLine(16.9f, 7.0f, 15.7f, 12.6f, stroke);
            paint.setColor(Color.WHITE);
            c.drawCircle(15.1f, 15.8f, 1.35f, paint);
        }

        private void drawEcosia(Canvas c) {
            // Ecosia forest green badge
            paint.setColor(Color.parseColor("#008055"));
            c.drawCircle(12f, 12f, 11.2f, paint);

            // Crisp botanical leaf silhouette
            paint.setColor(Color.WHITE);
            Path leaf = new Path();
            leaf.moveTo(17.4f, 6.6f);
            leaf.cubicTo(11.6f, 6.4f, 7.2f, 9.6f, 7.2f, 15.2f);
            leaf.cubicTo(7.2f, 16.0f, 7.5f, 16.6f, 8.0f, 17.0f);
            leaf.cubicTo(13.6f, 17.0f, 17.6f, 13.4f, 17.4f, 6.6f);
            leaf.close();
            c.drawPath(leaf, paint);

            // Leaf center vein & stem
            stroke.setColor(Color.parseColor("#008055"));
            stroke.setStrokeWidth(1.45f);
            c.drawLine(8.6f, 15.8f, 14.4f, 10.0f, stroke);
            stroke.setColor(Color.WHITE);
            stroke.setStrokeWidth(1.65f);
            c.drawLine(6.4f, 18.0f, 8.6f, 15.8f, stroke);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            stroke.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter cf) {
            paint.setColorFilter(cf);
            stroke.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
