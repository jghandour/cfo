package com.jagsits.financial.planning.corporation.projector;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.association.AssociationTestUtils;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.corporate.tax.OutsideAssociates;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * The calendar year's request's groups where its members' years end on different days, worked from the Act before the
 * engine ran (s. 125(2), (3), (5.1); s. 256(1)).
 */
class CorporateTaxRequestsGroupsTest implements WithAssertions {

    private static final PersonId ALEX = PersonId.of("alex");
    private static final PersonId PAT = PersonId.of("pat");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final CorporationId C = CorporationId.of("c");
    private static final MonthDay JUNE_30 = MonthDay.parse("--06-30");
    private static final Year Y2027 = Year.of(2027);

    private final AssociationCalculator calculator = AssociationTestUtils.calculator();

    /**
     * HoldCo's years end June 30, OpCo's December 31. Alex holds all of HoldCo and 60 of OpCo's 100 common shares, Pat
     * (related to no one) the other 40, until OpCo redeems Alex's 60 on September 1, 2026. The calendar year 2027's
     * request holds HoldCo's year July 1, 2026 to June 30, 2027 and OpCo's calendar 2027 (s. 249(1.1)). Over HoldCo's
     * year the two are associated (July and August: Alex controls both, s. 256(1)(b)); over OpCo's they aren't. So
     * HoldCo's limit is nil but for an agreement (s. 125(2), (3)), one naming OpCo, which gives OpCo nothing (its
     * limit is $500,000, s. 125(2), not associated in its own year): HoldCo is a group of its own with OpCo outside at
     * 0%, and its grind adds OpCo's adjusted aggregate investment income for its year ended in 2026, $60,000 (s.
     * 125(5.1)(b) E), and its taxable capital for that year, $12,000,000 ((a)(iii)), as filed. OpCo's row is
     * unassociated.
     */
    @Test
    void oneAssociatedInItsOwnYearAloneHasTheOtherOutsideAtNil() throws Exception {
        var holdco = corporation(HOLDCO, Map.of(ALEX, 100)).withTaxYearEnd(JUNE_30);
        var opco = corporation(OPCO, Map.of(ALEX, 60, PAT, 40));
        var corporations = List.of(holdco, opco);

        var groups = CorporateTaxRequests.groups(Y2027, corporations, associations(corporations, sold()));

        assertThat(groups.names()).isEqualTo(Map.of(HOLDCO, "holdco"));
        assertThat(groups.outside()).isEqualTo(Map.of("holdco", List.of(OPCO)));
        var outside = CorporateTaxRequests.outside(groups, HOLDCO, new HashSet<>(), filed());
        assertThat(outside).isNotNull();
        assertThat(outside.findBusinessLimitShare()).contains(Rate.ZERO);
        assertThat(outside.getAdjustedAggregateInvestmentIncome()).isEqualTo(Money.of(60_000));
        assertThat(outside.getTaxableCapital()).isEqualTo(Money.of(12_000_000));
        assertThat(CorporateTaxRequests.outside(groups, OPCO, new HashSet<>(), filed()))
                .isNull();
    }

    /**
     * As above with C, also June 30, all Alex's: HoldCo and C are associated over their year (the same days) and
     * through all of it, so each with the other in its own year; OpCo with them in their year alone. HoldCo and C
     * share among themselves, OpCo outside at 0%, given once, on the group's first member (HoldCo): C carries none.
     */
    @Test
    void membersAssociatedInBothYearsShareWithTheOneSidedOutside() throws Exception {
        var holdco = corporation(HOLDCO, Map.of(ALEX, 100)).withTaxYearEnd(JUNE_30);
        var opco = corporation(OPCO, Map.of(ALEX, 60, PAT, 40));
        var c = corporation(C, Map.of(ALEX, 100)).withTaxYearEnd(JUNE_30);
        var corporations = List.of(holdco, opco, c);

        var groups = CorporateTaxRequests.groups(Y2027, corporations, associations(corporations, sold()));

        assertThat(groups.names()).isEqualTo(Map.of(HOLDCO, "holdco+c", C, "holdco+c"));
        assertThat(groups.outside()).isEqualTo(Map.of("holdco+c", List.of(OPCO)));
        var given = new HashSet<String>();
        assertThat(CorporateTaxRequests.outside(groups, HOLDCO, given, filed())).isNotNull();
        assertThat(CorporateTaxRequests.outside(groups, C, given, filed())).isNull();
    }

