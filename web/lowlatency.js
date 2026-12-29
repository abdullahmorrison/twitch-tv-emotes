/*
 * twitch-tv-emotes: lower stream delay.
 * Built into the same document-start script as the emotes (build.sh joins web/*.js files).
 *
 * Twitch's phone and PC players ask for "low latency" streams and keep playback close to the live
 * edge. This does the same inside the TV app's web page:
 *   1. asks Twitch for the low-latency stream (fast_bread=true on the stream playlist request);
 *   2. turns on the web player's own low-latency setting;
 *   3. lets the player use Twitch's "prefetch" segments. The TV app plays with hls.js, which ignores
 *      Twitch's #EXT-X-TWITCH-PREFETCH lines, so it always waits for segments the phone and PC players
 *      already fetch. Those lines are rewritten into normal segments in each media playlist;
 *      Because that makes the player think the network is slow, the stream's list of qualities is also
 *      trimmed to 720p and up, so the picture stays sharp;
 *   4. if a <video> falls behind the newest video it has downloaded, plays slightly faster (up to 8%)
 *      until it catches up, or jumps ahead if it is far behind. After a stall it keeps a bigger cushion.
 * Live streams only: videos with a known end (VODs, clips) are never sped up.
 *
 * window.__tveLatency holds what it saw, for scripts/devtools-probe.sh --latency.
 */
