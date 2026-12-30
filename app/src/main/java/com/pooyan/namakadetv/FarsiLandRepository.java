package com.pooyan.namakadetv;

import android.app.Activity;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

/** Independent, bounded public metadata source. Playback remains with the existing FarsiPlex provider. */
final class FarsiLandRepository {
    private final Activity activity;
    private final ExecutorService pool=Executors.newFixedThreadPool(2);
    private volatile boolean closed;
    FarsiLandRepository(Activity activity){this.activity=activity;}
    private void post(Runnable work){
        if(!closed&&!activity.isFinishing()&&!activity.isDestroyed())
            activity.runOnUiThread(()->{if(!closed&&!activity.isFinishing()&&!activity.isDestroyed())work.run();});
    }
    private void submit(Runnable work){if(!closed)try{pool.execute(work);}catch(java.util.concurrent.RejectedExecutionException ignored){}}
    private Document fetch(String url,long deadline)throws IOException{
        String current=url;
        for(int i=0;i<3;i++){
            if(!FarsiLandCatalog.catalogRequest(current))throw new IOException("Unapproved catalog URL");
            Connection.Response r=Jsoup.connect(current).userAgent(FarsiPlexPlayback.CLIENT)
                  .followRedirects(false).ignoreHttpErrors(true).maxBodySize(1600000)
                  .timeout(FarsiPlexPlayback.timeout(deadline,5000)).execute();
            if(r.statusCode()>=300&&r.statusCode()<400){
                current=FarsiLandCatalog.trusted(current,r.header("Location"));continue;
            }
            if(r.statusCode()!=200||r.contentType()==null||!r.contentType().toLowerCase(Locale.ROOT).contains("text/html"))
                throw new IOException("FarsiLand: HTTP "+r.statusCode());
            return r.parse();
        }
        throw new IOException("Too many redirects");
    }
    void list(String kind,int page,FarsiPlexRepository.Result cb){
        submit(()->{
            Map<String,FarsiPlexTitle> results=new LinkedHashMap<>();
            String error=null;long deadline=System.nanoTime()+15_000_000_000L;
            for(String url:FarsiLandCatalog.lists(kind,page))try{
                for(FarsiPlexTitle t:FarsiLandCatalog.listing(fetch(url,deadline),kind))results.putIfAbsent(t.url,t);
            }catch(Exception e){error="فهرست فارسی‌لند موقتاً در دسترس نیست.";}
            List<FarsiPlexTitle> items=new ArrayList<>(results.values());String err=items.isEmpty()?error:null;
            post(()->cb.receive(items,err));
        });
    }
    void search(String text,FarsiPlexRepository.Result cb){
        submit(()->{
            List<FarsiPlexTitle> results=new ArrayList<>();String error=null;
            try{
                Document doc=fetch(FarsiLandCatalog.search(text),System.nanoTime()+8_000_000_000L);
                results.addAll(FarsiLandCatalog.listing(doc,"movie"));
                results.addAll(FarsiLandCatalog.listing(doc,"series"));
            }catch(Exception e){error="جست‌وجوی فارسی‌لند موقتاً در دسترس نیست.";}
            String err=error;post(()->cb.receive(results,err));
        });
    }
    void metadata(FarsiPlexTitle seed,FarsiPlexRepository.DetailResult cb){
        submit(()->{
            FarsiPlexTitle result=seed;String error=null;
            try{result=FarsiLandCatalog.details(fetch(seed.url,System.nanoTime()+7_000_000_000L),seed);}
            catch(Exception e){error="جزئیات فارسی‌لند موقتاً در دسترس نیست.";}
            FarsiPlexTitle title=result;String err=error;post(()->cb.receive(title,err));
        });
    }
    void close(){closed=true;pool.shutdownNow();}
}
