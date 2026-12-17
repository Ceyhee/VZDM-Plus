"use strict";

const NATIVE_APP = "vzdm";
const reqHeadersMap = new Map();
const recentSent = new Map();
const tabMetaMap = new Map();
let latestPageMeta = { title: "", poster: "", width: 0, height: 0, duration: 0, currentTime: 0, pageUrl: "" };

let config = {
  snifferEnabled: true,
  blockPopups: true,
  whitelist: []
};

function baseRegistrableDomain(u) {
  try {
    const h = (new URL(u).hostname || "").toLowerCase();
    const parts = h.split(".");
    if (parts.length <= 2) return h;
    return parts.slice(-2).join(".");
  } catch (e) {
    return "";
  }
}

function queryCookiesForSingleUrl(targetUrl, storeId) {
  const baseQuery = storeId ? { url: targetUrl, storeId: storeId } : { url: targetUrl };
  const partQuery = Object.assign({ partitionKey: {} }, baseQuery);
  return browser.cookies.getAll(partQuery).catch(() => browser.cookies.getAll(baseQuery)).catch(() => []);
}

function collectCookieHeader(primaryUrl, pageUrl, wantPrivate) {
  if (!primaryUrl || !primaryUrl.startsWith("http") || !browser.cookies || !browser.cookies.getAll) {
    return Promise.resolve("");
  }
  const sameSitePage = (pageUrl && pageUrl.startsWith("http") && pageUrl !== primaryUrl
      && baseRegistrableDomain(primaryUrl) !== ""
      && baseRegistrableDomain(primaryUrl) === baseRegistrableDomain(pageUrl))
      ? pageUrl : "";

  const storesPromise = (browser.cookies.getAllCookieStores)
      ? browser.cookies.getAllCookieStores().catch(() => [])
      : Promise.resolve([]);

  return storesPromise.then((stores) => {
    const storeIds = [];
    if (Array.isArray(stores) && stores.length > 0) {
      const privIds = [];
      const normIds = [];
      for (const st of stores) {
        if (!st || !st.id) continue;
        if (String(st.id).toLowerCase().includes("private")) privIds.push(st.id);
        else normIds.push(st.id);
      }
      if (wantPrivate === true) {
        storeIds.push(...privIds, ...normIds);
      } else {
        storeIds.push(...normIds, ...privIds);
      }
    }
    if (storeIds.length === 0) {
      storeIds.push(wantPrivate === true ? "firefox-private" : "");
      if (wantPrivate === true) storeIds.push("");
      else storeIds.push("firefox-private");
    }

    const tasks = [];
    for (const sid of storeIds) {
      tasks.push(queryCookiesForSingleUrl(primaryUrl, sid));
      if (sameSitePage) {
        tasks.push(queryCookiesForSingleUrl(sameSitePage, sid));
      }
    }
    return Promise.all(tasks).then((batches) => {
      const seen = new Set();
      const pairs = [];
      for (const list of batches) {
        if (!Array.isArray(list)) continue;
        for (const c of list) {
          if (!c || !c.name || seen.has(c.name)) continue;
          seen.add(c.name);
          pairs.push(c.name + "=" + (c.value || ""));
        }
      }
      return pairs.join("; ");
    });
  }).catch(() => "");
}

let port = null;
function ensurePort() {
  if (port) return port;
  try {
    port = browser.runtime.connectNative(NATIVE_APP);
    port.onMessage.addListener((msg) => {
      if (!msg || typeof msg !== "object") return;
      if (msg.type === "config") {
        config.snifferEnabled = msg.snifferEnabled !== false;
        config.blockPopups = msg.blockPopups !== false;
        config.whitelist = Array.isArray(msg.whitelist) ? msg.whitelist : [];
      } else if (msg.type === "get_cookies" && msg.url && msg.reqId) {
        collectCookieHeader(msg.url, msg.pageUrl || "", msg.isPrivate === true).then((header) => {
          sendToApp({ type: "cookies_result", reqId: msg.reqId, cookie: header || "" });
        }).catch(() => {
          sendToApp({ type: "cookies_result", reqId: msg.reqId, cookie: "" });
        });
      } else if (msg.type === "pause_videos" || msg.type === "scan_images" || msg.type === "scan_media") {
        const outMsg = {
          type: msg.type,
          forced: msg.forced !== false,
          targetUrl: msg.targetUrl || ""
        };
        const dispatchToTabs = (tabs) => {
          for (const t of tabs || []) {
            if (t && typeof t.id === "number") {
              browser.tabs.sendMessage(t.id, outMsg).catch(() => {});
            }
          }
        };
        try {
          if (browser.tabs && browser.tabs.query) {
            browser.tabs.query({ active: true }).then((tabs) => {
              if (Array.isArray(tabs) && tabs.length > 0) {
                dispatchToTabs(tabs);
              } else {
                browser.tabs.query({}).then((allTabs) => dispatchToTabs(allTabs)).catch(() => {});
              }
            }).catch(() => {
              browser.tabs.query({}).then((allTabs) => dispatchToTabs(allTabs)).catch(() => {});
            });
          }
        } catch (e) {}
      }
    });
    port.onDisconnect.addListener(() => {
      port = null;
    });
  } catch (e) {
    port = null;
  }
  return port;
}

