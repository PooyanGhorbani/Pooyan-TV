import com.pooyan.namakadetv.*;
import java.util.*;
public class V091OfflineRegression {
 static int n;
 static void ok(boolean v){if(!v)throw new AssertionError("case "+(n+1));n++;}
 public static void main(String[] args){
  ok(PlaybackResumePolicy.completed(920000,1000000,90));
  ok(!PlaybackResumePolicy.completed(920000,1000000,95));
  ok(!PlaybackResumePolicy.completed(980000,1000000,99));
  ok(PlaybackResumePolicy.completed(990000,1000000,99));
  ok(!PlaybackResumePolicy.completed(1000,0,90));
  FarsiPlexTitle a=new FarsiPlexTitle("https://a.example/movie/a","movie","Film");
  FarsiPlexTitle b=new FarsiPlexTitle("https://b.example/movie/b","movie","Film");
  ok(!UltimateIdentity.sameTitle(a,b));a.year=b.year="2020";ok(UltimateIdentity.sameTitle(a,b));
  a.stableId="tt1234567";b.stableId="tt7654321";ok(!UltimateIdentity.sameTitle(a,b));
  b.stableId=a.stableId;ok(UltimateIdentity.sameTitle(a,b));
  Map<String,List<FarsiPlexTitle>> vars=new HashMap<>();
  ok(CatalogMerge.join(Arrays.asList(a),Arrays.asList(b),vars).size()==1);
  ok(vars.get(a.url).get(0).url.equals(b.url));
  PlaybackCandidate c=new PlaybackCandidate("https://cdn.example.org/test.mp4",a.url,720,false);
  SourceHealth.failed(c.url,SourceHealth.Failure.HTTP,0);
  SourceHealth.Session ses=new SourceHealth.Session();
  ok(ses.nextOrdered(Arrays.asList(c),1)==null);
  ok(ses.manual(c)==c);ok(ses.attempts()==1);ok(ses.nextOrdered(Arrays.asList(c),1000000)==null);
  System.out.println("PASS V091OfflineRegression: "+n+" checks");
 }
}
