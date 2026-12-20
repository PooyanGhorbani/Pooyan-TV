package com.pooyan.namakadetv;

import android.content.Context;
import android.content.SharedPreferences;

/** Profile-local counters and a numeric status. Never retain URLs, headers, tokens or exception text. */
public final class UltimateDiagnostics {
    private final SharedPreferences prefs;
    public UltimateDiagnostics(Context c){prefs=ProfileStore.data(c,"ultimate_diagnostics");}
    public void count(String kind){
        if(!kind.matches("success|network|timeout|access|decoder|http|other|expired|tls|dns|retry|refresh|recovered|fallback|virtual_dns"))kind="other";
        synchronized(prefs){
            prefs.edit().putInt(kind,Math.min(100000,prefs.getInt(kind,0)+1)).apply();
        }
    }
    void failure(SourceHealth.Failure reason, int http, boolean tls, boolean dns) {
        String kind;
        if(tls)kind="tls";
        else if(dns)kind="dns";
        else switch(reason){
            case NETWORK: kind="network";break;
            case TIMEOUT: kind="timeout";break;
            case ACCESS: kind="access";break;
            case EXPIRED: kind="expired";break;
            case DECODING: case UNSUPPORTED: kind="decoder";break;
            case HTTP: kind="http";break;
            default: kind="other";
        }
        count(kind);
        String safe = tls ? "اتصال امن (TLS)" : dns ? "یافتن نشانی سرور (DNS)" : SourceHealth.message(reason);
        if (http>=400 && http<=599) safe+=" (HTTP "+http+")";
        prefs.edit().putString("last_error",safe).apply();
    }
    private int total(String key){return prefs.getInt(key,0);}
    public String summary(){
        return "پخش موفق: "+total("success")+"   ·   بازیابی موفق: "+total("recovered")
          +"\nتلاش مجدد: "+total("retry")+"   ·   درخواست لینک تازه: "+total("refresh")
          +"\nتغییر خودکار منبع: "+total("fallback")+"   ·   لینک منقضی: "+total("expired")
          +"\nشبکه: "+total("network")+"   ·   پایان مهلت: "+total("timeout")
          +"\nخطای DNS: "+total("dns")+"   ·   خطای TLS: "+total("tls")
          +"\nتشخیص DNS مجازی: "+total("virtual_dns")+" (جدا از خطاها)"
          +"\nمحدودیت دسترسی: "+total("access")+"   ·   HTTP: "+total("http")
          +"\nناسازگاری رمزگشا: "+total("decoder")+"   ·   سایر خطاها: "+total("other")
          +"\nآخرین خطای پخش: "+prefs.getString("last_error","ثبت نشده");
    }
    public void reset(){prefs.edit().clear().apply();}
}
