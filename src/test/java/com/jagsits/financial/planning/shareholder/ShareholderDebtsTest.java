package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.personal.shareholder.ShareholderDebtCalculator;
import com.jagsits.financial.planning.account.ChequingAccount;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.projection.PlanningTestUtils;
import com.jagsits.financial.planning.trust.Rollout;
import com.jagsits.financial.planning.trust.Trust;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.Year;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

class ShareholderDebtsTest implements WithAssertions {

    private final AssociationCalculator associationCalculator = PlanningTestUtils.associationCalculator();
    private final ShareholderDebtCalculator calculator = PlanningTestUtils.shareholderDebtCalculator();

    private static final PersonId ALEX = PersonId.of("p1");
    private static final PersonId SAM = PersonId.of("p2");
    private static final PersonId CHILD = PersonId.of("p3");
    private static final PersonId THIRD = PersonId.of("third");
    private static final CorporationId HOLDCO = CorporationId.of("holdco");
    private static final CorporationId OPCO = CorporationId.of("opco");
    private static final AccountId DEBT_ID = AccountId.of("debt");
    private static final ShareClassId COMMON = ShareClassId.of("common");

    @Test
    void exCommonLawPartnerIsTaxedOnlyOnPreSeparationAdvance() {
        var events = LifeEvents.of(List.of(
                birth(ALEX, "1966-01-01"),
                birth(SAM, "1966-01-01"),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2030-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2030-12-31"))
                        .build(),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2020-01-01"))
                        .commonLaw(true)
                        .build(),
                LifeEvent.Separation.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2026-03-01"))
                        .build()));
        var debt = DueFromShareholderAccount.builder()
                .id(DEBT_ID)
                .name("Due from Sam")
                .shareholderId(SAM)
                .advances(List.of(advance("2026-02-01", 10_000), advance("2026-03-02", 20_000)))
                .build();
        var holdco = Corporation.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .shareholders(
                        List.of(Corporation.Shareholder.builder().holderId(ALEX).build()))
                .accounts(List.of(debt))
                .build();

        var debts = run(List.of(holdco), List.of(), List.of(alex(), sam()), events, List.of(ALEX, SAM));

        assertThat(debts.included())
                .extracting(ShareholderDebts.Included::date, ShareholderDebts.Included::amount)
                .containsExactly(tuple(LocalDate.parse("2026-12-31"), Money.of(10_000)));
        assertThat(debts.advances())
                .extracting(ShareholderDebts.Lent::date, ShareholderDebts.Lent::amount)
                .containsExactly(
                        tuple(LocalDate.parse("2026-02-01"), Money.of(10_000)),
                        tuple(LocalDate.parse("2026-03-02"), Money.of(20_000)));
        assertThat(debts.repayments())
                .extracting(
                        ShareholderDebts.Repaid::date,
                        ShareholderDebts.Repaid::deductible,
                        ShareholderDebts.Repaid::other)
                .containsExactly(tuple(LocalDate.parse("2030-12-31"), Money.of(10_000), Money.of(20_000)));
    }

    @Test
    void seriesRepaymentAfterPlanEndIsCappedWhenNotCalledInPlan() {
        var events = LifeEvents.of(List.of(
                birth(ALEX, "1966-01-01"),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2040-12-31"))
                        .build()));
        var debt = DueFromShareholderAccount.builder()
                .id(DEBT_ID)
                .name("Due from Alex")
                .shareholderId(ALEX)
                .advances(List.of(
                        advance("2026-02-01", 10_000),
                        DueFromShareholderAccount.Advance.builder()
                                .year(Year.of(2027))
                                .date(LocalDate.parse("2027-06-15"))
                                .amount(Money.of(3_000))
                                .partOfASeries(true)
                                .build()))
                .repayments(List.of(
                        DueFromShareholderAccount.Repayment.builder()
                                .date(LocalDate.parse("2027-06-01"))
                                .amount(Money.of(3_000))
                                .partOfASeries(true)
                                .build(),
                        DueFromShareholderAccount.Repayment.builder()
                                .date(LocalDate.parse("2031-06-01"))
                                .amount(Money.of(4_000))
                                .partOfASeries(true)
                                .build()))
                .build();
        var holdco = Corporation.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .shareholders(
                        List.of(Corporation.Shareholder.builder().holderId(ALEX).build()))
                .accounts(List.of(debt))
                .build();

        var debts = run(List.of(holdco), List.of(), List.of(alex()), events, List.of(ALEX));

        assertThat(debts.repayments())
                .extracting(
                        ShareholderDebts.Repaid::date,
                        ShareholderDebts.Repaid::deductible,
                        ShareholderDebts.Repaid::other)
                .containsExactly(tuple(LocalDate.parse("2027-06-01"), Money.ZERO, Money.of(3_000)));
    }

