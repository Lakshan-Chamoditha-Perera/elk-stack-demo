package com.abc.demo.logging;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

import java.util.regex.Pattern;

public class AccountMaskingConverter extends ClassicConverter {

    private static final Pattern SENSITIVE = Pattern.compile("(accountNumber=|cardNumber=)(\\d+)");

    @Override
    public String convert(ILoggingEvent event) {
        String msg = event.getFormattedMessage();
        if (!"true".equalsIgnoreCase(getContext().getProperty("MASK_ENABLED"))) {
            return msg;
        }
        return SENSITIVE.matcher(msg).replaceAll(m -> {
            String accountNumber = m.group(2);
            if (accountNumber.length() <= 4) {
                return m.group(1) + "*".repeat(accountNumber.length());
            }
            String masked = "*".repeat(accountNumber.length() - 4) + accountNumber.substring(accountNumber.length() - 4);
            return m.group(1) + masked;
        });
    }
}