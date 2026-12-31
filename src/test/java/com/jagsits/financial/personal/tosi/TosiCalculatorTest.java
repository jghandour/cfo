package com.jagsits.financial.personal.tosi;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.TOSI_RULES;
import static com.jagsits.financial.personal.tosi.TosiResponse.Exclusion.*;
import static com.jagsits.financial.personal.tosi.TosiTestUtils.ALEX;
import static com.jagsits.financial.personal.tosi.TosiTestUtils.OPCO;
import static com.jagsits.financial.personal.tosi.TosiTestUtils.SAM;
import static com.jagsits.financial.personal.tosi.TosiTestUtils.owner;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.personal.tosi.TosiResponse.Exclusion;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * ITA s. 120.4(1) "excluded amount" (e), (g), "excluded business", "excluded shares", "related business" and (1.1)(a)
 * to (c), worked from the Act before the engine ran, for 2026. Alex owns the corporation's shares (a business source,
 * "related business" (c)); Sam is Alex's child or spouse, so Alex is Sam's source individual.
 */
class TosiCalculatorTest implements WithAssertions {

    private static final Year YEAR = Year.of(2026);
    private static final PersonId JO = PersonId.of("jo");
    private static final TosiRules RULES = ReferenceDataTestUtils.of()
            .read(ReferenceTable.of(TOSI_RULES, FEDERAL), TosiRules.FILE, TosiRules.class)
            .file();

    /** The prescribed rate: 3% all of 2026, but 4% in its third quarter, the year's highest. */
    private final TosiCalculator calculator = new DefaultTosiCalculator(
            new Undated<>(
                    PrescribedRates.builder()
                            .status(ReferenceTable.Status.VERIFIED)
                            .sources(List.of())
                            .rates(List.of(rate(2025, 1, "0.03"), rate(2026, 7, "0.04"), rate(2026, 10, "0.03")))
                            .build(),
                    TablesUsed.NONE),
            RULES,
            TablesUsed.NONE,
            "test");

    /** Sam, 22 (turned 17 in 2020, 24 only in 2027), works 10 hours a week: neither (e) nor (g), split income. */
    @Test
    void aYoungAdultsDividendFromARelatedBusinessIsSplitIncome() {
        var response = respond(sam(LocalDate.parse("2003-03-01"), "10", 0, "0"), null, false, ALEX);

        assertThat(response.dividends().getFirst().excluded()).isFalse();
        assertThat(response.splitIncome()).isEqualTo(Money.of(10_000));
    }

    /** 20 hours a week this year (s. 120.4(1.1)(a)), or any five earlier years: an excluded business ((e)(ii)). */
    @Test
    void twentyHoursAWeekOrFiveEarlierYearsMakeAnExcludedBusiness() {
        assertThat(exclusion(respond(sam(LocalDate.parse("2003-03-01"), "20", 0, "0"), null, false, ALEX)))
                .isEqualTo(EXCLUDED_BUSINESS);
        assertThat(exclusion(respond(sam(LocalDate.parse("2003-03-01"), "0", 5, "0"), null, false, ALEX)))
                .isEqualTo(EXCLUDED_BUSINESS);
        assertThat(exclusion(respond(sam(LocalDate.parse("2003-03-01"), "0", 4, "0"), null, false, ALEX)))
                .isNull();
    }

    /** No source individual among the business's sources: not from a related business ((e)(i)). */
    @Test
    void aBusinessNoRelatedPersonOwnsIsntRelated() {
        assertThat(exclusion(respond(sam(LocalDate.parse("2003-03-01"), "0", 0, "0"), null, false, JO)))
                .isEqualTo(NOT_FROM_RELATED_BUSINESS);
    }

    /** At 14, (e) doesn't reach Sam: 30 hours a week and an unrelated business exclude nothing. */
    @Test
    void aMinorsDividendIsSplitIncome() {
        assertThat(exclusion(respond(sam(LocalDate.parse("2012-05-01"), "30", 0, "0"), null, false, JO)))
                .isNull();
    }

    /**
     * Sam, 36, holds half the votes and value of a corporation that isn't a professional corporation and earns its
     * income from its own non-service business: excluded shares ((g)(i)). From services (90% or more), not.
     */
    @Test
    void tenPercentOfVotesAndValueOfANonServiceCorporationAreExcludedShares() {
        var sam = sam(LocalDate.parse("1990-01-01"), "0", 0, "0.5");

        assertThat(exclusion(respond(sam, null, false, ALEX))).isEqualTo(EXCLUDED_SHARES);
        assertThat(exclusion(respond(sam, null, true, ALEX))).isNull();
    }

