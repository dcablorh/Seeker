package io.longtail.seeker;

final class ScanInputCheck {
    private static int checked;
    private static void assertTrue(boolean condition, String error) {
        checked++;
        if (!condition) throw new AssertionError(error);
    }
    private static void rejected(String input) {
        checked++;
        try { ScanInput.parse(input); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Accepted invalid input: " + input);
    }
    public static void main(String[] args) {
        assertTrue(ScanInput.pubkey(ScanInput.USDC), "USDC public key");
        assertTrue(!ScanInput.pubkey("1".repeat(44)), "44 zero bytes are not a key");
        assertTrue(!ScanInput.pubkey("z".repeat(44)), "Oversized decoded key");
        assertTrue(ScanInput.parse(" " + ScanInput.WRAPPED_SOL + " ").recipient == null, "mint recognition");
        ScanInput x = ScanInput.parse(ScanInput.DEMO_PAYMENT);
        assertTrue(x.example && x.payment() && "12.50".equals(x.amount.toPlainString()), "preserve decimals and demo status");
        assertTrue("Demo merchant".equals(x.label) && ScanInput.USDC.equals(x.mint), "label decoded + token");
        ScanInput live = ScanInput.parse(ScanInput.LIVE_DEMO_PAYMENT);
        assertTrue(!live.example && live.payment() && live.mint == null && "0.001".equals(live.amount.toPlainString()), "live SOL pay request");
        assertTrue(ScanInput.LIVE_DEMO_MERCHANT.equals(live.recipient), "live merchant pubkey");
        String base = "solana:" + ScanInput.EXAMPLE_RECIPIENT;
        assertTrue(ScanInput.parse(base).amount == null, "open amount not zero");
        assertTrue(ScanInput.parse(base + "?label=A+B").label.equals("A+B"), "literal plus");
        assertTrue(ScanInput.parse(base + "?reference=" + ScanInput.USDC + "&reference=" + ScanInput.WRAPPED_SOL).payment(), "multiple references are valid");
        rejected(base + "?amount=0"); rejected(base + "?amount=1e4"); rejected(base + "?amount=2&%61mount=3");
        rejected(base + "?label=%E2%81%A6"); rejected(base + "?label=%0A"); rejected(base + "?label=%FF");
        rejected(base + "?recipient=" + ScanInput.USDC);
        rejected("solana:https%3A%2F%2Fexample.com%2Fapi"); rejected("https://example.org");
        rejected(ScanInput.USDC + " ".repeat(1500));
        rejected(base + "?amount=1" + " ".repeat(1500));
        rejected(base + "?spl-token=a"); rejected(base + "#ignored"); rejected(null);
        System.out.println(checked + " scan parser checks passed");
    }
}
