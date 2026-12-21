package com.pooyan.namakadetv;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Bounded, on-demand metadata art; never sends user tokens/cookies to image hosts. */
public final class CatalogImages {
    private final Activity activity;
    private final ExecutorService pool=Executors.newFixedThreadPool(3);
    /** One eighth of the app heap, kept between 12 and 48 MB, so low-memory TVs are not starved and big ones cache more. */
    private static int cacheKilobytes(){
        long eighth=Runtime.getRuntime().maxMemory()/8/1024;
        return (int)Math.max(12*1024L,Math.min(48*1024L,eighth));
    }
    private final LruCache<String,Bitmap> memory=new LruCache<String,Bitmap>(cacheKilobytes()){
        @Override protected int sizeOf(String k,Bitmap b){return Math.max(1,b.getByteCount()/1024);}
    };
    private static final java.util.Set<CatalogImages> INSTANCES =
        java.util.Collections.newSetFromMap(new java.util.WeakHashMap<CatalogImages,Boolean>());
    public CatalogImages(Activity a){activity=a;synchronized(INSTANCES){INSTANCES.add(this);}}
    public static void clearAllMemory(){synchronized(INSTANCES){for(CatalogImages image:INSTANCES)image.memory.evictAll();}}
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
    public void load(ImageView view,String url){
        Binding old=(Binding)view.getTag(R.id.poster_binding);
        if(old!=null){
            view.removeOnAttachStateChangeListener(old.attach);
            if(view.getViewTreeObserver().isAlive())view.getViewTreeObserver().removeOnPreDrawListener(old.draw);
            view.setTag(R.id.poster_binding,null);
        }
        if(old==null || !old.url.equals(url))view.setImageDrawable(null);
        if(pool.isShutdown() || url==null || !isPoster(url))return;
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
        try{pool.submit(()->{Bitmap bitmap=download(url);if(bitmap!=null)memory.put(url,bitmap);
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
    private Bitmap download(String url){
        HttpURLConnection con=null;
        try{
            String target=url;
            for(int hop=0;hop<=2;hop++){
                con=(HttpURLConnection)new URL(target).openConnection();con.setConnectTimeout(7500);con.setReadTimeout(7500);con.setInstanceFollowRedirects(false);con.setRequestProperty("Accept","image/jpeg,image/webp,image/png");
                int code=con.getResponseCode();
                if(code>=300&&code<400){String next=con.getHeaderField("Location");con.disconnect();con=null;if(next==null)return null;target=new URL(new URL(target),next).toString();if(!isPoster(target))return null;continue;}
                if(code!=200)return null;break;
            }
            if(con==null||con.getContentType()==null||!con.getContentType().toLowerCase(java.util.Locale.ROOT).startsWith("image/")||con.getContentLength()>2200000)return null;
            try(InputStream input=con.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] chunk=new byte[8192];int n;while((n=input.read(chunk))!=-1){if(out.size()+n>2200000)return null;out.write(chunk,0,n);}
                byte[] bytes=out.toByteArray();BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
                if(opts.outWidth<=0||opts.outHeight<=0)return null;
                opts.inSampleSize=1;while(opts.outWidth/opts.inSampleSize>720||opts.outHeight/opts.inSampleSize>1080)opts.inSampleSize*=2;
                opts.inJustDecodeBounds=false;return BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
            }
        }catch(OutOfMemoryError oom){
            memory.evictAll();android.util.Log.w("CatalogImages","Out of memory while decoding a poster; cache cleared");return null;
        }catch(Exception e){
            android.util.Log.d("CatalogImages","Poster download failed: "+e.getClass().getSimpleName());return null;
        }finally{if(con!=null)con.disconnect();}
    }
    public void close(){pool.shutdownNow();synchronized(INSTANCES){INSTANCES.remove(this);}}
}
