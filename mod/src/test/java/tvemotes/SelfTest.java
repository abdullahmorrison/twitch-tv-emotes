package tvemotes;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/** Offline checks against saved API response shapes. Run with scripts/test-mod.sh. */
public final class SelfTest {
    private static int failures;

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "mod/src/test/resources";
        Emotes em = new Emotes();

        em.putGlobal(Emote.Provider.BTTV, Parsers.bttvList(Parsers.arr(read(dir, "bttv-global.json"))));
        em.putGlobal(Emote.Provider.FFZ, Parsers.ffzList(Parsers.arr(read(dir, "ffz-global.json"))));
        em.putGlobal(Emote.Provider.SEVENTV, Parsers.sevenTvSet(Parsers.obj(read(dir, "7tv-global.json"))));
        em.putChannel("71092938", Emote.Provider.BTTV, Parsers.bttvChannel(Parsers.obj(read(dir, "bttv-channel.json"))));
        em.putChannel("71092938", Emote.Provider.SEVENTV, Parsers.sevenTvUser(Parsers.obj(read(dir, "7tv-user.json"))));

        Emote kekw = em.find("KEKW", "71092938");
        check(kekw != null && kekw.provider == Emote.Provider.SEVENTV, "channel 7TV emote found");
        check(kekw != null && kekw.url(2).equals("https://cdn.7tv.app/emote/01FCY4WYC80004A0Z8YNVK9Z2R/2x.webp"), "7TV url built: " + (kekw == null ? null : kekw.url(2)));
        check(em.find("KEKW", "999") == null, "channel emote not leaking to other channels");

        Emote dog = em.find("OMEGALUL", "999");
        check(dog != null && dog.provider == Emote.Provider.SEVENTV, "7TV global beats BTTV global for the same code");

        Emote cat = em.find("catJAM", null);
        check(cat != null && cat.provider == Emote.Provider.BTTV && cat.animated, "BTTV global animated");
        check("https://cdn.betterttv.net/emote/5f1b0186cf6d2144653d2970/2x".equals(cat.url(2)), "BTTV url");

        Emote ffz = em.find("LULW", null);
        check(ffz != null && ffz.provider == Emote.Provider.FFZ && ffz.url(3).startsWith("https://cdn.frankerfacez.com/"), "FFZ 4x url with https");

        Emote shared = em.find("monkaS", "71092938");
        check(shared != null, "BTTV shared emote included");

        Emote zw = em.find("RainTime", null);
        check(zw != null && zw.zeroWidth, "7TV zero width flag");

        check(em.byInjectedId(kekw.injectedId()) == kekw, "injected id resolves");
        check(em.byInjectedId("emotesv2_abc") == null, "Twitch id ignored");

        List<Segmenter.Piece> p = Segmenter.split("lol  KEKW that was catJAM", em, "71092938");
        check(p != null && p.size() == 4, "segment count " + p);
        check(p.get(0).text.equals("lol  ") && !p.get(0).isEmote(), "whitespace kept");
        check(p.get(1).isEmote() && p.get(3).isEmote(), "emotes found in text");
        check(Segmenter.split("no emotes here", em, "71092938") == null, "null when nothing to change");

        System.out.println(failures == 0 ? "ALL CHECKS PASSED" : failures + " CHECK(S) FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void check(boolean ok, String what) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) failures++;
    }

    private static String read(String dir, String name) throws Exception {
        return new String(Files.readAllBytes(Paths.get(dir, name)), StandardCharsets.UTF_8);
    }
}
