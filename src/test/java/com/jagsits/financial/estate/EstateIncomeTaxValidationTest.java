package com.jagsits.financial.estate;

import static com.jagsits.financial.common.testing.TestUtils.day;
import static com.jagsits.financial.common.testing.TestUtils.money;
import static com.jagsits.financial.estate.EstateIncomeTaxTestUtils.trust;

import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Allocation;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.AmountsDesignated;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Contribution;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.DistributedProperty;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Distribution;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.DividendsOnTheShares;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Holding;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Received;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.ReceivedFrom;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.Slip;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.TrustType;
import com.jagsits.financial.estate.EstateIncomeTaxRequest.WindingUp;
import com.jagsits.financial.personal.tax.PersonalTaxEngineTestUtils;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * What the T3 request's constraints refuse, each on its field with its message, and what they let through: the year
 * and its end by the type of trust, an alter ego or joint trust's facts, the holdings and what is distributed of them,
 * the allocations within the income, the slips within the payouts, and each claim within what is there to claim. A
 * request with a fact missing is refused for the fact alone.
 */
class EstateIncomeTaxValidationTest implements WithAssertions {

    private static final String DECEMBER_31 =
            "must be December 31 but for a graduated rate estate's within its 36 months or the year of an alter ego or"
                    + " joint trust's lifetime beneficiary's death";
    private static final String NO_LIFETIME_FACT =
            "must not be null for an alter ego or joint spousal or common-law partner trust";

    /** A graduated rate estate's 2026 return, the death on June 30, 2025. */
    private static EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder estate() {
        return EstateIncomeTaxRequest.builder().year(Year.of(2026)).dateOfDeath(day("2025-06-30"));
    }

    /** An alter ego trust's 2026 return: created in 2010 by a settlor born in 1940. */
    private static EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder alterEgo() {
        return EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(TrustType.ALTER_EGO_TRUST)
                .trustCreated(day("2010-01-01"))
                .settlorDateOfBirth(day("1940-01-01"));
    }

    private static Set<ValidationError> errors(EstateIncomeTaxRequest request) {
        try {
            EstateIncomeTaxTestUtils.NORMALIZER.normalize(request);
            return Set.of();
        } catch (InvalidRequestException e) {
            return e.getErrors();
        }
    }

    private static Set<ValidationError> calculationErrors(EstateIncomeTaxRequest request) {
        try {
            EstateIncomeTaxTestUtils.calculate(request);
            return Set.of();
        } catch (InvalidRequestException e) {
            return e.getErrors();
        }
    }

    /** The constraints on the request as given, its year not filled in. */
    private static Set<ValidationError> errorsAsGiven(EstateIncomeTaxRequest request) {
        return EstateIncomeTaxTestUtils.VALIDATOR.validate(request).stream()
                .map(ValidationError::of)
                .collect(Collectors.toSet());
    }

    private static ValidationError error(String field, String message) {
        return ValidationError.of(field, message);
    }

    @Test
    void aRequestWithNothingButItsTrustIsValid() {
        assertThat(errors(estate().build())).isEmpty();
        assertThat(errors(trust().build())).isEmpty();
        assertThat(errors(alterEgo().build())).isEmpty();
        // The year left out is the clock's.
        assertThat(EstateIncomeTaxTestUtils.NORMALIZER
                        .normalize(EstateIncomeTaxRequest.builder()
                                .dateOfDeath(day("2025-06-30"))
                                .build())
                        .getYear())
                .isEqualTo(Year.of(2026));
    }

    // The year and its end (s. 249(1), (4.1), 104(13.4)(a))

    @Test
    void theTaxYearEndsInItsYear() {
        assertThat(errors(estate().taxYearEnd(day("2027-06-30")).build()))
                .containsExactly(error("taxYearEnd", "must be in the year"));
    }

    /**
     * A graduated rate estate's year ends where its accounts are made up to, within its 36 months; else December 31.
     */
    @Test
    void onlyAGraduatedRateEstatesYearEndsBeforeDecember31() {
        assertThat(errors(estate().taxYearEnd(day("2026-06-30")).build())).isEmpty();
        // The 36 months end June 30, 2028: a year ending that day is within them, one a day later is past them.
        assertThat(errors(estate().year(Year.of(2028))
                        .taxYearEnd(day("2028-06-30"))
                        .build()))
                .isEmpty();
        assertThat(errors(estate().year(Year.of(2028))
                        .taxYearEnd(day("2028-07-01"))
                        .build()))
                .containsExactly(error("taxYearEnd", DECEMBER_31));
        assertThat(errors(estate().year(Year.of(2028)).build())).isEmpty();
        assertThat(errors(trust().taxYearEnd(day("2026-06-30")).build()))
                .containsExactly(error("taxYearEnd", DECEMBER_31));
        assertThat(errors(trust().taxYearEnd(day("2026-12-31")).build())).isEmpty();
        assertThat(errors(estate().trustType(TrustType.TESTAMENTARY_TRUST)
                        .taxYearEnd(day("2026-06-30"))
                        .build()))
                .containsExactly(error("taxYearEnd", DECEMBER_31));
    }

    @Test
    void aGraduatedRateEstateHasADateOfDeathOnOrBeforeTheYearsEnd() {
        assertThat(errors(EstateIncomeTaxRequest.builder().year(Year.of(2026)).build()))
                .containsExactly(error("dateOfDeath", "must not be null for a graduated rate estate"));
        assertThat(errors(EstateIncomeTaxRequest.builder()
                        .year(Year.of(2026))
                        .taxYearEnd(day("2026-06-30"))
                        .build()))
                .containsExactly(error("dateOfDeath", "must not be null for a graduated rate estate"));
        assertThat(errors(estate().dateOfDeath(day("2027-01-01")).build()))
                .containsExactly(error("dateOfDeath", "must be on or before the tax year's end"));
        assertThat(errors(estate().dateOfDeath(day("2026-12-31")).build())).isEmpty();
        assertThat(errors(estate().dateOfDeath(day("2026-07-01"))
                        .taxYearEnd(day("2026-06-30"))
                        .build()))
                .containsExactly(error("dateOfDeath", "must be on or before the tax year's end"));
        // With no year given, only what needs none is asked.
        assertThat(errorsAsGiven(EstateIncomeTaxRequest.builder()
                        .dateOfDeath(day("2025-06-30"))
                        .build()))
                .isEmpty();
        assertThat(errorsAsGiven(EstateIncomeTaxRequest.builder().build()))
                .containsExactly(error("dateOfDeath", "must not be null for a graduated rate estate"));
    }

    /** s. 104(13.4)(a): the year of an alter ego trust's lifetime beneficiary's death ends on it. */
    @Test
    void theYearOfALifetimeBeneficiarysDeathEndsOnIt() {
        var died = alterEgo().lifetimeBeneficiaryDateOfDeath(day("2026-06-15"));
        assertThat(errors(died.taxYearEnd(day("2026-06-15")).build())).isEmpty();
        assertThat(errors(died.taxYearEnd(day("2026-12-31")).build())).isEmpty();
        assertThat(errors(died.taxYearEnd(day("2026-06-16")).build()))
                .containsExactly(error("taxYearEnd", DECEMBER_31));
        assertThat(errors(died.taxYearEnd(day("2026-06-14")).build()))
                .containsExactly(error("taxYearEnd", DECEMBER_31));
    }

    // An alter ego or joint trust (s. 104(4)(a)(ii.1), (iv))

    @Test
    void onlyAnAlterEgoOrJointTrustHasALifetimeBeneficiary() {
        assertThat(errors(trust().lifetimeBeneficiaryDateOfDeath(day("2026-06-15"))
                        .build()))
                .containsExactly(error(
                        "lifetimeBeneficiaryDateOfDeath",
                        "must be null but for an alter ego or joint spousal or common-law partner trust"));
        assertThat(errors(EstateIncomeTaxRequest.builder()
                        .year(Year.of(2026))
                        .trustType(TrustType.JOINT_SPOUSAL_OR_COMMON_LAW_PARTNER_TRUST)
                        .build()))
                .containsExactlyInAnyOrder(
                        error("trustCreated", NO_LIFETIME_FACT), error("settlorDateOfBirth", NO_LIFETIME_FACT));
        assertThat(errors(alterEgo().settlorDateOfBirth(null).build()))
                .containsExactly(error("settlorDateOfBirth", NO_LIFETIME_FACT));
    }

