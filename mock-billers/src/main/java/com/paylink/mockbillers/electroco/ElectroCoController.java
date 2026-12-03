package com.paylink.mockbillers.electroco;

import com.paylink.mockbillers.electroco.dto.PaymentRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/electroco")
public class ElectroCoController {
    private final ElectroCoBillStore store;

    public ElectroCoController(ElectroCoBillStore store) {
        this.store = store;
    }

    @GetMapping("/bills/{meterNumber}")
    public Object getBill(@PathVariable String meterNumber) {
        return null;
    }

    @PostMapping("/payments")
    public Object pay(@RequestBody PaymentRequest request) {
        return null;
    }
}
