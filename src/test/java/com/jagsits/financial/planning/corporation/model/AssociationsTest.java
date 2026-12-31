package com.jagsits.financial.planning.corporation.model;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.association.AssociationRequest;
import com.jagsits.financial.corporate.association.AssociationTestUtils;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.trust.Rollout;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/** The holders on a day a holder dies, and who deals at arm's length, worked from the Act before the engine ran. */
class AssociationsTest implements WithAssertions {

    private final AssociationCalculator calculator = AssociationTestUtils.calculator();

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId SAM = PersonId.of("sam");
    private static final TrustId TRUST = TrustId.of("family-trust");
    private static final CorporationId A = CorporationId.of("a");
    private static final LocalDate DAY = LocalDate.parse("2026-12-31");

    /**
     * A's 100 common shares: the family trust's 60, Alex's 40. The trust rolls its 60 out to Sam on December 31, 2026
     * (s. 107(2)), and Alex, no one's spouse, dies that day with no heir in the plan, so his estate holds his 40 from the
     * death (s. 70(5)(b): acquired "at the time of the death"; s. 104(1)). The plan's death is at the end of its day,
     * after the rollout: a dividend received that day finds, immediately before it ("excluded shares" (b)), Sam with 60
     * and Alex still with 40; the association's period from that day has Sam with 60 and the estate with 40, its
     * holders at the day's end.
     */
    @Test
    void aRolloutOnADeathsDayComesBeforeTheDeath() throws Exception {
        var events = LifeEvents.of(List.of(
                LifeEvent.Death.builder().personId(ALEX).date(DAY).build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2080-12-31"))
                        .build()));
        var a = corporation(Map.of(TRUST, 60, ALEX, 40));
        var trust = AssociationRequest.Trust.builder()
                .id(TRUST)
                .beneficiaries(List.of(AssociationRequest.Trust.Beneficiary.builder()
                        .id(SAM)
                        .discretionary(true)
                        .build()))
                .build();
        var shareholders = Shareholders.builder()
                .rollouts(Map.of(
                        TRUST,
                        Rollout.builder()
                                .date(DAY)
                                .distributions(List.of(Rollout.Distribution.builder()
                                        .personId(SAM)
                                        .share(Rate.of("1"))
                                        .build()))
                                .build()))
                .costs(Map.of())
                .settlements(Map.of())
                .build();
        var associations = Associations.of(Associations.Inputs.builder()
                .calculator(calculator)
                .corporations(List.of(a))
                .events(events)
                .individuals(List.of(ALEX, SAM))
                .trusts(_ -> List.of(trust))
                .shareholders(shareholders)
                .prescribedRateOn(_ -> Rate.ZERO)
                .opening(Year.of(2026))
                .build());

        assertThat(holders(associations.shareholdingsReceivingOn(A, DAY).orElseThrow()))
                .containsExactlyInAnyOrderEntriesOf(Map.of(SAM, 60, ALEX, 40));
        assertThat(holders(associations.shareholdingsOn(A, DAY).orElseThrow()))
                .containsExactlyInAnyOrderEntriesOf(Map.of(SAM, 60, TrustId.of("alex-estate"), 40));
    }

    /**
     * Kit, Alex's child (not Sam's), holds all of A; Sam, Alex's wife, all of B. Alex dies on December 31, 2026. While he
     * lives Sam is connected to Kit by marriage, married to a person connected to Kit by blood (s. 251(6)(b)), so they
     * are related (s. 251(2)(a)) and so are A and B, each controlled by one of them (s. 251(2)(c)(ii)). The plan's
     * death is at the end of its day, so the end of December 31 is after it: Sam is married to no one, she and Kit
     * aren't related, nor are A and B. The day's holdings are its end's (an heir's from the death), and so are its
     * relationships.
     */
    @Test
    void theDaysRelationshipsAreAtItsEndAfterADeath() throws Exception {
        var kit = PersonId.of("kit");
        var b = CorporationId.of("b");
        var events = LifeEvents.of(List.of(
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2000-06-01"))
                        .build(),
                LifeEvent.Birth.builder()
                        .personId(kit)
                        .parents(List.of(ALEX))
                        .date(LocalDate.parse("2010-01-01"))
                        .build(),
                LifeEvent.Death.builder().personId(ALEX).date(DAY).build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2080-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(kit)
                        .date(LocalDate.parse("2090-12-31"))
                        .build()));
        var associations = Associations.of(
                calculator,
                List.of(
                        corporation(Map.<PartyId, Integer>of(kit, 100)),
                        corporation(Map.<PartyId, Integer>of(SAM, 100)).withId(b)),
                events,
                List.of(ALEX, SAM, kit));

        assertThat(associations.notAtArmsLengthOn(b, A, DAY.minusDays(1))).isTrue();
        assertThat(associations.notAtArmsLengthOn(b, A, DAY)).isFalse();
    }

