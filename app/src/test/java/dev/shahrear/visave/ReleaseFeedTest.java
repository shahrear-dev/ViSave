package dev.shahrear.visave;

import static org.junit.Assert.*;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

public class ReleaseFeedTest {
    private static final String PKG="dev.shahrear.visave.preview7";
    private static final String[] ABIS={"arm64-v8a","armeabi-v7a"};
    private static final String SHA="ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad";
    private static final String JSON="{\"applicationId\":\""+PKG+"\",\"version\":\"0.10\",\"versionCode\":10,"
            +"\"mandatory\":false,\"changelog\":[\"Test\"],\"assets\":{\"armeabi-v7a\":{"
            +"\"downloadUrl\":\""+UpdatePolicy.REPO+"download/visave-10/ViSave-armeabi-v7a.apk\","
            +"\"bytes\":3,\"sha256\":\""+SHA+"\"}}}";

    private static UpdatePolicy parse(String input)throws Exception{
        return ReleaseFeed.parse(input.getBytes(StandardCharsets.UTF_8),PKG,ABIS);
    }

    @Test public void numericVersionsAndOptionalDefault()throws Exception {
        UpdatePolicy spec=parse(JSON);
        assertTrue(spec.newer(9));
        assertFalse(spec.newer(10));
        assertFalse(spec.newer(11));
        assertFalse(spec.critical);
        assertTrue(spec.url.endsWith("ViSave-armeabi-v7a.apk"));
        assertTrue(parse(JSON.replace("false","true")).critical);
    }

    @Test public void rejectsInvalidAndAmbiguousFeeds(){
        for(String input:new String[]{"", "{}", "{", JSON+" {}", JSON.replace("false","1"),
                JSON.replace("false","true,\"mandatory\":false"),JSON.replace(PKG,"different"),
                JSON.replace("github.com","github.com.invalid"),JSON.replace(SHA,"bad"),
                JSON.replace("visave-10","visave-9"),JSON.replace("armeabi-v7a","x86_64"),
                JSON.replace("versionCode\":10", "versionCode\":\"10\"")})
            assertThrows(UpdatePolicy.Invalid.class,()->parse(input));
    }
}
