package io.longtail.seeker;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.NotFoundException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import javax.imageio.ImageIO;

final class QrFixtureCheck {
    private static void fixture(String payload, String name, File directory) throws Exception {
        int side = 420;
        int[] pixels = new int[side * side];
        BitMatrix code = new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, side, side);
        for (int y = 0; y < side; y++)
            for (int x = 0; x < side; x++)
                pixels[y * side + x] = code.get(x, y) ? 0xff1a2922 : 0xfffaf9f3;
        if (!payload.equals(QrText.decode(side, side, pixels))) throw new AssertionError(name);
        if (directory != null) {
            BufferedImage bitmap = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
            bitmap.setRGB(0, 0, side, side, pixels, 0, side);
            ImageIO.write(bitmap, "PNG", new File(directory, name + ".png"));
        }
    }
    public static void main(String[] args) throws Exception {
        File out = args.length == 0 ? null : new File(args[0]);
        if (out != null && !out.isDirectory()) throw new IllegalArgumentException("Expected an existing output directory.");
        fixture(ScanInput.USDC, "example-token-qr", out);
        fixture(ScanInput.DEMO_PAYMENT, "example-payment-qr", out);
        fixture(ScanInput.LIVE_DEMO_PAYMENT, "live-devnet-payment-qr", out);
        int[] blank = new int[400];
        Arrays.fill(blank, 0xffffffff);
        try { QrText.decode(20, 20, blank); }
        catch (NotFoundException expected) {
            System.out.println("QR decoder checks passed (token, offline payment, live devnet payment, blank image)");
            return;
        }
        throw new AssertionError("Decoded a blank image as a QR.");
    }
}
