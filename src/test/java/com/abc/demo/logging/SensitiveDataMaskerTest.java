package com.abc.demo.logging;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SensitiveDataMaskerTest {

    // --- Positive: sensitive fields are masked ---

    @Test
    void mask_accountNumber_masksAllButLastFourDigits() {
        assertEquals(
            "accountNumber=************9010",
            SensitiveDataMasker.mask("accountNumber=4001123456789010")
        );
    }

    @Test
    void mask_cardNumber_masksAllButLastFourDigits() {
        assertEquals(
            "cardNumber=************1001",
            SensitiveDataMasker.mask("cardNumber=4111111111111001")
        );
    }

    @Test
    void mask_bothSensitiveFieldsInSameMessage_masksEach() {
        String input  = "accountNumber=4001123456789010, cardNumber=4111111111111001";
        String expect = "accountNumber=************9010, cardNumber=************1001";
        assertEquals(expect, SensitiveDataMasker.mask(input));
    }

    @Test
    void mask_quotedFormat_fromCustomerDtoToString_masksCorrectly() {
        assertEquals(
            "accountNumber='************9010'",
            SensitiveDataMasker.mask("accountNumber='4001123456789010'")
        );
    }

    @Test
    void mask_valueExactlyFourDigits_allDigitsMasked() {
        assertEquals("accountNumber=****", SensitiveDataMasker.mask("accountNumber=1234"));
    }

    @Test
    void mask_valueShorterThanFourDigits_allDigitsMasked() {
        assertEquals("accountNumber=***", SensitiveDataMasker.mask("accountNumber=123"));
    }

    @Test
    void mask_singleDigitValue_masked() {
        assertEquals("cardNumber=*", SensitiveDataMasker.mask("cardNumber=9"));
    }

    @Test
    void mask_sensitiveFieldEmbeddedInLargerMessage_masksOnlyThatValue() {
        String result = SensitiveDataMasker.mask(
            "user id=5, accountNumber=1234567890123456, role=ADMIN"
        );
        assertEquals("user id=5, accountNumber=************3456, role=ADMIN", result);
    }

    // --- Positive: non-sensitive messages pass through unchanged ---

    @Test
    void mask_noSensitiveFields_returnsMessageUnchanged() {
        String msg = "name=Alice, email=alice@example.com";
        assertEquals(msg, SensitiveDataMasker.mask(msg));
    }

    @Test
    void mask_emptyMessage_returnsEmpty() {
        assertEquals("", SensitiveDataMasker.mask(""));
    }

    // --- Negative: masking does NOT apply ---

    @Test
    void mask_nonNumericValue_notMasked() {
        String input = "accountNumber=ABCDEFGHIJKLMNOP";
        assertEquals(input, SensitiveDataMasker.mask(input));
    }

    @Test
    void mask_unknownFieldName_notMasked() {
        String input = "pinNumber=123456789012";
        assertEquals(input, SensitiveDataMasker.mask(input));
    }
}
