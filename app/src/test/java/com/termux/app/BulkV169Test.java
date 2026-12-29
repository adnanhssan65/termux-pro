package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * v169 batch (RELEASE HOLD):
 *  1. Gallery folders screen se Show More Options row khatam.
 *  2. Setting EK hi hai har jagah (showSettings) — Wallpaper/
 *     Video alag popup nahi. Duplicate Add ke baad project
 *     select wali Stage screen par hai, setting me nahi.
 *     Stage par sirf Duplicate hai, Preview Added Images nahi.
 *  3. Video picker grid me image jaisa gear + Add Mode
 *     (Manual/Auto Copy/Move) video par bhi lagta hai.
 *  4. Select Design drag smooth (gap, overlap nahi), side
 *     image icon khatam, DP image click = preview.
 *  5. Gear popup me Show More Options heading khatam —
 *     Duplicate/Preview seedha rows.
 *  6. Static Mode har jagah UI se khatam; Mockup Mode sirf
 *     TikTok/Threads, purani STATIC pref TikTok par.
 *  7. Gallery folders list par gear NAHI; gear folder khulne
 *     ke baad grid screen par (image + video dono), video
 *     gear me sab option: HD/Size/Copy-Move/Live/Sound.
 */
public class BulkV169Test {

    private static String read(String rel) throws Exception {
        File dir = new File(System.getProperty("user.dir"));
        while (dir != null && !new File(dir, rel).isFile()) {
            dir = dir.getParentFile();
        }
        assertTrue("source nahi mila: " + rel, dir != null);
        return new String(Files.readAllBytes(
            new File(dir, rel).toPath()), StandardCharsets.UTF_8);
    }

    private static final String BASE = "app/src/main/java/com/termux/app/";

    @Test
    public void galleryFoldersNoShowMoreOptions() throws Exception {
        String gal = read(BASE + "BulkGalleryActivity.java");
        assertFalse(gal.contains("showMoreRow"));
        assertFalse(gal.contains("sShowMoreOptions"));
        assertFalse(gal.contains("BulkDuplicatesActivity.class"));
        assertFalse(gal.contains("BulkPreviewActivity.class"));
        // Folders list waisi hi: All Images/Videos pehli row
        assertTrue(gal.contains("BulkStrings.ALL_IMAGES"));
        assertTrue(gal.contains("folderRow(b.ids, b.name, b.count, b.coverId)"));
    }

    @Test
    public void oneSettingsEverywhereDuplicateOnStageScreen() throws Exception {
        String rh = read(BASE + "BulkRunHelper.java");
        // Ek hi Settings popup; purana alag Live/Wallpaper/Video
        // popup khatam, Duplicate/Preview setting ke andar nahi
        assertTrue(rh.contains("public static void showSettings("));
        assertFalse(rh.contains("showLiveSettings"));
        assertFalse(rh.contains("Wallpaper Settings"));
        assertFalse(rh.contains("Video Settings"));
        int gear = rh.indexOf("public static void showSettings(");
        String dialog = rh.substring(gear,
            rh.indexOf("private static void refreshModeGroup", gear));
        assertFalse(dialog.contains("BulkStrings.DUPLICATE_CHECK"));
        assertFalse(dialog.contains("BulkDuplicatesActivity.class"));
        assertFalse(dialog.contains("BulkStrings.PREVIEW_ADDED"));
        // Pehli wali setting sab ek me: Add Mode + Answer Mode
        // + HD/Size + LIVE + Mockup TikTok/Threads + Sound
        assertTrue(dialog.contains("BulkStrings.ADD_MODE"));
        assertTrue(dialog.contains("BulkStrings.ANSWER_MODE"));
        assertTrue(dialog.contains("BulkStrings.HD_OPTION"));
        assertTrue(dialog.contains("BulkStrings.CROP_OPTION"));
        assertTrue(dialog.contains("refreshLiveSection(videoGroup, a);"));
        assertTrue(rh.contains("THREADS_MODE_OPTION"));
        // Run Settings bhi wohi ek Settings hai
        assertTrue(rh.contains("showSettings(a, onDismiss, null);"));
        // Gallery gear (image + video) bhi wohi ek Settings
        String gal = read(BASE + "BulkGalleryActivity.java");
        assertTrue(gal.contains("BulkRunHelper.showSettings(this,"));
        assertFalse(gal.contains("addChoiceRow"));
        // Duplicate Add ke baad project select wali Stage screen
        // par (Drop Box ke neeche); Wallpaper/Live pill screen
        // par hai (v180 preview pass), Settings me double nahi;
        // Stage gear bhi wohi ek Settings kholta hai
        String stage = read(BASE + "BulkStageActivity.java");
        assertTrue(stage.contains("body.addView(duplicateRow(), panelLp(12));"));
        assertTrue(stage.contains("BulkStrings.DUPLICATE_CHECK"));
        assertTrue(stage.contains("BulkDuplicatesActivity.class"));
        assertTrue(stage.contains("BulkDuplicatesStore.count(this)"));
        assertFalse(stage.contains("previewAddedRow"));
        assertFalse(stage.contains("BulkStrings.PREVIEW_ADDED"));
        assertTrue(stage.contains("livePillRow(this, null)"));
        assertTrue(stage.contains(
            "v -> BulkRunHelper.showSettings(this, null, null)"));
        assertFalse(stage.contains("showLiveSettings"));
    }

