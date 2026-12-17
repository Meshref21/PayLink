package com.paylink.mockbillers.electroco;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ElectroCoSignatureVerifier {

    private final String secret;
    private final long toleranceSeconds;

    public ElectroCoSignatureVerifier(
            @Value("${mock.electroco.hmac-secret:dev-electroco-hmac-secret}") String secret,
            @Value("${mock.electroco.signature-tolerance-seconds:300}") long toleranceSeconds) {
        this.secret = secret;
        this.toleranceSeconds = toleranceSeconds;
    }

    public void verify(String method, String path, String timestamp,
            String signature, String body) {
        if (timestamp == null || signature == null) {
            throw new ElectroCoExceptionHandler.InvalidSignatureException(
                    "Missing ElectroCo signature headers");
        }
        long parsedTimestamp;
        try {
            parsedTimestamp = Long.parseLong(timestamp);
        } catch (NumberFormatException exception) {
            throw new ElectroCoExceptionHandler.InvalidSignatureException(
                    "Invalid ElectroCo timestamp header");
        }
        long now = Instant.now().getEpochSecond();
        if (Math.abs(now - parsedTimestamp) > toleranceSeconds) {
            throw new ElectroCoExceptionHandler.InvalidSignatureException(
                    "ElectroCo signature timestamp is outside the allowed window");
        }
        String expected = ElectroCoRequestSigner.sign(
                method, path, parsedTimestamp, body, secret);
        if (!MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8))) {
            throw new ElectroCoExceptionHandler.InvalidSignatureException(
                    "ElectroCo signature does not match");
        }
    }
}
