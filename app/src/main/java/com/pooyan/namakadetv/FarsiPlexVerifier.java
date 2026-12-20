package com.pooyan.namakadetv;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Validate a small number of published variants within a single wall-clock budget. */
final class FarsiPlexVerifier {
    private FarsiPlexVerifier() {}
    interface Check { MediaProbe.Result test(String url, int timeoutMs); }

    private static final ThreadPoolExecutor POOL = new ThreadPoolExecutor(3, 3, 20, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(12), runnable -> {
                Thread thread = new Thread(runnable, "provider-media-check");
                thread.setDaemon(true);
                return thread;
            });
    static { POOL.allowCoreThreadTimeOut(true); }

    private static final class Checked {
        final int index;
        final MediaProbe.Result result;
        Checked(int index, MediaProbe.Result result) { this.index = index; this.result = result; }
    }

    static FarsiPlexPlayback.Result verify(List<PlaybackCandidate> entries, Check check, long deadline) {
        int count = Math.min(entries.size(), FarsiPlexSources.LIMIT);
        final long stop = Math.min(deadline, System.nanoTime() + TimeUnit.SECONDS.toNanos(9));
        CompletionService<Checked> completed = new ExecutorCompletionService<>(POOL);
        List<Future<Checked>> pending = new ArrayList<>();
        MediaProbe.Result[] results = new MediaProbe.Result[count];
        try {
            for (int i = 0; i < count; i++) {
                final int index = i;
                try {
                    pending.add(completed.submit(() -> new Checked(index, check.test(entries.get(index).url,
                            FarsiPlexPlayback.timeout(stop, 8000)))));
                } catch (RejectedExecutionException full) { break; }
            }
            long waitUntil = stop;
            for (int i = 0; i < pending.size(); i++) {
                Future<Checked> task = completed.poll(Math.max(0, waitUntil - System.nanoTime()), TimeUnit.NANOSECONDS);
                if (task == null) break;
                try {
                    Checked checked = task.get();
                    results[checked.index] = checked.result;
                    if (checked.result.valid) {
                        // One slow quality must not discard an already verified alternative.
                        waitUntil = Math.min(waitUntil, System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(2000));
                    }
                } catch (java.util.concurrent.ExecutionException ignored) {
                    // A broken variant is independent of every other quality.
                }
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } finally {
            for (Future<Checked> task : pending) task.cancel(true);
        }

        List<PlaybackCandidate> valid = new ArrayList<>();
        List<PlaybackCandidate> trials = new ArrayList<>();
        MediaProbe.Result failure = null, trialReason = null;
        boolean onlySynthetic = true;
        for (int i = 0; i < count; i++) {
            PlaybackCandidate c = entries.get(i);
            MediaProbe.Result result = results[i];
            if (result == null) continue;
            if (result.valid) valid.add(new PlaybackCandidate(c.url, c.page, c.height, true));
            else {
                if (failure == null || result.status != 0) failure = result;
                if (result.canTry && MediaProbe.providerMp4(c.url)) {
                    trials.add(c);
                    onlySynthetic &= result.syntheticDns;
                    if (trialReason == null || !result.syntheticDns) trialReason = result;
                }
            }
        }
        if (!valid.isEmpty()) return new FarsiPlexPlayback.Result(valid.get(0).url, "", valid);
        String error = failure == null ? "مهلت بررسی ویدئو تمام شد." : failure.message();
        if (trialReason != null) {
            return new FarsiPlexPlayback.Result("", onlySynthetic ? "" : "لینک پیدا شد. " + trialReason.message(),
                    valid, trials, onlySynthetic);
        }
        return FarsiPlexPlayback.unavailable("بررسی ویدئو انجام نشد. " + error);
    }
}