    /**
     * OpCo has $300,000 of cash, and 100 common shares each held by Alex and HoldCo. HoldCo holds nothing else; Kit
     * holds its 100 common, Sam its one preferred share, redeemable for $25,000. OpCo is frozen January 1, 2026, the
     * plan's first day: Alex's 100 common exchanged for preferred shares fixed at $150,000 (s. 86), Sam subscribing for
     * 100 new common. At the opening HoldCo's OpCo shares are worth their part of what's left once the preferred is
     * paid, ($300,000 − $150,000) × 100/200 = $75,000, and that is what HoldCo's own shares share (s. 256(1.2)(d),
     * "fair market value"): its preferred $25,000, its common the $50,000 left, $500 each. As entered, before the
     * freeze, HoldCo's would be half of $300,000, its common ($150,000 − $25,000) / 100 = $1,250 each.
     */
    @Test
    void aHoldingCorporationsOpeningValueTakesItsHoldingsFreeze() throws Exception {
        var kit = PersonId.of("kit");
        var holdco = CorporationId.of("holdco");
        var opco = Json.mapper().readValue("""
                {
                  "id": "opco",
                  "name": "OpCo",
                  "shareClasses": [{"id": "common", "_type": "COMMON"}],
                  "accounts": [
                    {"id": "opco-chequing", "name": "Chequing", "_type": "CHEQUING", "balance": 300000}
                  ],
                  "freeze": {
                    "freezes": {"_type": "DATE", "date": "2026-01-01"},
                    "value": 150000
                  }
                }
                """, Corporation.class);
        opco = opco.withShareholders(List.of(shareholder(ALEX, "common", 100), shareholder(holdco, "common", 100)))
                .withFreeze(opco.findFreeze()
                        .orElseThrow()
                        .withShareholders(List.of(Corporation.Freeze.NewShares.builder()
                                .holderId(SAM)
                                .shares(BigDecimal.valueOf(100))
                                .build())));
        var events = LifeEvents.of(List.of());
        var associations = Associations.of(Associations.Inputs.builder()
                .calculator(calculator)
                .corporations(List.of(
                        opco,
                        Json.mapper()
                                .readValue("""
                        {
                          "id": "holdco",
                          "name": "HoldCo",
                          "shareClasses": [
                            {"id": "common", "_type": "COMMON"},
                            {"id": "preferred", "_type": "PREFERRED", "paidUpCapital": 25000, "redemptionValue": 25000}
                          ]
                        }
                        """, Corporation.class)
                                .withShareholders(
                                        List.of(shareholder(kit, "common", 100), shareholder(SAM, "preferred", 1)))))
                .events(events)
                .individuals(List.of(ALEX, SAM, kit))
                .prescribedRateOn(_ -> Rate.ZERO)
                .opening(Year.of(2026))
                .build());

        var held = associations
                .shareholdingsOn(holdco, LocalDate.parse("2026-01-01"))
                .orElseThrow();

        assertThat(held.getShareClasses())
                .filteredOn(k -> k.getId().equals(ShareClassId.of("common")))
                .singleElement()
                .satisfies(
                        k -> assertThat(k.getFairMarketValuePerShare().value()).isEqualByComparingTo("500"));
    }

