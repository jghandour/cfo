package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils.calculate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.id.PayerId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.tax.PersonalTaxRequest.ChildCarePayment;
import com.jagsits.financial.personal.tax.PersonalTaxRequest.Dependant;
import com.jagsits.financial.personal.tax.PersonalTaxRequest.MedicalExpense;
import com.jagsits.financial.personal.tax.PersonalTaxRequest.PayDeductions;
import com.jagsits.financial.personal.tax.PersonalTaxRequest.PensionSplitElection;
import com.jagsits.financial.personal.tax.PersonalTaxRequest.RightsOrThingsReturn;
import com.jagsits.financial.personal.tax.PersonalTaxRequest.SeparateReturnClaims;
import com.jagsits.financial.personal.tax.PersonalTaxRequest.SeparationIncome;
import com.jagsits.financial.personal.tax.PersonalTaxRequest.T2125;
import com.jagsits.financial.personal.tax.PersonalTaxRequest.Taxpayer;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Validator and calculator refusals for {@link PersonalTaxRequest}, each asserted on its exact field path and message.
 */
class PersonalTaxValidationRefusalsTest implements WithAssertions {

    private static final PersonId P1 = PersonId.of("p1");
    private static final PersonId P2 = PersonId.of("p2");
    private static final PersonId P3 = PersonId.of("p3");
    private static final PersonId P4 = PersonId.of("p4");
    private static final PersonId C1 = PersonId.of("c1");
    private static final PersonId UNKNOWN = PersonId.of("unknown");
    private static final PayerId HOLDCO = PayerId.of("holdco");