    @Test
    void anAlterEgoTrustIsCreatedAfter1999ByASettlorOf65() {
        assertThat(errors(alterEgo()
                        .trustCreated(day("2000-01-01"))
                        .settlorDateOfBirth(day("1930-01-01"))
                        .build()))
                .isEmpty();
        assertThat(errors(alterEgo()
                        .trustCreated(day("1999-12-31"))
                        .settlorDateOfBirth(day("1930-01-01"))
                        .build()))
                .containsExactly(error("trustCreated", "must be after 1999"));
        assertThat(errors(alterEgo().settlorDateOfBirth(day("1945-01-01")).build()))
                .isEmpty();
        assertThat(errors(alterEgo().settlorDateOfBirth(day("1945-01-02")).build()))
                .containsExactly(error("settlorDateOfBirth", "must be at least 65 years before trustCreated"));
    }

    @Test
    void aLifetimeBeneficiaryDiesAfterTheTrustIsCreatedAndCountsAcrossLaterDeath() {
        assertThat(errors(alterEgo()
                        .year(Year.of(2027))
                        .lifetimeBeneficiaryDateOfDeath(day("2009-12-31"))
                        .build()))
                .containsExactly(error("lifetimeBeneficiaryDateOfDeath", "must not be before trustCreated"));
        // Post-year-end death (June 30, 2027) on a refiled 2026 return counts the short year ending June 30, 2027
        // under s. 104(13.4)(a): 2027-06-30 (1st), 2027-12-31 (2nd), 2028-12-31 (3rd) are within 3 taxation years;
        // 2029-12-31 is the 4th following year and refused under s. 111(1)(a)/(b).
        var refiled2026 =
                alterEgo().lifetimeBeneficiaryDateOfDeath(day("2027-06-30")).build();
        assertThat(errors(refiled2026.toBuilder()
                        .netCapitalLosses(Map.of(
                                day("2027-06-30"), Money.of(1_000),
                                day("2027-12-31"), Money.of(1_000),
                                day("2028-12-31"), Money.of(1_000)))
                        .nonCapitalLosses(Map.of(day("2027-06-30"), Money.of(500)))
                        .build()))
                .isEmpty();
        assertThat(errors(refiled2026.toBuilder()
                        .netCapitalLosses(Map.of(day("2029-12-31"), Money.of(1_000)))
                        .build()))
                .extracting(ValidationError::field)
                .containsExactly("netCapitalLosses");
        assertThat(errors(refiled2026.toBuilder()
                        .nonCapitalLosses(Map.of(day("2029-12-31"), Money.of(1_000)))
                        .build()))
                .extracting(ValidationError::field)
                .containsExactly("nonCapitalLosses");
        assertThat(errors(alterEgo()
                        .lifetimeBeneficiaryDateOfDeath(day("2026-12-31"))
                        .build()))
                .isEmpty();
        assertThat(errorsAsGiven(alterEgo()
                        .year(null)
                        .lifetimeBeneficiaryDateOfDeath(day("2030-01-01"))
                        .build()))
                .isEmpty();
    }

    /** s. 104(4)(b)(i): the 21 years run from January 1, 1972 at the earliest. */
    @Test
    void aTrustCreatedBefore1972IsNotCovered() {
        assertThat(errors(trust().trustCreated(day("1972-01-01")).build())).isEmpty();
        assertThat(errors(trust().trustCreated(day("1971-12-31")).build()))
                .containsExactly(error("trustCreated", "a trust created before 1972 isn't covered"));
    }

    // Holdings and what is distributed of them (s. 104(4), 107(2))

    private static Holding.HoldingBuilder holding(String name) {
        return Holding.builder().name(name).costAmount(money("1000"));
    }

    private static Distribution.DistributionBuilder distribution() {
        return Distribution.builder().name("Sam");
    }

    private static DistributedProperty share(String holding, String share) {
        return DistributedProperty.builder().name(holding).share(Rate.of(share)).build();
    }

    @Test
    void holdingsHaveTheirOwnNames() {
        assertThat(errors(trust().holdings(List.of(
                                holding("OpCo").build(),
                                holding("HoldCo").build(),
                                holding("OpCo").build()))
                        .build()))
                .containsExactly(error("holdings[2].name", "duplicate name OpCo"));
    }

    /**
     * A s. 104(4) day in the year (the trust's 21st anniversary) takes each holding's value that day: its
     * fairMarketValue, or the convention's (the year end's on December 31, else the year end before's), unless its
     * winding-up cancelled its shares by the day's end.
     */
    @Test
    void aDeemedDispositionDayNeedsEachHoldingsValue() {
        var created = trust().trustCreated(day("2005-03-01"));
        String required = "must not be null: a day of the year's takes it";
        assertThat(errors(created.holdings(List.of(holding("OpCo").build())).build()))
                .containsExactly(error("holdings[0].previousYearEndValue", required));
        assertThat(errors(trust().trustCreated(day("2005-03-01"))
                        .holdings(List.of(
                                holding("OpCo").fairMarketValue(money("1500")).build(),
                                holding("HoldCo")
                                        .previousYearEndValue(money("1500"))
                                        .build(),
                                holding("Gone")
                                        .windingUp(WindingUp.builder()
                                                .date(day("2026-03-01"))
                                                .proceedsOfDisposition(money("900"))
                                                .build())
                                        .build()))
                        .build()))
                .isEmpty();
        assertThat(errors(trust().trustCreated(day("2005-03-01"))
                        .holdings(List.of(holding("Later")
                                .windingUp(WindingUp.builder()
                                        .date(day("2026-03-02"))
                                        .proceedsOfDisposition(money("900"))
                                        .build())
                                .build()))
                        .build()))
                .containsExactly(error("holdings[0].previousYearEndValue", required));
        assertThat(errors(trust().trustCreated(day("2005-12-31"))
                        .holdings(List.of(holding("OpCo")
                                .previousYearEndValue(money("1500"))
                                .build()))
                        .build()))
                .containsExactly(error("holdings[0].yearEndValue", required));
        // No s. 104(4) day in the year: no value is asked.
        assertThat(errors(trust().trustCreated(day("2006-03-01"))
                        .holdings(List.of(holding("OpCo").build()))
                        .build()))
                .isEmpty();
    }

    /** Land of which a quarter is Alex's by s. 75(2), with the parts it was received in. */
    private static Distribution land(boolean subsection75Applied, ReceivedFrom... receivedFrom) {
        return distribution()
                .subsection75Applied(subsection75Applied)
                .properties(List.of(DistributedProperty.builder()
                        .name("Land")
                        .costAmount(money("100"))
                        .fairMarketValue(money("150"))
                        .contributions(List.of(Contribution.builder()
                                .name("Alex")
                                .share(Rate.of("0.25"))
                                .build()))
                        .receivedFrom(List.of(receivedFrom))
                        .build()))
                .build();
    }

    private static ReceivedFrom from(@Nullable String name, String share) {
        return ReceivedFrom.builder().name(name).share(Rate.of(share)).build();
    }