    /**
     * Without the redemption Alex controls HoldCo and OpCo through both their years: each is associated with the other
     * in its own year, one group, as the association calculator names it, with none outside.
     */
    @Test
    void associatedInBothYearsIsOneGroup() throws Exception {
        var holdco = corporation(HOLDCO, Map.of(ALEX, 100)).withTaxYearEnd(JUNE_30);
        var opco = corporation(OPCO, Map.of(ALEX, 60, PAT, 40));
        var corporations = List.of(holdco, opco);

        var groups =
                CorporateTaxRequests.groups(Y2027, corporations, associations(corporations, Shareholders.AS_ENTERED));

        assertThat(groups.names()).isEqualTo(Map.of(HOLDCO, "holdco+opco", OPCO, "holdco+opco"));
        assertThat(groups.outside()).isEmpty();
    }

    /**
     * HoldCo (June 30) and OpCo (December 31), both all Alex's through both their years (s. 256(1)(a): one person
     * controls both), each associated with the other in its own year. HoldCo's cohort closes June 30, 2027 with OpCo
     * outside it, its year ending December 31, 2027: one group, HoldCo its only named member, OpCo across (Schedule 23's
     * one agreement for 2027 shares the limit with it), none outside at 0%.
     */
    @Test
    void anAssociateWhoseYearEndsLaterInTheCalendarYearIsAcrossTheCohort() throws Exception {
        var holdco = corporation(HOLDCO, Map.of(ALEX, 100)).withTaxYearEnd(JUNE_30);
        var opco = corporation(OPCO, Map.of(ALEX, 100));
        var corporations = List.of(holdco, opco);

        var groups = CorporateTaxRequests.groups(
                Y2027, List.of(holdco), List.of(opco), associations(corporations, Shareholders.AS_ENTERED));

        assertThat(groups.names()).containsOnlyKeys(HOLDCO);
        var name = groups.names().get(HOLDCO);
        assertThat(groups.across()).isEqualTo(Map.of(name, List.of(OPCO)));
        assertThat(groups.outside()).isEmpty();
    }

    /**
     * The same, OpCo's 2027 percentage given (as the plan's last run filed it, or as filed where it closed first): 40%.
     * HoldCo's row carries OpCo as an outside associate whose percentage is given, 40%, so the agreement the calculator
     * chooses (C1) leaves HoldCo 100% - 40% = 60%, the year's percentages at most 100% (s. 125(3)(a)); its grind adds
     * OpCo's figures for its year ended in 2026 as filed, $60,000 of adjusted aggregate investment income (s.
     * 125(5.1)(b) E) and $12,000,000 of taxable capital ((a)(iii)). With $300,000 of business income HoldCo takes all
     * 60% under LARGEST_INCOME_FIRST, the ground the grind leaves times 60% (BusinessLimits.largestIncomeFirst).
     */
    @Test
    void anAssociateAcrossWithItsShareGivenIsAnOutsideAssociateAtThatShare() throws Exception {
        var holdco = corporation(HOLDCO, Map.of(ALEX, 100)).withTaxYearEnd(JUNE_30);
        var opco = corporation(OPCO, Map.of(ALEX, 100));
        var corporations = List.of(holdco, opco);
        var groups = CorporateTaxRequests.groups(
                Y2027, List.of(holdco), List.of(opco), associations(corporations, Shareholders.AS_ENTERED));
        var counterparties = filed();
        when(counterparties.agreedShare(OPCO)).thenReturn(Optional.of(Rate.of("0.40")));

        var outside = CorporateTaxRequests.outside(groups, HOLDCO, new HashSet<>(), counterparties);

        assertThat(outside).isNotNull();
        assertThat(outside.findBusinessLimitShare()).contains(Rate.of("0.40"));
        assertThat(outside.getAdjustedAggregateInvestmentIncome()).isEqualTo(Money.of(60_000));
        assertThat(outside.getTaxableCapital()).isEqualTo(Money.of(12_000_000));
    }

