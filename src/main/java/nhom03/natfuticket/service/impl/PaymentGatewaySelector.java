package nhom03.natfuticket.service.impl;

import nhom03.natfuticket.service.PaymentGateway;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Component
public class PaymentGatewaySelector {
    private final List<PaymentGateway> gateways;

    public PaymentGatewaySelector(List<PaymentGateway> gateways) {
        this.gateways = List.copyOf(gateways);
    }

    public PaymentGateway select(String provider) {
        return gateways.stream()
                .filter(g -> g.provider().equals(provider))
                .findFirst()
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.BAD_REQUEST,
                                        "Phương thức thanh toán chưa được hỗ trợ."));
    }
}
