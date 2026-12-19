package com.termux.app;

import android.app.Notification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import com.termux.R;

/**
 * v168 — notification naam/logo identity ke sath.
 * Default Mock Studio hai; Control Panel se identity (naam/logo)
 * change ho to notification par bhi wahi naam/logo ayega.
 */
public final class BulkNotificationBrand {

    public static final String DEFAULT_NAME = "Mock Studio";
    public static final int COLOR = 0xFF7C3AED;

    private BulkNotificationBrand() {}

    public static String name(Context ctx) {
        try {
            String n = BulkStrings.t(ctx, BulkStrings.iconNameKey(
                BulkPanelSettings.iconChoice(ctx)));
            if (n != null && !n.trim().isEmpty()) return n;
        } catch (Exception ignored) {}
        return DEFAULT_NAME;
    }

    public static String channelName(Context ctx) {
        return name(ctx) + " App";
    }

    public static int smallIconRes(String iconId) {
        if (BulkPanelSettings.ICON_WALLFRAME.equals(iconId))
            return R.mipmap.ic_launcher_wallframe_foreground;
        if (BulkPanelSettings.ICON_FRAMELAB.equals(iconId))
            return R.mipmap.ic_launcher_framelab_foreground;
        if (BulkPanelSettings.ICON_TILE.equals(iconId))
            return R.mipmap.ic_launcher_foreground;
        if (BulkPanelSettings.ICON_PRO.equals(iconId))
            return R.mipmap.ic_launcher_pro_foreground;
        if (BulkPanelSettings.ICON_MEHAR.equals(iconId))
            return R.mipmap.ic_launcher_mehar_foreground;
        if (BulkPanelSettings.ICON_ADNANX.equals(iconId))
            return R.mipmap.ic_launcher_adnanx_foreground;
        return R.mipmap.ic_launcher_mockstudio_foreground;
    }

    public static int largeIconRes(String iconId) {
        if (BulkPanelSettings.ICON_WALLFRAME.equals(iconId))
            return R.mipmap.ic_launcher_wallframe;
        if (BulkPanelSettings.ICON_FRAMELAB.equals(iconId))
            return R.mipmap.ic_launcher_framelab;
        if (BulkPanelSettings.ICON_TILE.equals(iconId))
            return R.mipmap.ic_launcher;
        if (BulkPanelSettings.ICON_PRO.equals(iconId))
            return R.mipmap.ic_launcher_pro;
        if (BulkPanelSettings.ICON_MEHAR.equals(iconId))
            return R.mipmap.ic_launcher_mehar;
        if (BulkPanelSettings.ICON_ADNANX.equals(iconId))
            return R.mipmap.ic_launcher_adnanx;
        return R.mipmap.ic_launcher_mockstudio;
    }

    public static void apply(Context ctx, Notification.Builder builder) {
        if (builder == null) return;
        String id = BulkPanelSettings.DEFAULT_ICON;
        try { id = BulkPanelSettings.iconChoice(ctx); } catch (Exception ignored) {}
        builder.setSmallIcon(smallIconRes(id));
        builder.setColor(COLOR);
        try {
            Bitmap custom = BulkPanelSettings.loadLogo(ctx);
            if (custom != null) builder.setLargeIcon(custom);
            else builder.setLargeIcon(BitmapFactory.decodeResource(
                ctx.getResources(), largeIconRes(id)));
        } catch (Exception ignored) {}
    }
}