    /**
     * The plan's first run, OpCo not yet closed and no run having filed its 2027: no share to give, so no outside
     * associate on HoldCo's row; OpCo is a stand-in row in the group instead (CorporateTaxRequests.standIns), the
     * agreement chosen over both rows and HoldCo's answer alone taken.
     */
    @Test
    void anAssociateAcrossWithNoShareYetIsNoOutsideAssociate() throws Exception {
        var holdco = corporation(HOLDCO, Map.of(ALEX, 100)).withTaxYearEnd(JUNE_30);
        var opco = corporation(OPCO, Map.of(ALEX, 100));
        var corporations = List.of(holdco, opco);
        var groups = CorporateTaxRequests.groups(
                Y2027, List.of(holdco), List.of(opco), associations(corporations, Shareholders.AS_ENTERED));
        var counterparties = filed();
        when(counterparties.agreedShare(OPCO)).thenReturn(Optional.empty());

        assertThat(CorporateTaxRequests.outside(groups, HOLDCO, new HashSet<>(), counterparties))
                .isNull();
    }

    /**
     * Every corporation in the cohort (December 31 years, or nothing outside it): the groups as the cohort alone gives
     * them, nothing across.
     */
    @Test
    void withNothingOutsideTheCohortNothingIsAcross() throws Exception {
        var holdco = corporation(HOLDCO, Map.of(ALEX, 100));
        var opco = corporation(OPCO, Map.of(ALEX, 100));
        var corporations = List.of(holdco, opco);
        var associations = associations(corporations, Shareholders.AS_ENTERED);

        var groups = CorporateTaxRequests.groups(Y2027, corporations, associations);

        assertThat(groups.across()).isEmpty();
        assertThat(groups.names()).containsOnlyKeys(HOLDCO, OPCO);
        assertThat(groups).isEqualTo(CorporateTaxRequests.groups(Y2027, corporations, List.of(), associations));
    }

    /**
     * Three, all Alex's, each associated with the others in its own year: C (March 31), closed earlier in 2027 and
     * having filed 25% of the group's limit; HoldCo (June 30), the cohort closing; OpCo (December 31), not yet closed, no
     * run having filed its 2027. The request holds HoldCo's row and OpCo's stand-in in the group, no percentage given on
     * either, and on HoldCo's row C as an outside associate at its 25%, given, with C's filed figures alone. So the
     * calculator's agreement (BusinessLimits.left, which largestIncomeFirst and LeastTaxAgreement both read) leaves
     * HoldCo and OpCo's stand-in 100% - 25% = 75% between them, chosen; HoldCo files its part, h <= 75%. At OpCo's
     * close C and HoldCo are both closed earlier in 2027, given at 25% and h: OpCo is left 100% - 25% - h. The three
     * reach at most 100% (s. 125(3)(a)), never more: each member's choice is bounded by what the ones filed before it
     * gave, the last to close by every other's.
     */
    @Test
    void oneAcrossGivenAndOneNotAreAnOutsideAssociateAndAStandIn() throws Exception {
        var c = corporation(C, Map.of(ALEX, 100)).withTaxYearEnd(MonthDay.parse("--03-31"));
        var holdco = corporation(HOLDCO, Map.of(ALEX, 100)).withTaxYearEnd(JUNE_30);
        var opco = corporation(OPCO, Map.of(ALEX, 100));
        var corporations = List.of(holdco, c, opco);
        var groups = CorporateTaxRequests.groups(
                Y2027, List.of(holdco), List.of(c, opco), associations(corporations, Shareholders.AS_ENTERED));
        var name = groups.names().get(HOLDCO);
        var counterparties = mock(Counterparties.class);
        when(counterparties.agreedShare(C)).thenReturn(Optional.of(Rate.of("0.25")));
        when(counterparties.agreedShare(OPCO)).thenReturn(Optional.empty());
        when(counterparties.filedRow(C)).thenReturn(Optional.of(filedRow(C, "C", "2027-03-31")));
        when(counterparties.filedRow(OPCO)).thenReturn(Optional.empty());
        when(counterparties.filedAdjustedAggregateInvestmentIncome(C)).thenReturn(Money.of(10_000));
        when(counterparties.filedTaxableCapital(C)).thenReturn(Money.of(1_000_000));
        when(counterparties.standIn(OPCO))
                .thenReturn(CorporateTaxYear.builder()
                        .id(OPCO)
                        .name("OpCo")
                        .province(Province.ON)
                        .taxYearStart(LocalDate.parse("2027-01-01"))
                        .taxYearEnd(LocalDate.parse("2027-12-31"))
                        .activeBusinessIncome(Money.of(300_000))
                        .build());

        var outside = CorporateTaxRequests.outside(groups, HOLDCO, new HashSet<>(), counterparties);
        var standIns = CorporateTaxRequests.standIns(groups, counterparties);

        assertThat(groups.across()).isEqualTo(Map.of(name, List.of(C, OPCO)));
        assertThat(outside).isNotNull();
        assertThat(outside.findBusinessLimitShare()).contains(Rate.of("0.25"));
        assertThat(outside.getAdjustedAggregateInvestmentIncome()).isEqualTo(Money.of(10_000));
        assertThat(outside.getTaxableCapital()).isEqualTo(Money.of(1_000_000));
        assertThat(standIns).hasSize(1);
        assertThat(standIns.getFirst().getId()).isEqualTo(OPCO);
        assertThat(standIns.getFirst().getAssociatedGroup()).isEqualTo(name);
        assertThat(standIns.getFirst().findBusinessLimitShare()).isEmpty();
        // OpCo is still to close: not the group's last close of 2027, so C stays an outside associate, no row.
        assertThat(CorporateTaxRequests.lastClose(groups, name, counterparties)).isFalse();
        assertThat(CorporateTaxRequests.filedAcross(groups, counterparties)).isEmpty();
    }

