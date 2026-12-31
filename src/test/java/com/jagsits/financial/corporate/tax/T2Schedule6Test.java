package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.testing.FormPrecision;
import com.jagsits.financial.common.validation.InvalidRequestException;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Schedule 6 at the form's precision, worked from the form before the engine ran: each row in dollars, line 890 their
 * total, R half of P in dollars on Schedule 1 line 113, Q the loss in full on Schedule 4 line 210; the capital dividend
 * account takes the exact half.
 */
class T2Schedule6Test implements WithAssertions {

    private final CorporateTaxCalculator calculator = CorporateTaxTestUtils.calculator();
    private final CorporateTaxNormalizer normalizer = CorporateTaxTestUtils.normalizer();

    /** $22.60 and $22.99 are each $23 on the row and on 890, R $11.50 written $12; $22.40 is $22, R $11. */
    @ParameterizedTest
    @CsvSource({"22.60, 23, 12", "22.99, 23, 12", "22.40, 22, 11"})
    void aGainIsWrittenInDollarsBeforeItsHalf(String gain, String line890, String r) {
        var t2 = file("{\"capitalGains\": " + gain + "}");

        assertThat(t2.schedule6().otherProperties()).isEqualTo(Money.of(line890));
        assertThat(t2.schedule6().capitalGainsOrLosses()).isEqualTo(Money.of(line890));
        assertThat(t2.schedule6().taxableCapitalGains()).isEqualTo(Money.of(r));
        assertThat(t2.schedule6().totalCapitalLosses()).isEqualTo(Money.ZERO);
        assertThat(t2.schedule1().taxableCapitalGains()).isEqualTo(Money.of(r));
    }

