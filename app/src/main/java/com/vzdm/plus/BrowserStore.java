package com.vzdm.plus;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Persistent storage for VZDM+ Firefox Browser:
 * Bookmarks, History, Popup Whitelist, Homepage Shortcuts & Folders,
 * Ad/Pop-under redirect intelligence, and OAuth/Google-login host awareness.
 */
public final class BrowserStore {
    public static final class Entry {
        public String title;
        public String url;
        public long timestamp;

        public Entry(String title, String url, long timestamp) {
            this.title = (title == null || title.trim().isEmpty()) ? url : title.trim();
            this.url = url;
            this.timestamp = timestamp;
        }
    }

    public static final class Shortcut {
        public String id;
        public String title;
        public String url;

        public Shortcut(String id, String title, String url) {
            this.id = (id == null || id.isEmpty()) ? UUID.randomUUID().toString() : id;
            this.title = (title == null || title.trim().isEmpty()) ? normalizeHost(url) : title.trim();
            this.url = url;
        }
    }

    public static final class HomeNode {
        public String id;
        public boolean isFolder;
        public String title;
        public String url; // used when !isFolder
        public final List<Shortcut> children = new ArrayList<>(); // used when isFolder

        public static HomeNode shortcut(String title, String url) {
            HomeNode n = new HomeNode();
            n.id = UUID.randomUUID().toString();
            n.isFolder = false;
            n.title = (title == null || title.trim().isEmpty()) ? normalizeHost(url) : title.trim();
            n.url = url;
            return n;
        }

        public static HomeNode folder(String title) {
            HomeNode n = new HomeNode();
            n.id = UUID.randomUUID().toString();
            n.isFolder = true;
            n.title = (title == null || title.trim().isEmpty()) ? "Folder" : title.trim();
            n.url = "";
            return n;
        }
    }

    // Known aggressive ad-redirect / pop-under / shortener hijack domains
    private static final Set<String> AD_REDIRECT_DOMAINS = new HashSet<>(Arrays.asList(
            "exe.io", "exey.io", "ouo.io", "ouo.press", "shrinkme.io", "shrinke.me",
            "adf.ly", "bc.vc", "fc.lc", "linkvertise.com", "shorte.st", "sh.st",
            "popads.net", "popcash.net", "propellerads.com", "adsterra.com", "highcpmgate.com",
            "toprevenuegate.com", "effectivegatecpm.com", "profitablegatecpm.com",
            "exoclick.com", "juicyads.com", "trafficjunky.net", "hilltopads.net",
            "clickadu.com", "monetag.com", "acscdn.com", "doubleclick.net",
            "mgid.com", "taboola.com", "outbrain.com", "revcontent.com",
            "admaven.com", "adskeeper.com", "tsyndicate.com", "realsrv.com",
            "pemsrv.com", "magsrv.com", "onclkds.com", "pushame.com",
            "pushub.net", "deloplen.com", "dolohen.com", "alwingulla.com",
            "gloyah.net", "jads.co", "t.co", "safelinku.com", "sfl.gl",
            "semawur.com", "cararegistrasi.com", "duit.cc", "za.gl", "cuty.io",
            "gplinks.co", "droplink.co", "teraboxlink.com", "adfly.site",
            "bet365.com", "1xbet.com", "melbet.com"
    ));

    // OAuth / Account Login domains that MUST NEVER be popup-blocked or ETP-broken
    private static final Set<String> AUTH_HOSTS = new HashSet<>(Arrays.asList(
            "accounts.google.com", "accounts.youtube.com", "myaccount.google.com",
            "oauth2.googleapis.com", "apis.google.com", "ssl.gstatic.com",
            "consent.google.com", "consent.youtube.com", "ogs.google.com",
            "login.microsoftonline.com", "login.live.com", "appleid.apple.com",
            "auth0.com", "id.twitch.tv", "discord.com"
    ));

    private static BrowserStore instance;
    private final Context appCtx;
    private final File file;
    private final File backupFile;
    private final File tempFile;
    private final List<Entry> bookmarks = new ArrayList<>();
    private final List<Entry> history = new ArrayList<>();
    private final Set<String> popupWhitelist = new HashSet<>();
    private final List<HomeNode> homeNodes = new ArrayList<>();
    private boolean homeInitialized = false;

