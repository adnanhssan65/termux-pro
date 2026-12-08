package com.termux.app;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Termux Mod v159 — owner ka hukm: SAARE projects 1..24 folder-system
 * par fix hokar APP KE ANDAR bundle hon, taake ek install me sab
 * theek ho jaye. Teen hisse:
 *  (A) Bundling: bundled set ab 1..24 mukammal (19, 22, 23, 24 pehli
 *      dafa); naye projects ke prompt profiles (19/22/23/24 = ADNAN,
 *      21 = NONE) or main-script detection.
 *  (B) Upgrade-refresh: v158 → v159 par BulkProjectRepair ab sirf
 *      main runner nahi, bundled zip ki SAARI root files refresh
 *      karta hai (Project 1 ki helper system_core.py bhi isi
 *      conversion me badli thi) — user outputs / ledger / state
 *      files bilkul mehfooz.
 *  (C) Folder-input pickup (owner ki manzoor shuda IZAFA sahulat):
 *      folder-system project ke shared N_wallpapers me rakhi
 *      images bhi fetch (syncNow / run-start) me uth jati hain;
 *      Pairs projects par zero tabdeeli; asal Add flow waisa hi.
 */
public class BulkV159Test {

    // ------------------------------------------------------------ (A) bundled set

    @Test
    public void bundledSetCoversAll24() {
        assertEquals(24, BulkPreviewSource.LAST_BUNDLED_PROJECT);
        for (int n = 1; n <= 24; n++) {
            assertTrue("bundled p" + n, BulkPreviewSource.isBundledProject(n));
            assertTrue("range p" + n, BulkPreviewSource.hasBundledRange(n));
            assertEquals("bulk/previews/p" + n + ".jpg",
                BulkPreviewSource.bundledAssetPath(n));
            assertEquals("bulk/previews/p" + n + ".mp4",
                BulkDropFolders.previewAssetPath(n));
        }
        assertFalse(BulkPreviewSource.isBundledProject(0));
        assertFalse(BulkPreviewSource.isBundledProject(25));
        assertFalse(BulkPreviewSource.hasBundledRange(25));
    }

    @Test
    public void newProjectsDetectMainScript() {
        assertEquals("w19.py", BulkProjects.detectMainScript(
            Arrays.asList("w19.py", "README.txt"), 19));
        assertEquals("w21.py", BulkProjects.detectMainScript(
            Arrays.asList("w21.py", "template.png", "screen_mask.png"), 21));
        assertEquals("w22.py", BulkProjects.detectMainScript(
            Arrays.asList("w22.py"), 22));
        assertEquals("w23.py", BulkProjects.detectMainScript(
            Arrays.asList("w23.py", "README.txt"), 23));
        assertEquals("w24.py", BulkProjects.detectMainScript(
            Arrays.asList("w24.py", "README.txt"), 24));
    }

    @Test
    public void newProjectProfiles() {
        // 19/22/23/24 = ADNAN khandan (Mode + Size sawal)
        assertEquals(BulkRunSettings.PromptProfile.ADNAN,
            BulkRunSettings.profileFor(19, "w19.py"));
        assertEquals(BulkRunSettings.PromptProfile.ADNAN,
            BulkRunSettings.profileFor(22, "w22.py"));
        assertEquals(BulkRunSettings.PromptProfile.ADNAN,
            BulkRunSettings.profileFor(23, "w23.py"));
        assertEquals(BulkRunSettings.PromptProfile.ADNAN,
            BulkRunSettings.profileFor(24, "w24.py"));
        // 21 = NONE — app kuch pipe nahi karti
        assertEquals(BulkRunSettings.PromptProfile.NONE,
            BulkRunSettings.profileFor(21, "w21.py"));
        assertTrue(BulkRunSettings.answersForProfile(
            BulkRunSettings.PromptProfile.NONE, null, null).isEmpty());
        // ADNAN jawab tartib: [HD=1, Original=1] default
        assertEquals(Arrays.asList("1", "1"), BulkRunSettings.answersForProfile(
            BulkRunSettings.PromptProfile.ADNAN, null, null));
    }

    // ------------------------------------------------------------ (B) upgrade refresh

