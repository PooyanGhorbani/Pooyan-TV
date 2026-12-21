package com.pooyan.namakadetv;

import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.json.*;
import java.io.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class StableOtaTest {
    private JSONObject release(String tag, boolean preview) throws Exception {
        String name = "Pooyan-TV-" + tag + "-premium-stable.apk";
        String url = "https://github.com/PooyanGhorbani/Pooyan-TV/releases/download/" + tag + "/" + name;
        JSONObject asset = new JSONObject().put("name", name).put("browser_download_url", url)
            .put("digest","sha256:" + String.format("%064x", 1));
        return new JSONObject().put("tag_name",tag).put("prerelease",preview).put("assets",new JSONArray().put(asset));
    }
    @Test public void stableOnlyPicksHighestEligibleRelease() throws Exception {
        JSONObject bad = release("v1.5.0",false);
        bad.getJSONArray("assets").getJSONObject(0).remove("digest");
        JSONArray all = new JSONArray().put(release("v0.9.9",false)).put(release("v1.1.0",true))
            .put(release("v1.2.0",false).put("draft",true)).put(bad);
        assertNull(UpdaterActivity.select(all,"0.9.9",false,false));
        all.put(release("v1.0.0",false)).put(release("v0.9.10",false));
        assertEquals("v1.0.0",UpdaterActivity.select(all,"0.9.9",false,false).tag);
    }
    @Test public void tamperedCacheRejectedBeforeParsing() throws Exception {
        File f=File.createTempFile("update", ".apk");
        try {
            try(FileOutputStream out=new FileOutputStream(f)){out.write(42);}
            UpdaterActivity.Release r=UpdaterActivity.select(new JSONArray().put(release("v1.0.0",false)),"0.9.9",false,false);
            try { UpdaterActivity.verifyCached(null,f,r); fail(); }
            catch(SecurityException e){ assertEquals("Invalid digest",e.getMessage()); }
        } finally { f.delete(); }
    }
}
