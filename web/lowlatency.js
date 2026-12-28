/*
 * twitch-tv-emotes: lower stream delay.
 * Built into the same document-start script as the emotes (build.sh joins web/*.js files).
 *
 * Twitch's phone and PC players ask for "low latency" streams and keep playback close to the live
 * edge. This does the same inside the TV app's web page:
 *   1. asks Twitch for the low-latency stream (fast_bread=true on the stream playlist request);
 *   2. turns on the web player's own low-latency setting;
 *   3. if a <video> falls behind the newest video it has downloaded, plays slightly faster (up to 8%)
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
    videos: 0, live: 0, lag: null, rate: 1, target: 3, seeks: 0, stalls: 0,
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
    try {
      if (typeof input === 'string') input = patchUrl(input, 'fetch');
      else if (input && input.url && USHER.test(input.url)) {
        const nu = patchUrl(input.url, 'fetch');
        if (nu !== input.url) input = new Request(nu, input);
      }
    } catch (_) {}
    return origFetch.call(this, input, init);
  };
  const origOpen = XMLHttpRequest.prototype.open;
  XMLHttpRequest.prototype.open = function (m, u) {
    const args = Array.prototype.slice.call(arguments);
    try { args[1] = patchUrl(String(u), 'xhr'); } catch (_) {}
    return origOpen.apply(this, args);
  };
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

  // ---- 3. stay near the live edge ------------------------------------------
  const MAX_TARGET = 8, MIN_TARGET = 3;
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
      if (lastStall && Date.now() - lastStall > 5 * 60e3 && L.target > MIN_TARGET) { L.target -= 0.5; lastStall = Date.now(); }
      for (const v of vids) {
        if (v.paused || v.readyState < 3 || !v.buffered || !v.buffered.length) continue;
        const end = v.buffered.end(v.buffered.length - 1);
        const live = !isFinite(v.duration) || v.duration - end < 5;
        if (!live) continue;
        L.live++;
        const lag = end - v.currentTime;
        L.lag = Math.round(lag * 10) / 10;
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
