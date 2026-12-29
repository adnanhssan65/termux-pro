package com.termux.app;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** v173: hold full-screen preview + scroll-handle hold scroll. */
public class BulkV173Test {

    private static String read(String rel) throws Exception {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, rel).isFile()) dir = dir.getParentFile();
        assertTrue("source nahi mila: " + rel, dir != null);
        return new String(Files.readAllBytes(new File(dir, rel).toPath()),
            StandardCharsets.UTF_8);
    }

    private static final String BASE = "app/src/main/java/com/termux/app/";

    @Test
    public void galleryWiresHoldPreviewAndSelectionSurvives() throws Exception {
        String src = read(BASE + "BulkGalleryActivity.java");
        assertTrue(src.contains("BulkMediaPreview.show"));
        assertTrue(src.contains("HOLD_PREVIEW_MS = 600L"));
        assertTrue(src.contains("mHoldPendingRange"));
        // Eye/play click wala tareeqa khatam
        assertFalse(src.contains("isPreviewTap"));
        // v180: eye sirf More > Details row me hai, preview tap nahi
        assertTrue(src.contains("moreRow(R.drawable.ic_bulk_eye"));
        // Aam tap ab bhi selection toggle hai
        assertTrue(src.contains("toggle(position);"));
    }

    @Test
    public void mediaPreviewHasPauseAndSeek() throws Exception {
        String src = read(BASE + "BulkMediaPreview.java");
        assertTrue(src.contains("VideoView"));
        assertTrue(src.contains("SeekBar"));
        assertTrue(src.contains("pause()"));
        assertTrue(src.contains("R.drawable.ic_bulk_back"));
        assertTrue(src.contains("dialog.setCancelable(true)"));
        assertFalse(src.contains("BulkTheme.lockDialog(dialog)"));
        // Back sirf preview band kare: home/finish nahi, selection clear nahi
        assertTrue(src.contains("KEYCODE_BACK"));
        assertTrue(src.contains("dialog.dismiss()"));
        assertFalse(src.contains("finish()"));
        // Professional design: black full-screen, floating Back only,
        // koi close X / label text / toast nahi
        assertTrue(src.contains("root.setBackgroundColor(Color.BLACK)"));
        assertFalse(src.contains("ic_bulk_close"));
        assertFalse(src.contains("showToast"));
        assertFalse(src.contains("startActivity"));
    }

    @Test
    public void scrollHandleHoldScrolls() throws Exception {
        String src = read(BASE + "BulkScrollHandle.java");
        assertTrue(src.contains("holdScroll"));
    }
}
