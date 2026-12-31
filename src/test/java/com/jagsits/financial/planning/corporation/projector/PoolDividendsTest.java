package com.jagsits.financial.planning.corporation.projector;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.RdtohRecovery;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.funding.DividendCapacity;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collections;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * A class dividend out of the CDA pool pays in a year the account at the year's start (the owner's decision 2): the
 * year's additions arise on days the year's start can't know, and the next year's pays them. Each payment no more than
 * the account immediately before its day as the last run found it (s. 83(2)(a)).
 */
class PoolDividendsTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);

    /** OpCo pays its CDA to its holder quarterly, from March 1. */
    private static final String OPCO_JSON = """
            {"id": "opco", "name": "OpCo",
             "shareholders": [{"holderId": "alex", "holdings": [{"shareClassId": "common", "shares": 100}]}],
             "shareClasses": [{"id": "common", "_type": "COMMON"}],
             "dividends": [{"id": "cda", "name": "CDA", "shareClassId": "common",
               "amount": {"_type": "CAPITAL_DIVIDEND_ACCOUNT"}, "type": "CAPITAL", "frequency": "QUARTERLY",
               "starts": {"_type": "DATE", "date": "2026-03-01"},
               "ends": {"_type": "DATE", "date": "2099-12-31"}}]}""";

    @Test
    void theYearPaysTheAccountAtItsStartNotItsAdditions() {
        // $4,000 at the year's start; a gain adds $6,000 on May 15 (the last run's account then $10,000).
        var below = new TreeMap<LocalDate, Money>();
        below.put(LocalDate.parse("2026-05-15"), Money.of(-6000));
        var paid = PoolDividends.of(PoolDividends.Inputs.builder()
                        .corporation(opco())
                        .shareholders(Shareholders.of(List.of()))
                        .balances(balances(Money.of(4000), below))
                        .taxYear(TaxYear.calendar(YEAR))
                        .from(YEAR.atDay(1))
                        .to(LocalDate.MAX)
                        .eligibleElected(Collections.emptySortedMap())
                        .build())
                .toPeople();

        assertThat(paid)
                .extracting(CorporateSimulation.DividendToPerson::date, CorporateSimulation.DividendToPerson::amount)
                .containsExactly(
                        tuple(LocalDate.parse("2026-03-01"), Money.of(1000)),
                        tuple(LocalDate.parse("2026-06-01"), Money.of(1000)),
                        tuple(LocalDate.parse("2026-09-01"), Money.of(1000)),
                        tuple(LocalDate.parse("2026-12-01"), Money.of(1000)));
    }

    @Test
    void aPaymentIsNoMoreThanTheAccountBeforeItsDay() {
        // A loss takes $3,500 off the account on February 1: March's payment has $500, the later ones catch up as far
        // as the account lets them.
        var below = new TreeMap<LocalDate, Money>();
        below.put(LocalDate.parse("2026-02-01"), Money.of(3500));
        var paid = PoolDividends.of(PoolDividends.Inputs.builder()
                        .corporation(opco())
                        .shareholders(Shareholders.of(List.of()))
                        .balances(balances(Money.of(4000), below))
                        .taxYear(TaxYear.calendar(YEAR))
                        .from(YEAR.atDay(1))
                        .to(LocalDate.MAX)
                        .eligibleElected(Collections.emptySortedMap())
                        .build())
                .toPeople();

        assertThat(paid)
                .extracting(CorporateSimulation.DividendToPerson::date, CorporateSimulation.DividendToPerson::amount)
                .containsExactly(tuple(LocalDate.parse("2026-03-01"), Money.of(500)));
    }

    private static Corporation opco() {
        var opco = Json.mapper().readValue(OPCO_JSON, Corporation.class);
        // Alex as a person, as the plan's normalizing resolves a holder's id.
        return opco.toBuilder()
                .shareholders(List.of(opco.getShareholders().getFirst().withHolderId(PersonId.of("alex"))))
                .build();
    }

    private static DividendTranches.Balances balances(Money cda, SortedMap<LocalDate, Money> below) {
        return DividendTranches.Balances.builder()
                .assets(Money.of(1_000_000))
                .capital(DividendCapacity.Tranche.of(DividendType.CAPITAL, cda).withBelow(below))
                .grip(Money.ZERO)
                .recovery(RdtohRecovery.builder()
                        .eligible(Money.ZERO)
                        .nonEligible(Money.ZERO)
                        .build())
                .build();
    }
}
