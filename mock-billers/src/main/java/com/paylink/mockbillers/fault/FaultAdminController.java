package com.paylink.mockbillers.fault;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/faults")
public class FaultAdminController {
    private final FaultInjector injector;

    public FaultAdminController(FaultInjector injector) {
        this.injector = injector;
    }

    @GetMapping("/{biller}")
    public FaultResponse getFault(@PathVariable String biller) {
        return new FaultResponse(injector.getMode(biller));
    }

    @PutMapping("/{biller}")
    public FaultResponse setFault(@PathVariable String biller,
            @RequestBody FaultRequest request) {
        injector.setMode(biller, request.mode());
        return new FaultResponse(request.mode());
    }

    public record FaultRequest(FaultMode mode) {
    }

    public record FaultResponse(FaultMode mode) {
    }
}
