package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.trust.TrustSlip;
import com.jagsits.financial.planning.trust.TrustSlipPart;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A pay received by another than the employee who earned it (a salary owed at the death, passed on to an heir) is the
 * heir's receipt, but its CPP deducted is the employee's (CPP s. 8(1)): claimed on their return. A trust's dividends
 * are the year's T1's as its return designates them (s. 104(19)(a)(i), (13)(a)).
 */
class YearIncomeTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final TrustId TRUST = TrustId.of("trust");

    @Test
    void aPayReceivedByAnHeirIsDeductedFromTheEmployee() {
        var flow = HouseholdFlow.Income.builder()
                .date(LocalDate.parse("2027-09-30"))
                .amount(Money.of("1881.00"))
                .toAccountId(AccountId.of("chequing"))
                .personId(SAM)
                .earnerId(ALEX)
                .gross(Money.of("2000"))
                .withheld(Money.ZERO)
                .deductions(TaxableAmounts.of(TaxCharacter.CPP_CONTRIBUTION, Money.of("119.00")))
                .origin(FlowOrigin.SCHEDULED)
                .character(TaxCharacter.NON_TAXABLE)
                .build();

        var year = YearIncome.of(List.of(flow));

        assertThat(year.deducted(ALEX, TaxCharacter.CPP_CONTRIBUTION)).isEqualTo(Money.of("119.00"));
        assertThat(year.deducted(SAM, TaxCharacter.CPP_CONTRIBUTION)).isEqualTo(Money.ZERO);
        assertThat(year.get(SAM, TaxCharacter.NON_TAXABLE)).isEqualTo(Money.of("2000"));
    }

    /**
     * Sam is paid $0.26 of eligible dividends, half of it split income, and $0.24 of other dividends on one slip, each
     * row at the cent: designated whole, nothing left in box 26.
     */
    @Test
    void aTrustsDividendsAreDesignatedWholeAtTheCent() {
        var part = TrustSlipPart.builder().individualWhoseDeathIsThatDeath(true).build();
        var year = YearIncome.of(List.of(
                trustDividend(TaxCharacter.TRUST_ELIGIBLE_DIVIDEND, "0.13", part),
                trustDividend(
                        TaxCharacter.TRUST_ELIGIBLE_DIVIDEND,
                        "0.13",
                        part.toBuilder().split(true).build()),
                trustDividend(TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND, "0.24", part)));

        var slip = year.t3Slips(SAM).get(PayerId.of(TRUST.value()));
        assertThat(slip.getEligibleDividends()).isEqualTo(Money.of("0.26"));
        assertThat(slip.getNonEligibleDividends()).isEqualTo(Money.of("0.24"));
        assertThat(year.eligibleDividends(SAM)).isEqualTo(Money.of("0.26"));
        assertThat(year.nonEligibleDividends(SAM)).isEqualTo(Money.of("0.24"));
        assertThat(year.otherIncome(SAM)).isEqualTo(Money.ZERO);
        assertThat(year.splitNotDesignated(SAM)).isEqualTo(SplitDividends.of(Money.ZERO, Money.ZERO, Money.ZERO));
    }

    /**
     * A fill's trial adds $0.01 of eligible dividends to that slip: the trial's T1 gains it on the slip, as designated,
     * the T1 filed with the trial's payout.
     */
    @Test
    void aTrialsTrustPayoutIsDesignatedWithWhatsBookedOnItsSlip() {
        var part = TrustSlipPart.builder().individualWhoseDeathIsThatDeath(true).build();
        var year = YearIncome.of(List.of(
                trustDividend(TaxCharacter.TRUST_ELIGIBLE_DIVIDEND, "0.13", part),
                trustDividend(
                        TaxCharacter.TRUST_ELIGIBLE_DIVIDEND,
                        "0.13",
                        part.toBuilder().split(true).build()),
                trustDividend(TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND, "0.24", part)));
        var trustId = PayerId.of(TRUST.value());

        var added = year.withTrustPayouts(
                SAM, trustId, Map.of(part, Dividends.of(DividendType.ELIGIBLE, Money.of("0.01"))));

        assertThat(added.lines().eligibleDividends()).isEqualTo(Money.of("0.01"));
        assertThat(added.lines().nonEligibleDividends()).isEqualTo(Money.ZERO);
        assertThat(added.lines().otherIncome()).isEqualTo(Money.ZERO);
        assertThat(added.t3Slips().get(trustId).getEligibleDividends()).isEqualTo(Money.of("0.01"));
        assertThat(added.splitIncome()).isEqualTo(SplitDividends.of(Money.ZERO, Money.ZERO, Money.ZERO));
    }

    /**
     * A trial's split payout of $0.02 of eligible dividends on that slip is split income on the trial's T1 as a booked
     * split row is (s. 104(19), s. 120.4(1) "split income" (a)(i)): all designated, so all of it eligible dividends.
     */
    @Test
    void aTrialsSplitTrustPayoutIsItsSplitIncome() {
        var part = TrustSlipPart.builder().individualWhoseDeathIsThatDeath(true).build();
        var split = part.toBuilder().split(true).build();
        var year = YearIncome.of(List.of(
                trustDividend(TaxCharacter.TRUST_ELIGIBLE_DIVIDEND, "0.13", part),
                trustDividend(TaxCharacter.TRUST_ELIGIBLE_DIVIDEND, "0.13", split),
                trustDividend(TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND, "0.24", part)));
        var trustId = PayerId.of(TRUST.value());

        var added = year.withTrustPayouts(
                SAM, trustId, Map.of(split, Dividends.of(DividendType.ELIGIBLE, Money.of("0.02"))));

        assertThat(added.lines().eligibleDividends()).isEqualTo(Money.of("0.02"));
        assertThat(added.splitIncome()).isEqualTo(SplitDividends.of(Money.of("0.02"), Money.ZERO, Money.ZERO));
    }

    /**
     * s. 74.4(2)(g) reaches the taxable dividends the designated person received that are their split income; through a
     * trust, those s. 104(19) deems received: the designated part. On the slip above, Sam's split row of $0.13 is half
     * the slip's $0.26 of eligible dividends, all of it designated: the row's designated part is the row.
     */
    @Test
    void ofASplitRowOnlyItsDesignatedPartIsATaxableDividendReceived() {
        var part = TrustSlipPart.builder().individualWhoseDeathIsThatDeath(true).build();
        var split = part.toBuilder().split(true).build();
        var year = YearIncome.of(List.of(
                trustDividend(TaxCharacter.TRUST_ELIGIBLE_DIVIDEND, "0.13", part),
                trustDividend(TaxCharacter.TRUST_ELIGIBLE_DIVIDEND, "0.13", split),
                trustDividend(TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND, "0.24", part)));
        var slip = TrustSlip.builder()
                .personId(SAM)
                .trustId(PayerId.of(TRUST.value()))
                .part(part)
                .build();

        var designated =
                year.trustPaid().get(slip).designatedOf(split, Dividends.of(DividendType.ELIGIBLE, Money.of("0.13")));

        assertThat(designated).isEqualTo(Dividends.of(DividendType.ELIGIBLE, Money.of("0.13")));
    }

    private static HouseholdFlow.Income trustDividend(TaxCharacter character, String amount, TrustSlipPart part) {
        return HouseholdFlow.Income.builder()
                .date(LocalDate.parse("2026-12-31"))
                .amount(Money.of(amount))
                .toAccountId(AccountId.of("chequing"))
                .personId(SAM)
                .gross(Money.of(amount))
                .withheld(Money.ZERO)
                .deductions(TaxableAmounts.NONE)
                .origin(FlowOrigin.SCHEDULED)
                .character(character)
                .trustId(TRUST)
                .trustSlipPart(part)
                .build();
    }
}
