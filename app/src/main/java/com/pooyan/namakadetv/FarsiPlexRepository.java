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
    private volatile boolean closed;
    public FarsiPlexRepository(Activity activity){this.activity=activity;}
    private void post(Runnable task){
        if(closed||activity.isFinishing()||activity.isDestroyed())return;
        activity.runOnUiThread(()->{if(!closed&&!activity.isFinishing()&&!activity.isDestroyed())task.run();});
    }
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
        if(closed||executor.isShutdown())return;
        try{executor.execute(()->{
            List<FarsiPlexTitle> items=new ArrayList<>();String error=null;
            try{
                String url=FarsiPlexUrlPolicy.publicList(kind,page);
                items=FarsiPlexParser.listing(fetch(url).outerHtml(),url,kind);
                if(items.isEmpty())error="هیچ عنوانی از سایت دریافت نشد؛ ممکن است ساختار صفحه تغییر کرده باشد.";
            }catch(Exception e){error="ارتباط با FarsiPlex برقرار نشد: "+e.getMessage();}
            List<FarsiPlexTitle> finalItems=items;String finalError=error;
            post(()->callback.receive(finalItems,finalError));
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    /** Fetch public identity only, before permitting a cross-catalog playback lookup. */
    void metadata(FarsiPlexTitle item,DetailResult callback){
        if(closed||executor.isShutdown())return;
        try{executor.execute(()->{
            FarsiPlexTitle resolved=null;String error=null;
            try{
                Document doc=fetch(item.url,Jsoup.newSession(),System.nanoTime()+5_000_000_000L);
                resolved=FarsiPlexParser.details(doc.outerHtml(),item.url,item.kind);
                resolved.publicStream="";CatalogMetadata.inherit(resolved,item);
            }catch(Exception e){error="اطلاعات هویتی منبع پخش دریافت نشد.";}
            FarsiPlexTitle value=resolved;String err=error;post(()->callback.receive(value,err));
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    public void detail(FarsiPlexTitle item,DetailResult callback){
        if(closed||executor.isShutdown())return;
        try{executor.execute(()->{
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
            post(()->callback.receive(result,msg));
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    private static String safeSearchRedirect(String base,String location){
        if(location==null||location.trim().isEmpty())return "";
        try{
            java.net.URI resolved=new java.net.URI(base).resolve(location.trim()).normalize();
            String host=resolved.getHost();
            if(!"https".equalsIgnoreCase(resolved.getScheme())||host==null
                    ||!("farsiplex.com".equalsIgnoreCase(host)||"www.farsiplex.com".equalsIgnoreCase(host))
                    ||resolved.getRawUserInfo()!=null||resolved.getPort()!=-1)return "";
            String path=resolved.getRawPath();if(path==null||path.isEmpty())path="/";
            String query=resolved.getRawQuery();
            return "https://farsiplex.com"+path+(query==null||query.isEmpty()?"":"?"+query);
        }catch(Exception e){return "";}
    }
    public void search(String query,Result callback){
        if(closed||executor.isShutdown())return;
        try{executor.execute(()->{
            List<FarsiPlexTitle> items=new ArrayList<>();String error=null;
            try{
                String current="https://farsiplex.com/?s="+java.net.URLEncoder.encode(SearchPolicy.normalize(query),"UTF-8");
                Connection.Response response=null;
                for(int hop=0;hop<3;hop++){
                    response=Jsoup.connect(current).userAgent(FarsiPlexPlayback.CLIENT).followRedirects(false).timeout(11000).maxBodySize(1800000).ignoreHttpErrors(true).execute();
                    int status=response.statusCode();
                    if(status>=300&&status<400){
                        String next=safeSearchRedirect(current,response.header("Location"));
                        if(next.isEmpty())throw new IOException("هدایت نامعتبر");
                        current=next;continue;
                    }
                    break;
                }
                if(response==null||response.statusCode()!=200)throw new IOException("HTTP "+(response==null?0:response.statusCode()));
                String ct=response.contentType();
                if(ct==null||!ct.toLowerCase(java.util.Locale.ROOT).contains("text/html"))throw new IOException("صفحهٔ HTML دریافت نشد.");
                String html=response.body();items.addAll(FarsiPlexParser.listing(html,current,"movie"));items.addAll(FarsiPlexParser.listing(html,current,"series"));
            }catch(Exception e){error="جست‌وجوی سایت انجام نشد؛ دوباره تلاش کنید.";}
            List<FarsiPlexTitle> result=items;String message=error;
            post(()->callback.receive(result,message));
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    public void close(){closed=true;executor.shutdownNow();}
}



