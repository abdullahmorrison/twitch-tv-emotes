/*
 * twitch-tv-emotes: sort followed live channels by who you watch most.
 * Built into the same document-start script as the emotes (build.sh joins web/*.js files).
 *
 * 1. Watch time: every 10 seconds that a live video is playing, the open channel gets 10 seconds.
 *    Kept on the TV only (localStorage "tve:watch"), with a 30-day half-life so recent habits count most.
 * 2. Ordering: Twitch's TV web app loads the followed live channels from Twitch's GraphQL API. A list
 *    of channels is re-sorted (most-watched first, then everyone else in Twitch's own order) when it sits
 *    under a JSON key with "follow" in it, or comes from an operation whose name has "Follow" in it
 *    (or PersonalSections). The TV app often sends no operationName, so the name is also read from the
 *    query text, and the JSON keys are the main signal.
 *    Lists of live streams anywhere else (the Home tab's rows) are sorted the same way, except in search
 *    results. A list with none of your watched channels is left exactly as Twitch sent it.
 *
 * window.__tveWatch holds what it saw, for scripts/devtools-probe.sh --watch.
 */
(function () {
  if (location.protocol !== 'https:' || !/(^|\.)twitch\.tv$/.test(location.hostname)) return;
  if (window.__tveWatch) return;
  const W = (window.__tveWatch = { current: null, ops: {}, sortedLists: 0, top: [], lists: [] });
  const log = (...a) => { try { console.warn('[TVEmotes watch]', ...a); } catch (_) {} };
  const KEY = 'tve:watch', HALF_LIFE = 30 * 864e5, TICK = 10;
  const SORT_OPS = /follow|personalsection/i;
  const NOT_CHANNELS = new Set(['directory', 'search', 'settings', 'following', 'videos', 'video', 'clip', 'clips',
    'login', 'logout', 'activate', 'browse', 'categories', 'category', 'game', 'profile', 'home', 'player', 'watch']);

  // ---- 1. watch time ------------------------------------------------------------
  function load() { try { return JSON.parse(localStorage.getItem(KEY)) || {}; } catch (_) { return {}; } }
  function save(d) { try { localStorage.setItem(KEY, JSON.stringify(d)); } catch (_) {} }
  function score(e, now) { return e ? e.s * Math.pow(0.5, (now - e.t) / HALF_LIFE) : 0; }

  function channelFromUrl() {
    const m = location.pathname.match(/^\/([A-Za-z0-9_]{3,25})(?:\/|$)/);
    if (!m) return null;
    const login = m[1].toLowerCase();
    return NOT_CHANNELS.has(login) ? null : login;
  }
  function livePlaying() {
    for (const v of document.querySelectorAll('video')) {
      if (v.paused || v.readyState < 3) continue;
      const end = v.buffered && v.buffered.length ? v.buffered.end(v.buffered.length - 1) : NaN;
      if (!isFinite(v.duration) || v.duration - end < 5) return true;
    }
    return false;
  }
  setInterval(() => {
    try {
      const login = channelFromUrl();
      W.current = login;
      if (!login || document.visibilityState === 'hidden' || !livePlaying()) return;
      const d = load(), now = Date.now();
      d[login] = { s: score(d[login], now) + TICK, t: now };
      save(d);
    } catch (_) {}
  }, TICK * 1000);

  // ---- 2. ordering ----------------------------------------------------------------
  function loginOf(el) {
    if (!el || typeof el !== 'object') return null;
    const n = el.node || el;
    const c = n.login ? n : (n.broadcaster || n.user || n.channel || (n.stream && n.stream.broadcaster) || null);
    const l = c && typeof c.login === 'string' ? c.login : null;
    return l ? l.toLowerCase() : null;
  }
  function isLiveItem(el) {
    if (!el || typeof el !== 'object') return false;
    const n = el.node || el;
    return !!(n.stream || n.__typename === 'Stream' || 'viewersCount' in n || (n.broadcaster && n.broadcaster.login));
  }
  function sortLists(obj, depth, followCtx, path, op) {
    if (!obj || typeof obj !== 'object' || depth > 14) return;
    if (Array.isArray(obj)) {
      if (obj.length >= 2) {
        const logins = obj.map(loginOf);
        if (logins.filter(Boolean).length >= Math.ceil(obj.length * 0.8)) {
          const live = obj.filter(isLiveItem).length >= Math.ceil(obj.length * 0.8);
          const search = /search/i.test(op) || path.some((k) => /search/i.test(k));
          const sortIt = followCtx || (live && !search);
          const entry = W.lists.length < 16 ? { op, path: path.join('.'), n: obj.length, follow: followCtx, live, sorted: false, first: logins.slice(0, 3) } : null;
          if (entry) W.lists.push(entry);
          if (!sortIt) return;
          const d = load(), now = Date.now();
          const keyed = obj.map((el, i) => ({ el, i, sc: score(d[logins[i]], now) }));
          if (keyed.some((k) => k.sc > 0)) {
            keyed.sort((a, b) => (b.sc - a.sc) || (a.i - b.i));
            for (let i = 0; i < obj.length; i++) obj[i] = keyed[i].el;
            W.sortedLists++;
            // only mark the entry recorded for this very list; once 16 are recorded, later lists aren't recorded
            if (entry) { entry.sorted = true; entry.firstAfter = obj.slice(0, 3).map(loginOf); }
          }
          return;
        }
      }
      for (const x of obj) sortLists(x, depth + 1, followCtx, path, op);
      return;
    }
    for (const k of Object.keys(obj)) sortLists(obj[k], depth + 1, followCtx || /follow/i.test(k), path.concat(k), op);
  }
  function opNames(body) {
    try {
      const b = typeof body === 'string' ? JSON.parse(body) : null;
      if (!b) return [];
      return (Array.isArray(b) ? b : [b]).map((x) => {
        if (!x) return '?';
        if (x.operationName) return x.operationName;
        const m = typeof x.query === 'string' && x.query.match(/\b(?:query|mutation)\s+([A-Za-z0-9_]+)/);
        return m ? m[1] : '?';
      });
    } catch (_) { return []; }
  }
  // returns new response text, or the same text when nothing changed
  function reorder(text, ops) {
    if (typeof text !== 'string') return text;
    (ops.length ? ops : ['?']).forEach((o) => { W.ops[o] = (W.ops[o] || 0) + 1; });
    if (text.indexOf('login') === -1) return text; // no channel lists in this response
    try {
      const json = JSON.parse(text);
      const parts = Array.isArray(json) ? json : [json];
      const before = W.sortedLists;
      parts.forEach((p, i) => { const op = ops[i] || ops[0] || '?'; sortLists(p, 0, SORT_OPS.test(op), [], op); });
      return W.sortedLists > before ? JSON.stringify(json) : text;
    } catch (_) { return text; }
  }

  const GQL = /^https:\/\/gql\.twitch\.tv\/gql/;
  const origOpen = XMLHttpRequest.prototype.open, origSend = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.open = function (m, u) {
    try { this.__tveGql = GQL.test(String(u)); } catch (_) {}
    return origOpen.apply(this, arguments);
  };
  XMLHttpRequest.prototype.send = function (body) {
    try {
      if (this.__tveGql) {
        const ops = opNames(body);
        const proto = XMLHttpRequest.prototype;
        const rt = Object.getOwnPropertyDescriptor(proto, 'responseText');
        const r = Object.getOwnPropertyDescriptor(proto, 'response');
        let cin = null, cout = null;
        const conv = (v) => { if (v !== cin) { cin = v; cout = reorder(v, ops); } return cout; };
        if (rt && rt.get) Object.defineProperty(this, 'responseText', { configurable: true, get() { return this.readyState === 4 ? conv(rt.get.call(this)) : rt.get.call(this); } });
        if (r && r.get) Object.defineProperty(this, 'response', { configurable: true, get() {
          const v = r.get.call(this);
          if (this.readyState !== 4) return v;
          if (typeof v === 'string') return conv(v);
          if (v && typeof v === 'object' && this.responseType === 'json') { try { return JSON.parse(conv(JSON.stringify(v))); } catch (_) { return v; } }
          return v;
        } });
      }
    } catch (_) {}
    return origSend.apply(this, arguments);
  };

  const origFetch = window.fetch;
  if (origFetch) window.fetch = function (input, init) {
    const p = origFetch.apply(this, arguments);
    try {
      const url = typeof input === 'string' ? input : input && input.url;
      if (!url || !GQL.test(url)) return p;
      const ops = opNames(init && init.body);
      return p.then((res) => {
        try {
          return res.clone().text().then((t) => {
            const out = reorder(t, ops);
            return out === t ? res : new Response(out, { status: res.status, statusText: res.statusText, headers: res.headers });
          }).catch(() => res);
        } catch (_) { return res; }
      });
    } catch (_) { return p; }
  };

  // for the probe: the top 10 by current score
  setInterval(() => {
    try {
      const d = load(), now = Date.now();
      // minutes, one decimal, most watched first
      W.top = Object.keys(d).map((l) => [l, Math.round(score(d[l], now) / 6) / 10]).sort((a, b) => b[1] - a[1]).slice(0, 10);
    } catch (_) {}
  }, 30000);
  log('started');
})();
