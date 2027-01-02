package com.termux.app;
import static org.junit.Assert.*;
import org.junit.Test;
import java.io.File; import java.nio.charset.StandardCharsets; import java.nio.file.Files;
public class BulkV183Test {
  private static String read(String rel) throws Exception {
    File dir=new File(System.getProperty("user.dir"));
    while(dir!=null && !new File(dir,rel).isFile()) dir=dir.getParentFile();
    assertTrue(dir!=null);
    return new String(Files.readAllBytes(new File(dir,rel).toPath()),StandardCharsets.UTF_8);
  }
  @Test public void blackNahiLagNahi() throws Exception {
    String g=read("app/src/main/java/com/termux/app/BulkGalleryActivity.java");
    int grid=g.indexOf("buildGridUi();", g.indexOf("private void openGrid"));
    int thread=g.indexOf("new Thread", g.indexOf("private void openGrid"));
    assertTrue(grid>0 && grid<thread);
    assertTrue(g.contains("newFixedThreadPool(3)"));
    assertFalse(g.contains("showLoadingFolders"));
    String th=read("app/src/main/res/values/themes.xml");
    assertTrue(th.contains("Theme.BulkApp") && th.contains("#F3F8F3"));
    String mf=read("app/src/main/AndroidManifest.xml");
    assertTrue(mf.contains(".app.BulkGalleryActivity"));
    assertTrue(mf.split("Theme.BulkApp").length>10);
    assertTrue(read("app/build.gradle").contains("versionCode 183"));
  }
}
