package io.longtail.seeker;

import java.net.URI;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

final class MarketClient {
    static String origin(String raw) {
        try {
            URI uri = new URI(raw.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                || (!uri.getRawPath().isEmpty() && !"/".equals(uri.getRawPath()))) throw new Exception();
            return "https://" + uri.getRawAuthority();
        } catch (Exception ex) { throw new IllegalArgumentException("Use an HTTPS origin with no path, query, or login."); }
    }

    static JSONObject lookup(String origin, String mint) throws Exception {
        if (!ScanInput.pubkey(mint)) throw new IllegalArgumentException("Expected a mint.");
        HttpsURLConnection c = (HttpsURLConnection) new URI(origin + "/api/token/" + mint).toURL().openConnection();
        c.setConnectTimeout(4500);
        c.setReadTimeout(4500);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept", "application/json");
        try {
            int status = c.getResponseCode();
            if (status == 404) throw new IllegalStateException("No market data found for this mint.");
            if (status == 429) throw new IllegalStateException("Market lookup is busy. Try again shortly.");
            if (status != 200) throw new IllegalStateException("Market data unavailable. Check the proxy and try again.");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream body = c.getInputStream()) {
                byte[] buffer = new byte[2048];
                for (int n; (n = body.read(buffer)) >= 0;) {
                    if (out.size() + n > 16_384) throw new IllegalStateException("Unexpected market response size.");
                    out.write(buffer, 0, n);
                }
            }
            JSONObject data = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            JSONObject source = data.optJSONObject("source");
            if (!mint.equals(data.optString("mint")) || !"solana".equals(data.optString("network"))
                || !"live".equals(data.optString("mode")) || source == null
                || !"CoinGecko API".equals(source.optString("provider")))
                throw new IllegalStateException("Proxy did not return matching CoinGecko market data.");
            return data;
        } finally { c.disconnect(); }
    }
}
