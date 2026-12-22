package nhom03.natfuticket.service.impl;

import static org.junit.jupiter.api.Assertions.*;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

import nhom03.natfuticket.dto.request.AdminSettingsRequest;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

class AdminSettingsValidationTest {
    private static final ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
    private final Validator validator = factory.getValidator();

    @AfterAll
    static void closeFactory() {
        factory.close();
    }

    @ParameterizedTest
    @CsvSource({"5,1,0,0", "60,20,30,720", "15,5,5.55,12"})
    void acceptsInclusiveBounds(int minutes, int tickets, BigDecimal fee, int hours) {
        var request =
                new AdminSettingsRequest(
                        1L,
                        minutes,
                        tickets,
                        fee,
                        true,
                        hours,
                        "NATFU",
                        "test@example.org",
                        "0123456789",
                        false,
                        "review");
        assertTrue(validator.validate(request).isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
        "4,5,1,10,ticketHoldMinutes",
        "61,5,1,10,ticketHoldMinutes",
        "10,0,1,10,maxTicketsPerOrder",
        "10,21,1,10,maxTicketsPerOrder",
        "10,5,-0.01,10,platformFeePercent",
        "10,5,30.01,10,platformFeePercent",
        "10,5,2.333,10,platformFeePercent",
        "10,5,1,-1,refundDeadlineHours",
        "10,5,1,721,refundDeadlineHours"
    })
    void rejectsInvalidSetting(int minutes, int tickets, BigDecimal fee, int hours, String field) {
        var request =
                new AdminSettingsRequest(
                        1L,
                        minutes,
                        tickets,
                        fee,
                        true,
                        hours,
                        "NATFU",
                        "test@example.org",
                        "0123456789",
                        false,
                        "review");
        assertEquals(
                java.util.Set.of(field),
                validator.validate(request).stream()
                        .map(v -> v.getPropertyPath().toString())
                        .collect(java.util.stream.Collectors.toSet()));
    }

    @Test
    void requiresValidSupportEmail() {
        assertFalse(
                validator
                        .validateValue(AdminSettingsRequest.class, "supportEmail", "invalid")
                        .isEmpty());
    }
}
