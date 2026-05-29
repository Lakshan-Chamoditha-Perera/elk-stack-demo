package com.abc.demo.logging;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Central utility for masking sensitive fields in log messages.
 *
 * <p>This is the single source of truth for all masking rules.
 * Both the console converter ({@link AccountMaskingConverter}) and the
 * Logstash JSON provider ({@link MaskingMessageJsonProvider}) delegate here,
 * so any change made in this class is automatically applied to every appender.
 *
 * <h3>Adding a new sensitive field</h3>
 * Add the field name to {@link #SENSITIVE_FIELDS} — nothing else needs to change:
 * <pre>
 *     private static final List&lt;String&gt; SENSITIVE_FIELDS = List.of(
 *             "accountNumber",
 *             "cardNumber",
 *             "pinNumber"   // new field
 *     );
 * </pre>
 *
 * <h3>Masking strategy</h3>
 * The last 4 digits are preserved; all preceding digits are replaced with {@code *}.
 * This follows the standard banking display convention (e.g. PCI-DSS partial masking).
 * <pre>
 *     4001123456789010  →  ************9010
 * </pre>
 * If the value is 4 digits or shorter, all digits are masked.
 *
 * <h3>Supported log formats</h3>
 * Handles both direct parameter logging and {@code toString()} output:
 * <pre>
 *     accountNumber=4001123456789010     (explicit log param)
 *     accountNumber='4001123456789010'   (CustomerDto.toString())
 * </pre>
 *
 * <h3>Limitations</h3>
 * Only numeric (digit-only) values are masked. Fields with non-numeric values
 * such as emails or names require a separate masking strategy.
 *
 * <h3>Performance</h3>
 * The regex {@link Pattern} is compiled once at class load from {@link #SENSITIVE_FIELDS}
 * and reused on every call, making this safe and efficient under high log volume.
 */
public class SensitiveDataMasker {

    /**
     * List of field names whose values must be masked in log output.
     * All fields listed here must carry numeric (digit-only) values.
     * To add a new sensitive field, append its name to this list.
     */
    private static final List<String> SENSITIVE_FIELDS = List.of(
            "accountNumber",
            "cardNumber"
    );

    /**
     * Compiled regex built once from {@link #SENSITIVE_FIELDS}.
     * Capture groups:
     * <ol>
     *   <li>Field label including {@code =}  — e.g. {@code accountNumber=}</li>
     *   <li>Optional opening single quote</li>
     *   <li>The digit sequence to be masked</li>
     *   <li>Optional closing single quote</li>
     * </ol>
     */
    private static final Pattern PATTERN = buildPattern(SENSITIVE_FIELDS);

    private SensitiveDataMasker() {}

    /**
     * Scans {@code message} for all registered sensitive fields and replaces
     * their digit values with {@code *}, preserving the last 4 digits.
     *
     * @param message the raw formatted log message
     * @return the message with all sensitive field values masked
     */
    public static String mask(String message) {
        return PATTERN.matcher(message).replaceAll(m -> {
            String num = m.group(3);
            String masked = num.length() <= 4
                    ? "*".repeat(num.length())
                    : "*".repeat(num.length() - 4) + num.substring(num.length() - 4);
            return m.group(1) + m.group(2) + masked + m.group(4);
        });
    }

    /**
     * Builds a single regex {@link Pattern} that matches any field in {@code fields}.
     * The resulting pattern handles both quoted and unquoted value formats.
     *
     * @param fields list of sensitive field names
     * @return compiled {@link Pattern} for masking
     */
    private static Pattern buildPattern(List<String> fields) {
        String joined = String.join("|", fields);
        return Pattern.compile("((?:" + joined + ")=)('?)(\\d+)('?)");
    }
}
