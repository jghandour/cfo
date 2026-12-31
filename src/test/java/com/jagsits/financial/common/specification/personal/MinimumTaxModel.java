package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minimum tax, ITA s. 127.5 to 127.531 as stored, T691 2025 (forms/t691-2025.txt) for the lines: the adjusted taxable
 * income (Part 1 line 93), the minimum amount and the basic minimum tax credit. The special foreign tax credit
 * (s. 127.54) and the carryover (s. 120.2) are FederalTaxModel's. Of para. (j)'s deductions the cases have moving
 * expenses (s. 62), the disability supports deduction (s. 64), the enhanced CPP contributions, the employment expenses,
 * union dues (s. 8(1)(i), {@code unionDues} on {@code PersonalTaxRequest}), and the child care deduction. Para. (b) limits
 * a rental loss's capital cost allowance and carrying charges; the request gives the rental income net (line 12600), so
 * a loss is taken as none of them.
 */
public final class MinimumTaxModel {

    private MinimumTaxModel() {}

    private static BigDecimal exemption(PersonalTaxCase c) {
        int bracketIndex = PersonalReferenceData.federal(c.year()).minimumTaxExemptionBracket() - 1;
        return PersonalReferenceData.federalBracket(c, bracketIndex);
    }

    public static Map<String, String> lines(PersonalTaxCase c, BigDecimal credits) {
        BigDecimal adjusted = adjustedTaxableIncome(c);
        var lines = new LinkedHashMap<String, String>();
        lines.put("T691.Part 1 line 93", PersonalTaxModel.cents(adjusted));
        lines.put(
                "T691.Part 1 line 95",
                PersonalTaxModel.cents(adjusted.subtract(exemption(c)).max(BigDecimal.ZERO)));
        lines.put("T691.Part 1 line 97", PersonalTaxModel.cents(grossMinimumAmount(c)));
        lines.put("T691.Part 1 line 98", PersonalTaxModel.cents(basicMinimumTaxCredit(credits)));
        lines.put("T691.Part 1 line 99", PersonalTaxModel.cents(giftsCredit(c)));
        if (c.finalReturn() && !appliesCarryover(c)) {
            // s. 127.55(c): no minimum tax in the year of death; Part 1 is worked there only for line 40427's carryover
            // (s. 120.2(1)(b)(ii) reads s. 127.51's amount, T691 Part 8 line 10), else its lines are nil.
            for (String part : new String[] {"95", "97", "98", "99"}) {
                lines.put("T691.Part 1 line " + part, PersonalTaxModel.cents(BigDecimal.ZERO));
            }
        }
        return lines;
    }

    /**
     * s. 127.52(1) and Form T691 Part 1 lines 1 to 93: starts from line 1 (taxable income BEFORE flooring lines 23400,
     * 23600 and 26000 at zero), recomputes s. 3(b) at 1/1 on regular gains/losses (para. (d)) plus 3/10 on gifted
     * securities for 2024 and later (para. (d.1), nil before 2024; netted with regular current-year losses under s.
     * 3(b)), adds 50% of disallowed deductions at line 78 (25200 non-capital losses claimed under para. (i)(i)(A), 21400
     * child care, 21500 disability supports, 21900 moving expenses, 22215 enhanced CPP, 22200 self-employed CPP (para.
     * (j)(iii), s. 60(e)), 22100 carrying charges, and
     * 22900 employment expenses other than commission employee expenses under para. (j)), rounded ONCE to the cent
     * half-up at line 80; subtracts regular dividend gross-up (para. (f), line 86) and floors and rounds at line 93.
     * Net capital losses claimed (line 25300, para. (i)(ii)) are already subtracted 100% inside line 1 even where past
     * net income (creating a s. 111(8) E(b) non-capital loss).
     */
    public static BigDecimal adjustedTaxableIncome(PersonalTaxCase c) {
        // (h): of line 25600, (iii) allows s. 110(1)(f)'s treaty-exempt share, not s. 110(1)(h)'s, which comes back.
        BigDecimal line1 =
                PersonalTaxModel.unflooredTaxableIncome(c).add(PersonalTaxModel.usSocialSecurityDeduction(c));
        var ref = PersonalReferenceData.federal(c.year());
        BigDecimal giftedGains = c.year() >= 2024
                ? c.giftedSecuritiesCapitalGains().multiply(ref.minimumTaxGiftedSecuritiesInclusionRate())
                : BigDecimal.ZERO;
        BigDecimal nonTaxableGains = PersonalTaxModel.totalCapitalGains(c)
                .add(giftedGains)
                .max(BigDecimal.ZERO)
                .subtract(PersonalTaxModel.taxableCapitalGains(c));
        BigDecimal dividendGrossUp = PersonalTaxModel.taxableDividends(c)
                .subtract(PersonalTaxModel.regularActualEligibleDividends(c))
                .subtract(PersonalTaxModel.regularActualNonEligibleDividends(c));
        BigDecimal line78 = PersonalTaxModel.nonCapitalLossesClaimed(c)
                .add(PersonalTaxModel.childCareDeduction(c))
                .add(c.disabilitySupportsDeduction())
                .add(c.movingExpenses())
                .add(c.enhancedCppContributions())
                .add(PersonalTaxModel.selfEmployedContributionsDeduction(c))
                .add(c.carryingCharges())
                .add(c.unionDues())
                .add(c.employmentExpenses().subtract(c.commissionEmployeeExpenses()));
        BigDecimal line80 = line(line78.multiply(ref.minimumTaxDeductionsDisallowedShare()));
        return line(
                line1.add(nonTaxableGains).subtract(dividendGrossUp).add(line80).max(BigDecimal.ZERO));
    }

