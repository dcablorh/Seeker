package io.longtail.seeker;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URLDecoder;
import java.util.HashMap;
import java.util.Map;

public final class ScanInput {
    private static final String BASE58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
    public static final String USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
    public static final String WRAPPED_SOL = "So11111111111111111111111111111111111111112";
    public static final String EXAMPLE_RECIPIENT = "11111111111111111111111111111111";
    /** Devnet-only demo merchant pubkey (public). No corresponding secret is in this repo. */
    public static final String LIVE_DEMO_MERCHANT = "9t9X14iN9YaoiD4sYfPbRkyavjePDMK79bD1qZ6zo8ty";
    public static final String DEMO_PAYMENT = "solana:" + EXAMPLE_RECIPIENT
            + "?amount=12.50&spl-token=" + USDC + "&label=Demo%20merchant";
    /** Native SOL Solana Pay request for the live /api/pay/intent path on solana:devnet. */
    public static final String LIVE_DEMO_PAYMENT = "solana:" + LIVE_DEMO_MERCHANT
            + "?amount=0.001&label=Seeker%20devnet%20demo";

    public final String mint;
    public final String recipient;
    public final BigDecimal amount;
    public final String label;
    public final boolean example;

    private ScanInput(String mint, String recipient, BigDecimal amount, String label, boolean example) {
        this.mint = mint;
        this.recipient = recipient;
        this.amount = amount;
        this.label = label;
        this.example = example;
    }

    public boolean payment() { return recipient != null; }

    public static ScanInput parse(String raw) {
        if (raw != null && raw.length() > 1500) throw new IllegalArgumentException("The QR or pasted text is too long to inspect.");
        String v = raw == null ? "" : raw.trim();
        if (v.isEmpty()) throw new IllegalArgumentException("Enter a Solana mint or transfer request.");
        if (pubkey(v)) return new ScanInput(v, null, null, null, false);
        if (!v.regionMatches(true, 0, "solana:", 0, 7)) {
            throw new IllegalArgumentException("This isn’t a Solana token mint or Solana Pay request.");
        }
        String rest = v.substring(7);
        if (rest.contains("#")) throw new IllegalArgumentException("Payment requests with fragments aren’t supported.");
        int q = rest.indexOf('?');
        String recipient = q < 0 ? rest : rest.substring(0, q);
        if (!pubkey(recipient)) {
            throw new IllegalArgumentException("Only local transfer previews are supported. This link was not opened.");
        }
        Map<String, String> params = new HashMap<>();
        if (q >= 0) {
            String query = rest.substring(q + 1);
            if (query.isEmpty()) throw new IllegalArgumentException("Payment fields are missing.");
            for (String part : query.split("&", -1)) {
                int sep = part.indexOf('=');
                if (sep <= 0) throw new IllegalArgumentException("Invalid payment field.");
                String key = decode(part.substring(0, sep));
                String val = decode(part.substring(sep + 1));
                if ("reference".equals(key)) {
                    if (!pubkey(val)) throw new IllegalArgumentException("Invalid payment reference.");
                    continue;
                }
                if (!("spl-token".equals(key) || "amount".equals(key) || "label".equals(key)
                        || "message".equals(key) || "memo".equals(key))) {
                    throw new IllegalArgumentException("This request includes an unsupported payment field.");
                }
                if (params.put(key, val) != null) throw new IllegalArgumentException("Duplicate payment field.");
            }
        }
        String mint = params.get("spl-token");
        if (mint != null && !pubkey(mint)) throw new IllegalArgumentException("Invalid SPL token mint.");
        String decimal = params.get("amount");
        BigDecimal amount = null;
        if (decimal != null) {
            if (!decimal.matches("[0-9]{1,18}(\\.[0-9]{1,18})?"))
                throw new IllegalArgumentException("Invalid payment amount.");
            amount = new BigDecimal(decimal);
            if (amount.signum() <= 0) throw new IllegalArgumentException("Payment amount must be positive.");
        }
        return new ScanInput(mint, recipient, amount, params.get("label"), DEMO_PAYMENT.equals(v));
    }

    private static String decode(String raw) {
        try {
            String s = URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8");
            if (s.length() > 240 || s.codePoints().anyMatch(c -> Character.isISOControl(c)
                    || Character.getType(c) == Character.FORMAT || c == 0xfffd))
                throw new IllegalArgumentException();
            return s;
        } catch (Exception e) {
            throw new IllegalArgumentException("Malformed or unsafe payment field.");
        }
    }

    public static boolean pubkey(String s) {
        if (s == null || s.length() < 32 || s.length() > 44) return false;
        BigInteger n = BigInteger.ZERO;
        int leading = 0;
        while (leading < s.length() && s.charAt(leading) == '1') leading++;
        for (int i = leading; i < s.length(); i++) {
            int x = BASE58.indexOf(s.charAt(i));
            if (x < 0) return false;
            n = n.multiply(BigInteger.valueOf(58)).add(BigInteger.valueOf(x));
        }
        return leading + (n.bitLength() + 7) / 8 == 32;
    }
}
