package nhom03.natfuticket.config;

import lombok.Getter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Getter
@Configuration
public class SePayConfig {
    @Value("${SEPAY_API_BASE_URL}")
    private String apiBaseUrl;

    @Value("${SEPAY_API_TOKEN}")
    private String apiToken;

    @Value("${SEPAY_WEBHOOK_SECRET}")
    private String webhookSecret;

    @Value("${SEPAY_BANK_ACCOUNT_ID}")
    private String bankAccountId;

    @Value("${SEPAY_ACCOUNT_NUMBER}")
    private String accountNumber;

    @Value("${SEPAY_BANK_NAME}")
    private String bankName;

    @Value("${SEPAY_ACCOUNT_NAME}")
    private String accountName;

    @Value("${SEPAY_PAYMENT_CODE_PREFIX}")
    private String paymentCodePrefix;

    @Value("${SEPAY_DEMO_BUYER_BANK_ACCOUNT_ID}")
    private String buyerBankAccountId;

    @Value("${SEPAY_DEMO_BUYER_ACCOUNT_NUMBER}")
    private String buyerAccountNumber;

    @Value("${FRONTEND_URL}")
    private String frontendUrl;

    @Bean
    public RestClient sePayClient() {
        if (!"https://userapi-sandbox.sepay.vn/v2".equals(apiBaseUrl.replaceAll("/+$", "")))
            throw new IllegalStateException("Demo chỉ sử dụng SePay Sandbox.");
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(5000);
        factory.setReadTimeout(7000);
        return RestClient.builder()
                .baseUrl(apiBaseUrl)
                .requestFactory(factory)
                .defaultHeader("Authorization", "Bearer " + apiToken)
                .defaultHeader("User-Agent", "NATFU-Ticket/1.0")
                .defaultHeader("Accept", "application/json")
                .build();
    }
}
