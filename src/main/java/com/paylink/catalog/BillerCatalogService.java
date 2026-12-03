package com.paylink.catalog;

import com.paylink.exceptions.CatalogNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;

/** Public interface of the Biller Catalog module. Other modules call this only. */
@Service
@Transactional(readOnly = true)
public class BillerCatalogService {
    private final BillerRepository billers;
    private final BillerServiceRepository services;
    private final InputFieldRepository fields;

    public BillerCatalogService(BillerRepository b, BillerServiceRepository s, InputFieldRepository f) {
        this.billers = b; this.services = s; this.fields = f;
    }

    /** Active billers only: disabled ones are hidden from customers (FR-7). */
    public List<Biller> listActiveBillers() { return billers.findByActiveTrue(); }

    /** Active biller by id; throws 404 if missing or disabled (FR-7). */
    public Biller requireActiveById(UUID billerId) {
        return billers.findById(billerId)
                .filter(Biller::isActive)
                .orElseThrow(() -> new CatalogNotFoundException("Biller not found: " + billerId));
    }

    /** Used by BillerAdapterFactory: ELECTROCO / AQUACO / TOPUPNET. Empty if unknown or disabled. */
    public Optional<Biller> findActiveByCode(String code) {
        return billers.findByCode(code).filter(Biller::isActive);
    }

    public List<BillerService> servicesOf(UUID billerId) {
        return services.findByBillerIdAndActiveTrue(billerId);
    }

    public List<InputField> requiredFieldsOf(UUID serviceId) { return fields.findByServiceId(serviceId); }
}