    /**
     * OpCo's close, December 31, 2027, HoldCo (June 30) having closed earlier in 2027 at 40% of the group's limit: the
     * group's last close of the calendar year. HoldCo is a row of the request as it filed, in the group under the
     * cohort's name for it and without the outside associates its own cohort gave its row; no outside associate is
     * given on OpCo's row (HoldCo's 40% binds nothing: the agreement is chosen again over both rows, the one every
     * member files, Schedule 23 line 050, s. 125(3)), and no stand-in.
     */
    @Test
    void atTheGroupsLastCloseTheMembersFiledEarlierAreRowsOfTheRequest() throws Exception {
        var holdco = corporation(HOLDCO, Map.of(ALEX, 100)).withTaxYearEnd(JUNE_30);
        var opco = corporation(OPCO, Map.of(ALEX, 100));
        var groups = CorporateTaxRequests.groups(
                Y2027, List.of(opco), List.of(holdco), associations(List.of(holdco, opco), Shareholders.AS_ENTERED));
        var name = groups.names().get(OPCO);
        var counterparties = mock(Counterparties.class);
        when(counterparties.agreedShare(HOLDCO)).thenReturn(Optional.of(Rate.of("0.40")));
        when(counterparties.filedRow(HOLDCO))
                .thenReturn(Optional.of(filedRow(HOLDCO, "HoldCo", "2027-06-30").toBuilder()
                        .associatedGroup("as HoldCo's cohort named it")
                        .outsideAssociates(OutsideAssociates.builder()
                                .businessLimitShare(Rate.of("0.60"))
                                .build())
                        .build()));

        var outside = CorporateTaxRequests.outside(groups, OPCO, new HashSet<>(), counterparties);
        var rows = CorporateTaxRequests.filedAcross(groups, counterparties);

        assertThat(groups.across()).isEqualTo(Map.of(name, List.of(HOLDCO)));
        assertThat(CorporateTaxRequests.lastClose(groups, name, counterparties)).isTrue();
        assertThat(outside).isNull();
        assertThat(CorporateTaxRequests.standIns(groups, counterparties)).isEmpty();
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().getId()).isEqualTo(HOLDCO);
        assertThat(rows.getFirst().getAssociatedGroup()).isEqualTo(name);
        assertThat(rows.getFirst().findOutsideAssociates()).isEmpty();
        assertThat(rows.getFirst().getActiveBusinessIncome()).isEqualTo(Money.of(300_000));
    }

    /**
     * HoldCo's cohort with OpCo across, HoldCo's year a loss: filed strips the outside associate's share and stand-in
     * row (M5c (1) reworks the loss year with the group's outside associates via {@code withAcross}).
     */
    @Test
    void aLossInAGroupAcrossYearEndsFilesWithoutRefusal() throws Exception {
        var holdco = corporation(HOLDCO, Map.of(ALEX, 100)).withTaxYearEnd(JUNE_30);
        var opco = corporation(OPCO, Map.of(ALEX, 100));
        var groups = CorporateTaxRequests.groups(
                Y2027, List.of(holdco), List.of(opco), associations(List.of(holdco, opco), Shareholders.AS_ENTERED));
        var counterparties = mock(Counterparties.class);
        when(counterparties.groupsAcross()).thenReturn(Optional.of(groups));
        var tax = mock(CorporateTax.class);
        when(tax.nonCapitalLoss()).thenReturn(Money.of(50_000));
        when(tax.netCapitalLoss()).thenReturn(Money.ZERO);
        when(tax.receivedOnWindingUp()).thenReturn(List.of());
        var answered = mock(CorporateTaxResponse.class);
        when(answered.corporations()).thenReturn(Map.of(HOLDCO, tax));
        var holdcoRow = CorporateTaxYear.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .associatedGroup(groups.names().get(HOLDCO))
                .outsideAssociates(OutsideAssociates.builder()
                        .businessLimitShare(Rate.of("0.40"))
                        .build())
                .build();
        var opcoStandIn = CorporateTaxYear.builder()
                .id(OPCO)
                .name("OpCo")
                .associatedGroup(groups.names().get(HOLDCO))
                .build();
        var request = CorporateTaxRequest.builder()
                .year(Y2027)
                .corporations(List.of(holdcoRow, opcoStandIn))
                .build();
        var openHoldCo = mock(OpenCorporateYear.class);

        var filed = CorporateTaxRequests.filed(request, Map.of(HOLDCO, openHoldCo), counterparties, answered);

        assertThat(filed.getCorporations()).singleElement().satisfies(row -> {
            assertThat(row.getId()).isEqualTo(HOLDCO);
            assertThat(row.findOutsideAssociates()).isEmpty();
        });
    }

    /** OpCo redeems Alex's shares on September 1, 2026. */
    private static Shareholders sold() {
        return Shareholders.AS_ENTERED.toBuilder()
                .redeemed(Map.of(OPCO, Map.<PartyId, LocalDate>of(ALEX, LocalDate.parse("2026-09-01"))))
                .build();
    }

    /** OpCo's year ended in 2026 as filed. */
    private static Counterparties filed() {
        var counterparties = mock(Counterparties.class);
        when(counterparties.filedAdjustedAggregateInvestmentIncome(OPCO)).thenReturn(Money.of(60_000));
        when(counterparties.filedTaxableCapital(OPCO)).thenReturn(Money.of(12_000_000));
        when(counterparties.filedRow(OPCO)).thenReturn(Optional.empty());
        return counterparties;
    }

    /** A corporation's row as filed for its year ending on the day: $300,000 of active business income. */
    private static CorporateTaxYear filedRow(CorporationId id, String name, String yearEnd) {
        var end = LocalDate.parse(yearEnd);
        return CorporateTaxYear.builder()
                .id(id)
                .name(name)
                .province(Province.ON)
                .taxYearStart(end.minusYears(1).plusDays(1))
                .taxYearEnd(end)
                .activeBusinessIncome(Money.of(300_000))
                .build();
    }

    private Associations associations(List<Corporation> corporations, Shareholders shareholders) {
        return Associations.of(Associations.Inputs.builder()
                .calculator(calculator)
                .corporations(corporations)
                .events(LifeEvents.of(List.of()))
                .individuals(List.of(ALEX))
                .shareholders(shareholders)
                .prescribedRateOn(_ -> Rate.ZERO)
                .opening(Year.of(2026))
                .build());
    }

    private static Corporation corporation(CorporationId id, Map<PersonId, Integer> holdings) throws Exception {
        var shareClass =
                Json.mapper().readValue("{\"id\": \"common\", \"_type\": \"COMMON\"}", Corporation.ShareClass.class);
        var shareholders = holdings.entrySet().stream()
                .map(e -> Corporation.Shareholder.builder()
                        .holderId(e.getKey())
                        .holdings(List.of(Corporation.Holding.builder()
                                .shareClassId(ShareClassId.of("common"))
                                .shares(BigDecimal.valueOf(e.getValue()))
                                .build()))
                        .build())
                .toList();
        return Corporation.builder()
                .id(id)
                .shareClasses(List.of(shareClass))
                .shareholders(shareholders)
                .build();
    }
}