    /** A loss of $22.60 is $23 on 890: Q $23 on line 210, its allowable part $11.50. */
    @Test
    void aLossIsWrittenInDollarsBeforeItsAllowablePart() {
        var t2 = file("{\"capitalGains\": -22.60}");

        assertThat(t2.schedule6().capitalGainsOrLosses()).isEqualTo(Money.of(-23));
        assertThat(t2.schedule6().totalCapitalLosses()).isEqualTo(Money.of(23));
        assertThat(t2.schedule6().taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(t2.schedule4().capital().currentYear()).isEqualTo(Money.of(23));
        assertThat(t2.netCapitalLoss()).isEqualTo(Money.of("11.50"));
    }

    /**
     * Two parts of $0.40 are each $0 as written, so 890 is $0 and nothing is taxable; the capital dividend account takes
     * half the exact $0.80.
     */
    @Test
    void partsAreTakenAsWritten() {
        var t2 = file("""
                {"capitalGains": 0.80, "schedule6": {"shares": 0.40, "bonds": 0.40}}""");

        assertThat(t2.schedule6().capitalGainsOrLosses()).isEqualTo(Money.ZERO);
        assertThat(t2.schedule6().taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(t2.cdaNetGains()).isEqualTo(Money.of("0.40"));
    }

    /** The parts give 890 ($23 of shares), the exact gain the account ($22.60, half $11.30). */
    @Test
    void thePartsGiveTheTaxableGainAndTheExactGainTheAccount() {
        var t2 = file("""
                {"capitalGains": 22.60, "schedule6": {"shares": 23}}""");

        assertThat(t2.schedule6().shares()).isEqualTo(Money.of(23));
        assertThat(t2.schedule6().realEstate()).isEqualTo(Money.ZERO);
        assertThat(t2.schedule6().taxableCapitalGains()).isEqualTo(Money.of(12));
        assertThat(t2.cdaNetGains()).isEqualTo(Money.of("11.30"));
    }

    /** Real estate capital gains go on Part 2 (line B) rather than Part 4 (line D), feeding line 890 and R. */
    @Test
    void realEstateGainsGoOnPart2LineB() {
        var t2 = file("""
                {"capitalGains": 50000.40, "schedule6": {"realEstate": 50000}}""");

        assertThat(t2.schedule6().shares()).isEqualTo(Money.ZERO);
        assertThat(t2.schedule6().realEstate()).isEqualTo(Money.of(50_000));
        assertThat(t2.schedule6().bonds()).isEqualTo(Money.ZERO);
        assertThat(t2.schedule6().otherProperties()).isEqualTo(Money.ZERO);
        assertThat(t2.schedule6().capitalGainsOrLosses()).isEqualTo(Money.of(50_000));
        assertThat(t2.schedule6().taxableCapitalGains()).isEqualTo(Money.of(25_000));
        assertThat(t2.cdaNetGains()).isEqualTo(Money.of("25000.20"));
        assertThat(FormPrecision.offPrecision(t2)).isEmpty();

        var a = T2Schedule6Parts.builder()
                .shares(Money.of(100))
                .realEstate(Money.of(50_000))
                .bonds(Money.of(200))
                .otherProperties(Money.of(300))
                .build();
        var b = T2Schedule6Parts.builder().realEstate(Money.of(10_000)).build();
        assertThat(a.plus(b).getRealEstate()).isEqualTo(Money.of(60_000));
        assertThat(a.minus(b).getRealEstate()).isEqualTo(Money.of(40_000));
        assertThat(a.negate().getRealEstate()).isEqualTo(Money.of(-50_000));
        assertThat(a.total()).isEqualTo(Money.of(50_600));
    }

    /**
     * T5 slips route box 13 (interest) into Schedule 1 and Schedule 7 property income and box 18 (capital gains
     * dividends, ITA ss. 130.1(4)(b), 131(1)(b)) onto Schedule 6 line 875 (written in dollars), with the exact box 18
     * amount feeding Schedule 1, Schedule 7 adjusted AII, and the CDA's non-taxable gains part.
     */
    @Test
    void t5SlipsRouteBox13InterestAndBox18CapitalGainsDividends() {
        var t2 = fileCorporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "investmentIncome": {
                    "interest": 100.25,
                    "capitalGains": 40.40
                  },
                  "t5Slips": [
                    {"payerId": "bank", "interest": 250.35, "capitalGainsDividends": 10.30},
                    {"payerId": "fund", "interest": 50.10, "capitalGainsDividends": 12.30}
                  ]
                }""");

        // Box 13: 250.35 + 50.10 = 300.45, plus non-T5 interest 100.25 = 400.70 -> $401 property income on Schedule 7.
        assertThat(t2.schedule7().propertyIncome()).isEqualTo(Money.of(401));
        // Box 18: 10.30 + 12.30 = 22.60 -> line 875 = $23; investmentIncome.capitalGains 40.40 -> Part 4 = $40;
        // line 890 = 40 + 23 = $63; R = 31.50 -> $32.
        assertThat(t2.schedule6().otherProperties()).isEqualTo(Money.of(40));
        assertThat(t2.schedule6().capitalGainsDividends()).isEqualTo(Money.of(23));
        assertThat(t2.schedule6().capitalGainsOrLosses()).isEqualTo(Money.of(63));
        assertThat(t2.schedule6().taxableCapitalGains()).isEqualTo(Money.of(32));
        assertThat(t2.schedule1().taxableCapitalGains()).isEqualTo(Money.of(32));
        // Exact total gains 40.40 + 22.60 = 63.00 -> Schedule 1 line 401 = $63, CDA net gains = 31.50,
        // Schedule 7 adjusted taxable capital gains = 50% of 63.00 = $32 -> adjusted AII = 401 + 32 = $433.
        assertThat(t2.schedule1().gainOnDisposal()).isEqualTo(Money.of(63));
        assertThat(t2.cdaNetGains()).isEqualTo(Money.of("31.50"));
        assertThat(t2.adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(433));
    }

    /** Negative T5 box 13 or box 18 amounts or a blank payerId are refused on validation. */
    @Test
    void invalidT5SlipFieldsAreRefused() {
        var negativeInterest = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "holdco",
                      "t5Slips": [{"payerId": "bank", "interest": -1}]
                    }
                  ]
                }""", CorporateTaxRequest.class);
        assertThatThrownBy(() -> normalizer.normalize(negativeInterest)).isInstanceOf(InvalidRequestException.class);

        var negativeCgd = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "holdco",
                      "t5Slips": [{"payerId": "fund", "capitalGainsDividends": -0.01}]
                    }
                  ]
                }""", CorporateTaxRequest.class);
        assertThatThrownBy(() -> normalizer.normalize(negativeCgd)).isInstanceOf(InvalidRequestException.class);

        var blankPayer = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "holdco",
                      "t5Slips": [{"payerId": "  ", "interest": 10}]
                    }
                  ]
                }""", CorporateTaxRequest.class);
        assertThatThrownBy(() -> normalizer.normalize(blankPayer)).isInstanceOf(InvalidRequestException.class);
    }

    /**
     * Gifts of qualifying securities (ss. 38(a.1), 89(1)(a), 110.1(1)(a)): $50,000.60 of gifted securities gains
     * alongside $100,000 active business income and $80,000 charitable donations gives 0% taxable capital gains (line
     * 895 = $50,001), zero AII/AAII and NERDTOH, no 25% taxable capital gain bump to Schedule 2's 75% limit ($75,000
     * deducted, $5,000 carried forward), and 100% of the exact gain ($50,000.60) added to the CDA.
     */
    @Test
    void giftedSecuritiesZeroInclusionFullCdaNoAiiNoNerdtoh() {
        var t2 = fileCorporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "activeBusinessIncome": 100000,
                  "donations": 80000,
                  "investmentIncome": {
                    "giftedSecuritiesCapitalGains": 50000.60
                  }
                }""");

        assertThat(t2.schedule6().otherProperties()).isEqualTo(Money.of(50_001));
        assertThat(t2.schedule6().capitalGainsOrLosses()).isEqualTo(Money.of(50_001));
        assertThat(t2.schedule6().giftedSecuritiesCapitalGains()).isEqualTo(Money.of(50_001));
        assertThat(t2.schedule6().totalCapitalLosses()).isEqualTo(Money.ZERO);
        assertThat(t2.schedule6().taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(t2.schedule1().gainOnDisposal()).isEqualTo(Money.of(50_001));
        assertThat(t2.schedule1().taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(t2.netIncome()).isEqualTo(Money.of(100_000));
        assertThat(t2.schedule2().netIncomeLimit()).isEqualTo(Money.of(75_000));
        assertThat(t2.schedule2().applied()).isEqualTo(Money.of(75_000));
        assertThat(t2.schedule2().closingBalance()).isEqualTo(Money.of(5_000));
        assertThat(t2.taxableIncome()).isEqualTo(Money.of(25_000));
        assertThat(t2.aggregateInvestmentIncome()).isEqualTo(Money.ZERO);
        assertThat(t2.adjustedAggregateInvestmentIncome()).isEqualTo(Money.ZERO);
        assertThat(t2.additions().nonEligibleRdtoh().partI()).isEqualTo(Money.ZERO);
        assertThat(t2.cdaNetGains()).isEqualTo(Money.of("50000.60"));
        assertThat(t2.additions().cda().capitalGains()).isEqualTo(Money.of("50000.60"));
        assertThat(FormPrecision.offPrecision(t2)).isEmpty();
    }

    /**
     * Explicit Schedule 6 parts cover ordinary capitalGains while giftedSecuritiesCapitalGains still adds to Part 4
     * and line 890 and comes off at line 895 before Q and R.
     */
    @Test
    void giftedSecuritiesCombinedWithSchedule6Parts() {
        var t2 = file("""
                {
                  "capitalGains": 1000,
                  "giftedSecuritiesCapitalGains": 5000.40,
                  "schedule6": {"shares": 1000}
                }""");

        assertThat(t2.schedule6().shares()).isEqualTo(Money.of(1_000));
        assertThat(t2.schedule6().otherProperties()).isEqualTo(Money.of(5_000));
        assertThat(t2.schedule6().capitalGainsOrLosses()).isEqualTo(Money.of(6_000));
        assertThat(t2.schedule6().giftedSecuritiesCapitalGains()).isEqualTo(Money.of(5_000));
        assertThat(t2.schedule6().taxableCapitalGains()).isEqualTo(Money.of(500));
        assertThat(t2.cdaNetGains()).isEqualTo(Money.of("5500.40"));
        assertThat(t2.adjustedAggregateInvestmentIncome()).isEqualTo(Money.of(500));
    }

    /**
     * A regular capital loss (or loss on gifted securities under s. 38(b)) alongside a qualifying gifted gain keeps
     * its allowable capital loss in full, while dated CdaDay gifted gains credit 100% mid-year before a subsequent
     * capital dividend.
     */
    @Test
    void giftedSecuritiesWithRegularCapitalLossAndMidYearDividend() {
        var t2 = fileCorporation("""
                {
                  "id": "holdco",
                  "name": "HoldCo",
                  "investmentIncome": {
                    "capitalGains": -10000,
                    "giftedSecuritiesCapitalGains": 20000
                  },
                  "dividendsPaid": {
                    "capital": 20000
                  },
                  "capitalDividendAccountDays": [
                    {"date": "2026-04-01", "giftedSecuritiesCapitalGains": 20000},
                    {"date": "2026-06-01", "capitalDividendsPaid": 20000},
                    {"date": "2026-08-01", "capitalGains": -10000}
                  ]
                }""");

        assertThat(t2.schedule6().otherProperties()).isEqualTo(Money.of(10_000));
        assertThat(t2.schedule6().capitalGainsOrLosses()).isEqualTo(Money.of(10_000));
        assertThat(t2.schedule6().giftedSecuritiesCapitalGains()).isEqualTo(Money.of(20_000));
        assertThat(t2.schedule6().totalCapitalLosses()).isEqualTo(Money.of(10_000));
        assertThat(t2.schedule6().taxableCapitalGains()).isEqualTo(Money.ZERO);
        assertThat(t2.netCapitalLoss()).isEqualTo(Money.of(5_000));
        assertThat(t2.partIIITax()).isEqualTo(Money.ZERO);
        assertThat(t2.excessCapitalDividends()).isEqualTo(Money.ZERO);
        assertThat(t2.cdaNetGains()).isEqualTo(Money.of(15_000));
        assertThat(t2.cdaBeforeDividends())
                .anySatisfy(day -> assertThat(day.balance()).isEqualTo(Money.of(20_000)));
        assertThat(FormPrecision.offPrecision(t2)).isEmpty();
    }

    /** Negative giftedSecuritiesCapitalGains on investmentIncome or capitalDividendAccountDays are refused. */
    @Test
    void negativeGiftedSecuritiesCapitalGainsAreRefused() {
        var negativeInvestment = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "holdco",
                      "investmentIncome": {"giftedSecuritiesCapitalGains": -0.01}
                    }
                  ]
                }""", CorporateTaxRequest.class);
        assertThatThrownBy(() -> normalizer.normalize(negativeInvestment)).isInstanceOf(InvalidRequestException.class);

        var negativeDay = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [
                    {
                      "id": "holdco",
                      "capitalDividendAccountDays": [{"date": "2026-04-01", "giftedSecuritiesCapitalGains": -1}]
                    }
                  ]
                }""", CorporateTaxRequest.class);
        assertThatThrownBy(() -> normalizer.normalize(negativeDay)).isInstanceOf(InvalidRequestException.class);
    }

    private CorporateTax file(String investmentIncome) {
        return fileCorporation("""
                {"id": "holdco", "name": "HoldCo", "investmentIncome": %s}""".formatted(investmentIncome));
    }

    private CorporateTax fileCorporation(String corporationJson) {
        var request = Json.mapper().readValue("""
                {
                  "year": 2026,
                  "corporations": [%s]
                }
                """.formatted(corporationJson), CorporateTaxRequest.class);
        return calculator
                .calculate(normalizer.normalize(request))
                .corporations()
                .get(CorporationId.of("holdco"));
    }
}
