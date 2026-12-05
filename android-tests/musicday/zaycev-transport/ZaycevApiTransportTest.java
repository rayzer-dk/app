package dk.musicday.app;

public final class ZaycevApiTransportTest {
    private static void equal(String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError("Unexpected request structure");
    }
    private static void rejected(String page) {
        try { ZaycevApiTransport.trackId(page); } catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Invalid page accepted");
    }
    public static void main(String[] args) throws Exception {
        String page = "https://zaycev.net/pages/123/456.shtml";
        equal("456", ZaycevApiTransport.trackId(page));
        equal("https://api.zaycev.net/external/track/456/play?is_chipped=1&encoded_identifier=test%26id&access_token=test%2Btoken", ZaycevApiTransport.requestUri(page,ZaycevApiTransport.Operation.PLAYBACK,"test&id","test+token").toString());
        equal("https://api.zaycev.net/external/track/456/download?encoded_identifier=id&access_token=token", ZaycevApiTransport.requestUri(page,ZaycevApiTransport.Operation.DOWNLOAD,"id","token").toString());
        rejected("http://zaycev.net/pages/123/456.shtml");
        rejected("https://zaycev.net.evil.example/pages/123/456.shtml");
        rejected("https://user@zaycev.net/pages/123/456.shtml");
        rejected("https://zaycev.net:444/pages/123/456.shtml");
        rejected(page+"?track=2");
        rejected(page+"#fragment");
        rejected("https://zaycev.net/pages/123/abc.shtml");
        try { ZaycevApiTransport.requestUri(page,ZaycevApiTransport.Operation.PLAYBACK,"id",""); throw new AssertionError("Empty session accepted"); } catch (IllegalArgumentException expected) { }
        System.out.println("11 transport contract checks passed (no live authorized playback tested)");
    }
}
