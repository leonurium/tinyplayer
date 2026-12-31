package com.leo.tinyplayer.data.image;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import com.leo.tinyplayer.data.port.PosterLoader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.ref.WeakReference;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// PosterLoader adapter: byte-bounded LRU, 2-thread pool, recycled-view safe,
// and one fetch per URL even when several views ask for it at once.
public final class LruPosterLoader implements PosterLoader {

    private final LruCache<String, Bitmap> cache;
    private final Map<String, List<WeakReference<ImageView>>> pending =
            new HashMap<String, List<WeakReference<ImageView>>>();
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());

    public LruPosterLoader() {
        // Keep the bitmap cache modest even when largeHeap raises maxMemory.
        long budget = Math.min(Runtime.getRuntime().maxMemory() / 16, 6L * 1024 * 1024);
        int maxKb = (int) (budget / 1024);
        if (maxKb <= 0) maxKb = 1024;
        cache = new LruCache<String, Bitmap>(maxKb) {
            @Override
            protected int sizeOf(String k, Bitmap b) {
                return Math.max(1, b.getByteCount() / 1024);
            }
        };
    }

    @Override
    public void load(final String path, final ImageView iv) {
        if (path == null) {
            iv.setTag(null);
            iv.setImageBitmap(null);
            return;
        }
        final String key = path;
        Bitmap b = cache.get(key);
        if (b != null) {
            iv.setTag(key);
            iv.setImageBitmap(b);
            return;
        }
        iv.setTag(key);
        iv.setImageBitmap(null);
        boolean first;
        synchronized (pending) {
            List<WeakReference<ImageView>> waiters = pending.get(key);
            first = waiters == null;
            if (first) {
                waiters = new ArrayList<WeakReference<ImageView>>();
                pending.put(key, waiters);
            }
            waiters.add(new WeakReference<ImageView>(iv));
        }
        if (!first) return;
        pool.execute(new Runnable() {
            public void run() {
                final Bitmap bm = fetch(path);
                if (bm != null) cache.put(key, bm);
                final List<WeakReference<ImageView>> waiters;
                synchronized (pending) {
                    waiters = pending.remove(key);
                }
                ui.post(new Runnable() {
                    public void run() {
                        if (bm == null || waiters == null) return;
                        for (int i = 0; i < waiters.size(); i++) {
                            ImageView v = waiters.get(i).get();
                            if (v != null && key.equals(v.getTag())) v.setImageBitmap(bm);
                        }
                    }
                });
            }
        });
    }

    private Bitmap fetch(String path) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(path).openConnection();
            c.setConnectTimeout(12000);
            c.setReadTimeout(15000);
            InputStream in = c.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            byte[] data = bos.toByteArray();
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= 120) sample *= 2;
            BitmapFactory.Options d = new BitmapFactory.Options();
            d.inSampleSize = sample;
            return BitmapFactory.decodeByteArray(data, 0, data.length, d);
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
