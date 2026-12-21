package com.pooyan.namakadetv;
import org.jsoup.nodes.Element;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
/** Reads explicitly labelled, public title metadata. Missing data stays unknown. */
final class CatalogMetadata {
    private static final Pattern YEAR=Pattern.compile("(?<![0-9])(?:19|20)[0-9]{2}(?![0-9])");
    private CatalogMetadata(){}
    static void card(FarsiPlexTitle t,Element card){
        if(card==null)return;
        String year=card.attr("data-year");
        Element y=card.selectFirst("[itemprop=datePublished], [data-year], .year, .release-year, .release_year, .released");
        if(y!=null&&year.isEmpty())year=y.hasAttr("content")?y.attr("content"):y.hasAttr("data-year")?y.attr("data-year"):y.text();
        Matcher m=YEAR.matcher(year);
        if(m.find()&&t.year.isEmpty())t.year=m.group();
        if(t.year.isEmpty()){
            m=Pattern.compile("(?iu)(?:release year|year|سال ساخت|سال انتشار|سال)\\s*[:：]\\s*((?:19|20)[0-9]{2})").matcher(card.text());
            if(m.find())t.year=m.group(1);
        }
        Element g=card.selectFirst("[itemprop=genre], .genre, a[href*=genres/]");
        if(g!=null)t.genre=g.hasAttr("content")?g.attr("content"):g.text();
        if(t.genre.isEmpty()){
            m=Pattern.compile("(?iu)(?:Genre|ژانر)\\s*[:：]\\s*([^|·]{1,60})").matcher(card.text());
            if(m.find())t.genre=m.group(1).replaceAll("(?i)Watch Now.*$","").trim();
        }
        Element r=card.selectFirst("[itemprop=ratingValue]");
        if(r!=null)t.rating=r.hasAttr("content")?r.attr("content"):r.text();
        Element age=card.selectFirst("[itemprop=contentRating]");
        if(age!=null)t.ageRating=age.hasAttr("content")?age.attr("content"):age.text();
        String id=card.attr("data-imdb-id");
        if(id.matches("tt[0-9]{7,12}"))t.stableId=id;
    }
    static void details(FarsiPlexTitle t,PublicTitleMetadata.Details m){
        if(!m.year.isEmpty())t.year=m.year;
        if(!m.genre.isEmpty())t.genre=m.genre;
        if(!m.ageRating.isEmpty())t.ageRating=m.ageRating;
        if(!m.stableId.isEmpty())t.stableId=m.stableId;
        if(!m.rating.isEmpty())t.rating=m.rating;
        if(!m.runtime.isEmpty())t.runtime=m.runtime;
        if(!m.cast.isEmpty())t.cast=m.cast;
    }
    static void inherit(FarsiPlexTitle result,FarsiPlexTitle seed){
        if(result.year.isEmpty())result.year=seed.year;
        if(result.stableId.isEmpty())result.stableId=seed.stableId;
        if(result.poster.isEmpty())result.poster=seed.poster;
        if(result.genre.isEmpty())result.genre=seed.genre;
        if(result.ageRating.isEmpty())result.ageRating=seed.ageRating;
        if(result.rating.isEmpty())result.rating=seed.rating;
        if(!result.name.equals(seed.name)&&!seed.name.isEmpty()&&!result.aliases.contains(seed.name))result.aliases.add(seed.name);
        if(result.season==0)result.season=seed.season;
        if(result.episode==0)result.episode=seed.episode;
    }
}
