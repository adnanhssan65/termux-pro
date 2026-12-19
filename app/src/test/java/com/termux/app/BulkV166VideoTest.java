package com.termux.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/**
 * Termux Mod v166 (video worker) — Video Picker (features A+B)
 * + Add project-select me favorites ordering:
 *  1. Add Wallpapers header: top-right pill ab "Video Picker"
 *     hai (wohi jagah/style jo System Picker pill ki thi);
 *     System Picker ab pill ke neeche, divider ke just upar gol
 *     folder-icon button par hai, behavior wohi purana.
 *  2. Video Picker -> All Videos + video folders (counts +
 *     cover), folder tap -> All Images jesi selection grid:
 *     N selected, Select All, Lock, Clear, Newest sort, 4x grid
 *     (cycle wohi), swipe/drag select, play gola + duration
 *     badge, selected = hari border + check, hara "Add Videos".
 *  3. Add Videos hamesha COPY hai or wohi Stage staging flow
 *     hai jo images ka hai (wohii duplicates hash, wohi commit
 *     destination <N>_wallpapers, filename/extension mehfooz);
 *     project select na ho to bhi images wala rawaiya (pehle
 *     staging). v128 wala video-skip sirf baghair-flag picks
 *     par lagta hai.
 *  4. Image query (v157 frozen, DATE_ADDED DESC, sirf {_ID})
 *     bilkul nahi badli — video query us se alag hai.
 *  5. Add project-select list BulkFavorites.applyOrder se
 *     tartib leti hai.
 */
public class BulkV166VideoTest {

    private static final String GALLERY =
        "app/src/main/java/com/termux/app/BulkGalleryActivity.java";
    private static final String STAGE =
        "app/src/main/java/com/termux/app/BulkStageActivity.java";
    private static final String STRINGS =
        "app/src/main/java/com/termux/app/BulkStrings.java";
    private static final String FAVORITES =
        "app/src/main/java/com/termux/app/BulkFavorites.java";
    private static final String VIDEO_ICON =
        "app/src/main/res/drawable/ic_bulk_video.xml";

    private static File findFile(String relative) {
        File dir = new File(System.getProperty("user.dir")).getAbsoluteFile();
        for (int i = 0; i < 8 && dir != null; i++) {
            File a = new File(dir, relative);
            if (a.isFile()) return a;
            File b = new File(dir, "bulk_mockup_fork/termux-app/" + relative);
            if (b.isFile()) return b;
            File c = new File(dir, "workspace/bulk_mockup_fork/termux-app/" + relative);
            if (c.isFile()) return c;
            dir = dir.getParentFile();
        }
        return null;
    }

