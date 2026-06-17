package com.abc.demo.logging;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.io.StringWriter;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MaskingMessageJsonProviderTest {

    @Mock
    private ILoggingEvent event;

    private MaskingMessageJsonProvider provider;
    private LoggerContext context;

    @BeforeEach
    void setUp() {
        provider = new MaskingMessageJsonProvider();
        context = new LoggerContext();
        provider.setContext(context);
        provider.start();
    }

    private String captureJson(String rawMessage) throws IOException {
        when(event.getFormattedMessage()).thenReturn(rawMessage);
        StringWriter sw = new StringWriter();
        try (JsonGenerator gen = new JsonFactory().createGenerator(sw)) {
            gen.writeStartObject();
            provider.writeTo(gen, event);
            gen.writeEndObject();
        }
        return sw.toString();
    }

    // --- Positive: masking enabled ---

    @Test
    void writeTo_maskEnabled_writesMaskedAccountNumber() throws IOException {
        context.putProperty("MASK_ENABLED", "true");

        String json = captureJson("accountNumber=4001123456789010");

        assertTrue(json.contains("************9010"), "last 4 digits should be preserved");
        assertFalse(json.contains("4001123456789010"), "full account number must not appear");
    }

    @Test
    void writeTo_maskEnabled_writesMaskedCardNumber() throws IOException {
        context.putProperty("MASK_ENABLED", "true");

        String json = captureJson("cardNumber=4111111111111001");

        assertTrue(json.contains("************1001"));
        assertFalse(json.contains("4111111111111001"));
    }

    @Test
    void writeTo_maskEnabledUpperCase_isCaseInsensitive() throws IOException {
        context.putProperty("MASK_ENABLED", "TRUE");

        String json = captureJson("accountNumber=4001123456789010");

        assertTrue(json.contains("************9010"));
    }

    // --- Negative: masking disabled or absent ---

    @Test
    void writeTo_maskDisabled_writesRawMessage() throws IOException {
        context.putProperty("MASK_ENABLED", "false");

        String json = captureJson("accountNumber=4001123456789010");

        assertTrue(json.contains("4001123456789010"));
    }

    @Test
    void writeTo_maskPropertyAbsent_writesRawMessage() throws IOException {
        // MASK_ENABLED not set — masking must not be applied
        String json = captureJson("cardNumber=4111111111111001");

        assertTrue(json.contains("4111111111111001"));
    }
}
