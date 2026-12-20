package com.termux.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * v170 batch (RELEASE HOLD): bundled design Remove + Delete
 * Forever ke baad khud wapas na lage. Bin entry khatam hone
 * par bhi removed nishan rehta hai; sirf Restore ya dobara
 * ZIP Add par saaf hota hai. Sab bundled numbers par, koi
 * hardcode nahi.
 *
 * Gallery (Add Wallpapers folder list): divider ke neeche
 * pehli row ka gap ek saaf 10dp (double gap khatam), or ek hi
 * display name ke alag buckets ek row me merge — count jama,
 * cover sab se nayi, khulne par dono buckets ki media.
 */
public class BulkV170Test {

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
    public void removedMarkerNamePure() {
        assertEquals("removed_project_26.marker",
            BulkRecycleBin.removedMarkerName(26));
        assertEquals("removed_project_1.marker",
            BulkRecycleBin.removedMarkerName(1));
    }

    @Test
    public void deleteForeverKeepsRemovedGuard() throws Exception {
        String bin = read(BASE + "BulkRecycleBin.java");
        int del = bin.indexOf("public static void deleteForever");
        assertTrue(del >= 0);
        String body = bin.substring(del, bin.indexOf("\n    }", del));
        assertTrue(body.contains("markRemoved(n);"));
        assertTrue(bin.contains("public static boolean isRemoved(int n)"));
        assertTrue(bin.contains("hasEntry(n) || removedMarkerFile(n).isFile()"));
        // Restore nishan saaf karta hai
        int restore = bin.indexOf("public static boolean restoreProject");
        assertTrue(bin.substring(restore, del).contains("clearRemoved(n);"));
    }

    @Test
    public void bundlesGuardAllNumbersAndReAddClears() throws Exception {
        String bundles = read(BASE + "BulkProjectBundles.java");
        assertTrue(bundles.contains("BulkRecycleBin.isRemoved(n)"));
        assertFalse(bundles.contains("BulkRecycleBin.hasEntry(n)"));
        String installer = read(BASE + "BulkProjectInstaller.java");
        // Dobara Add: bin + nishan saaf, design wapas aa sakta hai
        assertTrue(installer.contains("BulkRecycleBin.clearForReAdd(n);"));
        // Remove par nishan lagta hai
        assertTrue(installer.contains("BulkRecycleBin.markRemoved(n);"));
    }

    // ------------------------------------------------------------ gallery folder list

    @Test
    public void galleryFolderTopGapSingleConsistent() throws Exception {
        String gal = read(BASE + "BulkGalleryActivity.java");
        // Body top padding 0: divider -> All Images sirf pehli
        // row ka 10dp topMargin, baqi rows ke gap jaisa hi
        assertTrue(gal.contains(
            "body.setPadding(BulkTheme.dp(this, 18), 0,"));
        assertFalse(gal.contains(
            "body.setPadding(BulkTheme.dp(this, 18), BulkTheme.dp(this, 12),"));
        assertTrue(gal.contains("allLp.topMargin = BulkTheme.dp(this, 10);"));
        assertTrue(gal.contains("lp.topMargin = BulkTheme.dp(this, 10);"));
    }

    @Test
    public void sameNameBucketsMergeCountCoverAndIds() {
        Map<String, BulkGalleryActivity.Bucket> byName = new LinkedHashMap<>();
        // DATE_ADDED DESC scan: sab se nayi pehle. AdobeLightroom
        // ek bucket me 1, dusre me 22 (owner ke screenshot jaisa)
        BulkGalleryActivity.addToBucket(byName, "bucket-a",
            "AdobeLightroom", "Images", 900L);
        for (int i = 0; i < 22; i++) {
            BulkGalleryActivity.addToBucket(byName, "bucket-b",
                "AdobeLightroom", "Images", 800L - i);
        }
        BulkGalleryActivity.addToBucket(byName, "bucket-c",
            "Camera", "Images", 700L);
        // Naam khaali ho to fallback naam par merge (purana rawaiya)
        BulkGalleryActivity.addToBucket(byName, "bucket-d",
            null, "Images", 600L);

        assertEquals(3, byName.size());
        BulkGalleryActivity.Bucket merged = byName.get("AdobeLightroom");
        assertEquals(23, merged.count);
        // Cover sab se nayi (pehli scan row), dusre bucket ki
        // purani rows cover nahi badaltin; id dobara nahi jurta
        assertEquals(900L, merged.coverId);
        assertEquals(Arrays.asList("bucket-a", "bucket-b"), merged.ids);
        assertEquals(1, byName.get("Camera").count);
        assertEquals(Collections.singletonList("bucket-d"),
            byName.get("Images").ids);
    }

    @Test
    public void bucketSelectionAllSingleMergedAndEmpty() {
        // All Images/Videos: koi selection nahi (purana rawaiya)
        assertNull(BulkGalleryActivity.bucketSelection("bucket_id", null));
        assertNull(BulkGalleryActivity.bucketSelectionArgs(null));
        // Ek bucket: purani =? shakal bilkul waisi hi
        assertEquals("bucket_id=?", BulkGalleryActivity.bucketSelection(
            "bucket_id", Collections.singletonList("bucket-a")));
        assertArrayEquals(new String[]{"bucket-a"},
            BulkGalleryActivity.bucketSelectionArgs(
                Collections.singletonList("bucket-a")));
        // Merged naam: dono buckets IN (...) me, args wohi tartib
        assertEquals("bucket_id IN (?,?)", BulkGalleryActivity.bucketSelection(
            "bucket_id", Arrays.asList("bucket-a", "bucket-b")));
        assertArrayEquals(new String[]{"bucket-a", "bucket-b"},
            BulkGalleryActivity.bucketSelectionArgs(
                Arrays.asList("bucket-a", "bucket-b")));
        // Khaali list All nahi banti
        assertEquals("1=0", BulkGalleryActivity.bucketSelection(
            "bucket_id", Collections.<String>emptyList()));
    }

    @Test
    public void mergedBucketUsedByImageVideoAndNameQueries() throws Exception {
        String gal = read(BASE + "BulkGalleryActivity.java");
        // Folder row merged ids le kar khulti hai
        assertTrue(gal.contains(
            "folderRow(b.ids, b.name, b.count, b.coverId)"));
        // Image ids + Name-sort (fetchNames) dono merged selection
        // par hain — Images BUCKET_ID wali selection do jagah
        String imgSel =
            "bucketSelection(MediaStore.Images.Media.BUCKET_ID, bucketIds)";
        assertTrue(gal.indexOf(imgSel) >= 0);
        assertTrue(gal.indexOf(imgSel) != gal.lastIndexOf(imgSel));
        // Video buckets/ids par bhi wohi merge logic
        assertTrue(gal.contains(
            "bucketSelection(MediaStore.Video.Media.BUCKET_ID, bucketIds)"));
        assertTrue(gal.contains(
            "addToBucket(map, c.getString(1), c.getString(2), \"Videos\", id)"));
        assertTrue(gal.contains(
            "addToBucket(map, c.getString(1), c.getString(2), \"Images\", id)"));
        // Frozen image query: projection {_ID}, order DATE_ADDED DESC
        assertTrue(gal.contains(
            "new String[]{MediaStore.Images.Media._ID},"));
        assertTrue(gal.contains(
            "MediaStore.Images.Media.DATE_ADDED + \" DESC\""));
    }
}