    /** s. 127.51's A(B − C): T691 line 97, line 95 at line 96's rate. */
    public static BigDecimal grossMinimumAmount(PersonalTaxCase c) {
        return line(adjustedTaxableIncome(c)
                .subtract(exemption(c))
                .max(BigDecimal.ZERO)
                .multiply(PersonalReferenceData.federal(c.year()).minimumTaxRate()));
    }

    /**
     * s. 127.531(a): half the credits deducted under s. 118(1), (2), (3), (10), 118.01, 118.05, 118.5, 118.61 and 118.7 (the top-up isn't one).
     */
    public static BigDecimal basicMinimumTaxCredit(BigDecimal credits) {
        return line(credits.multiply(PersonalReferenceData.latestFederal().minimumTaxCreditsAllowedShare()));
    }

    /** s. 127.51, nil where D is the more (s. 127.5(a)'s "if any"); to the cent as T691 line 103 writes it. */
    public static BigDecimal minimumAmount(PersonalTaxCase c, BigDecimal credits) {
        return minimumAmount(c, credits, giftsCredit(c));
    }

    /** The same with the gifts' share of D, {@code giftsCredit}, as the return claims them. */
    public static BigDecimal minimumAmount(PersonalTaxCase c, BigDecimal credits, BigDecimal giftsCredit) {
        // s. 127.55(c): none in the year of death.
        if (c.finalReturn()) {
            return BigDecimal.ZERO;
        }
        return amount(c, credits, giftsCredit);
    }

    /** Whether line 40427 applies a carryover: some carried in and a claim of it, or none given (all of it). */
    static boolean appliesCarryover(PersonalTaxCase c) {
        return c.minimumTaxCarryover().signum() > 0
                && PersonalTaxModel.claimOf(c.minimumTaxCarryoverClaim(), c.minimumTaxCarryover())
                                .signum()
                        > 0;
    }

    /**
     * s. 127.51's minimum amount as s. 120.2(1)(b)(ii) reads it: in the year of death too, s. 127.55(c) switching off s.
     * 127.5 alone ("Section 127.5 does not apply"), not s. 127.51, so the carryover is deducted down to it there as in
     * any year.
     */
    public static BigDecimal carryoverFloor(PersonalTaxCase c, BigDecimal credits, BigDecimal giftsCredit) {
        return amount(c, credits, giftsCredit);
    }

    private static BigDecimal amount(PersonalTaxCase c, BigDecimal credits, BigDecimal giftsCredit) {
        return line(grossMinimumAmount(c)
                .subtract(basicMinimumTaxCredit(credits))
                .subtract(giftsCredit)
                .max(BigDecimal.ZERO));
    }

    /** s. 127.531(c): 4/5 of the s. 118.1 amount claimed. */
    public static BigDecimal giftsCredit(PersonalTaxCase c) {
        return giftsCredit(FederalTaxModel.donationCredit(c, FederalTaxModel.giftsClaimed(c)));
    }

    /** 4/5 of the gifts' credit {@code credit}. */
    public static BigDecimal giftsCredit(BigDecimal credit) {
        return line(credit.multiply(PersonalReferenceData.latestFederal().minimumTaxDonationCreditAllowedShare()));
    }

    private static BigDecimal line(BigDecimal amount) {
        return PersonalTaxModel.line(amount);
    }
}
