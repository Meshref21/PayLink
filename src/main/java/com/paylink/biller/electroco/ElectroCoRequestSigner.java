package com.paylink.biller.electroco;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Signs ElectroCo v2 requests with HMAC-SHA256.
 *
 * <p>The signed string is: method, path, timestamp and raw body separated by newlines.
 */
public final class ElectroCoRequestSigner {

    public static final String TIMESTAMP_HEADER = "X-ElectroCo-Timestamp";
    public static final String SIGNATURE_HEADER = "X-ElectroCo-Signature";

    private static final String ALGORITHM = "HmacSHA256";

    private ElectroCoRequestSigner() {
    }

    public static String sign(
            String method, String path, long timestamp, String body, String secret) {
        String payload = method + "\n" + path + "\n" + timestamp + "\n" + body;
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Cannot sign ElectroCo request", exception);
        }
    }
}
