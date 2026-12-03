package com.paylink.mockbillers.fault;

import com.paylink.mockbillers.electroco.ElectroCoBillStore;
import org.springframework.beans.factory.annotation.Autowired;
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

    @Autowired(required = false)
    private ElectroCoBillStore electroCoBillStore;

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
        if ("electroco".equals(biller)
                && request.mode() == FaultMode.HEALTHY
                && electroCoBillStore != null) {
            electroCoBillStore.reset();
        }
        return new FaultResponse(request.mode());
    }

    public record FaultRequest(FaultMode mode) {
    }

    public record FaultResponse(FaultMode mode) {
    }
}
