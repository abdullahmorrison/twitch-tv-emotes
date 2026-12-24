package tvemotes;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the public BTTV, FFZ (via the BTTV cache) and 7TV API responses into {@link Emote}s.
 * Kept free of networking so it can be unit tested with saved responses.
 */
public final class Parsers {
    private Parsers() {}

    // ---- BTTV -------------------------------------------------------------
    // global:  GET https://api.betterttv.net/3/cached/emotes/global       -> [ {id, code, animated} ]
    // channel: GET https://api.betterttv.net/3/cached/users/twitch/{id}   -> {channelEmotes:[..], sharedEmotes:[..]}

    public static List<Emote> bttvList(JSONArray arr) {
        List<Emote> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("id", null);
            String code = o.optString("code", null);
            if (id == null || code == null) continue;
            String base = "https://cdn.betterttv.net/emote/" + id + "/";
            out.add(new Emote(Emote.Provider.BTTV, id, code, o.optBoolean("animated", false), false,
                    base + "1x", base + "2x", base + "3x"));
        }
        return out;
    }

    public static List<Emote> bttvChannel(JSONObject o) {
        List<Emote> out = new ArrayList<>();
        if (o == null) return out;
        out.addAll(bttvList(o.optJSONArray("channelEmotes")));
        out.addAll(bttvList(o.optJSONArray("sharedEmotes")));
        return out;
    }

    // ---- FFZ (served by the BTTV cache, same shape for global and channel) --
    // global:  GET https://api.betterttv.net/3/cached/frankerfacez/emotes/global
    // channel: GET https://api.betterttv.net/3/cached/frankerfacez/users/twitch/{id}
    //   -> [ {id, code, images:{"1x":url,"2x":url|null,"4x":url|null}, animated?} ]

    public static List<Emote> ffzList(JSONArray arr) {
        List<Emote> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String code = o.optString("code", null);
            Object rawId = o.opt("id");
            JSONObject images = o.optJSONObject("images");
            if (code == null || rawId == null || images == null) continue;
            String u1 = str(images, "1x");
            if (u1 == null) continue;
            out.add(new Emote(Emote.Provider.FFZ, String.valueOf(rawId), code,
                    o.optBoolean("animated", false), false, u1, str(images, "2x"), str(images, "4x")));
        }
        return out;
    }

    // ---- 7TV ---------------------------------------------------------------
    // global:  GET https://7tv.io/v3/emote-sets/global     -> {emotes:[..]}
    // channel: GET https://7tv.io/v3/users/twitch/{id}     -> {emote_set:{emotes:[..]}}
    //   emote: {id, name, flags, data:{animated, flags, host:{url:"//cdn.7tv.app/emote/ID", files:[{name:"1x.webp",format:"WEBP"}]}}}
    //   active-emote flag bit 0 (value 1) = zero width (overlay) emote.

    public static List<Emote> sevenTvSet(JSONObject set) {
        List<Emote> out = new ArrayList<>();
        if (set == null) return out;
        JSONArray arr = set.optJSONArray("emotes");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("id", null);
            String name = o.optString("name", null);
            JSONObject data = o.optJSONObject("data");
            if (id == null || name == null || data == null) continue;
            JSONObject host = data.optJSONObject("host");
            String hostUrl = host != null ? host.optString("url", null) : null;
            if (hostUrl == null) hostUrl = "//cdn.7tv.app/emote/" + id;
            if (hostUrl.startsWith("//")) hostUrl = "https:" + hostUrl;
            String ext = pickExtension(host);
            boolean zeroWidth = (o.optInt("flags", 0) & 1) != 0 || (data.optInt("flags", 0) & (1 << 8)) != 0;
            out.add(new Emote(Emote.Provider.SEVENTV, id, name, data.optBoolean("animated", false), zeroWidth,
                    hostUrl + "/1x" + ext, hostUrl + "/2x" + ext, hostUrl + "/4x" + ext));
        }
        return out;
    }

    public static List<Emote> sevenTvUser(JSONObject user) {
        if (user == null) return new ArrayList<>();
        return sevenTvSet(user.optJSONObject("emote_set"));
    }

    /**
     * Older Android TV builds of Twitch decode images with Glide/Fresco; WebP (incl. animated) works on
     * Android 9+, which every current Google TV has. Fall back to GIF/PNG only if 7TV offers no WebP.
     */
    private static String pickExtension(JSONObject host) {
        if (host == null) return ".webp";
        JSONArray files = host.optJSONArray("files");
        if (files == null) return ".webp";
        boolean webp = false, gif = false, png = false;
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.optJSONObject(i);
            if (f == null) continue;
            String n = f.optString("name", "");
            if (n.endsWith(".webp")) webp = true;
            else if (n.endsWith(".gif")) gif = true;
            else if (n.endsWith(".png")) png = true;
        }
        if (webp) return ".webp";
        if (gif) return ".gif";
        if (png) return ".png";
        return ".webp";
    }

    private static String str(JSONObject o, String key) {
        if (o.isNull(key)) return null;
        String s = o.optString(key, null);
        if (s == null || s.isEmpty()) return null;
        return s.startsWith("//") ? "https:" + s : s;
    }

    static JSONObject obj(String json) throws JSONException { return new JSONObject(json); }
    static JSONArray arr(String json) throws JSONException { return new JSONArray(json); }
}
