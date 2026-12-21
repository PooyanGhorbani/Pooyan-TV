package com.pooyan.namakadetv;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Adapts only advertised resolutions of the same public MP4 asset family. */
final class SmartQuality {
    private static final Pattern RES = Pattern.compile("(?<=[._-])(2160|1440|1080|720|576|480|360|240)(?=[._-])");
    static final long STALL_MS=10_000, RECOVER_MS=35_000, STABLE_MS=45_000;
    private static String family(PlaybackCandidate c) {
        if (!PlaybackRecovery.provider(c)||c.height<=0)return "";
        String path=URI.create(c.url.trim()).getRawPath();
        Matcher m=RES.matcher(path);
        if(!m.find(path.lastIndexOf('/')+1)||Integer.parseInt(m.group())!=c.height)return "";
        String key=path.substring(0,m.start())+"#"+path.substring(m.end());
        return m.find()?"":key;
    }
    static List<PlaybackCandidate> variants(List<PlaybackCandidate> input, PlaybackCandidate current, boolean allowTrial) {
        List<PlaybackCandidate> out=new ArrayList<>();
        String family=family(current);
        if(family.isEmpty())return out;
        for(PlaybackCandidate c:input)
            if(c!=null && (c.verified||allowTrial&&!current.verified) && PlaybackRecovery.samePage(current.page,c.page)
                    && family.equals(family(c)))out.add(c);
        out.sort((a,b)->Integer.compare(a.height,b.height));
        return out;
    }
    static PlaybackCandidate atMost(List<PlaybackCandidate> list,int ceiling){
        if(list.isEmpty())return null;
        PlaybackCandidate best=list.get(0);
        for(PlaybackCandidate c:list)if(c.height<=ceiling)best=c;
        return best;
    }
    static int ceiling(long bitsPerSecond){
        // Conservative estimates for progressive files. Actual encoded bitrates vary.
        if(bitsPerSecond>=9_000_000L)return 1080;
        if(bitsPerSecond>=4_000_000L)return 720;
        return 480;
    }
    static PlaybackCandidate lower(List<PlaybackCandidate> list,int current){
        PlaybackCandidate result=null;
        for(PlaybackCandidate c:list)if(c.height<current)result=c;
        return result;
    }
    static final class Session {
        private long stall=-1, stable=-1;
        private boolean reduced, upgraded, watchdogUsed;
        private int switches;
        void resetClock(){stall=stable=-1;}
        void ready(long now){stall=-1;if(stable<0)stable=now;}
        void buffering(long now){stable=-1;if(stall<0)stall=now;}
        long stalled(long now){return stall<0?0:Math.max(0,now-stall);}
        boolean reduce(long now){return switches<3&&stalled(now)>=STALL_MS;}
        boolean upgrade(long now){return !reduced&&!upgraded&&switches<3&&stable>=0&&now-stable>=STABLE_MS;}
        void changed(boolean down){switches++;reduced|=down;upgraded|=!down;resetClock();}
        boolean recover(long now){
            if(watchdogUsed||stalled(now)<RECOVER_MS)return false;
            watchdogUsed=true;resetClock();return true;
        }
    }
}
