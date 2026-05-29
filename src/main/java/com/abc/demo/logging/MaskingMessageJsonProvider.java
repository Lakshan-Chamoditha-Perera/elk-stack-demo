package com.abc.demo.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import com.fasterxml.jackson.core.JsonGenerator;
import net.logstash.logback.composite.JsonWritingUtils;
import net.logstash.logback.composite.loggingevent.MessageJsonProvider;

import java.io.IOException;

/**
 * Custom Logstash JSON message provider that masks sensitive field values
 * before they are written into the JSON log event sent to Logstash.
 *
 * <p>{@code LogstashEncoder} serialises log events directly from the raw
 * {@link ILoggingEvent} — it bypasses Logback's {@code PatternLayout} entirely,
 * so the {@code %maskedMsg} converter ({@link AccountMaskingConverter}) never runs
 * for JSON appenders. This class fills that gap by intercepting the {@code message}
 * field at the JSON-writing stage.
 *
 * <h3>Registration in logback-spring.xml</h3>
 * Plugged into the {@code LOGSTASH} appender via {@code LoggingEventCompositeJsonEncoder}
 * in place of the default {@code <message/>} provider:
 * <pre>
 *     &lt;encoder class="net.logstash.logback.encoder.LoggingEventCompositeJsonEncoder"&gt;
 *         &lt;providers&gt;
 *             ...
 *             &lt;message class="com.abc.demo.logging.MaskingMessageJsonProvider"/&gt;
 *             ...
 *         &lt;/providers&gt;
 *     &lt;/encoder&gt;
 * </pre>
 *
 * <h3>Masking toggle</h3>
 * Reads the {@code MASK_ENABLED} property from the Logback context, bound to
 * {@code logging.mask.enabled} in {@code application.properties}:
 * <ul>
 *   <li>{@code true}  — sensitive values are masked before the JSON field is written</li>
 *   <li>{@code false} — the raw message is written as-is (local debug mode)</li>
 * </ul>
 *
 * <h3>Masking logic</h3>
 * All masking rules are centralised in {@link SensitiveDataMasker}.
 * To add a new sensitive field, update that class — this provider needs no changes.
 */
public class MaskingMessageJsonProvider extends MessageJsonProvider {

    /**
     * Writes the {@code message} field to the JSON output.
     * If masking is enabled, sensitive values are replaced before writing.
     *
     * @param generator the Jackson {@link JsonGenerator} writing the JSON event
     * @param event     the current log event
     * @throws IOException if the JSON generator encounters a write error
     */
    @Override
    public void writeTo(JsonGenerator generator, ILoggingEvent event) throws IOException {
        String msg = event.getFormattedMessage();

        if ("true".equalsIgnoreCase(getContext().getProperty("MASK_ENABLED"))) {
            msg = SensitiveDataMasker.mask(msg);
        }

        JsonWritingUtils.writeStringField(generator, getFieldName(), msg);
    }
}
