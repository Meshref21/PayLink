package com.paylink.biller;

import com.paylink.catalog.Biller;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** Resolves the protocol adapter registered for each biller code. */
@Component
public class BillerAdapterFactory {

    private final Map<String, BillerAdapter> adaptersByCode;

    /**
     * Spring supplies adapters as a map keyed by bean name. Adapter bean names should
     * match the corresponding biller code (for example, {@code ELECTROCO}).
     */
    public BillerAdapterFactory(Map<String, BillerAdapter> adapters) {
        Objects.requireNonNull(adapters, "adapters must not be null");
        Map<String, BillerAdapter> normalized = new HashMap<>();
        adapters.forEach((code, adapter) -> {
            String key = normalizeCode(code);
            Objects.requireNonNull(adapter, "adapter must not be null");
            if (normalized.putIfAbsent(key, adapter) != null) {
                throw new IllegalArgumentException(
                        "Multiple adapters configured for biller " + key);
            }
        });
        this.adaptersByCode = Map.copyOf(normalized);
    }

    public BillerAdapter getAdapter(Biller biller) {
        Objects.requireNonNull(biller, "biller must not be null");
        String code = normalizeCode(biller.getCode());
        BillerAdapter adapter = adaptersByCode.get(code);
        if (adapter == null) {
            throw new IllegalStateException("No adapter configured for biller " + code);
        }
        return adapter;
    }

    private static String normalizeCode(String code) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("biller code must not be null or blank");
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }
}
