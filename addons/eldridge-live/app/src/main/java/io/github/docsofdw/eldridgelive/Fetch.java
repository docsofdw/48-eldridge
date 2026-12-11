package io.github.docsofdw.eldridgelive;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** One GET with timeouts and a size cap; anything but a 200 is an error and the caller keeps its last good copy. */
final class Fetch {
    /** The B D F M feed is about 180 KB and the alerts about 430 KB; anything near this is not what we asked for. */
    static final int MAX_BYTES = 4 * 1024 * 1024;

    private Fetch() {
    }

    static byte[] get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10_000);
        c.setReadTimeout(20_000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "EldridgeLive/1.0 (Android TV)");
        try {
            int code = c.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream(256 * 1024);
                byte[] buf = new byte[16 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) {
                    if (out.size() + n > MAX_BYTES) throw new IOException("answer over " + MAX_BYTES + " bytes");
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
        } finally {
            c.disconnect();
        }
    }
}
