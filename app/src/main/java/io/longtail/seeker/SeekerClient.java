package io.longtail.seeker;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/** Reads Seeker Genesis Token and SKR signals for the connected address from the proxy (mainnet, read-only). */
public final class SeekerClient {
    private SeekerClient() {}

    public static String summary(String origin, String owner) throws Exception {
        if (!ScanInput.pubkey(owner)) throw new IllegalArgumentException("Expected a wallet address.");
        HttpsURLConnection c = (HttpsURLConnection) new URI(MarketClient.origin(origin) + "/api/seeker/" + owner).toURL().openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(9000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept", "application/json");
        try {
            int status = c.getResponseCode();
            if (status != 200) throw new IllegalStateException("Seeker signals unavailable right now.");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream body = c.getInputStream()) {
                byte[] buffer = new byte[2048];
                for (int n; (n = body.read(buffer)) >= 0;) {
                    if (out.size() + n > 8_192) throw new IllegalStateException("Unexpected Seeker response size.");
                    out.write(buffer, 0, n);
                }
            }
            JSONObject data = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            if (!owner.equals(data.optString("owner"))) throw new IllegalStateException("Proxy returned a different address.");
            JSONObject sgt = data.getJSONObject("genesisToken");
            JSONObject skr = data.getJSONObject("skr");
            String genesis = sgt.optBoolean("held")
                ? "Seeker Genesis Token held (mint " + shorten(sgt.optString("mint")) + ")."
                : "No Seeker Genesis Token on this address.";
            return genesis + " SKR balance: " + skr.optString("balance", "0") + ". Mainnet read-only check; payments stay on Devnet.";
        } finally { c.disconnect(); }
    }

    private static String shorten(String s) {
        return s.length() > 10 ? s.substring(0, 4) + "…" + s.substring(s.length() - 4) : s;
    }
}
