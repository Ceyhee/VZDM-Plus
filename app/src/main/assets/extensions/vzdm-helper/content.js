"use strict";

(function () {
  if (location.protocol !== "http:" && location.protocol !== "https:") return;
  let blockPopups = true;
  let whitelisted = false;

  const AUTH_HOSTS = [
    "accounts.google.com",
    "myaccount.google.com",
    "accounts.youtube.com",
    "oauth2.googleapis.com",
    "consent.google.com",
    "consent.youtube.com",
    "login.microsoftonline.com",
    "login.live.com",
    "appleid.apple.com",
    "auth0.com",
    "id.apple.com"
  ];

  function isAuthHost(hostname) {
    const h = (hostname || "").toLowerCase();
    for (let i = 0; i < AUTH_HOSTS.length; i++) {
      if (h === AUTH_HOSTS[i] || h.endsWith("." + AUTH_HOSTS[i])) return true;
    }
    return false;
  }

  const hostLower = (location.hostname || "").toLowerCase();
  const authExempt = isAuthHost(hostLower);

  try {
    browser.runtime.sendMessage({ type: "get_config" }).then((cfg) => {
      if (!cfg) return;
      blockPopups = cfg.blockPopups !== false;
      if (Array.isArray(cfg.whitelist)) {
        whitelisted = cfg.whitelist.some((w) => w && hostLower.endsWith(w.toLowerCase()));
      }
      const shouldBlock = blockPopups && !whitelisted && !authExempt;
      window.postMessage({ __vzdmCfg: true, block: shouldBlock }, "*");
    }).catch(() => {});
  } catch (e) {}

  // Listen for blocked popup reports from page-world hook
  window.addEventListener("message", (ev) => {
    if (ev.source !== window || !ev.data || !ev.data.__vzdmPopupBlocked) return;
    if (authExempt) return;
    const rawUrl = String(ev.data.url || "").trim();
    if (!rawUrl || rawUrl === "about:blank") return;
    try {
      const resolved = new URL(rawUrl, location.href).href;
      const targetHost = new URL(resolved).hostname;
      if (isAuthHost(targetHost)) return;
      browser.runtime.sendMessage({ type: "popup_blocked", url: resolved }).catch(() => {});
    } catch (e) {}
  });

  // Inject lightweight page-world bridge:
  // 1) window.open popup guard (exempt on OAuth/Google Accounts)
  // 2) Universal fetch/XHR manifest (.m3u8/.mpd/.mp4) interceptor + YouTube streamingData extractor
  {
    const pageWorldBootstrap = function (authExemptPage) {
      if (window.__vzdmGuardInstalled) return;
      window.__vzdmGuardInstalled = true;
      var blockEnabled = !authExemptPage;
      window.addEventListener("message", function (e) {
        if (e.source === window && e.data && e.data.__vzdmCfg) {
          blockEnabled = !authExemptPage && !!e.data.block;
        }
      });
      if (!authExemptPage) {
        var authRe = /(^|\.)(accounts\.google\.com|myaccount\.google\.com|accounts\.youtube\.com|oauth2\.googleapis\.com|login\.microsoftonline\.com|login\.live\.com|appleid\.apple\.com|auth0\.com)$/i;
        var origOpen = window.open;
        window.open = function (url, target, features) {
          if (blockEnabled && url && typeof url === "string") {
            var s = url.trim();
            if (s && s !== "about:blank" && !s.startsWith("javascript:")) {
              try {
                var u = new URL(s, location.href);
                if (!authRe.test(u.hostname)) {
                  if (u.origin !== location.origin || target === "_blank" || (features && features.length > 0)) {
                    window.postMessage({ __vzdmPopupBlocked: true, url: u.href }, "*");
                    return null;
                  }
                }
              } catch (err) {}
            }
          }
          return origOpen.apply(this, arguments);
        };
      }

      // Universal Manifest, Direct Video & JSON XHR/Fetch Media Extractor (for non-YouTube sites)
      var DIRECT_VID_RE = /\.(mp4|mkv|webm|mov|m4v)(\?|$|#)/i;
      var SEG_RE = /\.(m4s|m4f|ts|cmf|key|vtt)(\?|$|#)|(?:^|[\/_-])(?:seg|segment|chunk|frag|init)[_-]?\d*/i;
      var JSON_URL_RE = /https?:(?:\\\/|\/){2}(?:\\\/|[^\s"'<>\\])+?\.(?:m3u8|mpd|mp4|webm|mkv)(?:\?(?:\\\/|[^\s"'<>\\])*)?/gi;
      var API_HINT_RE = /(xhr|video|player|stream|source|embed|media|api|ajax|watch|episode)/i;
      var isYtHost = /(^|\.)(youtube\.com|youtu\.be)$/i.test(location.hostname || "");
      var sentHooks = new Set();

      function inferQualityHint(u) {
        var low = (u || "").toLowerCase();
        var res = "";
        if (low.indexOf("2160") >= 0 || low.indexOf("4k") >= 0) res = "4K";
        else if (low.indexOf("1440") >= 0) res = "1440p";
        else if (low.indexOf("1080") >= 0) res = "1080p";
        else if (low.indexOf("720") >= 0) res = "720p";
        else if (low.indexOf("480") >= 0) res = "480p";
        else if (low.indexOf("360") >= 0) res = "360p";
        else if (low.indexOf("240") >= 0) res = "240p";
        var codec = "";
        if (low.indexOf("h264") >= 0 || low.indexOf("x264") >= 0 || low.indexOf("avc") >= 0) codec = "H264";
        else if (low.indexOf("av1") >= 0 || low.indexOf("av01") >= 0) codec = "AV1";
        if (res && codec) return res + " " + codec;
        return res || codec;
      }

      function emitHookMedia(items) {
        if (!items || !items.length) return;
        try {
          window.postMessage({ __vzdmHookMedia: true, items: items }, "*");
        } catch (err) {}
      }

      function inspectCandidateUrl(rawUrl) {
        if (isYtHost) return;
        if (!rawUrl || typeof rawUrl !== "string") return;
        if (!rawUrl.startsWith("http") && !rawUrl.startsWith("/") && !rawUrl.startsWith("./")) return;
        try {
          var u = new URL(rawUrl, location.href).href;
          if (SEG_RE.test(u) || u.indexOf("googlevideo.com") >= 0) return;
          var isHls = /\.m3u8?(\?|$|#)/i.test(u);
          var isDash = /\.mpd(\?|$|#)/i.test(u);
          var isDirect = DIRECT_VID_RE.test(u);
          if (!isHls && !isDash && !isDirect) return;
          if (sentHooks.has(u)) return;
          sentHooks.add(u);
          emitHookMedia([{
            url: u,
            mime: isHls ? "application/x-mpegURL" : (isDash ? "application/dash+xml" : "video/mp4"),
            isHls: isHls,
            isDash: isDash,
            qualityHint: inferQualityHint(u)
          }]);
        } catch (err) {}
      }

      function inspectJsonPayloadText(txt) {
        if (isYtHost || !txt || typeof txt !== "string") return;
        if (txt.length < 18 || txt.length > 200000) return;
        if (txt.indexOf(".m3u8") < 0 && txt.indexOf(".mpd") < 0 && txt.indexOf(".mp4") < 0 && txt.indexOf(".webm") < 0) return;
        var batch = [];
        JSON_URL_RE.lastIndex = 0;
        var m, count = 0;
        while ((m = JSON_URL_RE.exec(txt)) !== null && count < 18) {
          count++;
          var cleaned = m[0].replace(/\\\//g, "/").replace(/\\u0026/gi, "&").replace(/&amp;/gi, "&");
          if (!cleaned || SEG_RE.test(cleaned) || cleaned.indexOf("googlevideo.com") >= 0) continue;
          if (sentHooks.has(cleaned)) continue;
          sentHooks.add(cleaned);
          var isHls = /\.m3u8?(\?|$|#)/i.test(cleaned);
          var isDash = /\.mpd(\?|$|#)/i.test(cleaned);
          batch.push({
            url: cleaned,
            mime: isHls ? "application/x-mpegURL" : (isDash ? "application/dash+xml" : "video/mp4"),
            isHls: isHls,
            isDash: isDash,
            qualityHint: inferQualityHint(cleaned)
          });
        }
        if (batch.length > 0) emitHookMedia(batch);
      }

      // Hook XHR request URL + JSON player response body (e.g. Eporner /xhr/video/..., KVS, JWPlayer)
      try {
        var origXhrOpen = XMLHttpRequest.prototype.open;
        var origXhrSend = XMLHttpRequest.prototype.send;
        XMLHttpRequest.prototype.open = function (method, url) {
          try {
            if (typeof url === "string") {
              this.__vzdmUrl = url;
              inspectCandidateUrl(url);
            }
          } catch (e) {}
          return origXhrOpen.apply(this, arguments);
        };
        XMLHttpRequest.prototype.send = function () {
          try {
            if (!isYtHost && this.__vzdmUrl && API_HINT_RE.test(this.__vzdmUrl)) {
              var self = this;
              this.addEventListener("load", function () {
                try {
                  if (self.status >= 200 && self.status < 300) {
                    var rt = self.responseType || "";
                    if (rt === "" || rt === "text") {
                      inspectJsonPayloadText(self.responseText);
                    } else if (rt === "json" && self.response) {
                      inspectJsonPayloadText(JSON.stringify(self.response));
                    }
                  }
                } catch (e) {}
              });
            }
          } catch (e) {}
          return origXhrSend.apply(this, arguments);
        };
      } catch (err) {}

      // Hook fetch request URL + JSON player response body
      try {
        var origFetch = window.fetch;
        window.fetch = function (input) {
          var reqUrl = (typeof input === "string") ? input : (input && input.url ? input.url : "");
          try { inspectCandidateUrl(reqUrl); } catch (e) {}
          var p = origFetch.apply(this, arguments);
          if (!isYtHost && reqUrl && API_HINT_RE.test(reqUrl) && p && typeof p.then === "function") {
            p.then(function (resp) {
              try {
                if (!resp || !resp.ok || !resp.clone) return;
                var ct = (resp.headers && resp.headers.get("content-type")) || "";
                if (ct.indexOf("json") >= 0 || ct.indexOf("text/") >= 0 || ct.indexOf("javascript") >= 0) {
                  resp.clone().text().then(function (t) { inspectJsonPayloadText(t); }).catch(function () {});
                }
              } catch (e) {}
            }).catch(function () {});
          }
          return p;
        };
      } catch (err) {}

      if (isYtHost) {
        window.addEventListener("yt-navigate-finish", function () {
          window.postMessage({ __vzdmYtNav: true }, "*");
        });
      }
    };
    const script = document.createElement("script");
    script.textContent = "(" + pageWorldBootstrap.toString() + ")(" + (authExempt ? "true" : "false") + ");";
    try {
      (document.documentElement || document.head || document).appendChild(script);
      script.remove();
    } catch (e) {}
  }

  const isYoutubeHost = /(^|\.)(youtube\.com|youtu\.be|youtube-nocookie\.com)$/i.test(hostLower);
  let lastReportedYtId = "";
  let lastReportedYtAt = 0;

  function extractYtVideoIdFromHref(href) {
    try {
      const u = new URL(href);
      const h = (u.hostname || "").toLowerCase();
      if (h === "youtu.be" || h.endsWith(".youtu.be")) {
        const p = u.pathname.replace(/^\/+/, "").split("/")[0] || "";
        return /^[A-Za-z0-9_-]{11}$/.test(p) ? p : "";
      }
      const v = u.searchParams.get("v") || "";
      if (/^[A-Za-z0-9_-]{11}$/.test(v)) return v;
      const parts = u.pathname.replace(/^\/+/, "").split("/");
      if (parts.length >= 2 && (parts[0] === "shorts" || parts[0] === "embed" || parts[0] === "live" || parts[0] === "v")) {
        return /^[A-Za-z0-9_-]{11}$/.test(parts[1]) ? parts[1] : "";
      }
    } catch (e) {}
    return "";
  }

  function detectAndReportYoutube(playing, force) {
    if (!isYoutubeHost) return false;
    const vidId = extractYtVideoIdFromHref(location.href);
    if (!vidId) return false;
    const now = Date.now();
    if (!force && !playing && vidId === lastReportedYtId && (now - lastReportedYtAt) < 2500) {
      return true;
    }
    lastReportedYtId = vidId;
    lastReportedYtAt = now;
    let curTimeMs = 0;
    let vidW = 0;
    let vidH = 0;
    try {
      const v = document.querySelector("video");
      if (v) {
        if (isFinite(v.currentTime) && v.currentTime > 0) {
          curTimeMs = Math.round(v.currentTime * 1000);
        }
        vidW = v.videoWidth || 0;
        vidH = v.videoHeight || 0;
      }
    } catch (e) {}
    try {
      browser.runtime.sendMessage({
        type: "youtube_video",
        videoId: vidId,
        pageUrl: location.href,
        title: (document.title || "").replace(/\s*-\s*YouTube$/i, "").trim(),
        currentTime: curTimeMs,
        width: vidW,
        height: vidH,
        playing: !!playing
      }).catch(() => {});
    } catch (e) {}
    return true;
  }

  if (isYoutubeHost) {
    // Ensure mobile YouTube (<video.html5-main-video>) is centered cleanly in fullscreen even before/without landscape rotation
    const injectYtFullscreenCss = () => {
      try {
        if (document.getElementById("__vzdm_yt_fs_css")) return;
        const st = document.createElement("style");
        st.id = "__vzdm_yt_fs_css";
        st.textContent = `
          :fullscreen .html5-video-container,
          :-moz-full-screen .html5-video-container {
            display: flex !important;
            align-items: center !important;
            justify-content: center !important;
            width: 100% !important;
            height: 100% !important;
          }
          :fullscreen video.html5-main-video,
          :-moz-full-screen video.html5-main-video {
            position: relative !important;
            top: auto !important;
            left: auto !important;
            max-width: 100% !important;
            max-height: 100% !important;
            margin: auto !important;
          }
        `;
        (document.head || document.documentElement).appendChild(st);
      } catch (e) {}
    };
    if (document.head || document.documentElement) injectYtFullscreenCss();
    document.addEventListener("DOMContentLoaded", injectYtFullscreenCss);

    window.addEventListener("message", (ev) => {
      if (ev.source === window && ev.data && ev.data.__vzdmYtNav) {
        setTimeout(() => detectAndReportYoutube(false, true), 450);
      }
    });
    window.addEventListener("popstate", () => {
      setTimeout(() => detectAndReportYoutube(false, true), 450);
    });
    setTimeout(() => detectAndReportYoutube(false, true), 500);
    setTimeout(() => detectAndReportYoutube(false, false), 1600);
  }

  // Relay media detected by page-world fetch/XHR hooks to background.js -> Android app
  window.addEventListener("message", (ev) => {
    if (ev.source !== window || !ev.data || !ev.data.__vzdmHookMedia || !Array.isArray(ev.data.items)) return;
    try {
      browser.runtime.sendMessage({
        type: "media_dom_batch",
        forced: false,
        pageUrl: location.href,
        frameUrl: location.href,
        userAgent: navigator.userAgent || "",
        pageTitle: (document.title || "").trim(),
        items: ev.data.items
      }).catch(() => {});
    } catch (e) {}
  });

  // === Rich Media Metadata & Streaming Video Player Bridge ===

  function resolveUrl(raw) {
    if (!raw || typeof raw !== "string") return "";
    const s = raw.trim();
    if (!s || s.startsWith("data:") || s.startsWith("blob:")) return "";
    try {
      return new URL(s, location.href).href;
    } catch (e) {
      return "";
    }
  }

  function findBestPoster(videoEl) {
    if (videoEl && videoEl.poster) {
      const p = resolveUrl(videoEl.poster);
      if (p) return p;
    }
    const selectors = [
      'meta[property="og:image:secure_url"]',
      'meta[property="og:image"]',
      'meta[name="twitter:image"]',
      'meta[itemprop="thumbnailUrl"]',
      'link[rel="image_src"]'
    ];
    for (let i = 0; i < selectors.length; i++) {
      try {
        const el = document.querySelector(selectors[i]);
        if (el) {
          const val = el.getAttribute("content") || el.getAttribute("href") || "";
          const resolved = resolveUrl(val);
          if (resolved) return resolved;
        }
      } catch (e) {}
    }
    try {
      const vid = document.querySelector("video[poster]");
      if (vid && vid.poster) {
        const p = resolveUrl(vid.poster);
        if (p) return p;
      }
    } catch (e) {}
    return "";
  }

  function sendPageMeta(videoEl) {
    try {
      const meta = {
        type: "page_meta",
        pageUrl: location.href,
        title: (document.title || "").trim(),
        poster: findBestPoster(videoEl),
        width: videoEl && videoEl.videoWidth ? videoEl.videoWidth : 0,
        height: videoEl && videoEl.videoHeight ? videoEl.videoHeight : 0,
        duration: videoEl && isFinite(videoEl.duration) && videoEl.duration > 0 ? Math.round(videoEl.duration) : 0,
        currentTime: videoEl && isFinite(videoEl.currentTime) && videoEl.currentTime > 0 ? Math.round(videoEl.currentTime * 1000) : 0
      };
      browser.runtime.sendMessage(meta).catch(() => {});
    } catch (e) {}
  }

  let lastVideoKey = "";
  let lastVideoAt = 0;

  function reportVideoPlaying(videoEl) {
    if (!videoEl || videoEl.tagName !== "VIDEO") return;
    if (isYoutubeHost && detectAndReportYoutube(true, true)) {
      return;
    }
    let src = videoEl.currentSrc || videoEl.src || "";
    if (!src) {
      try {
        const sEl = videoEl.querySelector("source[src]");
        if (sEl) src = sEl.src || "";
      } catch (e) {}
    }
    if (!src) return;
    const now = Date.now();
    const key = src + "|" + (videoEl.videoWidth || 0) + "x" + (videoEl.videoHeight || 0);
    if (key === lastVideoKey && now - lastVideoAt < 2500) return;
    lastVideoKey = key;
    lastVideoAt = now;

    sendPageMeta(videoEl);
    try {
      browser.runtime.sendMessage({
        type: "video_playing",
        url: src,
        pageUrl: location.href,
        frameUrl: location.href,
        userAgent: navigator.userAgent || "",
        title: (document.title || "").trim(),
        poster: findBestPoster(videoEl),
        width: videoEl.videoWidth || 0,
        height: videoEl.videoHeight || 0,
        duration: isFinite(videoEl.duration) && videoEl.duration > 0 ? Math.round(videoEl.duration) : 0,
        currentTime: isFinite(videoEl.currentTime) && videoEl.currentTime > 0 ? Math.round(videoEl.currentTime * 1000) : 0
      }).catch(() => {});
    } catch (e) {}
  }

  document.addEventListener("DOMContentLoaded", () => {
    setTimeout(() => sendPageMeta(null), 400);
  });
  window.addEventListener("load", () => {
    setTimeout(() => sendPageMeta(null), 600);
  });

  document.addEventListener("loadedmetadata", (ev) => {
    if (ev.target && ev.target.tagName === "VIDEO") {
      sendPageMeta(ev.target);
    }
  }, true);

  document.addEventListener("playing", (ev) => {
    if (ev.target && ev.target.tagName === "VIDEO") {
      reportVideoPlaying(ev.target);
    }
  }, true);

  // Allow native VZDM Player to pause web <video> & native Media/HD Image Sniffer to trigger instant DOM scan
  try {
    browser.runtime.onMessage.addListener((msg) => {
      if (!msg) return;
      if (msg.type === "pause_videos") {
        try {
          let bestTimeMs = 0;
          const vids = document.querySelectorAll("video");
          for (let i = 0; i < vids.length; i++) {
            if (isFinite(vids[i].currentTime) && vids[i].currentTime * 1000 > bestTimeMs) {
              bestTimeMs = Math.round(vids[i].currentTime * 1000);
            }
            if (!vids[i].paused) vids[i].pause();
          }
          if (bestTimeMs > 0) {
            browser.runtime.sendMessage({ type: "video_time_update", currentTime: bestTimeMs, pageUrl: location.href }).catch(() => {});
          }
        } catch (e) {}
      } else if (msg.type === "scan_images" || msg.type === "scan_media") {
        if (msg.targetUrl && window === window.top) {
          try {
            const targetHost = new URL(msg.targetUrl).hostname.toLowerCase();
            if (targetHost && targetHost !== hostLower) return;
          } catch (e) {}
        }
        const forced = msg.forced !== false;
        scanAndReportImages(forced);
        if (msg.type === "scan_media") {
          scanAndReportDomMedia(forced);
        }
      }
    });
  } catch (e) {}

  function scanAndReportDomMedia(force) {
    try {
      if (isYoutubeHost) {
        detectAndReportYoutube(false, true);
        return;
      }
      const items = [];
      const seen = new Set();
      const segRe = /\.(m4s|m4f|ts|cmf|key|vtt)(\?|$|#)|(?:^|[\/_-])(?:seg|segment|chunk|frag|init)[_-]?\d*/i;
      const pushUrl = (rawUrl, mime, poster, w, h, dur, qHint) => {
        const u = resolveUrl(rawUrl);
        if (!u || seen.has(u) || segRe.test(u) || u.includes("googlevideo.com/videoplayback")) return;
        seen.add(u);
        const isHls = /\.m3u8?(\?|$|#)/i.test(u) || (mime && mime.toLowerCase().includes("mpegurl"));
        const isDash = /\.mpd(\?|$|#)/i.test(u) || (mime && mime.toLowerCase().includes("dash+xml"));
        items.push({
          url: u,
          mime: mime || (isHls ? "application/x-mpegURL" : (isDash ? "application/dash+xml" : "video/mp4")),
          isHls: isHls,
          isDash: isDash,
          qualityHint: qHint || "",
          poster: poster || "",
          width: w || 0,
          height: h || 0,
          duration: dur || 0
        });
      };

      let bestPoster = findBestPoster(null);
      let bestW = 0, bestH = 0, bestDur = 0;
      const vids = document.querySelectorAll("video");
      for (let i = 0; i < vids.length && items.length < 25; i++) {
        const v = vids[i];
        const p = findBestPoster(v);
        if (p && !bestPoster) bestPoster = p;
        const w = v.videoWidth || 0;
        const h = v.videoHeight || 0;
        const dur = isFinite(v.duration) && v.duration > 0 ? Math.round(v.duration) : 0;
        if (h > bestH) { bestW = w; bestH = h; }
        if (dur > bestDur) bestDur = dur;
        pushUrl(v.currentSrc || v.src || "", "video/mp4", p, w, h, dur);
        const sources = v.querySelectorAll("source[src]");
        for (let s = 0; s < sources.length; s++) {
          pushUrl(sources[s].getAttribute("src") || sources[s].src || "",
            sources[s].getAttribute("type") || "video/mp4", p, w, h, dur);
        }
      }

      const auds = document.querySelectorAll("audio");
      for (let i = 0; i < auds.length && items.length < 30; i++) {
        const a = auds[i];
        const dur = isFinite(a.duration) && a.duration > 0 ? Math.round(a.duration) : 0;
        pushUrl(a.currentSrc || a.src || "", "audio/mpeg", "", 0, 0, dur);
        const sources = a.querySelectorAll("source[src]");
        for (let s = 0; s < sources.length; s++) {
          pushUrl(sources[s].getAttribute("src") || sources[s].src || "",
            sources[s].getAttribute("type") || "audio/mpeg", "", 0, 0, dur);
        }
      }

      // Scan PerformanceResourceTiming for .m3u8 / .mpd / direct .mp4 loaded prior to scan
      try {
        if (performance && performance.getEntriesByType) {
          const entries = performance.getEntriesByType("resource") || [];
          for (let i = entries.length - 1; i >= 0 && items.length < 35; i--) {
            const name = entries[i] && entries[i].name;
            if (!name || !name.startsWith("http") || segRe.test(name)) continue;
            if (/\.(m3u8|m3u|mpd|mp4|webm|mkv)(\?|$|#)/i.test(name)) {
              pushUrl(name, "", bestPoster, bestW, bestH, bestDur);
            }
          }
        }
      } catch (e) {}

      // Scan inline <script> blocks for direct .m3u8 / .mpd / .mp4 stream URLs (allowing JSON-escaped \/)
      try {
        const scripts = document.querySelectorAll("script:not([src])");
        const urlRe = /https?:(?:\\\/|\/){2}(?:\\\/|[^\s"'<>`])+?\.(?:m3u8|mpd|mp4|webm)(?:\?(?:\\\/|[^\s"'<>`])*)?/gi;
        for (let i = 0; i < scripts.length && i < 35 && items.length < 40; i++) {
          const txt = scripts[i].textContent || "";
          if (txt.length < 20 || txt.length > 220000) continue;
          if (!txt.includes(".m3u8") && !txt.includes(".mpd") && !txt.includes(".mp4") && !txt.includes(".webm")) continue;
          let m;
          urlRe.lastIndex = 0;
          let hits = 0;
          while ((m = urlRe.exec(txt)) !== null && hits < 12) {
            hits++;
            const cleaned = m[0].replace(/\\\//g, "/").replace(/\\u0026/gi, "&").replace(/&amp;/gi, "&");
            if (!segRe.test(cleaned)) {
              pushUrl(cleaned, "", bestPoster, bestW, bestH, bestDur);
            }
          }
        }
      } catch (e) {}

      // Scan explicit direct video download <a href="...mp4"> links on the page (e.g. Eporner H264/AV1 quality list)
      try {
        const dlLinks = document.querySelectorAll('a[href*=".mp4"], a[href*=".mkv"], a[href*=".webm"], a[href*="/dload/"]');
        for (let i = 0; i < dlLinks.length && i < 24 && items.length < 40; i++) {
          const aEl = dlLinks[i];
          const href = aEl.getAttribute("href") || aEl.href || "";
          if (!/\.(mp4|mkv|webm)(\?|$|#)/i.test(href)) continue;
          const labelTxt = ((aEl.textContent || "") + " " + href).toLowerCase();
          let qh = "";
          if (labelTxt.includes("2160") || labelTxt.includes("4k")) qh = "4K";
          else if (labelTxt.includes("1440")) qh = "1440p";
          else if (labelTxt.includes("1080")) qh = "1080p";
          else if (labelTxt.includes("720")) qh = "720p";
          else if (labelTxt.includes("480")) qh = "480p";
          else if (labelTxt.includes("360")) qh = "360p";
          else if (labelTxt.includes("240")) qh = "240p";
          if (labelTxt.includes("h264") || labelTxt.includes("x264")) qh = qh ? (qh + " H264") : "H264";
          else if (labelTxt.includes("av1")) qh = qh ? (qh + " AV1") : "AV1";
          pushUrl(href, "video/mp4", bestPoster, 0, 0, bestDur, qh);
        }
      } catch (e) {}

      if (items.length > 0 || force) {
        browser.runtime.sendMessage({
          type: "media_dom_batch",
          forced: !!force,
          pageUrl: location.href,
          frameUrl: location.href,
          userAgent: navigator.userAgent || "",
          pageTitle: (document.title || "").trim(),
          items: items
        }).catch(() => {});
      }
    } catch (e) {}
  }

  // Track video playback timestamp for seamless handoff to VZDM Player on fullscreen
  document.addEventListener("timeupdate", (ev) => {
    const v = ev.target;
    if (!v || v.tagName !== "VIDEO") return;
    if (!window.__vzdmLastTimeSent || Date.now() - window.__vzdmLastTimeSent > 2000) {
      window.__vzdmLastTimeSent = Date.now();
      if (isFinite(v.currentTime) && v.currentTime > 1) {
        try {
          browser.runtime.sendMessage({
            type: "video_time_update",
            currentTime: Math.round(v.currentTime * 1000),
            pageUrl: location.href
          }).catch(() => {});
        } catch (e) {}
      }
    }
  }, true);

  // === Deep HD / Original Image Sniffer ===

  const DIRECT_IMG_RE = /\.(jpe?g|png|webp|avif|gif|bmp|jfif|heic)(\?|$|#)/i;
  const IGNORE_IMG_RE = /(\.svg(\?|$|#)|favicon|sprite|spacer|blank\.gif|1x1|pixel\.|gravatar\.com\/avatar|doubleclick\.net|googlesyndication)/i;

  function looksDirectImage(u) {
    if (!u || typeof u !== "string") return false;
    if (!u.startsWith("http://") && !u.startsWith("https://")) return false;
    if (IGNORE_IMG_RE.test(u)) return false;
    if (DIRECT_IMG_RE.test(u)) return true;
    const low = u.toLowerCase();
    return low.includes("pbs.twimg.com/media/")
      || low.includes("format=jpg")
      || low.includes("format=png")
      || low.includes("format=webp")
      || low.includes("lh3.googleusercontent.com/")
      || low.includes("images.unsplash.com/photo-")
      || low.includes("i.pinimg.com/")
      || low.includes("i.pximg.net/")
      || low.includes("i.redd.it/")
      || low.includes("preview.redd.it/");
  }

  function pickBestSrcset(srcsetStr) {
    if (!srcsetStr || typeof srcsetStr !== "string") return { url: "", w: 0 };
    const parts = srcsetStr.split(",");
    let bestUrl = "";
    let bestScore = -1;
    let bestW = 0;
    for (let i = 0; i < parts.length; i++) {
      const item = parts[i].trim();
      if (!item) continue;
      const tokens = item.split(/\s+/);
      const rawUrl = tokens[0];
      const u = resolveUrl(rawUrl);
      if (!u || IGNORE_IMG_RE.test(u)) continue;
      let score = 100;
      let wVal = 0;
      if (tokens.length > 1) {
        const desc = tokens[1].toLowerCase();
        if (desc.endsWith("w")) {
          wVal = parseInt(desc, 10) || 0;
          score = wVal;
        } else if (desc.endsWith("x")) {
          const mul = parseFloat(desc) || 1;
          score = Math.round(mul * 1000);
        }
      }
      if (score >= bestScore) {
        bestScore = score;
        bestUrl = u;
        bestW = wVal;
      }
    }
    return { url: bestUrl, w: bestW };
  }

  function getParentImageLink(el) {
    try {
      let cur = el.parentElement;
      for (let d = 0; d < 3 && cur; d++) {
        if (cur.tagName === "A" && cur.href) {
          const u = resolveUrl(cur.getAttribute("href") || cur.href);
          if (looksDirectImage(u)) return u;
        }
        cur = cur.parentElement;
      }
    } catch (e) {}
    return "";
  }

  function scanAndReportImages(force) {
    if (window !== window.top && !force) return;
    try {
      const found = new Map();
      const addItem = (url, previewUrl, w, h, alt, tag) => {
        if (!url || !url.startsWith("http") || IGNORE_IMG_RE.test(url)) return;
        const prev = found.get(url);
        const area = (w || 0) * (h || 0);
        if (prev) {
          if (area > (prev.w * prev.h)) {
            prev.w = w || prev.w;
            prev.h = h || prev.h;
          }
          if (!prev.preview && previewUrl) prev.preview = previewUrl;
          if (!prev.alt && alt) prev.alt = alt;
          if (tag === "ORI") prev.tag = "ORI";
          return;
        }
        found.set(url, {
          url: url,
          preview: previewUrl || url,
          w: w || 0,
          h: h || 0,
          alt: (alt || "").trim().slice(0, 120),
          tag: tag || "IMG"
        });
      };

      // 1. Scan all <img> and enclosing <picture>/<a href="...img">
      const imgs = document.querySelectorAll("img");
      const hdAttrs = [
        "data-original", "data-orig-file", "data-large-file", "data-full",
        "data-full-src", "data-full-url", "data-hd", "data-hi-res",
        "data-zoom-image", "data-raw-src", "data-src", "data-lazy-src",
        "data-url", "data-image", "data-img", "data-echo"
      ];
      const minDim = force ? 88 : 120;
      for (let i = 0; i < imgs.length && found.size < 120; i++) {
        const img = imgs[i];
        const nw = img.naturalWidth || 0;
        const nh = img.naturalHeight || 0;
        const rect = img.getBoundingClientRect ? img.getBoundingClientRect() : null;
        const rw = Math.round(img.clientWidth || (rect ? rect.width : 0) || 0);
        const rh = Math.round(img.clientHeight || (rect ? rect.height : 0) || 0);
        const w = nw || rw;
        const h = nh || rh;

        const dispSrc = resolveUrl(img.currentSrc || img.getAttribute("src") || "");
        let bestUrl = dispSrc;
        let bestTag = "IMG";
        let bestW = w;

        // Check <picture><source srcset / data-srcset>
        if (img.parentElement && img.parentElement.tagName === "PICTURE") {
          const sources = img.parentElement.querySelectorAll("source[srcset], source[data-srcset]");
          for (let s = 0; s < sources.length; s++) {
            const ssRaw = sources[s].getAttribute("srcset") || sources[s].getAttribute("data-srcset");
            const pick = pickBestSrcset(ssRaw);
            if (pick.url && (pick.w >= bestW || !bestUrl)) {
              bestUrl = pick.url;
              bestW = pick.w || bestW;
              bestTag = "SRCSET";
            }
          }
        }
        // Check img srcset / data-srcset / data-lazy-srcset
        const imgSsRaw = img.getAttribute("srcset") || img.getAttribute("data-srcset") || img.getAttribute("data-lazy-srcset");
        const imgSs = pickBestSrcset(imgSsRaw);
        if (imgSs.url && (imgSs.w >= bestW || !bestUrl)) {
          bestUrl = imgSs.url;
          bestW = imgSs.w || bestW;
          bestTag = "SRCSET";
        }
        // Check HD / lazy data-* attributes
        for (let a = 0; a < hdAttrs.length; a++) {
          const val = img.getAttribute(hdAttrs[a]);
          if (val) {
            const u = resolveUrl(val);
            if (u && !IGNORE_IMG_RE.test(u)) {
              bestUrl = u;
              bestTag = "HD";
              break;
            }
          }
        }
        // Check enclosing <a href="direct-image.jpg"> (gold-standard ORI!)
        const parentImgLink = getParentImageLink(img);
        if (parentImgLink) {
          bestUrl = parentImgLink;
          bestTag = "ORI";
        }

        const isExplicitHd = (bestTag === "ORI" || bestTag === "HD" || bestTag === "SRCSET");
        if (!isExplicitHd && w > 0 && h > 0 && w < minDim && h < minDim) continue;
        if (!bestUrl) continue;
        addItem(bestUrl, dispSrc || bestUrl, Math.max(w, bestW), h, img.alt || img.title || "", bestTag);
      }

      // 2. Scan large CSS background images & lazy data-bg containers
      const bgNodes = document.querySelectorAll("div, section, article, figure, a, span, li");
      for (let i = 0; i < bgNodes.length && i < 360 && found.size < 120; i++) {
        const el = bgNodes[i];
        const rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
        if (!rect || rect.width < 120 || rect.height < 110) continue;
        const lazyBg = el.getAttribute("data-bg") || el.getAttribute("data-background-image") || el.getAttribute("data-background");
        if (lazyBg) {
          const lu = resolveUrl(lazyBg);
          if (lu && !IGNORE_IMG_RE.test(lu)) {
            addItem(lu, lu, Math.round(rect.width), Math.round(rect.height), "", "BG");
            continue;
          }
        }
        const bg = getComputedStyle(el).backgroundImage;
        if (!bg || bg === "none" || !bg.includes("url(")) continue;
        const m = bg.match(/url\(["']?([^"')]+)["']?\)/i);
        if (m && m[1]) {
          const u = resolveUrl(m[1]);
          if (looksDirectImage(u)) {
            addItem(u, u, Math.round(rect.width), Math.round(rect.height), "", "BG");
          }
        }
      }

      // 3. OpenGraph / Twitter / JSON-LD meta hero images
      const metaSels = [
        'meta[property="og:image:secure_url"]',
        'meta[property="og:image"]',
        'meta[name="twitter:image"]',
        'link[rel="image_src"]'
      ];
      for (let i = 0; i < metaSels.length; i++) {
        const mEl = document.querySelector(metaSels[i]);
        if (mEl) {
          const u = resolveUrl(mEl.getAttribute("content") || mEl.getAttribute("href") || "");
          if (u) addItem(u, u, 0, 0, document.title || "", "META");
        }
      }

      const list = Array.from(found.values());
      if (list.length > 0 || force) {
        browser.runtime.sendMessage({
          type: "images_batch",
          forced: !!force,
          pageUrl: location.href,
          pageTitle: (document.title || "").trim(),
          images: list.slice(0, 80)
        }).catch(() => {});
      }
    } catch (e) {}
  }

  document.addEventListener("DOMContentLoaded", () => {
    setTimeout(() => scanAndReportImages(false), 950);
  });
  window.addEventListener("load", () => {
    setTimeout(() => scanAndReportImages(false), 1200);
  });

  // === Universal Deep Long-Press Image Detector (Penetrates Overlays, pointer-events:none, CSS bg, blocked contextmenu) ===

  const HD_ATTRS_HOLD = [
    "data-original", "data-orig-file", "data-large-file", "data-full",
    "data-full-src", "data-full-url", "data-hd", "data-hi-res",
    "data-zoom-image", "data-raw-src", "data-src", "data-lazy-src"
  ];

  function extractBestFromImgEl(img) {
    const dispSrc = resolveUrl(img.currentSrc || img.getAttribute("src") || "");
    const rawAttrSrc = (img.currentSrc || img.getAttribute("src") || "").trim();
    const isDataImg = rawAttrSrc.startsWith("data:image/");
    let bestUrl = isDataImg ? rawAttrSrc : dispSrc;
    let bestTag = "IMG";
    let w = img.naturalWidth || Math.round(img.clientWidth || 0);
    let h = img.naturalHeight || Math.round(img.clientHeight || 0);
    let bestW = w;

    if (!isDataImg) {
      if (img.parentElement && img.parentElement.tagName === "PICTURE") {
        const sources = img.parentElement.querySelectorAll("source[srcset]");
        for (let s = 0; s < sources.length; s++) {
          const pick = pickBestSrcset(sources[s].getAttribute("srcset"));
          if (pick.url && pick.w >= bestW) {
            bestUrl = pick.url;
            bestW = pick.w || bestW;
            bestTag = "SRCSET";
          }
        }
      }
      const imgSs = pickBestSrcset(img.getAttribute("srcset"));
      if (imgSs.url && (imgSs.w >= bestW || !bestUrl)) {
        bestUrl = imgSs.url;
        bestW = imgSs.w || bestW;
        bestTag = "SRCSET";
      }
      for (let a = 0; a < HD_ATTRS_HOLD.length; a++) {
        const val = img.getAttribute(HD_ATTRS_HOLD[a]);
        if (val) {
          const u = resolveUrl(val);
          if (u && !IGNORE_IMG_RE.test(u)) {
            bestUrl = u;
            bestTag = "HD";
            break;
          }
        }
      }
      const parentImgLink = getParentImageLink(img);
      if (parentImgLink) {
        bestUrl = parentImgLink;
        bestTag = "ORI";
      }
    }
    if (!bestUrl) return null;
    return {
      srcUrl: isDataImg ? rawAttrSrc : (dispSrc || bestUrl),
      hdUrl: bestUrl,
      tag: bestTag,
      width: Math.max(w, bestW),
      height: h,
      alt: (img.alt || img.title || "").trim().slice(0, 120)
    };
  }

  function findDeepImageAtPoint(x, y) {
    try {
      const stack = document.elementsFromPoint ? document.elementsFromPoint(x, y) : [];
      let linkUrl = "";
      for (let i = 0; i < stack.length; i++) {
        const el = stack[i];
        if (!linkUrl && el && el.tagName === "A" && el.href) {
          linkUrl = resolveUrl(el.getAttribute("href") || el.href);
        }
      }

      // Pass 1: Direct <img> in elementsFromPoint stack
      for (let i = 0; i < stack.length; i++) {
        const el = stack[i];
        if (el && el.tagName === "IMG") {
          const rect = el.getBoundingClientRect();
          if (rect.width >= 48 && rect.height >= 48) {
            const info = extractBestFromImgEl(el);
            if (info) {
              info.linkUrl = linkUrl;
              return info;
            }
          }
        }
      }

      // Pass 2: Penetrate pointer-events:none / sibling overlay wrappers containing an <img> at (x, y)
      for (let i = 0; i < stack.length && i < 8; i++) {
        const container = stack[i];
        if (!container || !container.querySelectorAll) continue;
        const tag = container.tagName;
        if (tag === "BODY" || tag === "HTML") continue;
        const innerImgs = container.querySelectorAll("img");
        for (let k = 0; k < innerImgs.length && k < 24; k++) {
          const img = innerImgs[k];
          const r = img.getBoundingClientRect();
          if (r.width >= 56 && r.height >= 56
              && x >= r.left - 4 && x <= r.right + 4
              && y >= r.top - 4 && y <= r.bottom + 4) {
            const info = extractBestFromImgEl(img);
            if (info) {
              info.linkUrl = linkUrl;
              return info;
            }
          }
        }
      }

      // Pass 3: CSS background-image on touched elements
      for (let i = 0; i < stack.length && i < 10; i++) {
        const el = stack[i];
        if (!el || !el.getBoundingClientRect) continue;
        const r = el.getBoundingClientRect();
        if (r.width < 64 || r.height < 64) continue;
        const bg = getComputedStyle(el).backgroundImage;
        if (!bg || bg === "none" || !bg.includes("url(")) continue;
        const m = bg.match(/url\(["']?([^"')]+)["']?\)/i);
        if (m && m[1]) {
          const u = resolveUrl(m[1]);
          if (u && !IGNORE_IMG_RE.test(u)) {
            return {
              srcUrl: u,
              hdUrl: u,
              tag: "BG",
              width: Math.round(r.width),
              height: Math.round(r.height),
              alt: (document.title || "").trim().slice(0, 120),
              linkUrl: linkUrl
            };
          }
        }
      }

      // Pass 4: <canvas> artwork (same-origin)
      for (let i = 0; i < stack.length && i < 6; i++) {
        const el = stack[i];
        if (el && el.tagName === "CANVAS") {
          const r = el.getBoundingClientRect();
          if (r.width >= 100 && r.height >= 100) {
            try {
              const dataUrl = el.toDataURL("image/png");
              if (dataUrl && dataUrl.startsWith("data:image/")) {
                return {
                  srcUrl: dataUrl,
                  hdUrl: dataUrl,
                  tag: "IMG",
                  width: el.width || Math.round(r.width),
                  height: el.height || Math.round(r.height),
                  alt: (document.title || "").trim().slice(0, 120),
                  linkUrl: linkUrl
                };
              }
            } catch (e) {}
          }
        }
      }
    } catch (e) {}
    return null;
  }

  let lastDeepHoldAt = 0;
  let holdTimer = null;
  let holdStartX = 0;
  let holdStartY = 0;

  function fireDeepImageHold(x, y) {
    const now = Date.now();
    if (now - lastDeepHoldAt < 850) return false;
    const hit = findDeepImageAtPoint(x, y);
    if (!hit) return false;
    lastDeepHoldAt = now;
    try {
      browser.runtime.sendMessage({
        type: "deep_image_hold",
        srcUrl: hit.srcUrl,
        hdUrl: hit.hdUrl,
        tag: hit.tag,
        linkUrl: hit.linkUrl || "",
        width: hit.width || 0,
        height: hit.height || 0,
        alt: hit.alt || "",
        pageUrl: location.href
      }).catch(() => {});
    } catch (e) {}
    return true;
  }

  function clearHoldTimer() {
    if (holdTimer) {
      clearTimeout(holdTimer);
      holdTimer = null;
    }
  }

  window.addEventListener("touchstart", (ev) => {
    clearHoldTimer();
    if (!ev.touches || ev.touches.length !== 1) return;
    const t = ev.touches[0];
    holdStartX = t.clientX;
    holdStartY = t.clientY;
    holdTimer = setTimeout(() => {
      holdTimer = null;
      fireDeepImageHold(holdStartX, holdStartY);
    }, 520);
  }, { capture: true, passive: true });

  window.addEventListener("touchmove", (ev) => {
    if (!holdTimer) return;
    if (!ev.touches || ev.touches.length !== 1) {
      clearHoldTimer();
      return;
    }
    const t = ev.touches[0];
    if (Math.hypot(t.clientX - holdStartX, t.clientY - holdStartY) > 12) {
      clearHoldTimer();
    }
  }, { capture: true, passive: true });

  window.addEventListener("touchend", clearHoldTimer, { capture: true, passive: true });
  window.addEventListener("touchcancel", clearHoldTimer, { capture: true, passive: true });

  // Also hook capture-phase contextmenu so sites calling preventDefault() cannot block image saving
  window.addEventListener("contextmenu", (ev) => {
    clearHoldTimer();
    if (typeof ev.clientX === "number" && typeof ev.clientY === "number") {
      fireDeepImageHold(ev.clientX, ev.clientY);
    }
  }, true);
})();