    private BrowserStore(Context ctx) {
        this.appCtx = ctx.getApplicationContext();
        this.file = new File(this.appCtx.getFilesDir(), "browser_data.json");
        this.backupFile = new File(this.appCtx.getFilesDir(), "browser_data.json.bak");
        this.tempFile = new File(this.appCtx.getFilesDir(), "browser_data.json.tmp");
        load();
        if (!homeInitialized) {
            seedDefaultShortcuts();
            homeInitialized = true;
            save();
        } else {
            // Ensure shadow mirror is populated for existing installs
            mirrorHomeNodesToPrefs();
        }
    }

    public static synchronized BrowserStore get(Context ctx) {
        if (instance == null) {
            instance = new BrowserStore(ctx.getApplicationContext());
        }
        return instance;
    }

    private void seedDefaultShortcuts() {
        homeNodes.clear();
        homeNodes.add(HomeNode.shortcut("Google", "https://www.google.com"));
        homeNodes.add(HomeNode.shortcut("YouTube", "https://m.youtube.com"));
        homeNodes.add(HomeNode.shortcut("GitHub", "https://github.com"));
        homeNodes.add(HomeNode.shortcut("Wikipedia", "https://id.wikipedia.org"));

        HomeNode media = HomeNode.folder("Media");
        media.children.add(new Shortcut(null, "YouTube", "https://m.youtube.com"));
        media.children.add(new Shortcut(null, "Twitch", "https://m.twitch.tv"));
        media.children.add(new Shortcut(null, "SoundCloud", "https://soundcloud.com"));
        media.children.add(new Shortcut(null, "Archive", "https://archive.org"));
        homeNodes.add(media);
    }

    /**
     * Restores default shortcuts safely without erasing any existing user shortcuts.
     * Returns number of items added.
     */
    public synchronized int restoreDefaultShortcuts() {
        Set<String> existingUrls = new HashSet<>();
        boolean hasMediaFolder = false;
        for (HomeNode n : homeNodes) {
            if (n.isFolder) {
                if ("Media".equalsIgnoreCase(n.title)) hasMediaFolder = true;
                for (Shortcut sc : n.children) {
                    if (sc.url != null) existingUrls.add(normalizeHost(sc.url));
                }
            } else if (n.url != null) {
                existingUrls.add(normalizeHost(n.url));
            }
        }
        int added = 0;
        String[][] defaults = {
                {"Google", "https://www.google.com"},
                {"YouTube", "https://m.youtube.com"},
                {"GitHub", "https://github.com"},
                {"Wikipedia", "https://id.wikipedia.org"}
        };
        for (String[] d : defaults) {
            if (!existingUrls.contains(normalizeHost(d[1]))) {
                homeNodes.add(HomeNode.shortcut(d[0], d[1]));
                added++;
            }
        }
        if (!hasMediaFolder && homeNodes.size() <= 4) {
            HomeNode media = HomeNode.folder("Media");
            media.children.add(new Shortcut(null, "YouTube", "https://m.youtube.com"));
            media.children.add(new Shortcut(null, "Twitch", "https://m.twitch.tv"));
            media.children.add(new Shortcut(null, "SoundCloud", "https://soundcloud.com"));
            media.children.add(new Shortcut(null, "Archive", "https://archive.org"));
            homeNodes.add(media);
            added++;
        }
        homeInitialized = true;
        if (added > 0) save();
        return added;
    }

    public static boolean isKnownAdRedirectHost(String host) {
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase(Locale.US);
        if (h.startsWith("www.")) h = h.substring(4);
        if (AD_REDIRECT_DOMAINS.contains(h)) return true;
        for (String domain : AD_REDIRECT_DOMAINS) {
            if (h.endsWith("." + domain)) return true;
        }
        return false;
    }

    public static boolean isAuthHost(String urlOrHost) {
        String h = normalizeHost(urlOrHost);
        if (h.isEmpty()) return false;
        if (AUTH_HOSTS.contains(h)) return true;
        for (String a : AUTH_HOSTS) {
            if (h.endsWith("." + a)) return true;
        }
        return false;
    }

    // === Homepage Shortcuts & Folders ===

    public synchronized List<HomeNode> homeNodes() {
        return new ArrayList<>(homeNodes);
    }

    public synchronized List<HomeNode> foldersOnly() {
        List<HomeNode> out = new ArrayList<>();
        for (HomeNode n : homeNodes) {
            if (n.isFolder) out.add(n);
        }
        return out;
    }

