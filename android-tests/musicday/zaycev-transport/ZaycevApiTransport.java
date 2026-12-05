package dk.musicday.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

/** Transport only. Requires credentials issued for an authorized integration.
 * Does not obtain credentials, grant media rights, or decode a playback response. */
public final class ZaycevApiTransport {
    private static final String BASE = "https://api.zaycev.net/external/track/";
    private static final Pattern TRACK_PATH = Pattern.compile("/pages/[0-9]+/([0-9]+)\\.shtml");
    private static final int MAX_BYTES = 262144;
    public enum Operation { PLAYBACK, DOWNLOAD }
    private ZaycevApiTransport() {}

    static String trackId(String sourcePage) {
        URI u = URI.create(sourcePage);
        String host = u.getHost();
        if (!"https".equalsIgnoreCase(u.getScheme()) || host == null ||
            !(host.equalsIgnoreCase("zaycev.net") || host.equalsIgnoreCase("www.zaycev.net") || host.equalsIgnoreCase("ru.zaycev.net")) ||
            u.getRawUserInfo() != null || (u.getPort() != -1 && u.getPort() != 443) ||
            u.getRawQuery() != null || u.getRawFragment() != null) {
            throw new IllegalArgumentException("Invalid Zaycev track page");
        }
        Matcher m = TRACK_PATH.matcher(u.getRawPath());
        if (!m.matches() || m.group(1).length() > 19) throw new IllegalArgumentException("Invalid Zaycev track ID");
        return m.group(1);
    }

    private static String encode(String value) throws IOException {
        if (value == null || value.trim().isEmpty() || value.length() > 8192) throw new IllegalArgumentException("Authorized session required");
        return URLEncoder.encode(value, "UTF-8");
    }

    static URI requestUri(String sourcePage, Operation operation, String identifier, String accessToken) throws IOException {
        if (operation == null) throw new IllegalArgumentException("Operation required");
        String path = operation == Operation.PLAYBACK ? "/play?is_chipped=1&" : "/download?";
        return URI.create(BASE + trackId(sourcePage) + path + "encoded_identifier=" + encode(identifier) + "&access_token=" + encode(accessToken));
    }

    /** Call on an IO worker. Never log the request URL or raw response. */
    public static byte[] request(String sourcePage, Operation operation, String identifier, String accessToken) throws IOException {
        URI uri = requestUri(sourcePage, operation, identifier, accessToken);
        HttpsURLConnection connection = null;
        try {
            connection = (HttpsURLConnection) uri.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(8000);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Cache-Control", "no-store");
            int status = connection.getResponseCode();
            if (status != 200) throw new HttpFailure(status);
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (out.size() + count > MAX_BYTES) throw new IOException("Provider response exceeds limit");
                    out.write(buffer, 0, count);
                }
                return out.toByteArray();
            }
        } catch (HttpFailure e) {
            throw e;
        } catch (IOException e) {
            // Some platform exceptions include the full URL. Do not propagate it.
            throw new IOException("Zaycev request failed");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    public static final class HttpFailure extends IOException {
        public final int status;
        HttpFailure(int status) { super("Zaycev HTTP " + status); this.status = status; }
    }
}