function sendToApp(payload) {
  try {
    const p = ensurePort();
    if (p) {
      p.postMessage(payload);
      return;
    }
  } catch (e) {
    port = null;
  }
  try {
    browser.runtime.sendNativeMessage(NATIVE_APP, payload).catch(() => {});
  } catch (e) {}
}

ensurePort();

const SNIFF_FILTER = {
  urls: ["http://*/*", "https://*/*"],
  types: ["media", "image", "xmlhttprequest", "other", "object", "main_frame", "sub_frame"]
};

const CANONICAL_HDRS = {
  "referer": "Referer",
  "cookie": "Cookie",
  "user-agent": "User-Agent",
  "authorization": "Authorization",
  "origin": "Origin"
};

// Always capture outgoing request headers using canonical header names (Referer, Origin, Cookie, User-Agent, Authorization)
// so HTTP/2 lowercase headers from Firefox are NEVER duplicated or overwritten by outer tab URLs in Java!
browser.webRequest.onSendHeaders.addListener(
  (details) => {
    const hdrs = {};
    if (details.requestHeaders) {
      for (const h of details.requestHeaders) {
        const canon = CANONICAL_HDRS[(h.name || "").toLowerCase()];
        if (canon && h.value) {
          hdrs[canon] = h.value;
        }
      }
    }
    if (!hdrs["Referer"] && details.originUrl && details.originUrl.startsWith("http")) {
      hdrs["Referer"] = details.originUrl;
    } else if (!hdrs["Referer"] && details.documentUrl && details.documentUrl.startsWith("http")) {
      hdrs["Referer"] = details.documentUrl;
    }
    reqHeadersMap.set(details.requestId, hdrs);
    if (reqHeadersMap.size > 500) {
      const firstKey = reqHeadersMap.keys().next().value;
      reqHeadersMap.delete(firstKey);
    }
  },
  SNIFF_FILTER,
  ["requestHeaders"]
);