    public synchronized HomeNode findNodeById(String id) {
        if (id == null) return null;
        for (HomeNode n : homeNodes) {
            if (id.equals(n.id)) return n;
        }
        return null;
    }

    public synchronized void addShortcut(String title, String url) {
        if (url == null || url.trim().isEmpty()) return;
        homeNodes.add(HomeNode.shortcut(title, ensureHttp(url)));
        save();
    }

    public synchronized HomeNode createFolder(String title) {
        HomeNode f = HomeNode.folder(title);
        homeNodes.add(f);
        save();
        return f;
    }

    public synchronized void addShortcutToFolder(String folderId, String title, String url) {
        HomeNode f = findNodeById(folderId);
        if (f == null || !f.isFolder || url == null || url.trim().isEmpty()) return;
        f.children.add(new Shortcut(null, title, ensureHttp(url)));
        save();
    }

    public synchronized void renameFolder(String folderId, String newTitle) {
        HomeNode f = findNodeById(folderId);
        if (f != null && f.isFolder && newTitle != null && !newTitle.trim().isEmpty()) {
            f.title = newTitle.trim();
            save();
        }
    }

    public synchronized void editShortcut(String nodeId, String newTitle, String newUrl) {
        HomeNode n = findNodeById(nodeId);
        if (n != null && !n.isFolder && newUrl != null && !newUrl.trim().isEmpty()) {
            n.url = ensureHttp(newUrl);
            n.title = (newTitle == null || newTitle.trim().isEmpty()) ? normalizeHost(n.url) : newTitle.trim();
            save();
        }
    }

    public synchronized void editFolderShortcut(String folderId, String shortcutId, String newTitle, String newUrl) {
        HomeNode f = findNodeById(folderId);
        if (f == null || !f.isFolder || newUrl == null || newUrl.trim().isEmpty()) return;
        for (Shortcut s : f.children) {
            if (shortcutId.equals(s.id)) {
                s.url = ensureHttp(newUrl);
                s.title = (newTitle == null || newTitle.trim().isEmpty()) ? normalizeHost(s.url) : newTitle.trim();
                save();
                return;
            }
        }
    }

    public synchronized void moveShortcutToFolder(String shortcutNodeId, String targetFolderId) {
        HomeNode sc = findNodeById(shortcutNodeId);
        HomeNode folder = findNodeById(targetFolderId);
        if (sc == null || sc.isFolder || folder == null || !folder.isFolder) return;
        homeNodes.remove(sc);
        folder.children.add(new Shortcut(sc.id, sc.title, sc.url));
        save();
    }

    public synchronized int moveShortcutsToFolderBatch(List<String> shortcutIds, String targetFolderId) {
        HomeNode folder = findNodeById(targetFolderId);
        if (folder == null || !folder.isFolder || shortcutIds == null || shortcutIds.isEmpty()) return 0;
        Set<String> idSet = new HashSet<>(shortcutIds);
        int moved = 0;
        List<HomeNode> toRemove = new ArrayList<>();
        for (HomeNode n : homeNodes) {
            if (!n.isFolder && idSet.contains(n.id)) {
                folder.children.add(new Shortcut(n.id, n.title, n.url));
                toRemove.add(n);
                moved++;
            }
        }
        if (moved > 0) {
            homeNodes.removeAll(toRemove);
            save();
        }
        return moved;
    }

    public synchronized int moveFolderChildrenOutBatch(String folderId, List<String> shortcutIds) {
        HomeNode folder = findNodeById(folderId);
        if (folder == null || !folder.isFolder || shortcutIds == null || shortcutIds.isEmpty()) return 0;
        Set<String> idSet = new HashSet<>(shortcutIds);
        int moved = 0;
        List<Shortcut> toRemove = new ArrayList<>();
        for (Shortcut s : folder.children) {
            if (idSet.contains(s.id)) {
                HomeNode n = HomeNode.shortcut(s.title, s.url);
                n.id = s.id;
                homeNodes.add(n);
                toRemove.add(s);
                moved++;
            }
        }
        if (moved > 0) {
            folder.children.removeAll(toRemove);
            save();
        }
        return moved;
    }