    /**
     * A's 100 common shares: the family trust's 60, Alex its beneficiary, and the outer trust's 40, the family trust its
     * beneficiary; Sam's trust, Sam its beneficiary, holds all of B. The family trust controls A, so is related to it
     * (s. 251(2)(b)(i)) and doesn't deal with it at arm's length (s. 251(1)(a)). The outer trust is a personal trust a
     * person not dealing at arm's length with A, the family trust, is beneficially interested in (s. 248(25)(a)), so it
     * doesn't either (s. 251(1)(b)). Alex controls nothing, so is related to no corporation (s. 251(2)), and s.
     * 251(1)(b) is between a taxpayer and a trust: the Act deems nothing of Alex and A. Sam's trust controls B, which A
     * isn't related to: nothing deems it either.
     */
    @Test
    void aControllingTrustAndATrustItIsInterestedInDontDealAtArmsLength() throws Exception {
        var outer = TrustId.of("outer-trust");
        var samsTrust = TrustId.of("sams-trust");
        var trusts = List.of(trust(TRUST, ALEX), trust(outer, TRUST), trust(samsTrust, SAM));
        var associations = Associations.of(Associations.Inputs.builder()
                .calculator(calculator)
                .corporations(List.of(
                        corporation(Map.<PartyId, Integer>of(TRUST, 60, outer, 40)),
                        corporation(Map.<PartyId, Integer>of(samsTrust, 100)).withId(CorporationId.of("b"))))
                .events(LifeEvents.of(List.of()))
                .individuals(List.of(ALEX, SAM))
                .trusts(_ -> trusts)
                .prescribedRateOn(_ -> Rate.ZERO)
                .opening(Year.of(2026))
                .build());

        assertThat(associations.notAtArmsLengthPersons(A, TaxYear.calendar(Year.of(2026))))
                .containsExactlyInAnyOrder(TRUST, outer);
    }

    /**
     * Alex holds all of A. The family trust's one beneficiary is A, and the outer trust's the family trust; Sam's trust's
     * is Sam, unrelated to Alex. Alex controls A, so they're related (s. 251(2)(b)(i)) and don't deal at arm's length
     * ((1)(a)); A is beneficially interested in the family trust, so Alex and the trust don't deal at arm's length
     * either: s. 251(1)(b)'s "any person not dealing at arm's length with the taxpayer" takes in a corporation, not only
     * an individual. The outer trust's beneficiary, the family trust, is such a person too. Sam's trust is no one's of
     * Alex's.
     */
    @Test
    void aTrustACorporationTheTaxpayerControlsIsInterestedInIsInTheirCircle() throws Exception {
        var outer = TrustId.of("outer-trust");
        var samsTrust = TrustId.of("sams-trust");
        var trusts = List.of(trust(TRUST, A), trust(outer, TRUST), trust(samsTrust, SAM));
        var associations = Associations.of(Associations.Inputs.builder()
                .calculator(calculator)
                .corporations(List.of(corporation(Map.<PartyId, Integer>of(ALEX, 100))))
                .events(LifeEvents.of(List.of()))
                .individuals(List.of(ALEX, SAM))
                .trusts(_ -> trusts)
                .prescribedRateOn(_ -> Rate.ZERO)
                .opening(Year.of(2026))
                .build());

        assertThat(associations.notAtArmsLengthWithPersonOn(ALEX, DAY, List.of(A, TRUST, outer, samsTrust, SAM)))
                .containsExactly(A, TRUST, outer);
    }

    /**
     * Alex holds all of A, Sam all of B; both die on December 31, 2040, no one in the plan outliving the year, so each
     * one's estate holds their shares from the death (s. 70(5)(b)). In 2041, with no trustees named, each estate
     * controls one corporation alone, and the estates, individuals related to no one (s. 104(2), s. 251(2)(a)), aren't
     * associated. Both wills naming Pat their estate trustee, each estate is read to include Pat (s. 104(1)), so Pat
     * controls both: s. 256(1)(b). Married to each other at their deaths, Alex and Sam didn't deal at arm's length (s.
     * 251(1)(a), (2)(a), (6)(b)), so s. 256(4)(a) fails and A and B are associated. Were Alex and Sam unrelated, each
     * estate arising only on its creator's death, s. 256(4) saves them.
     */
    @Test
    void estatesUnderTheSameTrusteeAreAssociatedUnlessCreatedAtArmsLength() throws Exception {
        var death = LocalDate.parse("2040-12-31");
        var deaths = List.<LifeEvent>of(
                LifeEvent.Death.builder().personId(ALEX).date(death).build(),
                LifeEvent.Death.builder().personId(SAM).date(death).build());
        var married = new java.util.ArrayList<LifeEvent>(deaths);
        married.add(LifeEvent.Union.builder()
                .first(ALEX)
                .second(SAM)
                .date(LocalDate.parse("2000-06-01"))
                .build());
        var b = CorporationId.of("b");
        var corporations = List.of(
                corporation(Map.<PartyId, Integer>of(ALEX, 100)),
                corporation(Map.<PartyId, Integer>of(SAM, 100)).withId(b));
        var pat = PersonId.of("pat");
        var will = EstateWills.Will.builder()
                .trusteeIds(List.of(pat))
                .giftOver(List.of())
                .build();
        var wills = EstateWills.builder()
                .byTestator(Map.of(ALEX, will, SAM, will))
                .outsideRelated(Map.of())
                .build();
        var year = Year.of(2041);

        assertThat(associations(corporations, LifeEvents.of(married), EstateWills.NONE)
                        .associatesOf(A, TaxYear.calendar(year)))
                .isEmpty();
        assertThat(associations(corporations, LifeEvents.of(married), wills).associatesOf(A, TaxYear.calendar(year)))
                .containsExactly(b);
        assertThat(associations(corporations, LifeEvents.of(deaths), wills).associatesOf(A, TaxYear.calendar(year)))
                .isEmpty();
    }

