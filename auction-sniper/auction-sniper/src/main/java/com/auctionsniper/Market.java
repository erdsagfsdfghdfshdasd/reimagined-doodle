package com.auctionsniper;

import java.util.*;

/** Rolling 24h price samples (page floor per item key). Local only. */
public class Market {
    static final long DAY = 24L * 3600 * 1000;
    final Map<String, ArrayDeque<long[]>> samples = new HashMap<>();

    public void observe(String key, long price) {
        ArrayDeque<long[]> q = samples.computeIfAbsent(key, k -> new ArrayDeque<>());
        long now = System.currentTimeMillis();
        q.addLast(new long[]{now, price});
        while (!q.isEmpty() && now - q.peekFirst()[0] > DAY) q.pollFirst();
        while (q.size() > 600) q.pollFirst();
    }

    public int count(String key) { ArrayDeque<long[]> q = samples.get(key); return q == null ? 0 : q.size(); }

    public double avg(String key) {
        ArrayDeque<long[]> q = samples.get(key);
        if (q == null || q.isEmpty()) return -1;
        double s = 0; for (long[] a : q) s += a[1];
        return s / q.size();
    }

    public long min(String key) {
        ArrayDeque<long[]> q = samples.get(key);
        if (q == null || q.isEmpty()) return -1;
        long m = Long.MAX_VALUE; for (long[] a : q) m = Math.min(m, a[1]);
        return m;
    }

    public long peak(String key) {
        ArrayDeque<long[]> q = samples.get(key);
        if (q == null || q.isEmpty()) return -1;
        long m = 0; for (long[] a : q) m = Math.max(m, a[1]);
        return m;
    }

    public Set<String> keys() { return samples.keySet(); }
}
