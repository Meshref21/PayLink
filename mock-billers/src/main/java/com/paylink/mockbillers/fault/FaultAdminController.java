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
    public Object getFault(@PathVariable String biller) {
        return null;
    }

    @PutMapping("/{biller}")
    public Object setFault(@PathVariable String biller, @RequestBody Object body) {
        return null;
    }
}
