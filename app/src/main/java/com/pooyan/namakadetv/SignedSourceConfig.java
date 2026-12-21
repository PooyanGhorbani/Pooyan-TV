package com.pooyan.namakadetv;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import android.util.Base64;

/** Fixed schema, exact signed bytes, pinned public key. No executable config or arbitrary endpoints. */
final class SignedSourceConfig {
    private static final String PUBLIC_KEY="MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAl1iQUswbyDpsubT+JgTfDhYuCIfpfdYXYmW0Dp1s2uM8N2Am8QE+9eWn9WXsiYcURCHCgPX+hHvBmbir58ClmlChByNIu7WhcyorpFlmrf7EpGULOODhTxm9FdD+q+LPSJNpd9t9l/SE8IuHc2rS6CtQM5CYvSYR9RK2XMf2j4NM0YxquiXy8Ci3qsDUjyRu1ejiCGNBPRGbEyAMwJR15zBUWpxc+bgcQW3aBCkE6ngEEyJLrVj/B19yqCaxnwIrpfosJh3yIfOjSsVICBtDG1goSNpF8MAps274hxMNc8eUD2dwLu9qrun/6OcIMI2QyeoQcOBj2Q0B8E0EBc2V//51VE4cit26ChPXlo9tzak+IbaksQbr3WkAz6AJFvX6ylFuYjeGyNMzGRT2X+Lyx3EYnynu9hHJ5MLlHR4NENYSFKWq6CTITiillTmZcJK5hd9mjVnFyv+/X+/Nh44WYu4xpD5nh4yiUXRTnDiSQtSHL6Ojv/wSbtCCfwQENSyLAgMBAAE=";
    static final SignedSourceConfig DEFAULT=new SignedSourceConfig(0,3,60,600,false);
    final int version,attempts,http,decode;
    final boolean jwFirst;
    private SignedSourceConfig(int v,int a,int h,int d,boolean jw){version=v;attempts=a;http=h;decode=d;jwFirst=jw;}
    static SignedSourceConfig verify(String envelope)throws Exception{
        if(envelope==null||envelope.length()>8192)throw new IllegalArgumentException("size");
        JSONObject e=new JSONObject(envelope);
        if(e.length()!=2)throw new IllegalArgumentException("envelope");
        byte[] raw=Base64.decode(e.getString("payload"),Base64.NO_WRAP);
        byte[] sig=Base64.decode(e.getString("signature"),Base64.NO_WRAP);
        if(raw.length>2048||sig.length!=384)throw new IllegalArgumentException("size");
        Signature verifier=Signature.getInstance("SHA256withRSA");
        verifier.initVerify(KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.decode(PUBLIC_KEY,Base64.NO_WRAP))));
        verifier.update(raw);
        if(!verifier.verify(sig))throw new SecurityException("signature");
        JSONObject j=new JSONObject(new String(raw,StandardCharsets.UTF_8));
        if(j.length()!=7||!"pooyan-source-rules".equals(j.getString("type"))||integer(j,"schema",2,2)!=2)throw new IllegalArgumentException("schema");
        String parser=j.getString("parserOrder");
        if(!"html-first".equals(parser)&&!"jw-first".equals(parser))throw new IllegalArgumentException("parser");
        return new SignedSourceConfig(integer(j,"version",1,Integer.MAX_VALUE),integer(j,"maxAttempts",1,3),
            integer(j,"httpCooldownSec",30,180),integer(j,"decodeCooldownSec",180,900),"jw-first".equals(parser));
    }
    private static int integer(JSONObject j,String key,int min,int max)throws Exception{
        Object value=j.get(key);
        if(!(value instanceof Integer)&&!(value instanceof Long))throw new IllegalArgumentException("type");
        long n=((Number)value).longValue();if(n<min||n>max)throw new IllegalArgumentException("range");
        return (int)n;
    }
}