const MEDIA_EXT_RE = /\.(m3u8|m3u|mpd|mp4|mkv|webm|mov|avi|flv|m4v|mp3|m4a|aac|flac|ogg|opus|wav)(\?|$|#)/i;
const IGNORE_SEG_EXT_RE = /\.(ts|m4s|m4f|cmfv|cmfa|cmf|f4f|key|vtt|srt|ass|jpg|jpeg|png|gif|webp|avif|svg|css|js|woff2?|ico|json)(\?|$|#)/i;
const SEGMENT_NAME_RE = /(?:^|[\/_-])(?:seg|segment|chunk|frag|fragment|part|init|media)[_-]?\d*(?:[-_](?:v|a)\d+)*\.(?:m4s|m4f|ts|mp4|cmf)/i;

function isSegmentOrJunk(url, ct, size) {
  if (!url) return true;
  if (ct.includes("text/html") || ct.includes("xhtml") || ct.includes("javascript") || ct.includes("text/css")
      || ct.includes("yt-ump") || ct.includes("protobuf")) {
    return true;
  }
  if (ct.includes("iso.segment") || ct.includes("mp2t")) return true;
  if (IGNORE_SEG_EXT_RE.test(url)) return true;
  if (SEGMENT_NAME_RE.test(url)) return true;
  const low = url.toLowerCase();
  // Never sniff raw YouTube web SABR/MWEB videoplayback or OTF dash manifest chunks here;
  // YouTube streams are resolved cleanly via native YoutubeStreamExtractor in Java!
  if (low.includes("googlevideo.com/videoplayback") || low.includes("manifest.googlevideo.com/api/manifest/dash")) {
    return true;
  }
  if ((low.includes("/seg-") || low.includes("/chunk-") || low.includes("/frag-") || low.includes("init-v"))
      && !low.includes(".m3u8") && !low.includes(".mpd")) {
    if (size > 0 && size < 4 * 1024 * 1024) return true;
    if (low.includes(".m4s") || low.includes(".m4f") || low.includes(".ts")) return true;
  }
  return false;
}

function parseHeader(headers, nameLower) {
  if (!headers) return "";
  for (const h of headers) {
    if ((h.name || "").toLowerCase() === nameLower) {
      return h.value || "";
    }
  }
  return "";
}

function enrichHeadersWithCookies(url, pageUrl, isPrivate, reqHdrs, cb) {
  const out = Object.assign({}, reqHdrs || {});
  if (out["Cookie"]) {
    cb(out);
    return;
  }
  collectCookieHeader(url, pageUrl || "", isPrivate === true).then((header) => {
    if (header) out["Cookie"] = header;
    cb(out);
  }).catch(() => cb(out));
}

browser.webRequest.onHeadersReceived.addListener(
  (details) => {
    if (details.statusCode < 200 || details.statusCode >= 400) {
      reqHeadersMap.delete(details.requestId);
      return;
    }
    const url = details.url || "";
    if (!url.startsWith("http")) {
      reqHeadersMap.delete(details.requestId);
      return;
    }

    const ctRaw = parseHeader(details.responseHeaders, "content-type").toLowerCase();
    const ct = ctRaw.split(";")[0].trim();
    const clStr = parseHeader(details.responseHeaders, "content-length");
    const size = clStr ? parseInt(clStr, 10) : -1;
    const cd = parseHeader(details.responseHeaders, "content-disposition");
    const reqHdrs = reqHeadersMap.get(details.requestId) || {};
    reqHeadersMap.delete(details.requestId);

    if (!config.snifferEnabled) return;

    // Ignore YouTube browser SABR/UMP/MWEB requests; native YoutubeStreamExtractor resolves clean HD streams
    if (url.includes("googlevideo.com/videoplayback") || url.includes("youtube.com/youtubei/")) {
      return;
    }

    const isImage = ct.startsWith("image/") && !ct.includes("svg") && !ct.includes("icon");
    const isAttachment = cd.toLowerCase().includes("attachment");

    // Network-level HD image detection (>= 25 KB real images, ignores tiny UI icons)
    if (isImage && !isAttachment) {
      if (size >= 25600 || (size < 0 && /\.(jpe?g|png|webp|avif)(\?|$|#)/i.test(url))) {
        const nowImg = Date.now();
        const seenImg = recentSent.get("img:" + url) || 0;
        if (nowImg - seenImg >= 6000) {
          recentSent.set("img:" + url, nowImg);
          const metaImg = (details.tabId >= 0 ? tabMetaMap.get(details.tabId) : null) || latestPageMeta || {};
          sendToApp({
            type: "image_net",
            url: url,
            mime: ct,
            size: isNaN(size) ? -1 : size,
            headers: reqHdrs,
            pageUrl: metaImg.pageUrl || "",
            pageTitle: metaImg.title || ""
          });
        }
      }
      return;
    }

    // Strict guard: NEVER list .m4s / .ts / fMP4 segment chunks or HTML pages as standalone videos!
    if (isSegmentOrJunk(url, ct, size)) return;

    const isHls = ct.includes("mpegurl") || ct.includes("vnd.apple") || /\.m3u8?(\?|$|#)/i.test(url);
    const isDash = ct.includes("dash+xml") || ct.includes("mpeg.dash.mpd") || /\.mpd(\?|$|#)/i.test(url);
    const isVideo = ct.startsWith("video/");
    const isAudio = ct.startsWith("audio/") && !isHls;
    const isMediaUrl = MEDIA_EXT_RE.test(url);

    if (!isHls && !isDash && !isVideo && !isAudio && !isAttachment && !isMediaUrl) {
      return;
    }

    // Ignore tiny video/audio snippets (< 120 KB) unless HLS/DASH manifest or explicit attachment
    if (!isHls && !isDash && !isAttachment && size > 0 && size < 120000) {
      return;
    }

    const now = Date.now();
    const lastSeen = recentSent.get(url) || 0;
    if (now - lastSeen < 4500) return;
    recentSent.set(url, now);
    if (recentSent.size > 260) {
      const oldest = recentSent.keys().next().value;
      recentSent.delete(oldest);
    }

    const meta = (details.tabId >= 0 ? tabMetaMap.get(details.tabId) : null) || latestPageMeta || {};
    const docPageUrl = details.documentUrl || details.originUrl || meta.pageUrl || "";
    enrichHeadersWithCookies(url, docPageUrl, !!details.incognito, reqHdrs, (fullHdrs) => {
      sendToApp({
        type: "media",
        url: url,
        audioUrl: "",
        mime: ct,
        size: isNaN(size) ? -1 : size,
        disposition: cd,
        headers: fullHdrs,
        networkCaptured: true,
        isHls: isHls,
        isDash: isDash,
        isYoutube: false,
        pageUrl: meta.pageUrl || "",
        pageTitle: meta.title || "",
        poster: meta.poster || "",
        width: meta.width || 0,
        height: meta.height || 0,
        duration: meta.duration || 0
      });
    });
  },
  SNIFF_FILTER,
  ["responseHeaders"]
);

browser.runtime.onMessage.addListener((msg, sender) => {
  if (!msg) return;
  const senderTabUrl = (sender && sender.tab && sender.tab.url) || "";
  const senderFrameUrl = (sender && sender.url) || "";

  if (msg.type === "get_config") {
    return Promise.resolve(config);
  }
  if (msg.type === "popup_blocked" && msg.url) {
    sendToApp({
      type: "popup_blocked",
      url: msg.url,
      sourceUrl: senderFrameUrl || senderTabUrl
    });
    return;
  }
  if (msg.type === "youtube_video" && msg.videoId) {
    sendToApp({
      type: "youtube_video",
      videoId: msg.videoId,
      pageUrl: senderTabUrl || msg.pageUrl || senderFrameUrl,
      title: msg.title || "",
      currentTime: msg.currentTime || 0,
      width: msg.width || 0,
      height: msg.height || 0,
      playing: !!msg.playing
    });
    return;
  }
  if (msg.type === "page_meta") {
    const m = {
      title: msg.title || "",
      poster: msg.poster || "",
      width: msg.width || 0,
      height: msg.height || 0,
      duration: msg.duration || 0,
      currentTime: msg.currentTime || 0,
      pageUrl: senderTabUrl || msg.pageUrl || senderFrameUrl
    };
    latestPageMeta = m;
    if (sender && sender.tab && sender.tab.id >= 0) {
      tabMetaMap.set(sender.tab.id, m);
      if (tabMetaMap.size > 40) {
        const first = tabMetaMap.keys().next().value;
        tabMetaMap.delete(first);
      }
    }
    return;
  }
  if (msg.type === "deep_image_hold" && (msg.hdUrl || msg.srcUrl)) {
    sendToApp({
      type: "deep_image_hold",
      srcUrl: msg.srcUrl || msg.hdUrl || "",
      hdUrl: msg.hdUrl || msg.srcUrl || "",
      tag: msg.tag || "IMG",
      linkUrl: msg.linkUrl || "",
      width: msg.width || 0,
      height: msg.height || 0,
      alt: msg.alt || "",
      pageUrl: senderTabUrl || msg.pageUrl || senderFrameUrl
    });
    return;
  }
  if (msg.type === "images_batch" && Array.isArray(msg.images)) {
    sendToApp({
      type: "images_batch",
      forced: !!msg.forced,
      pageUrl: senderTabUrl || msg.pageUrl || senderFrameUrl,
      frameUrl: msg.frameUrl || senderFrameUrl || msg.pageUrl || "",
      pageTitle: msg.pageTitle || "",
      images: msg.images
    });
    return;
  }
  if (msg.type === "media_dom_batch" && Array.isArray(msg.items)) {
    const filtered = msg.items.filter((it) => it && it.url && !isSegmentOrJunk(it.url, (it.mime || "").toLowerCase(), -1));
    sendToApp({
      type: "media_dom_batch",
      forced: !!msg.forced,
      pageUrl: senderTabUrl || msg.pageUrl || senderFrameUrl,
      frameUrl: msg.frameUrl || senderFrameUrl || msg.pageUrl || "",
      userAgent: msg.userAgent || "",
      pageTitle: msg.pageTitle || "",
      items: filtered
    });
    return;
  }
  if (msg.type === "video_playing" && msg.url) {
    sendToApp({
      type: "video_playing",
      url: msg.url,
      pageUrl: senderTabUrl || msg.pageUrl || senderFrameUrl,
      frameUrl: msg.frameUrl || senderFrameUrl || msg.pageUrl || "",
      userAgent: msg.userAgent || "",
      title: msg.title || "",
      poster: msg.poster || "",
      width: msg.width || 0,
      height: msg.height || 0,
      duration: msg.duration || 0,
      currentTime: msg.currentTime || 0
    });
    return;
  }
  if (msg.type === "video_time_update") {
    sendToApp({
      type: "video_time_update",
      currentTime: msg.currentTime || 0,
      pageUrl: senderTabUrl || msg.pageUrl || senderFrameUrl
    });
  }
});