    @Test
    void unrelatedCoTaxpayerReceivesZeroInclusionAndZeroBenefit() {
        var events = LifeEvents.of(List.of(
                birth(ALEX, "1966-01-01"),
                birth(SAM, "1966-01-01"),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2029-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2029-12-31"))
                        .build()));
        var holdco = Corporation.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .shareholders(
                        List.of(Corporation.Shareholder.builder().holderId(ALEX).build()))
                .accounts(List.of(DueFromShareholderAccount.builder()
                        .id(DEBT_ID)
                        .name("Due from Sam")
                        .shareholderId(SAM)
                        .advances(List.of(advance("2026-02-01", 10_000)))
                        .repayments(List.of(DueFromShareholderAccount.Repayment.builder()
                                .date(LocalDate.parse("2026-12-31"))
                                .amount(Money.of(10_000))
                                .build()))
                        .build()))
                .build();

        var debts = run(List.of(holdco), List.of(), List.of(alex(), sam()), events, List.of(ALEX, SAM));

        assertThat(debts.included()).isEmpty();
        assertThat(debts.benefits()).isEmpty();
    }

    @Test
    void parentShareholderAndSeparatedSpouseOfMinorityCorporateShareholderAreTaxed() {
        var events = LifeEvents.of(List.of(
                birth(ALEX, "1966-01-01"),
                birth(SAM, "1966-01-01"),
                birth(THIRD, "1966-01-01"),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2029-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2029-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(THIRD)
                        .date(LocalDate.parse("2029-12-31"))
                        .build(),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2000-01-01"))
                        .commonLaw(false)
                        .build(),
                LifeEvent.Separation.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2025-01-01"))
                        .build()));
        var holdco = Corporation.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .shareClasses(List.of(
                        Corporation.ShareClass.Common.builder().id(COMMON).build()))
                .shareholders(List.of(Corporation.Shareholder.builder()
                        .holderId(ALEX)
                        .holdings(List.of(Corporation.Holding.builder()
                                .shareClassId(COMMON)
                                .shares(BigDecimal.valueOf(100))
                                .build()))
                        .build()))
                .build();
        // HoldCo owns only 25% of OpCo (unrelated to OpCo), yet is a shareholder of OpCo; Sam (separated but undivorced
        // spouse of HoldCo's controller Alex) is connected with HoldCo under s. 15(2.1) and s. 251.1(1)(b)(iii).
        var opcoMinority = Corporation.builder()
                .id(OPCO)
                .name("OpCo")
                .shareClasses(List.of(
                        Corporation.ShareClass.Common.builder().id(COMMON).build()))
                .shareholders(List.of(
                        Corporation.Shareholder.builder()
                                .holderId(HOLDCO)
                                .holdings(List.of(Corporation.Holding.builder()
                                        .shareClassId(COMMON)
                                        .shares(BigDecimal.valueOf(25))
                                        .build()))
                                .build(),
                        Corporation.Shareholder.builder()
                                .holderId(THIRD)
                                .holdings(List.of(Corporation.Holding.builder()
                                        .shareClassId(COMMON)
                                        .shares(BigDecimal.valueOf(75))
                                        .build()))
                                .build()))
                .accounts(List.of(DueFromShareholderAccount.builder()
                        .id(DEBT_ID)
                        .name("Due from Sam")
                        .shareholderId(SAM)
                        .advances(List.of(advance("2026-02-01", 12_000)))
                        .build()))
                .build();

        var minorityDebts = run(
                List.of(holdco, opcoMinority), List.of(), List.of(alex(), sam()), events, List.of(ALEX, SAM, THIRD));
        assertThat(minorityDebts.included())
                .extracting(ShareholderDebts.Included::amount)
                .containsExactly(Money.of(12_000));

        // Parent HoldCo owns 100% of OpCo (related corporation under s. 15(2)); OpCo lends to Alex (shareholder of
        // HoldCo).
        var opcoSubsidiary = Corporation.builder()
                .id(OPCO)
                .name("OpCo")
                .shareholders(List.of(
                        Corporation.Shareholder.builder().holderId(HOLDCO).build()))
                .accounts(List.of(DueFromShareholderAccount.builder()
                        .id(DEBT_ID)
                        .name("Due from Alex")
                        .shareholderId(ALEX)
                        .advances(List.of(advance("2026-02-01", 15_000)))
                        .build()))
                .build();

        var subsidiaryDebts = run(
                List.of(holdco, opcoSubsidiary), List.of(), List.of(alex(), sam()), events, List.of(ALEX, SAM, THIRD));
        assertThat(subsidiaryDebts.included())
                .extracting(ShareholderDebts.Included::amount)
                .containsExactly(Money.of(15_000));
    }