    /**
     * s. 107(4.1)(c)(i)'s parts of a distributed property: asked only where s. 75(2) applied to the trust, a person
     * named once, a named part at least what s. 75(2) reaches of theirs, and the parts with the other contributions
     * no more than the property.
     */
    @Test
    void aDistributedPropertysPartsFitItsContributions() {
        String field = "distributions[0].properties";
        assertThat(errors(trust().distributions(List.of(land(true, from("Alex", "0.25"), from(null, "0.75"))))
                        .build()))
                .isEmpty();
        assertThat(errors(trust().distributions(List.of(land(false, from("Alex", "0.25"))))
                        .build()))
                .containsExactly(error(field, "must have no receivedFrom unless subsection75Applied"));
        assertThat(errors(trust().distributions(List.of(land(true, from("Alex", "0.25"), from("Alex", "0.25"))))
                        .build()))
                .containsExactly(error(field, "must name a person in receivedFrom once"));
        assertThat(errors(trust().distributions(List.of(land(true, from("Alex", "0.2"))))
                        .build()))
                .containsExactly(
                        error(field, "must have each receivedFrom share at least the same person's contribution's"));
        // Sam's 0.8 with the 0.25 Alex contributed is past the whole.
        assertThat(errors(trust().distributions(List.of(land(true, from("Sam", "0.8"))))
                        .build()))
                .containsExactly(error(
                        field,
                        "must have receivedFrom shares, with the other contributions', that add up to no more than 1"));
    }

    /**
     * The parts' check leaves what is missing to its own constraint: no list, a null part, a part or a contribution
     * with no share or name report on their own fields, not as parts past the property.
     */
    @Test
    void aDistributedPropertysPartsCheckPassesOverWhatIsMissing() {
        var land = DistributedProperty.builder()
                .name("Land")
                .costAmount(money("100"))
                .fairMarketValue(money("150"))
                .contributions(Arrays.asList(
                        null,
                        Contribution.builder().name(null).share(Rate.of("0.9")).build(),
                        Contribution.builder().name("Alex").share(null).build()))
                .receivedFrom(
                        Arrays.asList(null, ReceivedFrom.builder().share(null).build(), from("Sam", "0.5")))
                .build();
        for (var property : List.of(land, land.withReceivedFrom(null))) {
            assertThat(errorsAsGiven(trust().distributions(List.of(distribution()
                                    .subsection75Applied(true)
                                    .properties(List.of(property))
                                    .build()))
                            .build()))
                    .extracting(ValidationError::field)
                    .doesNotContain("distributions[0].properties");
        }
    }

