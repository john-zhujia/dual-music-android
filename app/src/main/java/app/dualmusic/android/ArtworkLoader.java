package app.dualmusic.android;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import app.dualmusic.core.HttpTransport;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Bounded public-cover loader. Account sessions never enter image requests. */
public final class ArtworkLoader implements AutoCloseable {
    public interface Callback { void onArtwork(Bitmap bitmap, int accentColor); }
    private static final int MAX_EDGE = 512;
    private static final int DEFAULT_ACCENT = 0xff28343a;
    private static final int MAX_WAITERS = 16, MAX_PENDING = 26;
    private final Object lock = new Object();
    private final Executor executor;
    private final ThreadPoolExecutor ownedExecutor;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final AndroidHttpTransport transport = new AndroidHttpTransport();
    private final Map<String, ArtworkRequest> pending = new LinkedHashMap<String, ArtworkRequest>();
    private final LruCache<String, Artwork> cache = new LruCache<String, Artwork>(4 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Artwork value) { return value.bitmap.getAllocationByteCount(); }
    };
    private boolean closed;

    /** Cover I/O must not share the account, lyrics, or audio-resolution executor. */
    public ArtworkLoader() { this(createExecutor(), true); }

    public ArtworkLoader(Executor executor) { this(executor, false); }

    private ArtworkLoader(Executor executor, boolean owned) {
        if (executor == null) throw new IllegalArgumentException("Missing artwork executor");
        this.executor = executor;
        this.ownedExecutor = owned ? (ThreadPoolExecutor) executor : null;
    }

    private static ThreadPoolExecutor createExecutor() {
        AtomicInteger sequence = new AtomicInteger();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(2, 2, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<Runnable>(24), task -> {
                    Thread thread = new Thread(task, "Harbor-artwork-" + sequence.incrementAndGet());
                    thread.setDaemon(true);return thread;
                });
        executor.setRejectedExecutionHandler((task, pool) -> {
            if (pool.isShutdown()) throw new RejectedExecutionException("Artwork loader closed");
            Runnable oldest = pool.getQueue().poll();
            if (oldest instanceof FutureTask<?>) ((FutureTask<?>) oldest).cancel(false);
            if (!pool.getQueue().offer(task)) throw new RejectedExecutionException("Artwork queue full");
        });
        return executor;
    }

    public void load(String url, Callback callback) {
        if (callback == null) throw new IllegalArgumentException("Missing artwork callback");
        String checked;
        try { checked = secureUrl(url); }
        catch (Exception invalid) { deliver(callback, null); return; }
        final String address = checked;
        synchronized (lock) {
            if (closed) return;
            Artwork cached = cache.get(address);
            if (cached != null && !cached.bitmap.isRecycled()) { deliver(callback, cached); return; }
            ArtworkRequest existing = pending.get(address);
            if (existing != null) {
                if (existing.callbacks.size() >= MAX_WAITERS) deliver(existing.callbacks.remove(0), null);
                existing.callbacks.add(callback);return;
            }
            if (pending.size() >= MAX_PENDING) {
                ArtworkRequest oldest = null;
                for (ArtworkRequest request : pending.values()) if (!request.started) { oldest = request;break; }
                if (oldest == null) { deliver(callback, null);return; }
                if (ownedExecutor != null) ownedExecutor.remove(oldest);
                oldest.cancel(false);
            }
            ArtworkRequest task = new ArtworkRequest(address);task.callbacks.add(callback);
            pending.put(address, task);
            try { executor.execute(task); }
            catch (RuntimeException unavailable) { task.cancel(false); }
        }
    }

    private Artwork fetch(String address) {
        try {
            synchronized (lock) { if (closed) return null; }
            HttpTransport.Response response = transport.request("GET", address,
                    Collections.singletonMap("Accept", "image/*"), null);
            if (response.status >= 200 && response.status < 300 && !Thread.currentThread().isInterrupted()) {
                Bitmap bitmap = decode(response.rawBody);
                if (bitmap != null) return new Artwork(bitmap, averageColor(bitmap));
            }
        } catch (Exception | OutOfMemoryError unavailable) { /* Cover failure never interrupts playback. */ }
        return null;
    }

    private final class ArtworkRequest extends FutureTask<Artwork> {
        final String address;
        final ArrayList<Callback> callbacks = new ArrayList<Callback>();
        volatile boolean started;
        ArtworkRequest(String address) { super(() -> fetch(address));this.address=address; }
        @Override public void run() { started=true;super.run(); }
        @Override protected void done() {
            Artwork artwork = null;
            try { if (!isCancelled()) artwork=get(); } catch (Exception unavailable) { }
            synchronized (lock) {
                if (pending.get(address) != this) return;
                pending.remove(address);
                if (!closed) {
                    if (artwork != null) cache.put(address, artwork);
                    for (Callback callback : callbacks) deliver(callback, artwork);
                }
                callbacks.clear();
            }
        }
    }

    private void deliver(Callback callback, Artwork artwork) {
        main.post(() -> {
            synchronized (lock) {
                if (!closed) callback.onArtwork(artwork == null ? null : artwork.bitmap,
                        artwork == null ? DEFAULT_ACCENT : artwork.accent);
            }
        });
    }

    @Override public void close() {
        ArrayList<ArtworkRequest> tasks;
        synchronized (lock) {
            if (closed) return;
            closed = true;
            tasks = new ArrayList<ArtworkRequest>(pending.values());
            pending.clear();
            // Views may still hold these bitmaps; never recycle a shared image here.
            cache.evictAll();
        }
        for (ArtworkRequest task : tasks) { task.callbacks.clear();task.cancel(true); }
        if (ownedExecutor != null) ownedExecutor.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    private static String secureUrl(String address) throws Exception {
        if (address == null || address.trim().isEmpty()) throw new IllegalArgumentException("Missing artwork URL");
        URI parsed = new URI(address.trim());
        if (parsed.getHost() == null || parsed.getUserInfo() != null) throw new IllegalArgumentException("Invalid artwork URL");
        String scheme = parsed.getScheme();
        if ("http".equalsIgnoreCase(scheme)) return "https" + address.trim().substring(4);
        if (!"https".equalsIgnoreCase(scheme)) throw new IllegalArgumentException("Unsupported artwork URL");
        return address.trim();
    }

    private static Bitmap decode(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        while (bounds.outWidth / sample > MAX_EDGE || bounds.outHeight / sample > MAX_EDGE) sample *= 2;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        if (bitmap == null) return null;
        int edge = Math.max(bitmap.getWidth(), bitmap.getHeight());
        if (edge > MAX_EDGE) {
            float scale = (float) MAX_EDGE / edge;
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(bitmap.getWidth() * scale)),
                    Math.max(1, Math.round(bitmap.getHeight() * scale)), true);
            if (scaled != bitmap) bitmap.recycle();
            bitmap = scaled;
        }
        return bitmap;
    }

    private static int averageColor(Bitmap bitmap) {
        long red = 0, green = 0, blue = 0, weight = 0;
        int stepX = Math.max(1, bitmap.getWidth() / 24);
        int stepY = Math.max(1, bitmap.getHeight() / 24);
        for (int y = 0; y < bitmap.getHeight(); y += stepY) {
            for (int x = 0; x < bitmap.getWidth(); x += stepX) {
                int pixel = bitmap.getPixel(x, y), alpha = Color.alpha(pixel);
                red += Color.red(pixel) * alpha; green += Color.green(pixel) * alpha; blue += Color.blue(pixel) * alpha; weight += alpha;
            }
        }
        return weight == 0 ? DEFAULT_ACCENT : Color.rgb((int) (red / weight), (int) (green / weight), (int) (blue / weight));
    }

    private static final class Artwork {
        final Bitmap bitmap;
        final int accent;
        Artwork(Bitmap bitmap, int accent) { this.bitmap = bitmap; this.accent = accent; }
    }
}
