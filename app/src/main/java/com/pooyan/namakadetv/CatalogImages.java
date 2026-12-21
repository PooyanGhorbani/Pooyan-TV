package com.pooyan.namakadetv;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import okhttp3.ConnectionPool;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Bounded, on-demand metadata art with RAM + disk cache; never sends user tokens/cookies to image hosts. */
public final class CatalogImages {
    private final Activity activity;
    private final PosterDiskCache disk;
    private final ExecutorService pool=Executors.newFixedThreadPool(3);
    /** One eighth of the app heap, kept between 12 and 48 MB, so low-memory TVs are not starved and big ones cache more. */
    private static int cacheKilobytes(){
        long eighth=Runtime.getRuntime().maxMemory()/8/1024;
        return (int)Math.max(12*1024L,Math.min(48*1024L,eighth));
    }
    private final LruCache<String,Bitmap> memory=new LruCache<String,Bitmap>(cacheKilobytes()){
        @Override protected int sizeOf(String k,Bitmap b){return Math.max(1,b.getByteCount()/1024);}
    };
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .connectTimeout(7500, TimeUnit.MILLISECONDS)
        .readTimeout(7500, TimeUnit.MILLISECONDS)
        .connectionPool(new ConnectionPool(5, 2, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .build();
    private static final java.util.Set<CatalogImages> INSTANCES =
        java.util.Collections.newSetFromMap(new java.util.WeakHashMap<CatalogImages,Boolean>());
    public CatalogImages(Activity a){
        activity=a;
        disk=PosterDiskCache.forContext(a);
        synchronized(INSTANCES){INSTANCES.add(this);}
    }
    public static void clearAllMemory(){synchronized(INSTANCES){for(CatalogImages image:INSTANCES)image.memory.evictAll();}}
    public static void clearAllDisk(Context context){PosterDiskCache.forContext(context).clear();}
    private static boolean isPoster(String url){return ImageUrlPolicy.allowed(url);}
    private final java.util.Set<String> inFlight=new java.util.HashSet<>();
    private final java.util.Map<String,Long> failedUntil=new java.util.HashMap<>();
    // Store callbacks on their own view. A weak-key map still retains views through callback values.
    private static final class Binding {
        final String url;
        final android.view.View.OnAttachStateChangeListener attach;
        final android.view.ViewTreeObserver.OnPreDrawListener draw;
        Binding(String url, android.view.View.OnAttachStateChangeListener attach,
                android.view.ViewTreeObserver.OnPreDrawListener draw){
            this.url=url; this.attach=attach; this.draw=draw;
        }
    }
    public void clear(ImageView view){
        if(view==null)return;
        Binding old=(Binding)view.getTag(R.id.poster_binding);
        if(old!=null){
            view.removeOnAttachStateChangeListener(old.attach);
            if(view.getViewTreeObserver().isAlive())view.getViewTreeObserver().removeOnPreDrawListener(old.draw);
            view.setTag(R.id.poster_binding,null);
        }
        view.setImageDrawable(null);
    }
    public void load(ImageView view,String url){
        Binding old=(Binding)view.getTag(R.id.poster_binding);
        if(old!=null){
            view.removeOnAttachStateChangeListener(old.attach);
            if(view.getViewTreeObserver().isAlive())view.getViewTreeObserver().removeOnPreDrawListener(old.draw);
            view.setTag(R.id.poster_binding,null);
        }
        if(old==null || !old.url.equals(url))view.setImageDrawable(null);
        if(pool.isShutdown() || url==null || !isPoster(url))return;
        Bitmap immediate=memory.get(url);
        if(immediate!=null)view.setImageBitmap(immediate);
        android.view.ViewTreeObserver.OnPreDrawListener listener=new android.view.ViewTreeObserver.OnPreDrawListener(){
            private final android.graphics.Rect rect=new android.graphics.Rect();
            public boolean onPreDraw(){
                Binding current=(Binding)view.getTag(R.id.poster_binding);
                if(current==null || current.draw!=this || pool.isShutdown()){if(view.getViewTreeObserver().isAlive())view.getViewTreeObserver().removeOnPreDrawListener(this);return true;}
                android.graphics.Rect visible=rect;
                if(!view.isShown()||!view.getGlobalVisibleRect(visible)){if(view.getDrawable()!=null)view.setImageDrawable(null);return true;}
                if(view.getDrawable()!=null)return true;
                Bitmap cached=memory.get(url);if(cached!=null)view.setImageBitmap(cached);
                else if(!inFlight.contains(url)&&failedUntil.getOrDefault(url,0L)<=System.currentTimeMillis())fetch(view,url);
                return true;
            }
        };
        android.view.View.OnAttachStateChangeListener attach=new android.view.View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(android.view.View v){if(v.getViewTreeObserver().isAlive()){v.getViewTreeObserver().removeOnPreDrawListener(listener);v.getViewTreeObserver().addOnPreDrawListener(listener);}}
            public void onViewDetachedFromWindow(android.view.View v){if(v.getViewTreeObserver().isAlive())v.getViewTreeObserver().removeOnPreDrawListener(listener);}
        };
        view.setTag(R.id.poster_binding,new Binding(url,attach,listener));
        view.getViewTreeObserver().addOnPreDrawListener(listener);
        view.addOnAttachStateChangeListener(attach);
    }
    private void fetch(ImageView view,String url){
        if(pool.isShutdown()||inFlight.size()>=24)return;
        final java.lang.ref.WeakReference<ImageView> target=new java.lang.ref.WeakReference<>(view);
        inFlight.add(url);
        try{pool.submit(()->{
            Bitmap bitmap=loadFromDiskOrNetwork(url);
            if(bitmap!=null)memory.put(url,bitmap);
            if(activity.isFinishing()||activity.isDestroyed()){
                activity.runOnUiThread(()->inFlight.remove(url));return;
            }
            activity.runOnUiThread(()->{inFlight.remove(url);
                if(bitmap==null){if(failedUntil.size()>=256)failedUntil.clear();failedUntil.put(url,System.currentTimeMillis()+30000);}
                else{
                    failedUntil.remove(url);
                    ImageView iv=target.get();
                    if(iv!=null&&iv.isAttachedToWindow()){
                        Binding b=(Binding)iv.getTag(R.id.poster_binding);
                        if(b!=null&&url.equals(b.url))iv.setImageBitmap(bitmap);
                    }
                }
                if(!activity.isFinishing()&&!activity.isDestroyed())activity.getWindow().getDecorView().invalidate();
            });
        });}catch(java.util.concurrent.RejectedExecutionException e){inFlight.remove(url);}
    }
    private Bitmap loadFromDiskOrNetwork(String url){
        try{
            byte[] cachedBytes=disk.get(url);
            if(cachedBytes!=null){
                Bitmap decoded=decodeBitmap(cachedBytes);
                if(decoded!=null)return decoded;
            }
            byte[] fresh=downloadBytes(url);
            if(fresh==null)return null;
            Bitmap decoded=decodeBitmap(fresh);
            if(decoded!=null)disk.put(url,fresh);
            return decoded;
        }catch(OutOfMemoryError oom){
            memory.evictAll();android.util.Log.w("CatalogImages","Out of memory while decoding a poster; cache cleared");return null;
        }
    }
    private Bitmap decodeBitmap(byte[] bytes){
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inJustDecodeBounds=true;
        BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
        if(opts.outWidth<=0||opts.outHeight<=0)return null;
        opts.inSampleSize=1;
        while(opts.outWidth/opts.inSampleSize>720||opts.outHeight/opts.inSampleSize>1080)opts.inSampleSize*=2;
        opts.inJustDecodeBounds=false;
        // Opaque JPEGs use half the RAM in RGB_565 (2 bytes/px vs 4 bytes/px).
        if("image/jpeg".equalsIgnoreCase(opts.outMimeType))opts.inPreferredConfig=Bitmap.Config.RGB_565;
        return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
    }
    private byte[] downloadBytes(String url){
        try{
            String target=url;
            for(int hop=0;hop<=2;hop++){
                Request req=new Request.Builder()
                    .url(target)
                    .header("Accept","image/jpeg,image/webp,image/png")
                    .header("User-Agent",FarsiPlexPlayback.CLIENT)
                    .build();
                try(Response resp=HTTP.newCall(req).execute()){
                    int code=resp.code();
                    if(code>=300&&code<400){
                        String next=resp.header("Location");
                        if(next==null||next.trim().isEmpty())return null;
                        target=new URL(new URL(target),next.trim()).toString();
                        if(!isPoster(target))return null;
                        continue;
                    }
                    if(code!=200)return null;
                    String contentType=resp.header("Content-Type");
                    ResponseBody body=resp.body();
                    if(contentType==null||!contentType.toLowerCase(java.util.Locale.ROOT).startsWith("image/")
                        ||body==null||body.contentLength()>PosterDiskCache.MAX_ENTRY_BYTES)return null;
                    try(InputStream input=body.byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                        byte[] chunk=new byte[8192];int n;
                        while((n=input.read(chunk))!=-1){
                            if(out.size()+n>PosterDiskCache.MAX_ENTRY_BYTES)return null;
                            out.write(chunk,0,n);
                        }
                        return out.toByteArray();
                    }
                }
            }
            return null;
        }catch(Exception e){
            android.util.Log.d("CatalogImages","Poster download failed: "+e.getClass().getSimpleName());return null;
        }
    }
    public void close(){pool.shutdownNow();synchronized(INSTANCES){INSTANCES.remove(this);}}
}
