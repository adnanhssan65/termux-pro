package com.termux.app;

import android.app.Notification;
import android.content.Context;
import android.graphics.BitmapFactory;

import com.termux.R;

/**
 * v168 — foreground notification par Mock Studio naam/logo.
 * Purana Termux naam or >_ logo notification me nahi ayega.
 * Small icon Mock Studio foreground (M wali pehchan), large
 * icon poora Mock Studio logo, rang logo wala purple.
 */
public final class BulkNotificationBrand {

    public static final String NAME = "Mock Studio";
    public static final String CHANNEL_NAME = "Mock Studio App";
    public static final int COLOR = 0xFF7C3AED;

    private BulkNotificationBrand() {}

    public static void apply(Context ctx, Notification.Builder builder) {
        if (builder == null) return;
        builder.setSmallIcon(R.mipmap.ic_launcher_mockstudio_foreground);
        builder.setColor(COLOR);
        try {
            builder.setLargeIcon(BitmapFactory.decodeResource(
                ctx.getResources(), R.mipmap.ic_launcher_mockstudio));
        } catch (Exception ignored) {}
    }
}
