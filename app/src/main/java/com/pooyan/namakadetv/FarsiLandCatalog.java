package com.pooyan.namakadetv;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

/** Public catalog metadata only; never decodes redirect tokens, signs in or extracts media. */
public final class FarsiLandCatalog {
    private static final String SITE="https://farsiland.com";
    private static final Pattern YEAR=Pattern.compile("\\b(?:19|20)\\d{2}\\b");
    private FarsiLandCatalog(){}
    static String trusted(String base,String raw){
        if(raw==null||raw.isEmpty()||raw.length()>1800)return "";
        try {
            URI u=URI.create(base).resolve(raw).normalize();
            String h=u.getHost();
            if(!"https".equalsIgnoreCase(u.getScheme())||u.getRawUserInfo()!=null||u.getPort()!=-1||
               (!"farsiland.com".equalsIgnoreCase(h)&&!"www.farsiland.com".equalsIgnoreCase(h)))return "";
            String p=u.getRawPath(); if(p==null||p.isEmpty())p="/";
            if(p.contains("%")||!p.matches("/[A-Za-z0-9._/-]*"))return "";
            return SITE+p+(u.getRawQuery()==null?"":"?"+u.getRawQuery());
        }catch(Exception e){return "";}
    }
    public static String kind(String raw){
        String url=trusted(SITE,raw);
        if(url.isEmpty()||URI.create(url).getRawQuery()!=null)return "";
        String path=URI.create(url).getPath();
        if(path.matches("/movies/[^/]+/?"))return "movie";
        if(path.matches("/(?:tvshows|series)/[^/]+/?"))return "series";
        if(path.matches("/episodes/[^/]+/?"))return "episode";
        return "";
    }
    static String page(String raw){
        String url=trusted(SITE,raw);
        if(kind(url).isEmpty())return "";
        return url.endsWith("/")?url:url+"/";
    }
    static List<String> lists(String kind,int n){
        if(n<1||n>10)return java.util.Collections.emptyList();
        String tail=n==1?"":"page/"+n+"/";
        if("movie".equals(kind))return java.util.Arrays.asList(SITE+"/iran-movie-2025/"+tail,SITE+"/old-iranian-movies/"+tail,SITE+"/genre/animation/"+tail);
        if("series".equals(kind))return java.util.Arrays.asList(SITE+"/series-26/"+tail,SITE+"/iranian-series/"+tail);
        return java.util.Collections.emptyList();
    }
    static String search(String q)throws java.io.UnsupportedEncodingException {
        return SITE+"/?s="+java.net.URLEncoder.encode(q.trim(),"UTF-8");
    }
    static boolean catalogRequest(String url){
        String t=trusted(SITE,url);
        if(t.isEmpty())return false;
        URI u=URI.create(t);
        if(!kind(t).isEmpty())return true;
        String p=u.getPath(),q=u.getRawQuery();
        if("/".equals(p))return q!=null&&q.matches("s=[^&]{1,600}");
        return q==null&&p.matches("/(?:iran-movie-2025|old-iranian-movies|series-26|iranian-series|genre/animation)(?:/page/[1-9][0-9]?)?/?");
    }
    static List<FarsiPlexTitle> listing(Document doc,String kind){
        Map<String,FarsiPlexTitle> out=new LinkedHashMap<>();
        for(Element a:doc.select("a[href]")){
            String url=page(a.absUrl("href"));
            if(!kind.equals(kind(url))||out.containsKey(url))continue;
            Element card=a.closest("article,.item,[id^=post-]");
            if(card==null)card=a.parent();
            Element image=a.selectFirst("img[alt]");
            if(image==null&&card!=null)image=card.selectFirst("img[alt]");
            Element h=card==null?null:card.selectFirst("h3,h2,h4,.title");
            String name=h==null?"":h.text().trim();
            if(name.isEmpty()&&image!=null)name=image.attr("alt").trim();
            if(name.isEmpty())name=a.text().trim();
            if(name.length()<2||name.length()>140||name.equalsIgnoreCase("image"))continue;
            FarsiPlexTitle item=new FarsiPlexTitle(url,kind,name);
            CatalogMetadata.card(item,card);
            if(image!=null)for(String attr:new String[]{"data-src","data-lazy-src","src"}){
                String poster=image.absUrl(attr);
                if(ImageUrlPolicy.allowedFor(url,poster)){item.poster=poster;break;}
            }
            out.put(url,item);
            if(out.size()>=90)break;
        }
        return new ArrayList<>(out.values());
    }
    static FarsiPlexTitle details(Document doc,FarsiPlexTitle seed){
        FarsiPlexTitle t=new FarsiPlexTitle(seed.url,seed.kind,seed.name);
        Element heading=doc.selectFirst(".sheader h1,.sheader h2,h1");
        if(heading!=null&&!heading.text().trim().isEmpty())t.name=heading.text().trim();
        CatalogMetadata.details(t,PublicTitleMetadata.from(doc));
        CatalogMetadata.card(t,doc.selectFirst(".sheader"));
        Element date=doc.selectFirst(".sheader .date,.sheader .extra,.release-date");
        if(date!=null&&t.year.isEmpty()){Matcher m=YEAR.matcher(date.text());if(m.find())t.year=m.group();}
        Element original=doc.selectFirst(".sheader h3,.original-title,.original");
        if(original!=null&&!original.text().trim().isEmpty())for(String n:original.text().split(" / "))if(!n.trim().isEmpty())t.aliases.add(n.trim());
        Element img=doc.selectFirst("meta[property=og:image]");
        if(img!=null){String url=img.absUrl("content");if(ImageUrlPolicy.allowedFor(seed.url,url))t.poster=url;}
        if(t.poster.isEmpty())for(Element p:doc.select(".sheader img[src],.poster img[src]")){
            String url=p.absUrl("src");if(ImageUrlPolicy.allowedFor(seed.url,url)){t.poster=url;break;}
        }
        Element summary=doc.selectFirst(".wp-content,.description,.entry-content");
        if(summary!=null){String s=summary.text();t.description=s.substring(0,Math.min(780,s.length()));}
        Element genre=doc.selectFirst(".sgeneros a,.sheader a[href*=/genre/]");
        if(genre!=null&&t.genre.isEmpty())t.genre=genre.text();
        CatalogMetadata.inherit(t,seed);
        if("series".equals(seed.kind)){
            Element seasons=doc.selectFirst("#seasons,.seasons");
            if(seasons!=null){
                java.util.Set<String> seen=new java.util.HashSet<>();
                for(Element a:seasons.select("a[href]")){
                    String url=page(a.absUrl("href"));
                    String name=a.text().trim();
                    if(!"episode".equals(kind(url))||name.isEmpty()||!seen.add(url))continue;
                    FarsiPlexTitle ep=new FarsiPlexTitle(url,"episode",name);
                    Element row=a.closest("li");
                    Element number=row==null?null:row.selectFirst(".numerando");
                    if(number!=null){
                        Matcher m=Pattern.compile("(\\d+)\\s*-\\s*(\\d+)").matcher(number.text());
                        if(m.find())try{ep.season=Integer.parseInt(m.group(1));ep.episode=Integer.parseInt(m.group(2));}catch(NumberFormatException ignored){}
                    }
                    ep.poster=t.poster;t.episodes.add(ep);
                    if(t.episodes.size()>=250)break;
                }
            }
        }
        return t;
    }
    /** Known year/ID + exact title identity; ambiguous or missing metadata stays unavailable. */
    static FarsiPlexTitle uniqueMatch(FarsiPlexTitle owner,List<FarsiPlexTitle> values){
        FarsiPlexTitle match=null;
        for(FarsiPlexTitle v:values){
            if(!owner.kind.equals(FarsiPlexUrlPolicy.mediaType(v.url))||!UltimateIdentity.sameTitle(owner,v))continue;
            if(match!=null&&!match.url.equals(v.url))return null;
            match=v;
        }
        return match;
    }
}
