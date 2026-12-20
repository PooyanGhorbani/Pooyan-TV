package com.pooyan.namakadetv;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import org.json.JSONArray;
import java.util.ArrayList;
import java.util.List;
/** Durable per-profile title records. Never stores playable media, cookies or access tokens. */
final class SavedTitleStore {
    private final SharedPreferences prefs;
    SavedTitleStore(Context c){prefs=ProfileStore.data(c,"ultimate_saved_titles");}
    static String pageKey(FarsiPlexTitle t){return "page|"+UltimateIdentity.safePage(t.url);}
    static JSONObject encode(FarsiPlexTitle t)throws Exception{
        return new JSONObject().put("url",t.url).put("kind",t.kind).put("name",t.name)
            .put("year",t.year).put("genre",t.genre).put("rating",t.rating).put("stableId",t.stableId)
            .put("ageRating",t.ageRating).put("poster",DataTransfer.safePoster(t.poster))
            .put("season",t.season).put("episode",t.episode);
    }
    static FarsiPlexTitle decode(JSONObject o){
        if(o==null)return null;
        String url=o.optString("url"),kind=o.optString("kind"),name=o.optString("name");
        if(!StreamDetector.isHttpsUrl(url)||url.length()>2048||!kind.matches("movie|series|episode")||name.isEmpty()||name.length()>512)return null;
        FarsiPlexTitle t=new FarsiPlexTitle(url,kind,name);
        t.year=o.optString("year");t.genre=o.optString("genre");t.rating=o.optString("rating");t.stableId=o.optString("stableId");
        t.ageRating=o.optString("ageRating");t.poster=DataTransfer.safePoster(o.optString("poster"));
        t.season=o.optInt("season");t.episode=o.optInt("episode");return t;
    }
    void remember(FarsiPlexTitle t){
        if(t==null)return;
        try{JSONObject record=encode(t);if(decode(record)!=null)prefs.edit().putString("title_"+UltimateIdentity.sha256(pageKey(t)),record.toString()).apply();}
        catch(Exception ignored){}
    }
    List<FarsiPlexTitle> all(){
        List<FarsiPlexTitle> out=new ArrayList<>();
        for(java.util.Map.Entry<String,?> entry:prefs.getAll().entrySet())if(entry.getKey().startsWith("title_")&&entry.getValue() instanceof String)
            try{FarsiPlexTitle t=decode(new JSONObject((String)entry.getValue()));if(t!=null)out.add(t);}catch(Exception ignored){}
        return out;
    }
}
