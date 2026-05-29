package com.abc.demo.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import com.fasterxml.jackson.core.JsonGenerator;
import net.logstash.logback.composite.JsonWritingUtils;
import net.logstash.logback.composite.loggingevent.MessageJsonProvider;

import java.io.IOException;
import java.util.regex.Pattern;

public class MaskingMessageJsonProvider extends MessageJsonProvider {

    private static final Pattern SENSITIVE = Pattern.compile("(accountNumber=|cardNumber=)(\\d+)");

    @Override
    public void writeTo(JsonGenerator generator, ILoggingEvent event) throws IOException {
        String msg = event.getFormattedMessage();

        if ("true".equalsIgnoreCase(getContext().getProperty("MASK_ENABLED"))) {
            msg = SENSITIVE.matcher(msg).replaceAll(m -> {
                String num = m.group(2);
                if (num.length() <= 4) return m.group(1) + "*".repeat(num.length());
                return m.group(1) + "*".repeat(num.length() - 4) + num.substring(num.length() - 4);
            });
        }

        JsonWritingUtils.writeStringField(generator, getFieldName(), msg);
    }
}
