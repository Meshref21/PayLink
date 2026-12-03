package com.paylink.biller.electroco;

import com.paylink.biller.BillerAdapter;
import com.paylink.biller.BillerRequest;
import com.paylink.biller.BillerResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component("ELECTROCO")
public class ElectroCoAdapter implements BillerAdapter {

    public ElectroCoAdapter(RestClient.Builder builder) {
    }

    @Override
    public BillerResponse inquire(BillerRequest request) {
        return null;
    }

    @Override
    public BillerResponse pay(BillerRequest request) {
        return null;
    }

    @Override
    public BillerResponse queryStatus(String reference) {
        return null;
    }
}