    @Test
    void aDistributedPropertyIsGivenWholeOrAsAShareOfAHolding() {
        String whole = "must each have a costAmount and fairMarketValue, or a share of a holding";
        String ofAHolding = "must name a holding where a share is given, with no costAmount or fairMarketValue";
        assertThat(errors(trust().distributions(List.of(distribution()
                                .properties(List.of(DistributedProperty.builder()
                                        .name("Land")
                                        .costAmount(money("100"))
                                        .fairMarketValue(money("150"))
                                        .build()))
                                .build()))
                        .build()))
                .isEmpty();
        assertThat(errors(trust().distributions(List.of(
                                distribution()
                                        .properties(List.of(DistributedProperty.builder()
                                                .name("Land")
                                                .costAmount(money("100"))
                                                .build()))
                                        .build(),
                                distribution()
                                        .properties(List.of(DistributedProperty.builder()
                                                .name("Land")
                                                .fairMarketValue(money("150"))
                                                .build()))
                                        .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("distributions[0].properties", whole), error("distributions[1].properties", whole));
        var held = trust().holdings(List.of(
                holding("OpCo").previousYearEndValue(money("1500")).build()));
        assertThat(errors(held.distributions(List.of(
                                distribution()
                                        .date(day("2026-06-01"))
                                        .properties(List.of(share("Nothing", "0.5")))
                                        .build(),
                                distribution()
                                        .date(day("2026-06-01"))
                                        .properties(List.of(DistributedProperty.builder()
                                                .name("OpCo")
                                                .share(Rate.of("0.5"))
                                                .costAmount(money("1"))
                                                .build()))
                                        .build(),
                                distribution()
                                        .date(day("2026-06-01"))
                                        .properties(List.of(DistributedProperty.builder()
                                                .name("OpCo")
                                                .share(Rate.of("0.5"))
                                                .fairMarketValue(money("1"))
                                                .build()))
                                        .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("distributions[0].properties", ofAHolding),
                        error("distributions[1].properties", ofAHolding),
                        error("distributions[2].properties", ofAHolding));
    }

    @Test
    void aShareOfAHoldingIsDistributedOnADayOfTheYearItsValueIsKnownFor() {
        String required = "must not be null: a day of the year's takes it";
        assertThat(errors(trust().holdings(List.of(holding("OpCo").build()))
                        .distributions(List.of(distribution()
                                .properties(List.of(share("OpCo", "0.5")))
                                .build()))
                        .build()))
                .containsExactly(
                        error("distributions[0].date", "must not be null where a property is a holding's share"));
        assertThat(errors(trust().holdings(List.of(holding("OpCo").build()))
                        .distributions(List.of(
                                distribution()
                                        .date(day("2026-06-01"))
                                        .properties(List.of(share("OpCo", "0.5")))
                                        .build(),
                                distribution()
                                        .date(day("2026-12-31"))
                                        .properties(List.of(share("OpCo", "0.5")))
                                        .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("holdings[0].previousYearEndValue", required),
                        error("holdings[0].yearEndValue", required));
        var valued = trust().holdings(List.of(holding("OpCo")
                .previousYearEndValue(money("1500"))
                .yearEndValue(money("1600"))
                .build()));
        var fullShare = List.of(
                distribution()
                        .date(day("2026-06-01"))
                        .properties(List.of(share("OpCo", "0.5")))
                        .build(),
                distribution()
                        .date(day("2026-12-31"))
                        .properties(List.of(share("OpCo", "0.5")))
                        .build());
        assertThat(errors(valued.distributions(fullShare).build())).isEmpty();
        var overShare = new ArrayList<>(fullShare);
        overShare.add(distribution()
                .date(day("2026-12-31"))
                .properties(List.of(share("OpCo", "0.01")))
                .build());
        assertThat(errors(valued.distributions(overShare).build()))
                .containsExactly(
                        error("distributions[2].properties", "must add up to no more than all of holding OpCo"));
        assertThat(errors(trust().distributions(List.of(distribution()
                                .date(day("2027-01-01"))
                                .properties(List.of(DistributedProperty.builder()
                                        .name("Land")
                                        .costAmount(money("100"))
                                        .fairMarketValue(money("150"))
                                        .build()))
                                .build()))
                        .build()))
                .containsExactly(error("distributions[0].date", "must be in the tax year"));
    }

    /** A holding's winding-up is in the taxation year, and nothing of it is distributed after. */
    @Test
    void aHoldingIsWoundUpInTheYearAndNotDistributedAfter() {
        assertThat(errors(trust().holdings(List.of(holding("OpCo")
                                .previousYearEndValue(money("1500"))
                                .windingUp(WindingUp.builder()
                                        .date(day("2026-06-30"))
                                        .proceedsOfDisposition(money("900"))
                                        .build())
                                .build()))
                        .distributions(List.of(
                                distribution()
                                        .date(day("2026-06-30"))
                                        .properties(List.of(share("OpCo", "0.5")))
                                        .build(),
                                distribution()
                                        .date(day("2026-07-01"))
                                        .properties(List.of(share("OpCo", "0.25")))
                                        .build()))
                        .build()))
                .containsExactly(error("distributions[1].date", "is after the holding's winding-up"));
        assertThat(errors(trust().holdings(List.of(holding("OpCo")
                                .windingUp(WindingUp.builder()
                                        .date(day("2027-01-01"))
                                        .proceedsOfDisposition(money("900"))
                                        .build())
                                .build()))
                        .build()))
                .containsExactly(error("holdings[0].windingUp.date", "must be in the taxation year"));
        // An estate's short year after its 36 months begins the day after them: a winding-up on their last day isn't
        // in it.
        var afterTheMonths =
                EstateIncomeTaxRequest.builder().year(Year.of(2028)).dateOfDeath(day("2025-06-30"));
        assertThat(errors(afterTheMonths
                        .holdings(List.of(holding("OpCo")
                                .windingUp(WindingUp.builder()
                                        .date(day("2028-06-30"))
                                        .proceedsOfDisposition(money("900"))
                                        .build())
                                .build()))
                        .build()))
                .containsExactly(error("holdings[0].windingUp.date", "must be in the taxation year"));
        assertThat(errors(EstateIncomeTaxRequest.builder()
                        .year(Year.of(2028))
                        .dateOfDeath(day("2025-06-30"))
                        .holdings(List.of(holding("OpCo")
                                .windingUp(WindingUp.builder()
                                        .date(day("2028-07-01"))
                                        .proceedsOfDisposition(money("900"))
                                        .build())
                                .build()))
                        .build()))
                .isEmpty();
    }

    private static DividendsOnTheShares.DividendsOnTheSharesBuilder shares() {
        return DividendsOnTheShares.builder().shares(BigDecimal.TEN);
    }

    /** s. 112(3.2)(a)(iii) reaches a graduated rate estate's shares alone, and never with (3.3)'s gain. */
    @Test
    void theGainAtDeathIsAGraduatedRateEstatesAlone() {
        var part = shares().capitalGainAtDeathPerShare(UnitPrice.of(5)).build();
        String field = "holdings[0].dividendsOnTheShares[0].capitalGainAtDeathPerShare";
        String estates = "must be left out: s. 112(3.2)(a)(iii) reaches a graduated rate estate's shares alone";
        assertThat(errors(estate().holdings(List.of(holding("OpCo")
                                .dividendsOnTheShares(List.of(part))
                                .build()))
                        .build()))
                .isEmpty();
        assertThat(errors(trust().holdings(List.of(holding("OpCo")
                                .dividendsOnTheShares(List.of(part))
                                .build()))
                        .build()))
                .containsExactly(error(field, estates));
        // Past its 36 months the estate is one no longer.
        assertThat(errors(estate().year(Year.of(2029))
                        .holdings(List.of(holding("OpCo")
                                .dividendsOnTheShares(List.of(part))
                                .build()))
                        .build()))
                .containsExactly(error(field, estates));
        assertThat(errors(estate().holdings(List.of(holding("OpCo")
                                .dividendsOnTheShares(List.of(shares().capitalGainAtDeathPerShare(UnitPrice.of(5))
                                        .deemedDispositionGainPerShare(UnitPrice.of(1))
                                        .build()))
                                .build()))
                        .build()))
                .containsExactly(
                        error(field, "must be left out with deemedDispositionGainPerShare: s. 112(3.3) applies"));
        // With no year given it is taken as within the months; with no date of death, as one.
        assertThat(errorsAsGiven(EstateIncomeTaxRequest.builder()
                        .dateOfDeath(day("2020-06-30"))
                        .holdings(List.of(holding("OpCo")
                                .dividendsOnTheShares(List.of(part))
                                .build()))
                        .build()))
                .isEmpty();
    }

    private static Received.ReceivedBuilder received(String date) {
        return Received.builder().date(day(date));
    }

    @Test
    void dividendsOnTheSharesAreReceivedByTheYearsEndOnSharesOwnedThen() {
        assertThat(errors(trust().holdings(List.of(holding("OpCo")
                                .dividendsOnTheShares(List.of(shares().received(List.of(
                                                received("2026-12-31").build(),
                                                received("2027-01-01").build(),
                                                received("2020-06-30")
                                                        .ownedSince(day("2020-06-30"))
                                                        .build(),
                                                received("2020-06-30")
                                                        .ownedSince(day("2020-07-01"))
                                                        .build()))
                                        .build()))
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("holdings[0].dividendsOnTheShares[0].received[1].date", "is after the taxation year"),
                        error(
                                "holdings[0].dividendsOnTheShares[0].received[3].ownedSinceNotAfterTheReceipt",
                                "the shares they were received on can't be acquired after they were received"));
    }

    /** The facts of a designated dividend (s. 112(3.2)(a)(ii)(C), (3.32), (6.1)(b)(iii)(B)) need one designated. */
    @Test
    void theFactsOfDesignatedDividendsNeedSome() {
        List<UnaryOperator<Received.ReceivedBuilder>> facts = List.of(
                r -> r.lessThanFivePercentOfEachClassOwned(true),
                r -> r.receivedByAnIndividual(true),
                r -> r.designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation(true),
                r -> r.designatedToATrustThatDoesNotDesignateIt(true),
                r -> r.designatedToAPartnershipWhoseMembersQualify(true));
        for (var fact : facts) {
            assertThat(errors(trust().holdings(List.of(holding("OpCo")
                                    .dividendsOnTheShares(List.of(shares().received(List.of(
                                                    fact.apply(received("2026-06-30"))
                                                            .build(),
                                                    fact.apply(received("2026-06-30")
                                                                    .designatedToCorporationsPartnershipsOrTrustsPerShare(
                                                                            UnitPrice.of(1)))
                                                            .build()))
                                            .build()))
                                    .build()))
                            .build()))
                    .containsExactly(error(
                            "holdings[0].dividendsOnTheShares[0].received[0].designatedWhereItsFactsAreGiven",
                            "the facts of designated taxable dividends (lessThanFivePercentOfEachClassOwned,"
                                    + " receivedByAnIndividual, s. 112(6.1)(b)(iii)(B)'s beneficiaries) need some"
                                    + " (designatedToCorporationsPartnershipsOrTrustsPerShare)"));
        }
    }

    // Allocations within the income, slips within the payouts

    private static Allocation.AllocationBuilder allocation() {
        return Allocation.builder().name("Sam");
    }

    @Test
    void allocationsAreWithinTheIncomeOfTheirKind() {
        String within = "must not be less than the allocations' total of it";
        var income = trust().eligibleDividends(money("100"))
                .nonEligibleDividends(money("200"))
                .foreignIncome(money("300"))
                .investmentIncome(money("150"))
                .otherIncome(money("250"));
        var validAllocations = List.of(
                allocation()
                        .eligibleDividends(money("60"))
                        .nonEligibleDividends(money("200"))
                        .foreignIncome(money("300"))
                        .otherIncome(money("400"))
                        .build(),
                allocation().eligibleDividends(money("40")).build(),
                // s. 75(2)'s foreign income is the contributor's, not the trust's own.
                allocation()
                        .deemedIncomeOfThePerson(true)
                        .foreignIncome(money("999"))
                        .build());
        assertThat(errors(income.allocations(validAllocations).build())).isEmpty();
        var overAllocations = new ArrayList<>(validAllocations);
        overAllocations.add(allocation()
                .eligibleDividends(money("0.01"))
                .nonEligibleDividends(money("0.01"))
                .foreignIncome(money("0.01"))
                .otherIncome(money("0.01"))
                .build());
        assertThat(errors(income.allocations(overAllocations).build()))
                .containsExactlyInAnyOrder(
                        error("eligibleDividends", within),
                        error("nonEligibleDividends", within),
                        error("foreignIncome", within),
                        error(
                                "otherIncome",
                                "with investmentIncome, must not be less than the allocations' total of otherIncome"));
        // Each kind on its own.
        overAllocations.add(allocation().nonEligibleDividends(money("0.01")).build());
        assertThat(errors(income.allocations(overAllocations).build())).contains(error("nonEligibleDividends", within));
        assertThat(errors(trust().foreignIncome(money("300"))
                        .allocations(List.of(
                                allocation().foreignIncome(money("300.01")).build()))
                        .build()))
                .containsExactly(error("foreignIncome", within));
        assertThat(errors(trust().nonEligibleDividends(money("200"))
                        .allocations(List.of(allocation()
                                .nonEligibleDividends(money("200.01"))
                                .build()))
                        .build()))
                .containsExactly(error("nonEligibleDividends", within));
        assertThat(errors(trust().investmentIncome(money("150"))
                        .otherIncome(money("250"))
                        .allocations(List.of(
                                allocation().otherIncome(money("400.01")).build()))
                        .build()))
                .containsExactly(error(
                        "otherIncome",
                        "with investmentIncome, must not be less than the allocations' total of otherIncome"));
    }

    @Test
    void aSlipsBoxesAreWithinItsAllocationsPayout() {
        String within = "must not be more than the allocation's payout of its kind";
        var paid = trust().eligibleDividends(money("100"))
                .nonEligibleDividends(money("100"))
                .foreignIncome(money("100"))
                .capitalGains(money("100"));
        var allocation = allocation()
                .capitalGains(money("100"))
                .eligibleDividends(money("100"))
                .nonEligibleDividends(money("100"))
                .foreignIncome(money("100"))
                .dividendsDesignated(true);
        assertThat(errors(paid.allocations(List.of(allocation
                                .slip(Slip.builder()
                                        .capitalGains(money("100"))
                                        .eligibleDividends(money("100"))
                                        .nonEligibleDividends(money("100"))
                                        .foreignIncome(money("100"))
                                        .otherIncome(money("5000"))
                                        .build())
                                .build()))
                        .build()))
                .isEmpty();
        assertThat(errors(trust().eligibleDividends(money("100"))
                        .nonEligibleDividends(money("100"))
                        .foreignIncome(money("100"))
                        .capitalGains(money("100"))
                        .allocations(List.of(allocation
                                .slip(Slip.builder()
                                        .capitalGains(money("100.01"))
                                        .eligibleDividends(money("100.01"))
                                        .nonEligibleDividends(money("100.01"))
                                        .foreignIncome(money("100.01"))
                                        .build())
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("allocations[0].slip.capitalGains", within),
                        error("allocations[0].slip.eligibleDividends", within),
                        error("allocations[0].slip.nonEligibleDividends", within),
                        error("allocations[0].slip.foreignIncome", within));
    }

    /** s. 75(2)'s part is the contributor's: no slip, no designation, and it alone carries a loss or foreign tax. */
    @Test
    void whatSection75MakesAContributorsIsOnAnAllocationOfItsOwn() {
        assertThat(errors(trust().allocations(List.of(
                                allocation()
                                        .deemedIncomeOfThePerson(true)
                                        .capitalGains(money("-500"))
                                        .build(),
                                allocation()
                                        .deemedIncomeOfThePerson(true)
                                        .foreignTaxPaid(money("15"))
                                        .build(),
                                allocation().dividendsDesignated(false).build()))
                        .build()))
                .isEmpty();
        assertThat(errors(trust().allocations(List.of(
                                allocation().capitalGains(money("-500")).build(),
                                allocation()
                                        .deemedIncomeOfThePerson(true)
                                        .capitalGains(money("-500"))
                                        .foreignTaxPaid(money("15"))
                                        .build(),
                                allocation().foreignTaxPaid(money("15")).build(),
                                allocation()
                                        .deemedIncomeOfThePerson(true)
                                        .slip(Slip.builder().build())
                                        .build(),
                                allocation()
                                        .deemedIncomeOfThePerson(true)
                                        .dividendsDesignated(false)
                                        .build(),
                                allocation()
                                        .dividendsDesignated(false)
                                        .slip(Slip.builder().build())
                                        .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error(
                                "allocations[0].capitalGains",
                                "must not be negative but on an allocation that is deemedIncomeOfThePerson (s. 75(2))"
                                        + " with nothing else"),
                        error(
                                "allocations[1].capitalGains",
                                "must not be negative but on an allocation that is deemedIncomeOfThePerson (s. 75(2))"
                                        + " with nothing else"),
                        error(
                                "allocations[2].foreignTaxPaid",
                                "must be 0 but on an allocation that is deemedIncomeOfThePerson (s. 75(2))"),
                        error(
                                "allocations[3].slip",
                                "must be left out on an allocation that is deemedIncomeOfThePerson (s. 75(2))"),
                        error(
                                "allocations[4].dividendsDesignated",
                                "must be left out on an allocation that is deemedIncomeOfThePerson (s. 75(2):"
                                        + " designated to no one)"),
                        error(
                                "allocations[5].dividendsDesignated",
                                "must be left out where the slip is given (its boxes designate)"));
    }

    // Each claim within what is there to claim

    @Test
    void lossYearsAreOtherYearsAtOneHalf() {
        String years = "must give loss years by the last day of a taxation year of the trust's, other than the year,"
                + " at most three taxation years after it, and none ending from 1988 to 2000 (an inclusion rate other"
                + " than one-half)";
        // s. 111(1)(b): any taxation year before, and the three immediately following.
        assertThat(errors(trust().netCapitalLosses(Map.of(
                                day("2025-12-31"), money("100"),
                                day("2001-12-31"), money("100"),
                                day("1987-12-31"), money("100"),
                                day("2029-12-31"), money("100")))
                        .build()))
                .isEmpty();
        // The year itself, the fourth after it, 1988 to 2000, and a day no calendar-year trust's year ends on.
        for (String lossYear : List.of("2026-12-31", "2030-12-31", "2000-12-31", "1988-12-31", "2025-06-30")) {
            assertThat(errors(trust().netCapitalLosses(Map.of(day(lossYear), money("100")))
                            .build()))
                    .containsExactly(error("netCapitalLosses", years));
        }
        assertThat(errorsAsGiven(trust().year(null)
                        .netCapitalLosses(Map.of(day("1990-12-31"), money("100")))
                        .build()))
                .isEmpty();
    }

    @Test
    void aLossClaimedIsWithinTheLosses() {
        var losses = trust().capitalGains(money("10000"))
                .netCapitalLosses(Map.of(day("2024-12-31"), money("300"), day("2025-12-31"), money("200")))
                .nonCapitalLosses(Map.of(day("2025-12-31"), money("400")));
        assertThat(errors(losses.netCapitalLossDeduction(money("500"))
                        .nonCapitalLossDeduction(money("400"))
                        .build()))
                .isEmpty();
        assertThat(errors(losses.netCapitalLossDeduction(money("500.01"))
                        .nonCapitalLossDeduction(money("400.01"))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("netCapitalLossDeduction", "must not be more than netCapitalLosses"),
                        error("nonCapitalLossDeduction", "must not be more than the unexpired nonCapitalLosses"));
    }

    @Test
    void donationsClaimedAreWithinTheDonationsLeft() {
        var gifts = estate().donations(money("1000")).donationsClaimedByTheDeceased(money("400"));
        assertThat(errors(gifts.donationsClaimed(money("600")).build())).isEmpty();
        assertThat(errors(gifts.donationsClaimed(money("600.01")).build()))
                .containsExactly(error(
                        "donationsClaimed", "must not be more than donations less donationsClaimedByTheDeceased"));
        assertThat(errors(estate().donations(money("1000"))
                        .donationsClaimedByTheDeceased(money("1000.01"))
                        .build()))
                .containsExactly(error("donationsClaimedByTheDeceased", "must not be more than donations"));

        // s. 118.1(5.1): only a graduated rate estate may allocate donations to the deceased's final/preceding return.
        String greOnly =
                "must be 0: only a graduated rate estate may allocate donations to the deceased (s. 118.1(5.1))";
        assertThat(errors(trust().donations(money("1000"))
                        .donationsClaimedByTheDeceased(money("400"))
                        .build()))
                .containsExactly(error("donationsClaimedByTheDeceased", greOnly));
        assertThat(errors(trust().trustType(TrustType.TESTAMENTARY_TRUST)
                        .donations(money("1000"))
                        .donationsClaimedByTheDeceased(money("0.01"))
                        .build()))
                .containsExactly(error("donationsClaimedByTheDeceased", greOnly));
        assertThat(errors(alterEgo()
                        .donations(money("1000"))
                        .donationsClaimedByTheDeceased(money("100"))
                        .build()))
                .containsExactly(error("donationsClaimedByTheDeceased", greOnly));
        assertThat(errors(trust().donations(money("1000"))
                        .donationsClaimedByTheDeceased(Money.ZERO)
                        .build()))
                .isEmpty();
    }

    /** s. 120.2(1)(a): the additional taxes of the seven taxation years before, by year or as one amount. */
    @Test
    void theMinimumTaxCarryoverIsOfTheSevenYearsBefore() {
        assertThat(errors(trust().minimumTaxCarriedForward(Map.of(day("2025-12-31"), money("100")))
                        .minimumTaxCarryover(money("1"))
                        .build()))
                .containsExactly(error("minimumTaxCarriedForward", "must not be given beside minimumTaxCarryover"));
        String before = "must give the last days of taxation years of the trust's before the year";
        assertThat(errors(trust().minimumTaxCarriedForward(
                                Map.of(day("2025-12-31"), money("100"), day("2026-12-31"), money("100")))
                        .build()))
                .containsExactly(error("minimumTaxCarriedForward", before));
        assertThat(errors(trust().minimumTaxCarriedForward(Map.of(day("2025-06-30"), money("100")))
                        .build()))
                .containsExactly(error("minimumTaxCarriedForward", before));
        assertThat(errorsAsGiven(trust().year(null)
                        .minimumTaxCarriedForward(Map.of(day("2030-12-31"), money("100")))
                        .minimumTaxCarryoverClaimed(money("500"))
                        .build()))
                .isEmpty();
        String unexpired = "must not be more than the unexpired minimum tax carryover";
        assertThat(errors(trust().minimumTaxCarryover(money("300"))
                        .minimumTaxCarryoverClaimed(money("300"))
                        .build()))
                .isEmpty();
        assertThat(errors(trust().minimumTaxCarryover(money("300"))
                        .minimumTaxCarryoverClaimed(money("300.01"))
                        .build()))
                .containsExactly(error("minimumTaxCarryoverClaimed", unexpired));
        assertThat(errors(trust().minimumTaxCarryoverClaimed(money("0.01")).build()))
                .containsExactly(error("minimumTaxCarryoverClaimed", unexpired));
        // 2019 is the seventh year before 2026; 2018's has expired.
        var byYear = trust().minimumTaxCarriedForward(Map.of(
                day("2018-12-31"), money("1000"),
                day("2019-12-31"), money("200"),
                day("2025-12-31"), money("100")));
        assertThat(errors(byYear.minimumTaxCarryoverClaimed(money("300")).build()))
                .isEmpty();
        assertThat(errors(byYear.minimumTaxCarryoverClaimed(money("300.01")).build()))
                .containsExactly(error("minimumTaxCarryoverClaimed", unexpired));
    }

    // What is missing is named by the field's own constraint, and nothing else fails on it

    @Test
    void aMissingFactIsRefusedForItselfAlone() throws Exception {
        var request = Json.mapper().readValue("""
                        {
                          "year": 2026,
                          "trustType": "INTER_VIVOS_TRUST",
                          "trustCreated": "2005-03-01",
                          "inflationRate": null,
                          "eligibleDividends": null,
                          "investmentIncome": null,
                          "donations": null,
                          "donationsClaimed": 5,
                          "nonCapitalLossDeduction": 5,
                          "nonCapitalLosses": null,
                          "netCapitalLossDeduction": 5,
                          "netCapitalLosses": {"2025-12-31": null},
                          "minimumTaxCarryover": null,
                          "minimumTaxCarryoverClaimed": 5,
                          "minimumTaxCarriedForward": {"2025-12-31": null},
                          "allocations": [
                            null,
                            {"capitalGains": null, "eligibleDividends": null, "nonEligibleDividends": null,
                             "otherIncome": null, "foreignIncome": null, "foreignTaxPaid": null,
                             "slip": {"capitalGains": null}},
                            {"capitalGains": -5, "deemedIncomeOfThePerson": true, "eligibleDividends": null,
                             "nonEligibleDividends": null, "otherIncome": null, "foreignIncome": null,
                             "foreignTaxPaid": null},
                            {"slip": {"eligibleDividends": null}},
                            {"slip": {"nonEligibleDividends": null}},
                            {"slip": {"otherIncome": null}},
                            {"slip": {"foreignIncome": null}},
                            {"eligibleDividends": null, "slip": {}},
                            {"nonEligibleDividends": null, "slip": {}},
                            {"otherIncome": null, "slip": {}},
                            {"foreignIncome": null, "slip": {}}
                          ],
                          "holdings": [
                            null,
                            {"name": null, "costAmount": null, "fairMarketValue": 5},
                            {"name": "OpCo", "costAmount": null, "fairMarketValue": 5,
                             "windingUp": {"date": null, "proceedsOfDisposition": null},
                             "dividendsOnTheShares": [
                               null,
                               {"shares": null, "capitalGainAtDeathPerShare": null,
                                "received": [null, {"date": null, "capitalDividendsPerShare": null,
                                  "designatedToCorporationsPartnershipsOrTrustsPerShare": null,
                                  "receivedByAnIndividual": true}]}
                             ]}
                          ],
                          "distributions": [
                            null,
                            {"name": null, "properties": [null, {"name": null, "share": 0.5}]}
                          ]
                        }
                        """, EstateIncomeTaxRequest.class);

        var errors = errors(request);

        assertThat(errors).isNotEmpty();
        assertThat(errors)
                .extracting(ValidationError::message)
                .containsOnly(
                        "must not be null",
                        "must not be blank",
                        "the facts of designated taxable dividends (lessThanFivePercentOfEachClassOwned,"
                                + " receivedByAnIndividual, s. 112(6.1)(b)(iii)(B)'s beneficiaries) need some"
                                + " (designatedToCorporationsPartnershipsOrTrustsPerShare)");
        assertThat(errors)
                .contains(
                        error("allocations[0]", "must not be null"),
                        error("holdings[1].name", "must not be null"),
                        error("holdings[2].windingUp.date", "must not be null"),
                        error("holdings[2].dividendsOnTheShares[1].received[1].date", "must not be null"),
                        error("distributions[1].properties[0]", "must not be null"),
                        error("netCapitalLosses[2025-12-31]", "must not be null"));
    }

    /** No constraint is asked anything of no request, nor of a list left null. */
    @Test
    void noRequestIsValid() {
        var rules = EstateIncomeTaxTestUtils.RULES;
        assertThat(new AllocationsWithinIncome.Validator().isValid(null, null)).isTrue();
        assertThat(new ContributorsLossOnASlipOfItsOwn.Validator().isValid(null, null))
                .isTrue();
        assertThat(new DiesBeforeTheYearEnds.Validator(rules).isValid(null, null))
                .isTrue();
        assertThat(new DividendsDesignatedUnlessTheSlipSays.Validator().isValid(null, null))
                .isTrue();
        assertThat(new DonationsClaimedByTheDeceasedWithinDonations.Validator().isValid(null, null))
                .isTrue();
        assertThat(new DonationsClaimedWithinLimit.Validator().isValid(null, null))
                .isTrue();
        assertThat(new EstateNetCapitalLossYears.Validator(rules).isValid(null, null))
                .isTrue();
        assertThat(new EstateNonCapitalLossYears.Validator(rules).isValid(null, null))
                .isTrue();
        assertThat(new EstateFiscalPeriodsOnOneDay.Validator(rules).isValid(null, null))
                .isTrue();
        assertThat(new ForeignTaxOnTheContributorsAlone.Validator().isValid(null, null))
                .isTrue();
        assertThat(new GainAtDeathOfAGraduatedRateEstate.Validator(rules).isValid(null, null))
                .isTrue();
        assertThat(new HoldingsDistributed.Validator(rules).isValid(null, null)).isTrue();
        assertThat(new HoldingsWoundUp.Validator(rules).isValid(null, null)).isTrue();
        assertThat(new LifetimeBenefitTrust.Validator(rules).isValid(null, null))
                .isTrue();
        assertThat(new MinimumTaxCarryoverClaimedWithinLimit.Validator(PersonalTaxEngineTestUtils.rules(), rules)
                        .isValid(null, null))
                .isTrue();
        assertThat(new MinimumTaxCarryoverYears.Validator(rules).isValid(null, null))
                .isTrue();
        assertThat(new NetCapitalLossDeductionWithinLimit.Validator().isValid(null, null))
                .isTrue();
        assertThat(new NonCapitalLossDeductionWithinLimit.Validator(rules).isValid(null, null))
                .isTrue();
        assertThat(new ReceivedInTheYear.Validator().isValid(null, null)).isTrue();
        assertThat(new SlipWithinPayout.Validator().isValid(null, null)).isTrue();
        assertThat(new TrustCreatedInTime.Validator(rules).isValid(null, null)).isTrue();

        var noLists = trust().build()
                .withAllocations(null)
                .withHoldings(null)
                .withDistributions(null)
                .withNetCapitalLosses(null)
                .withNonCapitalLosses(null)
                .withMinimumTaxCarriedForward(null)
                .withTrustType(null);
        assertThat(errorsAsGiven(noLists)).containsExactly(error("trustType", "must not be null"));
        assertThat(errorsAsGiven(trust().build().withDistributions(null))).isEmpty();
    }

    /**
     * The year after a lifetime beneficiary's death begins the day after it (s. 104(13.4)(a)): a distribution on the
     * day of the death isn't in it, one the day after is; a death in an earlier year leaves the year whole.
     */
    @Test
    void theYearAfterALifetimeBeneficiarysDeathBeginsTheDayAfterIt() {
        var land = DistributedProperty.builder()
                .name("Land")
                .costAmount(money("100"))
                .fairMarketValue(money("150"))
                .build();
        var died = alterEgo().lifetimeBeneficiaryDateOfDeath(day("2026-06-15"));
        assertThat(errors(died.distributions(List.of(
                                distribution()
                                        .date(day("2026-06-15"))
                                        .properties(List.of(land))
                                        .build(),
                                distribution()
                                        .date(day("2026-06-16"))
                                        .properties(List.of(land))
                                        .build()))
                        .build()))
                .containsExactly(error("distributions[0].date", "must be in the tax year"));
        assertThat(errors(alterEgo()
                        .lifetimeBeneficiaryDateOfDeath(day("2025-06-15"))
                        .distributions(List.of(distribution()
                                .date(day("2026-01-01"))
                                .properties(List.of(land))
                                .build()))
                        .build()))
                .isEmpty();
        // The year of the death itself runs from January 1 to the death.
        assertThat(errors(alterEgo()
                        .lifetimeBeneficiaryDateOfDeath(day("2026-06-15"))
                        .taxYearEnd(day("2026-06-15"))
                        .distributions(List.of(
                                distribution()
                                        .date(day("2026-01-01"))
                                        .properties(List.of(land))
                                        .build(),
                                distribution()
                                        .date(day("2026-06-16"))
                                        .properties(List.of(land))
                                        .build()))
                        .build()))
                .containsExactly(error("distributions[1].date", "must be in the tax year"));
    }

    /**
     * An amount built without a value is refused for itself, the constraints that read it standing aside: a request's
     * own, an allocation's and its slip's.
     */
    @Test
    void anAmountNotGivenIsRefusedForItselfAlone() {
        String notNull = "must not be null";
        assertThat(errors(trust().donations(null).donationsClaimed(money("5")).build()))
                .containsExactly(error("donations", notNull));
        assertThat(errors(trust().donations(money("10"))
                        .donationsClaimedByTheDeceased(null)
                        .donationsClaimed(money("5"))
                        .build()))
                .containsExactly(error("donationsClaimedByTheDeceased", notNull));
        assertThat(errors(trust().minimumTaxCarryover(null)
                        .minimumTaxCarriedForward(Map.of(day("2025-12-31"), money("5")))
                        .minimumTaxCarryoverClaimed(money("5"))
                        .build()))
                .containsExactly(error("minimumTaxCarryover", notNull));
        // The claims are checked only once the rest of the request is valid.
        assertThat(errors(trust().minimumTaxCarryover(null)
                        .minimumTaxCarryoverClaimed(money("5"))
                        .build()))
                .containsExactly(error("minimumTaxCarryover", notNull));
        for (UnaryOperator<EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder> missing :
                List.<UnaryOperator<EstateIncomeTaxRequest.EstateIncomeTaxRequestBuilder>>of(
                        r -> r.eligibleDividends(null),
                        r -> r.nonEligibleDividends(null),
                        r -> r.foreignIncome(null),
                        r -> r.investmentIncome(null),
                        r -> r.otherIncome(null))) {
            assertThat(errors(missing.apply(trust().eligibleDividends(money("100"))
                                    .nonEligibleDividends(money("100"))
                                    .foreignIncome(money("100"))
                                    .investmentIncome(money("100"))
                                    .otherIncome(money("100")))
                            .allocations(List.of(allocation()
                                    .eligibleDividends(money("1"))
                                    .nonEligibleDividends(money("1"))
                                    .foreignIncome(money("1"))
                                    .otherIncome(money("1"))
                                    .build()))
                            .build()))
                    .extracting(ValidationError::message)
                    .containsOnly(notNull);
        }
        List<UnaryOperator<Allocation.AllocationBuilder>> allocations = List.of(
                a -> a.capitalGains(null),
                a -> a.eligibleDividends(null),
                a -> a.nonEligibleDividends(null),
                a -> a.otherIncome(null),
                a -> a.foreignIncome(null),
                a -> a.foreignTaxPaid(null));
        for (var missing : allocations) {
            assertThat(errors(trust().allocations(List.of(
                                    missing.apply(allocation())
                                            .slip(Slip.builder().build())
                                            .build(),
                                    missing.apply(allocation()
                                                    .deemedIncomeOfThePerson(true)
                                                    .capitalGains(money("-5")))
                                            .build()))
                            .build()))
                    .extracting(ValidationError::message)
                    .containsOnly(notNull);
        }
        List<UnaryOperator<Slip.SlipBuilder>> slips = List.of(
                b -> b.capitalGains(null),
                b -> b.eligibleDividends(null),
                b -> b.nonEligibleDividends(null),
                b -> b.otherIncome(null),
                b -> b.foreignIncome(null));
        for (var missing : slips) {
            assertThat(errors(trust().allocations(List.of(allocation()
                                    .slip(missing.apply(Slip.builder()
                                                    .capitalGains(money("1"))
                                                    .eligibleDividends(money("1"))
                                                    .nonEligibleDividends(money("1"))
                                                    .foreignIncome(money("1")))
                                            .build())
                                    .build()))
                            .build()))
                    .extracting(ValidationError::message)
                    .containsOnly(notNull);
        }
    }

    /** With no type of trust given, only the type is asked for: what turns on it stands aside. */
    @Test
    void theConstraintsThatReadTheTypeOfTrustStandAsideWithoutIt() {
        var noType = EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .trustType(null)
                .taxYearEnd(day("2026-12-31"))
                .trustCreated(day("2005-03-01"))
                .lifetimeBeneficiaryDateOfDeath(day("2026-12-31"))
                .donations(money("1000"))
                .donationsClaimedByTheDeceased(money("400"))
                .holdings(List.of(holding("OpCo")
                        .windingUp(WindingUp.builder()
                                .date(day("2030-01-01"))
                                .proceedsOfDisposition(money("1"))
                                .build())
                        .dividendsOnTheShares(List.of(
                                shares().received(List.of(received("2030-01-01").build()))
                                        .build()))
                        .build()))
                .distributions(List.of(distribution()
                        .date(day("2030-01-01"))
                        .properties(List.of(DistributedProperty.builder()
                                .name("Land")
                                .costAmount(money("100"))
                                .fairMarketValue(money("150"))
                                .build()))
                        .build()))
                .build();

        assertThat(errorsAsGiven(noType)).containsExactly(error("trustType", "must not be null"));
    }

    /**
     * The claims' checks run only once the rest of the request is valid; asked directly of a request with what they
     * read missing, each stands aside for the constraint that names it.
     */
    @Test
    void theClaimsChecksStandAsideForWhatIsMissing() {
        assertThat(new DonationsClaimedWithinLimit.Validator()
                        .isValid(
                                trust().donations(null)
                                        .donationsClaimed(money("5"))
                                        .build(),
                                null))
                .isTrue();
        assertThat(new DonationsClaimedWithinLimit.Validator()
                        .isValid(
                                trust().donationsClaimedByTheDeceased(null)
                                        .donationsClaimed(money("5"))
                                        .build(),
                                null))
                .isTrue();
        assertThat(new NonCapitalLossDeductionWithinLimit.Validator(EstateIncomeTaxTestUtils.RULES)
                        .isValid(
                                trust().nonCapitalLossDeduction(money("5"))
                                        .build()
                                        .withNonCapitalLosses(null),
                                null))
                .isTrue();
        var deduction = trust().netCapitalLossDeduction(money("5")).build();
        assertThat(new NetCapitalLossDeductionWithinLimit.Validator()
                        .isValid(deduction.withNetCapitalLosses(null), null))
                .isTrue();
        var missingLoss = new HashMap<LocalDate, Money>();
        missingLoss.put(day("2025-12-31"), null);
        assertThat(new NetCapitalLossDeductionWithinLimit.Validator()
                        .isValid(deduction.withNetCapitalLosses(missingLoss), null))
                .isTrue();
        var carryover = new MinimumTaxCarryoverClaimedWithinLimit.Validator(
                PersonalTaxEngineTestUtils.rules(), EstateIncomeTaxTestUtils.RULES);
        var nothingClaimed = trust().minimumTaxCarryoverClaimed(Money.ZERO).build();
        assertThat(carryover.isValid(nothingClaimed.withYear(null), null)).isTrue();
        assertThat(carryover.isValid(nothingClaimed.withMinimumTaxCarriedForward(null), null))
                .isTrue();
        assertThat(carryover.isValid(nothingClaimed.withMinimumTaxCarryover(null), null))
                .isTrue();
        assertThat(carryover.isValid(nothingClaimed.withMinimumTaxCarriedForward(missingLoss), null))
                .isTrue();
    }

    @Test
    void refusesInvalidFieldConstraintsAndYearBeforeFirstStoredTable() {
        assertThat(errors(EstateIncomeTaxRequest.builder()
                        .year(Year.of(1999))
                        .inflationRate(Rate.of("0.5"))
                        .eligibleDividends(money("-1"))
                        .otherIncome(money("-2"))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("dateOfDeath", "must not be null for a graduated rate estate"),
                        error("otherIncome", "must be greater than or equal to 0"),
                        error("year", "must be 2025 or later: no earlier year's figures are stored"),
                        error("inflationRate", "must be less than or equal to 0.2"),
                        error("eligibleDividends", "must be greater than or equal to 0"),
                        error("year", "must be greater than or equal to 2000"));
        assertThat(errors(EstateIncomeTaxRequest.builder()
                        .year(Year.of(2024))
                        .dateOfDeath(day("2023-06-30"))
                        .investmentIncome(money("50000"))
                        .build()))
                .containsExactly(error("year", "must be 2025 or later: no earlier year's figures are stored"));
        assertThat(errors(trust().holdings(List.of(holding("OpCo")
                                .dividendsOnTheShares(List.of(DividendsOnTheShares.builder()
                                        .shares(BigDecimal.ZERO)
                                        .deemedDispositionGainPerShare(UnitPrice.of(-1))
                                        .received(List.of(received("2026-01-15")
                                                .taxableDividendsPerShare(UnitPrice.of(-5))
                                                .build()))
                                        .build()))
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("holdings[0].dividendsOnTheShares[0].shares", "must be greater than 0"),
                        error(
                                "holdings[0].dividendsOnTheShares[0].deemedDispositionGainPerShare",
                                "must be greater than or equal to 0"),
                        error(
                                "holdings[0].dividendsOnTheShares[0].received[0].taxableDividendsPerShare",
                                "must be greater than or equal to 0"));
    }

    @Test
    void refusesShareOfTheTrustsIncomeOnAContributorsAllocation() {
        assertThat(errors(trust().trustCreated(day("2015-06-15"))
                        .otherIncome(money("1000"))
                        .allocations(List.of(Allocation.builder()
                                .name("Alex")
                                .otherIncome(money("1000"))
                                .deemedIncomeOfThePerson(true)
                                .incomeOfTheTrust(money("1000"))
                                .build()))
                        .build()))
                .containsExactly(error(
                        "allocations[0].incomeOfTheTrust",
                        "must be left out on an allocation that is deemedIncomeOfThePerson (s. 75(2))"));
    }

    @Test
    void refusesPartI2InstalmentBaseForATrust() {
        String message = "must be nil: a trust receives no OAS pension, so owes no Part I.2 tax (ITA s. 180.2)";
        assertThat(errors(trust().investmentIncome(money("20000"))
                        .instalmentBasesLastYear(InstalmentBases.builder()
                                .partI(money("12000"))
                                .provincial(money("1000"))
                                .partI2(money("500"))
                                .partX5(money("300"))
                                .build())
                        .instalmentBasesYearBefore(InstalmentBases.builder()
                                .partI(money("9000"))
                                .provincial(money("6000"))
                                .partI2(money("400"))
                                .build())
                        .build()))
                .containsExactlyInAnyOrder(
                        error("instalmentBasesLastYear.partI2", message),
                        error("instalmentBasesYearBefore.partI2", message));
    }

    @Test
    void refusesWindingUpAndDistributionBeforePost36MonthShortYear() {
        assertThat(errors(EstateIncomeTaxRequest.builder()
                        .year(Year.of(2040))
                        .trustType(TrustType.GRADUATED_RATE_ESTATE)
                        .dateOfDeath(day("2037-11-30"))
                        .holdings(List.of(holding("OpCo")
                                .costAmount(money("30100"))
                                .windingUp(WindingUp.builder()
                                        .date(day("2040-01-01"))
                                        .proceedsOfDisposition(money("100"))
                                        .build())
                                .build()))
                        .distributions(List.of(distribution()
                                .date(day("2040-06-30"))
                                .properties(List.of(DistributedProperty.builder()
                                        .name("cash")
                                        .costAmount(money("100"))
                                        .fairMarketValue(money("100"))
                                        .build()))
                                .build()))
                        .build()))
                .containsExactlyInAnyOrder(
                        error("holdings[0].windingUp.date", "must be in the taxation year"),
                        error("distributions[0].date", "must be in the tax year"));
    }

    @Test
    void refusesDesignationsPastBeneficiaryIncomeOrWithoutNetTaxableCapitalGains() {
        assertThat(calculationErrors(trust().trustCreated(day("2015-06-15"))
                        .capitalGains(money("1000"))
                        .otherIncome(money("1000"))
                        .nonCapitalLosses(Map.of(day("2025-12-31"), money("1500")))
                        .nonCapitalLossDeduction(money("1500"))
                        .amountsDesignated(AmountsDesignated.builder()
                                .income(money("1500"))
                                .build())
                        .allocations(List.of(
                                Allocation.builder()
                                        .name("Alex")
                                        .capitalGains(money("1000"))
                                        .build(),
                                Allocation.builder()
                                        .name("Sam")
                                        .otherIncome(money("1000"))
                                        .build()))
                        .build()))
                .containsExactly(error(
                        "amountsDesignated.income",
                        "must not be more than each beneficiary's share of it (s. 104(13.1) A/B) takes of the income"
                                + " paid them"));
        assertThat(calculationErrors(trust().trustCreated(day("2015-06-15"))
                        .capitalGains(money("1000"))
                        .netCapitalLosses(Map.of(day("2025-12-31"), money("500")))
                        .netCapitalLossDeduction(money("500"))
                        .amountsDesignated(AmountsDesignated.builder()
                                .taxableCapitalGains(money("100"))
                                .build())
                        .allocations(List.of(Allocation.builder()
                                .name("Sam")
                                .capitalGains(money("1000"))
                                .build()))
                        .build()))
                .containsExactly(error(
                        "amountsDesignated.taxableCapitalGains",
                        "must not be more than the income paid out that s. 104(6) deducts, and nil without gains of"
                                + " the trust's own paid out or without net taxable capital gains after line 35"
                                + " (s. 104(21.3))"));
    }
}
