/*
 * twitch-tv-emotes: web variant.
 * The Twitch Android TV app (13.x) is a wrapper around Twitch's TV web app, loaded from Twitch's servers.
 * The build ships this file as assets/tvemotes/tvemotes.js and mod/.../api/Web.java registers it as a
 * WebView "document start" script, so it runs before Twitch's own scripts and can watch chat connect.
 *
 * It does not depend on Twitch's CSS class names: it watches the page for new text and swaps words
 * that are BTTV/FFZ/7TV emote codes for images. The channel id is read from Twitch's own requests.
 */
(function () {
  // runs on every page the app's WebView opens; only act on Twitch's own pages
  if (location.protocol !== 'https:' || !/(^|\.)twitch\.tv$/.test(location.hostname)) return;
  if (window.__tvEmotes) return;
  const S = (window.__tvEmotes = { global: new Map(), channel: new Map(), channelId: null });
  const BTTV = 'https://api.betterttv.net/3/cached', STV = 'https://7tv.io/v3';
  const SKIP = new Set(['SCRIPT', 'STYLE', 'TEXTAREA', 'INPUT', 'IMG']);

  const j = (u) => fetch(u).then((r) => (r.ok ? r.json() : null)).catch(() => null);
  const bttv = (a) => (a || []).map((e) => [e.code, `https://cdn.betterttv.net/emote/${e.id}/2x`]);
  const ffz = (a) => (a || []).map((e) => [e.code, (e.images && (e.images['2x'] || e.images['1x'])) || null]);
  const stv = (set) => ((set && set.emotes) || []).map((e) => {
    const host = (e.data && e.data.host && e.data.host.url) || `//cdn.7tv.app/emote/${e.id}`;
    return [e.name, 'https:' + host.replace(/^https?:/, '') + '/2x.webp'];
  });
  // lower priority first, so 7TV wins (same order as the native mod)
  function fill(map, lists) { map.clear(); for (const l of lists) for (const [c, u] of l) if (u) map.set(c, u); }

  async function loadGlobal() {
    const [b, f, s] = await Promise.all([j(`${BTTV}/emotes/global`), j(`${BTTV}/frankerfacez/emotes/global`), j(`${STV}/emote-sets/global`)]);
    fill(S.global, [ffz(f), bttv(b), stv(s)]);
  }
  async function loadChannel(id) {
    if (!id || id === S.channelId) return;
    S.channelId = id;
    const [b, f, s] = await Promise.all([j(`${BTTV}/users/twitch/${id}`), j(`${BTTV}/frankerfacez/users/twitch/${id}`), j(`${STV}/users/twitch/${id}`)]);
    fill(S.channel, [ffz(f), bttv(b && [...(b.channelEmotes || []), ...(b.sharedEmotes || [])]), stv(s && s.emote_set)]);
  }
  const find = (w) => S.channel.get(w) || S.global.get(w);

  // Learn which channel is open. Chat's IRC WebSocket carries the channel's numeric id as "room-id"
  // on every message, which is the reliable source; GQL responses are only a fallback until chat connects.
  let fromIrc = false;
  const OrigWS = window.WebSocket;
  if (OrigWS) {
    const WrappedWS = function (url, protocols) {
      const ws = protocols === undefined ? new OrigWS(url) : new OrigWS(url, protocols);
      try {
        if (String(url).indexOf('chat.twitch.tv') !== -1) {
          ws.addEventListener('message', (ev) => {
            if (typeof ev.data !== 'string') return;
            const m = ev.data.match(/(?:^|;)room-id=(\d+)/);
            if (m) { fromIrc = true; loadChannel(m[1]); }
          });
        }
      } catch (_) {}
      return ws;
    };
    WrappedWS.prototype = OrigWS.prototype;
    ['CONNECTING', 'OPEN', 'CLOSING', 'CLOSED'].forEach((k) => { WrappedWS[k] = OrigWS[k]; });
    window.WebSocket = WrappedWS;
  }

  const origFetch = window.fetch;
  if (origFetch) window.fetch = function (input, init) {
    const p = origFetch.apply(this, arguments);
    try {
      const url = typeof input === 'string' ? input : input && input.url;
      if (!fromIrc && url && url.indexOf('gql.twitch.tv') !== -1) {
        p.then((r) => r.clone().text()).then((t) => {
          const m = t.match(/"(?:channelID|broadcasterID)"\s*:\s*"(\d+)"/);
          if (m && !fromIrc) loadChannel(m[1]);
        }).catch(() => {});
      }
    } catch (_) {}
    return p;
  };

  function swap(textNode) {
    const t = textNode.nodeValue;
    if (!t || t.length > 600 || !/\S/.test(t)) return;
    const parts = t.split(/(\s+)/);
    if (!parts.some((w) => find(w))) return;
    const frag = document.createDocumentFragment();
    for (const w of parts) {
      const u = find(w);
      if (!u) { frag.appendChild(document.createTextNode(w)); continue; }
      const img = document.createElement('img');
      img.src = u; img.alt = w; img.title = w;
      img.style.cssText = 'height:1.8em;vertical-align:middle;margin:-0.3em 0.1em';
      frag.appendChild(img);
    }
    textNode.parentNode.replaceChild(frag, textNode);
  }
  function walk(root) {
    if (root.nodeType === 3) { swap(root); return; }
    if (root.nodeType !== 1 || SKIP.has(root.tagName)) return;
    const it = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    const nodes = []; let n; while ((n = it.nextNode())) nodes.push(n);
    nodes.forEach(swap);
  }
  new MutationObserver((ms) => { for (const m of ms) m.addedNodes.forEach(walk); })
    .observe(document, { childList: true, subtree: true }); // document, not <html>: this can run before <html> exists

  loadGlobal();
})();