    /**
     * Alex's trust holds all of A, Jordan's all of B, Alex and Jordan their beneficiaries; Sam, the sole trustee of
     * both, owns their shares as a trustee (s. 104(1)) and controls A and B: associated (s. 256(1)(b)). Sam dies on
     * December 31, 2041. With no one acting for the trusts from the death, the period from that day has neither
     * controlled by anyone in common: associated in 2041 (at a time in it, s. 256(1)), not at its end. Sam's will naming
     * Kim, and the province's trustee law having a sole trustee's personal representatives exercise its trusts' powers
     * until new trustees are appointed (Ontario's Trustee Act s. 3(2)), each trust is read to include Kim from the death
     * (s. 104(1)), who controls both: associated at the end of 2041 too. A will naming no one, or a province whose law
     * gives the representatives nothing, leaves no one: the plan assumes none. A new trustee appointed in Sam's place
     * acts from the death instead of the representatives.
     */
    @Test
    void aSoleTrusteesEstateTrusteesActForTheTrustsFromTheDeath() throws Exception {
        var jordan = PersonId.of("jordan");
        var kim = PersonId.of("kim");
        var alexsTrust = TrustId.of("alex-trust");
        var jordansTrust = TrustId.of("jordan-trust");
        var b = CorporationId.of("b");
        var corporations = List.of(
                corporation(Map.<PartyId, Integer>of(alexsTrust, 100)),
                corporation(Map.<PartyId, Integer>of(jordansTrust, 100)).withId(b));
        var trusts = List.of(trust(alexsTrust, ALEX), trust(jordansTrust, jordan));
        var events = LifeEvents.of(List.of(LifeEvent.Death.builder()
                .personId(SAM)
                .date(LocalDate.parse("2041-12-31"))
                .build()));
        var samsWill = EstateWills.Will.builder()
                .trusteeIds(List.of(kim))
                .giftOver(List.of())
                .representativesAct(true)
                .build();
        var year = Year.of(2041);
        var newTrustees = new java.util.HashMap<TrustId, List<PersonId>>();
        Function<EstateWills.Will, Associations> withWill = will -> Associations.of(Associations.Inputs.builder()
                .calculator(calculator)
                .corporations(corporations)
                .events(events)
                .individuals(List.of(ALEX, SAM))
                .trusts(_ -> trusts)
                .prescribedRateOn(_ -> Rate.ZERO)
                .wills(EstateWills.builder()
                        .byTestator(Map.of(SAM, will))
                        .outsideRelated(Map.of())
                        .build())
                .trustees(Map.of(alexsTrust, List.of(SAM), jordansTrust, List.of(SAM)))
                .newTrustees(newTrustees)
                .opening(Year.of(2026))
                .build());

        var none = withWill.apply(samsWill.toBuilder().trusteeIds(List.of()).build());
        assertThat(none.associatesOf(A, TaxYear.calendar(year))).containsExactly(b);
        assertThat(none.associatesAtEndOf(A, TaxYear.calendar(year))).isEmpty();
        assertThat(none.periodStarts(year)).containsExactly(year.atDay(1), LocalDate.parse("2041-12-31"));
        assertThat(withWill.apply(samsWill).associatesAtEndOf(A, TaxYear.calendar(year)))
                .containsExactly(b);
        assertThat(withWill.apply(samsWill.toBuilder().representativesAct(false).build())
                        .associatesAtEndOf(A, TaxYear.calendar(year)))
                .isEmpty();
        // Lee appointed Jordan's trust's new trustee in Sam's place: from the death Lee acts for it, not Kim, and no
        // one
        // controls both.
        newTrustees.put(jordansTrust, List.of(PersonId.of("lee")));
        assertThat(withWill.apply(samsWill).associatesAtEndOf(A, TaxYear.calendar(year)))
                .isEmpty();
        // Lee appointed to both: Lee controls both.
        newTrustees.put(alexsTrust, List.of(PersonId.of("lee")));
        assertThat(withWill.apply(samsWill.toBuilder().representativesAct(false).build())
                        .associatesAtEndOf(A, TaxYear.calendar(year)))
                .containsExactly(b);
    }

