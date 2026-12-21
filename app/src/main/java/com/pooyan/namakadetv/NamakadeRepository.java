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
/** Optional public catalog adapter. Only explicit public HTML5 media is considered, then independently probed. */
public final class NamakadeRepository {
    private final Activity activity;
    private final ExecutorService executor=Executors.newFixedThreadPool(2);
    private volatile boolean closed;
    public NamakadeRepository(Activity a){activity=a;}
    private void post(Runnable task){
        if(closed||activity.isFinishing()||activity.isDestroyed())return;
        activity.runOnUiThread(()->{if(!closed&&!activity.isFinishing()&&!activity.isDestroyed())task.run();});
    }
    private Document fetch(String url)throws IOException{
        String current=NamakadeCatalog.safeUrl(url);
        if(current.isEmpty())throw new IOException("مسیر اطلاعات معتبر نیست");
        for(int hop=0;hop<3;hop++){
            Connection.Response r=Jsoup.connect(current).userAgent(FarsiPlexPlayback.CLIENT)
                .ignoreHttpErrors(true).followRedirects(false).timeout(9000).maxBodySize(1600000).execute();
            int status=r.statusCode();
            if(status>=300&&status<400){
                String location=r.header("Location");
                if(location==null)throw new IOException("هدایت ناقص");
                try{
                    String next=new java.net.URI(current).resolve(location).toString();
                    current=NamakadeCatalog.safeUrl(next);
                }catch(Exception ex){current="";}
                if(current.isEmpty())throw new IOException("هدایت نامعتبر");
                continue;
            }
            if(status!=200||r.contentType()==null||!r.contentType().toLowerCase(java.util.Locale.ROOT).contains("text/html"))
                throw new IOException("منبع فهرست در دسترس نیست");
            return r.parse();
        }
        throw new IOException("هدایت‌های بیش از حد");
    }
    public void list(String kind,int page,FarsiPlexRepository.Result callback){
        if(closed||executor.isShutdown())return;
        try{executor.execute(()->{
            List<FarsiPlexTitle> titles=new ArrayList<>();String error=null;
            // This source's static catalog pages have no verified pagination contract yet.
            if(page==1)try{String url=NamakadeCatalog.start(kind);titles=NamakadeCatalog.listing(fetch(url).outerHtml(),url,kind);}
            catch(Exception e){error="منبع کمکی موقتاً در دسترس نیست";}
            List<FarsiPlexTitle> r=titles;String msg=error;
            post(()->callback.receive(r,msg));
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    public void search(String text,FarsiPlexRepository.Result callback){
        if(text==null||text.trim().isEmpty()){callback.receive(new ArrayList<>(),null);return;}
        if(closed||executor.isShutdown())return;
        try{executor.execute(()->{
            List<FarsiPlexTitle> found=new ArrayList<>();String error=null;
            try{
                String url=NamakadeCatalog.BASE+"/search?page=livesearch&searchField="+java.net.URLEncoder.encode(SearchPolicy.normalize(text),"UTF-8");
                Connection.Response response=Jsoup.connect(url).userAgent(FarsiPlexPlayback.CLIENT).method(Connection.Method.POST).followRedirects(false).ignoreHttpErrors(true).timeout(9000).maxBodySize(600000).execute();
                if(response.statusCode()!=200||response.contentType()==null||!response.contentType().toLowerCase(java.util.Locale.ROOT).contains("text/html"))throw new IOException("public search unavailable");
                found=NamakadeCatalog.searchListing(response.body());
            }catch(Exception e){error="جست‌وجوی یکی از منابع در دسترس نیست؛ نتیجه‌های سایر منابع نمایش داده می‌شوند.";}
            List<FarsiPlexTitle> result=found;String message=error;post(()->callback.receive(result,message));
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    public void detail(FarsiPlexTitle item,FarsiPlexRepository.DetailResult cb){
        if(closed||executor.isShutdown())return;
        try{executor.execute(()->{
            FarsiPlexTitle title=item;String error=null;
            try{
                title=NamakadeCatalog.details(fetch(item.url).outerHtml(),item.url,item.kind);
                CatalogMetadata.inherit(title,item);
                if(!title.publicStream.isEmpty()&&!MediaProbe.valid(title.publicStream)){
                    title.publicStream="";title.playbackError="سرور پخش، رسانهٔ قابل‌خواندن ارائه نکرد؛ ممکن است لینک منقضی یا دسترسی محدود باشد.";
                }
            }catch(Exception e){error="دریافت جزئیات این عنوان ممکن نشد";}
            FarsiPlexTitle result=title;String msg=error;
            post(()->cb.receive(result,msg));
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    public void close(){closed=true;executor.shutdownNow();}
}
