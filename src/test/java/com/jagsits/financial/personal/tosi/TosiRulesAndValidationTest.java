package com.jagsits.financial.personal.tosi;

import static com.jagsits.financial.personal.tosi.TosiResponse.Exclusion.*;
import static com.jagsits.financial.personal.tosi.TosiTestUtils.ALEX;
import static com.jagsits.financial.personal.tosi.TosiTestUtils.OPCO;
import static com.jagsits.financial.personal.tosi.TosiTestUtils.SAM;
import static com.jagsits.financial.personal.tosi.TosiTestUtils.calculate;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import jakarta.validation.ConstraintValidatorContext;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Covers calculator edge paths ({@code derivedFrom} partial/full splits, student/disability inheritance under 24,
 * deceased under-24 / heir under-17 boundaries, competing returns allocation) and all validator/normalizer branches
 * (including incomplete-request guards) for {@code personal.tosi}.
 */
class TosiRulesAndValidationTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final PersonId PAT = PersonId.of("pat");
    private static final CorporationId SUBCO = CorporationId.of("subco");

    @Test
    void derivedFromPartialAndFullSplitsAndUnder24StudentDisabilityInheritance() {
        // 1) derivedFrom with 60% from related business OPCO, 40% remainder derived from no business (excluded)
        var partialDerived = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1995-01-01"))
                        .sourceIndividuals(List.of(ALEX))
                        .build())
                .corporations(List.of(
                        TosiRequest.Corporation.builder()
                                .id(OPCO)
                                .carriesOnBusiness(true)
                                .activelyEngaged(List.of(ALEX))
                                .build(),
                        TosiRequest.Corporation.builder()
                                .id(SUBCO)
                                .carriesOnBusiness(false)
                                .build()))
                .dividends(List.of(
                        TosiRequest.Dividend.builder()
                                .corporationId(SUBCO)
                                .taxableAmount(Money.of(1_000))
                                .derivedFrom(List.of(TosiRequest.DerivedFrom.builder()
                                        .corporationId(OPCO)
                                        .part(Rate.of("0.6"))
                                        .build()))
                                .build(),
                        TosiRequest.Dividend.builder()
                                .corporationId(SUBCO)
                                .taxableAmount(Money.of(500))
                                .derivedFrom(List.of(TosiRequest.DerivedFrom.builder()
                                        .corporationId(OPCO)
                                        .part(Rate.ONE)
                                        .build()))
                                .build()))
                .build();
        var derivedResp = calculate(partialDerived);
        assertThat(derivedResp.dividends().get(0).excludedAmount()).isEqualTo(Money.of(400));
        assertThat(derivedResp.dividends().get(1).excludedAmount()).isEqualTo(Money.ZERO);
        assertThat(derivedResp.splitIncome()).isEqualTo(Money.of(1_100));

        // 2) Under 24 inheriting from non-parent: fullTimeStudent -> INHERITED_BEFORE_24; disabilityAmount ->
        // INHERITED_BEFORE_24
        var deceasedAunt = TosiRequest.Individual.builder()
                .id(PAT)
                .birthDate(LocalDate.parse("1980-01-01"))
                .deathDate(LocalDate.parse("2025-06-01"))
                .build();
        var studentReq = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("2005-01-01"))
                        .fullTimeStudent(true)
                        .sourceIndividuals(List.of(ALEX))
                        .build())
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(OPCO)
                        .carriesOnBusiness(true)
                        .activelyEngaged(List.of(ALEX))
                        .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(1_000))
                        .inheritedFrom(deceasedAunt)
                        .build()))
                .build();
        var studentResp = calculate(studentReq);
        assertThat(studentResp.dividends().getFirst().exclusion()).isEqualTo(INHERITED_BEFORE_24);

        var disabilityReq = studentReq.withIndividual(
                studentReq.getIndividual().withFullTimeStudent(false).withDisabilityAmount(true));
        var disabilityResp = calculate(disabilityReq);
        assertThat(disabilityResp.dividends().getFirst().exclusion()).isEqualTo(INHERITED_BEFORE_24);

        // 3) Heir under 17 inheriting from 30yo deceased -> NOT deemed 24 (attained24 false for under-17);
        //    Heir 20 inheriting from deceased who died at 22 -> NOT deemed 24 (deceased did not attain 24 before death)
        var under17Heir = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("2012-01-01"))
                        .sourceIndividuals(List.of(ALEX))
                        .holdings(List.of(TosiRequest.Holding.builder()
                                .corporationId(OPCO)
                                .averageWeeklyHours(BigDecimal.ZERO)
                                .votes(Rate.ONE)
                                .value(Rate.ONE)
                                .build()))
                        .build())
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(OPCO)
                        .carriesOnBusiness(true)
                        .activelyEngaged(List.of(ALEX))
                        .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(1_000))
                        .inheritedFrom(deceasedAunt)
                        .build()))
                .build();
        assertThat(calculate(under17Heir).dividends().getFirst().excluded()).isFalse();

        var deceasedAt22 = TosiRequest.Individual.builder()
                .id(PAT)
                .birthDate(LocalDate.parse("2001-06-01"))
                .deathDate(LocalDate.parse("2024-01-01"))
                .build();
        var heir20FromYoungDeceased = under17Heir
                .withIndividual(under17Heir.getIndividual().withBirthDate(LocalDate.parse("2005-01-01")))
                .withDividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(1_000))
                        .inheritedFrom(deceasedAt22)
                        .build()));
        assertThat(calculate(heir20FromYoungDeceased).dividends().getFirst().excluded())
                .isFalse();
    }

    @Test
    void competingReturnsAndNormalizerUnresolvedIds() {
        // Competing returns: individual has BOTH safe harbour (SAFE_HARBOUR_CAPITAL_RETURN) and arm's-length return
        // (REASONABLE_RETURN_ON_ARMS_LENGTH_CAPITAL) on two dividends -> exercises ReturnsAllocation
        // cycle/firstExclusion
        var competing = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("2005-01-01"))
                        .sourceIndividuals(List.of(ALEX))
                        .holdings(List.of(
                                TosiRequest.Holding.builder()
                                        .corporationId(OPCO)
                                        .averageWeeklyHours(BigDecimal.ZERO)
                                        .votes(Rate.ZERO)
                                        .value(Rate.ZERO)
                                        .contributions(List.of(TosiRequest.Contribution.builder()
                                                .value(Money.of(100_000))
                                                .daysUsed(365)
                                                .build()))
                                        .reasonableReturnOnArmsLengthCapital(Money.of(2_000))
                                        .build(),
                                TosiRequest.Holding.builder()
                                        .corporationId(SUBCO)
                                        .averageWeeklyHours(BigDecimal.ZERO)
                                        .votes(Rate.ZERO)
                                        .value(Rate.ZERO)
                                        .reasonableReturnOnArmsLengthCapital(Money.of(1_000))
                                        .build()))
                        .build())
                .corporations(List.of(
                        TosiRequest.Corporation.builder()
                                .id(OPCO)
                                .carriesOnBusiness(true)
                                .activelyEngaged(List.of(ALEX))
                                .build(),
                        TosiRequest.Corporation.builder()
                                .id(SUBCO)
                                .carriesOnBusiness(true)
                                .activelyEngaged(List.of(ALEX))
                                .build()))
                .dividends(List.of(
                        TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(3_000))
                                .build(),
                        TosiRequest.Dividend.builder()
                                .corporationId(SUBCO)
                                .taxableAmount(Money.of(2_000))
                                .build()))
                .build();
        var compResp = calculate(competing);
        assertThat(compResp.splitIncome()).isEqualTo(Money.ZERO);
        assertThat(compResp.dividends().get(0).exclusion()).isEqualTo(SAFE_HARBOUR_CAPITAL_RETURN);

        // Normalizer resolves UnresolvedId to CorporationId (if in corporations) or PersonId (otherwise),
        // and leaves resolved PartyIds untouched across individual, spouse, otherSpouses, deceasedSpouse, inheritedFrom
        var withUnresolved = Json.mapper().readValue("""
                        {
                          "year": 2026,
                          "individual": {
                            "id": "sam",
                            "birthDate": "1990-01-01",
                            "holdings": [
                              {
                                "corporationId": "opco",
                                "averageWeeklyHours": 0,
                                "shareholdings": {
                                  "corporationId": "opco",
                                  "shareClasses": [
                                    { "id": "common", "issuedShares": 100, "voting": true, "fairMarketValuePerShare": 10 }
                                  ],
                                  "shareholders": [
                                    { "holderId": "subco", "shareClassId": "common", "shares": 50 },
                                    { "holderId": "sam", "shareClassId": "common", "shares": 50 }
                                  ]
                                }
                              }
                            ]
                          },
                          "corporations": [{ "id": "opco" }, { "id": "subco" }]
                        }
                        """, TosiRequest.class);
        var normalized = TosiTestUtils.NORMALIZER.normalize(withUnresolved);
        var resolvedHolders = normalized
                .getIndividual()
                .getHoldings()
                .getFirst()
                .findShareholdings()
                .orElseThrow()
                .getShareholders();
        assertThat(resolvedHolders.get(0).getHolderId()).isEqualTo(SUBCO);
        assertThat(resolvedHolders.get(1).getHolderId()).isEqualTo(SAM);
    }

    private static Set<ValidationError> errors(TosiRequest request) {
        try {
            TosiTestUtils.NORMALIZER.normalize(request);
            return Set.of();
        } catch (InvalidRequestException e) {
            return e.getErrors();
        }
    }

    private static ValidationError error(String field, String message) {
        return ValidationError.of(field, message);
    }

    @Test
    void refusesInvalidRequestsWithExactFieldAndMessage() {
        var jamie = PersonId.of("jamie");
        var kim = PersonId.of("kim");
        var zeroHolding = TosiRequest.Holding.builder()
                .corporationId(OPCO)
                .averageWeeklyHours(BigDecimal.ZERO)
                .votes(Rate.ZERO)
                .value(Rate.ZERO)
                .build();
        var opco = TosiRequest.Corporation.builder()
                .id(OPCO)
                .servicesIncome(true)
                .ownBusinessIncome(true)
                .carriesOnBusiness(true)
                .shareholders(List.of(TosiTestUtils.owner(ALEX, "0.5"), TosiTestUtils.owner(jamie, "0.5")))
                .build();
        var alex = TosiRequest.Individual.builder()
                .id(ALEX)
                .birthDate(LocalDate.parse("1975-03-01"))
                .sourceIndividuals(List.of(jamie))
                .holdings(List.of(TosiRequest.Holding.builder()
                        .corporationId(OPCO)
                        .averageWeeklyHours(BigDecimal.ZERO)
                        .votes(Rate.of("0.5"))
                        .value(Rate.of("0.5"))
                        .build()))
                .build();
        var base = TosiRequest.builder()
                .year(YEAR)
                .individual(alex)
                .corporations(List.of(opco))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(10_000))
                        .build()))
                .build();
        var samBase = TosiRequest.Individual.builder()
                .id(SAM)
                .birthDate(LocalDate.parse("1960-03-01"))
                .sourceIndividuals(List.of(ALEX))
                .holdings(List.of(zeroHolding))
                .build();

        // Missing individual
        assertThat(errors(base.withIndividual(null))).containsExactly(error("individual", "must not be null"));

        // Deceased spouse missing deathDate, and deceased spouse died in the year
        assertThat(errors(base.withDeceasedSpouse(samBase)))
                .containsExactly(error(
                        "deceasedSpouse.deathDate",
                        "must be given: s. 120.4(1.1)(c)(ii) reads the deceased spouse's last taxation year"));
        assertThat(errors(base.withDeceasedSpouse(samBase.withDeathDate(LocalDate.parse("2026-04-01")))))
                .containsExactly(error(
                        "deceasedSpouse.deathDate",
                        "must be before the year: a spouse dying in the year is the spouse's or another spouse's"
                                + " deathDate"));

        // Inherited-from missing deathDate and deathDate after the year
        assertThat(errors(base.withDividends(List.of(
                        TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(10_000))
                                .inheritedFrom(samBase.withId(jamie))
                                .build(),
                        TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(10_000))
                                .inheritedFrom(samBase.withId(kim).withDeathDate(LocalDate.parse("2027-03-01")))
                                .build()))))
                .containsExactlyInAnyOrder(
                        error(
                                "dividends[0].inheritedFrom.deathDate",
                                "must be given: s. 120.4(1.1)(b) reaches property acquired as a consequence of a death"),
                        error("dividends[1].inheritedFrom.deathDate", "must be in or before the year"));

        // Spouse and otherSpouse died before the year
        assertThat(errors(base.withSpouse(samBase.withDeathDate(LocalDate.parse("2024-05-01")))
                        .withOtherSpouses(List.of(samBase.withId(kim).withDeathDate(LocalDate.parse("2024-05-01"))))))
                .containsExactlyInAnyOrder(
                        error(
                                "spouse.deathDate",
                                "must be in the year: a spouse who died before it is the deceasedSpouse"),
                        error(
                                "otherSpouses[0].deathDate",
                                "must be in the year: a spouse who died before it is the deceasedSpouse"));

        // Spouse union dates and missing dividend receivedOn
        assertThat(errors(base.withIndividual(alex.withUnionStartDate(LocalDate.parse("2026-01-15")))
                        .withSpouse(samBase.withUnionEndDate(LocalDate.parse("2025-12-31")))
                        .withOtherSpouses(List.of(samBase.withId(kim)
                                .withUnionStartDate(LocalDate.parse("2026-09-01"))
                                .withUnionEndDate(LocalDate.parse("2026-08-01"))))))
                .containsExactlyInAnyOrder(
                        error("individual.unionStartDate", "is given for a spouse only"),
                        error("dividends[0].receivedOn", "must be given: a spouse's union begins or ends in the year"),
                        error("spouse.unionEndDate", "must be in the year"),
                        error("otherSpouses[0].unionEndDate", "must be after the unionStartDate"));

        // Union dates on inheritedFrom and deceasedSpouse
        assertThat(errors(base.withDeceasedSpouse(samBase.withDeathDate(LocalDate.parse("2024-05-01"))
                                .withUnionStartDate(LocalDate.parse("2026-02-01")))
                        .withDividends(List.of(TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(10_000))
                                .inheritedFrom(samBase.withId(jamie)
                                        .withDeathDate(LocalDate.parse("2025-05-01"))
                                        .withUnionEndDate(LocalDate.parse("2026-03-01")))
                                .build()))))
                .containsExactlyInAnyOrder(
                        error("dividends[0].inheritedFrom.unionEndDate", "is given for a spouse only"),
                        error("deceasedSpouse.unionStartDate", "is given for a spouse only"));

        // Shareholdings missing fairMarketValuePerShare
        var missingValue = Shareholdings.builder()
                .corporationId(OPCO)
                .shareClasses(List.of(
                        ShareClass.builder()
                                .id(ShareClassId.of("a"))
                                .voting(true)
                                .issuedShares(BigDecimal.valueOf(100))
                                .fairMarketValuePerShare(UnitPrice.of(0))
                                .build(),
                        ShareClass.builder()
                                .id(ShareClassId.of("b"))
                                .voting(false)
                                .issuedShares(BigDecimal.valueOf(900))
                                .build()))
                .shareholders(List.of(
                        Shareholding.builder()
                                .holderId(ALEX)
                                .shareClassId(ShareClassId.of("a"))
                                .shares(BigDecimal.valueOf(10))
                                .build(),
                        Shareholding.builder()
                                .holderId(ALEX)
                                .shareClassId(ShareClassId.of("b"))
                                .shares(BigDecimal.valueOf(90))
                                .build(),
                        Shareholding.builder()
                                .holderId(kim)
                                .shareClassId(ShareClassId.of("a"))
                                .shares(BigDecimal.valueOf(90))
                                .build(),
                        Shareholding.builder()
                                .holderId(kim)
                                .shareClassId(ShareClassId.of("b"))
                                .shares(BigDecimal.valueOf(810))
                                .build()))
                .build();
        assertThat(errors(base.withIndividual(alex.withHoldings(List.of(TosiRequest.Holding.builder()
                        .corporationId(OPCO)
                        .averageWeeklyHours(BigDecimal.ZERO)
                        .shareholdings(missingValue)
                        .build())))))
                .containsExactly(error(
                        "individual.holdings[0].shareholdings.shareClasses[1].fairMarketValuePerShare",
                        "must be given: \"excluded shares\" (b)(ii) compares the fair market value of the shares owned"
                                + " with that of all the issued shares"));

        // Contribution daysUsed: 366 rejected in a 365-day year (individual, otherSpouses, deceasedSpouse dying in
        // non-leap year), accepted in a 366-day leap year (2024) and for a deceasedSpouse dying in a leap year (2024)
        var holding366 = zeroHolding.withContributions(List.of(TosiRequest.Contribution.builder()
                .value(Money.of(10_000))
                .daysUsed(366)
                .build()));
        assertThat(errors(base.withIndividual(alex.withHoldings(List.of(holding366)))
                        .withOtherSpouses(List.of(samBase.withId(kim).withHoldings(List.of(holding366))))
                        .withDeceasedSpouse(samBase.withDeathDate(LocalDate.parse("2025-05-01"))
                                .withHoldings(List.of(holding366)))))
                .containsExactlyInAnyOrder(
                        error(
                                "individual.holdings[0].contributions[0].daysUsed",
                                "must not exceed the days in the year"),
                        error(
                                "otherSpouses[0].holdings[0].contributions[0].daysUsed",
                                "must not exceed the days in the year"),
                        error(
                                "deceasedSpouse.holdings[0].contributions[0].daysUsed",
                                "must not exceed the days in the year"));
        assertThat(errors(base.withYear(Year.of(2024)).withIndividual(alex.withHoldings(List.of(holding366)))))
                .isEmpty();
        assertThat(errors(base.withDeceasedSpouse(
                        samBase.withDeathDate(LocalDate.parse("2024-05-01")).withHoldings(List.of(holding366)))))
                .isEmpty();
    }

    @Test
    void validatorsRejectInvalidInputsAndAcceptIncompleteRequestsBeforeFieldValidation() {
        var ctx = Mockito.mock(ConstraintValidatorContext.class, Mockito.RETURNS_DEEP_STUBS);

        // 1) DeathDates: spouse death outside year, otherSpouses death outside year,
        //    deceasedSpouse missing deathDate or deathDate in year, inheritedFrom missing or future deathDate
        var badDeaths = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1990-01-01"))
                        .build())
                .spouse(TosiRequest.Individual.builder()
                        .id(ALEX)
                        .birthDate(LocalDate.parse("1960-01-01"))
                        .deathDate(LocalDate.parse("2025-12-31"))
                        .build())
                .otherSpouses(List.of(TosiRequest.Individual.builder()
                        .id(PAT)
                        .birthDate(LocalDate.parse("1960-01-01"))
                        .deathDate(LocalDate.parse("2027-01-01"))
                        .build()))
                .deceasedSpouse(TosiRequest.Individual.builder()
                        .id(PersonId.of("old"))
                        .birthDate(LocalDate.parse("1960-01-01"))
                        .build())
                .corporations(List.of(TosiRequest.Corporation.builder().id(OPCO).build()))
                .dividends(List.of(
                        TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(100))
                                .inheritedFrom(TosiRequest.Individual.builder()
                                        .id(PersonId.of("aunt1"))
                                        .birthDate(LocalDate.parse("1960-01-01"))
                                        .build())
                                .build(),
                        TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(100))
                                .inheritedFrom(TosiRequest.Individual.builder()
                                        .id(PersonId.of("aunt2"))
                                        .birthDate(LocalDate.parse("1960-01-01"))
                                        .deathDate(LocalDate.parse("2027-01-01"))
                                        .build())
                                .build()))
                .build();
        assertThatThrownBy(() -> TosiTestUtils.NORMALIZER.normalize(badDeaths))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains(
                                        "spouse.deathDate",
                                        "otherSpouses[0].deathDate",
                                        "deceasedSpouse.deathDate",
                                        "dividends[0].inheritedFrom.deathDate",
                                        "dividends[1].inheritedFrom.deathDate"));

        var deceasedSpouseInYear = badDeaths.withDeceasedSpouse(TosiRequest.Individual.builder()
                .id(PersonId.of("old"))
                .birthDate(LocalDate.parse("1960-01-01"))
                .deathDate(LocalDate.parse("2026-06-01"))
                .build());
        assertThatThrownBy(() -> TosiTestUtils.NORMALIZER.normalize(deceasedSpouseInYear))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains("deceasedSpouse.deathDate"));

        // 2) SpouseUnions: unionStartDate/EndDate on individual, deceasedSpouse, inheritedFrom;
        //    spouse union dates outside year or end <= start
        var badUnions = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1990-01-01"))
                        .unionStartDate(LocalDate.parse("2026-01-01"))
                        .unionEndDate(LocalDate.parse("2026-06-01"))
                        .build())
                .deceasedSpouse(TosiRequest.Individual.builder()
                        .id(PersonId.of("old"))
                        .birthDate(LocalDate.parse("1960-01-01"))
                        .deathDate(LocalDate.parse("2025-01-01"))
                        .unionStartDate(LocalDate.parse("2026-01-01"))
                        .unionEndDate(LocalDate.parse("2026-06-01"))
                        .build())
                .spouse(TosiRequest.Individual.builder()
                        .id(ALEX)
                        .birthDate(LocalDate.parse("1960-01-01"))
                        .unionStartDate(LocalDate.parse("2025-12-31"))
                        .unionEndDate(LocalDate.parse("2027-01-01"))
                        .build())
                .otherSpouses(List.of(TosiRequest.Individual.builder()
                        .id(PAT)
                        .birthDate(LocalDate.parse("1960-01-01"))
                        .unionStartDate(LocalDate.parse("2026-06-01"))
                        .unionEndDate(LocalDate.parse("2026-06-01"))
                        .build()))
                .corporations(List.of(TosiRequest.Corporation.builder().id(OPCO).build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(100))
                        .receivedOn(LocalDate.parse("2026-05-01"))
                        .inheritedFrom(TosiRequest.Individual.builder()
                                .id(PersonId.of("aunt"))
                                .birthDate(LocalDate.parse("1960-01-01"))
                                .deathDate(LocalDate.parse("2025-01-01"))
                                .unionStartDate(LocalDate.parse("2026-01-01"))
                                .unionEndDate(LocalDate.parse("2026-06-01"))
                                .build())
                        .build()))
                .build();
        assertThatThrownBy(() -> TosiTestUtils.NORMALIZER.normalize(badUnions))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains(
                                        "individual.unionStartDate",
                                        "individual.unionEndDate",
                                        "deceasedSpouse.unionStartDate",
                                        "deceasedSpouse.unionEndDate",
                                        "spouse.unionStartDate",
                                        "spouse.unionEndDate",
                                        "otherSpouses[0].unionEndDate",
                                        "dividends[0].inheritedFrom.unionStartDate",
                                        "dividends[0].inheritedFrom.unionEndDate"));

        // 3) DividendDays, KnownCorporations, OneHolder, TosiRequest @AssertTrue
        var badDivDaysAndCorps = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1990-01-01"))
                        .build())
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(OPCO)
                        .taxationYears(List.of(TosiRequest.TaxationYear.builder()
                                .end(LocalDate.parse("2026-06-30"))
                                .build()))
                        .build()))
                .dividends(List.of(
                        TosiRequest.Dividend.builder()
                                .corporationId(CorporationId.of("unknown"))
                                .taxableAmount(Money.of(100))
                                .receivedOn(LocalDate.parse("2025-12-31"))
                                .derivedFrom(List.of(TosiRequest.DerivedFrom.builder()
                                        .corporationId(CorporationId.of("unknown2"))
                                        .part(Rate.of("0.5"))
                                        .build()))
                                .build(),
                        TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(100))
                                .build()))
                .build();
        assertThatThrownBy(() -> TosiTestUtils.NORMALIZER.normalize(badDivDaysAndCorps))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .extracting(ValidationError::field)
                                .contains(
                                        "dividends[0].corporationId",
                                        "dividends[0].derivedFrom[0].corporationId",
                                        "dividends[0].receivedOn",
                                        "dividends[1].receivedOn"));

        var oneHolder = new OneHolder.Validator();
        assertThat(oneHolder.isValid(null, ctx)).isTrue();
        assertThat(oneHolder.isValid(
                        TosiRequest.Shareholder.builder().value(Rate.ONE).build(), ctx))
                .isFalse();
        assertThat(oneHolder.isValid(
                        TosiRequest.Shareholder.builder()
                                .personId(ALEX)
                                .corporationId(OPCO)
                                .value(Rate.ONE)
                                .build(),
                        ctx))
                .isFalse();

        // 4) Incomplete-request null guards on validators & normalizer
        var contributionDays = new ContributionDays.Validator();
        var deathDates = new DeathDates.Validator();
        var dividendDays = new DividendDays.Validator();
        var knownCorps = new KnownCorporations.Validator();
        var spouseUnions = new SpouseUnions.Validator();

        assertThat(contributionDays.isValid(null, ctx)).isTrue();
        assertThat(contributionDays.isValid(TosiRequest.builder().year(null).build(), ctx))
                .isTrue();
        assertThat(deathDates.isValid(null, ctx)).isTrue();
        assertThat(deathDates.isValid(TosiRequest.builder().year(null).build(), ctx))
                .isTrue();
        assertThat(dividendDays.isValid(null, ctx)).isTrue();
        assertThat(dividendDays.isValid(TosiRequest.builder().year(null).build(), ctx))
                .isTrue();
        assertThat(knownCorps.isValid(null, ctx)).isTrue();
        assertThat(spouseUnions.isValid(null, ctx)).isTrue();
        assertThat(spouseUnions.isValid(TosiRequest.builder().year(null).build(), ctx))
                .isTrue();

        var incomplete = TosiRequest.builder()
                .year(YEAR)
                .individual(null)
                .corporations(Arrays.asList(
                        null,
                        TosiRequest.Corporation.builder()
                                .id(null)
                                .taxationYears(Arrays.asList(
                                        null,
                                        TosiRequest.TaxationYear.builder()
                                                .end(null)
                                                .build()))
                                .build()))
                .otherSpouses(Arrays.asList(
                        null,
                        TosiRequest.Individual.builder()
                                .id(PAT)
                                .birthDate(LocalDate.parse("1960-01-01"))
                                .unionStartDate(LocalDate.parse("2026-06-01"))
                                .build()))
                .dividends(Arrays.asList(
                        null,
                        TosiRequest.Dividend.builder()
                                .corporationId(null)
                                .taxableAmount(Money.of(100))
                                .derivedFrom(Arrays.asList(
                                        null,
                                        TosiRequest.DerivedFrom.builder()
                                                .corporationId(null)
                                                .part(null)
                                                .build()))
                                .build()))
                .build();
        assertThat(contributionDays.isValid(incomplete, ctx)).isTrue();
        assertThat(deathDates.isValid(incomplete, ctx)).isTrue();
        assertThat(dividendDays.isValid(incomplete, ctx)).isFalse();
        assertThat(knownCorps.isValid(incomplete, ctx)).isTrue();
        assertThat(spouseUnions.isValid(incomplete, ctx)).isTrue();
        assertThatThrownBy(() -> TosiTestUtils.NORMALIZER.normalize(incomplete))
                .isInstanceOf(InvalidRequestException.class);

        // Normalizer & validators with null lists via JSON + null holding/shareholder elements
        var jsonNullLists = Json.mapper().readValue("""
                        {
                          "year": 2026,
                          "corporations": null,
                          "otherSpouses": null,
                          "dividends": null
                        }
                        """, TosiRequest.class);
        assertThat(contributionDays.isValid(jsonNullLists, ctx)).isTrue();
        assertThat(deathDates.isValid(jsonNullLists, ctx)).isTrue();
        assertThat(dividendDays.isValid(jsonNullLists, ctx)).isTrue();
        assertThat(knownCorps.isValid(jsonNullLists, ctx)).isTrue();
        assertThat(spouseUnions.isValid(jsonNullLists, ctx)).isTrue();
        var normalizer = (DefaultTosiNormalizer) TosiTestUtils.NORMALIZER;
        assertThat(normalizer.complete(jsonNullLists)).isNotNull();

        var withNullHoldings = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1990-01-01"))
                        .holdings(Arrays.asList(
                                null,
                                TosiRequest.Holding.builder()
                                        .corporationId(OPCO)
                                        .shareholdings(Shareholdings.builder()
                                                .shareholders(Arrays.asList(
                                                        null,
                                                        Shareholding.builder()
                                                                .holderId(null)
                                                                .shareClassId(ShareClassId.of("c"))
                                                                .shares(BigDecimal.ONE)
                                                                .build()))
                                                .build())
                                        .build()))
                        .build())
                .build();
        assertThat(normalizer.complete(withNullHoldings)).isNotNull();
        assertThat(contributionDays.isValid(withNullHoldings, ctx)).isTrue();
        var jsonNullHoldingsAndContributions = Json.mapper().readValue("""
                        {
                          "year": 2026,
                          "individual": {
                            "id": "sam",
                            "birthDate": "1990-01-01",
                            "holdings": null
                          },
                          "spouse": {
                            "id": "alex",
                            "birthDate": "1990-01-01",
                            "holdings": [
                              { "corporationId": "opco", "averageWeeklyHours": 0, "contributions": null },
                              { "corporationId": "opco", "averageWeeklyHours": 0, "contributions": [null] }
                            ]
                          }
                        }
                        """, TosiRequest.class);
        assertThat(contributionDays.isValid(jsonNullHoldingsAndContributions, ctx))
                .isTrue();

        // TosiRequest @AssertTrue guards (Holding, TaxationYear, Dividend derivedFrom sum)
        assertThat(TosiRequest.Holding.builder()
                        .corporationId(OPCO)
                        .votes(Rate.ONE)
                        .value(null)
                        .build()
                        .isSharesGiven())
                .isFalse();
        assertThat(TosiRequest.Holding.builder()
                        .corporationId(OPCO)
                        .votes(null)
                        .value(Rate.ONE)
                        .build()
                        .isSharesGiven())
                .isFalse();
        assertThat(TosiRequest.TaxationYear.builder()
                        .end(LocalDate.parse("2025-12-31"))
                        .businessIncome(null)
                        .fromServices(Money.of(100))
                        .build()
                        .isFromServicesWithinBusinessIncome())
                .isTrue();
        assertThat(TosiRequest.TaxationYear.builder()
                        .end(LocalDate.parse("2025-12-31"))
                        .businessIncome(Money.of(100))
                        .fromServices(null)
                        .build()
                        .isFromServicesWithinBusinessIncome())
                .isTrue();
        assertThat(TosiRequest.TaxationYear.builder()
                        .end(LocalDate.parse("2025-12-31"))
                        .businessIncome(Money.of(50))
                        .fromServices(Money.of(100))
                        .build()
                        .isFromServicesWithinBusinessIncome())
                .isFalse();
        assertThat(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(100))
                        .derivedFrom(Arrays.asList(
                                null,
                                TosiRequest.DerivedFrom.builder()
                                        .corporationId(OPCO)
                                        .part(null)
                                        .build()))
                        .build()
                        .isDerivedFromWithinTheWhole())
                .isTrue();
        assertThat(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(100))
                        .derivedFrom(List.of(
                                TosiRequest.DerivedFrom.builder()
                                        .corporationId(OPCO)
                                        .part(Rate.of("0.6"))
                                        .build(),
                                TosiRequest.DerivedFrom.builder()
                                        .corporationId(SUBCO)
                                        .part(Rate.of("0.5"))
                                        .build()))
                        .build()
                        .isDerivedFromWithinTheWhole())
                .isFalse();
    }

    @Test
    void pitAndRemainingBranchCoverage() {
        // 1) tablesUsed
        assertThat(TosiTestUtils.CALCULATOR.tablesUsed(YEAR)).isNotNull();

        // 2) Same spouse in both spouse and otherSpouses (exercises earlier() at L362 and spouses() merging)
        var reconciledSpouse = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1990-01-01"))
                        .sourceIndividuals(List.of(ALEX))
                        .build())
                .spouse(TosiRequest.Individual.builder()
                        .id(ALEX)
                        .birthDate(LocalDate.parse("1960-01-01"))
                        .unionStartDate(LocalDate.parse("2026-09-01"))
                        .holdings(List.of(TosiRequest.Holding.builder()
                                .corporationId(OPCO)
                                .averageWeeklyHours(BigDecimal.valueOf(25))
                                .votes(Rate.ONE)
                                .value(Rate.ONE)
                                .build()))
                        .build())
                .otherSpouses(List.of(TosiRequest.Individual.builder()
                        .id(ALEX)
                        .birthDate(LocalDate.parse("1960-01-01"))
                        .unionStartDate(LocalDate.parse("2026-01-01"))
                        .unionEndDate(LocalDate.parse("2026-03-31"))
                        .holdings(List.of(TosiRequest.Holding.builder()
                                .corporationId(OPCO)
                                .averageWeeklyHours(BigDecimal.valueOf(25))
                                .votes(Rate.ONE)
                                .value(Rate.ONE)
                                .build()))
                        .build()))
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(OPCO)
                        .carriesOnBusiness(true)
                        .activelyEngaged(List.of(ALEX))
                        .build()))
                .dividends(List.of(
                        TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(1_000))
                                .receivedOn(LocalDate.parse("2026-02-01"))
                                .build(),
                        TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(1_000))
                                .receivedOn(LocalDate.parse("2026-06-01"))
                                .build(),
                        TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(1_000))
                                .receivedOn(LocalDate.parse("2026-10-01"))
                                .build()))
                .build();
        var recResp = calculate(reconciledSpouse);
        assertThat(recResp.dividends().get(0).excluded()).isTrue();
        assertThat(recResp.dividends().get(1).excluded()).isFalse();
        assertThat(recResp.dividends().get(2).excluded()).isTrue();

        // 3) Cyclic corporate shareholdings + dated fromDate/toDate (exercises valueOwned cycle guard + changes())
        var cyclic = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1990-01-01"))
                        .sourceIndividuals(List.of(ALEX))
                        .build())
                .corporations(List.of(
                        TosiRequest.Corporation.builder()
                                .id(OPCO)
                                .carriesOnBusiness(true)
                                .shareholders(List.of(TosiRequest.Shareholder.builder()
                                        .corporationId(SUBCO)
                                        .value(Rate.ONE)
                                        .fromDate(LocalDate.parse("2026-03-01"))
                                        .toDate(LocalDate.parse("2026-09-30"))
                                        .build()))
                                .build(),
                        TosiRequest.Corporation.builder()
                                .id(SUBCO)
                                .carriesOnBusiness(false)
                                .shareholders(List.of(
                                        TosiRequest.Shareholder.builder()
                                                .corporationId(OPCO)
                                                .value(Rate.of("0.5"))
                                                .build(),
                                        TosiRequest.Shareholder.builder()
                                                .personId(ALEX)
                                                .value(Rate.of("0.5"))
                                                .build()))
                                .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(1_000))
                        .build()))
                .build();
        assertThat(calculate(cyclic).splitIncome()).isEqualTo(Money.of(1_000));

        // 4) engagedFiveYears exact boundary: 4 prior years + 20h in prior death year (excluded) vs 19h (not excluded)
        var deceased4Prior20h = TosiRequest.Individual.builder()
                .id(PAT)
                .birthDate(LocalDate.parse("1970-01-01"))
                .deathDate(LocalDate.parse("2025-06-01"))
                .holdings(List.of(TosiRequest.Holding.builder()
                        .corporationId(OPCO)
                        .priorYearsActivelyEngaged(4)
                        .averageWeeklyHours(BigDecimal.valueOf(20))
                        .votes(Rate.ZERO)
                        .value(Rate.ZERO)
                        .build()))
                .build();
        var inheritedReq = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1995-01-01"))
                        .sourceIndividuals(List.of(ALEX))
                        .build())
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(OPCO)
                        .carriesOnBusiness(true)
                        .professionalCorporation(true)
                        .activelyEngaged(List.of(ALEX))
                        .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(1_000))
                        .inheritedFrom(deceased4Prior20h)
                        .build()))
                .build();
        assertThat(calculate(inheritedReq).dividends().getFirst().exclusion()).isEqualTo(EXCLUDED_BUSINESS);

        var deceased4Prior19h = deceased4Prior20h.withHoldings(List.of(TosiRequest.Holding.builder()
                .corporationId(OPCO)
                .priorYearsActivelyEngaged(4)
                .averageWeeklyHours(BigDecimal.valueOf(19))
                .votes(Rate.ZERO)
                .value(Rate.ZERO)
                .build()));
        assertThat(calculate(inheritedReq.withDividends(List.of(TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(1_000))
                                .inheritedFrom(deceased4Prior19h)
                                .build())))
                        .splitIncome())
                .isEqualTo(Money.of(1_000));

        // 5) tenPercentOrMore exact 10% boundary on votes and value via shareholdings
        var tenPctHolding = Shareholdings.builder()
                .corporationId(OPCO)
                .shareClasses(List.of(ShareClass.builder()
                        .id(ShareClassId.of("common"))
                        .issuedShares(BigDecimal.valueOf(100))
                        .voting(true)
                        .fairMarketValuePerShare(UnitPrice.of(10))
                        .build()))
                .shareholders(List.of(
                        Shareholding.builder()
                                .holderId(SAM)
                                .shareClassId(ShareClassId.of("common"))
                                .shares(BigDecimal.valueOf(10))
                                .build(),
                        Shareholding.builder()
                                .holderId(ALEX)
                                .shareClassId(ShareClassId.of("common"))
                                .shares(BigDecimal.valueOf(90))
                                .build()))
                .build();
        var tenPctReq = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1995-01-01"))
                        .sourceIndividuals(List.of(ALEX))
                        .holdings(List.of(TosiRequest.Holding.builder()
                                .corporationId(OPCO)
                                .averageWeeklyHours(BigDecimal.ZERO)
                                .shareholdings(tenPctHolding)
                                .build()))
                        .build())
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(OPCO)
                        .carriesOnBusiness(true)
                        .ownBusinessIncome(true)
                        .activelyEngaged(List.of(ALEX))
                        .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(1_000))
                        .build()))
                .build();
        assertThat(calculate(tenPctReq).dividends().getFirst().exclusion()).isEqualTo(EXCLUDED_SHARES);

        // 6) ReturnsAllocation augmenting path + cycle + spare return (spouse return + own reasonable return)
        var augmentReq = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1995-01-01"))
                        .sourceIndividuals(List.of(ALEX))
                        .holdings(List.of(
                                TosiRequest.Holding.builder()
                                        .corporationId(OPCO)
                                        .averageWeeklyHours(BigDecimal.ZERO)
                                        .votes(Rate.ZERO)
                                        .value(Rate.ZERO)
                                        .reasonableReturn(Money.of(1_000))
                                        .build(),
                                TosiRequest.Holding.builder()
                                        .corporationId(SUBCO)
                                        .averageWeeklyHours(BigDecimal.ZERO)
                                        .votes(Rate.ZERO)
                                        .value(Rate.ZERO)
                                        .reasonableReturn(Money.of(500))
                                        .build()))
                        .build())
                .spouse(TosiRequest.Individual.builder()
                        .id(ALEX)
                        .birthDate(LocalDate.parse("1960-01-01"))
                        .unionEndDate(LocalDate.parse("2026-06-30"))
                        .holdings(List.of(TosiRequest.Holding.builder()
                                .corporationId(OPCO)
                                .averageWeeklyHours(BigDecimal.ZERO)
                                .votes(Rate.ZERO)
                                .value(Rate.ZERO)
                                .reasonableReturn(Money.of(1_000))
                                .build()))
                        .build())
                .corporations(List.of(
                        TosiRequest.Corporation.builder()
                                .id(OPCO)
                                .carriesOnBusiness(true)
                                .professionalCorporation(true)
                                .activelyEngaged(List.of(ALEX))
                                .build(),
                        TosiRequest.Corporation.builder()
                                .id(SUBCO)
                                .carriesOnBusiness(true)
                                .professionalCorporation(true)
                                .activelyEngaged(List.of(ALEX))
                                .build()))
                .dividends(List.of(
                        TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(1_000))
                                .receivedOn(LocalDate.parse("2026-03-01"))
                                .build(),
                        TosiRequest.Dividend.builder()
                                .corporationId(OPCO)
                                .taxableAmount(Money.of(1_000))
                                .receivedOn(LocalDate.parse("2026-09-01"))
                                .build()))
                .build();
        var augResp = calculate(augmentReq);
        assertThat(augResp.splitIncome()).isEqualTo(Money.ZERO);

        // 7) Normalizer null-list guards (holdings == null, shareholders == null, already-resolved PartyId)
        var normalizer = (DefaultTosiNormalizer) TosiTestUtils.NORMALIZER;
        var jsonNullHoldings = Json.mapper().readValue("""
                        {
                          "year": 2026,
                          "individual": { "id": "sam", "birthDate": "1990-01-01", "holdings": null }
                        }
                        """, TosiRequest.class);
        assertThat(normalizer.complete(jsonNullHoldings)).isNotNull();
        var jsonNullShareholders = Json.mapper().readValue("""
                        {
                          "year": 2026,
                          "individual": {
                            "id": "sam",
                            "birthDate": "1990-01-01",
                            "holdings": [{ "corporationId": "opco", "shareholdings": { "shareholders": null } }]
                          }
                        }
                        """, TosiRequest.class);
        assertThat(normalizer.complete(jsonNullShareholders)).isNotNull();

        // 8) Direct null-list constructors hit every null-list guard on normalizer, validators, and TosiRequest
        var nullListsReq = new TosiRequest(YEAR, null, null, null, null, null, null, null);
        var ctx = Mockito.mock(ConstraintValidatorContext.class, Mockito.RETURNS_DEEP_STUBS);
        assertThat(normalizer.complete(nullListsReq)).isNotNull();
        assertThat(new DeathDates.Validator().isValid(nullListsReq, ctx)).isTrue();
        assertThat(new DividendDays.Validator().isValid(nullListsReq, ctx)).isTrue();
        assertThat(new KnownCorporations.Validator().isValid(nullListsReq, ctx)).isTrue();
        assertThat(new SpouseUnions.Validator().isValid(nullListsReq, ctx)).isTrue();
        var nullHoldingsInd = TosiRequest.Individual.builder()
                .id(SAM)
                .birthDate(LocalDate.parse("1990-01-01"))
                .build()
                .withHoldings(null);
        assertThat(normalizer.complete(new TosiRequest(YEAR, nullHoldingsInd, null, null, null, null, null, null)))
                .isNotNull();
        var nullShareholdersHeld =
                Shareholdings.builder().corporationId(OPCO).build().withShareholders(null);
        var holdingWithNullSh = TosiRequest.Holding.builder()
                .corporationId(OPCO)
                .averageWeeklyHours(BigDecimal.ZERO)
                .shareholdings(nullShareholdersHeld)
                .build();
        var indWithNullSh = TosiRequest.Individual.builder()
                .id(SAM)
                .birthDate(LocalDate.parse("1990-01-01"))
                .holdings(List.of(holdingWithNullSh))
                .build();
        assertThat(normalizer.complete(TosiRequest.builder()
                        .year(YEAR)
                        .individual(indWithNullSh)
                        .build()))
                .isNotNull();
        assertThat(new TosiRequest.Dividend(OPCO, Money.of(100), null, false, null, null).isDerivedFromWithinTheWhole())
                .isTrue();

        // 9) unionHeldAtDeath (divorced before death vs union started after death) + earlier() with 2 derivedFrom parts
        var divorcedBeforeDeath = TosiRequest.Individual.builder()
                .id(ALEX)
                .birthDate(LocalDate.parse("1980-01-01"))
                .deathDate(LocalDate.parse("2026-08-01"))
                .unionEndDate(LocalDate.parse("2026-06-01"))
                .build();
        assertThat(divorcedBeforeDeath.unionHeldAtDeath(LocalDate.parse("2026-08-01")))
                .isFalse();
        assertThat(divorcedBeforeDeath
                        .withUnionStartDate(LocalDate.parse("2026-09-01"))
                        .withUnionEndDate(null)
                        .unionHeldAtDeath(LocalDate.parse("2026-08-01")))
                .isFalse();
        var twoPartExcluded = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1995-01-01"))
                        .sourceIndividuals(List.of(ALEX))
                        .holdings(List.of(TosiRequest.Holding.builder()
                                .corporationId(OPCO)
                                .averageWeeklyHours(BigDecimal.valueOf(25))
                                .votes(Rate.ZERO)
                                .value(Rate.ZERO)
                                .build()))
                        .build())
                .corporations(List.of(
                        TosiRequest.Corporation.builder()
                                .id(OPCO)
                                .carriesOnBusiness(true)
                                .activelyEngaged(List.of(ALEX))
                                .build(),
                        TosiRequest.Corporation.builder()
                                .id(SUBCO)
                                .carriesOnBusiness(false)
                                .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(1_000))
                        .derivedFrom(List.of(
                                TosiRequest.DerivedFrom.builder()
                                        .corporationId(OPCO)
                                        .part(Rate.of("0.5"))
                                        .build(),
                                TosiRequest.DerivedFrom.builder()
                                        .corporationId(SUBCO)
                                        .part(Rate.of("0.5"))
                                        .build()))
                        .build()))
                .build();
        var twoPartResp = calculate(twoPartExcluded);
        assertThat(twoPartResp.dividends().getFirst().exclusion()).isEqualTo(NOT_FROM_RELATED_BUSINESS);
        assertThat(twoPartResp.splitIncome()).isEqualTo(Money.ZERO);
    }

    @Test
    void contributionDaysValidatorCoversSpousesDeceasedAndNulls() {
        var validator = new ContributionDays.Validator();
        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid(TosiRequest.builder().year(null).build(), null))
                .isTrue();
        var nullHoldingsInd = TosiRequest.Individual.builder()
                .id(ALEX)
                .birthDate(LocalDate.parse("1980-01-01"))
                .holdings(null)
                .build();
        assertThat(errors(TosiRequest.builder()
                        .year(YEAR)
                        .individual(nullHoldingsInd)
                        .otherSpouses(null)
                        .build()))
                .noneMatch(v -> v.field().contains("daysUsed"));
        var nullContribHolding = TosiRequest.Holding.builder()
                .corporationId(OPCO)
                .votes(Rate.ZERO)
                .value(Rate.ZERO)
                .contributions(null)
                .build();
        var holdingsWithNull = new java.util.ArrayList<TosiRequest.Holding>();
        holdingsWithNull.add(null);
        holdingsWithNull.add(nullContribHolding);
        var indWithNullContrib = TosiRequest.Individual.builder()
                .id(ALEX)
                .birthDate(LocalDate.parse("1980-01-01"))
                .holdings(holdingsWithNull)
                .build();
        assertThat(errors(TosiRequest.builder()
                        .year(YEAR)
                        .individual(indWithNullContrib)
                        .otherSpouses(null)
                        .build()))
                .noneMatch(v -> v.field().contains("daysUsed"));

        var overDays = TosiRequest.Contribution.builder()
                .value(Money.of(10_000))
                .daysUsed(366)
                .build();
        var otherSpouseBad = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(ALEX)
                        .birthDate(LocalDate.parse("1980-01-01"))
                        .build())
                .otherSpouses(List.of(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1982-01-01"))
                        .holdings(List.of(TosiRequest.Holding.builder()
                                .corporationId(OPCO)
                                .votes(Rate.ZERO)
                                .value(Rate.ZERO)
                                .contributions(List.of(overDays))
                                .build()))
                        .build()))
                .corporations(List.of(TosiRequest.Corporation.builder().id(OPCO).build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(1_000))
                        .build()))
                .build();
        assertThat(errors(otherSpouseBad))
                .anyMatch(v -> v.field().equals("otherSpouses[0].holdings[0].contributions[0].daysUsed"));

        var deceasedLeapOk = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(ALEX)
                        .birthDate(LocalDate.parse("1980-01-01"))
                        .build())
                .deceasedSpouse(TosiRequest.Individual.builder()
                        .id(SAM)
                        .birthDate(LocalDate.parse("1982-01-01"))
                        .deathDate(LocalDate.parse("2024-06-01"))
                        .holdings(List.of(TosiRequest.Holding.builder()
                                .corporationId(OPCO)
                                .votes(Rate.ZERO)
                                .value(Rate.ZERO)
                                .contributions(List.of(overDays))
                                .build()))
                        .build())
                .corporations(List.of(TosiRequest.Corporation.builder().id(OPCO).build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(1_000))
                        .build()))
                .build();
        assertThat(errors(deceasedLeapOk)).noneMatch(v -> v.field().contains("daysUsed"));

        var deceasedNonLeapBad = deceasedLeapOk.withDeceasedSpouse(
                deceasedLeapOk.findDeceasedSpouse().orElseThrow().withDeathDate(LocalDate.parse("2025-06-01")));
        assertThat(errors(deceasedNonLeapBad))
                .anyMatch(v -> v.field().equals("deceasedSpouse.holdings[0].contributions[0].daysUsed"));
    }

    @Test
    void fromFirstPrescribedRateYearRefusesPre2006AndCoversNullGuards() {
        var base = TosiRequest.builder()
                .year(YEAR)
                .individual(TosiRequest.Individual.builder()
                        .id(ALEX)
                        .birthDate(LocalDate.parse("1980-01-01"))
                        .build())
                .corporations(List.of(TosiRequest.Corporation.builder().id(OPCO).build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(1_000))
                        .build()))
                .build();

        // year before 2006 refused; 2006 accepted
        assertThat(errors(base.withYear(Year.of(2005))))
                .containsExactly(error(
                        "year", "must be 2006 or later: the prescribed rates CRA publishes start then (s. 120.4(1))"));
        assertThat(errors(base.withYear(Year.of(2006)))).isEmpty();

        // deceasedSpouse died before 2006-01-01 WITH contributions -> refused; WITHOUT contributions -> accepted
        var contribution = TosiRequest.Contribution.builder()
                .value(Money.of(10_000))
                .daysUsed(100)
                .build();
        var holdingWithContribution = TosiRequest.Holding.builder()
                .corporationId(OPCO)
                .averageWeeklyHours(BigDecimal.ZERO)
                .votes(Rate.ZERO)
                .value(Rate.ZERO)
                .contributions(List.of(contribution))
                .build();
        var holdingWithoutContribution = holdingWithContribution.withContributions(List.of());
        var deceasedBase = TosiRequest.Individual.builder()
                .id(SAM)
                .birthDate(LocalDate.parse("1985-01-01"))
                .deathDate(LocalDate.parse("2005-12-31"))
                .build();

        assertThat(errors(base.withDeceasedSpouse(deceasedBase.withHoldings(List.of(holdingWithContribution)))))
                .containsExactly(error(
                        "deceasedSpouse.deathDate",
                        "must be on or after 2006-01-01: the prescribed rates CRA publishes start then (s. 120.4(1))"));
        assertThat(errors(base.withDeceasedSpouse(deceasedBase.withHoldings(List.of(holdingWithoutContribution)))))
                .isEmpty();
        assertThat(errors(base.withDeceasedSpouse(deceasedBase
                        .withDeathDate(LocalDate.parse("2006-01-01"))
                        .withHoldings(List.of(holdingWithContribution)))))
                .isEmpty();

        // Direct validator null guards for incomplete requests (100% branch coverage)
        var validator = new FromFirstPrescribedRateYear.Validator(TosiTestUtils.RATES);
        var ctx = Mockito.mock(ConstraintValidatorContext.class, Mockito.RETURNS_DEEP_STUBS);
        assertThat(validator.isValid(null, ctx)).isTrue();
        assertThat(validator.isValid(TosiRequest.builder().year(null).build(), ctx))
                .isTrue();
        assertThat(validator.isValid(base.withDeceasedSpouse(deceasedBase.withHoldings(null)), ctx))
                .isTrue();
        var nullElements = new java.util.ArrayList<TosiRequest.Holding>();
        nullElements.add(null);
        nullElements.add(holdingWithoutContribution.withContributions(null));
        nullElements.add(holdingWithoutContribution);
        assertThat(validator.isValid(base.withDeceasedSpouse(deceasedBase.withHoldings(nullElements)), ctx))
                .isTrue();
        assertThat(validator.isValid(
                        base.withDeceasedSpouse(
                                deceasedBase.withDeathDate(null).withHoldings(List.of(holdingWithContribution))),
                        ctx))
                .isTrue();
    }
}
