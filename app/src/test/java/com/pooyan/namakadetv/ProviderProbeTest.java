package com.pooyan.namakadetv;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class ProviderProbeTest {
    private static final String MEDIA = "https://pl.farsiplex.buzz/movies/test.720.mp4?md5=fixture";
    private static final byte[] MP4 = new byte[]{0,0,0,24,'f','t','y','p'};
    @Before public void setup(){NetworkGuard.setResolver(h->addresses(93,1));}
    @After public void restore(){NetworkGuard.setResolver(null);}
    private static InetAddress[] addresses(int a,int b) throws java.net.UnknownHostException {
        return new InetAddress[]{InetAddress.getByAddress(new byte[]{(byte)a,(byte)b,0,24})};
    }

    private static final class Fake extends HttpURLConnection {
        final String next;
        final InputStream body;
        boolean closed;
        Fake(String url,int status,String next,InputStream body) throws java.io.IOException {
            super(new URL(url));responseCode=status;this.next=next;this.body=body;
        }
        public void disconnect(){closed=true;}
        public boolean usingProxy(){return false;}
        public void connect(){}
        public String getHeaderField(String name){return "Location".equals(name)?next:null;}
        public int getResponseCode(){return responseCode;}
        public InputStream getInputStream(){return body;}
    }

    @Test public void refererIsOriginOnlyAndSignatureIsEnough() throws Exception {
        Fake http=new Fake(MEDIA,206,null,new ByteArrayInputStream(MP4){
            @Override public int read(byte[] b,int off,int len) {
                if(available()==0)throw new AssertionError("unexpected second read");
                return super.read(b,off,len);
            }
        });
        assertTrue(MediaProbe.inspect(MEDIA,true,2000,u->http).valid);
        assertEquals("https://farsiplex.com/",http.getRequestProperty("Referer"));
        assertEquals("bytes=0-4095",http.getRequestProperty("Range"));
        assertNull(http.getRequestProperty("Cookie"));assertFalse(http.getInstanceFollowRedirects());assertTrue(http.closed);
    }
    @Test public void missingRangeSupportRetriesOneLocallyBoundedGet() throws Exception {
        Fake http=new Fake(MEDIA,200,null,new ByteArrayInputStream(MP4));
        AtomicInteger calls=new AtomicInteger();
        assertTrue(MediaProbe.inspect(MEDIA,true,2000,u->calls.getAndIncrement()==0?new Fake(u,416,null,null):http).valid);
        assertEquals(2,calls.get());
        assertNull(http.getRequestProperty("Range"));
    }
    @Test public void cdnRedirectsMustStayOnTheExactProvider() {
        AtomicInteger calls=new AtomicInteger();
        MediaProbe.Result bad=MediaProbe.inspect(MEDIA,true,2000,u->{
            calls.incrementAndGet();return new Fake(u,302,"https://other.invalid/file.mp4",null);});
        assertFalse(bad.valid);assertFalse(bad.canTry);assertEquals(1,calls.get());
        assertTrue(MediaProbe.inspect(MEDIA,true,2000,u->u.equals(MEDIA)?new Fake(u,302,"/movies/new.mp4",null)
                :new Fake(u,206,null,new ByteArrayInputStream(MP4))).valid);
        assertFalse(MediaProbe.inspect(MEDIA,false,2000,u->new Fake(u,302,"/movies/new.mp4",null)).valid);
    }
    @Test public void htmlOrForbiddenIsNeverOffered() {
        for(int status:new int[]{200,401,402,403,404,410,429}){
            MediaProbe.Result r=MediaProbe.inspect(MEDIA,true,2000,u->new Fake(u,status,null,
                new ByteArrayInputStream("<html>sign in</html>".getBytes(java.nio.charset.StandardCharsets.UTF_8))));
            assertFalse(r.valid);assertFalse(r.canTry);
        }
    }
    @Test public void privateAndMixedAnswersStayBlockedAndNeverOfferTrial() {
        for (int first:new int[]{127,10,192,198}) {
            NetworkGuard.setResolver(h->addresses(first,first==192?168:18));
            MediaProbe.Result r=MediaProbe.inspect(MEDIA,true,2000,u->{throw new AssertionError();});
            assertFalse(r.valid);assertEquals(first==198,r.canTry);
        }
        NetworkGuard.setResolver(h->new InetAddress[]{addresses(198,18)[0],addresses(10,1)[0]});
        assertFalse(MediaProbe.inspect(MEDIA,true,2000,u->{throw new AssertionError();}).canTry);
        NetworkGuard.setResolver(h->h.startsWith("pl.")?addresses(198,18):addresses(93,1));
        assertFalse(MediaProbe.inspect(MEDIA,true,2000,u->{throw new AssertionError();}).canTry);
    }
    @Test public void syntheticRouteNeverOpensAProbeOrExposesUntrustedTrials() throws Exception {
        NetworkGuard.setResolver(h->addresses(198,18));
        try {NetworkGuard.requirePublicUrl(MEDIA);fail();}catch(SecurityException expected){}
        MediaProbe.Opener never=u->{throw new AssertionError();};
        assertFalse(MediaProbe.inspect(MEDIA,false,2000,never).canTry);
        for(String url:new String[]{MEDIA.replace("movies","misc"),MEDIA.replace("mp4","m3u8"),
                MEDIA.replace("movies","movies/.."),MEDIA.replace("pl.","not.")})
            assertFalse(MediaProbe.inspect(url,true,2000,never).canTry);
    }
    @Test public void transientErrorCannotTurnTlsFailureIntoPlayback() {
        assertTrue(MediaProbe.inspect(MEDIA,true,2000,u->{throw new SocketTimeoutException();}).canTry);
        assertFalse(MediaProbe.inspect(MEDIA,true,2000,u->{throw new javax.net.ssl.SSLException("sensitive");}).canTry);
    }
}
