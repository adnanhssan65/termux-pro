package com.termux.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * v163: app update ke foran baad (MY_PACKAGE_REPLACED) teen kaam:
 *  1. One-time migration — selection Wall Frame par reset (owner
 *     ka hukm: app ka chehra ab Wall Frame hai; flag lagne ke
 *     baad dobara kabhi reset nahi hoti).
 *  2. Launcher aliases ko mojooda selection par dobara lagana.
 *  3. One-time preview safai — bundled projects (1..24) ki
 *     template-bani saved previews delete (flag-guarded), taake
 *     har project ki asal preview dikhe.
 *
 * (2) ki zaroorat is liye bhi hai: v163 me purane "glyph"
 * (Bulk Mockup) or "light" (Mockup Studio) aliases manifest se
 * khatam ho gaye. Jis install ne wahi select kiye hue thay,
 * upgrade ke baad us ka enabled alias gayab ho jata or baqi
 * aliases purani DISABLED state me reh jate — launcher se icon
 * hi gayab ho sakta tha. Ye receiver user ke app kholne se
 * pehle hi durust alias enable kar deta hai.
 */
public class BulkIconReconcileReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null
            || !Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            return;
        }
        BulkPanelSettings.applyV163IconMigration(context);
        BulkControlPanelActivity.applyIconAliases(context,
            BulkPanelSettings.iconChoice(context));
        if (BulkPanelSettings.shouldRunV163PreviewCleanup(
                BulkPanelSettings.v163PreviewCleanupDone(context))) {
            BulkPreviewUi.clearSavedPreviewsForBundled(context);
            BulkPanelSettings.markV163PreviewCleanupDone(context);
        }
    }
}
