package com.pooyan.namakadetv;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** Genuine published JSON-LD metadata only; ratings/cast never invented. */
public final class PublicTitleMetadata {
    private PublicTitleMetadata(){}
    public static final class Details {public String rating="",cast="",runtime="",year="",genre="",ageRating="",stableId="";}
    public static Details from(Document page){
        Details out=new Details();if(page==null)return out;
        for(Element script:page.select("script[type=application/ld+json]")){
            if(script.data().length()>100000)continue;
            try{
                Object root=new org.json.JSONTokener(script.data()).nextValue();
                parse(root,out,0);
                if(!out.year.isEmpty()||!out.stableId.isEmpty())break;
            }catch(Exception e){android.util.Log.w("PublicTitleMetadata","operation failed (ignored)",e);}
        }
        return out;
    }
    private static void parse(Object node,Details result,int depth){
        if(depth>3||node==null)return;
        if(node instanceof JSONArray){JSONArray a=(JSONArray)node;for(int i=0;i<Math.min(a.length(),12);i++)parse(a.opt(i),result,depth+1);return;}
        if(!(node instanceof JSONObject))return;JSONObject o=(JSONObject)node;
        Object type=o.opt("@type");String typeName=type==null?"":type.toString();
        if(typeName.contains("Movie")||typeName.contains("TVSeries")||typeName.contains("TVEpisode")){
            String date=o.optString("datePublished",o.optString("releaseDate",""));
            if(date.matches("(?:19|20)[0-9]{2}(?:-.*)?"))result.year=date.substring(0,4);
            result.ageRating=o.isNull("contentRating")?"":o.optString("contentRating","");
            Object genre=o.opt("genre");
            if(genre instanceof JSONArray){JSONArray a=(JSONArray)genre;List<String> genres=new ArrayList<>();for(int i=0;i<Math.min(10,a.length());i++){String g=a.optString(i,"");if(!g.isEmpty())genres.add(g);}result.genre=String.join(", ",genres);}
            else if(genre instanceof String)result.genre=(String)genre;
            Object same=o.opt("sameAs");
            JSONArray links=same instanceof JSONArray?(JSONArray)same:new JSONArray().put(same);
            for(int i=0;i<Math.min(12,links.length());i++){
                String link=links.optString(i,"");
                java.util.regex.Matcher m=java.util.regex.Pattern.compile("^https://(?:www[.])?imdb[.]com/title/(tt[0-9]{7,12})(?:/.*)?$").matcher(link);
                if(m.matches()){String id=m.group(1);if(result.stableId.isEmpty())result.stableId=id;else if(!result.stableId.equals(id)){result.stableId="";break;}}
            }
            JSONObject ratings=o.optJSONObject("aggregateRating");
            if(ratings!=null){double score=ratings.optDouble("ratingValue",-1);double maximum=ratings.optDouble("bestRating",10);
                if(score>=0&&score<=maximum&&maximum>=1&&maximum<=10)result.rating=String.format(java.util.Locale.US,"%.1f / %.0f",score,maximum);
            }
            String duration=o.optString("duration","");if(duration.matches("PT[0-9]{1,3}H[0-9]{1,2}M")||duration.matches("PT[0-9]{1,3}M"))result.runtime=duration;
            Object actor=o.opt("actor");List<String> names=new ArrayList<>();
            if(actor instanceof JSONArray){JSONArray a=(JSONArray)actor;for(int i=0;i<Math.min(5,a.length());i++)addName(a.opt(i),names);}
            else addName(actor,names);
            if(!names.isEmpty())result.cast=String.join("، ",names);
        }
        parse(o.opt("@graph"),result,depth+1);
    }
    private static void addName(Object actor,List<String> out){if(actor instanceof JSONObject){String n=((JSONObject)actor).optString("name","").trim();if(!n.isEmpty()&&n.length()<=80)out.add(n);}}
}
