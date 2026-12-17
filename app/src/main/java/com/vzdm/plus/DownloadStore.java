package com.vzdm.plus;

import android.content.Context;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.JSONArray;
import org.json.JSONObject;

public final class DownloadStore {
    private static DownloadStore instance;
    private final File file;
    private final File backupFile;
    private final List<DownloadItem> items = new ArrayList<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    private long lastSaveAt = 0L;

    public interface Listener {
        void onChanged();
    }

    private DownloadStore(Context context) {
        this.file = new File(context.getFilesDir(), "downloads.json");
        this.backupFile = new File(context.getFilesDir(), "downloads.json.bak");
        load();
    }

    public static synchronized DownloadStore get(Context context) {
        if (instance == null) {
            instance = new DownloadStore(context.getApplicationContext());
        }
        return instance;
    }

    private void load() {
        if (loadFromFile(this.file)) {
            return;
        }
        if (this.backupFile.exists()) {
            loadFromFile(this.backupFile);
        }
    }

    private boolean loadFromFile(File f) {
        if (!f.exists() || f.length() <= 0) {
            return false;
        }
        try (FileInputStream fis = new FileInputStream(f)) {
            int len = (int) f.length();
            byte[] buf = new byte[len];
            int off = 0;
            while (off < len) {
                int r = fis.read(buf, off, len - off);
                if (r < 0) {
                    break;
                }
                off += r;
            }
            JSONObject root = new JSONObject(new String(buf, 0, off, StandardCharsets.UTF_8));
            JSONArray arr = root.optJSONArray("items");
            if (arr != null) {
                this.items.clear();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.optJSONObject(i);
                    if (o != null) {
                        this.items.add(DownloadItem.fromJson(o));
                    }
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public void add(DownloadItem item) {
        synchronized (this) {
            this.items.add(0, item);
        }
        saveNow();
        notifyChanged();
    }

    public void addListener(Listener listener) {
        if (!this.listeners.contains(listener)) {
            this.listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        this.listeners.remove(listener);
    }

    public synchronized DownloadItem byId(String id) {
        for (DownloadItem item : this.items) {
            if (item.id.equals(id)) {
                return item;
            }
        }
        return null;
    }

    public synchronized DownloadItem findByUrl(String url) {
        if (url == null) {
            return null;
        }
        String trimmed = url.trim();
        for (DownloadItem item : this.items) {
            if (trimmed.equals(item.url) || trimmed.equals(item.finalUrl)) {
                return item;
            }
        }
        return null;
    }

    public synchronized List<DownloadItem> items() {
        return new ArrayList<>(this.items);
    }

    public void notifyChanged() {
        for (Listener listener : this.listeners) {
            listener.onChanged();
        }
    }

    public void remove(DownloadItem item) {
        synchronized (this) {
            this.items.remove(item);
        }
        saveNow();
        notifyChanged();
    }

    public void removeSilent(DownloadItem item) {
        synchronized (this) {
            this.items.remove(item);
        }
    }

    public synchronized void saveNow() {
        this.lastSaveAt = System.currentTimeMillis();
        try {
            JSONArray arr = new JSONArray();
            for (DownloadItem item : this.items) {
                arr.put(item.toJson());
            }
            JSONObject root = new JSONObject();
            root.put("version", 3);
            root.put("items", arr);
            byte[] payload = root.toString().getBytes(StandardCharsets.UTF_8);

            File tmp = new File(this.file.getParentFile(), "downloads.json.tmp");
            try (FileOutputStream fos = new FileOutputStream(tmp)) {
                fos.write(payload);
                fos.getFD().sync();
            }
            if (this.file.exists()) {
                // Keep a rolling backup before replacing
                try (FileOutputStream bfos = new FileOutputStream(this.backupFile);
                     FileInputStream cfis = new FileInputStream(this.file)) {
                    byte[] copyBuf = new byte[16384];
                    int r;
                    while ((r = cfis.read(copyBuf)) >= 0) {
                        bfos.write(copyBuf, 0, r);
                    }
                } catch (Exception ignored) {
                }
            }
            if (!tmp.renameTo(this.file)) {
                try (FileOutputStream fos = new FileOutputStream(this.file)) {
                    fos.write(payload);
                    fos.getFD().sync();
                }
                tmp.delete();
            }
        } catch (Exception ignored) {
        }
    }

    public synchronized JSONObject exportJson() {
        JSONObject root = new JSONObject();
        try {
            JSONArray arr = new JSONArray();
            for (DownloadItem item : this.items) {
                arr.put(item.toJson());
            }
            root.put("version", 3);
            root.put("items", arr);
        } catch (Exception ignored) {
        }
        return root;
    }

    public int importJson(JSONObject root) {
        if (root == null) {
            return 0;
        }
        JSONArray arr = root.optJSONArray("items");
        if (arr == null) {
            return 0;
        }
        List<DownloadItem> loaded = new ArrayList<>();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                try {
                    DownloadItem item = DownloadItem.fromJson(o);
                    if (item.status == DownloadItem.Status.DOWNLOADING
                            || item.status == DownloadItem.Status.MERGING
                            || item.status == DownloadItem.Status.QUEUED
                            || item.status == DownloadItem.Status.WAITING_NETWORK) {
                        item.status = DownloadItem.Status.PAUSED;
                        item.speedBps = 0L;
                        item.activeWorkers = 0;
                        item.statusDetail = null;
                    }
                    loaded.add(item);
                } catch (Exception ignored) {
                }
            }
        }
        synchronized (this) {
            this.items.clear();
            this.items.addAll(loaded);
        }
        saveNow();
        notifyChanged();
        return loaded.size();
    }

    public void saveThrottled() {
        if (System.currentTimeMillis() - this.lastSaveAt >= 1500L) {
            saveNow();
        }
    }
}