    /**
     * HoldCo's years end June 30, OpCo's December 31. Alex holds all of HoldCo's 100 common shares and 60 of OpCo's
     * 100; Pat, related to no one, the other 40. OpCo redeems Alex's 60 on September 1, 2026, leaving Pat holding all
     * of it. Until then Alex controls both (s. 256(1)(b)); from then each is controlled by a person unrelated to the
     * other's. HoldCo's taxation year ending in 2027 runs July 1, 2026 to June 30, 2027: associated with OpCo "at any
     * time in the year" (July and August), so in a group with it. OpCo's ending in 2027 is the calendar year 2027:
     * associated with no one at any time in it. Each is asked over its own year's days, never the calendar year's for
     * HoldCo (also associated with none), and the two answers aren't combined. At the end of HoldCo's year neither is
     * associated with the other. Without the redemption both are associated over both years, in one group.
     */
    @Test
    void eachCorporationIsAssociatedOverItsOwnTaxationYear() throws Exception {
        var holdco = corporation(Map.<PartyId, Integer>of(ALEX, 100))
                .withId(CorporationId.of("holdco"))
                .withTaxYearEnd(java.time.MonthDay.parse("--06-30"));
        var opco = corporation(Map.<PartyId, Integer>of(ALEX, 60, PersonId.of("pat"), 40))
                .withId(CorporationId.of("opco"));
        var redeemed = Shareholders.AS_ENTERED.toBuilder()
                .redeemed(Map.of(opco.getId(), Map.<PartyId, LocalDate>of(ALEX, LocalDate.parse("2026-09-01"))))
                .build();
        Function<Shareholders, Associations> with = shareholders -> Associations.of(Associations.Inputs.builder()
                .calculator(calculator)
                .corporations(List.of(holdco, opco))
                .events(LifeEvents.of(List.of()))
                .individuals(List.of(ALEX))
                .shareholders(shareholders)
                .prescribedRateOn(_ -> Rate.ZERO)
                .opening(Year.of(2026))
                .build());
        var y2027 = Year.of(2027);
        var holdcoYear = holdco.taxYearEndingIn(y2027);
        var opcoYear = opco.taxYearEndingIn(y2027);
        assertThat(holdcoYear)
                .isEqualTo(TaxYear.builder()
                        .start(LocalDate.parse("2026-07-01"))
                        .end(LocalDate.parse("2027-06-30"))
                        .build());

        var sold = with.apply(redeemed);
        assertThat(sold.groupOf(holdco.getId(), holdcoYear)).contains("holdco+opco");
        assertThat(sold.associatesOf(holdco.getId(), holdcoYear)).containsExactly(opco.getId());
        assertThat(sold.groupOf(opco.getId(), opcoYear)).isEmpty();
        assertThat(sold.associatesOf(opco.getId(), opcoYear)).isEmpty();
        assertThat(sold.groupOf(holdco.getId(), y2027)).isEmpty();
        assertThat(sold.associatesAtEndOf(holdco.getId(), holdcoYear)).isEmpty();
        assertThat(sold.in(holdcoYear).orElseThrow().taxYearEnd()).isEqualTo(LocalDate.parse("2027-06-30"));

        var kept = with.apply(Shareholders.AS_ENTERED);
        assertThat(kept.groupOf(holdco.getId(), holdcoYear)).contains("holdco+opco");
        assertThat(kept.groupOf(opco.getId(), opcoYear)).contains("holdco+opco");
        assertThat(kept.associatesAtEndOf(holdco.getId(), holdcoYear)).containsExactly(opco.getId());
    }

