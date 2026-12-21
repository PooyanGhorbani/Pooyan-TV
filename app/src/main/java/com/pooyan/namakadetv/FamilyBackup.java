package com.pooyan.namakadetv;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;

/** Family export/import from explicit document picker. Excludes all tokens, media URLs and credentials. */
public final class FamilyBackup {
    private FamilyBackup(){}
    public static final int MAX_BYTES=4*1024*1024;
    private static final String[] LISTS={"ultimate_saved_titles","ultimate_watchlist","ultimate_collections","ultimate_follows","ultimate_kids"};
    private static final String LIB="namakade_local_library_",DATA="pooyan_farsiplex_v04_",PLAYER="player_preferences_";
    private static SharedPreferences of(Context c,String prefix,String id){return c.getSharedPreferences(prefix+id,0);}
    private static JSONObject playerSettings(SharedPreferences p)throws Exception{
        JSONObject settings=new JSONObject();
        settings.put("autoplay",p.getBoolean("autoplay",true));
        settings.put("countdown",p.getInt("countdown",10));
        settings.put("voice",p.getString("voice","fa-IR"));
        settings.put("subtitle_size",p.getFloat("subtitle_size",1f));
        settings.put("subtitle_delay",p.getInt("subtitle_delay",0));
        settings.put("subtitle_position",p.getFloat("subtitle_position",.14f));
        settings.put("subtitle_style",p.getInt("subtitle_style",0));
        settings.put("subtitle_off",p.getBoolean("subtitle_off",false));
        for(String k:new String[]{"audio","text"}){String value=p.getString(k,"");if(value.length()<24)settings.put(k,value);}
        return settings;
    }
    private static boolean allowed(String group,String key,Object value){
        if(group.equals("ultimate_saved_titles"))return key.matches("title_[0-9a-f]{64}")&&value instanceof String;
        if(group.equals("ultimate_watchlist"))return key.matches("(later|hidden|dislike)_[0-9a-f]{24}")&&value instanceof Boolean;
        if(group.equals("ultimate_collections"))return (key.equals("names")||key.matches("c_[0-9a-f]{28}"))&&value instanceof java.util.Set;
        if(group.equals("ultimate_follows")){
            if(key.matches("f_[0-9a-f]{24}"))return value instanceof Boolean;
            if(key.matches("seen_[0-9a-f]{24}"))return value instanceof java.util.Set;
            if(key.matches("new_[0-9a-f]{24}"))return value instanceof Integer&&(Integer)value>=0&&(Integer)value<=999;
            return key.matches("(url_|name_|year_)[0-9a-f]{24}")&&value instanceof String&&((String)value).length()<=2048;
        }
        return group.equals("ultimate_kids")&&key.equals("family_only")&&value instanceof Boolean;
    }
    private static JSONObject exportLists(Context c,String id)throws Exception{
        JSONObject out=new JSONObject();
        for(String group:LISTS){
            JSONObject values=new JSONObject();
            for(java.util.Map.Entry<String,?> entry:of(c,group+"_",id).getAll().entrySet()){
                String key=entry.getKey();Object value=entry.getValue();if(!allowed(group,key,value))continue;
                if(group.equals("ultimate_saved_titles")){
                    FarsiPlexTitle t=SavedTitleStore.decode(new JSONObject((String)value));
                    if(t==null||!DataTransfer.page(t.url))continue;
                    JSONObject record=SavedTitleStore.encode(t);record.put("url",UltimateIdentity.safePage(t.url));value=record.toString();
                }
                if(group.equals("ultimate_follows")&&key.startsWith("url_")){
                    if(!DataTransfer.page((String)value))continue;
                    value=UltimateIdentity.safePage((String)value);
                }
                if(value instanceof java.util.Set)value=new JSONArray((java.util.Set<?>)value);
                values.put(key,value);
            }
            decodeGroup(group,values);out.put(group,values);
        }
        return out;
    }
    private static java.util.Map<String,Object> decodeGroup(String group,JSONObject values)throws Exception{
        java.util.Map<String,Object> out=new java.util.HashMap<>();
        java.util.Iterator<String> it=values.keys();
        while(it.hasNext()){
            String key=it.next();Object value=values.get(key);
            if(value instanceof JSONArray){
                JSONArray a=(JSONArray)value;java.util.Set<String> set=new java.util.HashSet<>();
                if(a.length()>1000)throw new IllegalArgumentException("list size");
                for(int i=0;i<a.length();i++){String v=a.getString(i);if(v.length()>100)throw new IllegalArgumentException("entry size");set.add(v);}
                value=set;
            }
            if(!allowed(group,key,value))throw new IllegalArgumentException("invalid list");
            if(group.equals("ultimate_saved_titles")){
                FarsiPlexTitle t=SavedTitleStore.decode(new JSONObject((String)value));
                if(t==null||!DataTransfer.page(t.url)||t.url.contains("?"))throw new IllegalArgumentException("invalid saved page");
            }
            if(group.equals("ultimate_follows")&&key.startsWith("url_")&&(!DataTransfer.page(String.valueOf(value))||String.valueOf(value).contains("?")))throw new IllegalArgumentException("invalid follow page");
            out.put(key,value);
        }
        return out;
    }
    private static void writeMap(SharedPreferences prefs,java.util.Map<String,?> values){
        SharedPreferences.Editor e=prefs.edit().clear();
        for(java.util.Map.Entry<String,?> x:values.entrySet()){
            Object v=x.getValue();String k=x.getKey();
            if(v instanceof String)e.putString(k,(String)v);
            else if(v instanceof Boolean)e.putBoolean(k,(Boolean)v);
            else if(v instanceof Integer)e.putInt(k,(Integer)v);
            else if(v instanceof Long)e.putLong(k,(Long)v);
            else if(v instanceof Float)e.putFloat(k,(Float)v);
            else if(v instanceof java.util.Set)e.putStringSet(k,(java.util.Set<String>)v);
        }
        if(!e.commit())throw new IllegalStateException("ذخیرهٔ اطلاعات انجام نشد");
    }
    public static String exportAll(Context context)throws Exception{
        JSONArray profiles=new JSONArray();JSONArray original=new ProfileStore(context).list();
        for(int i=0;i<original.length();i++){
            JSONObject o=original.getJSONObject(i);String id=o.getString("id");
            JSONObject safe=new JSONObject().put("name",o.optString("name").substring(0,Math.min(30,o.optString("name").length())))
                .put("avatar",o.optInt("avatar",0))
                .put("data",new JSONObject(DataTransfer.exportData(of(context,DATA,id),new LibraryStore(of(context,LIB,id)))))
                .put("settings",playerSettings(of(context,PLAYER,id)))
                .put("completion",of(context,LIB,id).getInt("completion",97)).put("lists",exportLists(context,id));
            profiles.put(safe);
        }
        String result=new JSONObject().put("format","pooyan-family-backup").put("version",2).put("profiles",profiles).toString();
        if(result.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>MAX_BYTES)throw new IllegalArgumentException("فایل خیلی بزرگ است");return result;
    }
    public static int importAll(Context context,String content)throws Exception{
        if(content==null||content.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>MAX_BYTES)throw new IllegalArgumentException("فایل خیلی بزرگ است");
        JSONObject bundle=new JSONObject(content);if(!"pooyan-family-backup".equals(bundle.optString("format"))||(bundle.optInt("version")!=1&&bundle.optInt("version")!=2))throw new IllegalArgumentException("فرمت پشتیبان ناشناخته");
        JSONArray input=bundle.getJSONArray("profiles");if(input.length()<1||input.length()>8)throw new IllegalArgumentException("تعداد پروفایل نامعتبر");
        ProfileStore registry=new ProfileStore(context);JSONArray existing=registry.list();
        // A fresh install can have a non-default sole profile. Check the actual id and all user lists.
        if(existing.length()!=1)throw new IllegalStateException("بازیابی فقط روی نصب تازه انجام می‌شود.");
        String first=existing.getJSONObject(0).getString("id");
        LibraryStore existingLib=new LibraryStore(of(context,LIB,first));
        if(!existingLib.watched().isEmpty()||!existingLib.resumeList().isEmpty()||!existingLib.bookmarks().isEmpty()||
           !existingLib.completed().isEmpty()||!of(context,DATA,first).getString("favorites","[]").equals("[]"))
            throw new IllegalStateException("بازیابی فقط روی نصب تازهٔ بدون تاریخچه انجام می‌شود.");
        for(String group:LISTS)for(String key:of(context,group+"_",first).getAll().keySet())if(!key.equals("migrated"))throw new IllegalStateException("فهرست‌های فعلی باید حفظ شوند.");
        // Validate every member and group before writing anything.
        for(int i=0;i<input.length();i++){
            JSONObject o=input.getJSONObject(i);String name=o.getString("name");
            if(name.trim().isEmpty()||name.length()>30||o.optInt("avatar",-1)<0||o.optInt("avatar")>5)throw new IllegalArgumentException("پروفایل نامعتبر");
            DataTransfer.validate(o.getJSONObject("data").toString());o.getJSONObject("settings");
            if(bundle.optInt("version")==2){JSONObject lists=o.getJSONObject("lists");for(String group:LISTS)decodeGroup(group,lists.getJSONObject(group));}
        }
        java.util.Map<SharedPreferences,java.util.Map<String,?>> snapshots=new java.util.LinkedHashMap<>();
        SharedPreferences registryPrefs=context.getSharedPreferences("family_profiles",0);
        snapshots.put(registryPrefs,new java.util.HashMap<>(registryPrefs.getAll()));
        java.util.List<String> prefixes=new java.util.ArrayList<>(java.util.Arrays.asList(LIB,DATA,PLAYER));
        for(String group:LISTS)prefixes.add(group+"_");
        try{
        for(int i=0;i<input.length();i++){
            JSONObject o=input.getJSONObject(i);String id;
            if(i==0){id=first;if(!registry.edit(id,o.getString("name"),o.getInt("avatar")))throw new IllegalStateException("پروفایل نامعتبر");}
            else {if(!registry.edit(null,o.getString("name"),o.getInt("avatar")))throw new IllegalStateException("ظرفیت پروفایل تمام شد");JSONArray updated=registry.list();id=updated.getJSONObject(updated.length()-1).getString("id");}
            for(String prefix:prefixes){SharedPreferences prefs=of(context,prefix,id);snapshots.put(prefs,new java.util.HashMap<>(prefs.getAll()));}
            LibraryStore library=new LibraryStore(of(context,LIB,id));library.completion(o.optInt("completion",97));
            DataTransfer.importData(o.getJSONObject("data").toString(),of(context,DATA,id),library);
            if(bundle.optInt("version")==2){JSONObject lists=o.getJSONObject("lists");for(String group:LISTS){java.util.Map<String,Object> values=decodeGroup(group,lists.getJSONObject(group));values.put("migrated",true);writeMap(of(context,group+"_",id),values);}}
            JSONObject s=o.getJSONObject("settings");SharedPreferences.Editor edit=of(context,PLAYER,id).edit();
            edit.putBoolean("autoplay",s.optBoolean("autoplay",true));edit.putInt("countdown",Math.max(5,Math.min(20,s.optInt("countdown",10))));
            String voice=s.optString("voice","fa-IR");edit.putString("voice",voice.equals("en-US")?voice:"fa-IR");
            edit.putFloat("subtitle_size",Math.max(.8f,Math.min(1.5f,(float)s.optDouble("subtitle_size",1))));
            edit.putInt("subtitle_delay",Math.max(0,Math.min(5000,s.optInt("subtitle_delay",0))));
            edit.putFloat("subtitle_position",Math.max(.05f,Math.min(.3f,(float)s.optDouble("subtitle_position",.14))));
            edit.putInt("subtitle_style",Math.max(0,Math.min(2,s.optInt("subtitle_style",0))));
            edit.putBoolean("subtitle_off",s.optBoolean("subtitle_off",false));
            for(String k:new String[]{"audio","text"}){String val=s.optString(k,"");if(val.matches("[A-Za-z-]{0,23}"))edit.putString(k,val);}
            edit.apply();
        }
                registry.select(first);return input.length();
        }catch(Exception failure){
            for(java.util.Map.Entry<SharedPreferences,java.util.Map<String,?>> entry:snapshots.entrySet()){
                try{writeMap(entry.getKey(),entry.getValue());}catch(Exception rollbackError){android.util.Log.w("FamilyBackup","rollback failed",rollbackError);}
            }
            throw failure;
        }
    }
}