    @Test
    public void videoPickerGearAndAddModeLikeImages() throws Exception {
        String gal = read(BASE + "BulkGalleryActivity.java");
        // Video grid header me theme button nahi, image jaisa gear
        assertFalse(gal.contains("mVideoMode ? BulkTheme.themeButton(this)"));
        assertTrue(gal.contains("gearButton(), v -> onBackPressed()));"));
        // Add dabane par video ke liye alag hamesha-COPY rasta nahi:
        // wohi Add Mode preset / Manual Copy-Move popup
        int add = gal.indexOf("private void onAddPressed()");
        assertTrue(add >= 0);
        String body = gal.substring(add,
            gal.indexOf("private void doConfirm", add));
        assertFalse(body.contains("mVideoMode"));
        assertTrue(body.contains("BulkGalleryState.resolveMode(mAddChoice)"));
        assertTrue(body.contains("showCopyMovePopup()"));
        // Manual popup ka title video par Videos wala
        assertTrue(gal.contains("BulkStrings.ADD_N_VIDEOS"));
        assertEquals("Add %1$d Videos",
            BulkStrings.get(BulkStrings.ADD_N_VIDEOS, false));
        // Gear = EK hi Settings (image + video dono wohi popup);
        // Add Mode teen choices + HD/Size + LIVE sab usi me hain
        int gear = gal.indexOf("private void showAddModeMenu()");
        String menu = gal.substring(gear,
            gal.indexOf("private void gridChip", gear));
        assertTrue(menu.contains("BulkRunHelper.showSettings(this,"));
        assertTrue(menu.contains("BulkStrings.SORT_SECTION"));
        assertTrue(menu.contains("BulkStrings.GRID_SECTION"));
        String rh0 = read(BASE + "BulkRunHelper.java");
        assertTrue(rh0.contains("BulkGalleryState.CHOICE_MANUAL"));
        assertTrue(rh0.contains("BulkGalleryState.CHOICE_AUTO_COPY"));
        assertTrue(rh0.contains("BulkGalleryState.CHOICE_AUTO_MOVE"));
        assertTrue(rh0.contains("BulkRunSettings.setHdAnswer(a, false)"));
        assertTrue(rh0.contains("BulkRunSettings.setSizeAnswer(a, true)"));
        String rh = read(BASE + "BulkRunHelper.java");
        int live = rh.indexOf("public static void refreshLiveSection");
        assertTrue(live >= 0);
        String liveBody = rh.substring(live,
            rh.indexOf("public static LinearLayout livePillRow", live));
        // Settings LIVE me sirf Mockup + Sound; Wallpaper|Live
        // pill screen par hai, BOTH option gaya (wapas nahi)
        assertFalse(liveBody.contains("BulkStrings.WALLPAPER_PILL"));
        assertFalse(liveBody.contains("BulkStrings.LIVE_WALLPAPER_PILL"));
        assertFalse(liveBody.contains("BulkStrings.BOTH_OPTION"));
        String pillBody = rh.substring(
            rh.indexOf("public static LinearLayout livePillRow"),
            rh.indexOf("private static void refreshSettingsSize", live));
        assertTrue(pillBody.contains("BulkStrings.WALLPAPER_PILL"));
        assertTrue(pillBody.contains("BulkStrings.LIVE_WALLPAPER_PILL"));
        assertFalse(pillBody.contains("BulkStrings.BOTH_OPTION"));
        assertTrue(liveBody.contains("BulkStrings.MOCKUP_MODE"));
        assertTrue(liveBody.contains("TIKTOK_MODE_OPTION"));
        assertTrue(liveBody.contains("THREADS_MODE_OPTION"));
        assertTrue(liveBody.contains("BulkStrings.SOUND"));
        assertTrue(liveBody.contains("setMockupSound(a, !soundOn)"));
        // Size choice runner tak .mockup_size file me jati hai
        assertTrue(rh.contains("\".mockup_size\""));
        assertTrue(rh.contains("sizeCrop ? \"CROP\" : \"ORIGINAL\""));
        assertTrue(rh.contains("BulkRunSettings.sizeAnswer(a)"));
        // Move intent Stage tak video ke sath bhi jata hai
        assertTrue(gal.contains(
            "data.putExtra(EXTRA_MOVE, mode == BulkGalleryState.MODE_MOVE)"));
        assertTrue(gal.contains("data.putExtra(EXTRA_VIDEO, mVideoMode)"));
    }

