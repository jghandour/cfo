package com.jagsits.financial.planning.corporation.model;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.association.AssociationRequest;
import com.jagsits.financial.corporate.association.AssociationTestUtils;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * s. 112(3.01) on a person's capital dividends: (a) with their s. 251(1) circle, (b) from the day they acquired the
 * shares, the plan's start where not given.
 */
class PersonsExcludedDividendsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final PersonId PAT = PersonId.of("pat");
    private static final LocalDate START = LocalDate.parse("2026-01-01");
    private static final LocalDate MARCH = LocalDate.parse("2026-03-01");
    private static final Rate SMALL_HOLDING_THRESHOLD = CapitalPropertyBeanConfig.capitalPropertyRules(
                    ReferenceDataTestUtils.of())
            .file()
            .getSmallHoldingThreshold();

    private final AssociationCalculator associationCalculator = AssociationTestUtils.calculator();

    @Test
    void leavesOutACapitalDividendOnASmallHoldingOwnedThroughoutTheYearBefore() {
        // Alex holds 4 of 100 shares, Pat (unrelated) the rest: 4% ≤ 5% when received ((a)).
        var excluded = excluded(holdings(4, 0, 96), false);

        assertThat(excluded.smallHolding(ALEX, MARCH)).isTrue();
        // Owned from the plan's start: throughout the 365 days before June 1, 2027, not before December 1, 2026 ((b)).
        assertThat(excluded.leftOut(ALEX, MARCH, LocalDate.parse("2027-06-01"))).isTrue();
        assertThat(excluded.leftOut(ALEX, MARCH, LocalDate.parse("2026-12-01"))).isFalse();
        // Pat holds 96%.
        assertThat(excluded.smallHolding(PAT, MARCH)).isFalse();
    }

    @Test
    void countsTheSharesOfThoseNotDealingAtArmsLengthWithThePerson() {
        // Alex 4, Sam 2: apart 6% held by two unrelated persons, each small; married (s. 251(2)(a)(iii)), more than 5%.
        assertThat(excluded(holdings(4, 2, 94), false).smallHolding(ALEX, MARCH))
                .isTrue();
        var married = excluded(holdings(4, 2, 94), true);
        assertThat(married.smallHolding(ALEX, MARCH)).isFalse();
        assertThat(married.leftOut(ALEX, MARCH, LocalDate.parse("2027-06-01"))).isFalse();
    }

    /**
     * Alex has held their 4 shares since 2010 (ownedSince): a disposition on March 1, 2026, in the plan's first 365
     * days, still finds them owned throughout the 365 days before it ((b)), so their capital dividends, those before
     * the plan among them ((a) read on the plan's holders at its start), are left out. Given as acquired on December 1,
     * 2025, they aren't: (b) holds only from December 1, 2026. Not given, the plan's start: from January 1, 2027.
     */
    @Test
    void readsTheDayTheHoldingWasAcquiredBeforeThePlan() {
        var since2010 = excluded(
                holdings(4, 0, 96).replace("\"shares\": 4,", "\"shares\": 4, \"ownedSince\": \"2010-05-01\","), false);
        assertThat(since2010.leftOut(ALEX, START, MARCH)).isTrue();
        assertThat(since2010.leftOutBefore(ALEX, MARCH)).isTrue();

        var recent = excluded(
                holdings(4, 0, 96).replace("\"shares\": 4,", "\"shares\": 4, \"ownedSince\": \"2025-12-01\","), false);
        assertThat(recent.leftOutBefore(ALEX, LocalDate.parse("2026-11-30"))).isFalse();
        assertThat(recent.leftOutBefore(ALEX, LocalDate.parse("2026-12-01"))).isTrue();

        var notGiven = excluded(holdings(4, 0, 96), false);
        assertThat(notGiven.leftOutBefore(ALEX, LocalDate.parse("2026-12-31"))).isFalse();
        assertThat(notGiven.leftOutBefore(ALEX, LocalDate.parse("2027-01-01"))).isTrue();
    }

    /**
     * Worked from the Act before the engine ran (2026-12-04): Alex holds 4 of OpCo's 100 shares, the family trust 2, Pat
     * (unrelated) 94; the trust's one beneficiary is HoldCo. Where Alex holds all of HoldCo, they're related (s.
     * 251(2)(b)(i)) and don't deal at arm's length (s. 251(1)(a)); HoldCo is beneficially interested in the trust (s.
     * 248(25)(a)), so the trust doesn't deal at arm's length with Alex ((b): "any person not dealing at arm's length
     * with the taxpayer would be beneficially interested in the trust"): Alex's circle holds 6%, more than 5%. Where Pat
     * holds HoldCo, Alex's 4% stands alone.
     */
    @Test
    void countsTheSharesOfATrustWhoseCorporateBeneficiaryDoesntDealAtArmsLengthWithThePerson() {
        var held = "[" + holder("alex", 4) + "," + holder("family-trust", 2) + "," + holder("pat", 94) + "]";
        var trust = AssociationRequest.Trust.builder()
                .id(TrustId.of("family-trust"))
                .beneficiaries(List.of(AssociationRequest.Trust.Beneficiary.builder()
                        .id(CorporationId.of("holdco"))
                        .discretionary(true)
                        .build()))
                .build();

        assertThat(excluded(held, false, List.of(trust), holdCo("alex")).smallHolding(ALEX, MARCH))
                .isFalse();
        assertThat(excluded(held, false, List.of(trust), holdCo("pat")).smallHolding(ALEX, MARCH))
                .isTrue();
    }

    private static Corporation holdCo(String holder) {
        return corporation("holdco", "[" + holder(holder, 100) + "]");
    }

    private static Corporation corporation(String id, String held) {
        var corporation = Json.mapper().readValue("""
                {
                  "id": "%s",
                  "name": "%s",
                  "shareClasses": [{"id": "common", "_type": "COMMON", "paidUpCapital": 100}],
                  "shareholders": %s
                }
                """.formatted(id, id, held), Corporation.class);
        return corporation.toBuilder()
                .shareholders(corporation.getShareholders().stream()
                        .map(s -> s.withHolderId(
                                s.getHolderId().value().equals("family-trust")
                                        ? TrustId.of("family-trust")
                                        : PersonId.of(s.getHolderId().value())))
                        .toList())
                .build();
    }

    private PersonsExcludedDividends excluded(String held, boolean married) {
        return excluded(held, married, List.of(), null);
    }

    private PersonsExcludedDividends excluded(
            String held, boolean married, List<AssociationRequest.Trust> trusts, @Nullable Corporation other) {
        var corporation = corporation("opco", held);
        var life = new ArrayList<LifeEvent>(List.of(birth(ALEX), birth(SAM), birth(PAT)));
        if (married) {
            life.add(LifeEvent.Union.builder()
                    .first(ALEX)
                    .second(SAM)
                    .date(LocalDate.parse("2010-06-01"))
                    .build());
        }
        var events = LifeEvents.of(life);
        var corporations = other == null ? List.of(corporation) : List.of(corporation, other);
        var shareholders = Shareholders.of(List.of(), corporations, events, SharesAtDeaths.NONE);
        var associations = Associations.of(Associations.Inputs.builder()
                .calculator(associationCalculator)
                .corporations(corporations)
                .events(events)
                .individuals(List.of(ALEX, SAM, PAT))
                .trusts(_ -> trusts)
                .shareholders(shareholders)
                .prescribedRateOn(_ -> Rate.ZERO)
                .opening(Year.of(2026))
                .build());
        return new PersonsExcludedDividends(
                corporation, associations, shareholders, events, START, SMALL_HOLDING_THRESHOLD);
    }

    private static String holdings(int alex, int sam, int pat) {
        var holders = new ArrayList<String>();
        holders.add(holder("alex", alex));
        if (sam > 0) {
            holders.add(holder("sam", sam));
        }
        holders.add(holder("pat", pat));
        return "[" + String.join(",", holders) + "]";
    }

    private static String holder(String id, int shares) {
        return """
                {"holderId": "%s", "holdings": [{"shareClassId": "common", "shares": %d, "adjustedCostBase": %d}]}
                """.formatted(id, shares, shares);
    }

    private static LifeEvent birth(PersonId id) {
        return LifeEvent.Birth.builder()
                .personId(id)
                .parents(List.of())
                .date(LocalDate.parse("1970-01-01"))
                .build();
    }
}
