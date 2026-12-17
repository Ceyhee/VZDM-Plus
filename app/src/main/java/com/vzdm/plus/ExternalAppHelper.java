package com.vzdm.plus;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Fast, multi-layer detector for installed non-browser Android apps capable of handling
 * the active webpage URL (e.g., YouTube, YouTube ReVanced, Shopee, Tokopedia, Lazada,
 * TikTok, Instagram, WhatsApp, Telegram, Spotify, Maps, etc.) or a captured external
 * scheme intent (intent://, shopeeid://, vnd.youtube://, tel:, mailto:, market:),
 * so VZDM+ detects apps immediately without ever auto-hijacking browsing without consent.
 */
public final class ExternalAppHelper {
    public static final class AppTarget {
        public final String packageName;
        public final String activityName;
        public final String label;
        public final Drawable icon;
        public final Intent launchIntent;
        public final String targetUri;
        public final boolean fromPendingScheme;

        public AppTarget(String packageName, String activityName, String label, Drawable icon,
                         Intent launchIntent, String targetUri, boolean fromPendingScheme) {
            this.packageName = packageName != null ? packageName : "";
            this.activityName = activityName != null ? activityName : "";
            this.label = (label != null && !label.trim().isEmpty()) ? label.trim() : this.packageName;
            this.icon = icon;
            this.launchIntent = launchIntent;
            this.targetUri = targetUri != null ? targetUri : "";
            this.fromPendingScheme = fromPendingScheme;
        }
    }

    public static final class ParsedExternalIntent {
        public final String rawUri;
        public final String browserFallbackUrl;
        public final String packageName;
        public final String appLabel;
        public final Drawable appIcon;
        public final Intent launchIntent;
        public final boolean canLaunch;

        public ParsedExternalIntent(String rawUri, String browserFallbackUrl, String packageName,
                                    String appLabel, Drawable appIcon, Intent launchIntent, boolean canLaunch) {
            this.rawUri = rawUri != null ? rawUri : "";
            this.browserFallbackUrl = browserFallbackUrl != null ? browserFallbackUrl : "";
            this.packageName = packageName != null ? packageName : "";
            this.appLabel = appLabel != null ? appLabel : "";
            this.appIcon = appIcon;
            this.launchIntent = launchIntent;
            this.canLaunch = canLaunch;
        }
    }

    private static final class DomainRule {
        final String[] hosts;
        final String[] packages;
        final String fallbackScheme;

        DomainRule(String[] hosts, String[] packages, String fallbackScheme) {
            this.hosts = hosts;
            this.packages = packages;
            this.fallbackScheme = fallbackScheme;
        }
    }

    // Fallback registry for popular sites whose homepage URL ("/") may not match strict pathPrefix
    // intent-filters in Android manifests (e.g. Shopee, Tokopedia, TikTok, YouTube, Instagram, etc.).
    private static final DomainRule[] KNOWN_DOMAIN_RULES = new DomainRule[]{
            new DomainRule(
                    new String[]{"music.youtube.com"},
                    new String[]{"com.google.android.apps.youtube.music", "app.revanced.android.apps.youtube.music"},
                    ""
            ),
            new DomainRule(
                    new String[]{"youtube.com", "youtu.be"},
                    new String[]{
                            "com.google.android.youtube",
                            "app.revanced.android.youtube",
                            "app.rvx.android.youtube",
                            "org.schabi.newpipe",
                            "org.polymorphicshade.tubular"
                    },
                    ""
            ),
            new DomainRule(
                    new String[]{"shopee.co.id", "s.shopee.co.id", "id.shp.ee", "shp.ee", "shopee.com"},
                    new String[]{"com.shopee.id", "com.shopee.my", "com.shopee.sg", "com.shopee.ph", "com.shopee.th", "com.shopee.vn"},
                    "shopeeid://home"
            ),
            new DomainRule(
                    new String[]{"shopee.com.my"},
                    new String[]{"com.shopee.my", "com.shopee.id"},
                    ""
            ),
            new DomainRule(
                    new String[]{"shopee.sg"},
                    new String[]{"com.shopee.sg", "com.shopee.id"},
                    ""
            ),
            new DomainRule(
                    new String[]{"shopee.ph"},
                    new String[]{"com.shopee.ph"},
                    ""
            ),
            new DomainRule(
                    new String[]{"shopee.co.th"},
                    new String[]{"com.shopee.th"},
                    ""
            ),
            new DomainRule(
                    new String[]{"shopee.vn"},
                    new String[]{"com.shopee.vn"},
                    ""
            ),
            new DomainRule(
                    new String[]{"tokopedia.com", "tokopedia.link"},
                    new String[]{"com.tokopedia.tkpd"},
                    "tokopedia://home"
            ),
            new DomainRule(
                    new String[]{"lazada.co.id", "s.lazada.co.id", "lazada.com", "lazada.com.my", "lazada.sg"},
                    new String[]{"com.lazada.android"},
                    ""
            ),
            new DomainRule(
                    new String[]{"blibli.com"},
                    new String[]{"blibli.mobile.commerce"},
                    ""
            ),
            new DomainRule(
                    new String[]{"bukalapak.com"},
                    new String[]{"com.bukalapak.android"},
                    ""
            ),
            new DomainRule(
                    new String[]{"tiktok.com", "vt.tiktok.com", "vm.tiktok.com"},
                    new String[]{"com.ss.android.ugc.trill", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill.go"},
                    ""
            ),
            new DomainRule(
                    new String[]{"instagram.com", "instagr.am"},
                    new String[]{"com.instagram.android", "com.instagram.lite"},
                    ""
            ),
            new DomainRule(
                    new String[]{"threads.net", "threads.com"},
                    new String[]{"com.instagram.barcelona"},
                    ""
            ),
            new DomainRule(
                    new String[]{"facebook.com", "fb.com", "fb.watch"},
                    new String[]{"com.facebook.katana", "com.facebook.lite"},
                    ""
            ),
            new DomainRule(
                    new String[]{"whatsapp.com", "wa.me"},
                    new String[]{"com.whatsapp", "com.whatsapp.w4b"},
                    ""
            ),
            new DomainRule(
                    new String[]{"t.me", "telegram.me", "telegram.org"},
                    new String[]{"org.telegram.messenger", "org.telegram.messenger.web", "org.thunderdog.challegram", "tw.nekomimi.nekogram"},
                    ""
            ),
            new DomainRule(
                    new String[]{"x.com", "twitter.com"},
                    new String[]{"com.twitter.android", "com.twitter.android.lite"},
                    ""
            ),
            new DomainRule(
                    new String[]{"spotify.com"},
                    new String[]{"com.spotify.music", "com.spotify.lite"},
                    ""
            ),
            new DomainRule(
                    new String[]{"reddit.com", "redd.it"},
                    new String[]{"com.reddit.frontpage"},
                    ""
            ),
            new DomainRule(
                    new String[]{"maps.google.com", "maps.app.goo.gl"},
                    new String[]{"com.google.android.apps.maps"},
                    ""
            ),
            new DomainRule(
                    new String[]{"play.google.com"},
                    new String[]{"com.android.vending"},
                    ""
            ),
            new DomainRule(
                    new String[]{"netflix.com"},
                    new String[]{"com.netflix.mediaclient"},
                    ""
            ),
            new DomainRule(
                    new String[]{"vidio.com"},
                    new String[]{"com.vidio.android"},
                    ""
            ),
            new DomainRule(
                    new String[]{"bilibili.tv", "bilibili.com"},
                    new String[]{"com.bstar.intl", "tv.danmaku.bili"},
                    ""
            ),
            new DomainRule(
                    new String[]{"gojek.com", "gofood.co.id"},
                    new String[]{"com.gojek.app"},
                    ""
            ),
            new DomainRule(
                    new String[]{"grab.com"},
                    new String[]{"com.grabtaxi.passenger"},
                    ""
            ),
            new DomainRule(
                    new String[]{"dana.id", "link.dana.id"},
                    new String[]{"id.dana"},
                    ""
            ),
            new DomainRule(
                    new String[]{"ovo.id"},
                    new String[]{"ovo.id"},
                    ""
            ),
            new DomainRule(
                    new String[]{"traveloka.com"},
                    new String[]{"com.traveloka.android"},
                    ""
            ),
            new DomainRule(
                    new String[]{"discord.com", "discord.gg"},
                    new String[]{"com.discord"},
                    ""
            ),
            new DomainRule(
                    new String[]{"twitch.tv"},
                    new String[]{"tv.twitch.android.app"},
                    ""
            ),
            new DomainRule(
                    new String[]{"pinterest.com", "pin.it"},
                    new String[]{"com.pinterest"},
                    ""
            ),
            new DomainRule(
                    new String[]{"linkedin.com", "lnkd.in"},
                    new String[]{"com.linkedin.android"},
                    ""
            ),
            new DomainRule(
                    new String[]{"github.com"},
                    new String[]{"com.github.android"},
                    ""
            ),
            new DomainRule(
                    new String[]{"chatgpt.com", "chat.openai.com"},
                    new String[]{"com.openai.chatgpt"},
                    ""
            ),
            new DomainRule(
                    new String[]{"soundcloud.com"},
                    new String[]{"com.soundcloud.android"},
                    ""
            ),
            new DomainRule(
                    new String[]{"line.me"},
                    new String[]{"jp.naver.line.android"},
                    ""
            ),
            new DomainRule(
                    new String[]{"zoom.us"},
                    new String[]{"us.zoom.videomeetings"},
                    ""
            ),
            new DomainRule(
                    new String[]{"drive.google.com", "docs.google.com"},
                    new String[]{"com.google.android.apps.docs"},
                    ""
            ),
            new DomainRule(
                    new String[]{"amazon.com", "amzn.to"},
                    new String[]{"com.amazon.mShop.android.shopping"},
                    ""
            ),
            new DomainRule(
                    new String[]{"aliexpress.com"},
                    new String[]{"com.alibaba.aliexpresshd"},
                    ""
            )
    };

    private static final class CacheEntry {
        final List<AppTarget> targets;
        final long timestamp;

        CacheEntry(List<AppTarget> targets, long timestamp) {
            this.targets = targets;
            this.timestamp = timestamp;
        }
    }

    private static final Object CACHE_LOCK = new Object();
    private static final LinkedHashMap<String, CacheEntry> QUERY_CACHE =
            new LinkedHashMap<String, CacheEntry>(32, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CacheEntry> eldest) {
                    return size() > 28;
                }
            };

    private static volatile Set<String> cachedBrowserPackages = null;
    private static volatile long cachedBrowsersAt = 0L;

    private ExternalAppHelper() {
    }

    private static int queryFlags() {
        // On API 23+, MATCH_ALL returns ALL matching handlers even on Android 12+ where
        // unverified App Links or disabled "Open by default" apps would be hidden by MATCH_DEFAULT_ONLY.
        return Build.VERSION.SDK_INT >= 23
                ? PackageManager.MATCH_ALL
                : PackageManager.MATCH_DEFAULT_ONLY;
    }

    private static Set<String> getBrowserPackages(Context ctx) {
        long now = System.currentTimeMillis();
        Set<String> cached = cachedBrowserPackages;
        if (cached != null && (now - cachedBrowsersAt) < 45_000L) {
            return cached;
        }
        Set<String> set = new HashSet<>();
        set.add(ctx.getPackageName());
        try {
            PackageManager pm = ctx.getPackageManager();
            int flags = queryFlags();
            Intent probe = new Intent(Intent.ACTION_VIEW, Uri.parse("https://vzdm-browser-probe.invalid/"));
            probe.addCategory(Intent.CATEGORY_BROWSABLE);
            List<ResolveInfo> list = pm.queryIntentActivities(probe, flags);
            if (list != null) {
                for (ResolveInfo ri : list) {
                    if (ri != null && ri.activityInfo != null && ri.activityInfo.packageName != null) {
                        set.add(ri.activityInfo.packageName);
                    }
                }
            }
            Intent probeHttp = new Intent(Intent.ACTION_VIEW, Uri.parse("http://vzdm-browser-probe.invalid/"));
            probeHttp.addCategory(Intent.CATEGORY_BROWSABLE);
            List<ResolveInfo> list2 = pm.queryIntentActivities(probeHttp, flags);
            if (list2 != null) {
                for (ResolveInfo ri : list2) {
                    if (ri != null && ri.activityInfo != null && ri.activityInfo.packageName != null) {
                        set.add(ri.activityInfo.packageName);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        cachedBrowserPackages = set;
        cachedBrowsersAt = now;
        return set;
    }

    private static boolean isSystemResolver(String pkg, String cls) {
        if (pkg == null) return true;
        String p = pkg.toLowerCase(Locale.US);
        if ("android".equals(p) || p.equals("com.android.intentresolver") || p.equals("com.google.android.intentresolver")) {
            return true;
        }
        if (cls != null) {
            String c = cls.toLowerCase(Locale.US);
            if (c.contains("resolveractivity") || c.contains("chooseractivity")) return true;
        }
        return false;
    }

    private static String safeAppLabel(PackageManager pm, ResolveInfo ri) {
        try {
            if (ri != null && ri.activityInfo != null && ri.activityInfo.applicationInfo != null) {
                CharSequence appLbl = pm.getApplicationLabel(ri.activityInfo.applicationInfo);
                if (appLbl != null && appLbl.length() > 0) return appLbl.toString().trim();
            }
            if (ri != null) {
                CharSequence actLbl = ri.loadLabel(pm);
                if (actLbl != null && actLbl.length() > 0) return actLbl.toString().trim();
            }
        } catch (Exception ignored) {
        }
        return (ri != null && ri.activityInfo != null) ? ri.activityInfo.packageName : "Aplikasi";
    }

    private static Drawable safeAppIcon(PackageManager pm, ResolveInfo ri) {
        try {
            if (ri != null && ri.activityInfo != null && ri.activityInfo.applicationInfo != null) {
                Drawable d = pm.getApplicationIcon(ri.activityInfo.applicationInfo);
                if (d != null) return d;
            }
            if (ri != null) {
                return ri.loadIcon(pm);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /**
     * Parses a non-HTTP external URI (intent://, shopeeid://, vnd.youtube://, tel:, mailto:, market:, etc.)
     * without launching it, resolving target app name, icon, and browser_fallback_url.
     */
    public static ParsedExternalIntent parseExternalScheme(Context ctx, String rawUri) {
        if (ctx == null || rawUri == null || rawUri.trim().isEmpty()) {
            return new ParsedExternalIntent(rawUri, "", "", "", null, null, false);
        }
        String fallbackUrl = "";
        try {
            Intent ext = Intent.parseUri(rawUri, Intent.URI_INTENT_SCHEME);
            if (ext == null) {
                return new ParsedExternalIntent(rawUri, "", "", "", null, null, false);
            }
            String fb = ext.getStringExtra("browser_fallback_url");
            if (fb != null && (fb.startsWith("http://") || fb.startsWith("https://"))) {
                fallbackUrl = fb;
            }
            // Security best practice for web-originating intents
            ext.addCategory(Intent.CATEGORY_BROWSABLE);
            ext.setSelector(null);
            ext.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);

            PackageManager pm = ctx.getPackageManager();
            Set<String> browsers = getBrowserPackages(ctx);
            List<ResolveInfo> resolved = pm.queryIntentActivities(ext, queryFlags());
            if (resolved == null || resolved.isEmpty()) {
                // Retry without CATEGORY_BROWSABLE in case app filter only declared DEFAULT
                Intent relaxed = new Intent(ext);
                relaxed.removeCategory(Intent.CATEGORY_BROWSABLE);
                resolved = pm.queryIntentActivities(relaxed, queryFlags());
            }
            if (resolved != null) {
                for (ResolveInfo ri : resolved) {
                    if (ri == null || ri.activityInfo == null || !ri.activityInfo.exported) continue;
                    String pkg = ri.activityInfo.packageName;
                    if (pkg == null || browsers.contains(pkg) || isSystemResolver(pkg, ri.activityInfo.name)) {
                        continue;
                    }
                    Intent direct = new Intent(ext);
                    direct.setComponent(new ComponentName(pkg, ri.activityInfo.name));
                    direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    return new ParsedExternalIntent(
                            rawUri,
                            fallbackUrl,
                            pkg,
                            safeAppLabel(pm, ri),
                            safeAppIcon(pm, ri),
                            direct,
                            true
                    );
                }
            }

            // Fallback: if intent explicitly specifies a package, verify if installed
            String explicitPkg = ext.getPackage();
            if (explicitPkg != null && !explicitPkg.isEmpty() && !browsers.contains(explicitPkg)) {
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(explicitPkg, 0);
                    if (ai != null && ai.enabled) {
                        CharSequence lbl = pm.getApplicationLabel(ai);
                        Drawable ic = pm.getApplicationIcon(ai);
                        return new ParsedExternalIntent(
                                rawUri,
                                fallbackUrl,
                                explicitPkg,
                                lbl != null ? lbl.toString().trim() : explicitPkg,
                                ic,
                                ext,
                                true
                        );
                    }
                } catch (Exception ignored) {
                }
            }

            // Well-known system schemes (tel:, mailto:, sms:, geo:, market:)
            String scheme = Uri.parse(rawUri).getScheme();
            String lowScheme = scheme != null ? scheme.toLowerCase(Locale.US) : "";
            if ("tel".equals(lowScheme) || "mailto".equals(lowScheme) || "sms".equals(lowScheme)
                    || "smsto".equals(lowScheme) || "geo".equals(lowScheme) || "market".equals(lowScheme)) {
                ResolveInfo single = pm.resolveActivity(ext, PackageManager.MATCH_DEFAULT_ONLY);
                if (single != null && single.activityInfo != null
                        && !ctx.getPackageName().equals(single.activityInfo.packageName)) {
                    String niceLabel = friendlySchemeLabel(lowScheme, safeAppLabel(pm, single));
                    Drawable ic = isSystemResolver(single.activityInfo.packageName, single.activityInfo.name)
                            ? null : safeAppIcon(pm, single);
                    return new ParsedExternalIntent(
                            rawUri, fallbackUrl, single.activityInfo.packageName, niceLabel, ic, ext, true);
                }
            }
        } catch (Exception ignored) {
        }
        return new ParsedExternalIntent(rawUri, fallbackUrl, "", "", null, null, false);
    }

    private static String friendlySchemeLabel(String scheme, String resolvedLabel) {
        if (resolvedLabel != null && !resolvedLabel.isEmpty()
                && !resolvedLabel.equalsIgnoreCase("android")
                && !resolvedLabel.toLowerCase(Locale.US).contains("resolver")) {
            return resolvedLabel;
        }
        switch (scheme) {
            case "tel": return "Telepon";
            case "mailto": return "Email";
            case "sms":
            case "smsto": return "Pesan";
            case "geo": return "Peta";
            case "market": return "Play Store";
            default: return "Aplikasi eksternal";
        }
    }

    /**
     * Converts a captured ParsedExternalIntent into a 1-element AppTarget list for unified banner/launcher UI.
     */
    public static List<AppTarget> fromParsedIntent(ParsedExternalIntent parsed) {
        if (parsed == null || !parsed.canLaunch || parsed.launchIntent == null) {
            return Collections.emptyList();
        }
        String actName = parsed.launchIntent.getComponent() != null
                ? parsed.launchIntent.getComponent().getClassName() : "";
        return Collections.singletonList(new AppTarget(
                parsed.packageName,
                actName,
                parsed.appLabel,
                parsed.appIcon,
                parsed.launchIntent,
                parsed.rawUri,
                true
        ));
    }

    /**
     * Finds all installed non-browser apps that can open the given webpage URL and/or captured pending external URI.
     * Uses 4 layers:
     * 1) Captured pending external scheme (intent://, shopeeid://, vnd.youtube://)
     * 2) Exact HTTP/HTTPS PackageManager App-Link query (MATCH_ALL)
     * 3) Canonical host variants (m. -> www./root, root -> www., x.com -> twitter.com, youtu.be -> www.youtube.com)
     * 4) Built-in popular domain-to-package registry (catches homepages whose "/" doesn't match strict pathPrefix filters)
     */
    public static List<AppTarget> findAppsForUrl(Context ctx, String pageUrl, String pendingExternalUri) {
        if (ctx == null) return Collections.emptyList();
        String safeUrl = pageUrl != null ? pageUrl.trim() : "";
        String safePending = pendingExternalUri != null ? pendingExternalUri.trim() : "";
        if (safeUrl.isEmpty() && safePending.isEmpty()) return Collections.emptyList();

        String cacheKey = safeUrl + "\n" + safePending;
        long now = System.currentTimeMillis();
        synchronized (CACHE_LOCK) {
            CacheEntry ce = QUERY_CACHE.get(cacheKey);
            if (ce != null && (now - ce.timestamp) < 10_000L) {
                return ce.targets;
            }
        }

        PackageManager pm = ctx.getPackageManager();
        Set<String> browsers = getBrowserPackages(ctx);
        Map<String, AppTarget> found = new LinkedHashMap<>();

        // Layer 1: Captured pending external URI (highest specificity)
        if (!safePending.isEmpty()) {
            ParsedExternalIntent parsed = parseExternalScheme(ctx, safePending);
            if (parsed.canLaunch && parsed.launchIntent != null && !parsed.packageName.isEmpty()
                    && !browsers.contains(parsed.packageName)) {
                String actName = parsed.launchIntent.getComponent() != null
                        ? parsed.launchIntent.getComponent().getClassName() : "";
                found.put(parsed.packageName, new AppTarget(
                        parsed.packageName, actName, parsed.appLabel, parsed.appIcon,
                        parsed.launchIntent, safePending, true));
            }
        }

        // Layer 2 & 3: Query installed non-browser app-link handlers for active HTTP/HTTPS URL + host variants
        if (safeUrl.startsWith("http://") || safeUrl.startsWith("https://")) {
            collectHttpHandlers(pm, browsers, safeUrl, safeUrl, found, true);

            // Probe canonical/alternate host variants (e.g. m.youtube.com -> www.youtube.com & youtube.com,
            // shopee.co.id -> www.shopee.co.id) so mobile/root URLs match native app filters reliably
            List<String> variants = buildAlternateUrls(safeUrl);
            for (String alt : variants) {
                collectHttpHandlers(pm, browsers, alt, safeUrl, found, true);
            }

            // If still empty, retry without CATEGORY_BROWSABLE in case an app only declared ACTION_VIEW + DEFAULT
            if (found.isEmpty()) {
                collectHttpHandlers(pm, browsers, safeUrl, safeUrl, found, false);
                for (String alt : variants) {
                    collectHttpHandlers(pm, browsers, alt, safeUrl, found, false);
                }
            }

            // Layer 4: Popular domain-to-package fallback (catches Shopee/Tokopedia/TikTok/YouTube/etc. homepages
            // whose "/" root path doesn't match strict pathPrefix intent-filters)
            collectKnownDomainApps(pm, browsers, safeUrl, found);
        }

        List<AppTarget> result = found.isEmpty()
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(found.values()));
        synchronized (CACHE_LOCK) {
            QUERY_CACHE.put(cacheKey, new CacheEntry(result, now));
        }
        return result;
    }

    private static void collectHttpHandlers(PackageManager pm, Set<String> browsers,
                                            String probeUrl, String launchUrl,
                                            Map<String, AppTarget> out, boolean requireBrowsable) {
        try {
            Intent queryIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(probeUrl));
            if (requireBrowsable) {
                queryIntent.addCategory(Intent.CATEGORY_BROWSABLE);
            }
            List<ResolveInfo> list = pm.queryIntentActivities(queryIntent, queryFlags());
            if (list == null || list.isEmpty()) return;

            for (ResolveInfo ri : list) {
                if (ri == null || ri.activityInfo == null) continue;
                ActivityInfo ai = ri.activityInfo;
                if (!ai.exported || ai.packageName == null) continue;
                String pkg = ai.packageName;
                if (browsers.contains(pkg) || isSystemResolver(pkg, ai.name) || out.containsKey(pkg)) {
                    continue;
                }
                Intent launch = new Intent(Intent.ACTION_VIEW, Uri.parse(launchUrl));
                launch.addCategory(Intent.CATEGORY_BROWSABLE);
                launch.setComponent(new ComponentName(pkg, ai.name));
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                out.put(pkg, new AppTarget(
                        pkg,
                        ai.name,
                        safeAppLabel(pm, ri),
                        safeAppIcon(pm, ri),
                        launch,
                        launchUrl,
                        false
                ));
            }
        } catch (Exception ignored) {
        }
    }

    private static List<String> buildAlternateUrls(String url) {
        List<String> alts = new ArrayList<>(3);
        try {
            Uri u = Uri.parse(url);
            String host = u.getHost();
            if (host == null || host.isEmpty()) return alts;
            String low = host.toLowerCase(Locale.US);
            List<String> altHosts = new ArrayList<>(3);

            if (low.startsWith("m.") && low.length() > 4) {
                String bare = host.substring(2);
                altHosts.add("www." + bare);
                altHosts.add(bare);
            } else if (low.startsWith("mobile.") && low.length() > 9) {
                String bare = host.substring(7);
                altHosts.add("www." + bare);
                altHosts.add(bare);
            } else if (low.startsWith("www.") && low.length() > 6) {
                altHosts.add(host.substring(4));
            } else {
                altHosts.add("www." + host);
            }

            if ("x.com".equals(low) || "www.x.com".equals(low) || "mobile.x.com".equals(low)) {
                altHosts.add("twitter.com");
            } else if ("youtu.be".equals(low)) {
                altHosts.add("www.youtube.com");
            }

            for (String h : altHosts) {
                String built = u.buildUpon().authority(h).build().toString();
                if (!built.equals(url) && !alts.contains(built)) {
                    alts.add(built);
                }
            }
        } catch (Exception ignored) {
        }
        return alts;
    }

    private static void collectKnownDomainApps(PackageManager pm, Set<String> browsers,
                                               String pageUrl, Map<String, AppTarget> out) {
        String host = "";
        try {
            Uri u = Uri.parse(pageUrl);
            if (u.getHost() != null) host = u.getHost().toLowerCase(Locale.US);
        } catch (Exception ignored) {
        }
        if (host.isEmpty()) return;

        for (DomainRule rule : KNOWN_DOMAIN_RULES) {
            if (!matchesAnyHost(host, rule.hosts)) continue;
            for (String pkg : rule.packages) {
                if (browsers.contains(pkg) || out.containsKey(pkg)) continue;
                try {
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    if (ai == null || !ai.enabled) continue;

                    Intent launch = buildBestPackageIntent(pm, pkg, pageUrl, rule.fallbackScheme);
                    if (launch == null) continue;

                    CharSequence lblCs = pm.getApplicationLabel(ai);
                    String lbl = (lblCs != null && lblCs.length() > 0) ? lblCs.toString().trim() : pkg;
                    Drawable ic = null;
                    try {
                        ic = pm.getApplicationIcon(ai);
                    } catch (Exception ignored) {
                    }
                    String actName = launch.getComponent() != null ? launch.getComponent().getClassName() : "";
                    out.put(pkg, new AppTarget(pkg, actName, lbl, ic, launch, pageUrl, false));
                } catch (PackageManager.NameNotFoundException ignored) {
                } catch (Exception ignored) {
                }
            }
            // Stop at first matching domain rule (most specific rules like music.youtube.com come first)
            break;
        }
    }

    private static boolean matchesAnyHost(String host, String[] patterns) {
        for (String p : patterns) {
            if (host.equals(p) || host.endsWith("." + p)) {
                return true;
            }
        }
        return false;
    }

    private static Intent buildBestPackageIntent(PackageManager pm, String pkg, String pageUrl, String fallbackScheme) {
        int flags = queryFlags();
        // 1. Prefer ACTION_VIEW with exact pageUrl scoped to this package (opens exact product/video/post!)
        try {
            Intent view = new Intent(Intent.ACTION_VIEW, Uri.parse(pageUrl));
            view.setPackage(pkg);
            view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            List<ResolveInfo> ris = pm.queryIntentActivities(view, flags);
            if (ris != null) {
                for (ResolveInfo ri : ris) {
                    if (ri != null && ri.activityInfo != null && ri.activityInfo.exported) {
                        view.setComponent(new ComponentName(pkg, ri.activityInfo.name));
                        return view;
                    }
                }
            }
        } catch (Exception ignored) {
        }

        // 2. Try known app scheme (e.g., shopeeid://home, tokopedia://home)
        if (fallbackScheme != null && !fallbackScheme.isEmpty()) {
            try {
                Intent sch = new Intent(Intent.ACTION_VIEW, Uri.parse(fallbackScheme));
                sch.setPackage(pkg);
                sch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                List<ResolveInfo> ris = pm.queryIntentActivities(sch, flags);
                if (ris != null && !ris.isEmpty()) {
                    return sch;
                }
            } catch (Exception ignored) {
            }
        }

        // 3. Always-reliable fallback: main launcher intent of the installed app
        try {
            Intent mainLaunch = pm.getLaunchIntentForPackage(pkg);
            if (mainLaunch != null) {
                mainLaunch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                return mainLaunch;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public static boolean launchTarget(Context ctx, AppTarget target) {
        if (ctx == null || target == null) return false;
        if (target.launchIntent != null) {
            try {
                Intent intent = new Intent(target.launchIntent);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(intent);
                return true;
            } catch (Exception ignored) {
            }
        }
        // Fallback 1: package-scoped ACTION_VIEW without explicit component
        if (!target.packageName.isEmpty() && !target.targetUri.isEmpty()) {
            try {
                Intent fb = target.fromPendingScheme
                        ? Intent.parseUri(target.targetUri, Intent.URI_INTENT_SCHEME)
                        : new Intent(Intent.ACTION_VIEW, Uri.parse(target.targetUri));
                fb.setPackage(target.packageName);
                fb.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(fb);
                return true;
            } catch (Exception ignored) {
            }
        }
        // Fallback 2: launch app's main launcher activity
        if (!target.packageName.isEmpty()) {
            try {
                Intent mainLaunch = ctx.getPackageManager().getLaunchIntentForPackage(target.packageName);
                if (mainLaunch != null) {
                    mainLaunch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(mainLaunch);
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    public static boolean launchIntent(Context ctx, Intent intent) {
        if (ctx == null || intent == null) return false;
        try {
            Intent copy = new Intent(intent);
            copy.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(copy);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