    /**
     * Alex and Sam married in 2000; Alex dies December 31, 2026. HoldCo's year ends June 30, so its year ending in 2027
     * runs July 1, 2026 to June 30, 2027, Alex's death in it. Association is "at any time in the year" (s. 256(1)): until
     * the death Alex and Sam are spouses, related (s. 251(2)(a), (6)(b)), and the year's request says so, as the
     * calendar year 2026's does (one who dies in the year alive in it). Read on June 30, 2027 alone, Sam would be married
     * to no one living, and neither spouses nor related.
     */
    @Test
    void aSpouseWhoDiesInAFiscalYearIsOneInItsRequest() throws Exception {
        var events = LifeEvents.of(List.of(
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2000-06-01"))
                        .build(),
                LifeEvent.Death.builder().personId(ALEX).date(DAY).build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2080-12-31"))
                        .build()));
        var holdco =
                corporation(Map.<PartyId, Integer>of(ALEX, 100)).withTaxYearEnd(java.time.MonthDay.parse("--06-30"));
        var associations = associations(List.of(holdco), events, EstateWills.NONE);
        var fiscal = holdco.taxYearEndingIn(Year.of(2027));
        assertThat(fiscal.start()).isEqualTo(LocalDate.parse("2026-07-01"));

        for (var year : List.of(fiscal, TaxYear.calendar(Year.of(2026)))) {
            var request = associations.request(year, List.of(holdco), null);
            assertThat(request.getPeriods()).allSatisfy(period -> {
                assertThat(period.getSpouses())
                        .extracting(s -> Set.copyOf(s.getPersonIds()))
                        .contains(Set.of(ALEX, SAM));
                assertThat(period.getRelatedIndividuals())
                        .extracting(r -> Set.copyOf(r.getPersonIds()))
                        .contains(Set.of(ALEX, SAM));
            });
        }
    }

    private Associations associations(List<Corporation> corporations, LifeEvents events, EstateWills wills) {
        return Associations.of(Associations.Inputs.builder()
                .calculator(calculator)
                .corporations(corporations)
                .events(events)
                .individuals(List.of(ALEX, SAM))
                .prescribedRateOn(_ -> Rate.ZERO)
                .wills(wills)
                .opening(Year.of(2026))
                .build());
    }

    private static AssociationRequest.Trust trust(TrustId id, PartyId beneficiary) {
        return AssociationRequest.Trust.builder()
                .id(id)
                .beneficiaries(List.of(AssociationRequest.Trust.Beneficiary.builder()
                        .id(beneficiary)
                        .discretionary(true)
                        .build()))
                .build();
    }

    private static Corporation.Shareholder shareholder(PartyId holder, String shareClass, int shares) {
        return Corporation.Shareholder.builder()
                .holderId(holder)
                .holdings(List.of(Corporation.Holding.builder()
                        .shareClassId(ShareClassId.of(shareClass))
                        .shares(BigDecimal.valueOf(shares))
                        .build()))
                .build();
    }

    private static Map<PartyId, Integer> holders(com.jagsits.financial.common.affiliation.Shareholdings held) {
        var holders = new java.util.HashMap<PartyId, Integer>();
        for (Shareholding h : held.getShareholders()) {
            holders.merge(h.getHolderId(), h.getShares().intValueExact(), Integer::sum);
        }
        return holders;
    }

    private static Corporation corporation(Map<PartyId, Integer> holdings) throws Exception {
        var shareClass =
                Json.mapper().readValue("{\"id\": \"common\", \"_type\": \"COMMON\"}", Corporation.ShareClass.class);
        var shareholders = new ArrayList<Corporation.Shareholder>(holdings.size());
        holdings.forEach((holder, shares) -> shareholders.add(Corporation.Shareholder.builder()
                .holderId(holder)
                .holdings(List.of(Corporation.Holding.builder()
                        .shareClassId(ShareClassId.of("common"))
                        .shares(BigDecimal.valueOf(shares))
                        .build()))
                .build()));
        return Corporation.builder()
                .id(A)
                .shareClasses(List.of(shareClass))
                .shareholders(shareholders)
                .build();
    }
}
