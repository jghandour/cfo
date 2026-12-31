package com.jagsits.financial.corporate.tax;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.corporate.tax.CorporateTaxTestUtils.calculate;
import static com.jagsits.financial.corporate.tax.CorporateTaxTestUtils.request;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.math.BigDecimal;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Corporate tax validation refusals (normalizer and electing calculator), asserting each refused field path and
 * message.
 */
class CorporateTaxValidationRefusalsTest implements WithAssertions {

    private static final ShareClassId COMMON = ShareClassId.of("common");

    private void assertRefused(CorporateTaxRequest request, ValidationError... expected) {
        assertThatThrownBy(() -> calculate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
    }

    private static ValidationError error(String field, String message) {
        return ValidationError.of(field, message);
    }

    private static CorporateTaxYear.CorporateTaxYearBuilder corp(String id) {
        return CorporateTaxYear.builder().id(CorporationId.of(id));
    }

    private static CorporateTaxRequest requestFor(Year year, CorporateTaxYear... corporations) {
        return CorporateTaxRequest.builder()
                .year(year)
                .corporations(List.of(corporations))
                .build();
    }

    private static NotionalAccounts notional(Money grip, Money eligibleRdtoh, Money nonEligibleRdtoh, Money cda) {
        return NotionalAccounts.of(NotionalAccounts.Given.builder()
                .grip(grip)
                .eligibleRdtoh(eligibleRdtoh)
                .nonEligibleRdtoh(nonEligibleRdtoh)
                .cda(cda)
                .build());
    }

    private static WindUpYear.Shareholder soleHolder(
            String holderId, String classId, long shares, Money acb, Money dividendsReceived) {
        return WindUpYear.Shareholder.builder()
                .corporationId(CorporationId.of(holderId))
                .holdings(List.of(WindUpYear.Holding.builder()
                        .shareClassId(ShareClassId.of(classId))
                        .shares(BigDecimal.valueOf(shares))
                        .adjustedCostBase(acb)
                        .dividendsReceived(dividendsReceived)
                        .build()))
                .build();
    }

    private static WindUpYear.Shareholder soleHolder(String holderId, String classId, long shares) {
        return soleHolder(holderId, classId, shares, Money.ZERO, Money.ZERO);
    }

    private static Shareholdings votingCommonShareholdings(String corpId, String classId, String... holdersAndShares) {
        var shareholders = new ArrayList<Shareholding>();
        for (int i = 0; i < holdersAndShares.length; i += 2) {
            shareholders.add(Shareholding.builder()
                    .holderId(CorporationId.of(holdersAndShares[i]))
                    .shareClassId(ShareClassId.of(classId))
                    .shares(new BigDecimal(holdersAndShares[i + 1]))
                    .build());
        }
        return Shareholdings.builder()
                .corporationId(CorporationId.of(corpId))
                .shareClasses(List.of(ShareClass.builder()
                        .id(ShareClassId.of(classId))
                        .voting(true)
                        .common(true)
                        .issuedShares(BigDecimal.valueOf(100))
                        .build()))
                .shareholders(shareholders)
                .build();
    }

    @Test
    void yearAndIds() {
        var req = requestFor(
                Year.of(1999),
                CorporateTaxYear.builder().id(CorporationId.of(" ")).build(),
                CorporateTaxYear.builder().build());
        assertRefused(
                req,
                error("corporations[0].id", "must not be blank"),
                error("year", "must be greater than or equal to 2000"),
                error("year", "must be 2026 or later: no earlier year's figures are stored"),
                error("corporations[1].id", "must not be null"));
    }

    @Test
    void yearBeforeFirstStoredTable() {
        var req = requestFor(
                Year.of(2025),
                corp("investco")
                        .name("InvestCo")
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .interest(money("60000"))
                                .capitalGains(money("80000"))
                                .build())
                        .dividendsReceived(List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(CorporationId.of("portfolio"))
                                .dividends(Dividends.of(DividendType.ELIGIBLE, money("100000")))
                                .build()))
                        .dividendsPaid(Dividends.NONE.toBuilder()
                                .eligible(money("30000"))
                                .nonEligible(money("60000"))
                                .build())
                        .build(),
                corp("opco").name("OpCo").activeBusinessIncome(money("700000")).build());
        assertRefused(req, error("year", "must be 2026 or later: no earlier year's figures are stored"));
    }

    @Test
    void corporationNull() {
        var req = CorporateTaxRequest.builder()
                .year(Year.of(2026))
                .corporations(Arrays.asList(corp("opco").name("OpCo").build(), null))
                .build();
        assertRefused(req, error("corporations[1]", "must not be null"));
    }

    @Test
    void corporationsBasicFieldAndKnownPayerErrors() {
        var req = request(
                corp("a")
                        .opening(Opening.builder().nonCapitalLosses(money("-1")).build())
                        .dividendsReceived(List.of(
                                TaxableDividendReceived.builder()
                                        .fromCorporationId(CorporationId.of("a"))
                                        .build(),
                                TaxableDividendReceived.builder()
                                        .fromCorporationId(CorporationId.of("c"))
                                        .payer(PayerYear.builder()
                                                .taxableDividendsPaid(money("1000"))
                                                .build())
                                        .dividends(Dividends.of(DividendType.CAPITAL, money("-5")))
                                        .build()))
                        .dividendsPaid(Dividends.of(DividendType.ELIGIBLE, money("-1")))
                        .build(),
                corp("b")
                        .dividendsReceived(List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(CorporationId.of("c"))
                                .build()))
                        .build(),
                corp("c")
                        .dividendsReceived(List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(CorporationId.of("b"))
                                .build()))
                        .build());
        assertRefused(
                req,
                error("corporations[0].opening.nonCapitalLosses", "must be greater than or equal to 0"),
                error("corporations[0].dividendsPaid.eligible", "must be greater than or equal to 0"),
                error("corporations[0].dividendsReceived[0].fromCorporationId", "must be another corporation's id"),
                error(
                        "corporations[0].dividendsReceived[1].payer",
                        "must be left out for a corporation in the request"),
                error("corporations[0].dividendsReceived[1].dividends.capital", "must be greater than or equal to 0"));
    }

    @Test
    void dividendCycle() {
        var req = request(
                corp("b")
                        .dividendsReceived(List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(CorporationId.of("c"))
                                .build()))
                        .build(),
                corp("c")
                        .dividendsReceived(List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(CorporationId.of("b"))
                                .build()))
                        .build());
        assertRefused(req, error("corporations", "dividends between corporations can't go in a circle"));
    }

    @Test
    void cdaNotItsParts() {
        var req = request(corp("holdco")
                .name("HoldCo")
                .opening(Opening.builder()
                        .notional(NotionalAccounts.builder()
                                .grip(Money.ZERO)
                                .eligibleRdtoh(Money.ZERO)
                                .nonEligibleRdtoh(Money.ZERO)
                                .cda(money("10000"))
                                .cdaNetGains(money("4000"))
                                .cdaLifeInsurance(Money.ZERO)
                                .cdaCapitalDividendsReceived(money("5000"))
                                .cdaCapitalDividendsPaid(Money.ZERO)
                                .build())
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].opening.notional.cdaItsParts",
                        "cda must be cdaNetGains and cdaLifeInsurance above nil, plus cdaCapitalDividendsReceived,"
                                + " less cdaCapitalDividendsPaid"));
    }

    @Test
    void openingDividendsPastNotionalAccounts() {
        var req = request(corp("holdco")
                .opening(Opening.builder()
                        .notional(notional(money("10000"), money("1000"), money("3000"), null))
                        .eligibleDividendsPaid(money("20000"))
                        .dividendRefundFromEligibleRdtoh(money("4000"))
                        .dividendRefundFromNonEligibleRdtoh(money("3000"))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].opening.eligibleDividendsPaid",
                        "must not be more than notional.grip, which it comes off"),
                error(
                        "corporations[0].opening.dividendRefundFromEligibleRdtoh",
                        "must not be more than notional.eligibleRdtoh, which it comes off"));
    }

    @Test
    void openingTaxYears() {
        var req = request(
                corp("after-the-start")
                        .name("After the start")
                        .activeBusinessIncome(money("100000"))
                        .opening(Opening.builder()
                                .federalTax(money("10000"))
                                .taxYearStart(day("2026-02-01"))
                                .build())
                        .build(),
                corp("full-year-with-a-longer-one")
                        .name("Full year with a longer one")
                        .activeBusinessIncome(money("100000"))
                        .opening(Opening.builder()
                                .federalTax(money("10000"))
                                .taxYearStart(day("2025-01-01"))
                                .lastYearOfMoreThan182Days(Opening.LastYearOfMoreThan182Days.builder()
                                        .taxYearStart(day("2024-01-01"))
                                        .taxYearEnd(day("2024-12-31"))
                                        .federalTax(money("20000"))
                                        .provincialTax(money("5000"))
                                        .build())
                                .build())
                        .build(),
                corp("longer-one-overlaps")
                        .name("Longer one overlaps")
                        .activeBusinessIncome(money("100000"))
                        .opening(Opening.builder()
                                .federalTax(money("10000"))
                                .taxYearStart(day("2025-09-01"))
                                .lastYearOfMoreThan182Days(Opening.LastYearOfMoreThan182Days.builder()
                                        .taxYearStart(day("2024-09-15"))
                                        .taxYearEnd(day("2025-09-14"))
                                        .federalTax(money("20000"))
                                        .provincialTax(money("5000"))
                                        .build())
                                .build())
                        .build());
        assertRefused(
                req,
                error("corporations[0].opening.taxYearStart", "must be before the tax year's start"),
                error(
                        "corporations[1].opening.lastYearOfMoreThan182Days",
                        "must be left out where last year has 183 days or more (Income Tax Regulations s. 5301(3)"
                                + " reads it only for a shorter one)"),
                error(
                        "corporations[2].opening.lastYearOfMoreThan182Days.taxYearEnd",
                        "must be before last year's start"));
    }

    @Test
    void openingTaxableIncomeMissingWhenInstalmentsRequired() {
        var req = request(corp("opco")
                .name("OpCo")
                .activeBusinessIncome(money("300000"))
                .opening(Opening.builder()
                        .federalTax(money("24000"))
                        .provincialTax(money("9000"))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].opening.taxableIncome",
                        "must be given: s. 157(1.2)(a) reads the preceding year's taxable income"));
    }

    @Test
    void instalmentOptionWithoutEstimate() {
        var req = request(corp("opco")
                .activeBusinessIncome(money("200000"))
                .instalmentOption(InstalmentOption.ESTIMATED_TAX)
                .opening(Opening.builder().federalTax(money("12000")).build())
                .build());
        assertRefused(req, error("corporations[0].estimatedTax", "must be given: option 1 pays by the estimate"));
    }

    @Test
    void earlierYearRemunerationPaidAfterTheYear() {
        var req = request(corp("opco")
                .earlierYearsRemunerationPaid(List.of(EarlierYearRemuneration.builder()
                        .year(Year.of(2025))
                        .amount(money("1000"))
                        .paymentDate(day("2028-01-05"))
                        .build()))
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].earlierYearsRemunerationPaid[0].paymentDate",
                        "must be an earlier year paid in the request's year"));
    }

    @Test
    void earlierYearRemunerationPaidInItsOwnYear() {
        var req = request(corp("opco")
                .earlierYearsRemunerationPaid(List.of(EarlierYearRemuneration.builder()
                        .year(Year.of(2026))
                        .amount(money("1000"))
                        .paymentDate(day("2027-07-01"))
                        .build()))
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].earlierYearsRemunerationPaid[0].year",
                        "must be an earlier year paid in the request's year"),
                error(
                        "corporations[0].earlierYearsRemunerationPaid[0].paymentDate",
                        "must be an earlier year paid in the request's year"));
    }

    @Test
    void associatedInterestOverInterestAndExpenses() {
        var req = request(
                corp("opco")
                        .associatedGroup("group")
                        .activeBusinessIncome(money("100000"))
                        .build(),
                corp("holdco")
                        .associatedGroup("group")
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .interest(money("10000"))
                                .expenses(money("500"))
                                .build())
                        .fromAssociatedCorporations(List.of(IncomeFromAssociatedCorporation.builder()
                                .payerId(CorporationId.of("opco"))
                                .deductiblePortion(money("12000"))
                                .expenses(money("600"))
                                .build()))
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[1].fromAssociatedCorporations",
                        "deductible portions must be at most investmentIncome.interest plus T5 slip interest"),
                error(
                        "corporations[1].fromAssociatedCorporations",
                        "expenses must be at most investmentIncome.expenses"));
    }

    @Test
    void associatedInterestPayerNotAssociated() {
        var req = request(
                corp("holdco")
                        .associatedGroup("group")
                        .investmentIncome(CorporateInvestmentIncome.builder()
                                .interest(money("50000"))
                                .build())
                        .fromAssociatedCorporations(List.of(IncomeFromAssociatedCorporation.builder()
                                .payerId(CorporationId.of("other"))
                                .deductiblePortion(money("20000"))
                                .build()))
                        .build(),
                corp("other")
                        .associatedGroup("another-group")
                        .activeBusinessIncome(money("50000"))
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].fromAssociatedCorporations[0].payerId",
                        "must be a corporation it's associated with in the year (s. 129(6))"));
    }

    @Test
    void businessLimitAssignedPastALessB() {
        var req = request(
                corp("opco")
                        .name("OpCo")
                        .activeBusinessIncome(money("400000"))
                        .businessLimitAssignments(Map.of(
                                CorporationId.of("servco"),
                                BusinessLimitAssignment.builder()
                                        .incomePaid(money("120000"))
                                        .incomeProvidedDirectly(money("120000"))
                                        .deductibleAgainstSpecifiedIncome(money("20000"))
                                        .amount(money("110000"))
                                        .build()))
                        .build(),
                corp("servco")
                        .name("ServCo")
                        .activeBusinessIncome(money("120000"))
                        .incomeFromPrivateCorporations(Map.of(
                                CorporationId.of("opco"),
                                IncomeFromPrivateCorporation.builder()
                                        .income(money("120000"))
                                        .build()))
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].businessLimitAssignments[servco].amount",
                        "must not exceed incomeProvidedDirectly less deductibleAgainstSpecifiedIncome: ITA s."
                                + " 125(3.2)(c)"));
    }

    @Test
    void businessLimitAssignedPastTheDirectPart() {
        var req = request(
                corp("opco")
                        .name("OpCo")
                        .activeBusinessIncome(money("400000"))
                        .businessLimitAssignments(Map.of(
                                CorporationId.of("servco"),
                                BusinessLimitAssignment.builder()
                                        .incomePaid(money("120000"))
                                        .incomeProvidedDirectly(money("90000"))
                                        .deductibleAgainstSpecifiedIncome(money("20000"))
                                        .amount(money("70001"))
                                        .build()))
                        .build(),
                corp("servco")
                        .name("ServCo")
                        .activeBusinessIncome(money("120000"))
                        .incomeFromPrivateCorporations(Map.of(
                                CorporationId.of("opco"),
                                IncomeFromPrivateCorporation.builder()
                                        .income(money("120000"))
                                        .build()))
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].businessLimitAssignments[servco].amount",
                        "must not exceed incomeProvidedDirectly less deductibleAgainstSpecifiedIncome: ITA s."
                                + " 125(3.2)(c)"));
    }

    @Test
    void businessLimitAssignedYearsNotMeeting() {
        var req = request(
                corp("opco")
                        .name("OpCo")
                        .activeBusinessIncome(money("400000"))
                        .businessLimitAssignments(Map.of(
                                CorporationId.of("servco"),
                                BusinessLimitAssignment.builder()
                                        .incomePaid(money("120000"))
                                        .incomeProvidedDirectly(money("120000"))
                                        .deductibleAgainstSpecifiedIncome(money("20000"))
                                        .amount(money("100000"))
                                        .build()))
                        .build(),
                corp("servco")
                        .name("ServCo")
                        .activeBusinessIncome(money("120000"))
                        .incomeFromPrivateCorporations(Map.of(
                                CorporationId.of("opco"),
                                IncomeFromPrivateCorporation.builder()
                                        .income(money("120000"))
                                        .build()))
                        .taxYearStart(day("2025-07-01"))
                        .taxYearEnd(day("2026-06-30"))
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].businessLimitAssignments[servco]",
                        "must be a taxation year the assigner's ends in: ITA s. 125(3.2)(b)"));
    }

    @Test
    void businessLimitShareOnSomeMembers() {
        var req = request(
                corp("a")
                        .name("A")
                        .associatedGroup("family")
                        .businessLimitShare(Rate.of("0.5"))
                        .activeBusinessIncome(money("300000"))
                        .build(),
                corp("b")
                        .name("B")
                        .associatedGroup("family")
                        .activeBusinessIncome(money("200000"))
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[1].businessLimitShare",
                        "must be given on every member: Schedule 23 assigns the group's business limit (s. 125(3))"));
    }

    @Test
    void foreignTaxDeductionOverTaxPaid() {
        var req = request(corp("holdco")
                .investmentIncome(CorporateInvestmentIncome.builder()
                        .foreignNonBusinessIncome(money("10000"))
                        .foreignNonBusinessTaxPaid(money("1500"))
                        .build())
                .claims(Claims.builder()
                        .foreignNonBusinessIncomeTaxDeducted(money("1600"))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].claims.foreignNonBusinessIncomeTaxDeducted",
                        "must be at most the foreign non-business tax paid on the foreign income from property"));
    }

    @Test
    void artificialDesignationElected() {
        var req = request(corp("holdco")
                .name("HoldCo")
                .dividendsPaid(Dividends.of(DividendType.ELIGIBLE, money("10000")))
                .artificialEligibleDesignation(true)
                .excessiveDesignationElected(money("4000"))
                .excessiveDesignationClaims(List.of(ExcessiveDesignationClaim.builder()
                        .date(day("2026-06-30"))
                        .eligibleDividend(money("10000"))
                        .claimed(money("4000"))
                        .build()))
                .opening(Opening.builder()
                        .notional(notional(money("5000"), null, null, null))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].excessiveDesignationClaims",
                        "must be left out: no election under subsection 185.1(2) is made on a designation that"
                                + " artificialEligibleDesignation describes"),
                error(
                        "corporations[0].excessiveDesignationElected",
                        "must be left out: no election under subsection 185.1(2) is made on a designation that"
                                + " artificialEligibleDesignation describes"));
    }

    @Test
    void claimPastItsDividend() {
        var req = request(corp("opco")
                .dividendsPaid(Dividends.of(DividendType.ELIGIBLE, money("60000")))
                .excessiveDesignationClaims(List.of(ExcessiveDesignationClaim.builder()
                        .date(day("2026-03-31"))
                        .eligibleDividend(money("30000"))
                        .claimed(money("35000"))
                        .build()))
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].excessiveDesignationClaims[0].claimed",
                        "must not be more than its eligibleDividend"));
    }

    @Test
    void claimsPastTheDividendsPaid() {
        var req = request(corp("opco")
                .dividendsPaid(Dividends.of(DividendType.ELIGIBLE, money("50000")))
                .excessiveDesignationClaims(List.of(
                        ExcessiveDesignationClaim.builder()
                                .date(day("2026-03-31"))
                                .eligibleDividend(money("30000"))
                                .claimed(money("10000"))
                                .build(),
                        ExcessiveDesignationClaim.builder()
                                .date(day("2026-06-30"))
                                .eligibleDividend(money("30000"))
                                .claimed(money("5000"))
                                .build()))
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].excessiveDesignationClaims",
                        "their eligibleDividend must add up to no more than dividendsPaid.eligible"));
    }

    @Test
    void excessiveDesignationClaims() {
        var req = request(
                corp("holdco")
                        .dividendsReceived(List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(CorporationId.of("opco"))
                                .dividends(Dividends.of(DividendType.ELIGIBLE, money("30000")))
                                .eligibleDividends(List.of(EligibleDividendReceived.builder()
                                        .date(day("2026-06-30"))
                                        .amount(money("20000"))
                                        .build()))
                                .build()))
                        .build(),
                corp("opco")
                        .dividendsPaid(Dividends.of(DividendType.ELIGIBLE, money("60000")))
                        .excessiveDesignationElected(money("30000"))
                        .excessiveDesignationClaims(List.of(
                                ExcessiveDesignationClaim.builder()
                                        .date(day("2026-03-31"))
                                        .eligibleDividend(money("30000"))
                                        .claimed(money("20000"))
                                        .build(),
                                ExcessiveDesignationClaim.builder()
                                        .eligibleDividend(money("30000"))
                                        .claimed(money("-5000"))
                                        .build()))
                        .build());
        assertRefused(
                req,
                error("corporations[0].dividendsReceived[0].eligibleDividends", "must add up to dividends.eligible"),
                error("corporations[1].excessiveDesignationClaims[1].date", "must not be null"),
                error(
                        "corporations[1].excessiveDesignationElected",
                        "must be the total claimed in excessiveDesignationClaims"),
                error("corporations[1].excessiveDesignationClaims[1].claimed", "must be greater than or equal to 0"));
    }

    @Test
    void capitalDividendsReceived() {
        var req = request(
                corp("holdco")
                        .dividendsReceived(List.of(
                                TaxableDividendReceived.builder()
                                        .fromCorporationId(CorporationId.of("opco"))
                                        .dividends(Dividends.of(DividendType.CAPITAL, money("10000")))
                                        .capitalDividends(List.of(
                                                CapitalDividendReceived.builder()
                                                        .date(day("2026-03-31"))
                                                        .amount(money("6000"))
                                                        .build(),
                                                CapitalDividendReceived.builder()
                                                        .amount(money("3000"))
                                                        .build()))
                                        .build(),
                                TaxableDividendReceived.builder()
                                        .fromCorporationId(CorporationId.of("opco"))
                                        .dividends(Dividends.of(DividendType.CAPITAL, money("10000")))
                                        .capitalDividends(List.of(
                                                CapitalDividendReceived.builder()
                                                        .date(day("2026-03-31"))
                                                        .amount(money("6000"))
                                                        .build(),
                                                CapitalDividendReceived.builder()
                                                        .date(day("2026-06-30"))
                                                        .amount(money("-1"))
                                                        .build()))
                                        .build()))
                        .build(),
                corp("opco")
                        .dividendsPaid(Dividends.of(DividendType.CAPITAL, money("20000")))
                        .build());
        assertRefused(
                req,
                error("corporations[0].dividendsReceived[1].capitalDividends", "must add up to dividends.capital"),
                error("corporations[0].dividendsReceived[0].capitalDividends", "must add up to dividends.capital"),
                error(
                        "corporations[0].dividendsReceived[1].capitalDividends[1].amount",
                        "must be greater than or equal to 0"),
                error("corporations[0].dividendsReceived[0].capitalDividends[1].date", "must not be null"));
    }

    @Test
    void capitalPartPastTheDividend() {
        var req = request(
                corp("opco")
                        .dividendsPaid(Dividends.of(DividendType.CAPITAL, money("50000")))
                        .capitalDividendAccountDays(List.of(CdaDay.builder()
                                .date(day("2026-06-30"))
                                .capitalDividendsPaid(money("50000"))
                                .separateDividend(true)
                                .build()))
                        .build(),
                corp("holdco")
                        .dividendsReceived(List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(CorporationId.of("opco"))
                                .payerShareholdings(votingCommonShareholdings("opco", "b", "holdco", "100"))
                                .dividends(Dividends.of(DividendType.CAPITAL, money("60000")))
                                .capitalDividends(List.of(CapitalDividendReceived.builder()
                                        .date(day("2026-06-30"))
                                        .amount(money("60000"))
                                        .build()))
                                .build()))
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[1].dividendsReceived[0].capitalDividends[0].amount",
                        "must not be more than the payer's dividends that day"));
    }

    @Test
    void eligiblePartPastTheDividend() {
        var req = request(
                corp("opco")
                        .dividendsPaid(Dividends.of(DividendType.ELIGIBLE, money("60000")))
                        .excessiveDesignationClaims(List.of(ExcessiveDesignationClaim.builder()
                                .date(day("2026-06-30"))
                                .eligibleDividend(money("30000"))
                                .claimed(money("5000"))
                                .build()))
                        .build(),
                corp("holdco")
                        .dividendsReceived(List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(CorporationId.of("opco"))
                                .payerShareholdings(votingCommonShareholdings("opco", "b", "holdco", "100"))
                                .dividends(Dividends.of(DividendType.ELIGIBLE, money("40000")))
                                .eligibleDividends(List.of(EligibleDividendReceived.builder()
                                        .date(day("2026-06-30"))
                                        .amount(money("40000"))
                                        .build()))
                                .build()))
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[1].dividendsReceived[0].eligibleDividends[0].amount",
                        "must not be more than the payer's dividends that day"));
    }

    @Test
    void dividendThroughTrustByDay() {
        var req = request(
                corp("opco")
                        .dividendsPaid(Dividends.NONE.toBuilder()
                                .capital(money("10000"))
                                .eligible(money("60000"))
                                .build())
                        .build(),
                corp("holdco")
                        .dividendsReceived(List.of(
                                TaxableDividendReceived.builder()
                                        .fromCorporationId(CorporationId.of("opco"))
                                        .designatedByTrustId(TrustId.of("family-trust"))
                                        .dividends(Dividends.of(DividendType.ELIGIBLE, money("30000")))
                                        .eligibleDividends(List.of(EligibleDividendReceived.builder()
                                                .date(day("2026-07-01"))
                                                .amount(money("30000"))
                                                .build()))
                                        .build(),
                                TaxableDividendReceived.builder()
                                        .fromCorporationId(CorporationId.of("opco"))
                                        .designatedByTrustId(TrustId.of("family-trust"))
                                        .dividends(Dividends.of(DividendType.CAPITAL, money("5000")))
                                        .capitalDividends(List.of(CapitalDividendReceived.builder()
                                                .date(day("2026-07-01"))
                                                .amount(money("5000"))
                                                .build()))
                                        .build()))
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[1].dividendsReceived[1].capitalDividends",
                        "must be left out of a dividend designated by a trust: taken as the trust designated it, the"
                                + " payer's separate dividends already among it"),
                error(
                        "corporations[1].dividendsReceived[1].dividends.capital",
                        "must be nil: a trust designates taxable dividends only (s. 104(19)); a capital dividend it"
                                + " pays out is no dividend received"),
                error(
                        "corporations[1].dividendsReceived[0].eligibleDividends",
                        "must be left out of a dividend designated by a trust: taken as the trust designated it, the"
                                + " payer's separate dividends already among it"));
    }

    @Test
    void dividendThroughTrustCapital() {
        var req = request(
                corp("opco")
                        .dividendsPaid(Dividends.NONE.toBuilder()
                                .capital(money("10000"))
                                .nonEligible(money("100000"))
                                .build())
                        .build(),
                corp("holdco")
                        .dividendsReceived(List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(CorporationId.of("opco"))
                                .designatedByTrustId(TrustId.of("family-trust"))
                                .dividends(Dividends.NONE.toBuilder()
                                        .capital(money("5000"))
                                        .nonEligible(money("50000"))
                                        .build())
                                .build()))
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[1].dividendsReceived[0].dividends.capital",
                        "must be nil: a trust designates taxable dividends only (s. 104(19)); a capital dividend it"
                                + " pays out is no dividend received"));
    }

    @Test
    void dividendsReceivedPastThePayerPaid() {
        var req = request(corp("holdco")
                .name("HoldCo")
                .dividendsReceived(List.of(TaxableDividendReceived.builder()
                        .fromCorporationId(CorporationId.of("opco"))
                        .payerShareholdings(votingCommonShareholdings("opco", "common", "holdco", "100"))
                        .payer(PayerYear.builder()
                                .taxableDividendsPaid(money("1000"))
                                .build())
                        .dividends(Dividends.of(DividendType.NON_ELIGIBLE, money("1001")))
                        .build()))
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].dividendsReceived[0].payer.taxableDividendsPaid",
                        "must be at least the dividends received from the payer in its taxation year: s. 186(1)(b)"
                                + " reaches the share of what it paid"));
    }

    @Test
    void partIVRefundedInTheSeries() {
        var req = request(corp("holdco")
                .name("HoldCo")
                .dividendsReceived(List.of(
                        TaxableDividendReceived.builder()
                                .fromCorporationId(CorporationId.of("pubco"))
                                .dividends(Dividends.of(DividendType.NON_ELIGIBLE, money("10000")))
                                .safeIncome(money("4000"))
                                .partIVRefundedInTheSeries(money("4000"))
                                .build(),
                        TaxableDividendReceived.builder()
                                .fromCorporationId(CorporationId.of("pubco2"))
                                .dividends(Dividends.of(DividendType.NON_ELIGIBLE, money("1000")))
                                .partIVRefundedInTheSeries(money("100"))
                                .build()))
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].dividendsReceived[1].partIVRefundedInTheSeries",
                        "must be given only with safeIncome or from a payer that gives its openingSafeIncome: s."
                                + " 55(2) is what reads it"),
                error(
                        "corporations[0].dividendsReceived[0].partIVRefundedInTheSeries",
                        "must be at most the Part IV tax in respect of the dividend (s. 186(1)): s. 55(2) leaves a"
                                + " dividend the portion subject to it not refunded"));
    }

    @Test
    void receivedOnOutsideTheYear() {
        var req = request(corp("holdco")
                .name("HoldCo")
                .dividendsReceived(List.of(TaxableDividendReceived.builder()
                        .fromCorporationId(CorporationId.of("pubco"))
                        .dividends(Dividends.of(DividendType.NON_ELIGIBLE, money("10000")))
                        .safeIncome(money("4000"))
                        .receivedOn(day("2025-12-31"))
                        .build()))
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].dividendsReceived[0].receivedOn",
                        "must be a day of the corporation's taxation year"));
    }

    @Test
    void receivedOnWithoutSafeIncome() {
        var req = request(corp("holdco")
                .name("HoldCo")
                .dividendsReceived(List.of(TaxableDividendReceived.builder()
                        .fromCorporationId(CorporationId.of("pubco"))
                        .dividends(Dividends.of(DividendType.NON_ELIGIBLE, money("1000")))
                        .receivedOn(day("2026-03-01"))
                        .build()))
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].dividendsReceived[0].receivedOn",
                        "must be given only with safeIncome or from a payer that gives its openingSafeIncome: s."
                                + " 55(2) is what reads it"));
    }

    @Test
    void payerShareholdingsWrongCorporation() {
        var req = request(
                corp("holdco")
                        .dividendsReceived(List.of(TaxableDividendReceived.builder()
                                .fromCorporationId(CorporationId.of("opco"))
                                .payerShareholdings(votingCommonShareholdings("other", "common", "holdco", "100"))
                                .dividends(Dividends.of(DividendType.NON_ELIGIBLE, money("10000")))
                                .build()))
                        .build(),
                corp("opco").build());
        assertRefused(
                req,
                error(
                        "corporations[0].dividendsReceived[0].payerShareholdings.corporationId",
                        "must be the dividend's fromCorporationId"));
    }

    @Test
    void payerShareholdingsValueMissing() {
        var req = request(corp("holdco")
                .name("HoldCo")
                .dividendsReceived(List.of(TaxableDividendReceived.builder()
                        .fromCorporationId(CorporationId.of("opco"))
                        .payerShareholdings(Shareholdings.builder()
                                .corporationId(CorporationId.of("opco"))
                                .shareClasses(List.of(ShareClass.builder()
                                        .id(COMMON)
                                        .voting(true)
                                        .common(true)
                                        .issuedShares(BigDecimal.valueOf(100))
                                        .build()))
                                .shareholders(List.of(
                                        Shareholding.builder()
                                                .holderId(CorporationId.of("holdco"))
                                                .shareClassId(COMMON)
                                                .shares(BigDecimal.valueOf(30))
                                                .build(),
                                        Shareholding.builder()
                                                .holderId(PersonId.of("sam"))
                                                .shareClassId(COMMON)
                                                .shares(BigDecimal.valueOf(70))
                                                .build()))
                                .build())
                        .payer(PayerYear.builder()
                                .taxableDividendsPaid(money("100"))
                                .eligibleDividendsPaid(money("40"))
                                .eligibleDividendRefund(money("20"))
                                .nonEligibleDividendRefund(money("100"))
                                .additionalNonEligibleDividendRefund(money("30"))
                                .build())
                        .dividends(Dividends.NONE.toBuilder()
                                .eligible(money("1"))
                                .nonEligible(money("1"))
                                .build())
                        .build()))
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].dividendsReceived[0].payerShareholdings.shareClasses[0]"
                                + ".fairMarketValuePerShare",
                        "must be given: s. 186(4)(b) compares the fair market value of the payer's shares the"
                                + " corporation owns with that of all its issued shares"));
    }

    @Test
    void carryBackInFullAndNet() {
        var req = request(corp("opco")
                .name("OpCo")
                .activeBusinessIncome(money("10000"))
                .investmentIncome(CorporateInvestmentIncome.builder()
                        .capitalGains(money("-6000"))
                        .build())
                .claims(Claims.builder()
                        .carryBack(CarryBack.builder()
                                .capitalLossToFirstYear(money("2000"))
                                .netCapitalLossToFirstYear(money("1000"))
                                .build())
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].claims.carryBack.capitalLossGivenOnce",
                        "a year's capital loss carried back is given in full (lines 951 to 953) or net, not both"));
    }

    @Test
    void juneYearEndClosingFourthPrecedingYear() {
        var req = CorporateTaxRequest.builder()
                .year(Year.of(2029))
                .corporations(List.of(corp("opco")
                        .name("OpCo")
                        .taxYearStart(day("2029-07-01"))
                        .taxYearEnd(day("2029-12-31"))
                        .activeBusinessIncome(money("-30000"))
                        .opening(Opening.builder()
                                .precedingCalendarYear(Opening.PrecedingCalendarYear.NONE)
                                .build())
                        .claims(Claims.builder()
                                .carryBack(CarryBack.builder()
                                        .nonCapitalLossToFirstYear(money("10000"))
                                        .nonCapitalLossToSecondYear(money("10000"))
                                        .nonCapitalLossToThirdYear(money("10000"))
                                        .build())
                                .build())
                        .build()))
                .precedingYears(List.of(
                        requestFor(
                                Year.of(2029),
                                corp("opco")
                                        .name("OpCo")
                                        .taxYearStart(day("2028-07-01"))
                                        .taxYearEnd(day("2029-06-30"))
                                        .activeBusinessIncome(money("40000"))
                                        .build()),
                        requestFor(
                                Year.of(2028),
                                corp("opco")
                                        .name("OpCo")
                                        .taxYearStart(day("2027-07-01"))
                                        .taxYearEnd(day("2028-06-30"))
                                        .activeBusinessIncome(money("40000"))
                                        .build()),
                        requestFor(
                                Year.of(2027),
                                corp("opco")
                                        .name("OpCo")
                                        .taxYearStart(day("2026-07-01"))
                                        .taxYearEnd(day("2027-06-30"))
                                        .activeBusinessIncome(money("40000"))
                                        .build()),
                        requestFor(
                                Year.of(2026),
                                corp("opco")
                                        .name("OpCo")
                                        .taxYearStart(day("2025-07-01"))
                                        .taxYearEnd(day("2026-06-30"))
                                        .activeBusinessIncome(money("40000"))
                                        .build())))
                .build();
        assertRefused(
                req,
                error(
                        "precedingYears[3].corporations[0].taxYearEnd",
                        "must be one of the corporation's three taxation years before this one (ITA s. 111(1)(a))"));
    }

    @Test
    void precedingYears() {
        var req = CorporateTaxRequest.builder()
                .year(Year.of(2028))
                .corporations(List.of(corp("opco")
                        .futureTaxConsequences(List.of(T2Schedule53PriorYear.builder()
                                .yearsBefore(1)
                                .taxableIncomeBefore(money("50000"))
                                .smallBusinessIncomeBefore(Money.ZERO)
                                .aggregateInvestmentIncomeBefore(money("50000"))
                                .taxableIncomeAfter(money("40000"))
                                .smallBusinessIncomeAfter(Money.ZERO)
                                .aggregateInvestmentIncomeAfter(money("40000"))
                                .build()))
                        .build()))
                .precedingYears(List.of(
                        requestFor(Year.of(2028), corp("opco").build()),
                        CorporateTaxRequest.builder()
                                .year(Year.of(2027))
                                .corporations(List.of(corp("opco").build()))
                                .precedingYears(List.of(
                                        requestFor(Year.of(2026), corp("opco").build())))
                                .build(),
                        requestFor(Year.of(2027), corp("opco").build())))
                .build();
        assertRefused(
                req,
                error(
                        "precedingYears[0].corporations[0].taxYearEnd",
                        "must be one of the corporation's three taxation years before this one (ITA s. 111(1)(a))"),
                error(
                        "precedingYears[1].precedingYears",
                        "must be empty: a preceding year carries no preceding years of its own"),
                error(
                        "precedingYears[2].corporations[0].taxYearEnd",
                        "must not repeat the corporation's year another entry holds"),
                error(
                        "corporations[0].futureTaxConsequences",
                        "must be left out when precedingYears are given: the calculator works Schedule 53 Part 2 from"
                                + " them"));
    }

    @Test
    void precedingYearsPartIV() {
        var req = CorporateTaxRequest.builder()
                .year(Year.of(2028))
                .corporations(List.of(corp("opco")
                        .name("OpCo")
                        .activeBusinessIncome(money("-10000"))
                        .claims(Claims.builder()
                                .carryBack(CarryBack.builder()
                                        .nonCapitalLossToFirstYear(money("4000"))
                                        .nonCapitalLossToSecondYear(money("8000"))
                                        .nonCapitalLossForPartIVToFirstYear(money("5000"))
                                        .nonCapitalLossForPartIVToThirdYear(money("1000"))
                                        .build())
                                .build())
                        .build()))
                .precedingYears(List.of(requestFor(
                        Year.of(2026),
                        corp("opco")
                                .name("OpCo")
                                .activeBusinessIncome(money("100000"))
                                .build())))
                .build();
        assertRefused(
                req,
                error(
                        "corporations[0].claims.carryBack.nonCapitalLossToFirstYear",
                        "must carry back only to a preceding year the corporation filed in"),
                error(
                        "corporations[0].claims.carryBack.nonCapitalLossForPartIVToThirdYear",
                        "must carry back only to a preceding year the corporation filed in"),
                error(
                        "corporations[0].claims.carryBack",
                        "must not exceed the year's non-capital loss left for carrying back (Schedule 4 line 110 less"
                                + " the lines before line 901), with a subsidiary's deemed of the year to a preceding"
                                + " year that began after its winding-up commenced"),
                error(
                        "corporations[0].claims.carryBack.nonCapitalLossForPartIVToFirstYear",
                        "must carry back only to a preceding year the corporation filed in"));
    }

    @Test
    void subsidiaryDistributedTwice() {
        var dist = SubsidiaryPropertyDistributed.builder()
                .corporationId(CorporationId.of("sub"))
                .distributionDate(day("2026-04-30"))
                .build();
        var req = request(
                corp("parent").subsidiaryDistributions(List.of(dist, dist)).build(),
                corp("other").subsidiaryDistributions(List.of(dist)).build(),
                corp("sub").build());
        assertRefused(
                req,
                error(
                        "corporations[0].subsidiaryDistributions[1].corporationId",
                        "is already distributed to a corporation in the request"),
                error(
                        "corporations[1].subsidiaryDistributions[0].corporationId",
                        "is already distributed to a corporation in the request"));
    }

    @Test
    void subsidiaryDistributionDate() {
        var req = request(
                corp("parent")
                        .subsidiaryDistributions(List.of(
                                SubsidiaryPropertyDistributed.builder()
                                        .corporationId(CorporationId.of("early"))
                                        .distributionDate(day("2025-12-31"))
                                        .build(),
                                SubsidiaryPropertyDistributed.builder()
                                        .corporationId(CorporationId.of("short"))
                                        .distributionDate(day("2026-06-30"))
                                        .build()))
                        .build(),
                corp("early").build(),
                corp("short")
                        .taxYearStart(day("2026-01-01"))
                        .taxYearEnd(day("2026-04-30"))
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].subsidiaryDistributions[0].distributionDate",
                        "must be in the corporation's tax year"),
                error(
                        "corporations[0].subsidiaryDistributions[1].distributionDate",
                        "must be in the subsidiary's tax year"));
    }

    @Test
    void subsidiaryDistributionTransferred() {
        var req = request(
                corp("holdco")
                        .subsidiaryDistributions(List.of(
                                SubsidiaryPropertyDistributed.builder()
                                        .corporationId(CorporationId.of("elsewhere"))
                                        .distributionDate(day("2026-06-30"))
                                        .build(),
                                SubsidiaryPropertyDistributed.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .distributionDate(day("2026-06-30"))
                                        .transferred(TransferredFromSubsidiary.builder()
                                                .nonEligibleRdtoh(money("3000"))
                                                .build())
                                        .build(),
                                SubsidiaryPropertyDistributed.builder()
                                        .corporationId(CorporationId.of("outside"))
                                        .distributionDate(day("2026-06-30"))
                                        .transferred(TransferredFromSubsidiary.builder()
                                                .nonEligibleRdtoh(money("-1"))
                                                .nonCapitalLosses(
                                                        List.of(WindUpPaidOut.TransferredToParent.LossOfAYear.builder()
                                                                .lossYearEnd(day("2025-06-30"))
                                                                .amount(money("-5"))
                                                                .build()))
                                                .build())
                                        .build()))
                        .build(),
                corp("opco").taxYearEnd(day("2026-06-30")).build());
        assertRefused(
                req,
                error(
                        "corporations[0].subsidiaryDistributions[1].corporationId",
                        "is a corporation of the request: what it passes is worked from its own year, so transferred"
                                + " must be left out"),
                error(
                        "corporations[0].subsidiaryDistributions[2].transferred.nonCapitalLosses[0].amount",
                        "must be greater than or equal to 0"),
                error(
                        "corporations[0].subsidiaryDistributions[2].transferred.nonEligibleRdtoh",
                        "must be greater than or equal to 0"),
                error(
                        "corporations[0].subsidiaryDistributions[0].corporationId",
                        "must be another corporation in the request, or one outside it given with transferred"));
    }

    @Test
    void windUpLossesToPrecedingYear() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .activeBusinessIncome(money("50000"))
                        .subsidiaryDistributions(List.of(SubsidiaryPropertyDistributed.builder()
                                .corporationId(CorporationId.of("opco"))
                                .distributionDate(day("2026-06-30"))
                                .windingUpCommenced(day("2026-07-01"))
                                .lossesToPrecedingYear(true)
                                .build()))
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .taxYearEnd(day("2026-06-30"))
                        .activeBusinessIncome(money("-5000"))
                        .opening(Opening.builder()
                                .nonCapitalLosses(money("10000"))
                                .nonCapitalLossesByYear(Map.of(day("2024-06-30"), money("10000")))
                                .build())
                        .windUp(WindUpYear.builder()
                                .distributedOnWindingUp(true)
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("100"))
                                        .build()))
                                .shareholders(List.of(soleHolder("holdco", "common", 100, money("100"), Money.ZERO)))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].subsidiaryDistributions[0].lossesToPrecedingYear",
                        "must be left out: the winding-up commenced in the corporation's tax year, so no loss is its"
                                + " for a year beginning after it (s. 88(1.1)(f), (1.2)(d))"),
                error(
                        "corporations[0].subsidiaryDistributions[0].windingUpCommenced",
                        "must be on or before its distributionDate"));
    }

    @Test
    void windUpRowCommencedInTheYear() {
        var req = requestFor(
                Year.of(2029),
                corp("holdco")
                        .name("HoldCo")
                        .taxYearEnd(day("2029-06-30"))
                        .activeBusinessIncome(money("-2000"))
                        .claims(Claims.builder()
                                .carryBack(CarryBack.builder()
                                        .nonCapitalLossToFirstYear(money("5000"))
                                        .nonCapitalLossToSecondYear(money("2000"))
                                        .build())
                                .build())
                        .opening(Opening.builder()
                                .woundUpSubsidiaries(List.of(Opening.WoundUpSubsidiary.builder()
                                        .taxableIncome(Money.ZERO)
                                        .businessLimit(Money.ZERO)
                                        .windingUpCommenced(day("2028-08-01"))
                                        .nonCapitalLosses(Map.of(day("2029-06-30"), money("5000")))
                                        .build()))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].opening.woundUpSubsidiaries[0].windingUpCommenced",
                        "must be before the corporation's tax year"));
    }

    @Test
    void woundUpSubsidiaryDistributionDate() {
        var req = request(corp("parent")
                .opening(Opening.builder()
                        .woundUpSubsidiaries(List.of(
                                Opening.WoundUpSubsidiary.builder()
                                        .taxableIncome(money("10000"))
                                        .businessLimit(money("500000"))
                                        .distributionDate(day("2024-07-31"))
                                        .firstInstalmentBase(money("6000"))
                                        .build(),
                                Opening.WoundUpSubsidiary.builder()
                                        .taxableIncome(money("10000"))
                                        .businessLimit(money("500000"))
                                        .distributionDate(day("2026-01-31"))
                                        .firstInstalmentBase(money("6000"))
                                        .build()))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].opening.woundUpSubsidiaries[0].distributionDate",
                        "must be in the corporation's last tax year"),
                error(
                        "corporations[0].opening.woundUpSubsidiaries[1].distributionDate",
                        "must be in the corporation's last tax year"),
                error(
                        "corporations[0].opening.woundUpSubsidiaries[1].windingUpCommenced",
                        "must be before the corporation's tax year"));
    }

    @Test
    void woundUpSubsidiaryLink() {
        var req = request(
                corp("parent")
                        .opening(Opening.builder()
                                .woundUpSubsidiaries(List.of(
                                        Opening.WoundUpSubsidiary.builder()
                                                .corporationId(CorporationId.of("elsewhere"))
                                                .firstAssetReceivedDate(day("2025-06-30"))
                                                .taxableIncome(Money.ZERO)
                                                .businessLimit(Money.ZERO)
                                                .build(),
                                        Opening.WoundUpSubsidiary.builder()
                                                .corporationId(CorporationId.of("parent"))
                                                .firstAssetReceivedDate(day("2025-06-30"))
                                                .taxableIncome(Money.ZERO)
                                                .businessLimit(Money.ZERO)
                                                .build(),
                                        Opening.WoundUpSubsidiary.builder()
                                                .corporationId(CorporationId.of("subsidiary"))
                                                .firstAssetReceivedDate(day("2026-01-01"))
                                                .distributionDate(day("2025-12-31"))
                                                .taxableIncome(Money.ZERO)
                                                .businessLimit(Money.ZERO)
                                                .build(),
                                        Opening.WoundUpSubsidiary.builder()
                                                .corporationId(CorporationId.of("late"))
                                                .firstAssetReceivedDate(day("2025-12-31"))
                                                .distributionDate(day("2025-06-30"))
                                                .taxableIncome(Money.ZERO)
                                                .businessLimit(Money.ZERO)
                                                .build(),
                                        Opening.WoundUpSubsidiary.builder()
                                                .corporationId(CorporationId.of("undated"))
                                                .taxableIncome(Money.ZERO)
                                                .businessLimit(Money.ZERO)
                                                .build()))
                                .build())
                        .build(),
                corp("other")
                        .opening(Opening.builder()
                                .woundUpSubsidiaries(List.of(Opening.WoundUpSubsidiary.builder()
                                        .corporationId(CorporationId.of("subsidiary"))
                                        .firstAssetReceivedDate(day("2025-06-30"))
                                        .taxableIncome(Money.ZERO)
                                        .businessLimit(Money.ZERO)
                                        .build()))
                                .build())
                        .build(),
                corp("subsidiary").build(),
                corp("late").build(),
                corp("undated").build());
        assertRefused(
                req,
                error(
                        "corporations[0].opening.woundUpSubsidiaries[0].corporationId",
                        "must be another corporation in the request"),
                error(
                        "corporations[0].opening.woundUpSubsidiaries[2].distributionDate",
                        "must be on or after its firstAssetReceivedDate"),
                error(
                        "corporations[0].opening.woundUpSubsidiaries[2].firstAssetReceivedDate",
                        "must be before the corporation's tax year"),
                error(
                        "corporations[1].opening.woundUpSubsidiaries[0].corporationId",
                        "is already wound up into a corporation in the request"),
                error(
                        "corporations[0].opening.woundUpSubsidiaries[1].corporationId",
                        "must be another corporation in the request"),
                error(
                        "corporations[0].opening.woundUpSubsidiaries[4].linkedWithItsFirstReceipt",
                        "needs the day the corporation first received an asset of the subsidiary"),
                error(
                        "corporations[0].opening.woundUpSubsidiaries[3].distributionDate",
                        "must be on or after its firstAssetReceivedDate"));
    }

    @Test
    void windUpNegativeFields() {
        var req = request(corp("holdco")
                .windUp(WindUpYear.builder()
                        .investments(money("-1"))
                        .investmentsCostBase(money("-2"))
                        .paidUpCapital(money("-3"))
                        .taxPaid(money("-4"))
                        .build())
                .build());
        assertRefused(
                req,
                error("corporations[0].windUp.investments", "must be greater than or equal to 0"),
                error("corporations[0].windUp.taxPaid", "must be greater than or equal to 0"),
                error("corporations[0].windUp.investmentsCostBase", "must be greater than or equal to 0"),
                error("corporations[0].windUp.paidUpCapital", "must be greater than or equal to 0"));
    }

    @Test
    void windUpDistributesLessThanItHas() {
        var req = request(corp("holdco")
                .name("HoldCo")
                .windUp(WindUpYear.builder()
                        .cash(money("100000"))
                        .investments(money("600000"))
                        .investmentsCostBase(money("400000"))
                        .paidUpCapital(money("100"))
                        .fundsDistributed(money("680400"))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.fundsDistributed",
                        "must be all the corporation has after its tax and the dividend refund on what it pays:"
                                + " $100.00 more"));
    }

    @Test
    void windUpDistributesMoreThanItHas() {
        var req = request(corp("holdco")
                .name("HoldCo")
                .windUp(WindUpYear.builder()
                        .cash(money("100000"))
                        .investments(money("600000"))
                        .investmentsCostBase(money("400000"))
                        .paidUpCapital(money("100"))
                        .fundsDistributed(money("680600"))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.fundsDistributed",
                        "must be all the corporation has after its tax and the dividend refund on what it pays:"
                                + " $100.00 less"));
    }

    @Test
    void windUpEligibleDesignatedPastTheDividend() {
        var req = request(corp("holdco")
                .name("HoldCo")
                .windUp(WindUpYear.builder()
                        .cash(money("100000"))
                        .investments(money("600000"))
                        .investmentsCostBase(money("400000"))
                        .paidUpCapital(money("100"))
                        .eligibleDividendDesignated(money("600000"))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.eligibleDividendDesignated",
                        "must be at most the deemed dividend less the capital dividend: $458111.00"));
    }

    @Test
    void windUpCapitalDividendOnS88Distribution() {
        var req = request(corp("opco")
                .name("OpCo")
                .windUp(WindUpYear.builder()
                        .cash(money("100000"))
                        .investments(money("200000"))
                        .investmentsCostBase(money("100000"))
                        .distributedOnWindingUp(true)
                        .capitalDividendElected(money("50000"))
                        .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                .id(COMMON)
                                .paidUpCapital(money("10000"))
                                .build()))
                        .shareholders(List.of(
                                soleHolder("alexco", "common", 950, money("5000"), Money.ZERO),
                                soleHolder("samco", "common", 50, money("20000"), money("1000"))))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.capitalDividendElected",
                        "must be left out: a corporation distributing to its parent on the winding-up pays no"
                                + " dividend, so what it distributes is fixed"));
    }

    @Test
    void windUpFundsDistributedOnS88Distribution() {
        var req = request(corp("opco")
                .name("OpCo")
                .windUp(WindUpYear.builder()
                        .cash(money("100000"))
                        .investments(money("200000"))
                        .investmentsCostBase(money("100000"))
                        .distributedOnWindingUp(true)
                        .fundsDistributed(money("290000"))
                        .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                .id(COMMON)
                                .paidUpCapital(money("10000"))
                                .build()))
                        .shareholders(List.of(
                                soleHolder("alexco", "common", 950, money("5000"), Money.ZERO),
                                soleHolder("samco", "common", 50, money("20000"), money("1000"))))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.fundsDistributed",
                        "must be left out: a corporation distributing to its parent on the winding-up pays no"
                                + " dividend, so what it distributes is fixed"));
    }

    @Test
    void windUpDividendBeforeOwnedSince() {
        var req = request(corp("opco")
                .name("OpCo")
                .windUp(WindUpYear.builder()
                        .cash(money("10000"))
                        .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                .id(COMMON)
                                .paidUpCapital(money("100"))
                                .build()))
                        .shareholders(List.of(
                                soleHolder("alexco", "common", 95),
                                WindUpYear.Shareholder.builder()
                                        .corporationId(CorporationId.of("samco"))
                                        .holdings(List.of(WindUpYear.Holding.builder()
                                                .shareClassId(COMMON)
                                                .shares(BigDecimal.valueOf(5))
                                                .adjustedCostBase(money("1000"))
                                                .ownedSince(day("2025-06-01"))
                                                .dividends(List.of(
                                                        DividendOnShares.builder()
                                                                .date(day("2025-03-01"))
                                                                .amount(money("200"))
                                                                .build(),
                                                        DividendOnShares.builder()
                                                                .date(day("2026-03-01"))
                                                                .amount(money("300"))
                                                                .build()))
                                                .build()))
                                        .build()))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.shareholders[1].holdings[0].dividends[0].date",
                        "must be on or after ownedSince: received on the shares owned since then (s. 112(3.01))"));
    }

    @Test
    void windUpHoldingNoShares() {
        var req = request(corp("opco")
                .name("OpCo")
                .windUp(WindUpYear.builder()
                        .cash(money("100000"))
                        .shareClasses(List.of(
                                WindUpYear.ClassOfShares.builder()
                                        .id(ShareClassId.of("preferred"))
                                        .paidUpCapital(money("10000"))
                                        .redemptionValue(money("30000"))
                                        .build(),
                                WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("100"))
                                        .build()))
                        .shareholders(List.of(WindUpYear.Shareholder.builder()
                                .corporationId(CorporationId.of("alexco"))
                                .holdings(List.of(
                                        WindUpYear.Holding.builder()
                                                .shareClassId(ShareClassId.of("preferred"))
                                                .shares(BigDecimal.ZERO)
                                                .build(),
                                        WindUpYear.Holding.builder()
                                                .shareClassId(COMMON)
                                                .shares(BigDecimal.valueOf(60))
                                                .build()))
                                .build()))
                        .build())
                .build());
        assertRefused(
                req, error("corporations[0].windUp.shareholders[0].holdings[0].shares", "must be greater than 0"));
    }

    @Test
    void windUpIssuedBelowHeldWithPaidUpCapital() {
        var req = request(corp("opco")
                .name("OpCo")
                .windUp(WindUpYear.builder()
                        .cash(money("90000"))
                        .shareClasses(List.of(
                                WindUpYear.ClassOfShares.builder()
                                        .id(ShareClassId.of("a"))
                                        .paidUpCapital(money("3000"))
                                        .issuedShares(BigDecimal.ZERO)
                                        .build(),
                                WindUpYear.ClassOfShares.builder()
                                        .id(ShareClassId.of("b"))
                                        .paidUpCapital(money("300"))
                                        .issuedShares(BigDecimal.valueOf(300))
                                        .build()))
                        .shareholders(List.of(WindUpYear.Shareholder.builder()
                                .corporationId(CorporationId.of("alexco"))
                                .holdings(List.of(
                                        WindUpYear.Holding.builder()
                                                .shareClassId(ShareClassId.of("a"))
                                                .shares(BigDecimal.ONE)
                                                .build(),
                                        WindUpYear.Holding.builder()
                                                .shareClassId(ShareClassId.of("b"))
                                                .shares(BigDecimal.valueOf(200))
                                                .build()))
                                .build()))
                        .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                .holderId(PersonId.of("sam"))
                                .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                        .shareClassId(ShareClassId.of("b"))
                                        .shares(BigDecimal.valueOf(100))
                                        .build()))
                                .build()))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.shareClasses[0].paidUpCapital",
                        "must be 0 with no shares of the class issued"),
                error(
                        "corporations[0].windUp.shareClasses[0].issuedShares",
                        "must be at least the shares its shareholders and other shareholders hold"));
    }

    @Test
    void windUpIssuedShares() {
        var req = request(corp("opco")
                .name("OpCo")
                .windUp(WindUpYear.builder()
                        .cash(money("90000"))
                        .shareClasses(List.of(
                                WindUpYear.ClassOfShares.builder()
                                        .id(ShareClassId.of("a"))
                                        .paidUpCapital(money("3000"))
                                        .issuedShares(BigDecimal.ZERO)
                                        .build(),
                                WindUpYear.ClassOfShares.builder()
                                        .id(ShareClassId.of("b"))
                                        .paidUpCapital(money("300"))
                                        .issuedShares(BigDecimal.valueOf(250))
                                        .build()))
                        .shareholders(List.of(soleHolder("alexco", "b", 200)))
                        .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                .holderId(PersonId.of("sam"))
                                .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                        .shareClassId(ShareClassId.of("b"))
                                        .shares(BigDecimal.valueOf(100))
                                        .build()))
                                .build()))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.shareClasses[0].paidUpCapital",
                        "must be 0 with no shares of the class issued"),
                error(
                        "corporations[0].windUp.shareClasses[1].issuedShares",
                        "must be at least the shares its shareholders and other shareholders hold"));
    }

    @Test
    void windUpNoRemainingProperty() {
        var req = request(corp("opco")
                .name("OpCo")
                .windUp(WindUpYear.builder()
                        .cash(money("100000"))
                        .shareClasses(List.of(
                                WindUpYear.ClassOfShares.builder()
                                        .id(ShareClassId.of("a"))
                                        .paidUpCapital(money("10000"))
                                        .redemptionValue(money("30000"))
                                        .build(),
                                WindUpYear.ClassOfShares.builder()
                                        .id(ShareClassId.of("b"))
                                        .paidUpCapital(money("5000"))
                                        .redemptionValue(money("20000"))
                                        .build()))
                        .shareholders(List.of(soleHolder("alexco", "a", 100), soleHolder("samco", "b", 50)))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.shareClasses",
                        "one class must have the right to the remaining property on dissolution"));
    }

    @Test
    void windUpShareClassTwice() {
        var req = request(corp("opco")
                .name("OpCo")
                .windUp(WindUpYear.builder()
                        .cash(money("100000"))
                        .shareClasses(List.of(
                                WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("100"))
                                        .build(),
                                WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("5000"))
                                        .build()))
                        .shareholders(List.of(soleHolder("alexco", "common", 100)))
                        .build())
                .build());
        assertRefused(req, error("corporations[0].windUp.shareClasses", "must each be given once"));
    }

    @Test
    void windUpStatedCapitalBesideClasses() {
        var req = request(corp("opco")
                .name("OpCo")
                .windUp(WindUpYear.builder()
                        .cash(money("100000"))
                        .statedCapital(money("5000"))
                        .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                .id(COMMON)
                                .paidUpCapital(money("100"))
                                .build()))
                        .shareholders(List.of(soleHolder("alexco", "common", 100)))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.statedCapital",
                        "must be left out with shareClasses: theirs are the accounts"));
    }

    @Test
    void windUpShareholderNull() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .propertyDistributed(false)
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .opening(Opening.builder()
                                .notional(notional(null, null, money("5000"), money("8000")))
                                .build())
                        .windUp(WindUpYear.builder()
                                .investments(money("100000"))
                                .investmentsCostBase(money("60000"))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("30000"))
                                        .build()))
                                .shareholders(Arrays.asList(
                                        null, soleHolder("holdco", "common", 100, money("90000"), money("5000"))))
                                .build())
                        .build());
        assertRefused(req, error("corporations[1].windUp.shareholders[0]", "must not be null"));
    }

    @Test
    void windUpSubsidiaryErrors() {
        var req = request(
                corp("holdco")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(
                                        Subsidiary.builder()
                                                .corporationId(CorporationId.of("opco"))
                                                .payoutShare(Rate.ONE)
                                                .build(),
                                        Subsidiary.builder()
                                                .corporationId(CorporationId.of("holdco"))
                                                .payoutShare(Rate.of("0.5"))
                                                .build(),
                                        Subsidiary.builder()
                                                .corporationId(CorporationId.of("nowhere"))
                                                .payoutShare(Rate.of("1.5"))
                                                .build(),
                                        Subsidiary.builder()
                                                .payoutShare(Rate.ONE)
                                                .build()))
                                .build())
                        .build(),
                corp("opco").build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0].corporationId",
                        "must be another corporation in the request, winding up"),
                error(
                        "corporations[0].windUp.subsidiaries[1].corporationId",
                        "must be another corporation in the request, winding up"),
                error(
                        "corporations[0].windUp.subsidiaries[2].corporationId",
                        "must be another corporation in the request, winding up"),
                error("corporations[0].windUp.subsidiaries[2].payoutShare", "must be less than or equal to 1"),
                error("corporations[0].windUp.subsidiaries[3].corporationId", "must not be null"));
    }

    @Test
    void windUpSubsidiaryValueMissing() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .opening(Opening.builder()
                                .notional(notional(null, null, null, money("50")))
                                .build())
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .payoutShare(Rate.of("0.3"))
                                        .shareholdings(Shareholdings.builder()
                                                .corporationId(CorporationId.of("opco"))
                                                .shareClasses(List.of(ShareClass.builder()
                                                        .id(COMMON)
                                                        .voting(true)
                                                        .common(true)
                                                        .issuedShares(BigDecimal.valueOf(100))
                                                        .build()))
                                                .shareholders(List.of(
                                                        Shareholding.builder()
                                                                .holderId(CorporationId.of("holdco"))
                                                                .shareClassId(COMMON)
                                                                .shares(BigDecimal.valueOf(30))
                                                                .build(),
                                                        Shareholding.builder()
                                                                .holderId(PersonId.of("sam"))
                                                                .shareClassId(COMMON)
                                                                .shares(BigDecimal.valueOf(70))
                                                                .build()))
                                                .build())
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .windUp(WindUpYear.builder().cash(money("1000")).build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0].shareholdings.shareClasses[0]"
                                + ".fairMarketValuePerShare",
                        "must be given: s. 186(4)(b) compares the fair market value of the payer's shares the"
                                + " corporation owns with that of all its issued shares"));
    }

    @Test
    void propertyDistributedNotAll() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .payoutShare(Rate.of("0.9"))
                                        .propertyDistributed(true)
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .opening(Opening.builder()
                                .notional(notional(money("10000"), null, money("5000"), money("8000")))
                                .build())
                        .windUp(WindUpYear.builder()
                                .investments(money("100000"))
                                .investmentsCostBase(money("60000"))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("30000"))
                                        .build()))
                                .shareholders(List.of(soleHolder("holdco", "common", 100, money("20000"), Money.ZERO)))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0].propertyDistributed",
                        "must be a parent's that holds every share (s. 88(1); a distribution to other shareholders"
                                + " isn't modelled)"));
    }

    @Test
    void subsidiaryCostBaseBesideItsHoldings() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .payoutShare(Rate.ONE)
                                        .sharesAdjustedCostBase(money("80000"))
                                        .dividendsReceived(money("5000"))
                                        .propertyDistributed(true)
                                        .lastAcquiredControl(Subsidiary.LastAcquiredControl.builder()
                                                .investmentsFairMarketValue(money("80000"))
                                                .investmentsCostAmount(money("60000"))
                                                .build())
                                        .bumpDesignated(money("12000"))
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .opening(Opening.builder()
                                .notional(notional(null, null, money("5000"), money("8000")))
                                .build())
                        .windUp(WindUpYear.builder()
                                .investments(money("100000"))
                                .investmentsCostBase(money("60000"))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("30000"))
                                        .build()))
                                .shareholders(
                                        List.of(soleHolder("holdco", "common", 100, money("90000"), money("5000"))))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0].dividendsReceived",
                        "must be left out: the parent's holdings on the subsidiary's wind-up, by class, give it (s."
                                + " 112(3))"),
                error(
                        "corporations[0].windUp.subsidiaries[0].sharesAdjustedCostBase",
                        "must be left out: the parent's holdings on the subsidiary's wind-up, by class, give it (s."
                                + " 54, 112(3))"));
    }

    @Test
    void subsidiaryPaidUpCapitalBesideItsHoldings() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .payoutShare(Rate.ONE)
                                        .propertyDistributed(true)
                                        .lastAcquiredControl(Subsidiary.LastAcquiredControl.builder()
                                                .investmentsFairMarketValue(money("80000"))
                                                .investmentsCostAmount(money("60000"))
                                                .build())
                                        .bumpDesignated(money("12000"))
                                        .sharesPaidUpCapital(money("100"))
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .opening(Opening.builder()
                                .notional(notional(null, null, money("5000"), money("8000")))
                                .build())
                        .windUp(WindUpYear.builder()
                                .investments(money("100000"))
                                .investmentsCostBase(money("60000"))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("30000"))
                                        .build()))
                                .shareholders(
                                        List.of(soleHolder("holdco", "common", 100, money("90000"), money("5000"))))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0].sharesPaidUpCapital",
                        "must be left out: the parent's holdings on the subsidiary's wind-up, by class, give it (s."
                                + " 89(1), each class's by its shares)"));
    }

    @Test
    void subsidiaryHolderNotListed() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .payoutShare(Rate.ONE)
                                        .propertyDistributed(false)
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .opening(Opening.builder()
                                .notional(notional(null, null, money("5000"), money("8000")))
                                .build())
                        .windUp(WindUpYear.builder()
                                .investments(money("100000"))
                                .investmentsCostBase(money("60000"))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("30000"))
                                        .build()))
                                .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                        .holderId(PersonId.of("alex"))
                                        .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                        .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                .shareClassId(COMMON)
                                                .shares(BigDecimal.valueOf(100))
                                                .build()))
                                        .build()))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0]",
                        "must be among the subsidiary's wind-up's shareholders: it gives its share classes, among"
                                + " whose holders what it pays out is split (s. 84(2))"));
    }

    @Test
    void windUpDistributedAndPropertyDistributed() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .payoutShare(Rate.ONE)
                                        .propertyDistributed(true)
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .windUp(WindUpYear.builder()
                                .investments(money("100"))
                                .distributedOnWindingUp(true)
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .build()))
                                .shareholders(List.of(soleHolder("holdco", "common", 100)))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0].propertyDistributed",
                        "must be false: the subsidiary distributes what it sold its property for"));
    }

    @Test
    void windUpDistributedToAnother() {
        var req = request(
                corp("samco")
                        .name("SamCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .windUp(WindUpYear.builder()
                                .investments(money("100"))
                                .distributedOnWindingUp(true)
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .build()))
                                .shareholders(
                                        List.of(soleHolder("holdco", "common", 95), soleHolder("samco", "common", 5)))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0]",
                        "must be its parent's: the subsidiary distributes all it has on the winding-up to its parent"
                                + " (s. 88(1); what another holder receives isn't modelled)"));
    }

    @Test
    void windUpBumpPastATerm100PolicysBasis() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .payoutShare(Rate.ONE)
                                        .propertyDistributed(true)
                                        .lastAcquiredControl(Subsidiary.LastAcquiredControl.builder()
                                                .investmentsFairMarketValue(money("30000"))
                                                .investmentsCostAmount(money("10000"))
                                                .build())
                                        .bumpDesignated(money("1"))
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .windUp(WindUpYear.builder()
                                .investments(money("30000"))
                                .investmentsCostBase(money("10000"))
                                .lifeInsurancePolicies(List.of(WindUpYear.LifeInsurancePolicy.builder()
                                        .cashSurrenderValue(Money.ZERO)
                                        .adjustedCostBasis(money("20000"))
                                        .build()))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(Money.ZERO)
                                        .build()))
                                .shareholders(List.of(soleHolder("holdco", "common", 100, money("30000"), Money.ZERO)))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0].bumpDesignated",
                        "must be at most what s. 88(1)(d)(iii) allows, the cost base of the shares over the"
                                + " subsidiary's net cost amount and the dividends on them: $0.00"));
    }

    @Test
    void windUpBumpPastItsLimit() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .payoutShare(Rate.ONE)
                                        .propertyDistributed(true)
                                        .lastAcquiredControl(Subsidiary.LastAcquiredControl.builder()
                                                .investmentsFairMarketValue(money("80000"))
                                                .investmentsCostAmount(money("60000"))
                                                .build())
                                        .bumpDesignated(money("20001"))
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .opening(Opening.builder()
                                .notional(notional(null, null, money("5000"), money("8000")))
                                .build())
                        .windUp(WindUpYear.builder()
                                .investments(money("100000"))
                                .investmentsCostBase(money("60000"))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("30000"))
                                        .build()))
                                .shareholders(
                                        List.of(soleHolder("holdco", "common", 100, money("90000"), money("5000"))))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0].bumpDesignated",
                        "must be at most what s. 88(1)(d)(ii) allows, the investments' value when control was last"
                                + " acquired less the greater of their cost amount then and now: $20000.00"));
    }

    @Test
    void windUpBumpPastTheAmount() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .payoutShare(Rate.ONE)
                                        .propertyDistributed(true)
                                        .lastAcquiredControl(Subsidiary.LastAcquiredControl.builder()
                                                .investmentsFairMarketValue(money("80000"))
                                                .investmentsCostAmount(money("60000"))
                                                .build())
                                        .bumpDesignated(money("10001"))
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .opening(Opening.builder()
                                .notional(notional(null, null, money("5000"), money("8000")))
                                .build())
                        .windUp(WindUpYear.builder()
                                .investments(money("100000"))
                                .investmentsCostBase(money("60000"))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("30000"))
                                        .build()))
                                .shareholders(
                                        List.of(soleHolder("holdco", "common", 100, money("75000"), money("5000"))))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0].bumpDesignated",
                        "must be at most what s. 88(1)(d)(iii) allows, the cost base of the shares over the"
                                + " subsidiary's net cost amount and the dividends on them: $10000.00"));
    }

    @Test
    void windUpLossesAfterControlAcquired() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .payoutShare(Rate.ONE)
                                        .propertyDistributed(true)
                                        .lastAcquiredControl(Subsidiary.LastAcquiredControl.builder()
                                                .investmentsFairMarketValue(money("80000"))
                                                .investmentsCostAmount(money("60000"))
                                                .build())
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .opening(Opening.builder()
                                .notional(notional(null, null, money("5000"), money("8000")))
                                .nonCapitalLosses(money("10000"))
                                .build())
                        .windUp(WindUpYear.builder()
                                .investments(money("100000"))
                                .investmentsCostBase(money("60000"))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("30000"))
                                        .build()))
                                .shareholders(
                                        List.of(soleHolder("holdco", "common", 100, money("90000"), money("5000"))))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0].lastAcquiredControl",
                        "must be left out where the subsidiary passes non-capital or net capital losses to its"
                                + " parent: s. 88(1.1)(e), 88(1.2)(c) and 111(5) aren't covered"));
    }

    @Test
    void windUpSubsidiaryNetCapitalLossesWithLastAcquiredControlRefusedUnderSection8812c() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .payoutShare(Rate.ONE)
                                        .propertyDistributed(true)
                                        .lastAcquiredControl(Subsidiary.LastAcquiredControl.builder()
                                                .investmentsFairMarketValue(money("100000"))
                                                .investmentsCostAmount(money("60000"))
                                                .build())
                                        .bumpDesignated(money("25000"))
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .opening(Opening.builder()
                                .netCapitalLosses(
                                        java.util.Map.of(java.time.LocalDate.parse("2025-12-31"), money("5000")))
                                .build())
                        .windUp(WindUpYear.builder()
                                .investments(money("100000"))
                                .investmentsCostBase(money("60000"))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(money("30000"))
                                        .build()))
                                .shareholders(
                                        List.of(soleHolder("holdco", "common", 100, money("90000"), money("5000"))))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[0].windUp.subsidiaries[0].lastAcquiredControl",
                        "must be left out where the subsidiary passes non-capital or net capital losses to its"
                                + " parent: s. 88(1.1)(e), 88(1.2)(c) and 111(5) aren't covered"));
    }

    @Test
    void windUpPolicyWorthLessThanItsSurrender() {
        var req = request(
                corp("holdco")
                        .name("HoldCo")
                        .windUp(WindUpYear.builder()
                                .subsidiaries(List.of(Subsidiary.builder()
                                        .corporationId(CorporationId.of("opco"))
                                        .payoutShare(Rate.ONE)
                                        .propertyDistributed(true)
                                        .lastAcquiredControl(Subsidiary.LastAcquiredControl.builder()
                                                .investmentsFairMarketValue(money("30000"))
                                                .investmentsCostAmount(money("10000"))
                                                .build())
                                        .bumpDesignated(money("16000"))
                                        .build()))
                                .build())
                        .build(),
                corp("opco")
                        .name("OpCo")
                        .windUp(WindUpYear.builder()
                                .investments(money("30000"))
                                .investmentsCostBase(money("10000"))
                                .lifeInsurancePolicies(List.of(WindUpYear.LifeInsurancePolicy.builder()
                                        .cashSurrenderValue(money("10000"))
                                        .adjustedCostBasis(money("4000"))
                                        .fairMarketValue(money("5000"))
                                        .build()))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .paidUpCapital(Money.ZERO)
                                        .build()))
                                .shareholders(List.of(soleHolder("holdco", "common", 100, money("30000"), Money.ZERO)))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[1].windUp.lifeInsurancePolicies[0].fairMarketValue",
                        "must be at least its cash surrender value: its holder can surrender it"));
    }

    @Test
    void windUpSharesBumpPastItsLimit() {
        var req = request(
                corp("holdco").name("HoldCo").build(),
                corp("midco")
                        .name("MidCo")
                        .windUp(WindUpYear.builder()
                                .cash(money("3000"))
                                .distributedOnWindingUp(true)
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .issuedShares(BigDecimal.valueOf(100))
                                        .paidUpCapital(money("4000"))
                                        .build()))
                                .shareholders(List.of(soleHolder("holdco", "common", 100, money("12000"), Money.ZERO)))
                                .sharesDistributed(List.of(WindUpYear.SharesDistributed.builder()
                                        .corporationId(CorporationId.of("subco"))
                                        .shares(BigDecimal.TEN)
                                        .adjustedCostBase(money("2000"))
                                        .fairMarketValue(money("9000"))
                                        .lastAcquiredControl(WindUpYear.SharesDistributed.AtControl.builder()
                                                .fairMarketValue(money("8000"))
                                                .costAmount(money("2000"))
                                                .build())
                                        .bumpDesignated(money("6000.01"))
                                        .build()))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[1].windUp.sharesDistributed[0].bumpDesignated",
                        "must be at most what s. 88(1)(d)(ii) allows on the parent's part of the shares, their value"
                                + " when control was last acquired less the greater of their cost amount then and now:"
                                + " $6000.00"));
    }

    @Test
    void windUpSharesWithoutFairMarketValue() {
        var req = request(
                corp("holdco").name("HoldCo").build(),
                corp("opco")
                        .name("OpCo")
                        .windUp(WindUpYear.builder()
                                .cash(money("10000"))
                                .shareClasses(List.of(WindUpYear.ClassOfShares.builder()
                                        .id(COMMON)
                                        .issuedShares(BigDecimal.valueOf(100))
                                        .paidUpCapital(money("100"))
                                        .build()))
                                .shareholders(List.of(soleHolder("holdco", "common", 60, money("50"), Money.ZERO)))
                                .otherShareholders(List.of(WindUpYear.OtherShareholder.builder()
                                        .holderId(PersonId.of("sam"))
                                        .kind(WindUpYear.HolderKind.INDIVIDUAL)
                                        .holdings(List.of(WindUpYear.SharesOfAClass.builder()
                                                .shareClassId(COMMON)
                                                .shares(BigDecimal.valueOf(40))
                                                .build()))
                                        .build()))
                                .sharesDistributed(List.of(WindUpYear.SharesDistributed.builder()
                                        .corporationId(CorporationId.of("subco"))
                                        .shares(BigDecimal.TEN)
                                        .adjustedCostBase(money("2000"))
                                        .build()))
                                .build())
                        .build());
        assertRefused(
                req,
                error(
                        "corporations[1].windUp.sharesDistributed[0].fairMarketValue",
                        "must be given unless the parent holds all the corporation's shares: a part not the parent's"
                                + " passes at fair market value (s. 69(5)(a)), and with no parent their value is"
                                + " among the funds distributed (s. 84(2))"));
    }

    /**
     * Ontario Taxation Act, 2007 s. 116(4): when instalments are required under both the federal Act and Ontario's
     * Act, a provincial instalment option differing from the federal option is refused.
     */
    @Test
    void provincialInstalmentOptionMustMatchFederalWhenBothRequired() {
        var req = request(corp("opco")
                .activeBusinessIncome(money("200000"))
                .instalments(InstalmentFrequency.MONTHLY)
                .instalmentOption(InstalmentOption.FIRST_INSTALMENT_BASE)
                .provincialInstalments(OntarioInstalments.builder()
                        .instalmentOption(InstalmentOption.ESTIMATED_TAX)
                        .estimatedTax(money("6000"))
                        .build())
                .opening(Opening.builder()
                        .federalTax(money("12000"))
                        .provincialTax(money("5000"))
                        .taxableIncome(money("100000"))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].provincialInstalments.instalmentOption",
                        "must match the federal instalment option when instalments are required under both the"
                                + " federal Act and the province's Act"));
    }

    /**
     * When the federal option is omitted (elected as FIRST_INSTALMENT_BASE), specifying a different Ontario option
     * while both federal and Ontario instalments are required is also refused under TA 2007 s. 116(4).
     */
    @Test
    void provincialInstalmentOptionMustMatchElectedFederalWhenFederalOmitted() {
        var req = request(corp("opco")
                .activeBusinessIncome(money("200000"))
                .instalments(InstalmentFrequency.MONTHLY)
                .provincialInstalments(OntarioInstalments.builder()
                        .instalmentOption(InstalmentOption.ESTIMATED_TAX)
                        .estimatedTax(money("6000"))
                        .build())
                .opening(Opening.builder()
                        .federalTax(money("12000"))
                        .provincialTax(money("5000"))
                        .taxableIncome(money("100000"))
                        .build())
                .build());
        assertRefused(
                req,
                error(
                        "corporations[0].provincialInstalments.instalmentOption",
                        "must match the federal instalment option when instalments are required under both the"
                                + " federal Act and the province's Act"));
    }

    /**
     * When only provincial instalments are required (federal first base <= $3,000, s. 157(2.1)), TA 2007 s. 116(4)
     * does not bind the Ontario option to the federal one; when provincial option is omitted, it aligns to federal.
     */
    @Test
    void provincialInstalmentOptionAllowedIndependentWhenOnlyProvincialRequiredAndAlignedWhenOmitted() {
        var onlyProvincial = request(corp("opco")
                .activeBusinessIncome(money("200000"))
                .instalments(InstalmentFrequency.MONTHLY)
                .instalmentOption(InstalmentOption.FIRST_INSTALMENT_BASE)
                .provincialInstalments(OntarioInstalments.builder()
                        .instalmentOption(InstalmentOption.ESTIMATED_TAX)
                        .estimatedTax(money("6000"))
                        .build())
                .opening(Opening.builder()
                        .federalTax(money("1000"))
                        .provincialTax(money("5000"))
                        .taxableIncome(money("100000"))
                        .build())
                .build());
        var onlyProvincialPayments = calculate(onlyProvincial)
                .corporations()
                .get(CorporationId.of("opco"))
                .payments();
        assertThat(onlyProvincialPayments.federalInstalmentsRequired()).isFalse();
        assertThat(onlyProvincialPayments.provincialInstalmentsRequired()).isTrue();
        assertThat(onlyProvincialPayments.instalmentsPaid()).isEqualTo(money("6000"));

        var omittedProvincialOption = request(corp("opco")
                .activeBusinessIncome(money("200000"))
                .instalments(InstalmentFrequency.MONTHLY)
                .instalmentOption(InstalmentOption.ESTIMATED_TAX)
                .estimatedTax(money("12000"))
                .provincialInstalments(
                        OntarioInstalments.builder().estimatedTax(money("4800")).build())
                .opening(Opening.builder()
                        .federalTax(money("12000"))
                        .provincialTax(money("5000"))
                        .taxableIncome(money("100000"))
                        .build())
                .build());
        var alignedPayments = calculate(omittedProvincialOption)
                .corporations()
                .get(CorporationId.of("opco"))
                .payments();
        assertThat(alignedPayments.federalInstalmentsRequired()).isTrue();
        assertThat(alignedPayments.provincialInstalmentsRequired()).isTrue();
        assertThat(alignedPayments.instalmentsPaid()).isEqualTo(money("16800"));
    }

    /** CorporateTaxRequest.refused invokes DividendsReceivedInTheYear, CorporateNetCapitalLossYears, VintagesOfEarlierYears, and TaxationYearEndsGiven. */
    @Test
    void staticRefusedInvokesAllFourRequestLevelValidators() {
        var year = Year.of(2026);

        var badDividendDay = corp("opco")
                .dividendsReceived(List.of(TaxableDividendReceived.builder()
                        .fromCorporationId(CorporationId.of("payer"))
                        .dividends(Dividends.of(DividendType.NON_ELIGIBLE, money("1000")))
                        .safeIncome(money("500"))
                        .receivedOn(day("2025-12-31"))
                        .build()))
                .build();
        assertThat(CorporateTaxRequest.refused(List.of(badDividendDay), year))
                .containsExactly(error(
                        "corporations[0].dividendsReceived[0].receivedOn",
                        DividendsReceivedInTheYear.Validator.MESSAGE));

        var badNetCapitalLossYears = corp("opco")
                .opening(Opening.builder()
                        .netCapitalLosses(Map.of(day("2026-12-31"), money("1000")))
                        .build())
                .netCapitalLossesCarriedBack(Map.of(day("1995-12-31"), money("500")))
                .build();
        assertThat(CorporateTaxRequest.refused(List.of(badNetCapitalLossYears), year))
                .containsExactlyInAnyOrder(
                        error(
                                "corporations[0].opening.netCapitalLosses",
                                CorporateNetCapitalLossYears.Validator.MESSAGE),
                        error(
                                "corporations[0].netCapitalLossesCarriedBack",
                                CorporateNetCapitalLossYears.Validator.MESSAGE));

        var badVintages = corp("opco")
                .opening(Opening.builder()
                        .nonCapitalLossesByYear(Map.of(day("2026-06-30"), money("1000")))
                        .donations(Map.of(day("2026-01-01"), money("500")))
                        .build())
                .build();
        assertThat(CorporateTaxRequest.refused(List.of(badVintages), year))
                .containsExactlyInAnyOrder(
                        error(
                                "corporations[0].opening.nonCapitalLossesByYear",
                                VintagesOfEarlierYears.Validator.MESSAGE),
                        error("corporations[0].opening.donations", VintagesOfEarlierYears.Validator.MESSAGE));

        var badYearEnds = corp("opco")
                .opening(Opening.builder()
                        .taxationYearEnds(List.of(day("2024-12-31"), day("2025-12-30")))
                        .nonCapitalLossesByYear(Map.of(day("2023-12-31"), money("1000")))
                        .build())
                .build();
        assertThat(CorporateTaxRequest.refused(List.of(badYearEnds), year))
                .containsExactlyInAnyOrder(
                        error(
                                "corporations[0].opening.taxationYearEnds[1]",
                                "must end with the opening's last day, the day before this year starts"),
                        error(
                                "corporations[0].opening.nonCapitalLossesByYear",
                                "must be keyed by one of opening.taxationYearEnds"));
    }

    @Test
    void mismatchedSecondInstalmentBasesWithActualInstalmentsRefused() {
        var missingProvSecond = corp("opco")
                .activeBusinessIncome(money("200000"))
                .opening(Opening.builder()
                        .taxableIncome(money("200000"))
                        .federalTax(money("10000"))
                        .provincialTax(money("5000"))
                        .secondInstalmentBase(money("8000"))
                        .build())
                .actualInstalments(
                        ActualInstalments.builder().payments(List.of()).build())
                .build();
        assertRefused(
                requestFor(Year.of(2026), missingProvSecond),
                error(
                        "corporations[0].opening.provincialSecondInstalmentBase",
                        "must be given when opening.secondInstalmentBase and actualInstalments are given and"
                                + " both federal and provincial instalments are required under the same option"));

        var missingFedSecond = corp("opco")
                .activeBusinessIncome(money("200000"))
                .opening(Opening.builder()
                        .taxableIncome(money("200000"))
                        .federalTax(money("10000"))
                        .provincialTax(money("5000"))
                        .provincialSecondInstalmentBase(money("4000"))
                        .build())
                .actualInstalments(
                        ActualInstalments.builder().payments(List.of()).build())
                .build();
        assertRefused(
                requestFor(Year.of(2026), missingFedSecond),
                error(
                        "corporations[0].opening.secondInstalmentBase",
                        "must be given when opening.provincialSecondInstalmentBase and actualInstalments are"
                                + " given and both federal and provincial instalments are required under the same"
                                + " option"));

        // Even when instalments == NONE, charges() evaluates monthly instalments under s. 161(2), so mismatched
        // second bases must still be refused.
        var noneWithMismatchedSecond = missingProvSecond.withInstalments(InstalmentFrequency.NONE);
        assertRefused(
                requestFor(Year.of(2026), noneWithMismatchedSecond),
                error(
                        "corporations[0].opening.provincialSecondInstalmentBase",
                        "must be given when opening.secondInstalmentBase and actualInstalments are given and"
                                + " both federal and provincial instalments are required under the same option"));
    }

    @Test
    void earlierYearRemunerationExplicitYearEndValidation() {
        var badYearEnd = corp("opco")
                .taxYearStart(day("2026-04-01"))
                .taxYearEnd(day("2026-12-31"))
                .earlierYearsRemunerationPaid(List.of(EarlierYearRemuneration.builder()
                        .year(Year.of(2025))
                        .yearEnd(day("2026-04-01"))
                        .amount(money("1000"))
                        .paymentDate(day("2026-11-01"))
                        .build()))
                .build();
        assertRefused(
                requestFor(Year.of(2026), badYearEnd),
                error(
                        "corporations[0].earlierYearsRemunerationPaid[0].yearEnd",
                        "must be before the corporation's tax year start"),
                error("corporations[0].earlierYearsRemunerationPaid[0].yearEnd", "must fall in year"));
    }
}
