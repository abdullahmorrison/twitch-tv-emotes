package tvemotes;

/** One third-party emote (BTTV, FFZ or 7TV). Immutable. */
public final class Emote {

    public enum Provider { SEVENTV, BTTV, FFZ }

    /** Prefix used for emote ids we inject, so URL hooks can tell our emotes from Twitch's. */
    public static final String ID_PREFIX = "TVE-";

    public final Provider provider;
    public final String id;
    public final String code;
    public final boolean animated;
    public final boolean zeroWidth;
    private final String url1x;
    private final String url2x;
    private final String url4x;

    public Emote(Provider provider, String id, String code, boolean animated, boolean zeroWidth,
                 String url1x, String url2x, String url4x) {
        this.provider = provider;
        this.id = id;
        this.code = code;
        this.animated = animated;
        this.zeroWidth = zeroWidth;
        this.url1x = url1x;
        this.url2x = url2x != null ? url2x : url1x;
        this.url4x = url4x != null ? url4x : this.url2x;
    }

    /** Id handed to the Twitch app in place of a Twitch emote id, e.g. "TVE-BTTV-5e76d338d6581c3724c0f0b2". */
    public String injectedId() {
        return ID_PREFIX + provider.name() + "-" + id;
    }

    /** Best URL for a scale factor (1, 2, 3/4). TVs sit far from the viewer, so 2x is the usual pick. */
    public String url(int scale) {
        if (scale >= 3) return url4x;
        if (scale == 2) return url2x;
        return url1x;
    }

    @Override
    public String toString() {
        return provider + ":" + code + "(" + id + ")";
    }
}
