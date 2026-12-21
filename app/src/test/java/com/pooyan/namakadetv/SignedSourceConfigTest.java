package com.pooyan.namakadetv;
import android.content.Context;
import androidx.test.core.app.ApplicationProvider;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.json.JSONObject;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
public class SignedSourceConfigTest {
 private static final String VALID="{\"payload\":\"eyJ0eXBlIjoicG9veWFuLXNvdXJjZS1ydWxlcyIsInNjaGVtYSI6MiwidmVyc2lvbiI6MSwibWF4QXR0ZW1wdHMiOjMsImh0dHBDb29sZG93blNlYyI6NjAsImRlY29kZUNvb2xkb3duU2VjIjo2MDAsInBhcnNlck9yZGVyIjoiaHRtbC1maXJzdCJ9Cg==\",\"signature\":\"CDAw1JUkXIFxynlwBoM+4b5+e7G0zsDk8BfRC44EKvOwE2Lx5DGV/83mtgH3CvXvvwcLR5vnIpxyoWd/C2MuLHIrlXQO4VA8ZhZ1dr3tZh1uN6C7P3B1XiIBkwi865fTQzSI2cjAM9XDsOFDTpKN5B+oH9/bJIFJdkxiltyVbqIrwgzsUQYC9eZIRIaxUHN/rEPXy2NB1g5pYibNIByQCCMSP1HO9LaV8EWny3DxcEjKRNLjE2TYeQ75FJi3Cuerl8VxJIasuImWHIvS0jIMXz3eKu4Zlk99YHu8t6DNp6vVOqfC/W/6OFeyHYeHkU/msA0hcSNmeU9O18DNFSwDEFIDETVrVOkcW/6F1JWewLxmwi/gwBTHG8s8IljYMhQrvFYgXb8sYicWfa180Uaf7Wfxj3zYYB4oetlS9soNnWCvgszMRtfe5c9ZTc+jb8Fa7ftKyaPfJ4J+6JDuFf5u3HLThwL0Hv+uPNo2f2bqkp0BPxsVunbowR+tuZW7qPTT\"}";
 @Test public void verifiesPinnedSignature()throws Exception{
  SignedSourceConfig c=SignedSourceConfig.verify(VALID);
  assertEquals(1,c.version);assertEquals(3,c.attempts);assertFalse(c.jwFirst);
 }
 @Test public void rejectsTampering()throws Exception{
  JSONObject o=new JSONObject(VALID);String payload=o.getString("payload");
  o.put("payload",(payload.startsWith("A")?"B":"A")+payload.substring(1));
  try{SignedSourceConfig.verify(o.toString());fail("accepted modified data");}catch(SecurityException expected){}
 }
 @Test public void rollbackDoesNotPermitReplay()throws Exception{
  Context c=ApplicationProvider.getApplicationContext();
  c.getSharedPreferences("source_rules_v2",0).edit().clear().commit();
  assertTrue(SourceRules.accept(c,VALID));assertFalse(SourceRules.accept(c,VALID));
  SourceRules.rollback(c);assertFalse(SourceRules.accept(c,VALID));
  assertTrue(SourceRules.summary(c).contains("v0"));
 }
}