(function () {
  if (location.protocol !== 'https:' || !/(^|\.)twitch\.tv$/.test(location.hostname)) return;
  if (window.__tveLatency) return;
  const L = (window.__tveLatency = {
    usherSeen: 0, usherPatched: 0, usherParams: null, via: {},
    videos: 0, live: 0, lag: null, rate: 1, target: 4, seeks: 0, stalls: 0,
    playlists: 0, prefetchAdded: 0, edgeTime: null, estDelay: null,
  });
  const log = (...a) => { try { console.warn('[TVEmotes latency]', ...a); } catch (_) {} };
  const USHER = /usher\.ttvnw\.net\/api\/(?:v2\/)?channel\/hls\//;

  // ---- 1. ask for the low-latency stream ---------------------------------
  function patchUrl(u, via) {
    if (typeof u !== 'string' || !USHER.test(u)) return u;
    L.usherSeen++; L.via[via] = (L.via[via] || 0) + 1;
    try {
      const url = new URL(u);
      const keep = ['fast_bread', 'warp', 'player_backend', 'platform', 'allow_source', 'supported_codecs'];
      L.usherParams = {}; // only harmless params are kept for the report (no token or signature)
      keep.forEach((k) => { if (url.searchParams.has(k)) L.usherParams[k] = url.searchParams.get(k); });
      if (url.searchParams.get('fast_bread') !== 'true') {
        url.searchParams.set('fast_bread', 'true');
        L.usherPatched++;
        log('low-latency stream requested via', via);
        return url.toString();
      }
    } catch (_) {}
    return u;
  }
  function deepPatch(v, depth, via) {
    if (typeof v === 'string') return patchUrl(v, via);
    if (!v || typeof v !== 'object' || depth > 4) return v;
    if (Array.isArray(v)) { for (let i = 0; i < v.length; i++) v[i] = deepPatch(v[i], depth + 1, via); return v; }
    if (Object.prototype.toString.call(v) !== '[object Object]') return v; // plain objects only
    for (const k of Object.keys(v)) v[k] = deepPatch(v[k], depth + 1, via);
    return v;
  }

  const origFetch = window.fetch;
  if (origFetch) window.fetch = function (input, init) {
    let url = null;
    try {
      if (typeof input === 'string') input = patchUrl(input, 'fetch');
      else if (input && input.url && USHER.test(input.url)) {
        const nu = patchUrl(input.url, 'fetch');
        if (nu !== input.url) input = new Request(nu, input);
      }
      url = typeof input === 'string' ? input : input && input.url;
    } catch (_) {}
    const p = origFetch.call(this, input, init);
    try {
      const rw = url && MEDIA_PLAYLIST.test(url) ? rewritePlaylist : url && USHER.test(url) ? keepGoodQuality : null;
      if (rw) {
        return p.then((res) => {
          try {
            return res.clone().text().then((t) => {
              const out = rw(t);
              return out === t ? res : new Response(out, { status: res.status, statusText: res.statusText, headers: res.headers });
            }).catch(() => res);
          } catch (_) { return res; }
        });
      }
    } catch (_) {}
    return p;
  };
  const origOpen = XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open = function (m, u) {
    const args = Array.prototype.slice.call(arguments);
    try {
      args[1] = patchUrl(String(u), 'xhr');
      if (MEDIA_PLAYLIST.test(String(u))) rewriteResponses(this, rewritePlaylist);
      else if (USHER.test(String(u))) rewriteResponses(this, keepGoodQuality);
    } catch (_) {}
    return origOpen.apply(this, args);
  };

  // ---- 3. use Twitch's prefetch segments --------------------------------------
  // Media playlists come from *.playlist.ttvnw.net (older: video-weaver.*.hls.ttvnw.net). A playlist ends with up to two lines like
  //   #EXT-X-TWITCH-PREFETCH:https://.../segment.ts
  // for segments still being made; Twitch streams them as they are encoded.
  const MEDIA_PLAYLIST = /\.ttvnw\.net\/v1\/playlist\/[^?#]*\.m3u8/;
  function rewritePlaylist(text) {
    if (typeof text !== 'string' || text.indexOf('#EXTM3U') !== 0) return text;
    L.prefetchSeen = (L.prefetchSeen || 0) + (text.indexOf('#EXT-X-TWITCH-PREFETCH') !== -1 ? 1 : 0);
    L.playlists++;
    const lines = text.split('\n');
    let lastDur = '2.000', pdt = null, pdtDur = 0, added = 0;
    const out = [];
    for (const raw of lines) {
      const line = raw.replace(/\r$/, '');
      if (line.startsWith('#EXTINF:')) { lastDur = line.slice(8).split(',')[0] || lastDur; if (pdt !== null) pdtDur += parseFloat(lastDur) || 0; }
      if (line.startsWith('#EXT-X-PROGRAM-DATE-TIME:')) { pdt = Date.parse(line.slice(25)); pdtDur = 0; }
      if (line.startsWith('#EXT-X-TWITCH-PREFETCH:')) {
        out.push('#EXTINF:' + lastDur + ',live', line.slice(23));
        added++;
        continue;
      }
      out.push(raw);
    }
    if (pdt !== null && !isNaN(pdt)) L.edgeTime = pdt + pdtDur * 1000; // end of the last real segment
    if (added) { L.prefetchAdded += added; if (L.prefetchAdded === added) log('using prefetch segments'); }
    return out.join('\n');
  }
  // ---- 3b. keep the picture sharp -------------------------------------------------
  // Prefetch segments arrive while they are still being encoded, so the player measures them as a slow
  // download and drops to its lowest quality (seen on the TV: 284x160). The stream's list of qualities
  // is trimmed to 720p and up, so the player can only choose between sharp ones.
  const MIN_HEIGHT = 720;
  function keepGoodQuality(text) {
    if (typeof text !== 'string' || text.indexOf('#EXT-X-STREAM-INF') === -1) return text;
    const lines = text.split('\n');
    const variants = [];
    for (let i = 0; i < lines.length; i++) {
      if (!lines[i].startsWith('#EXT-X-STREAM-INF')) continue;
      const m = lines[i].match(/RESOLUTION=\d+x(\d+)/);
      let j = i + 1; while (j < lines.length && lines[j].startsWith('#')) j++;
      // Twitch puts each variant's #EXT-X-MEDIA video line right before it; drop that with the variant
      const g = lines[i].match(/VIDEO="([^"]+)"/);
      const prev = lines[i - 1] || '';
      const start = g && prev.startsWith('#EXT-X-MEDIA') && prev.indexOf('GROUP-ID="' + g[1] + '"') !== -1 ? i - 1 : i;
      variants.push({ start, end: j, height: m ? +m[1] : 0 });
    }
    const good = variants.filter((v) => v.height >= MIN_HEIGHT);
    L.qualities = variants.map((v) => v.height);
    if (!good.length || good.length === variants.length) return text; // nothing to trim, or nothing sharp offered
    const drop = new Set();
    variants.forEach((v) => { if (v.height < MIN_HEIGHT) for (let k = v.start; k <= v.end; k++) drop.add(k); });
    L.qualitiesKept = good.map((v) => v.height);
    return lines.filter((_, k) => !drop.has(k)).join('\n');
  }

  function rewriteResponses(xhr, rewrite) {
    const proto = XMLHttpRequest.prototype;
    const rt = Object.getOwnPropertyDescriptor(proto, 'responseText');
    const r = Object.getOwnPropertyDescriptor(proto, 'response');
    let cacheIn = null, cacheOut = null;
    const conv = (v) => { if (v !== cacheIn) { cacheIn = v; cacheOut = rewrite(v); } return cacheOut; };
    if (rt && rt.get) Object.defineProperty(xhr, 'responseText', { configurable: true, get() { return conv(rt.get.call(this)); } });
    if (r && r.get) Object.defineProperty(xhr, 'response', { configurable: true, get() {
      const v = r.get.call(this); return typeof v === 'string' ? conv(v) : v; } });
  }
  // Twitch's web player downloads video in a Web Worker; the playlist URL is handed to it in a message.
  if (window.Worker) {
    const origPost = Worker.prototype.postMessage;
    Worker.prototype.postMessage = function (msg) {
      try { arguments[0] = deepPatch(msg, 0, 'worker'); } catch (_) {}
      return origPost.apply(this, arguments);
    };
  }
  // A plain <video src="...m3u8">.
  try {
    const d = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'src');
    if (d && d.set) Object.defineProperty(HTMLMediaElement.prototype, 'src', {
      configurable: true, enumerable: d.enumerable, get: d.get,
      set(v) { return d.set.call(this, patchUrl(String(v), 'video-src')); },
    });
  } catch (_) {}

  // ---- 2. the web player's own setting -------------------------------------
  try { localStorage.setItem('lowLatencyModeEnabled', 'true'); } catch (_) {}

  // ---- 4. stay near the live edge ------------------------------------------
  // a thin cushion only works when prefetch segments arrive; otherwise keep 4 s so playback doesn't stall
  const MAX_TARGET = 8;
  const minTarget = () => (L.prefetchAdded > 0 ? 2.5 : 4);
  let lastStall = 0;
  document.addEventListener('waiting', (e) => {
    if (!(e.target instanceof HTMLVideoElement)) return;
    L.stalls++; lastStall = Date.now();
    L.target = Math.min(MAX_TARGET, L.target + 1); // stalled: keep a bigger cushion
    if (e.target.playbackRate !== 1 && e.target.playbackRate === L.rate) e.target.playbackRate = L.rate = 1;
  }, true);

  setInterval(() => {
    try {
      const vids = document.querySelectorAll('video');
      L.videos = vids.length; L.live = 0;
      if (L.target < minTarget()) L.target = minTarget();
      if (lastStall && Date.now() - lastStall > 5 * 60e3 && L.target > minTarget()) { L.target -= 0.5; lastStall = Date.now(); }
      for (const v of vids) {
        if (v.paused || v.readyState < 3 || !v.buffered || !v.buffered.length) continue;
        const end = v.buffered.end(v.buffered.length - 1);
        const live = !isFinite(v.duration) || v.duration - end < 5;
        if (!live) continue;
        L.live++;
        const lag = end - v.currentTime;
        L.lag = Math.round(lag * 10) / 10;
        // rough delay behind the streamer: age of the newest listed video plus the buffer still to play
        if (L.edgeTime) L.estDelay = Math.round(((Date.now() - L.edgeTime) / 1000 + lag) * 10) / 10;
        let rate = 1;
        if (lag > 15) { v.currentTime = end - L.target; L.seeks++; log('jumped to live, was', L.lag, 's behind'); }
        else if (lag > L.target + 3) rate = 1.08;
        else if (lag > L.target + 1) rate = 1.04;
        else if (lag > L.target + 0.3 && L.rate > 1) rate = L.rate; // keep catching up until close
        // only touch the speed if nobody else changed it
        if (v.playbackRate === 1 || v.playbackRate === L.rate) {
          if (v.playbackRate !== rate) v.playbackRate = rate;
          L.rate = rate;
        }
      }
    } catch (_) {}
  }, 1000);

  log('started');
})();
