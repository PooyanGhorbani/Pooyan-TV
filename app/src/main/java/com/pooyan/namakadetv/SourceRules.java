package com.pooyan.namakadetv;
import android.content.Context;
import android.content.SharedPreferences;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Signed, bounded data settings. Invalid or stale input cannot replace the last known good rules. */
public final class SourceRules {
    private SourceRules(){}
    private static final String CONFIG="https://raw.githubusercontent.com/PooyanGhorbani/Pooyan-TV/refs/heads/fix/pooyan-tv-0.9.8-cinema/config/source-rules-v2.json";
    private static final ExecutorService EXEC=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"source-rules");t.setDaemon(true);return t;});
    private static final long PERIOD=24*60*60*1000L;
    private static volatile SignedSourceConfig active=SignedSourceConfig.DEFAULT;
    public interface Callback {void done(String message);}
    private static SharedPreferences prefs(Context c){return c.getApplicationContext().getSharedPreferences("source_rules_v2",Context.MODE_PRIVATE);}
    private static synchronized void apply(SignedSourceConfig c){active=c;SourceHealth.configure(c.attempts,c.http*1000L,c.decode*1000L);}
    static boolean jwFirst(){return active.jwFirst;}
    private static SignedSourceConfig read(String value){try{return SignedSourceConfig.verify(value);}catch(Exception e){return SignedSourceConfig.DEFAULT;}}
    public static void initialize(Context context){
        SharedPreferences p=prefs(context);
        apply(read(p.getString("active","")));
        if(System.currentTimeMillis()-p.getLong("last_checked",0)>PERIOD)refresh(context,null);
    }
    static synchronized boolean accept(Context c,String envelope)throws Exception{
        SignedSourceConfig next=SignedSourceConfig.verify(envelope);
        SharedPreferences p=prefs(c);
        if(next.version<=p.getInt("highest",0))return false;
        if(!p.edit().putString("previous",p.getString("active","")).putString("active",envelope).putInt("highest",next.version).commit())return false;
        apply(next);return true;
    }
    /** Roll back locally, without lowering the anti-replay version floor. */
    public static synchronized void rollback(Context c){
        SharedPreferences p=prefs(c);
        String previous=p.getString("previous","");
        if(p.edit().putString("active",previous).remove("previous").commit())apply(read(previous));
    }
    public static void refresh(Context context,Callback cb){
        Context app=context.getApplicationContext();
        EXEC.execute(()->{
            String message="قواعد امضاشده تغییری نکرد.";HttpURLConnection c=null;
            SharedPreferences p=prefs(app);
            try{
                c=(HttpURLConnection)new URL(CONFIG).openConnection();c.setConnectTimeout(8000);c.setReadTimeout(8000);c.setInstanceFollowRedirects(false);
                c.setRequestProperty("Accept","application/json");
                if(c.getResponseCode()!=200||c.getContentLength()>8192)throw new IllegalStateException("response");
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                try(InputStream in=c.getInputStream()){byte[] b=new byte[1024];int n;while((n=in.read(b))!=-1){if(out.size()+n>8192)throw new IllegalStateException("size");out.write(b,0,n);}}
                if(accept(app,out.toString("UTF-8")))message="قواعد امضاشدهٔ منابع به‌روز شد.";
            }catch(Exception e){message="دریافت یا امضای تنظیمات معتبر نبود؛ تنظیمات سالم قبلی حفظ شد.";}
            finally{if(c!=null)c.disconnect();p.edit().putLong("last_checked",System.currentTimeMillis()).apply();}
            if(cb!=null)cb.done(message);
        });
    }
    public static String summary(Context c){return "قواعد امضاشده: v"+active.version+" · تلاش مجاز "+active.attempts+" · "+(active.jwFirst?"JW اول":"HTML5 اول")+" · بالاترین نسخه "+prefs(c).getInt("highest",0);}
}