    @Test
    void familyTrustRolloutChangesWhoIsConnectedWhenAdvanced() {
        var trustId = TrustId.of("family-trust");
        var trust = Trust.builder()
                .id(trustId)
                .name("Family Trust")
                .created(LocalDate.parse("2020-01-01"))
                .beneficiaries(List.of(
                        Trust.Beneficiary.builder().beneficiaryId(ALEX).build(),
                        Trust.Beneficiary.builder().beneficiaryId(CHILD).build()))
                .rollout(Rollout.builder()
                        .date(LocalDate.parse("2026-06-01"))
                        .distributions(List.of(Rollout.Distribution.builder()
                                .personId(CHILD)
                                .share(com.jagsits.financial.common.Rate.ONE)
                                .build()))
                        .build())
                .build();
        var events = LifeEvents.of(List.of(
                birth(ALEX, "1966-01-01"),
                birth(SAM, "1966-01-01"),
                LifeEvent.Birth.builder()
                        .personId(CHILD)
                        .parents(List.of(ALEX))
                        .date(LocalDate.parse("1995-01-01"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2030-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2030-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(CHILD)
                        .date(LocalDate.parse("2050-12-31"))
                        .build(),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2020-01-01"))
                        .commonLaw(true)
                        .build(),
                LifeEvent.Separation.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2026-07-01"))
                        .build()));
        var holdco = Corporation.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .shareClasses(List.of(
                        Corporation.ShareClass.Common.builder().id(COMMON).build()))
                .shareholders(List.of(Corporation.Shareholder.builder()
                        .holderId(trustId)
                        .holdings(List.of(Corporation.Holding.builder()
                                .shareClassId(COMMON)
                                .shares(BigDecimal.valueOf(100))
                                .build()))
                        .build()))
                .accounts(List.of(DueFromShareholderAccount.builder()
                        .id(DEBT_ID)
                        .name("Due from Sam")
                        .shareholderId(SAM)
                        .advances(List.of(advance("2026-02-01", 8_000), advance("2026-07-02", 12_000)))
                        .build()))
                .build();

        var debts = run(
                List.of(holdco), List.of(trust), List.of(alex(), sam(), child()), events, List.of(ALEX, SAM, CHILD));

        // 2026-02-01: FamilyTrust holds HoldCo, Alex is beneficiary and Sam's common-law partner -> Sam is connected.
        // 2026-07-02: FamilyTrust rolled out to Child (Alex's child only) and Sam separated on 2026-07-01 -> exempt.
        assertThat(debts.included())
                .extracting(ShareholderDebts.Included::amount)
                .containsExactly(Money.of(8_000));
    }

    @Test
    void deathDayLoanSeesShareholderAliveWhilePostDeathEstateLeavesUnconnected() {
        var events = LifeEvents.of(List.of(
                birth(ALEX, "1966-01-01"),
                birth(SAM, "1966-01-01"),
                birth(THIRD, "1966-01-01"),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(SAM)
                        .date(LocalDate.parse("2029-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(THIRD)
                        .date(LocalDate.parse("2029-12-31"))
                        .build(),
                LifeEvent.Union.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2000-01-01"))
                        .commonLaw(false)
                        .giftsToPartnerRevoked(Set.of(ALEX, SAM))
                        .build(),
                LifeEvent.Separation.builder()
                        .first(ALEX)
                        .second(SAM)
                        .date(LocalDate.parse("2020-01-01"))
                        .build()));
        var holdco = Corporation.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .shareClasses(List.of(
                        Corporation.ShareClass.Common.builder().id(COMMON).build()))
                .shareholders(List.of(
                        Corporation.Shareholder.builder()
                                .holderId(ALEX)
                                .holdings(List.of(Corporation.Holding.builder()
                                        .shareClassId(COMMON)
                                        .shares(BigDecimal.valueOf(50))
                                        .build()))
                                .build(),
                        Corporation.Shareholder.builder()
                                .holderId(THIRD)
                                .holdings(List.of(Corporation.Holding.builder()
                                        .shareClassId(COMMON)
                                        .shares(BigDecimal.valueOf(50))
                                        .build()))
                                .build()))
                .accounts(List.of(DueFromShareholderAccount.builder()
                        .id(DEBT_ID)
                        .name("Due from Sam")
                        .shareholderId(SAM)
                        .advances(List.of(advance("2026-12-31", 7_000), advance("2027-02-01", 9_000)))
                        .build()))
                .build();

        var debts = run(
                List.of(holdco),
                List.of(),
                List.of(taxpayer(ALEX, "Alex", 60), taxpayer(SAM, "Sam", 63), taxpayer(THIRD, "Third", 63)),
                events,
                List.of(ALEX, SAM, THIRD));

        // On 2026-12-31, before Alex dies at day's end, Alex is still alive, married (not divorced) to Sam, and holds
        // 50% of HoldCo -> 2026-12-31 loan is taxed. In 2027, Alex's estate holds 50% for Third -> 2027-02-01 loan is
        // exempt.
        assertThat(debts.included())
                .extracting(ShareholderDebts.Included::date, ShareholderDebts.Included::amount)
                .containsExactly(tuple(LocalDate.parse("2026-12-31"), Money.of(7_000)));
    }

    @Test
    void estateHeirIsTaxedWhenEstateHoldsShares() {
        var events = LifeEvents.of(List.of(
                birth(ALEX, "1966-01-01"),
                LifeEvent.Birth.builder()
                        .personId(CHILD)
                        .parents(List.of(ALEX))
                        .date(LocalDate.parse("1995-01-01"))
                        .build(),
                birth(THIRD, "1966-01-01"),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2026-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(CHILD)
                        .date(LocalDate.parse("2050-12-31"))
                        .build(),
                LifeEvent.Death.builder()
                        .personId(THIRD)
                        .date(LocalDate.parse("2030-12-31"))
                        .build()));
        var holdco = Corporation.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .shareClasses(List.of(
                        Corporation.ShareClass.Common.builder().id(COMMON).build()))
                .shareholders(List.of(
                        Corporation.Shareholder.builder()
                                .holderId(ALEX)
                                .holdings(List.of(Corporation.Holding.builder()
                                        .shareClassId(COMMON)
                                        .shares(BigDecimal.valueOf(50))
                                        .build()))
                                .build(),
                        Corporation.Shareholder.builder()
                                .holderId(THIRD)
                                .holdings(List.of(Corporation.Holding.builder()
                                        .shareClassId(COMMON)
                                        .shares(BigDecimal.valueOf(50))
                                        .build()))
                                .build()))
                .accounts(List.of(DueFromShareholderAccount.builder()
                        .id(DEBT_ID)
                        .name("Due from Child")
                        .shareholderId(CHILD)
                        .advances(List.of(advance("2027-02-01", 9_000)))
                        .build()))
                .build();

        var debts = run(
                List.of(holdco),
                List.of(),
                List.of(taxpayer(ALEX, "Alex", 60), child(), taxpayer(THIRD, "Third", 64)),
                events,
                List.of(ALEX, CHILD, THIRD));

        // On 2027-02-01, estateOf(ALEX) holds 50% of HoldCo for estate heirs Child and Third (s. 15(2)(c), s.
        // 251(1)(b)).
        assertThat(debts.included())
                .extracting(ShareholderDebts.Included::date, ShareholderDebts.Included::amount)
                .containsExactly(tuple(LocalDate.parse("2027-12-31"), Money.of(9_000)));
    }

    /**
     * A June 30 lender's window closes a year after the end of its taxation year the advance was lent in (ITA s.
     * 15(2.6): "within one year after the end of the taxation year of the lender or creditor in which the loan was
     * made"): lent May 1, 2026, in the year ending June 30, 2026, by June 30, 2027; lent July 1, 2026, in the year ending
     * June 30, 2027, by June 30, 2028. $10,000 repaid July 15, 2027 is after the first's window (income for 2026, the
     * borrower's year lent, s. 15(2); the repayment deductible, s. 20(1)(j)); $20,000 repaid June 30, 2028 is the second
     * window's last day. A December 31 lender's windows both close December 31, 2027: the first repaid within it, the
     * second's $20,000 income for 2026 and its repayment deductible.
     */
    @Test
    void aJune30LendersWindowsCloseAYearAfterItsYearEnds() {
        var events = LifeEvents.of(List.of(
                birth(ALEX, "1966-01-01"),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2030-12-31"))
                        .build()));
        var debt = DueFromShareholderAccount.builder()
                .id(DEBT_ID)
                .name("Due from Alex")
                .shareholderId(ALEX)
                .advances(List.of(advance("2026-05-01", 10_000), advance("2026-07-01", 20_000)))
                .repayments(List.of(repayment("2027-07-15", 10_000), repayment("2028-06-30", 20_000)))
                .build();
        var december31 = Corporation.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .shareholders(
                        List.of(Corporation.Shareholder.builder().holderId(ALEX).build()))
                .accounts(List.of(debt))
                .build();
        var june30 = december31.withTaxYearEnd(MonthDay.parse("--06-30"));

        var byJune30 = run(List.of(june30), List.of(), List.of(alex()), events, List.of(ALEX));
        assertThat(byJune30.included())
                .extracting(ShareholderDebts.Included::date, ShareholderDebts.Included::amount)
                .containsExactly(tuple(LocalDate.parse("2026-12-31"), Money.of(10_000)));
        assertThat(byJune30.repayments())
                .filteredOn(r -> r.amount().isPositive())
                .extracting(
                        ShareholderDebts.Repaid::date,
                        ShareholderDebts.Repaid::deductible,
                        ShareholderDebts.Repaid::other)
                .containsExactly(
                        tuple(LocalDate.parse("2027-07-15"), Money.of(10_000), Money.ZERO),
                        tuple(LocalDate.parse("2028-06-30"), Money.ZERO, Money.of(20_000)));

        var byDecember31 = run(List.of(december31), List.of(), List.of(alex()), events, List.of(ALEX));
        assertThat(byDecember31.included())
                .extracting(ShareholderDebts.Included::date, ShareholderDebts.Included::amount)
                .containsExactly(tuple(LocalDate.parse("2026-12-31"), Money.of(20_000)));
        assertThat(byDecember31.repayments())
                .filteredOn(r -> r.amount().isPositive())
                .extracting(
                        ShareholderDebts.Repaid::date,
                        ShareholderDebts.Repaid::deductible,
                        ShareholderDebts.Repaid::other)
                .containsExactly(
                        tuple(LocalDate.parse("2027-07-15"), Money.ZERO, Money.of(10_000)),
                        tuple(LocalDate.parse("2028-06-30"), Money.of(20_000), Money.ZERO));
    }

    /**
     * Interest the borrower pays on $100,000 lent January 1, 2026 at 5%: $5,000 for 2026, paid January 15, 2027. A June
     * 30 lender includes what accrued to its year end (ITA s. 12(3): interest "that accrues to it to the end of the
     * year"): January 1 to June 30, 2026, 181 days of 365, $5,000 x 181 / 365 = $2,479.45 at June 30, 2026, owed to it
     * until paid; the rest, $2,520.55, in its year ending June 30, 2027, received in it on January 15, 2027. A December
     * 31 lender includes all $5,000 at December 31, 2026, none the day paid.
     */
    @Test
    void aJune30LenderIncludesInterestAccruedToItsYearEnd() {
        var events = LifeEvents.of(List.of(
                birth(ALEX, "1966-01-01"),
                LifeEvent.Death.builder()
                        .personId(ALEX)
                        .date(LocalDate.parse("2030-12-31"))
                        .build()));
        var december31 = Corporation.builder()
                .id(HOLDCO)
                .name("HoldCo")
                .shareholders(
                        List.of(Corporation.Shareholder.builder().holderId(ALEX).build()))
                .accounts(List.of(DueFromShareholderAccount.builder()
                        .id(DEBT_ID)
                        .name("Due from Alex")
                        .shareholderId(ALEX)
                        .advances(List.of(advance("2026-01-01", 100_000)))
                        .interestPaid(List.of(DueFromShareholderAccount.InterestPaid.builder()
                                .year(Year.of(2026))
                                .date(LocalDate.parse("2027-01-15"))
                                .amount(Money.of(5_000))
                                .build()))
                        .build()))
                .build();
        var june30 = december31.withTaxYearEnd(MonthDay.parse("--06-30"));

        var byJune30 = run(List.of(june30), List.of(), List.of(alex()), events, List.of(ALEX));
        assertThat(byJune30.interestPaid()).singleElement().satisfies(paid -> {
            assertThat(paid.accrued())
                    .containsExactly(ShareholderDebts.Accrued.builder()
                            .date(LocalDate.parse("2026-06-30"))
                            .income(Money.of("2479.45"))
                            .build());
            assertThat(paid.income()).isEqualTo(Money.of("2520.55"));
            assertThat(paid.date()).isEqualTo(LocalDate.parse("2027-01-15"));
            assertThat(paid.amount()).isEqualTo(Money.of(5_000));
        });

        var byDecember31 = run(List.of(december31), List.of(), List.of(alex()), events, List.of(ALEX));
        assertThat(byDecember31.interestPaid()).singleElement().satisfies(paid -> {
            assertThat(paid.accrued())
                    .containsExactly(ShareholderDebts.Accrued.builder()
                            .date(LocalDate.parse("2026-12-31"))
                            .income(Money.of(5_000))
                            .build());
            assertThat(paid.income()).isEqualTo(Money.ZERO);
        });
    }

    private ShareholderDebts run(
            List<Corporation> corporations,
            List<Trust> trusts,
            List<Taxpayer> taxpayers,
            LifeEvents events,
            List<PersonId> individuals) {
        LocalDate start = LocalDate.parse("2026-01-01");
        var normalized = corporations.stream()
                .map(c -> c.withAccounts(c.getAccounts().stream()
                        .map(a -> a instanceof DueFromShareholderAccount d
                                ? d.startingOn(start, LocalDate.parse("2025-12-31"))
                                : a)
                        .toList()))
                .toList();
        var shareholders = Shareholders.of(trusts, normalized, events, SharesAtDeaths.NONE);
        var associations = Associations.of(Associations.Inputs.builder()
                .calculator(associationCalculator)
                .corporations(normalized)
                .events(events)
                .individuals(individuals)
                .trusts(year -> trusts.stream()
                        .map(t -> com.jagsits.financial.corporate.association.AssociationRequest.Trust.builder()
                                .id(t.getId())
                                .beneficiaries(t.getBeneficiaries().stream()
                                        .map(b -> com.jagsits.financial.corporate.association.AssociationRequest.Trust
                                                .Beneficiary.builder()
                                                .id(b.getBeneficiaryId())
                                                .discretionary(!t.getTrustType().isLifetimeBenefit())
                                                .build())
                                        .toList())
                                .build())
                        .toList())
                .shareholders(shareholders)
                .prescribedRateOn(_ -> com.jagsits.financial.common.Rate.ZERO)
                .opening(Year.of(2026))
                .build());
        var timeline = Timeline.of(LocalDate.parse("2026-01-01"), taxpayers);
        var chequing = ChequingAccount.builder()
                .id(AccountId.of("cash"))
                .name("Cash")
                .ownerId(ALEX)
                .cashFlowAccount(true)
                .build();
        return new ShareholderDebts(
                normalized,
                List.of(chequing),
                List.of(),
                trusts,
                taxpayers,
                List.of(),
                timeline,
                events,
                associations,
                calculator);
    }

    private static LifeEvent.Birth birth(PersonId id, String date) {
        return LifeEvent.Birth.builder()
                .personId(id)
                .parents(List.of())
                .date(LocalDate.parse(date))
                .build();
    }

    private static DueFromShareholderAccount.Advance advance(String date, long amount) {
        LocalDate lent = LocalDate.parse(date);
        return DueFromShareholderAccount.Advance.builder()
                .year(Year.from(lent))
                .date(lent)
                .amount(Money.of(amount))
                .build();
    }

    private static DueFromShareholderAccount.Repayment repayment(String date, long amount) {
        return DueFromShareholderAccount.Repayment.builder()
                .date(LocalDate.parse(date))
                .amount(Money.of(amount))
                .build();
    }

    private static Taxpayer alex() {
        return taxpayer(ALEX, "Alex", 64);
    }

    private static Taxpayer sam() {
        return taxpayer(SAM, "Sam", 64);
    }

    private static Taxpayer child() {
        return Taxpayer.builder()
                .id(CHILD)
                .name("Child")
                .birthDate(LocalDate.parse("1995-01-01"))
                .retirementDate(LocalDate.parse("2060-01-01"))
                .lifeExpectancy(55)
                .build();
    }

    private static Taxpayer taxpayer(PersonId id, String name, int lifeExpectancy) {
        return Taxpayer.builder()
                .id(id)
                .name(name)
                .birthDate(LocalDate.parse("1966-01-01"))
                .retirementDate(LocalDate.parse("2025-12-31"))
                .lifeExpectancy(lifeExpectancy)
                .build();
    }
}
