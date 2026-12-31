package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.corporate.CorporateTaxEngine;
import com.jagsits.financial.common.specification.corporate.CorporateTaxGroup;
import com.jagsits.financial.common.specification.corporate.CorporateTaxRequests;
import com.jagsits.financial.common.specification.corporate.SafeIncomeModel;
import com.jagsits.financial.common.specification.property.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.assertj.core.api.WithAssertions;

/**
 * The safe income account's properties (s. 55(2), (2.1)(c)), on the model and the engine: a recipient of the first
 * member's dividends from a member keeping the account ({@link CorporateTaxRequests#keepingSafeIncome}).
 */
class SafeIncomePropertiesTest implements WithAssertions {

    private static final int TRIES = 30;

    /** The account adds up: its closing the opening plus the year's additions less its reductions, on both. */
    @Property(tries = TRIES)
    void theClosingIsTheOpeningPlusAdditionsLessReductions(@ForAll("keeping") CorporateTaxGroup g) {
        var returns = g.fileWithPrecedingYears().returns();
        var adjusted =
                g.precedingYears().isEmpty() ? g : g.fileWithPrecedingYears().adjustedLossYear();
        var engine = CorporateTaxEngine.compare(g);
        Assume.that(!engine.getFirst().containsKey(CorporateTaxEngine.REFUSED));
        for (int i = 0; i < g.members().size(); i++) {
            for (var figures : List.of(adjusted.safeIncomeFigures(i, returns.get(i)), engine.get(i))) {
                if (!figures.containsKey(SafeIncomeModel.OPENING)) {
                    continue;
                }
                assertThat(amount(figures, SafeIncomeModel.CLOSING))
                        .isEqualByComparingTo(amount(figures, SafeIncomeModel.OPENING)
                                .add(amount(figures, SafeIncomeModel.ADDITIONS))
                                .subtract(amount(figures, SafeIncomeModel.REDUCTIONS)));
            }
        }
    }

    /**
     * More safe income on hand at the payer's year start is never a larger s. 55(2) gain for the recipient: its part of
     * the account is no smaller, so the dividend's excess over it no larger ((2.1)(c), (5)(f)).
     */
    @Property(tries = TRIES)
    void aLargerOpeningIsNeverALargerGain(@ForAll("keeping") CorporateTaxGroup g, @ForAll("more") BigDecimal more) {
        var larger = withMore(g, more);
        var engine = CorporateTaxEngine.compare(g).getFirst();
        var engineLarger = CorporateTaxEngine.compare(larger).getFirst();
        Assume.that(!engine.containsKey(CorporateTaxEngine.REFUSED)
                && !engineLarger.containsKey(CorporateTaxEngine.REFUSED));
        assertThat(amount(engineLarger, "ITA_55.2(c)")).isLessThanOrEqualTo(amount(engine, "ITA_55.2(c)"));
        assertThat(SafeIncomeModel.gain(larger.member(0))).isLessThanOrEqualTo(SafeIncomeModel.gain(g.member(0)));
    }

    /** The group with {@code more} on the opening of every member keeping the account. */
    private static CorporateTaxGroup withMore(CorporateTaxGroup g, BigDecimal more) {
        var members = new ArrayList<>(g.members());
        for (int i = 0; i < members.size(); i++) {
            var c = members.get(i);
            if (i != 0 && c.openingSafeIncome() != null) {
                members.set(
                        i,
                        c.toBuilder()
                                .openingSafeIncome(c.openingSafeIncome().add(more))
                                .build());
            }
        }
        return g.toBuilder().members(members).build();
    }

    private static BigDecimal amount(Map<String, String> figures, String key) {
        return new BigDecimal(Objects.requireNonNull(figures.get(key), key));
    }

    @Provide
    Arbitrary<CorporateTaxGroup> keeping() {
        return CorporateTaxRequests.keepingSafeIncome();
    }

    @Provide
    Arbitrary<BigDecimal> more() {
        return Arbitraries.bigDecimals()
                .between(new BigDecimal("0.01"), new BigDecimal("300000"))
                .ofScale(2);
    }
}
