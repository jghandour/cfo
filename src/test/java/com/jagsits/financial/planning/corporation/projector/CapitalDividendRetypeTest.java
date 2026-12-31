package com.jagsits.financial.planning.corporation.projector;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.ExcessCapitalDividend;
import com.jagsits.financial.corporate.tax.Instalment;
import com.jagsits.financial.corporate.tax.InstalmentFrequency;
import com.jagsits.financial.corporate.tax.InstalmentSchedule;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.funding.Retyped;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * A round's return finding the household's capital dividends of a day past the CDA retypes them only where the run it
 * was worked from paid the tax its return requires: a run on other payments (the first round's estimated instalments)
 * sold another amount to pay them, so its gains, and the account they make, aren't the year's. The case found on the
 * spending benchmark: every quote ran with the payments the return settled, yet the first round's run, with the
 * estimate's, came out below them and its excess was retyped for good.
 */
class CapitalDividendRetypeTest implements WithAssertions {

    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final LocalDate MARCH_31 = LocalDate.parse("2026-03-31");
    private static final LocalDate APRIL = LocalDate.parse("2026-04-01");

    private static final String HOLDCO_JSON = """
            {"id": "holdco", "name": "HoldCo", "accounts": [
              {"id": "holdco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 1000,
               "annualReturnRate": 0, "minimumBalance": 0, "cashFlowAccount": true},
              {"id": "holdco-investments", "name": "Investments", "_type": "NON_REGISTERED", "holdings": {
                "_type": "LISTED", "trading": {"_type": "MOST_GAIN_FIRST"}, "investments": [
                  {"id": "stocks", "name": "Stocks", "balance": 50000, "adjustedCostBase": 10000,
                   "annualReturnRate": 0}]}}]}""";

    @Test
    void anExcessOnARunWithOtherTaxPaymentsThanItsReturnRequiresIsNotRetyped() {
        var year = year();
        // The first round ran with no instalments; its return requires $5,000 on March 31 and finds $100 of April's
        // capital dividend past the account.
        assertThat(year.settle(tax(Money.of(100)), List.of(), false)).isEqualTo(Money.of(5000));
        assertThat(year.retyped()).isEmpty();
        // Its run with them finds none past it: nothing to retype, the rounds settled.
        assertThat(year.settle(tax(Money.ZERO), List.of(), false)).isEqualTo(Money.ZERO);
        assertThat(year.retyped()).isEmpty();
    }

    @Test
    void anExcessOnTheRunItsReturnRequiresIsRetyped() {
        var year = year();
        year.settle(tax(Money.ZERO), List.of(), false);

        assertThat(year.settle(tax(Money.of(100)), List.of(), false)).isEqualTo(Money.of(100));
        assertThat(year.retyped()).singleElement().satisfies(part -> {
            assertThat(part.date()).isEqualTo(APRIL);
            assertThat(part.moved().nonEligible()).isEqualTo(Money.of(100));
        });
    }

    @Test
    void aPlanCorporationsPartAndATrustsAreRetypedWithTheTaxpayers() {
        // April's class dividend: $15,000 the taxpayers', $3,000 SubCo's and $2,000 a trust's.
        var year = year(
                capital(Money.of(15_000), null),
                capital(Money.of(3_000), CorporationId.of("subco")),
                capital(Money.of(2_000), TrustId.of("trust")));
        year.settle(tax(Money.ZERO), List.of(), false);

        year.settle(tax(Money.of(200)), List.of(), false);
        // Shared by the capital each was paid.
        assertThat(year.retyped())
                .extracting(Retyped::holderId, part -> part.moved().nonEligible())
                .containsExactly(
                        tuple(null, Money.of(150)),
                        tuple(CorporationId.of("subco"), Money.of(30)),
                        tuple(TrustId.of("trust"), Money.of(20)));
    }

    private static OpenCorporateYear year() {
        return year(capital(Money.of(20_000), null));
    }

    private static CorporateFlow.Dividend capital(Money amount, @Nullable PartyId recipient) {
        return CorporateFlow.Dividend.builder()
                .date(APRIL)
                .amount(amount)
                .corporationId(HOLDCO)
                .type(DividendType.CAPITAL)
                .recipientId(recipient)
                .origin(FlowOrigin.STRATEGY)
                .build();
    }

    private static OpenCorporateYear year(CorporateFlow... dividends) {
        var state = CorporateYearRuns.state(HOLDCO_JSON);
        var inputs = CorporateYearRuns.inputs(List.of(dividends));
        return new OpenCorporateYear(
                state,
                Json.mapper().readValue(HOLDCO_JSON, Corporation.class),
                inputs,
                TablesUsed.NONE,
                state.holdersReceiving(Map.of()),
                List.of(),
                null);
    }

    /** A return requiring a $5,000 instalment on March 31 and finding {@code past} of April's capital past the CDA. */
    private static CorporateTax tax(Money past) {
        var tax = mock(CorporateTax.class);
        var due = new DueDay(MARCH_31, MARCH_31);
        when(tax.payments())
                .thenReturn(InstalmentSchedule.builder()
                        .frequency(InstalmentFrequency.MONTHLY)
                        .federalBase(Money.ZERO)
                        .provincialBase(Money.ZERO)
                        .instalments(List.of(new Instalment(MARCH_31, MARCH_31, Money.of(5000))))
                        .balanceDue(due)
                        .dividendRefund(Money.ZERO)
                        .instalmentsPaid(Money.of(5000))
                        .totalCredits(Money.of(5000))
                        .balance(Money.ZERO)
                        .lastYearBalance(Money.ZERO)
                        .lastYearBalanceDue(due)
                        .build());
        when(tax.tables()).thenReturn(TablesUsed.NONE);
        when(tax.excessEligibleDividends()).thenReturn(Money.ZERO);
        when(tax.excessCapitalDividendsByDay())
                .thenReturn(
                        past.isPositive()
                                ? List.of(ExcessCapitalDividend.builder()
                                        .date(APRIL)
                                        .amount(past)
                                        .build())
                                : List.of());
        when(tax.netTax()).thenReturn(Money.ZERO);
        when(tax.partIII1Tax()).thenReturn(Money.ZERO);
        when(tax.partIIITax()).thenReturn(Money.ZERO);
        return tax;
    }
}
