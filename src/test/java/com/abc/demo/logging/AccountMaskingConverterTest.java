package com.abc.demo.logging;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountMaskingConverterTest {

    @Mock
    private ILoggingEvent event;

    private AccountMaskingConverter converter;
    private LoggerContext context;

    @BeforeEach
    void setUp() {
        converter = new AccountMaskingConverter();
        context = new LoggerContext();
        converter.setContext(context);
    }

    // --- Positive: masking enabled ---

    @Test
    void convert_maskEnabled_masksSensitiveData() {
        context.putProperty("MASK_ENABLED", "true");
        when(event.getFormattedMessage()).thenReturn("accountNumber=4001123456789010");

        assertEquals("accountNumber=************9010", converter.convert(event));
    }

    @Test
    void convert_maskEnabledUpperCase_isCaseInsensitive() {
        context.putProperty("MASK_ENABLED", "TRUE");
        when(event.getFormattedMessage()).thenReturn("cardNumber=4111111111111001");

        assertEquals("cardNumber=************1001", converter.convert(event));
    }

    @Test
    void convert_maskEnabled_nonSensitiveMessage_returnsUnchanged() {
        context.putProperty("MASK_ENABLED", "true");
        String msg = "name=Alice, email=alice@example.com";
        when(event.getFormattedMessage()).thenReturn(msg);

        assertEquals(msg, converter.convert(event));
    }

    // --- Negative: masking disabled or absent ---

    @Test
    void convert_maskDisabled_returnsRawMessage() {
        context.putProperty("MASK_ENABLED", "false");
        when(event.getFormattedMessage()).thenReturn("accountNumber=4001123456789010");

        assertEquals("accountNumber=4001123456789010", converter.convert(event));
    }

    @Test
    void convert_maskPropertyAbsent_returnsRawMessage() {
        // MASK_ENABLED not set — context returns null
        when(event.getFormattedMessage()).thenReturn("accountNumber=4001123456789010");

        assertEquals("accountNumber=4001123456789010", converter.convert(event));
    }
}
