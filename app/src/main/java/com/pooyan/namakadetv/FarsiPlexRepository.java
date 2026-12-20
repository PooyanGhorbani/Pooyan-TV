package com.pooyan.namakadetv;

import android.app.Activity;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One public metadata source only; no authentication bypasses or third-party catalog sources. */
public final class FarsiPlexRepository {
    public interface Result { void receive(List<FarsiPlexTitle> values,String error); }
    public interface DetailResult { void receive(FarsiPlexTitle value,String error); }
    private final Activity activity;
    private final ExecutorService executor=Executors.newFixedThreadPool(2);
    public FarsiPlexRepository(Activity activity){this.activity=activity;}
    private Document fetch(String url)throws IOException{
        return fetch(url, Jsoup.newSession(), FarsiPlexPlayback.deadline());
    }
    private static Document fetch(String url, Connection session, long deadline)throws IOException{
        String current=FarsiPlexUrlPolicy.normalize(FarsiPlexUrlPolicy.SITE,url);
        if(current.isEmpty())throw new IOException("آدرس خارج از FarsiPlex است.");
        for(int hop=0;hop<3;hop++){
            Connection.Response response=session.newRequest().url(current)
                .userAgent(FarsiPlexPlayback.CLIENT)
                .timeout(FarsiPlexPlayback.timeout(deadline,11000)).maxBodySize(1_800_000).ignoreHttpErrors(true)
                .followRedirects(false).execute();
            int status=response.statusCode();
            if(status>=300&&status<400){
                String location=response.header("Location");
                String next=FarsiPlexUrlPolicy.normalize(current,location);
                if(next.isEmpty())throw new IOException("هدایت به دامنهٔ ناشناس مسدود شد.");
                current=next;continue;
            }
            if(status!=200)throw new IOException("FarsiPlex: HTTP "+status);
            String contentType=response.contentType();
            if(contentType==null||!contentType.toLowerCase(java.util.Locale.ROOT).contains("text/html"))throw new IOException("صفحهٔ HTML دریافت نشد.");
            return response.parse();
        }
        throw new IOException("هدایت‌های بیش از حد");
    }
    /** One exact provider page only. No catalog search, unrelated sources or shared session. */
    static FarsiPlexPlayback.Result refresh(PlaybackCandidate previous) throws IOException {
        if (!PlaybackRecovery.provider(previous)) throw new IOException("Invalid title");
        long deadline=FarsiPlexPlayback.deadline();
        Connection session=Jsoup.newSession();
        Document document=fetch(previous.page,session,deadline);
        if (!PlaybackRecovery.samePage(previous.page,document.location()))
            throw new IOException("Title changed");
        if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
        return FarsiPlexPlayback.resolveDetailed(document,session,deadline);
    }

    public void list(String kind,int page,Result callback){
        executor.execute(()->{
            List<FarsiPlexTitle> items=new ArrayList<>();String error=null;
            try{
                String url=FarsiPlexUrlPolicy.publicList(kind,page);
                items=FarsiPlexParser.listing(fetch(url).outerHtml(),url,kind);
                if(items.isEmpty())error="هیچ عنوانی از سایت دریافت نشد؛ ممکن است ساختار صفحه تغییر کرده باشد.";
            }catch(Exception e){error="ارتباط با FarsiPlex برقرار نشد: "+e.getMessage();}
            List<FarsiPlexTitle> finalItems=items;String finalError=error;
            activity.runOnUiThread(()->callback.receive(finalItems,finalError));
        });
    }
    public void detail(FarsiPlexTitle item,DetailResult callback){
        executor.execute(()->{
            FarsiPlexTitle res=item;String error=null;
            try{
                long deadline=FarsiPlexPlayback.deadline();
                Connection session=Jsoup.newSession();
                Document document=fetch(item.url,session,deadline);
                res=FarsiPlexParser.details(document.outerHtml(),item.url,item.kind);
                if(!res.publicStream.isEmpty() && !MediaProbe.inspect(res.publicStream,
                        MediaProbe.providerMedia(res.publicStream),FarsiPlexPlayback.timeout(deadline,6000)).valid)
                    res.publicStream="";
                if(res.publicStream.isEmpty()&&!"series".equals(item.kind)){
                    FarsiPlexPlayback.Result playback=FarsiPlexPlayback.resolveDetailed(document,session,deadline);
                    res.publicStream=playback.media;res.playbackError=playback.error;res.candidates.addAll(playback.candidates);
                    res.trialStreams.addAll(playback.trials);
                    if (playback.syntheticDns) new UltimateDiagnostics(activity).count("virtual_dns");
                }
                CatalogMetadata.inherit(res,item);
            }catch(Exception e){error="دریافت جزئیات ممکن نشد: "+e.getMessage();}
            FarsiPlexTitle result=res;String msg=error;
            activity.runOnUiThread(()->callback.receive(result,msg));
        });
    }
    public void search(String query,Result callback){
        executor.execute(()->{
            List<FarsiPlexTitle> items=new ArrayList<>();String error=null;
            try{
                String url="https://farsiplex.com/?s="+java.net.URLEncoder.encode(SearchPolicy.normalize(query),"UTF-8");
                Connection.Response response=Jsoup.connect(url).userAgent(FarsiPlexPlayback.CLIENT).followRedirects(false).timeout(11000).maxBodySize(1800000).ignoreHttpErrors(true).execute();
                if(response.statusCode()!=200)throw new IOException("HTTP "+response.statusCode());
                String html=response.body();items.addAll(FarsiPlexParser.listing(html,url,"movie"));items.addAll(FarsiPlexParser.listing(html,url,"series"));
            }catch(Exception e){error="جست‌وجوی سایت انجام نشد؛ دوباره تلاش کنید.";}
            List<FarsiPlexTitle> result=items;String message=error;
            activity.runOnUiThread(()->callback.receive(result,message));
        });
    }
    public void close(){executor.shutdownNow();}
}



