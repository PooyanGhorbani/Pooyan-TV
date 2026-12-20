package com.pooyan.namakadetv;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;
/** Never infer episode identity from a fuzzy movie title or guess across missing seasons. */
public final class EpisodeOrder {
 public static boolean advancing(boolean playing,boolean ended,boolean playRequested){return playing||(ended&&playRequested);}
 public static FarsiPlexTitle next(List<FarsiPlexTitle> episodes,String page){FarsiPlexTitle current=null;for(FarsiPlexTitle e:episodes)if(e.url.equals(page))current=e;if(current==null||current.season<1||current.episode<1)return null;FarsiPlexTitle result=null;for(FarsiPlexTitle e:episodes)if(e.season==current.season&&e.episode==current.episode+1){if(result!=null&&!result.url.equals(e.url))return null;result=e;}return result;}
    public static String encode(List<FarsiPlexTitle> episodes){
        JSONArray a=new JSONArray();
        for(FarsiPlexTitle e:episodes)try{
            JSONObject record=new JSONObject().put("page",e.url).put("title",e.name).put("poster",e.poster)
                .put("season",e.season).put("episode",e.episode).put("stableId",e.stableId);
            JSONArray alt=new JSONArray();for(FarsiPlexTitle v:e.alternatePages)if(alt.length()<2)alt.put(new JSONObject().put("page",v.url).put("title",v.name).put("season",v.season).put("episode",v.episode));
            record.put("alternates",alt);a.put(record);
        }catch(Exception ignored){}
        return a.toString();
    }
    private static boolean episodePage(String page,String manifest){
        return "episode".equals(FarsiPlexUrlPolicy.mediaType(page))||
            (!NamakadeCatalog.safeUrl(page).isEmpty()&&page.contains("/episodes/"))||
            "episode".equals(AddonEndpointPolicy.typeFor(manifest,page));
    }
    private static FarsiPlexTitle entry(JSONObject o,String manifest){
        if(o==null)return null;
        String page=o.optString("page");if(!episodePage(page,manifest))return null;
        FarsiPlexTitle e=new FarsiPlexTitle(page,"episode",o.optString("title"));
        e.poster=o.optString("poster");e.season=o.optInt("season");e.episode=o.optInt("episode");e.stableId=o.optString("stableId");return e;
    }
    public static List<FarsiPlexTitle> decode(String raw){return decode(raw,"");}
    public static List<FarsiPlexTitle> decode(String raw,String manifest){
        List<FarsiPlexTitle> out=new ArrayList<>();
        try{JSONArray a=new JSONArray(raw==null?"[]":raw);
            for(int i=0;i<Math.min(250,a.length());i++){
                JSONObject o=a.optJSONObject(i);FarsiPlexTitle e=entry(o,manifest);if(e==null)continue;
                JSONArray alt=o.optJSONArray("alternates");if(alt!=null)for(int n=0;n<Math.min(2,alt.length());n++){
                    FarsiPlexTitle v=entry(alt.optJSONObject(n),manifest);
                    if(v!=null&&v.season==e.season&&v.episode==e.episode&&e.season>0&&e.episode>0)e.alternatePages.add(v);
                }
                out.add(e);
            }
        }catch(Exception ignored){}
        return out;
    }
    public static final class Countdown {private int remaining;private boolean cancelled;public Countdown(int seconds){remaining=Math.max(3,Math.min(seconds,30));}public void cancel(){cancelled=true;}public boolean tick(boolean playing,boolean foreground){if(cancelled||!foreground||!playing)return false;return --remaining<=0;}public int remaining(){return Math.max(0,remaining);}public boolean cancelled(){return cancelled;}}
}
