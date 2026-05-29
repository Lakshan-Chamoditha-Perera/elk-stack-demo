package com.abc.demo.logging;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

import java.util.regex.Pattern;

public class AccountMaskingConverter extends ClassicConverter {

    // Groups: (1) field label+equals  (2) optional opening quote  (3) digits  (4) optional closing quote
    // Handles both  accountNumber=4001123456789010  and  accountNumber='4001123456789010'
    private static final Pattern SENSITIVE = Pattern.compile("(accountNumber=|cardNumber=)('?)(\\d+)('?)");

    @Override
    public String convert(ILoggingEvent event) {
        String msg = event.getFormattedMessage();
        if (!"true".equalsIgnoreCase(getContext().getProperty("MASK_ENABLED"))) {
            return msg;
        }
        return SENSITIVE.matcher(msg).replaceAll(m -> {
            String num = m.group(3);
            String masked = num.length() <= 4
                    ? "*".repeat(num.length())
                    : "*".repeat(num.length() - 4) + num.substring(num.length() - 4);
            return m.group(1) + m.group(2) + masked + m.group(4);
        });
    }
}