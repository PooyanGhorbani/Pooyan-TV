package com.pooyan.namakadetv;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Comparator;

/**
 * Bounded, private disk cache for public poster artwork.
 * Uses opaque SHA-256 filenames, atomic writes, TTL expiration, and LRU eviction.
 * Never stores tokens, query strings in filenames, or executable files.
 */
final class PosterDiskCache {
    static final long DEFAULT_MAX_BYTES = 36L * 1024L * 1024L;
    static final int DEFAULT_MAX_FILES = 400;
    static final int MAX_ENTRY_BYTES = 2_200_000;
    static final long DEFAULT_TTL_MS = 7L * 24L * 60L * 60L * 1000L;

    private final File dir;
    private final long maxBytes;
    private final int maxFiles;
    private final long ttlMs;
    private final Object lock = new Object();

    PosterDiskCache(File dir, long maxBytes, int maxFiles, long ttlMs) {
        this.dir = dir;
        this.maxBytes = Math.max(256 * 1024L, maxBytes);
        this.maxFiles = Math.max(4, maxFiles);
        this.ttlMs = Math.max(1000L, ttlMs);
    }

    static PosterDiskCache forContext(Context context) {
        return new PosterDiskCache(
                new File(context.getApplicationContext().getCacheDir(), "posters"),
                DEFAULT_MAX_BYTES, DEFAULT_MAX_FILES, DEFAULT_TTL_MS);
    }

    private File fileFor(String url) {
        return new File(dir, UltimateIdentity.sha256(url) + ".img");
    }

    byte[] get(String url) {
        return get(url, System.currentTimeMillis());
    }

    byte[] get(String url, long now) {
        if (url == null || url.isEmpty()) return null;
        synchronized (lock) {
            File f = fileFor(url);
            if (!f.isFile()) return null;
            long age = now - f.lastModified();
            if (age > ttlMs || f.length() <= 0 || f.length() > MAX_ENTRY_BYTES) {
                f.delete();
                return null;
            }
            try (FileInputStream in = new FileInputStream(f);
                 ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(f.length(), 65536L))) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (out.size() + n > MAX_ENTRY_BYTES) {
                        f.delete();
                        return null;
                    }
                    out.write(buf, 0, n);
                }
                f.setLastModified(now);
                return out.toByteArray();
            } catch (IOException e) {
                f.delete();
                return null;
            }
        }
    }

    void put(String url, byte[] data) {
        put(url, data, System.currentTimeMillis());
    }

    void put(String url, byte[] data, long now) {
        if (url == null || url.isEmpty() || data == null || data.length == 0 || data.length > MAX_ENTRY_BYTES) return;
        synchronized (lock) {
            if (!dir.exists() && !dir.mkdirs()) return;
            File target = fileFor(url);
            File temp = new File(dir, target.getName() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(data);
            } catch (IOException e) {
                temp.delete();
                return;
            }
            temp.setLastModified(now);
            if (target.exists() && !target.delete()) {
                temp.delete();
                return;
            }
            if (!temp.renameTo(target)) {
                temp.delete();
                return;
            }
            target.setLastModified(now);
            trimLocked(now);
        }
    }

    void clear() {
        synchronized (lock) {
            File[] files = dir.listFiles();
            if (files == null) return;
            for (File f : files) f.delete();
        }
    }

    private void trimLocked(long now) {
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) return;
        long total = 0;
        int live = 0;
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            if (!f.isFile()) { files[i] = null; continue; }
            if (f.getName().endsWith(".tmp") || now - f.lastModified() > ttlMs) {
                f.delete();
                files[i] = null;
                continue;
            }
            total += f.length();
            live++;
        }
        if (total <= maxBytes && live <= maxFiles) return;
        Arrays.sort(files, Comparator.nullsLast(Comparator.comparingLong(File::lastModified)));
        for (File f : files) {
            if (f == null || (total <= maxBytes && live <= maxFiles)) break;
            long len = f.length();
            if (f.delete()) {
                total -= len;
                live--;
            }
        }
    }
}