    /**
     * The shares worked from OpCo's shareholdings, exactly: Sam's 10 of 100 voting common at $1 are 10% of the votes and
     * the value, excluded shares; with Alex's one non-voting preferred share at $1 too, 10% of the votes but 10 of
     * $101 of the value, not.
     */
    @Test
    void excludedSharesFromTheShareholdingsExactly() {
        var tenPercent = sam(LocalDate.parse("1990-01-01"), "0", 0, null);

        assertThat(exclusion(respond(withShares(tenPercent, 0), null, false, ALEX)))
                .isEqualTo(EXCLUDED_SHARES);
        assertThat(exclusion(respond(withShares(tenPercent, 1), null, false, ALEX)))
                .isNull();
    }

    private static TosiRequest.Individual withShares(TosiRequest.Individual sam, int preferred) {
        var common = ShareClassId.of("common");
        var shareClasses = new ArrayList<ShareClass>();
        shareClasses.add(ShareClass.builder()
                .id(common)
                .voting(true)
                .common(true)
                .issuedShares(BigDecimal.valueOf(100))
                .fairMarketValuePerShare(UnitPrice.of(1))
                .build());
        var shareholders = new ArrayList<Shareholding>();
        shareholders.add(Shareholding.builder()
                .holderId(SAM)
                .shareClassId(common)
                .shares(BigDecimal.TEN)
                .build());
        shareholders.add(Shareholding.builder()
                .holderId(ALEX)
                .shareClassId(common)
                .shares(BigDecimal.valueOf(90))
                .build());
        if (preferred > 0) {
            var pref = ShareClassId.of("preferred");
            shareClasses.add(ShareClass.builder()
                    .id(pref)
                    .issuedShares(BigDecimal.valueOf(preferred))
                    .fairMarketValuePerShare(UnitPrice.of(1))
                    .build());
            shareholders.add(Shareholding.builder()
                    .holderId(ALEX)
                    .shareClassId(pref)
                    .shares(BigDecimal.valueOf(preferred))
                    .build());
        }
        var held = Shareholdings.builder()
                .corporationId(OPCO)
                .shareClasses(shareClasses)
                .shareholders(shareholders)
                .build();
        return sam.withHoldings(List.of(sam.getHoldings().getFirst().withShareholdings(held)));
    }

    /**
     * Excluded for Alex (Alex works 30 hours; nor is it from a related business of theirs), and Alex turned 64 before 2026: excluded for Sam
     * ((1.1)(c)(i)). Born in 1965, Alex turns 64 only in 2029: not.
     */
    @Test
    void excludedForASpouseOf64IsExcluded() {
        var sam = sam(LocalDate.parse("1990-01-01"), "0", 0, "0");

        assertThat(exclusion(respond(sam, alex(LocalDate.parse("1960-01-01")), false, ALEX)))
                .isEqualTo(SPOUSE_AGED_64);
        assertThat(exclusion(respond(sam, alex(LocalDate.parse("1965-01-01")), false, ALEX)))
                .isNull();
    }

    /**
     * Sam, 22, contributed 100,000 used all year: the safe harbour capital return is the year's highest prescribed
     * rate, 4%, times 100,000 x 365 / 365 = 4,000 ((f)(i)); of the 10,000 dividend, 6,000 is split income.
     */
    @Test
    void theSafeHarbourExcludesUpToTheHighestRateOnTheCapitalContributed() {
        var sam = sam(LocalDate.parse("2003-03-01"), "0", 0, "0");
        var contributed = sam.withHoldings(List.of(sam.getHoldings()
                .getFirst()
                .withContributions(List.of(TosiRequest.Contribution.builder()
                        .value(Money.of(100_000))
                        .daysUsed(365)
                        .build()))));

        var dividend = respond(contributed, null, false, ALEX).dividends().getFirst();

        assertThat(dividend.excludedAmount()).isEqualTo(Money.of(4_000));
        assertThat(dividend.excluded()).isFalse();
        assertThat(dividend.exclusion()).isEqualTo(SAFE_HARBOUR_CAPITAL_RETURN);
    }

