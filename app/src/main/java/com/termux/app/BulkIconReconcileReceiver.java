package com.termux.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * v163: app update ke foran baad (MY_PACKAGE_REPLACED) launcher
 * aliases ko mojooda selection par dobara laga deta hai.
 *
 * Zaroorat is liye pari: v163 me purane "glyph" (Bulk Mockup) or
 * "light" (Mockup Studio) aliases manifest se khatam ho gaye. Jis
 * install ne wahi select kiye hue thay, upgrade ke baad us ka
 * enabled alias gayab ho jata or Termux Mod alias purani DISABLED
 * state me reh jata — launcher se icon hi gayab ho sakta tha.
 * iconChoice() purani value ko sanitize karke Termux Mod deta
 * hai, or ye receiver usi ko enable kar deta hai — user ko app
 * kholne ki bhi zaroorat nahi parti.
 */
public class BulkIconReconcileReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null
            || !Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) {
            return;
        }
        BulkControlPanelActivity.applyIconAliases(context,
            BulkPanelSettings.iconChoice(context));
    }
}