    @Test
    public void upgradeGate158To159() {
        assertTrue(BulkProjectRepair.shouldRunRepair(158, 159));
        assertFalse(BulkProjectRepair.shouldRunRepair(159, 159));
        assertFalse(BulkProjectRepair.shouldRunRepair(159, 158));
    }

    private static void write(File f, byte[] data) throws Exception {
        File parent = f.getParentFile();
        if (parent != null) parent.mkdirs();
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(data);
        }
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    public void fullRepairRefreshesRunnerAndHelperKeepsUserData() throws Exception {
        File root = Files.createTempDirectory("v159repair").toFile();
        try {
            File dir = new File(root, "mockup_project_1");
            // v158 wali purani copies (Pairs zamane ki)
            write(new File(dir, "adnan_core.py"), bytes("PURANA adnan_core\n"));
            write(new File(dir, "system_core.py"), bytes("PURANA system_core\n"));
            write(new File(dir, "mockup.png"), bytes("TEMPLATE"));
            // user ka data: output + ledger + state — kabhi hath nahi lagna
            byte[] userOut = new byte[]{(byte) 0xFF, (byte) 0xD8, 9, 9};
            write(new File(dir, "1_Mockups/1.jpg"), userOut);
            write(new File(dir, ".p1_done.json"), bytes("{\"ledger\":true}"));
            write(new File(dir, ".time_mode"), bytes("past"));

            List<BulkProjectRepair.RootFile> bundled = new ArrayList<>();
            bundled.add(new BulkProjectRepair.RootFile("adnan_core.py", bytes("NAYA adnan_core (folder-system)\n")));
            bundled.add(new BulkProjectRepair.RootFile("system_core.py", bytes("NAYA system_core (folder-system)\n")));
            bundled.add(new BulkProjectRepair.RootFile("mockup.png", bytes("TEMPLATE"))); // barabar — no-op

            boolean changed = BulkProjectRepair.repairProjectDirFiles(dir, 1, bundled);
            assertTrue("refresh hona chahiye", changed);
            assertArrayEquals(bytes("NAYA adnan_core (folder-system)\n"),
                Files.readAllBytes(new File(dir, "adnan_core.py").toPath()));
            assertArrayEquals(bytes("NAYA system_core (folder-system)\n"),
                Files.readAllBytes(new File(dir, "system_core.py").toPath()));
            // purani copies .bak_app me mehfooz
            assertArrayEquals(bytes("PURANA adnan_core\n"),
                Files.readAllBytes(new File(dir, "adnan_core.py" + BulkProjectRepair.BACKUP_SUFFIX).toPath()));
            assertArrayEquals(bytes("PURANA system_core\n"),
                Files.readAllBytes(new File(dir, "system_core.py" + BulkProjectRepair.BACKUP_SUFFIX).toPath()));
            // template barabar tha — backup nahi bana
            assertFalse(new File(dir, "mockup.png" + BulkProjectRepair.BACKUP_SUFFIX).exists());
            // user data bilkul waisa hi
            assertArrayEquals(userOut, Files.readAllBytes(new File(dir, "1_Mockups/1.jpg").toPath()));
            assertArrayEquals(bytes("{\"ledger\":true}"),
                Files.readAllBytes(new File(dir, ".p1_done.json").toPath()));
            assertArrayEquals(bytes("past"),
                Files.readAllBytes(new File(dir, ".time_mode").toPath()));
            // ghayab standard subfolders ban gaye
            assertTrue(new File(dir, "1_Ready_Wallpapers").isDirectory());
            assertTrue(new File(dir, "Ready_Upload_Batches").isDirectory());

            // dusri dafa: idempotent
            assertFalse(BulkProjectRepair.repairProjectDirFiles(dir, 1, bundled));
        } finally {
            BulkProjectInstaller.deleteRecursive(root);
        }
    }

    @Test
    public void fullRepairSkipsDotAndNestedNames() throws Exception {
        File root = Files.createTempDirectory("v159repair2").toFile();
        try {
            File dir = new File(root, "mockup_project_7");
            assertTrue(dir.mkdirs());
            List<BulkProjectRepair.RootFile> bundled = new ArrayList<>();
            bundled.add(new BulkProjectRepair.RootFile(".main_script", bytes("w7.py")));
            bundled.add(new BulkProjectRepair.RootFile("sub/evil.py", bytes("x")));
            bundled.add(new BulkProjectRepair.RootFile("w7.py", bytes("NAYA w7\n")));
            boolean changed = BulkProjectRepair.repairProjectDirFiles(dir, 7, bundled);
            assertTrue(changed);
            assertArrayEquals(bytes("NAYA w7\n"),
                Files.readAllBytes(new File(dir, "w7.py").toPath()));
            assertFalse(new File(dir, ".main_script").exists());
            assertFalse(new File(dir, "sub").exists());
        } finally {
            BulkProjectInstaller.deleteRecursive(root);
        }
    }

