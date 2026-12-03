package com.paylink.payment;

import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerAdapterFactory;
import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import com.paylink.catalog.Biller;
import com.paylink.catalog.BillerCatalogService;
import java.util.Locale;
import java.util.Objects;
import org.springframework.stereotype.Service;

/** Routes bill inquiries and payments through the biller-specific adapter. */
@Service
public class PaymentOrchestrator {

    private final BillerCatalogService billerCatalog;
    private final BillerAdapterFactory adapterFactory;

    public PaymentOrchestrator(
            BillerCatalogService billerCatalog,
            BillerAdapterFactory adapterFactory) {
        this.billerCatalog = Objects.requireNonNull(
                billerCatalog, "billerCatalog must not be null");
        this.adapterFactory = Objects.requireNonNull(
                adapterFactory, "adapterFactory must not be null");
    }

    public BillerResponse inquire(BillerRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        return adapterFor(request.billerCode()).inquire(request);
    }

    public BillerResponse pay(BillerRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        return adapterFor(request.billerCode()).pay(request);
    }

    public BillerResponse queryStatus(String billerCode, String reference) {
        return adapterFor(billerCode).queryStatus(reference);
    }

    private BillerAdapter adapterFor(String billerCode) {
        if (billerCode == null || billerCode.isBlank()) {
            throw new IllegalArgumentException("billerCode must not be null or blank");
        }
        String normalizedCode = billerCode.trim().toUpperCase(Locale.ROOT);
        Biller biller = billerCatalog.findActiveByCode(normalizedCode)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown or inactive biller: " + normalizedCode));
        return adapterFactory.getAdapter(biller);
    }
}
