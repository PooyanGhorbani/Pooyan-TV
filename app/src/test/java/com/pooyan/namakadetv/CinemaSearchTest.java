package com.pooyan.namakadetv;
import org.junit.Test;
import static org.junit.Assert.*;
public class CinemaSearchTest {
 @Test public void finglishAndPartialTitles(){
  FarsiPlexTitle t=new FarsiPlexTitle("https://farsiplex.com/series/a","series","پایتخت");
  assertTrue(SearchPolicy.matches(t,"paytakht"));assertTrue(SearchPolicy.matches(t,"پایت"));
  assertFalse(SearchPolicy.matches(t,"x"));assertFalse(SearchPolicy.matches(t,"unrelated"));
 }
 @Test public void typoAndAliases(){
  FarsiPlexTitle t=new FarsiPlexTitle("https://farsiplex.com/movies/a","movie","خانه عروسک");
  t.aliases.add("Doll House");
  assertTrue(SearchPolicy.matches(t,"khaneh aroosak"));
  assertTrue(SearchPolicy.matches(t,"Doll Hous"));
  assertTrue(SearchPolicy.matches(t,"Doll Huse"));
  assertTrue(SearchPolicy.score(t,"خانه عروسک")>SearchPolicy.score(t,"khaneh aroosak"));
 }
}
