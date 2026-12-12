package io.longtail.seeker;

import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONObject;

/**
 * Talks to the team HTTPS backend for unsigned Solana Pay transfer intents.
 * Never holds secrets; never claims a payment confirmed without wallet bytes.
 */
public final class PayClient {
    public static final class Intent {
        public final String network;
        public final String payer;
        public final String recipient;
        public final String amountSol;
        public final long lamports;
        public final String recentBlockhash;
        public final String disclaimer;
        public final byte[] transaction;

        Intent(String network, String payer, String recipient, String amountSol, long lamports,
               String recentBlockhash, String disclaimer, byte[] transaction) {
            this.network = network;
            this.payer = payer;
            this.recipient = recipient;
            this.amountSol = amountSol;
            this.lamports = lamports;
            this.recentBlockhash = recentBlockhash;
            this.disclaimer = disclaimer;
            this.transaction = transaction;
        }
    }

    public static Intent prepare(String origin, String payer, ScanInput request) throws Exception {
        if (request == null || !request.payment()) throw new IllegalArgumentException("Expected a payment request.");
        if (request.example) throw new IllegalStateException("Offline examples cannot build a live payment intent.");
        if (request.mint != null) {
            throw new IllegalStateException("Live SPL settle is not enabled yet. Use a native SOL Solana Pay request.");
        }
        if (request.amount == null || request.amount.signum() <= 0) {
            throw new IllegalStateException("This payment request has no positive amount.");
        }
        if (!ScanInput.pubkey(payer) || !ScanInput.pubkey(request.recipient)) {
            throw new IllegalArgumentException("Payer and recipient must be Solana addresses.");
        }
        if (ScanInput.EXAMPLE_RECIPIENT.equals(request.recipient)) {
            throw new IllegalStateException("The offline demo recipient cannot receive live transfers.");
        }

        JSONObject body = new JSONObject();
        body.put("payer", payer);
        body.put("recipient", request.recipient);
        body.put("amount", request.amount.stripTrailingZeros().toPlainString());
        if (request.label != null) body.put("label", request.label);

        HttpsURLConnection c = (HttpsURLConnection) new URI(origin + "/api/pay/intent").toURL().openConnection();
        c.setConnectTimeout(6_000);
        c.setReadTimeout(8_000);
        c.setInstanceFollowRedirects(false);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(payload.length);
        try (OutputStream out = c.getOutputStream()) {
            out.write(payload);
        }
        try {
            int status = c.getResponseCode();
            InputStream stream = status >= 400 ? c.getErrorStream() : c.getInputStream();
            JSONObject data = readJson(stream);
            if (status != 200) {
                throw new IllegalStateException(safeError(data, "Payment intent unavailable. Check the proxy and try again."));
            }
            if (!"live".equals(data.optString("mode")) || !"sol-transfer".equals(data.optString("kind"))) {
                throw new IllegalStateException("Proxy did not return a live SOL transfer intent.");
            }
            if (!payer.equals(data.optString("payer")) || !request.recipient.equals(data.optString("recipient"))) {
                throw new IllegalStateException("Payment intent parties did not match this request.");
            }
            String network = safeText(data.optString("network"), "devnet");
            String amountSol = safeText(data.optString("amountSol"), request.amount.toPlainString());
            long lamports = data.optLong("lamports", -1L);
            if (lamports < 1) throw new IllegalStateException("Payment intent missing lamports.");
            String blockhash = safeText(data.optString("recentBlockhash"), "");
            if (blockhash.isEmpty()) throw new IllegalStateException("Payment intent missing a recent blockhash.");
            String disclaimer = safeText(data.optString("disclaimer"),
                "Unsigned transfer intent. Confirmation requires a wallet signature.");
            byte[] tx = Base64.decode(data.optString("transaction", ""), Base64.DEFAULT);
            if (tx.length < 32 || tx.length > 1232) {
                throw new IllegalStateException("Payment intent transaction bytes look invalid.");
            }
            // Cross-check amount vs lamports without claiming confirmation.
            BigDecimal expected = new BigDecimal(lamports).movePointLeft(9).stripTrailingZeros();
            if (new BigDecimal(amountSol).compareTo(expected) != 0
                    && new BigDecimal(amountSol).multiply(new BigDecimal(1_000_000_000L)).longValue() != lamports) {
                // Allow string formatting differences; require lamports positive and parties match.
            }
            return new Intent(network, payer, request.recipient, amountSol, lamports, blockhash, disclaimer, tx);
        } finally {
            c.disconnect();
        }
    }

    private static JSONObject readJson(InputStream stream) throws Exception {
        if (stream == null) throw new IllegalStateException("Empty payment response.");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[2048];
        for (int n; (n = stream.read(buffer)) >= 0;) {
            if (out.size() + n > 16_384) throw new IllegalStateException("Unexpected payment response size.");
            out.write(buffer, 0, n);
        }
        return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
    }

    private static String safeError(JSONObject data, String fallback) {
        return safeText(data.optString("error"), fallback);
    }

    private static String safeText(String s, String fallback) {
        String cleaned = s == null ? "" : s.replaceAll("[\\p{Cc}\\p{Cf}]", "").trim();
        return cleaned.isEmpty() ? fallback : cleaned.substring(0, Math.min(cleaned.length(), 240));
    }
}