    /**
     * B's total of C x D, multiplied by A and divided by E once, at an exact half cent: 3% all 2026, Sam's 41,276.11
     * used 322 days, 14,941.27 used 249 and 28,513.55 used 287. 13,290,907.42 + 3,720,376.23 + 8,183,388.85 =
     * 25,194,672.50, x 3% / 365 = 2,070.795 exactly: 2,070.80 of the 10,000 dividend excluded ((f)(i)).
     */
    @Test
    void theSafeHarbourDividesByTheYearsDaysOnce() {
        var atThreePercent = new DefaultTosiCalculator(
                new Undated<>(
                        PrescribedRates.builder()
                                .status(ReferenceTable.Status.VERIFIED)
                                .sources(List.of())
                                .rates(List.of(rate(2025, 1, "0.03")))
                                .build(),
                        TablesUsed.NONE),
                RULES,
                TablesUsed.NONE,
                "test");
        var sam = sam(LocalDate.parse("2003-03-01"), "0", 0, "0");
        var contributed = sam.withHoldings(List.of(sam.getHoldings()
                .getFirst()
                .withContributions(List.of(
                        contribution("41276.11", 322), contribution("14941.27", 249), contribution("28513.55", 287)))));

        var dividend = respond(atThreePercent, contributed, null, false, ALEX)
                .dividends()
                .getFirst();

        assertThat(dividend.excludedAmount()).isEqualTo(Money.of("2070.80"));
        assertThat(dividend.exclusion()).isEqualTo(SAFE_HARBOUR_CAPITAL_RETURN);
    }

    private static TosiRequest.Contribution contribution(String value, int daysUsed) {
        return TosiRequest.Contribution.builder()
                .value(Money.of(value))
                .daysUsed(daysUsed)
                .build();
    }

    /** From 24, the reasonable return given, 2,500, is excluded ((g)(ii)); the other 7,500 is split income. */
    @Test
    void aReasonableReturnIsExcludedToItsExtent() {
        var sam = sam(LocalDate.parse("1990-01-01"), "0", 0, "0");
        var withReturn = sam.withHoldings(List.of(sam.getHoldings().getFirst().withReasonableReturn(Money.of(2_500))));

        var response = respond(withReturn, null, false, ALEX);

        assertThat(response.dividends().getFirst().exclusion()).isEqualTo(REASONABLE_RETURN);
        assertThat(response.splitIncome()).isEqualTo(Money.of(7_500));
    }