    public synchronized void moveShortcutOutOfFolder(String folderId, String shortcutId) {
        HomeNode folder = findNodeById(folderId);
        if (folder == null || !folder.isFolder) return;
        for (int i = 0; i < folder.children.size(); i++) {
            Shortcut s = folder.children.get(i);
            if (shortcutId.equals(s.id)) {
                folder.children.remove(i);
                HomeNode n = HomeNode.shortcut(s.title, s.url);
                n.id = s.id;
                homeNodes.add(n);
                save();
                return;
            }
        }
    }

    public synchronized void moveNode(String nodeId, int delta) {
        int idx = -1;
        for (int i = 0; i < homeNodes.size(); i++) {
            if (nodeId.equals(homeNodes.get(i).id)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return;
        int target = Math.max(0, Math.min(homeNodes.size() - 1, idx + delta));
        if (target == idx) return;
        HomeNode n = homeNodes.remove(idx);
        homeNodes.add(target, n);
        save();
    }

    public synchronized boolean moveNodeToIndex(String nodeId, int targetIndex) {
        if (nodeId == null) return false;
        int idx = -1;
        for (int i = 0; i < homeNodes.size(); i++) {
            if (nodeId.equals(homeNodes.get(i).id)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return false;
        int clamped = Math.max(0, Math.min(homeNodes.size() - 1, targetIndex));
        if (clamped == idx) return false;
        HomeNode n = homeNodes.remove(idx);
        homeNodes.add(clamped, n);
        save();
        return true;
    }

    public synchronized HomeNode mergeShortcutsIntoFolder(String draggedId, String targetId, String folderTitle) {
        if (draggedId == null || targetId == null || draggedId.equals(targetId)) return null;
        int dragIdx = -1;
        int targetIdx = -1;
        for (int i = 0; i < homeNodes.size(); i++) {
            String id = homeNodes.get(i).id;
            if (draggedId.equals(id)) dragIdx = i;
            if (targetId.equals(id)) targetIdx = i;
        }
        if (dragIdx < 0 || targetIdx < 0) return null;
        HomeNode a = homeNodes.get(targetIdx);
        HomeNode b = homeNodes.get(dragIdx);
        if (a.isFolder || b.isFolder) return null;
        HomeNode folder = HomeNode.folder(folderTitle != null && !folderTitle.trim().isEmpty() ? folderTitle.trim() : "Folder");
        folder.children.add(new Shortcut(a.id, a.title, a.url));
        folder.children.add(new Shortcut(b.id, b.title, b.url));
        homeNodes.set(targetIdx, folder);
        homeNodes.remove(b);
        save();
        return folder;
    }

    public synchronized void moveFolderChild(String folderId, String shortcutId, int delta) {
        HomeNode f = findNodeById(folderId);
        if (f == null || !f.isFolder) return;
        int idx = -1;
        for (int i = 0; i < f.children.size(); i++) {
            if (shortcutId.equals(f.children.get(i).id)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return;
        int target = Math.max(0, Math.min(f.children.size() - 1, idx + delta));
        if (target == idx) return;
        Shortcut s = f.children.remove(idx);
        f.children.add(target, s);
        save();
    }

    public synchronized boolean moveFolderChildToIndex(String folderId, String shortcutId, int targetIndex) {
        HomeNode f = findNodeById(folderId);
        if (f == null || !f.isFolder || shortcutId == null) return false;
        int idx = -1;
        for (int i = 0; i < f.children.size(); i++) {
            if (shortcutId.equals(f.children.get(i).id)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return false;
        int clamped = Math.max(0, Math.min(f.children.size() - 1, targetIndex));
        if (clamped == idx) return false;
        Shortcut s = f.children.remove(idx);
        f.children.add(clamped, s);
        save();
        return true;
    }

    public synchronized void removeNode(String nodeId) {
        removeNode(nodeId, false);
    }

    public synchronized void removeNode(String nodeId, boolean rescueChildren) {
        for (int i = 0; i < homeNodes.size(); i++) {
            HomeNode n = homeNodes.get(i);
            if (nodeId.equals(n.id)) {
                homeNodes.remove(i);
                if (rescueChildren && n.isFolder && !n.children.isEmpty()) {
                    for (Shortcut s : n.children) {
                        HomeNode rescued = HomeNode.shortcut(s.title, s.url);
                        rescued.id = s.id;
                        homeNodes.add(rescued);
                    }
                }
                save();
                return;
            }
        }
    }

    public synchronized int removeNodesBatch(List<String> nodeIds, boolean rescueChildren) {
        if (nodeIds == null || nodeIds.isEmpty()) return 0;
        Set<String> idSet = new HashSet<>(nodeIds);
        int removed = 0;
        List<HomeNode> rescued = new ArrayList<>();
        for (int i = homeNodes.size() - 1; i >= 0; i--) {
            HomeNode n = homeNodes.get(i);
            if (idSet.contains(n.id)) {
                homeNodes.remove(i);
                removed++;
                if (rescueChildren && n.isFolder && !n.children.isEmpty()) {
                    for (Shortcut s : n.children) {
                        HomeNode rn = HomeNode.shortcut(s.title, s.url);
                        rn.id = s.id;
                        rescued.add(rn);
                    }
                }
            }
        }
        if (!rescued.isEmpty()) {
            homeNodes.addAll(rescued);
        }
        if (removed > 0) save();
        return removed;
    }

    public synchronized void removeFolderChild(String folderId, String shortcutId) {
        HomeNode f = findNodeById(folderId);
        if (f == null || !f.isFolder) return;
        for (int i = 0; i < f.children.size(); i++) {
            if (shortcutId.equals(f.children.get(i).id)) {
                f.children.remove(i);
                save();
                return;
            }
        }
    }

    public synchronized int removeFolderChildrenBatch(String folderId, List<String> shortcutIds) {
        HomeNode f = findNodeById(folderId);
        if (f == null || !f.isFolder || shortcutIds == null || shortcutIds.isEmpty()) return 0;
        Set<String> idSet = new HashSet<>(shortcutIds);
        int removed = 0;
        for (int i = f.children.size() - 1; i >= 0; i--) {
            if (idSet.contains(f.children.get(i).id)) {
                f.children.remove(i);
                removed++;
            }
        }
        if (removed > 0) save();
        return removed;
    }

    private static String ensureHttp(String raw) {
        String s = raw.trim();
        if (s.startsWith("http://") || s.startsWith("https://")) return s;
        return "https://" + s;
    }

    // === Bookmarks, History & Popup Whitelist ===

    public synchronized boolean isBookmarked(String url) {
        if (url == null) return false;
        for (Entry e : bookmarks) {
            if (url.equals(e.url)) return true;
        }
        return false;
    }

    public synchronized boolean toggleBookmark(String title, String url) {
        if (url == null || url.trim().isEmpty()) return false;
        for (int i = 0; i < bookmarks.size(); i++) {
            if (url.equals(bookmarks.get(i).url)) {
                bookmarks.remove(i);
                save();
                return false;
            }
        }
        bookmarks.add(0, new Entry(title, url, System.currentTimeMillis()));
        save();
        return true;
    }

    public synchronized void removeBookmark(String url) {
        for (int i = 0; i < bookmarks.size(); i++) {
            if (url.equals(bookmarks.get(i).url)) {
                bookmarks.remove(i);
                save();
                return;
            }
        }
    }

    public synchronized List<Entry> bookmarks() {
        return new ArrayList<>(bookmarks);
    }

    public synchronized void addHistory(String title, String url) {
        if (url == null || !url.startsWith("http")) return;
        for (int i = 0; i < history.size(); i++) {
            if (url.equals(history.get(i).url)) {
                history.remove(i);
                break;
            }
        }
        history.add(0, new Entry(title, url, System.currentTimeMillis()));
        while (history.size() > 150) {
            history.remove(history.size() - 1);
        }
        save();
    }

    public synchronized List<Entry> history() {
        return new ArrayList<>(history);
    }

    public synchronized void clearHistory() {
        history.clear();
        save();
    }

    public synchronized boolean isPopupWhitelisted(String urlOrHost) {
        String h = normalizeHost(urlOrHost);
        if (h.isEmpty()) return false;
        return popupWhitelist.contains(h);
    }

    public synchronized void allowPopupHost(String urlOrHost) {
        String h = normalizeHost(urlOrHost);
        if (!h.isEmpty()) {
            popupWhitelist.add(h);
            save();
        }
    }

    public synchronized void removePopupHost(String host) {
        String h = normalizeHost(host);
        if (popupWhitelist.remove(h)) {
            save();
        }
    }

    public synchronized List<String> whitelistedHosts() {
        return new ArrayList<>(popupWhitelist);
    }

    public static String normalizeHost(String urlOrHost) {
        if (urlOrHost == null) return "";
        String s = urlOrHost.trim();
        if (s.startsWith("http://") || s.startsWith("https://")) {
            s = HttpCore.hostOf(s);
        }
        s = s.toLowerCase(Locale.US);
        if (s.startsWith("www.")) s = s.substring(4);
        return s;
    }

    private void load() {
        boolean loadedPrimary = loadFromFile(file);
        if (!loadedPrimary) {
            // Auto-recover from crash-safe backup file if main file was truncated/corrupted
            if (loadFromFile(backupFile)) {
                save();
            }
        }
        // Extra safety: if homeNodes failed to load from disk, recover from SharedPreferences shadow mirror
        if (!homeInitialized) {
            try {
                SharedPreferences sp = appCtx.getSharedPreferences("vzdm_home_mirror", Context.MODE_PRIVATE);
                String mirrored = sp.getString("homeNodesJson", "");
                if (mirrored != null && !mirrored.isEmpty()) {
                    JSONArray hn = new JSONArray(mirrored);
                    parseHomeNodesArray(hn, homeNodes);
                    homeInitialized = true;
                    save();
                }
            } catch (Exception ignored) {
            }
        }
    }

    private boolean loadFromFile(File src) {
        if (src == null || !src.exists() || src.length() <= 0) return false;
        try (FileInputStream fis = new FileInputStream(src)) {
            byte[] buf = new byte[(int) src.length()];
            int off = 0;
            while (off < buf.length) {
                int r = fis.read(buf, off, buf.length - off);
                if (r < 0) break;
                off += r;
            }
            JSONObject root = new JSONObject(new String(buf, 0, off, StandardCharsets.UTF_8));
            bookmarks.clear();
            history.clear();
            popupWhitelist.clear();
            readEntries(root.optJSONArray("bookmarks"), bookmarks);
            readEntries(root.optJSONArray("history"), history);
            JSONArray wl = root.optJSONArray("whitelist");
            if (wl != null) {
                for (int i = 0; i < wl.length(); i++) {
                    String h = wl.optString(i, "");
                    if (!h.isEmpty()) popupWhitelist.add(h);
                }
            }
            if (root.has("homeNodes")) {
                homeInitialized = true;
                homeNodes.clear();
                parseHomeNodesArray(root.optJSONArray("homeNodes"), homeNodes);
            }
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private void parseHomeNodesArray(JSONArray hn, List<HomeNode> dst) {
        if (hn == null) return;
        for (int i = 0; i < hn.length(); i++) {
            JSONObject o = hn.optJSONObject(i);
            if (o == null) continue;
            HomeNode node = new HomeNode();
            node.id = o.optString("id", UUID.randomUUID().toString());
            node.isFolder = o.optBoolean("f", false);
            node.title = o.optString("t", "");
            node.url = o.optString("u", "");
            if (node.isFolder) {
                JSONArray ch = o.optJSONArray("c");
                if (ch != null) {
                    for (int k = 0; k < ch.length(); k++) {
                        JSONObject co = ch.optJSONObject(k);
                        if (co != null) {
                            String cu = co.optString("u", "");
                            if (!cu.isEmpty()) {
                                node.children.add(new Shortcut(
                                        co.optString("id", ""),
                                        co.optString("t", cu),
                                        cu));
                            }
                        }
                    }
                }
                dst.add(node);
            } else if (!node.url.isEmpty()) {
                dst.add(node);
            }
        }
    }

    private void mirrorHomeNodesToPrefs() {
        try {
            JSONObject exported = exportJson();
            JSONArray hn = exported.optJSONArray("homeNodes");
            if (hn != null) {
                appCtx.getSharedPreferences("vzdm_home_mirror", Context.MODE_PRIVATE)
                        .edit()
                        .putString("homeNodesJson", hn.toString())
                        .apply();
            }
        } catch (Exception ignored) {
        }
    }

    private void readEntries(JSONArray arr, List<Entry> dst) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) {
                String u = o.optString("u", "");
                if (!u.isEmpty()) {
                    dst.add(new Entry(o.optString("t", u), u, o.optLong("ts", 0L)));
                }
            }
        }
    }

    public synchronized JSONObject exportJson() {
        JSONObject root = new JSONObject();
        try {
            root.put("bookmarks", writeEntries(bookmarks));
            root.put("history", writeEntries(history));
            JSONArray wl = new JSONArray();
            for (String h : popupWhitelist) wl.put(h);
            root.put("whitelist", wl);
            JSONArray hn = new JSONArray();
            for (HomeNode node : homeNodes) {
                JSONObject o = new JSONObject();
                o.put("id", node.id);
                o.put("f", node.isFolder);
                o.put("t", node.title);
                o.put("u", node.url);
                if (node.isFolder) {
                    JSONArray ch = new JSONArray();
                    for (Shortcut s : node.children) {
                        JSONObject co = new JSONObject();
                        co.put("id", s.id);
                        co.put("t", s.title);
                        co.put("u", s.url);
                        ch.put(co);
                    }
                    o.put("c", ch);
                }
                hn.put(o);
            }
            root.put("homeNodes", hn);
        } catch (Exception ignored) {
        }
        return root;
    }

    public synchronized void importJson(JSONObject root, boolean restoreHome, boolean restoreBookmarks,
                                        boolean restoreHistory, boolean restoreWhitelist) {
        if (root == null) return;
        if (restoreBookmarks && root.has("bookmarks")) {
            bookmarks.clear();
            readEntries(root.optJSONArray("bookmarks"), bookmarks);
        }
        if (restoreHistory && root.has("history")) {
            history.clear();
            readEntries(root.optJSONArray("history"), history);
        }
        if (restoreWhitelist && root.has("whitelist")) {
            popupWhitelist.clear();
            JSONArray wl = root.optJSONArray("whitelist");
            if (wl != null) {
                for (int i = 0; i < wl.length(); i++) {
                    String h = wl.optString(i, "");
                    if (!h.isEmpty()) popupWhitelist.add(h);
                }
            }
        }
        if (restoreHome && root.has("homeNodes")) {
            homeNodes.clear();
            homeInitialized = true;
            JSONArray hn = root.optJSONArray("homeNodes");
            if (hn != null) {
                for (int i = 0; i < hn.length(); i++) {
                    JSONObject o = hn.optJSONObject(i);
                    if (o == null) continue;
                    HomeNode node = new HomeNode();
                    node.id = o.optString("id", UUID.randomUUID().toString());
                    node.isFolder = o.optBoolean("f", false);
                    node.title = o.optString("t", "");
                    node.url = o.optString("u", "");
                    if (node.isFolder) {
                        JSONArray ch = o.optJSONArray("c");
                        if (ch != null) {
                            for (int k = 0; k < ch.length(); k++) {
                                JSONObject co = ch.optJSONObject(k);
                                if (co != null) {
                                    String cu = co.optString("u", "");
                                    if (!cu.isEmpty()) {
                                        node.children.add(new Shortcut(
                                                co.optString("id", ""),
                                                co.optString("t", cu),
                                                cu));
                                    }
                                }
                            }
                        }
                        homeNodes.add(node);
                    } else if (!node.url.isEmpty()) {
                        homeNodes.add(node);
                    }
                }
            }
        }
        save();
    }

    private void save() {
        try {
            JSONObject root = exportJson();
            byte[] data = root.toString().getBytes(StandardCharsets.UTF_8);
            // Crash-safe atomic write: write temp -> fsync -> keep .bak -> rename
            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                fos.write(data);
                fos.flush();
                try {
                    fos.getFD().sync();
                } catch (Exception ignored) {
                }
            }
            if (file.exists() && file.length() > 2) {
                copyFileQuiet(file, backupFile);
            }
            if (!tempFile.renameTo(file)) {
                try (FileOutputStream fos = new FileOutputStream(file)) {
                    fos.write(data);
                    fos.flush();
                }
                tempFile.delete();
            }
            mirrorHomeNodesToPrefs();
        } catch (Exception ignored) {
        }
    }

    private static void copyFileQuiet(File src, File dst) {
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
            out.flush();
        } catch (Exception ignored) {
        }
    }

    private JSONArray writeEntries(List<Entry> src) throws Exception {
        JSONArray arr = new JSONArray();
        for (Entry e : src) {
            JSONObject o = new JSONObject();
            o.put("t", e.title);
            o.put("u", e.url);
            o.put("ts", e.timestamp);
            arr.put(o);
        }
        return arr;
    }
}
