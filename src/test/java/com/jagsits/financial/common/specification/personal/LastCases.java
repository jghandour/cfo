package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * The figures of the cases last asked on this thread, each worked once: every rule of a return reads its total income,
 * its net income, its taxable income and its federal lines of the same case, each a function of the case alone, and
 * working each anew at every read was most of the model's time (docs/performance.md, The checks). Held by
 * the case's identity, never compared (a case's equality reads its every field), and only the last few: a figure of a
 * case no longer held is worked again, the same.
 */
final class LastCases {

    /** A figure that is a function of the case alone. */
    enum Figure {
        TOTAL_INCOME,
        SELF_EMPLOYED_CONTRIBUTIONS_DEDUCTION,
        ADJUSTED_INCOME,
        SOCIAL_BENEFITS_REPAYMENT,
        NET_INCOME,
        TAXABLE_INCOME
    }

    /** Enough for a couple's two returns and a variant of each asked in turn. */
    private static final int HELD = 4;

    private static final ThreadLocal<Held> LAST = ThreadLocal.withInitial(Held::new);

    private static final class Held {
        final @Nullable Figures[] cases = new Figures[HELD];
        int next;
    }

    @lombok.RequiredArgsConstructor
    private static final class Figures {
        final PersonalTaxCase c;
        final Map<Figure, BigDecimal> amounts = new EnumMap<>(Figure.class);

        @Nullable
        Map<String, String> federalLines;
    }

    private LastCases() {}

    static BigDecimal amount(PersonalTaxCase c, Figure figure, Function<PersonalTaxCase, BigDecimal> work) {
        var figures = of(c);
        BigDecimal known = figures.amounts.get(figure);
        if (known == null) {
            // Kept with its own case, whichever cases the work asked of meanwhile.
            known = work.apply(c);
            figures.amounts.put(figure, known);
        }
        return known;
    }

    /** The case's regular federal lines (FederalTaxModel), not to be written to. */
    static Map<String, String> federalLines(PersonalTaxCase c, Function<PersonalTaxCase, Map<String, String>> work) {
        var figures = of(c);
        var known = figures.federalLines;
        if (known == null) {
            known = Collections.unmodifiableMap(work.apply(c));
            figures.federalLines = known;
        }
        return known;
    }

    // The same case, not an equal one: comparing a case's every field would cost what its figures do.
    @SuppressWarnings("ReferenceEquality")
    private static Figures of(PersonalTaxCase c) {
        var held = LAST.get();
        for (var figures : held.cases) {
            if (figures != null && figures.c == c) {
                return figures;
            }
        }
        var figures = new Figures(c);
        held.cases[held.next] = figures;
        held.next = (held.next + 1) % HELD;
        return figures;
    }
}
