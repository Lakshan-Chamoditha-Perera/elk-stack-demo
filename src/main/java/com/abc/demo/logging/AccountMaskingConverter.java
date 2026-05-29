package com.abc.demo.logging;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;

/**
 * Logback pattern converter that masks sensitive field values in console log output.
 *
 * <p>Registered in {@code logback-spring.xml} as the custom conversion word {@code %maskedMsg}:
 * <pre>
 *     &lt;conversionRule conversionWord="maskedMsg"
 *                     converterClass="com.abc.demo.logging.AccountMaskingConverter"/&gt;
 * </pre>
 * Any appender pattern that uses {@code %maskedMsg} instead of {@code %msg} will have
 * sensitive fields masked before the line is written.
 *
 * <h3>Masking toggle</h3>
 * Masking is controlled by the {@code MASK_ENABLED} property in the Logback context,
 * which is bound to {@code logging.mask.enabled} in {@code application.properties}:
 * <ul>
 *   <li>{@code logging.mask.enabled=true}  — sensitive values are masked (default)</li>
 *   <li>{@code logging.mask.enabled=false} — raw values are printed (local debug mode)</li>
 * </ul>
 *
 * <h3>Masking logic</h3>
 * All masking rules are centralised in {@link SensitiveDataMasker}.
 * To add a new sensitive field, update that class — this converter needs no changes.
 *
 * <h3>Scope</h3>
 * This converter only applies to pattern-based appenders (e.g. {@code CONSOLE}).
 * JSON appenders (Logstash) are handled separately by {@link MaskingMessageJsonProvider}.
 */
public class AccountMaskingConverter extends ClassicConverter {

    /**
     * Called by Logback once per log event when evaluating the {@code %maskedMsg} token.
     *
     * @param event the current log event
     * @return the formatted message, with sensitive values masked if {@code MASK_ENABLED=true}
     */
    @Override
    public String convert(ILoggingEvent event) {
        String msg = event.getFormattedMessage();
        if (!"true".equalsIgnoreCase(getContext().getProperty("MASK_ENABLED"))) {
            return msg;
        }
        return SensitiveDataMasker.mask(msg);
    }
}