    private void assertRefused(PersonalTaxRequest request, ValidationError... expected) {
        assertThatThrownBy(() -> calculate(request))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors()).containsExactlyInAnyOrder(expected));
    }

    @Test
    void capitalLossesTransferredCarriedBack() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(50)
                        .otherIncome(money("100000"))
                        .sharesGainOrLoss(money("-80000"))
                        .bondsGainOrLoss(money("60000"))
                        .capitalLossesTransferred(money("40000"))
                        .netCapitalLossForYearClaimed(money("5000"))
                        .lossCarryback(T1ALossCarryback.builder()
                                .netCapitalLossToFirstYear(money("25000"))
                                .build())
                        .dateOfDeath(day("2026-06-15"))
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(49)
                                .otherIncome(money("60000"))
                                .build()))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].lossCarryback",
                        "must carry back no more net capital loss than the year's without the capital losses the"
                                + " estate transfers: $10000.00 (s. 164(6)(f))"));
    }

    @Test
    void childCareElection() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .childCareElectedHigherIncomeId(P3)
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(40)
                                .employmentIncome(money("50000"))
                                .weeksSupportingPersonUnavailable(10)
                                .childCarePayments(List.of(ChildCarePayment.builder()
                                        .dependantId(C1)
                                        .amount(money("6000"))
                                        .build()))
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .age(38)
                                .employmentIncome(money("50000"))
                                .build()))
                .dependants(List.of(Dependant.builder().id(C1).age(4).build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "childCareElectedHigherIncomeId",
                        "must be one of two in the request who are each other's supporting person"));
    }

    @Test
    void childCareWhoPaid() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.NOT_ELECTED)
                        .build())
                .childCareElectedHigherIncomeId(P1)
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(40)
                                .employmentIncome(money("60000"))
                                .childCarePayments(List.of(ChildCarePayment.builder()
                                        .dependantId(UNKNOWN)
                                        .amount(money("8000"))
                                        .build()))
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .age(38)
                                .employmentIncome(money("60000"))
                                .build()))
                .dependants(List.of(Dependant.builder().id(C1).age(4).build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "childCareElectedHigherIncomeId",
                        "must be one of two in the request who are each other's supporting person"),
                ValidationError.of(
                        "people[0].childCarePayments[0].dependantId", "must be the id of a dependant in the request"));
    }

    @Test
    void claimants() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .people(List.of(
                        Taxpayer.builder().id(P1).age(50).build(),
                        Taxpayer.builder().id(P2).age(48).build()))
                .dependants(List.of(
                        Dependant.builder().age(10).claimantIds(List.of(P2)).build(),
                        Dependant.builder().age(8).claimantIds(List.of(P3)).build()))
                .build();

        assertRefused(request, ValidationError.of("dependants[1].claimantIds", "must name people in the request"));
    }

    @Test
    void commissionExpenses() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .age(40)
                        .employmentIncome(money("60000"))
                        .employmentExpenses(money("3000"))
                        .commissionEmployeeExpenses(money("5000"))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].commissionEmployeeExpenses",
                        "must not be more than employmentExpenses, which includes it"));
    }

    @Test
    void cppDisabledMonthsAndElection() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(63)
                                .employmentIncome(money("40000"))
                                .pensionableEarnings(money("30000"))
                                .pensionableMonths(9)
                                .disabledMonths(Set.of(13))
                                .cppElectedToStop(YearMonth.parse("2026-03"))
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .age(66)
                                .employmentIncome(money("40000"))
                                .disabledMonths(Set.of(4))
                                .cppElectedToStop(YearMonth.parse("2027-01"))
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of("people[0].disabledMonths[]", "must be less than or equal to 12"),
                ValidationError.of(
                        "people[1].pensionableMonths",
                        "must not be null without a birthDate in a year CPP covers only some months of (the 18th or"
                                + " 70th birthday's, a death's, disabledMonths', cppElectedToStop's,"
                                + " cppElectionRevoked's)"),
                ValidationError.of(
                        "people[1].pensionableEarnings",
                        "must not be null in a year CPP covers only some months of (the 18th or 70th birthday's, a"
                                + " death's, disabledMonths', cppElectedToStop's, cppElectionRevoked's)"),
                ValidationError.of("people[1].cppElectedToStop", "must not be after the year"),
                ValidationError.of(
                        "people[0].cppElectedToStop",
                        "must be from the month of the day after the 65th birthday to that of the day before the"
                                + " 70th"));
    }

    @Test
    void cppElectionRevoked() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .birthDate(day("1959-08-20"))
                                .employmentIncome(money("40000"))
                                .pensionableEarnings(money("20000"))
                                .cppElectionRevoked(YearMonth.parse("2026-05"))
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .birthDate(day("1959-08-20"))
                                .employmentIncome(money("40000"))
                                .pensionableEarnings(money("20000"))
                                .cppElectedToStop(YearMonth.parse("2026-02"))
                                .cppElectionRevoked(YearMonth.parse("2026-09"))
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of("people[1].cppElectionRevoked", "must be in a year after cppElectedToStop's"),
                ValidationError.of("people[0].cppElectionRevoked", "must not be given without cppElectedToStop"));
    }

    @Test
    void cppElectionRevokedLate() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .people(List.of(
                        Taxpayer.builder()
                                .id(P3)
                                .name("Alex")
                                .birthDate(day("1959-08-20"))
                                .employmentIncome(money("40000"))
                                .cppElectedToStop(YearMonth.parse("2025-02"))
                                .cppElectionRevoked(YearMonth.parse("2027-01"))
                                .build(),
                        Taxpayer.builder()
                                .id(P4)
                                .name("Sam")
                                .birthDate(day("1955-01-10"))
                                .employmentIncome(money("40000"))
                                .pensionableEarnings(Money.ZERO)
                                .cppElectedToStop(YearMonth.parse("2024-05"))
                                .cppElectionRevoked(YearMonth.parse("2026-04"))
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[1].cppElectionRevoked",
                        "must be from the month of the day after the 65th birthday to that of the day before the"
                                + " 70th"),
                ValidationError.of("people[0].cppElectionRevoked", "must not be after the year"));
    }

    @Test
    void cppMonths18thBirthday() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Sam")
                        .age(18)
                        .employmentIncome(money("12000"))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].pensionableEarnings",
                        "must not be null in a year CPP covers only some months of (the 18th or 70th birthday's, a"
                                + " death's, disabledMonths', cppElectedToStop's, cppElectionRevoked's)"),
                ValidationError.of(
                        "people[0].pensionableMonths",
                        "must not be null without a birthDate in a year CPP covers only some months of (the 18th or"
                                + " 70th birthday's, a death's, disabledMonths', cppElectedToStop's,"
                                + " cppElectionRevoked's)"));
    }

    @Test
    void cppRetirementPensionBeforeEarliestAge() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .birthDate(day("1966-05-15"))
                        .employmentIncome(money("30000"))
                        .cppRetirementPensionFirstPayment(YearMonth.parse("2026-05"))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of("people[0].cppRetirementPensionFirstPayment", "must not be before 2026-06"));
    }

    @Test
    void cppRetirementPensionFirstPayment() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .birthDate(day("1960-05-01"))
                                .employmentIncome(money("30000"))
                                .pensionableEarnings(money("10000"))
                                .cppRetirementPensionFirstPayment(YearMonth.parse("2026-06"))
                                .cppElectedToStop(YearMonth.parse("2026-03"))
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .age(64)
                                .employmentIncome(money("30000"))
                                .cppRetirementPensionFirstPayment(YearMonth.parse("2026-02"))
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of("people[0].cppElectedToStop", "must not be before cppRetirementPensionFirstPayment"),
                ValidationError.of(
                        "people[1].birthDate", "must not be null in the year of cppRetirementPensionFirstPayment"));
    }

    @Test
    void creditAndLossRefusedTogether() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(50)
                        .interestAndInvestmentIncome(money("10000"))
                        .foreignNonBusinessIncome(money("10000"))
                        .foreignNonBusinessTaxPaid(money("2000"))
                        .foreignNonBusinessIncomeTaxDeducted(Money.ZERO)
                        .foreignTaxCreditClaimed(money("1500.01"))
                        .sharesGainOrLoss(money("20000"))
                        .netCapitalLosses(Map.of(Year.of(2025), money("5000")))
                        .netCapitalLossesClaimed(money("6000"))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].netCapitalLossesClaimed",
                        "must be at most the net capital losses of other years: $5000.00"),
                ValidationError.of(
                        "people[0].foreignTaxCreditClaimed",
                        "must be at most the non-business-income tax paid less what s. 20(11) and (12) deduct, T2209"
                                + " line 1: $1500.00"));
    }

    @Test
    void dateOfDeathOutsideYear() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Sam")
                        .age(60)
                        .otherIncome(money("60000"))
                        .sharesGainOrLoss(money("-8000"))
                        .netCapitalLosses(Map.of(Year.of(2025), money("10000")))
                        .dateOfDeath(day("2025-12-31"))
                        .build()))
                .build();

        assertRefused(request, ValidationError.of("people[0].dateOfDeath", "must be in the request's year"));
    }

    @Test
    void electionsRefusedTogether() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(true)
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(50)
                                .interestAndInvestmentIncome(money("10000"))
                                .foreignNonBusinessIncome(money("10000"))
                                .foreignNonBusinessTaxPaid(money("2000"))
                                .foreignNonBusinessIncomeTaxDeducted(money("1600"))
                                .sharesGainOrLoss(money("20000"))
                                .netCapitalLosses(Map.of(Year.of(2025), money("5000")))
                                .netCapitalLossesClaimed(money("6000"))
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .age(50)
                                .interestAndInvestmentIncome(money("10000"))
                                .foreignNonBusinessIncome(money("10000"))
                                .foreignNonBusinessTaxPaid(money("2000"))
                                .foreignNonBusinessIncomeTaxDeducted(money("1600"))
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[1].foreignNonBusinessIncomeTaxDeducted",
                        "must be at most the foreign non-business-income tax paid on the income, less what s. 20(11)"
                                + " deducts: $1500.00"),
                ValidationError.of(
                        "people[0].foreignNonBusinessIncomeTaxDeducted",
                        "must be at most the foreign non-business-income tax paid on the income, less what s. 20(11)"
                                + " deducts: $1500.00"),
                ValidationError.of(
                        "people[0].netCapitalLossesClaimed",
                        "must be at most the net capital losses of other years: $5000.00"));
    }

    @Test
    void eligibleDependantClaimedTwice() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(40)
                        .employmentIncome(money("60000"))
                        .build()))
                .dependants(List.of(
                        Dependant.builder()
                                .age(8)
                                .claims(Dependant.Claims.builder()
                                        .eligibleDependantClaimantId(P1)
                                        .build())
                                .build(),
                        Dependant.builder()
                                .age(5)
                                .claims(Dependant.Claims.builder()
                                        .eligibleDependantClaimantId(P1)
                                        .build())
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "dependants[0].claims.eligibleDependantClaimantId",
                        "must claim it for one dependant only (s. 118(4)(a))"),
                ValidationError.of(
                        "dependants[1].claims.eligibleDependantClaimantId",
                        "must claim it for one dependant only (s. 118(4)(a))"));
    }

    @Test
    void eligibleDependantWithSpouseAllYear() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(40)
                                .employmentIncome(money("60000"))
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .age(40)
                                .employmentIncome(money("30000"))
                                .build()))
                .dependants(List.of(Dependant.builder()
                        .age(8)
                        .claims(Dependant.Claims.builder()
                                .eligibleDependantClaimantId(P1)
                                .build())
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "dependants[0].claims.eligibleDependantClaimantId",
                        "must be without a spouse at some time in the year to claim it (s. 118(1)(b)(i))"));
    }

    @Test
    void eligibleIndividual() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        Taxpayer.builder().id(P1).age(50).build(),
                        Taxpayer.builder().id(P2).age(50).build()))
                .dependants(List.of(Dependant.builder()
                        .age(10)
                        .claimantIds(List.of(P1))
                        .eligibleIndividualId(P2)
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of("dependants[0].eligibleIndividualId", "must be one of the dependant's claimants"));
    }

    @Test
    void fields() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(1990))
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .age(50)
                                .employmentIncome(money("-1"))
                                .build(),
                        Taxpayer.builder().id(P1).age(40).build(),
                        Taxpayer.builder()
                                .id(P3)
                                .age(30)
                                .interestAndInvestmentIncome(money("1000"))
                                .foreignNonBusinessIncome(money("5000"))
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of("people", "size must be between 1 and 2"),
                ValidationError.of("year", "must be 2025 or later: no earlier year's figures are stored"),
                ValidationError.of("people[0].employmentIncome", "must be greater than or equal to 0"),
                ValidationError.of(
                        "people[2].foreignNonBusinessIncome",
                        "must not be more than interestAndInvestmentIncome, which includes it"),
                ValidationError.of("people[1].id", "duplicate id p1"),
                ValidationError.of("year", "must be greater than or equal to 2000"));
    }

    @Test
    void foreignTaxCreditPastLine1() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(50)
                        .interestAndInvestmentIncome(money("60000"))
                        .foreignNonBusinessIncome(money("10000"))
                        .foreignNonBusinessTaxPaid(money("1000"))
                        .foreignNonBusinessIncomeTaxDeducted(Money.ZERO)
                        .foreignTaxCreditClaimed(money("1200"))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].foreignTaxCreditClaimed",
                        "must be at most the non-business-income tax paid less what s. 20(11) and (12) deduct, T2209"
                                + " line 1: $1000.00"));
    }

    @Test
    void foreignTaxDeductionPastTaxPaid() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(50)
                        .interestAndInvestmentIncome(money("10000"))
                        .foreignNonBusinessIncome(money("10000"))
                        .foreignNonBusinessTaxPaid(money("2000"))
                        .foreignNonBusinessIncomeTaxDeducted(money("1600"))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].foreignNonBusinessIncomeTaxDeducted",
                        "must be at most the foreign non-business-income tax paid on the income, less what s. 20(11)"
                                + " deducts: $1500.00"));
    }

    @Test
    void giftsClaimedInYearBefore() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(money("2000"))
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(60)
                                .interestAndInvestmentIncome(money("40000"))
                                .dateOfDeath(day("2026-06-30"))
                                .ownGifts(money("3000"))
                                .giftsMadeByThem(money("5000"))
                                .giftsClaimedInYearBefore(money("500"))
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .age(58)
                                .interestAndInvestmentIncome(money("30000"))
                                .giftsMadeByThem(money("100"))
                                .giftsClaimedInYearBefore(money("100"))
                                .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2025))
                        .people(List.of(
                                Taxpayer.builder()
                                        .id(P1)
                                        .name("Alex")
                                        .age(59)
                                        .interestAndInvestmentIncome(money("50000"))
                                        .ownGifts(money("1000"))
                                        .giftsClaimed(money("1000"))
                                        .build(),
                                Taxpayer.builder()
                                        .id(P2)
                                        .name("Sam")
                                        .age(57)
                                        .interestAndInvestmentIncome(money("30000"))
                                        .build()))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[1].giftsClaimedInYearBefore",
                        "must be left out: only a final return carries gifts back (s. 118.1(1) \"total charitable"
                                + " gifts\" (c)(i)(B))"),
                ValidationError.of(
                        "people[0].giftsMadeByThem",
                        "must be, with the others' gifts made by them, at most the household's gifts of the year:"
                                + " $2000.00 (a gift is made by one person, s. 118.1(1) \"total charitable gifts\""
                                + " (c)(i)(B))"),
                ValidationError.of(
                        "people[0].giftsClaimedInYearBefore",
                        "must claim at least the $1000.00 the year before claimed: a lower claim isn't a carry-back"
                                + " (s. 152(6)(c) reassesses for a deduction claimed; lowering one is a request under"
                                + " s. 152(4))"),
                ValidationError.of(
                        "people[1].giftsMadeByThem",
                        "must be left out: only a final return carries gifts back (s. 118.1(1) \"total charitable"
                                + " gifts\" (c)(i)(B))"));
    }

    @Test
    void giftsClaimedPastHousehold() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .donations(money("1000"))
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(50)
                                .interestAndInvestmentIncome(money("60000"))
                                .ownGifts(money("200"))
                                .giftsClaimed(money("1100"))
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .age(48)
                                .interestAndInvestmentIncome(money("30000"))
                                .giftsClaimed(money("1000"))
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].giftsClaimed",
                        "with the other's, must claim at most the household's gifts past their own: $1000.00"),
                ValidationError.of(
                        "people[1].giftsClaimed",
                        "with the other's, must claim at most the household's gifts past their own: $1000.00"));
    }

    @Test
    void lossCarryBackPrecedingYears() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2027))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(50)
                        .rentalIncome(money("-2500"))
                        .lossCarryback(T1ALossCarryback.builder()
                                .nonCapitalLossToFirstYear(money("3000"))
                                .nonCapitalLossToSecondYear(money("100"))
                                .nonCapitalLossToThirdYear(money("100"))
                                .build())
                        .build()))
                .precedingYears(List.of(PersonalTaxRequest.builder()
                        .year(Year.of(2026))
                        .people(List.of(Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(49)
                                .interestAndInvestmentIncome(money("52000"))
                                .build()))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].lossCarryback",
                        "must carry back no more non-capital loss than the year's: $2500.00 (Form T1A, amount L)"),
                ValidationError.of(
                        "people[0].lossCarryback.nonCapitalLossToThirdYear",
                        "must carry back only to a preceding year the person filed in"),
                ValidationError.of(
                        "people[0].lossCarryback.nonCapitalLossToSecondYear",
                        "must carry back only to a preceding year the person filed in"));
    }

    @Test
    void lossCarrybackNegative() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(50)
                        .rentalIncome(money("-2000"))
                        .lossCarryback(T1ALossCarryback.builder()
                                .nonCapitalLossToFirstYear(money("-500"))
                                .build())
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].lossCarryback.nonCapitalLossToFirstYear", "must be greater than or equal to 0"));
    }

    @Test
    void lossesClaimedPastPool() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(50)
                        .interestAndInvestmentIncome(money("60000"))
                        .sharesGainOrLoss(money("20000"))
                        .netCapitalLosses(Map.of(Year.of(2025), money("5000")))
                        .netCapitalLossesClaimed(money("6000"))
                        .nonCapitalLosses(Map.of(Year.of(2025), money("1000")))
                        .nonCapitalLossesClaimed(money("1500"))
                        .minimumTaxCarryoverClaimed(money("100"))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].nonCapitalLossesClaimed",
                        "must be at most the non-capital losses of other years not expired: $1000.00"),
                ValidationError.of(
                        "people[0].minimumTaxCarryoverClaimed",
                        "must be at most the minimum tax carried forward and not expired: $0.00"),
                ValidationError.of(
                        "people[0].netCapitalLossesClaimed",
                        "must be at most the net capital losses of other years: $5000.00"));
    }

    @Test
    void netCapitalLossYears() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(50)
                                .sharesGainOrLoss(money("20000"))
                                .netCapitalLosses(Map.of(
                                        Year.of(1995),
                                        money("1000"),
                                        Year.of(2026),
                                        money("500"),
                                        Year.of(2030),
                                        money("100")))
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .age(50)
                                .sharesGainOrLoss(money("20000"))
                                .netCapitalLosses(Map.of(Year.of(1987), money("1000"), Year.of(2029), money("100")))
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].netCapitalLosses",
                        "must give loss years other than the year, at most three after it, and none from 1988 to 2000"
                                + " (an inclusion rate other than one-half)"));
    }

    @Test
    void netTaxOwingBelowNil() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(45)
                        .netTaxOwingYearBefore(money("-4561.93"))
                        .build()))
                .build();

        assertRefused(
                request, ValidationError.of("people[0].netTaxOwingYearBefore", "must be greater than or equal to 0"));
    }

    @Test
    void noAge() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .employmentIncome(money("100000"))
                        .build()))
                .build();

        assertRefused(request, ValidationError.of("people[0].age", "must not be null without a birthDate"));
    }

    @Test
    void parentAge() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .age(40)
                        .otherIncome(money("50000"))
                        .build()))
                .dependants(List.of(Dependant.builder()
                        .age(12)
                        .type(Dependant.Type.PARENT_OR_GRANDPARENT)
                        .infirm(true)
                        .build()))
                .build();

        assertRefused(
                request, ValidationError.of("dependants[0].age", "must be at least 18 for a parent or grandparent"));
    }

    @Test
    void pensionSplit() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .age(70)
                                .rrifPayments(money("40000"))
                                .build(),
                        Taxpayer.builder().id(P2).age(70).build()))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.ShareOfTheMaximum.builder()
                                .pensionerId(P3)
                                .share(Rate.of("1.5"))
                                .build())
                        .build())
                .build();

        assertRefused(
                request,
                ValidationError.of("policy.pensionSplit.pensionerId", "must name a person in the request"),
                ValidationError.of("policy.pensionSplit.share", "must be less than or equal to 1"));
    }

    @Test
    void pensionSplitLastYear() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .age(70)
                                .rrifPayments(money("40000"))
                                .splitPensionDeductionLastYear(money("-1"))
                                .build(),
                        Taxpayer.builder().id(P2).age(70).build()))
                .policy(PersonalTaxPolicy.builder()
                        .pensionSplit(PensionSplitting.LEAST_TAX)
                        .build())
                .build();

        assertRefused(
                request,
                ValidationError.of("people[0].splitPensionDeductionLastYear", "must be greater than or equal to 0"));
    }

    @Test
    void pre1986CapitalLossBalance() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(70)
                        .sharesGainOrLoss(money("2000"))
                        .netCapitalLosses(Map.of(Year.of(1984), money("1000"), Year.of(2010), money("5000")))
                        .pre1986CapitalLossBalance(money("1500"))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].pre1986CapitalLossBalance",
                        "must not be more than the netCapitalLosses of loss years before 1986"));
    }

    @Test
    void precedingYears() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2027))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(50)
                        .rentalIncome(money("-2500"))
                        .build()))
                .precedingYears(List.of(
                        PersonalTaxRequest.builder()
                                .year(Year.of(2027))
                                .people(List.of(Taxpayer.builder()
                                        .id(P1)
                                        .name("Alex")
                                        .age(50)
                                        .build()))
                                .build(),
                        PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(Taxpayer.builder()
                                        .id(P1)
                                        .name("Alex")
                                        .age(49)
                                        .build()))
                                .precedingYears(List.of(PersonalTaxRequest.builder()
                                        .year(Year.of(2025))
                                        .people(List.of(Taxpayer.builder()
                                                .id(P1)
                                                .name("Alex")
                                                .age(48)
                                                .build()))
                                        .build()))
                                .build(),
                        PersonalTaxRequest.builder()
                                .year(Year.of(2026))
                                .people(List.of(Taxpayer.builder()
                                        .id(P1)
                                        .name("Alex")
                                        .age(49)
                                        .build()))
                                .build(),
                        PersonalTaxRequest.builder()
                                .year(Year.of(2023))
                                .people(List.of(Taxpayer.builder()
                                        .id(P1)
                                        .name("Alex")
                                        .age(46)
                                        .build()))
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "precedingYears[1].precedingYears",
                        "must be empty: a preceding year carries no preceding years of its own"),
                ValidationError.of(
                        "precedingYears[3].year", "must be 2025 or later: no earlier year's figures are stored"),
                ValidationError.of("precedingYears[2].year", "must not duplicate another preceding year"),
                ValidationError.of(
                        "precedingYears[0].year", "must be one of the three years before the request's year"),
                ValidationError.of(
                        "precedingYears[3].year", "must be one of the three years before the request's year"));
    }

    @Test
    void rightsOrThingsReturnWithoutSalaryOwed() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Sam")
                        .age(60)
                        .interestAndInvestmentIncome(money("40000"))
                        .dateOfDeath(day("2026-06-30"))
                        .rightsOrThingsReturn(RightsOrThingsReturn.builder().build())
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].rightsOrThingsReturn",
                        "a separate return of rights or things needs rights or things owed at death (s. 70(2))"));
    }

    @Test
    void separateReturnClaimsRefusedTogether() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .birthDate(day("1943-05-01"))
                        .employmentIncome(money("206069.80"))
                        .pensionableEarnings(Money.ZERO)
                        .dateOfDeath(day("2026-01-02"))
                        .employmentIncomeOwedAtDeath(money("1"))
                        .disability(true)
                        .claimsDisabilityAmount(false)
                        .medicalExpenses(List.of(MedicalExpense.builder()
                                .payerId(P1)
                                .amount(money("1693"))
                                .build()))
                        .finalReturnClaims(SeparateReturnClaims.builder()
                                .disabilityAmount(money("7526.90"))
                                .provincialDisabilityAmount(money("7526.90"))
                                .allowableMedicalExpenses(money("1525.28"))
                                .provincialAllowableMedicalExpenses(money("1525.28"))
                                .build())
                        .rightsOrThingsReturn(RightsOrThingsReturn.builder()
                                .elected(true)
                                .claims(SeparateReturnClaims.builder()
                                        .allowableMedicalExpenses(money("6688.70"))
                                        .provincialAllowableMedicalExpenses(money("6688.70"))
                                        .build())
                                .build())
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].finalReturnClaims.disabilityAmount",
                        "must be nil or omitted: the person is not claiming or not eligible for the disability tax"
                                + " credit (s. 118.3(1))"),
                ValidationError.of(
                        "people[0].finalReturnClaims.provincialDisabilityAmount",
                        "must be nil or omitted: the person is not claiming or not eligible for the disability tax"
                                + " credit"),
                ValidationError.of(
                        "people[0].rightsOrThingsReturn.claims.allowableMedicalExpenses",
                        "must be at most what the return may deduct: $0.00"),
                ValidationError.of(
                        "people[0].rightsOrThingsReturn.claims.provincialAllowableMedicalExpenses",
                        "must be at most what the return may deduct: $0.00"),
                ValidationError.of(
                        "people[0].finalReturnClaims.allowableMedicalExpenses",
                        "must be at most what the return may deduct: $0.00"),
                ValidationError.of(
                        "people[0].finalReturnClaims.provincialAllowableMedicalExpenses",
                        "must be at most what the return may deduct: $0.00"));
    }

    @Test
    void separationIncome() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .netIncomesBeforeSeparation(List.of(
                        SeparationIncome.builder()
                                .personId(P1)
                                .income(money("-1"))
                                .build(),
                        SeparationIncome.builder()
                                .personId(P3)
                                .income(money("5000"))
                                .build()))
                .people(List.of(
                        Taxpayer.builder().id(P1).age(45).build(),
                        Taxpayer.builder().id(P2).age(45).build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "netIncomesBeforeSeparation", "must be for two people in the request who aren't a couple"),
                ValidationError.of("netIncomesBeforeSeparation[0].income", "must be greater than or equal to 0"));
    }

    @Test
    void separationIncomePerson() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .netIncomesBeforeSeparation(List.of(
                        SeparationIncome.builder()
                                .personId(P1)
                                .income(money("4000"))
                                .build(),
                        SeparationIncome.builder()
                                .personId(P3)
                                .income(money("5000"))
                                .build(),
                        SeparationIncome.builder()
                                .personId(P1)
                                .income(money("6000"))
                                .build(),
                        SeparationIncome.builder().income(money("7000")).build()))
                .people(List.of(
                        Taxpayer.builder().id(P1).age(45).build(),
                        Taxpayer.builder().id(P2).age(45).build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "netIncomesBeforeSeparation[1].personId", "must be a person in the request, named once"),
                ValidationError.of(
                        "netIncomesBeforeSeparation[2].personId", "must be a person in the request, named once"),
                ValidationError.of("netIncomesBeforeSeparation[3].personId", "must not be null"));
    }

    @Test
    void sharedApartInfirmAdult() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .couple(false)
                .people(List.of(
                        Taxpayer.builder().id(P1).age(50).build(),
                        Taxpayer.builder().id(P2).age(48).build()))
                .dependants(List.of(
                        Dependant.builder()
                                .age(30)
                                .infirm(true)
                                .claimantIds(List.of(P1, P2))
                                .build(),
                        Dependant.builder().age(25).infirm(true).build(),
                        Dependant.builder()
                                .age(30)
                                .infirm(true)
                                .claimantIds(List.of(P1))
                                .build(),
                        Dependant.builder().age(10).infirm(true).build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "dependants[0].claimantIds", "must not be both of two who aren't a couple for an infirm adult"),
                ValidationError.of(
                        "dependants[1].claimantIds",
                        "must not be both of two who aren't a couple for an infirm adult"));
    }

    @Test
    void splitDividendsPastSlips() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .age(50)
                        .splitEligibleDividends(money("6000"))
                        .splitNonEligibleDividends(money("3000"))
                        .t5Slips(List.of(T5Slip.builder()
                                .payerId(HOLDCO)
                                .eligibleDividends(money("5000"))
                                .nonEligibleDividends(money("3000"))
                                .build()))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].splitEligibleDividends",
                        "must not be more than the t5Slips' and t3Slips' dividends of its kind, which include it"));
    }

    @Test
    void splitFromNonPensioner() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(70)
                                .rrifPayments(money("40000"))
                                .t1032(PensionSplitElection.builder()
                                        .splitPensionAmount(money("10000"))
                                        .build())
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .age(60)
                                .interestAndInvestmentIncome(money("5000"))
                                .t1032(PensionSplitElection.builder()
                                        .splitPensionAmount(money("500"))
                                        .build())
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of("people[1].t1032.splitPensionAmount", "has no eligible pension income to split"));
    }

    @Test
    void splitOtherIncomePastOtherIncome() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .age(50)
                        .otherIncome(money("100"))
                        .splitOtherIncome(money("200"))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].splitOtherIncome", "must not be more than otherIncome, which includes it"));
    }

    @Test
    void splitPastMaximum() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(70)
                                .rrifPayments(money("40000"))
                                .t1032(PensionSplitElection.builder()
                                        .splitPensionAmount(money("20000.01"))
                                        .build())
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .age(70)
                                .rrifPayments(money("6000"))
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].t1032.splitPensionAmount",
                        "must be at most the maximum split-pension amount, T1032 line 21: $20000.00"),
                ValidationError.of(
                        "people[1].t1032",
                        "must be given with the spouse's: each pensioner's split-pension amount, or neither"));
    }

    @Test
    void splitWithoutCouple() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(70)
                        .rrifPayments(money("40000"))
                        .t1032(PensionSplitElection.builder()
                                .splitPensionAmount(money("10000"))
                                .build())
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].t1032.splitPensionAmount",
                        "must be one of the couple: a split needs a pension transferee"));
    }

    @Test
    void spouseAmountByUnnamed() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(
                        Taxpayer.builder()
                                .id(P1)
                                .name("Alex")
                                .age(40)
                                .employmentIncome(money("60000"))
                                .claimsSpouseAmount(true)
                                .build(),
                        Taxpayer.builder()
                                .id(P2)
                                .name("Sam")
                                .age(40)
                                .employmentIncome(money("5000"))
                                .supportsSpouse(true)
                                .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].claimsSpouseAmount",
                        "must support their spouse to claim the spouse amount (s. 118(1)(a))"));
    }

    @Test
    void spouseAmountWithoutSpouse() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(40)
                        .employmentIncome(money("60000"))
                        .claimsSpouseAmount(true)
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].claimsSpouseAmount", "must have a spouse in the year to claim the spouse amount"));
    }

    @Test
    void t2125BirthDate() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(46)
                        .businesses(List.of(T2125.builder()
                                .name("Alex Consulting")
                                .grossSales(money("10000"))
                                .build()))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].birthDate",
                        "must not be null with businesses: CPP Act s. 13 counts the months from 18 to 70"));
    }

    @Test
    void t2125Lines() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .birthDate(day("1980-06-15"))
                        .businesses(List.of(
                                T2125.builder()
                                        .name("Alex Consulting")
                                        .grossSales(money("1000"))
                                        .salesTaxAndAdjustments(money("1500"))
                                        .advertising(money("-1"))
                                        .build(),
                                T2125.builder()
                                        .name("Alex Advice")
                                        .type(T2125.Type.PROFESSIONAL)
                                        .grossSales(money("5000"))
                                        .purchases(money("200"))
                                        .build()))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].businesses[0].salesTaxAndAdjustments",
                        "must not be more than grossSales, which includes it"),
                ValidationError.of("people[0].businesses[0].advertising", "must be greater than or equal to 0"),
                ValidationError.of(
                        "people[0].businesses[1].purchases",
                        "must be 0 on a PROFESSIONAL T2125: Part 3D is for business income"));
    }

    @Test
    void t2125PayDeductions() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Sam")
                        .birthDate(day("1985-03-01"))
                        .employmentIncome(money("50000"))
                        .payDeductions(PayDeductions.builder()
                                .baseCppContributions(money("2301.75"))
                                .enhancedCppContributions(money("465"))
                                .eiPremiums(money("815"))
                                .build())
                        .businesses(List.of(T2125.builder()
                                .name("Sam Design")
                                .type(T2125.Type.PROFESSIONAL)
                                .grossSales(money("40000"))
                                .build()))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].payDeductions",
                        "must be null with businesses and employmentIncome: Schedule 8 Part 5 reads the T4s' boxes 16,"
                                + " 16A and 26"));
    }

    @Test
    void t2125PayDeductionsOwedAtDeath() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Sam")
                        .birthDate(day("1985-03-01"))
                        .dateOfDeath(day("2026-06-30"))
                        .employmentIncomeOwedAtDeath(money("4000"))
                        .payDeductions(PayDeductions.builder()
                                .baseCppContributions(money("24.75"))
                                .enhancedCppContributions(money("5"))
                                .eiPremiums(money("65.2"))
                                .build())
                        .businesses(List.of(T2125.builder()
                                .name("Sam Design")
                                .type(T2125.Type.PROFESSIONAL)
                                .grossSales(money("40000"))
                                .build()))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].payDeductions",
                        "must be null with businesses and employmentIncome: Schedule 8 Part 5 reads the T4s' boxes 16,"
                                + " 16A and 26"));
    }

    @Test
    void t5Slips() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .age(50)
                        .t5Slips(List.of(
                                T5Slip.builder()
                                        .eligibleDividends(money("5000"))
                                        .build(),
                                T5Slip.builder()
                                        .payerId(HOLDCO)
                                        .nonEligibleDividends(money("-1"))
                                        .build()))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of("people[0].t5Slips[0].payerId", "must not be null"),
                ValidationError.of("people[0].t5Slips[1].nonEligibleDividends", "must be greater than or equal to 0"));
    }

    @Test
    void usSocialSecurityStateTaxWithoutBenefits() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(66)
                        .usSocialSecurityStateTaxPaid(money("100"))
                        .usSocialSecurityBenefitsStateTaxed(money("1000"))
                        .interestAndInvestmentIncome(money("40000"))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].usSocialSecurityBenefitsStateTaxed", "must be at most usSocialSecurityBenefits"));
    }

    @Test
    void usSocialSecurityStateTaxWithoutItsPortion() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(66)
                        .usSocialSecurityBenefits(money("30000"))
                        .usSocialSecurityStateTaxPaid(money("100"))
                        .interestAndInvestmentIncome(money("40000"))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].usSocialSecurityBenefitsStateTaxed",
                        "must be given with usSocialSecurityStateTaxPaid: the portion of the benefits it was imposed"
                                + " on"));
    }

    @Test
    void usSocialSecurityStateTaxedWithoutTax() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2026))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Alex")
                        .age(66)
                        .usSocialSecurityBenefits(money("30000"))
                        .usSocialSecurityBenefitsStateTaxed(money("25500"))
                        .interestAndInvestmentIncome(money("40000"))
                        .build()))
                .build();

        assertRefused(
                request,
                ValidationError.of(
                        "people[0].usSocialSecurityStateTaxPaid",
                        "must be given with usSocialSecurityBenefitsStateTaxed: the state's tax on that portion"));
    }

    @Test
    void yearBeforeFirstStoredTable() {
        var request = PersonalTaxRequest.builder()
                .year(Year.of(2024))
                .people(List.of(Taxpayer.builder()
                        .id(P1)
                        .name("Sam")
                        .age(40)
                        .employmentIncome(money("50000"))
                        .build()))
                .build();

        assertRefused(
                request, ValidationError.of("year", "must be 2025 or later: no earlier year's figures are stored"));
    }
}