    // ------------------------------------------------------------ (C) folder pickup

    private static List<String> namesOf(List<File> files) {
        List<String> out = new ArrayList<>();
        for (File f : files) out.add(f.getName());
        return out;
    }

    @Test
    public void folderPickupFolderSystemProject() throws Exception {
        File root = Files.createTempDirectory("v159pickup").toFile();
        try {
            File drop = new File(root, "Project 5");
            // folder-system pehchan: dono output folders mojood
            write(new File(drop, "5_Mockups/.keep"), new byte[0]);
            write(new File(drop, "5_Ready_Wallpapers/.keep"), new byte[0]);
            // folder me rakhi inputs
            write(new File(drop, "5_wallpapers/a.jpg"), bytes("A"));
            write(new File(drop, "5_wallpapers/b.png"), bytes("B"));
            write(new File(drop, "5_wallpapers/.hidden.jpg"), bytes("H"));
            write(new File(drop, "5_wallpapers/notes.txt"), bytes("T"));
            // loose file (asal rawaj) + preview video (kabhi import nahi)
            write(new File(drop, "c.jpg"), bytes("C"));
            write(new File(drop, BulkDropFolders.previewFileName(5)), bytes("V"));

            List<File> sources = BulkDropFolders.collectFetchSources(drop, 5);
            assertEquals(Arrays.asList("a.jpg", "b.png", "c.jpg"), namesOf(sources));
        } finally {
            BulkProjectInstaller.deleteRecursive(root);
        }
    }

    @Test
    public void folderPickupPairsProjectUntouched() throws Exception {
        File root = Files.createTempDirectory("v159pickup2").toFile();
        try {
            File drop = new File(root, "Project 5");
            // Pairs project: output folders NAHI — sirf Pairs + ek
            // 5_wallpapers naam ka folder (galti se bana ho tab bhi)
            write(new File(drop, "Pairs/1.jpg"), bytes("P"));
            write(new File(drop, "5_wallpapers/x.jpg"), bytes("X"));
            write(new File(drop, "y.jpg"), bytes("Y"));

            List<File> sources = BulkDropFolders.collectFetchSources(drop, 5);
            // subfolder wali x.jpg sources me NAHI — zero behavior change
            assertEquals(Arrays.asList("y.jpg"), namesOf(sources));
        } finally {
            BulkProjectInstaller.deleteRecursive(root);
        }
    }

    @Test
    public void folderPickupLooseWinsOnNameCollision() throws Exception {
        File root = Files.createTempDirectory("v159pickup3").toFile();
        try {
            File drop = new File(root, "Project 9");
            write(new File(drop, "9_Mockups/.keep"), new byte[0]);
            write(new File(drop, "9_Ready_Wallpapers/.keep"), new byte[0]);
            write(new File(drop, "dup.jpg"), bytes("LOOSE"));
            write(new File(drop, "9_wallpapers/dup.jpg"), bytes("FOLDER"));

            List<File> sources = BulkDropFolders.collectFetchSources(drop, 9);
            assertEquals(1, sources.size());
            assertEquals(drop, sources.get(0).getParentFile());
        } finally {
            BulkProjectInstaller.deleteRecursive(root);
        }
    }

    @Test
    public void folderPickupEmptyCases() throws Exception {
        assertTrue(BulkDropFolders.collectFetchSources(null, 5).isEmpty());
        File root = Files.createTempDirectory("v159pickup4").toFile();
        try {
            assertTrue(BulkDropFolders.collectFetchSources(new File(root, "nope"), 5).isEmpty());
            assertTrue(BulkDropFolders.collectFetchSources(root, 0).isEmpty());
        } finally {
            BulkProjectInstaller.deleteRecursive(root);
        }
    }
}