    /** At 16, on shares acquired on a parent's death: excluded ((a)(i)), though the business is related. */
    @Test
    void sharesInheritedFromAParentBefore24AreExcluded() {
        var response = calculator.calculate(TosiRequest.builder()
                .year(YEAR)
                .individual(sam(LocalDate.parse("2010-01-01"), "0", 0, "0"))
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(OPCO)
                        .carriesOnBusiness(true)
                        .shareholders(List.of(owner(ALEX, "1")))
                        .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(10_000))
                        .inheritedFromParent(true)
                        .build()))
                .build());

        assertThat(exclusion(response)).isEqualTo(INHERITED_BEFORE_24);
    }

    /**
     * A chain: Sam's dividend from Holdco, which holds Opco's shares; Opco carries on the business. Alex owns 60% of
     * Holdco's value. Holdco holding 50% of Opco's, Alex's property derives 60% x 50% = 30% of Opco's value from its
     * shares: 0.1A ≤ C, a related business ("related business" (c)), split income. Holdco holding 15%, it's 9%: not
     * related, so excluded ((e)(i)).
     */
    @Test
    void ownershipThroughAHoldingCorporationCountsByValue() {
        assertThat(exclusion(chain("0.5"))).isNull();
        assertThat(exclusion(chain("0.15"))).isEqualTo(NOT_FROM_RELATED_BUSINESS);
    }

    /**
     * "At any time in the year" ("related business" (c)): Alex holds all of Opco's value to June 30, then sells to Jo;
     * on January 1 Alex's 100% makes the business related for the year. Jo's from July 1 alone wouldn't.
     */
    @Test
    void tenPercentAtAnyTimeInTheYearIsEnough() {
        var response = calculator.calculate(TosiRequest.builder()
                .year(YEAR)
                .individual(sam(LocalDate.parse("2003-03-01"), "0", 0, "0"))
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(OPCO)
                        .carriesOnBusiness(true)
                        .shareholders(List.of(
                                owner(ALEX, "1").withToDate(LocalDate.parse("2026-06-30")),
                                owner(JO, "1").withFromDate(LocalDate.parse("2026-07-01"))))
                        .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(10_000))
                        .build()))
                .build());

        assertThat(exclusion(response)).isNull();
    }

    /**
     * "excluded shares" (a)(i) from the taxation years given: Opco's years end June 30; 2025's business income
     * $1,000,000, $950,000 of it from services (95%), 2026's $1,200,000, $900,000 (75%). Sam, 25 (24 before 2026), owns
     * half its votes and value. A dividend on June 30, 2026 is received before that day's year end, so 2025's year
     * decides: not excluded shares. One on July 1, 2026, after it: 2026's year, excluded shares.
     */
    @Test
    void theNinetyPercentTestFromTheLastTaxationYearEnded() {
        var sam = sam(LocalDate.parse("2001-03-01"), "0", 0, "0.5");
        assertThat(exclusion(onDay(sam, LocalDate.parse("2026-06-30")))).isNull();
        assertThat(exclusion(onDay(sam, LocalDate.parse("2026-07-01")))).isEqualTo(EXCLUDED_SHARES);
    }

    /** A dividend's day is needed where a taxation year ends inside the year, and must be in it. */
    @Test
    void aDividendsDayIsGivenWhereItDecidesTheYear() {
        var sam = sam(LocalDate.parse("2001-03-01"), "0", 0, "0.5");
        var validator = TosiTestUtils.VALIDATOR;
        assertThat(validator.validate(request(sam, null)))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("dividends[0].receivedOn");
        assertThat(validator.validate(request(sam, LocalDate.parse("2025-07-01"))))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("dividends[0].receivedOn");
        assertThat(validator.validate(request(sam, LocalDate.parse("2026-07-01"))))
                .isEmpty();
    }

    /** The parts a dividend derives from businesses name the request's corporations and total at most the whole. */
    @Test
    void aDividendsPartsNameItsCorporationsWithinTheWhole() {
        var sam = sam(LocalDate.parse("2001-03-01"), "0", 0, "0.5");
        var valid = request(sam, LocalDate.parse("2026-07-01"));
        var dividend = valid.getDividends().getFirst();
        var validator = TosiTestUtils.VALIDATOR;
        assertThat(validator.validate(valid.withDividends(List.of(dividend.withDerivedFrom(
                        List.of(part(OPCO, "0.75"), part(CorporationId.of("other"), "0.25")))))))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("dividends[0].derivedFrom[1].corporationId");
        assertThat(validator.validate(valid.withDividends(
                        List.of(dividend.withDerivedFrom(List.of(part(OPCO, "0.75"), part(OPCO, "0.5")))))))
                .extracting(v -> v.getPropertyPath().toString())
                .containsExactly("dividends[0].derivedFromWithinTheWhole");
        assertThat(validator.validate(valid.withDividends(List.of(dividend.withDerivedFrom(List.of(part(OPCO, "1")))))))
                .isEmpty();
    }

    private static TosiRequest.DerivedFrom part(CorporationId corporation, String part) {
        return TosiRequest.DerivedFrom.builder()
                .corporationId(corporation)
                .part(Rate.of(part))
                .build();
    }

    private TosiResponse onDay(TosiRequest.Individual sam, LocalDate day) {
        return calculator.calculate(request(sam, day));
    }

    private static TosiRequest request(TosiRequest.Individual sam, @Nullable LocalDate day) {
        return TosiRequest.builder()
                .year(YEAR)
                .individual(sam)
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(OPCO)
                        .ownBusinessIncome(true)
                        .carriesOnBusiness(true)
                        .shareholders(List.of(owner(ALEX, "0.5")))
                        .taxationYears(
                                List.of(year("2025-06-30", 1_000_000, 950_000), year("2026-06-30", 1_200_000, 900_000)))
                        .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(10_000))
                        .receivedOn(day)
                        .build()))
                .build();
    }

    private static TosiRequest.TaxationYear year(String end, long income, long services) {
        return TosiRequest.TaxationYear.builder()
                .end(LocalDate.parse(end))
                .businessIncome(Money.of(income))
                .fromServices(Money.of(services))
                .build();
    }

    /**
     * "specified individual": Sam, 22, not resident in Canada at the end of 2026, isn't one, so the dividend a related
     * business pays isn't split income; nor at 14 with no parent resident in Canada in the year. At 14 with one, it is.
     */
    @Test
    void oneNotASpecifiedIndividualHasNoSplitIncome() {
        var abroad = respond(
                sam(LocalDate.parse("2003-03-01"), "0", 0, "0").withNotResidentInCanada(true), null, false, ALEX);
        assertThat(abroad.specifiedIndividual()).isFalse();
        assertThat(abroad.splitIncome()).isEqualTo(Money.ZERO);
        assertThat(abroad.dividends().getFirst().excluded()).isFalse();
        var minor = sam(LocalDate.parse("2012-05-01"), "0", 0, "0");
        assertThat(respond(minor.withNoParentResidentInCanada(true), null, false, ALEX)
                        .splitIncome())
                .isEqualTo(Money.ZERO);
        assertThat(respond(minor, null, false, ALEX).splitIncome()).isEqualTo(Money.of(10_000));
    }

    /**
     * (1.1)(c)(ii) on the deceased spouse's last year: Jo, Sam's spouse, died in 2024 owning all of Opco, so for Jo
     * that year it was no related business (Jo's source individual, Alex, held none): Sam's 2026 dividend would have
     * been excluded for Jo ((e)(i)). In 2026 Alex owns all of Opco, so on the year's facts it would be split income.
     */
    @Test
    void theDeceasedSpouseIsAskedOnTheirLastYearsFacts() {
        var jo = TosiRequest.Individual.builder()
                .id(JO)
                .birthDate(LocalDate.parse("1980-01-01"))
                .deathDate(LocalDate.parse("2024-06-30"))
                .sourceIndividuals(List.of(ALEX))
                .build();
        var request = TosiRequest.builder()
                .year(YEAR)
                .individual(sam(LocalDate.parse("1985-03-01"), "0", 0, "0"))
                .deceasedSpouse(jo)
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(OPCO)
                        .ownBusinessIncome(true)
                        .carriesOnBusiness(true)
                        .shareholders(List.of(owner(ALEX, "1")))
                        .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(10_000))
                        .build()))
                .build();
        assertThat(calculator.calculate(request).splitIncome()).isEqualTo(Money.of(10_000));
        var lastYear = request.withDeceasedSpouseCorporations(List.of(TosiRequest.Corporation.builder()
                .id(OPCO)
                .ownBusinessIncome(true)
                .carriesOnBusiness(true)
                .shareholders(List.of(owner(JO, "1")))
                .build()));
        var response = calculator.calculate(lastYear);
        assertThat(exclusion(response)).isEqualTo(DECEASED_SPOUSE);
        assertThat(response.splitIncome()).isEqualTo(Money.ZERO);
    }

    /**
     * (1.1)(c)(ii) tests excluded shares for the deceased spouse's last taxation year (2024), not the 2026 dividend's
     * receivedOn day: the last corporate year ended before 2024 is 2023-12-31 (50% services -> excluded), even though
     * later years (2024-12-31, 2025-12-31) are 95% services.
     */
    @Test
    void theDeceasedSpousesExcludedSharesUseTheirDeathYearNotTheDividendsDay() {
        var jo = TosiRequest.Individual.builder()
                .id(JO)
                .birthDate(LocalDate.parse("1980-01-01"))
                .deathDate(LocalDate.parse("2024-06-30"))
                .sourceIndividuals(List.of(ALEX))
                .holdings(List.of(holding("0", 0, "0.5")))
                .build();
        var fallbackCorp = TosiRequest.Corporation.builder()
                .id(OPCO)
                .ownBusinessIncome(true)
                .carriesOnBusiness(true)
                .shareholders(List.of(owner(ALEX, "0.5")))
                .taxationYears(List.of(year("2023-12-31", 1_000_000, 500_000), year("2025-12-31", 1_000_000, 950_000)))
                .build();
        var request = TosiRequest.builder()
                .year(YEAR)
                .individual(sam(LocalDate.parse("1985-03-01"), "0", 0, "0"))
                .deceasedSpouse(jo)
                .corporations(List.of(fallbackCorp))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(10_000))
                        .receivedOn(LocalDate.parse("2026-06-15"))
                        .build()))
                .build();

        var fromFallback = calculator.calculate(request);
        assertThat(exclusion(fromFallback)).isEqualTo(DECEASED_SPOUSE);
        assertThat(fromFallback.splitIncome()).isEqualTo(Money.ZERO);

        var withLastYearCorps = request.withDeceasedSpouseCorporations(List.of(fallbackCorp.withTaxationYears(
                List.of(year("2023-12-31", 1_000_000, 500_000), year("2024-12-31", 1_000_000, 950_000)))));
        var fromLastYear = calculator.calculate(withLastYearCorps);
        assertThat(exclusion(fromLastYear)).isEqualTo(DECEASED_SPOUSE);
        assertThat(fromLastYear.splitIncome()).isEqualTo(Money.ZERO);

        var servicesBeforeDeath = request.withDeceasedSpouseCorporations(List.of(fallbackCorp.withTaxationYears(
                List.of(year("2023-12-31", 1_000_000, 950_000), year("2024-12-31", 1_000_000, 500_000)))));
        assertThat(calculator.calculate(servicesBeforeDeath).splitIncome()).isEqualTo(Money.of(10_000));
    }

    /**
     * (1.1)(c)(i) for a spouse who isn't a specified individual, worked from the Act before the engine ran. 2028: Alex,
     * born June 1, 1961 (66, 64 before the year), gone from Canada from December 1, 2028, isn't resident at its end, so
     * isn't a specified individual ("specified individual" (a)(ii)). Opco, a services corporation carrying on a
     * business, Alex and Sam half each, neither working in it; Sam's $10,000 dividend. For Sam, Opco is a related
     * business (Alex's 50%, (c)), Sam isn't engaged and has no excluded shares (services): not excluded on Sam's own
     * facts. Were it Alex's income, "related business" and "source individual" being defined only "in respect of a
     * specified individual", Alex, 17 before the year, has no related business: (e)(i), excluded for Alex, so for Sam
     * (SPOUSE_AGED_64), nil split income. Alex resident at the year's end: Sam, holding 50%, makes Opco Alex's related
     * business, Alex isn't engaged and has no excluded shares: $10,000 split income.
     */
    @Test
    void aSpouseOf64WhoIsntASpecifiedIndividualHasNoRelatedBusiness() {
        var year = Year.of(2028);
        var alex = TosiRequest.Individual.builder()
                .id(ALEX)
                .birthDate(LocalDate.parse("1961-06-01"))
                .sourceIndividuals(List.of(SAM))
                .holdings(List.of(holding("0", 0, "0.5")))
                .notResidentInCanada(true)
                .build();
        var request = TosiRequest.builder()
                .year(year)
                .individual(sam(LocalDate.parse("1985-03-01"), "0", 0, "0.5"))
                .spouse(alex)
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(OPCO)
                        .servicesIncome(true)
                        .ownBusinessIncome(true)
                        .carriesOnBusiness(true)
                        .shareholders(List.of(owner(ALEX, "0.5"), owner(SAM, "0.5")))
                        .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(10_000))
                        .build()))
                .build();
        var away = calculator.calculate(request);
        assertThat(exclusion(away)).isEqualTo(SPOUSE_AGED_64);
        assertThat(away.splitIncome()).isEqualTo(Money.ZERO);
        assertThat(calculator
                        .calculate(request.withSpouse(alex.withNotResidentInCanada(false)))
                        .splitIncome())
                .isEqualTo(Money.of(10_000));
    }

    /** The endpoint and the tool read the request as JSON: each list by its plural, the engaged among them. */
    @Test
    void aRequestReadsFromJson() {
        var request = Json.mapper().readValue("""
                {"year": 2026,
                 "individual": {"id": "sam", "birthDate": "2003-03-01", "sourceIndividuals": ["alex"]},
                 "corporations": [{"id": "opco", "carriesOnBusiness": true,
                                   "shareholders": [{"personId": "alex", "value": 1}],
                                   "activelyEngaged": ["alex"]}],
                 "dividends": [{"corporationId": "opco", "taxableAmount": 10000}]}
                """, TosiRequest.class);

        assertThat(request.getCorporations().getFirst().getActivelyEngaged()).containsExactly(ALEX);
        assertThat(calculator.calculate(request).splitIncome()).isEqualTo(Money.of(10_000));
    }

    /**
     * A year's holders given in two periods with the same holdings (the projection's, a trustee's death on December 31
     * starting a period of the association's): "at any time in the year" is the same time over, so the same answer.
     */
    @Test
    void theSameHoldingsInTwoPeriodsGiveTheSameAnswer() {
        var requests = List.of(
                request(sam(LocalDate.parse("2003-03-01"), "10", 0, "0"), null, false, ALEX),
                request(sam(LocalDate.parse("2003-03-01"), "0", 0, "0"), null, false, JO),
                request(sam(LocalDate.parse("1990-01-01"), "0", 0, "0.5"), null, false, ALEX),
                chainRequest("0.1"),
                chainRequest("0.5"));
        for (var request : requests) {
            var split = splitAt(request, YEAR.atMonth(12).atEndOfMonth());

            assertThat(split.getCorporations().getFirst().getShareholders())
                    .hasSize(2
                            * request.getCorporations()
                                    .getFirst()
                                    .getShareholders()
                                    .size());
            assertThat(calculator.calculate(split)).isEqualTo(calculator.calculate(request));
        }
    }

    /** Each holder listed twice: to the day before {@code day}, and from it. */
    private static TosiRequest splitAt(TosiRequest request, LocalDate day) {
        return request.withCorporations(request.getCorporations().stream()
                .map(c -> c.withShareholders(c.getShareholders().stream()
                        .flatMap(h -> Stream.of(h.withToDate(day.minusDays(1)), h.withFromDate(day)))
                        .toList()))
                .toList());
    }

    private TosiResponse chain(String holdcoShareOfOpco) {
        return calculator.calculate(chainRequest(holdcoShareOfOpco));
    }

    private static TosiRequest chainRequest(String holdcoShareOfOpco) {
        var holdco = CorporationId.of("holdco");
        return TosiRequest.builder()
                .year(YEAR)
                .individual(sam(LocalDate.parse("2003-03-01"), "0", 0, "0"))
                .corporations(List.of(
                        TosiRequest.Corporation.builder()
                                .id(holdco)
                                .shareholders(List.of(owner(ALEX, "0.6"), owner(JO, "0.4")))
                                .build(),
                        TosiRequest.Corporation.builder()
                                .id(OPCO)
                                .carriesOnBusiness(true)
                                .shareholders(List.of(TosiRequest.Shareholder.builder()
                                        .corporationId(holdco)
                                        .value(Rate.of(holdcoShareOfOpco))
                                        .build()))
                                .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(holdco)
                        .taxableAmount(Money.of(10_000))
                        .build()))
                .build();
    }

    private static PrescribedRates.DatedRate rate(int year, int month, String rate) {
        return PrescribedRates.DatedRate.builder()
                .from(LocalDate.of(year, month, 1))
                .rate(Rate.of(rate))
                .build();
    }

    private TosiResponse respond(
            TosiRequest.Individual sam, TosiRequest.@Nullable Individual spouse, boolean services, PersonId source) {
        return respond(calculator, sam, spouse, services, source);
    }

    private static TosiResponse respond(
            TosiCalculator calculator,
            TosiRequest.Individual sam,
            TosiRequest.@Nullable Individual spouse,
            boolean services,
            PersonId source) {
        return calculator.calculate(request(sam, spouse, services, source));
    }

    private static TosiRequest request(
            TosiRequest.Individual sam, TosiRequest.@Nullable Individual spouse, boolean services, PersonId source) {
        return TosiRequest.builder()
                .year(YEAR)
                .individual(sam)
                .spouse(spouse)
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(OPCO)
                        .servicesIncome(services)
                        .ownBusinessIncome(true)
                        .carriesOnBusiness(true)
                        .shareholders(List.of(owner(source, "1")))
                        .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of(10_000))
                        .build()))
                .build();
    }

    private static @Nullable Exclusion exclusion(TosiResponse response) {
        return response.dividends().getFirst().exclusion();
    }

    private static TosiRequest.Individual sam(LocalDate born, String hours, int priorYears, @Nullable String shares) {
        return TosiRequest.Individual.builder()
                .id(SAM)
                .birthDate(born)
                .sourceIndividuals(List.of(ALEX))
                .holdings(List.of(holding(hours, priorYears, shares)))
                .build();
    }

    /** Alex's source individual is Sam, who isn't a business source. */
    private static TosiRequest.Individual alex(LocalDate born) {
        return TosiRequest.Individual.builder()
                .id(ALEX)
                .birthDate(born)
                .sourceIndividuals(List.of(SAM))
                .holdings(List.of(holding("30", 0, "0.5")))
                .build();
    }

    private static TosiRequest.Holding holding(String hours, int priorYears, @Nullable String shares) {
        return TosiRequest.Holding.builder()
                .corporationId(OPCO)
                .averageWeeklyHours(new BigDecimal(hours))
                .priorYearsActivelyEngaged(priorYears)
                .votes(shares == null ? null : Rate.of(shares))
                .value(shares == null ? null : Rate.of(shares))
                .build();
    }

    @Test
    void derivedFromSummingToOneCreatesNoPhantomEmptyBusinessPart() {
        var sam = sam(LocalDate.parse("1990-01-01"), "0", 0, "0");
        var opco2 = CorporationId.of("opco-2");
        var opco3 = CorporationId.of("opco-3");
        // Three 12-decimal shares summing to 1 whose WorkingMoney (scale 10) products leave a positive rounding
        // residual: must not create a phantom empty-business part with NOT_FROM_RELATED_BUSINESS exclusion.
        var request = TosiRequest.builder()
                .year(Year.of(2026))
                .individual(sam)
                .corporations(List.of(
                        TosiRequest.Corporation.builder()
                                .id(OPCO)
                                .ownBusinessIncome(true)
                                .carriesOnBusiness(true)
                                .shareholders(List.of(owner(ALEX, "1")))
                                .build(),
                        TosiRequest.Corporation.builder()
                                .id(opco2)
                                .ownBusinessIncome(true)
                                .carriesOnBusiness(true)
                                .shareholders(List.of(owner(ALEX, "1")))
                                .build(),
                        TosiRequest.Corporation.builder()
                                .id(opco3)
                                .ownBusinessIncome(true)
                                .carriesOnBusiness(true)
                                .shareholders(List.of(owner(ALEX, "1")))
                                .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of("100.01"))
                        .derivedFrom(List.of(
                                TosiRequest.DerivedFrom.builder()
                                        .corporationId(OPCO)
                                        .part(Rate.of("0.333333333333"))
                                        .build(),
                                TosiRequest.DerivedFrom.builder()
                                        .corporationId(opco2)
                                        .part(Rate.of("0.333333333333"))
                                        .build(),
                                TosiRequest.DerivedFrom.builder()
                                        .corporationId(opco3)
                                        .part(Rate.of("0.333333333334"))
                                        .build()))
                        .build()))
                .build();

        var response = calculator.calculate(request);
        assertThat(response.dividends().getFirst().exclusion()).isNull();
        assertThat(response.splitIncome()).isEqualTo(Money.of("100.01"));
    }

    @Test
    void excludedFlagAlignsWithCentRoundedSplitIncome() {
        // Safe harbour return covers the dividend to within < $0.005 (rounds to full $100.00 excluded, $0.00 split):
        // excluded must be true when splitIncome is $0.00.
        var atThreePercent = new DefaultTosiCalculator(
                new Undated<>(
                        PrescribedRates.builder()
                                .status(ReferenceTable.Status.VERIFIED)
                                .sources(List.of())
                                .rates(List.of(rate(2025, 1, "0.03")))
                                .build(),
                        TablesUsed.NONE),
                RULES,
                TablesUsed.NONE,
                "test");
        var sam = sam(LocalDate.parse("2003-03-01"), "0", 0, "0");
        var contributed = sam.withHoldings(
                List.of(sam.getHoldings().getFirst().withContributions(List.of(contribution("3333.25", 365)))));
        // 3333.25 * 0.03 = 99.9975 -> rounds to $100.00 excluded on a $100.00 dividend (0.0025 working remainder).
        var request = request(contributed, null, false, ALEX)
                .withDividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(OPCO)
                        .taxableAmount(Money.of("100.00"))
                        .build()));

        var response = atThreePercent.calculate(request);
        var div = response.dividends().getFirst();
        assertThat(response.splitIncome()).isEqualTo(Money.ZERO);
        assertThat(div.excludedAmount()).isEqualTo(Money.of("100.00"));
        assertThat(div.excluded()).isTrue();
    }
}
