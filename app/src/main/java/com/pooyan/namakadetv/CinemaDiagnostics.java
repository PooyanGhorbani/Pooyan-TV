package com.pooyan.namakadetv;
import android.content.Context;
import android.net.ConnectivityManager;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.InetAddress;
/** On-demand diagnostic: fixed public targets only, no playback links, tokens or user history. */
final class CinemaDiagnostics {
    static String check(Context c){
        StringBuilder report=new StringBuilder();
        try{ConnectivityManager cm=(ConnectivityManager)c.getSystemService(Context.CONNECTIVITY_SERVICE);
            report.append(cm!=null&&cm.getActiveNetwork()!=null?"شبکه متصل است":"اتصال فعال پیدا نشد");}
        catch(Exception e){report.append("وضعیت شبکه نامشخص");}
        for(String target:new String[]{"https://farsiplex.com/","https://api.github.com/"}){
            HttpURLConnection conn=null;
            try{
                String host=new URL(target).getHost();
                report.append("\n").append(host).append(":");
                InetAddress[] addresses=InetAddress.getAllByName(host);
                boolean synthetic=false;for(InetAddress addr:addresses){byte[] b=addr.getAddress();if(b.length==4&&(b[0]&255)==198&&(b[1]&254)==18)synthetic=true;}
                report.append(" DNS ").append(synthetic?"مجازی":"پاسخ داد");
                long start=android.os.SystemClock.elapsedRealtime();
                conn=(HttpURLConnection)new URL(target).openConnection();conn.setConnectTimeout(5000);conn.setReadTimeout(5000);conn.setInstanceFollowRedirects(false);conn.setRequestMethod("HEAD");
                report.append(" · HTTP ").append(conn.getResponseCode()).append(" · ").append(android.os.SystemClock.elapsedRealtime()-start).append(" ms");
            }catch(java.net.UnknownHostException e){report.append(" · خطای DNS");}
            catch(javax.net.ssl.SSLException e){report.append(" · خطای TLS");}
            catch(java.net.SocketTimeoutException e){report.append(" · پایان مهلت");}
            catch(Exception e){report.append(" · اتصال ناموفق");}
            finally{if(conn!=null)conn.disconnect();}
        }
        return report.toString();
    }
}
