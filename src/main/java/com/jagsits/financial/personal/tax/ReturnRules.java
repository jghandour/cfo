package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * The rules a return applies to the claims of its own it leaves out, each by its policy: the losses of other years and
 * the minimum tax carryover, the gifts (a separate return of rights or things' too), the foreign tax credit, the province's own spouse or eligible dependant choice,
 * and a separate return of rights or things' own spouse amount or amount for an eligible dependant. Each reads the
 * return's room as it's filed, inside the household's other choices (each s. 20(12) deduction tried, each option of the
 * claims, each split), so the return applies it where it reads that room; {@link ElectingPersonalTaxEngine} sets them,
 * and the pure engine refuses a return leaving one of those claims out without them (docs/model/personal-tax.md,
 * How it works).
 */
@Builder(toBuilder = true)
public record ReturnRules(
        PersonalTaxPolicy.LossesClaimed losses,
        PersonalTaxPolicy.GiftsClaimed gifts,
        PersonalTaxPolicy.ForeignTaxCredit foreignTaxCredit,
        PersonalTaxPolicy.ProvincialChoice provincialChoice,
        PersonalTaxPolicy.SeparateReturnClaims separateReturnClaims) {

    static final String LOSSES = "T1 lines 25300, 25200 and 40427";
    static final String GIFTS = "Schedule 9 line 34000";
    /** The separate return's gifts (s. 70(2)): its refusal and its elections[] entry, the two names it joins. */
    static final String SEPARATE_RETURN_GIFTS = ElectingPersonalTaxCalculator.RIGHTS_OR_THINGS + ", " + GIFTS;

    static final String FOREIGN_TAX_CREDIT = "T1 line 40500";
    static final String PROVINCIAL_CHOICE = "the province's spouse or eligible dependant amount";
    static final String SEPARATE_RETURN_CLAIMS = "ITA s. 70(2)(c), the separate return's s. 118(1)(a) or (b)";

    /** Each election's default. */
    public static final ReturnRules DEFAULT = ReturnRules.builder()
            .losses(PersonalTaxPolicy.LossesClaimed.MOST_THE_YEAR_CAN_USE)
            .gifts(PersonalTaxPolicy.GiftsClaimed.LEAST_TAX)
            .foreignTaxCredit(PersonalTaxPolicy.ForeignTaxCredit.IN_FULL)
            .provincialChoice(PersonalTaxPolicy.ProvincialChoice.LARGEST_AMOUNTS_FIRST)
            .separateReturnClaims(PersonalTaxPolicy.SeparateReturnClaims.LEAST_TAX)
            .build();

    public ReturnRules {
        requireNonNull(losses);
        requireNonNull(gifts);
        requireNonNull(foreignTaxCredit);
        requireNonNull(provincialChoice);
        requireNonNull(separateReturnClaims);
    }

    /**
     * Checks a return leaving out the claim {@code election} names has its rules.
     *
     * @throws ElectionNotGiven where it has none: the pure engine given a return without an election it makes
     */
    static void require(@Nullable ReturnRules rules, String election) {
        if (rules == null) {
            throw new ElectionNotGiven(election);
        }
    }
}
