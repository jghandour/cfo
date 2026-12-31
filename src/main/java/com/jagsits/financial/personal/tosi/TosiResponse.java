package com.jagsits.financial.personal.tosi;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.Engine;
import java.time.Year;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * Which of the dividends are excluded amounts and how much of each, and the split income left.
 *
 * @param specifiedIndividual resident in Canada at the year's end (or before their death in it) and, under 17, with a
 *     parent resident in it (s. 120.4(1) "specified individual"): else no split income, each dividend's exclusion none
 * @param dividends   in the request's order
 * @param splitIncome what no exclusion takes out, taxed on T1206 (s. 120.4(2)): its line 1, the dividends' part (line 3,
 *     other split income, isn't covered, so line 4's total is the same)
 */
@Builder(toBuilder = true)
public record TosiResponse(
        Engine engine,
        Year year,
        boolean specifiedIndividual,
        List<Dividend> dividends,

        @FormLine(
                form = Form.T1206,
                line = "68330",
                name = "Part of the taxable amount of dividends received from taxable Canadian corporations",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"split income\"", name = "Split income")
        Money splitIncome,

        List<Warning> warnings)
        implements Warned<TosiResponse> {

    @Override
    public TosiResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public static TosiResponseBuilder builder() {
        return new TosiResponseBuilder().warnings(List.of());
    }

    public TosiResponse {
        warnings = List.copyOf(warnings);
        requireNonNull(engine);
        requireNonNull(year);
        dividends = List.copyOf(dividends);
        requireNonNull(splitIncome);
    }

    /**
     * A dividend: how much of it is an excluded amount, and by which exclusion.
     *
     * @param excluded       all of it is an excluded amount, by an exclusion that applies: false where exclusion is
     *     null, a dividend of nil among them
     * @param excludedAmount the part that is: all of it, or a reasonable or safe harbour return's share
     * @param exclusion      the first that applies, in the order {@link Exclusion} lists them; null: none
     */
    @Builder(toBuilder = true)
    public record Dividend(
            CorporationId corporationId,

            @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"split income\"", name = "Split income")
            Money taxableAmount,

            boolean excluded,

            @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"excluded amount\"", name = "Excluded amounts")
            Money excludedAmount,

            @Nullable Exclusion exclusion) {

        public Dividend {
            requireNonNull(corporationId);
            requireNonNull(taxableAmount);
            requireNonNull(excludedAmount);
        }

        // A nullable component is read through its findX (docs/code.md); the response's readers are the JSON and MCP.
        @SuppressWarnings("unused")
        public Optional<Exclusion> findExclusion() {
            return Optional.ofNullable(exclusion);
        }
    }

    /** The provisions that make an amount an excluded amount (s. 120.4(1) "excluded amount", (1.1)(c)). */
    public enum Exclusion {
        /** (a): under 24 before the year, from property acquired on a parent's death (anyone's, for a student). */
        INHERITED_BEFORE_24,
        /** (e)(i): 17 or older before the year, not derived from a related business. */
        NOT_FROM_RELATED_BUSINESS,
        /** (e)(ii): 17 or older before the year, derived from an excluded business. */
        EXCLUDED_BUSINESS,
        /** (g)(i): 24 or older before the year, on excluded shares. */
        EXCLUDED_SHARES,
        /** (1.1)(c)(i): excluded for a spouse or common-law partner who attained 64 before the year. */
        SPOUSE_AGED_64,
        /** (1.1)(c)(ii): excluded for the spouse or common-law partner who died, in their last year. */
        DECEASED_SPOUSE,
        /** (f)(i): 17 to 24 before the year, up to the safe harbour capital return. */
        SAFE_HARBOUR_CAPITAL_RETURN,
        /** (f)(ii): 17 to 24 before the year, up to a reasonable return on arm's length capital. */
        REASONABLE_RETURN_ON_ARMS_LENGTH_CAPITAL,
        /** (g)(ii): 24 or older before the year, up to a reasonable return. */
        REASONABLE_RETURN
    }
}