    @Test
    public void selectDesignSmoothDragAndDpPreview() throws Exception {
        String stage = read(BASE + "BulkStageActivity.java");
        int row = stage.indexOf("private View pickerRow(");
        assertTrue(row >= 0);
        String body = stage.substring(row,
            stage.indexOf("// ------------------------------------------------------------ Drop Box", row));
        // Side gol image icon khatam
        assertFalse(body.contains("iconCircle"));
        assertFalse(body.contains("R.drawable.ic_bulk_image"));
        // DP image par click = bara preview, row tap = select
        assertTrue(body.contains("dp.setOnClickListener"));
        assertTrue(body.contains("BulkPreviewUi.showPopup(this, p, true,"));
        assertTrue(body.contains(
            "row.setOnClickListener(v -> selectProjectFromPicker(p))"));
        // Smooth drag: section had, gap shift animation, commit
        assertTrue(stage.contains("shiftPickerRowsForDrag()"));
        assertTrue(stage.contains("v.animate().translationY(ty).setDuration(160)"));
        assertTrue(stage.contains("mDragTargetIndex"));
        assertTrue(stage.contains(
            "dropPickerDragged(number, section, from, target)"));
        // Purana overlap wala centerY drop khatam
        assertFalse(stage.contains("insertionIndex(centers, centerY)"));
    }

    @Test
    public void staticModeGoneEverywhereOldPrefFallsToTikTok() throws Exception {
        // Purani STATIC pref TikTok default par; Threads waisa hi
        assertEquals(BulkRunSettings.MOCKUP_TIKTOK,
            BulkRunSettings.normalizeMockupMode("STATIC"));
        assertEquals(BulkRunSettings.MOCKUP_THREADS,
            BulkRunSettings.normalizeMockupMode("THREADS"));
        assertEquals(BulkRunSettings.MOCKUP_TIKTOK,
            BulkRunSettings.normalizeMockupMode("TIKTOK"));
        // UI/code me Static kahin nahi: RunHelper (Run Settings +
        // gear popup + List Settings shared section), Dashboard,
        // Gallery, Strings, RunSettings
        String[] files = {"BulkRunHelper.java", "BulkDashboardActivity.java",
            "BulkGalleryActivity.java", "BulkStrings.java",
            "BulkRunSettings.java", "BulkStageActivity.java"};
        for (String f : files) {
            String src = read(BASE + f);
            assertFalse(f, src.contains("STATIC_MODE_OPTION"));
            assertFalse(f, src.contains("MOCKUP_STATIC"));
            assertFalse(f, src.contains("\"Static Mode\""));
            assertFalse(f, src.contains("TikTok/Threads/Static"));
        }
        // Runner ko jaane wali value normalize se guzarti hai
        String rh = read(BASE + "BulkRunHelper.java");
        assertTrue(rh.contains("normalizeMockupMode(mockupMode)"));
    }

    @Test
    public void foldersListNoGearGridHasGear() throws Exception {
        String gal = read(BASE + "BulkGalleryActivity.java");
        // Folders list header me gear nahi (sirf Video/Image
        // Picker chip + system picker folder button)
        int header = gal.indexOf("private View folderListHeader()");
        assertTrue(header >= 0);
        String headerBody = gal.substring(header,
            gal.indexOf("private View pickerToggleChip()", header));
        assertFalse(headerBody.contains("ic_bulk_gear"));
        assertFalse(headerBody.contains("gearButton"));
        assertFalse(headerBody.contains("showAddModeMenu"));
        assertTrue(headerBody.contains("pickerToggleChip()"));
        assertTrue(headerBody.contains("systemPickerFolderButton()"));
        // Folder khulne ke baad grid screen par gear upar —
        // image or video dono par ek hi gearButton
        int grid = gal.indexOf("private void buildGridUi()");
        assertTrue(grid >= 0);
        String gridBody = gal.substring(grid,
            gal.indexOf("private View buildToolbarBlock()", grid));
        assertTrue(gridBody.contains("gearButton(), v -> onBackPressed()));"));
        assertFalse(gridBody.contains("themeButton"));
        // Gear wohi complete setting menu kholta hai
        assertTrue(gal.contains(
            "return BulkTheme.circleButton(this, R.drawable.ic_bulk_gear, 34,\n"
            + "            v -> showAddModeMenu());"));
    }
}
