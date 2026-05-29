package com.abc.demo.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import com.fasterxml.jackson.core.JsonGenerator;
import net.logstash.logback.composite.JsonWritingUtils;
import net.logstash.logback.composite.loggingevent.MessageJsonProvider;

import java.io.IOException;
import java.util.regex.Pattern;

public class MaskingMessageJsonProvider extends MessageJsonProvider {

    // Groups: (1) field label+equals  (2) optional opening quote  (3) digits  (4) optional closing quote
    // Handles both  accountNumber=4001123456789010  and  accountNumber='4001123456789010'
    private static final Pattern SENSITIVE = Pattern.compile("(accountNumber=|cardNumber=)('?)(\\d+)('?)");

    @Override
    public void writeTo(JsonGenerator generator, ILoggingEvent event) throws IOException {
        String msg = event.getFormattedMessage();

        if ("true".equalsIgnoreCase(getContext().getProperty("MASK_ENABLED"))) {
            msg = SENSITIVE.matcher(msg).replaceAll(m -> {
                String num = m.group(3);
                String masked = num.length() <= 4
                        ? "*".repeat(num.length())
                        : "*".repeat(num.length() - 4) + num.substring(num.length() - 4);
                return m.group(1) + m.group(2) + masked + m.group(4);
            });
        }

        JsonWritingUtils.writeStringField(generator, getFieldName(), msg);
    }
}
