package com.pooyan.namakadetv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Single remote-friendly settings and health center; does not store browsing or diagnostic secrets. */
public final class MaintenanceActivity extends Activity {
    private TextView status;
    private AlertDialog activeDialog;
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    @Override public void onCreate(Bundle state){super.onCreate(state);
        ScrollView scroll=new ScrollView(this);LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);l.setPadding(28,25,28,25);l.setBackgroundColor(TvUi.BG);scroll.addView(l);setContentView(scroll);
        TextView title=new TextView(this);title.setText("POOYAN TV · مرکز تنظیمات v"+BuildConfig.VERSION_NAME);title.setTextSize(24);title.setTextColor(-1);l.addView(title);
        status=new TextView(this);status.setTextColor(0xffdddddd);status.setTextSize(16);status.setPadding(0,15,0,14);status.setText(SourceRules.summary(this));l.addView(status);
        add(l,"مدیریت آپدیت: GitHub / نصب APK سازگار",()->startActivity(new Intent(this,UpdaterActivity.class)));
        add(l,"آپدیت قواعد منابع (بدون نصب APK)",()->{info("در حال بررسی تنظیمات عمومی منابع…");SourceRules.refresh(this,this::info);});
        add(l,"پشتیبان‌گیری / بازیابی خانواده",()->startActivity(new Intent(this,BackupActivity.class)));
        add(l,"بررسی سلامت ارتباط با منابع",this::checkSources);
        add(l,"نمایش وضعیت حافظهٔ موقت",()->{if(io.isShutdown())return;info("در حال محاسبهٔ حافظهٔ موقت…");try{io.execute(()->info("کش فایل‌های موقت و پوسترهای دیسک: "+(bytes(getCacheDir())/(1024*1024))+" مگابایت · سقف کش پوستر دیسک ۳۶ مگابایت."));}catch(java.util.concurrent.RejectedExecutionException ignored){}});
        add(l,"پاک‌سازی حافظهٔ موقت",()->{if(activeDialog!=null)try{activeDialog.dismiss();}catch(Exception ignored){}activeDialog=new AlertDialog.Builder(this).setTitle("حذف فایل‌های موقت؟")
            .setMessage("فقط فایل‌های APK موقت و کش پوسترهای دیسک/RAM پاک می‌شوند؛ پروفایل‌ها و تاریخچه حفظ می‌شوند.")
            .setPositiveButton("پاک‌سازی",(d,w)->{CatalogImages.clearAllMemory();if(io.isShutdown())return;info("در حال پاک‌سازی حافظهٔ موقت…");try{io.execute(()->{deleteTree(new File(getCacheDir(),"updates"));CatalogImages.clearAllDisk(this);info("فایل آپدیت موقت و کش پوسترهای دیسک و RAM پاک شد.");});}catch(java.util.concurrent.RejectedExecutionException ignored){}})
            .setNegativeButton("لغو",null).show();});
        add(l,"گزارش آخرین خطای بحرانی (کرش)",this::showLastCrash);
        add(l,"بازگشت",this::finish);
        if(l.getChildCount()>2)l.getChildAt(2).requestFocus();
    }
    private void add(LinearLayout l,String title,Runnable action){Button b=new Button(this);b.setText(title);b.setOnClickListener(v->action.run());l.addView(b);}
    private void info(String text){runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())status.setText(text);});}
    private static long bytes(File file){if(!file.exists())return 0;if(file.isFile())return file.length();long n=0;File[] children=file.listFiles();if(children!=null)for(File f:children)n+=bytes(f);return n;}
    private static void deleteTree(File file){if(file.isDirectory()){File[] children=file.listFiles();if(children!=null)for(File f:children)deleteTree(f);}if(file.exists())file.delete();}
    private void checkSources(){if(io.isShutdown())return;info("در حال بررسی اتصال عمومی…");
        try{io.execute(()->{
            StringBuilder report=new StringBuilder();
            for(String raw:new String[]{"https://farsiplex.com/","https://namakadeh.com/"}){
                HttpURLConnection c=null;try{
                    c=(HttpURLConnection)new URL(raw).openConnection();c.setRequestMethod("HEAD");c.setConnectTimeout(7000);c.setReadTimeout(7000);c.setInstanceFollowRedirects(false);
                    int code=c.getResponseCode();report.append(raw).append("  HTTP ").append(code).append("\n");
                }catch(Exception e){report.append(raw).append("  اتصال برقرار نشد\n");}finally{if(c!=null)c.disconnect();}
            }
            report.append("\n").append(SourceRules.summary(this));info(report.toString());
        });}catch(java.util.concurrent.RejectedExecutionException ignored){}
    }
    private void showLastCrash(){
        String report=CrashRecorder.read(this);
        if(activeDialog!=null)try{activeDialog.dismiss();}catch(Exception ignored){}
        AlertDialog.Builder dlg=new AlertDialog.Builder(this)
            .setTitle("گزارش محلی آخرین کرش")
            .setMessage(report.isEmpty()?"هیچ کرش بحرانی روی این دستگاه ثبت نشده است.":report+"\n\nهیچ لینک، توکن یا اطلاعات خصوصی در این گزارش ذخیره نمی‌شود.")
            .setPositiveButton("بستن",null);
        if(!report.isEmpty())dlg.setNeutralButton("پاک‌کردن گزارش",(d,w)->{CrashRecorder.clear(this);info("گزارش کرش پاک شد.");});
        activeDialog=dlg.show();
    }
    @Override protected void onDestroy(){if(activeDialog!=null){try{activeDialog.dismiss();}catch(Exception ignored){}activeDialog=null;}io.shutdownNow();super.onDestroy();}
}
