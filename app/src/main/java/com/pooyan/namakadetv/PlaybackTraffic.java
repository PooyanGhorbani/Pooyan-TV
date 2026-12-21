package com.pooyan.namakadetv;

import java.util.concurrent.atomic.AtomicLong;

/** Counts bytes passed by HTTP media data sources, across quality switches. */
final class PlaybackTraffic {
    private final AtomicLong total=new AtomicLong();
    private long lastBytes,lastTime=-1,bytesPerSecond;
    void add(int bytes){if(bytes>0)total.addAndGet(bytes);}
    long total(){return total.get();}
    long sample(long now){
        long bytes=total();
        if(lastTime<0){lastTime=now;lastBytes=bytes;return 0;}
        long elapsed=now-lastTime;
        if(elapsed>=1000){bytesPerSecond=Math.max(0,bytes-lastBytes)*1000/elapsed;lastBytes=bytes;lastTime=now;}
        return bytesPerSecond;
    }
}