    private static String findSource(String relative) throws Exception {
        File f = findFile(relative);
        if (f == null) return null;
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------ header (preview 1)

    @Test
    public void headerHasVideoPickerPillAndFolderButtonBelow() throws Exception {
        String g = findSource(GALLERY);
        assertNotNull(g);
        // Top-right pill ab Video Picker hai (purani System Picker
        // chip gayi), video mode me Image Picker ban jati hai
        assertTrue(g.contains("pickerToggleChip()"));
        assertFalse(g.contains("systemPickerChip"));
        assertTrue(g.contains("R.drawable.ic_bulk_video"));
        assertTrue(g.contains("BulkStrings.VIDEO_PICKER"));
        assertTrue(g.contains("BulkStrings.IMAGE_PICKER"));
        assertTrue(g.contains("switchMode(!mVideoMode)"));
        // Folder icon button pill ke neeche subtitle row me hai,
        // divider se pehle (subRow phir line), wohi system picker
        assertTrue(g.contains("systemPickerFolderButton()"));
        assertTrue(g.contains("R.drawable.ic_bulk_folder"));
        assertTrue(g.contains("box.setOnClickListener(v -> launchSystemPicker())"));
        int subRow = g.indexOf("wrap.addView(subRow)");
        int divider = g.indexOf("line.setBackground(BulkTheme.hLine(this))");
        assertTrue(subRow >= 0 && divider > subRow);
        // System picker behavior nahi badla: image/*, multiple
        assertTrue(g.contains("intent.setType(\"image/*\")"));
        assertTrue(g.contains("Intent.EXTRA_ALLOW_MULTIPLE, true"));
        // Video icon drawable mojood hai
        assertNotNull(findFile(VIDEO_ICON));
    }

    // ------------------------------------------------------------ video query alag, image query frozen

    @Test
    public void videoQuerySeparateAndImageQueryUntouched() throws Exception {
        String g = findSource(GALLERY);
        assertNotNull(g);
        // Video buckets + ids: MediaStore.Video, DATE_ADDED DESC
        assertTrue(g.contains("loadVideoBuckets()"));
        assertTrue(g.contains("loadVideoIds(String bucketId)"));
        assertTrue(g.contains("MediaStore.Video.Media.EXTERNAL_CONTENT_URI"));
        assertTrue(g.contains("MediaStore.Video.Media.DATE_ADDED + \" DESC\""));
        assertTrue(g.contains("MediaStore.Video.Media.BUCKET_ID"));
        assertTrue(g.contains("MediaStore.Video.Media.DURATION"));
        // Image query wohi v157-frozen shakal: sirf {_ID}, DATE_ADDED DESC
        assertTrue(g.contains("new String[]{MediaStore.Images.Media._ID},"));
        assertTrue(g.contains("MediaStore.Images.Media.DATE_ADDED + \" DESC\""));
        // loadIds video mode ko alag raste par bhejta hai
        assertTrue(g.contains("if (mVideoMode) return loadVideoIds(bucketId);"));
        // All Videos pehle, phir buckets; count video wala
        assertTrue(g.contains("BulkStrings.ALL_VIDEOS"));
        assertTrue(g.contains("BulkStrings.VIDEOS_COUNT"));
        assertTrue(g.contains("mVideoMode ? mVideoBuckets : mBuckets"));
    }

    // ------------------------------------------------------------ grid UX (preview 2)

    @Test
    public void videoGridMirrorsImageSelectionUx() throws Exception {
        String g = findSource(GALLERY);
        assertNotNull(g);
        // Wohi toolbar: selected count / Select All / Lock / Clear
        // / sort / grid — mushtarka code, video ke liye alag nahi
        assertTrue(g.contains("BulkStrings.SELECTED_COUNT"));
        assertTrue(g.contains("BulkStrings.SELECT_ALL"));
        assertTrue(g.contains("BulkStrings.LOCK"));
        assertTrue(g.contains("BulkStrings.CLEAR"));
        // Swipe/drag select wohi paint wala rasta
        assertTrue(g.contains("BulkGallerySelect.paintSelection"));
        assertTrue(g.contains("BulkStrings.VIDEO_SWIPE_TIP"));
        // Video grid factory 4x, apni persisted setting, cycle wohi
        assertTrue(g.contains("private int mVideoCols = 4;"));
        assertTrue(g.contains("gp.getInt(\"video_grid\", 4)"));
        assertTrue(g.contains("BulkGalleryState.nextColumns(cols())"));
        // Hara button "Add Videos"; subtitle project ke naam par
        assertTrue(g.contains("BulkStrings.ADD_VIDEOS"));
        assertTrue(g.contains("BulkStrings.VIDEO_GRID_SUBTITLE"));
        // Cell: play gola + duration badge + selected hari border
        assertTrue(g.contains("R.drawable.ic_bulk_play"));
        assertTrue(g.contains("formatDuration(d != null ? d : 0L)"));
        assertTrue(g.contains("border.setVisibility(mVideoMode && sel"));
        // Video thumb apna cache (image ids se takrao nahi)
        assertTrue(g.contains("mVideoThumbCache"));
        assertTrue(g.contains("decodeVideoThumb"));
    }

    @Test
    public void durationFormat() {
        assertEquals("0:00", BulkGalleryActivity.formatDuration(0));
        assertEquals("0:00", BulkGalleryActivity.formatDuration(-5000));
        assertEquals("0:18", BulkGalleryActivity.formatDuration(18000));
        assertEquals("0:09", BulkGalleryActivity.formatDuration(9499));
        assertEquals("1:05", BulkGalleryActivity.formatDuration(65000));
        assertEquals("12:34", BulkGalleryActivity.formatDuration(754000));
        assertEquals("1:02:03", BulkGalleryActivity.formatDuration(3723000));
    }

    // ------------------------------------------------------------ staging copy path

    @Test
    public void addVideosUsesSameStagingPathAsImages() throws Exception {
        String g = findSource(GALLERY);
        String stage = findSource(STAGE);
        assertNotNull(g);
        assertNotNull(stage);
        // Add Videos hamesha COPY — Move popup/preset videos par nahi
        assertTrue(g.contains("if (mVideoMode) {\n            doConfirm(BulkGalleryState.MODE_COPY);"));
        // Result par EXTRA_VIDEO flag Stage ko jata hai
        assertTrue(g.contains("data.putExtra(EXTRA_VIDEO, mVideoMode)"));
        assertTrue(stage.contains("data.getBooleanExtra(BulkGalleryActivity.EXTRA_VIDEO, false)"));
        assertTrue(stage.contains("handlePicked(uris, move, video)"));
        // v128 video-skip sirf baghair-flag picks par (system picker
        // se ayi video ab bhi skip hoti hai)
        assertTrue(stage.contains("if (!video && isVideoPick(uri, info[0])) continue;"));
        // Wohi staging: processPicked (duplicates hash samet) or
        // wohi commit destination jo images ka hai
        assertTrue(stage.contains("new Thread(() -> processPicked(kept, infos, move)).start()"));
        assertTrue(stage.contains("BulkProjects.wallpapersDir(sel.number)"));
        // Filename/extension mehfooz + duplicate naam par _1 (uniqueFile)
        assertTrue(stage.contains("uniqueFile(destDir, sanitizeFileName(rawName))"));
        // Project select na ho to images wala rawaiya: staging pehle,
        // commit sirf project + staged ke sath (canCommit gate)
        assertTrue(stage.contains("BulkStaging.canCommit(mSelectedNumber, mStaged.size())"));
    }

    // ------------------------------------------------------------ favorites ordering

    @Test
    public void projectPickerUsesFavoritesOrder() throws Exception {
        String stage = findSource(STAGE);
        assertNotNull(stage);
        assertTrue(stage.contains("BulkFavorites.applyOrder(this, projectNumbers)"));
        // Agreed API mojood hai (stub ho ya asal — dono par yehi shakal)
        String fav = findSource(FAVORITES);
        assertNotNull(fav);
        assertTrue(fav.contains("public static boolean isFavorite(Context"));
        assertTrue(fav.contains("public static void toggle(Context"));
        assertTrue(fav.contains("public static List<Integer> applyOrder(Context"));
        assertTrue(fav.contains("public static void saveCustomOrder(Context"));
        // Stub ho to applyOrder input waisa hi wapas karta hai
        if (fav.contains("STUB")) {
            List<Integer> in = Arrays.asList(28, 21, 1);
            assertEquals(in, BulkFavorites.applyOrder(null, in));
        }
    }

    // ------------------------------------------------------------ strings

    @Test
    public void videoStringsPresent() throws Exception {
        String s = findSource(STRINGS);
        assertNotNull(s);
        assertTrue(s.contains("put(VIDEO_PICKER, \"Video Picker\""));
        assertTrue(s.contains("put(ALL_VIDEOS, \"All Videos\""));
        assertTrue(s.contains("put(ADD_VIDEOS, \"Add Videos\""));
        assertTrue(s.contains("\"Tip: Swipe/drag across videos to select\""));
        assertTrue(s.contains("\"Project %d ke liye live video chunein\""));
    }
}
