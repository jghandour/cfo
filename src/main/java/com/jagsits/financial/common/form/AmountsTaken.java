package com.jagsits.financial.common.form;

import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.List;
import org.apache.commons.lang3.Strings;
import tools.jackson.core.TokenStreamContext;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ObjectReader;

/**
 * The amounts a read request moved to their lines' precision ({@link FormMoneyDeserializer}), kept as warnings in the
 * read's own context, to add to the response's ({@link Warned}). A read that isn't given a list to fill (a plan file, a
 * test) records nothing.
 */
public final class AmountsTaken {

    public static final String CODE = "AMOUNT_TAKEN_AT_FORM_PRECISION";

    private static final String MESSAGE =
            "The amount was typed with more precision than its form's line has; it was taken as the form has it"
                    + " written: to the nearest cent or dollar, half up.";

    private static final Object KEY = AmountsTaken.class;

    private AmountsTaken() {}

    /** The reader that records into {@code into}. */
    public static ObjectReader recording(ObjectReader reader, List<Warning> into) {
        return reader.withAttribute(KEY, into);
    }

    @SuppressWarnings("unchecked") // only recording() sets it, to a list of Warning
    static void record(DeserializationContext context, String path, BigDecimal typed, BigDecimal taken) {
        if (context.getAttribute(KEY) instanceof List<?> into) {
            ((List<Warning>) into)
                    .add(Warning.builder()
                            .code(CODE)
                            .about(List.of())
                            .message(MESSAGE)
                            .path(path)
                            .typed(typed.stripTrailingZeros())
                            .taken(taken.stripTrailingZeros())
                            .build());
        }
    }

    /**
     * The field path of the value being read, as the 400s name it ({@code accounts[1].amount}, a map's key a name,
     * {@code donations.2025}): from the read's context, an array's index or else an object's current name, so a value
     * read from a buffer (a polymorphic type's, its type given after it) is named where it stands in the request.
     */
    static String path(TokenStreamContext context) {
        var segments = new ArrayDeque<String>();
        for (var c = context; c != null && !c.inRoot(); c = c.getParent()) {
            if (c.inArray()) {
                segments.push("[" + c.getCurrentIndex() + "]");
            } else if (c.currentName() != null) {
                segments.push("." + c.currentName());
            }
        }
        return Strings.CS.removeStart(String.join("", segments), ".");
    }

    /**
     * The response with {@code taken} among its warnings; as it is for none. A body that can't carry them fails rather
     * than lose them: every endpoint's response and every tool's result is {@link Warned} (ConventionRulesTest checks
     * the endpoints').
     */
    public static Object withWarnings(Object body, List<Warning> taken) {
        if (taken.isEmpty()) {
            return body;
        }
        if (!(body instanceof Warned<?> response)) {
            throw new IllegalStateException(
                    body.getClass().getName() + " can't carry the amounts taken at their lines' precision: " + taken);
        }
        return response.withAmountsTaken(taken);
    }
}
