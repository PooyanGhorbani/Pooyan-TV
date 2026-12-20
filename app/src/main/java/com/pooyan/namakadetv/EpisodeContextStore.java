package com.pooyan.namakadetv;
import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.Map;
/** Keeps a bounded local index of series previously opened, without playable URLs. */
final class EpisodeContextStore {
    private final SharedPreferences prefs;private final String manifest;
    EpisodeContextStore(Context c){prefs=ProfileStore.data(c,"episode_context");manifest=StremioAddonRepository.configuredManifest(c);}
    void remember(FarsiPlexTitle series){
        if(series.episodes.isEmpty())return;
        String key=UltimateIdentity.contentKey(series),slot="series_"+UltimateIdentity.sha256(key).substring(0,24);
        try{
            JSONObject entry=new JSONObject().put("key",key).put("episodes",EpisodeOrder.encode(series.episodes)).put("at",System.currentTimeMillis());
            if(entry.toString().length()>200000)return;
            Map<String,?> all=prefs.getAll();
            if(all.size()>=26&&!all.containsKey(slot)){
                String oldest=null;long at=Long.MAX_VALUE;
                for(Map.Entry<String,?> e:all.entrySet())if(e.getKey().startsWith("series_")&&e.getValue() instanceof String)
                    try{long time=new JSONObject((String)e.getValue()).optLong("at");if(time<at){at=time;oldest=e.getKey();}}catch(Exception ignored){}
                if(oldest!=null)prefs.edit().remove(oldest).apply();
            }
            prefs.edit().putString(slot,entry.toString()).apply();
        }catch(Exception ignored){}
    }
    JSONObject find(String page){
        if(page==null||page.isEmpty())return null;
        for(Map.Entry<String,?> e:prefs.getAll().entrySet())if(e.getKey().startsWith("series_")&&e.getValue() instanceof String)
            try{
                JSONObject record=new JSONObject((String)e.getValue());
                for(FarsiPlexTitle ep:EpisodeOrder.decode(record.optString("episodes"),manifest))if(ep.url.equals(page))return record;
            }catch(Exception ignored){}
        return null;
    }
}
