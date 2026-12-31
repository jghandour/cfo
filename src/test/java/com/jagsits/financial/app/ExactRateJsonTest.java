package com.jagsits.financial.app;

import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Subdivision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.corporate.tax.Subsidiary;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator;
import com.jagsits.financial.estate.EstateIncomeTaxRequest;
import com.jagsits.financial.estate.ProbateCalculator;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.estate.PropertyAtDeathCalculator.PropertyAtDeathRequest;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.attribution.SpousalAttributionRequest;
import com.jagsits.financial.personal.tosi.TosiCalculator;
import com.jagsits.financial.personal.tosi.TosiRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import tools.jackson.databind.json.JsonMapper;

/**
 * Request fields holding a computed ratio (index rates, ownership shares, trust property shares, TOSI value shares)
 * serialize with all 16 {@link Rate} decimals via {@link Rate.Exact} so calculator requests survive JSON round-trip
 * identically, while plain {@link Rate} values in responses still write to 6 decimals.
 */
@SpringBootTest(classes = CfoApplication.class)
@AutoConfigureMockMvc
class ExactRateJsonTest implements WithAssertions {

    private static final Rate ONE_THIRD = Rate.of(BigDecimal.ONE.divide(BigDecimal.valueOf(3), Money.MC));

    @Autowired
    TosiCalculator tosiCalculator;

    @Autowired
    SpousalAttributionCalculator spousalAttributionCalculator;

    @Autowired
    EstateIncomeTaxCalculator estateIncomeTaxCalculator;

    @Autowired
    PropertyAtDeathCalculator propertyAtDeathCalculator;

    @Autowired
    ProbateCalculator probateCalculator;

    final JsonMapper json = Json.mapper();

    @Test
    void plainRateStillWritesToSixDecimals() {
        assertThat(json.writeValueAsString(ONE_THIRD)).isEqualTo("0.333333");
        assertThat(json.writeValueAsString(Rate.of("0.09999999"))).isEqualTo("0.1");
        assertThat(json.writeValueAsString(Rate.ZERO)).isEqualTo("0");
    }

    @Test
    void exactRateHandlesZeroNegativeAndLargeMagnitudes() {
        var request = InflationIndexRequest.builder()
                .base(Year.of(2026))
                .rate(Rate.of("-0.0"))
                .rates(Map.of(
                        Year.of(2027), Rate.ZERO,
                        Year.of(2028), Rate.of("10"),
                        Year.of(2029), Rate.of("-0.1234567890123456")))
                .build();
        String written = json.writeValueAsString(request);
        assertThat(written).contains("\"rate\":0");
        assertThat(written).contains("\"2027\":0");
        assertThat(written).contains("\"2028\":10");
        assertThat(written).contains("\"2029\":-0.1234567890123456");
        assertThat(json.readValue(written, InflationIndexRequest.class)).isEqualTo(request);
    }

    @Test
    void subsidiaryPayoutShareSurvivesJsonAtFullPrecision() {
        var sub = Subsidiary.builder()
                .corporationId(CorporationId.of("sub"))
                .payoutShare(Money.of("99999.99").shareOf(Money.of("1000000")))
                .build();
        var roundTripped = json.readValue(json.writeValueAsString(sub), Subsidiary.class);
        assertThat(roundTripped).isEqualTo(sub);
        assertThat(roundTripped.getPayoutShare()).isLessThan(Rate.of("0.1"));

        var third = sub.withPayoutShare(ONE_THIRD);
        assertThat(json.readValue(json.writeValueAsString(third), Subsidiary.class))
                .isEqualTo(third);
    }

    @Test
    void inflationIndexRequestSurvivesJsonAtFullPrecision() {
        var rates = Map.of(
                Year.of(2027), Rate.of("0.0234567890123456"),
                Year.of(2028), Rate.of("-0.0142857142857143"),
                Year.of(2029), Rate.of("0.0312345678912345"));
        var request = InflationIndexRequest.builder()
                .base(Year.of(2026))
                .rate(Rate.of("0.0211111111111111"))
                .rates(rates)
                .build();
        var roundTripped = json.readValue(json.writeValueAsString(request), InflationIndexRequest.class);
        assertThat(roundTripped).isEqualTo(request);
        assertThat(roundTripped.index().between(Year.of(2026), Year.of(2070)))
                .isEqualTo(request.index().between(Year.of(2026), Year.of(2070)));
    }

    @Test
    void tosiShareholderBelowTenPercentDoesNotFlipAcrossJson() {
        var alex = PersonId.of("alex");
        var sam = PersonId.of("sam");
        var opco = CorporationId.of("opco");
        // $99,999.99 / $1,000,000 = 0.09999999 (< 10%): at 6 decimals this would round to 0.1 and flip TOSI on.
        Rate justUnderTenPercent = Money.of("99999.99").shareOf(Money.of("1000000"));
        var request = TosiRequest.builder()
                .year(Year.of(2026))
                .individual(TosiRequest.Individual.builder()
                        .id(alex)
                        .birthDate(LocalDate.parse("1990-01-01"))
                        .sourceIndividuals(List.of(sam))
                        .holdings(List.of(TosiRequest.Holding.builder()
                                .corporationId(opco)
                                .averageWeeklyHours(BigDecimal.ZERO)
                                .priorYearsActivelyEngaged(0)
                                .votes(Rate.ZERO)
                                .value(Rate.ZERO)
                                .build()))
                        .build())
                .corporations(List.of(TosiRequest.Corporation.builder()
                        .id(opco)
                        .carriesOnBusiness(true)
                        .shareholders(List.of(TosiRequest.Shareholder.builder()
                                .personId(sam)
                                .value(justUnderTenPercent)
                                .build()))
                        .build()))
                .dividends(List.of(TosiRequest.Dividend.builder()
                        .corporationId(opco)
                        .receivedOn(LocalDate.parse("2026-06-01"))
                        .taxableAmount(Money.of(11500))
                        .build()))
                .build();
        var roundTripped = json.readValue(json.writeValueAsString(request), TosiRequest.class);
        assertThat(roundTripped).isEqualTo(request);
        var direct = tosiCalculator.calculate(request);
        var fromJson = tosiCalculator.calculate(roundTripped);
        assertThat(direct.splitIncome()).isEqualTo(Money.ZERO);
        assertThat(fromJson.splitIncome()).isEqualTo(Money.ZERO);
    }

    @Test
    void spousalAttributionFromPropertyShareSurvivesJson() {
        var request = SpousalAttributionRequest.builder()
                .year(Year.of(2026))
                .trust(SpousalAttributionRequest.ThroughTrust.builder()
                        .lentOrTransferredProperty(List.of(SpousalAttributionRequest.Contributed.builder()
                                .property("holdings")
                                .mayRevert(true)
                                .incomesOrLosses(List.of(SpousalAttributionRequest.IncomeOrLoss.builder()
                                        .name("interest")
                                        .amount(Money.of(3_000_000))
                                        .fromPropertyShare(ONE_THIRD)
                                        .personExistsAndResident(true)
                                        .build()))
                                .build()))
                        .build())
                .build();
        var roundTripped = json.readValue(json.writeValueAsString(request), SpousalAttributionRequest.class);
        assertThat(roundTripped).isEqualTo(request);
        var direct = spousalAttributionCalculator.calculate(request);
        var fromJson = spousalAttributionCalculator.calculate(roundTripped);
        assertThat(fromJson.lentOrTransferredProperty()
                        .get("holdings")
                        .deemedIncomeOfThePerson()
                        .get("interest"))
                .isEqualTo(Money.of(1_000_000))
                .isEqualTo(direct.lentOrTransferredProperty()
                        .get("holdings")
                        .deemedIncomeOfThePerson()
                        .get("interest"));
    }

    @Test
    void estateIncomeTaxContributionShareSurvivesJson() {
        var request = EstateIncomeTaxRequest.builder()
                .year(Year.of(2026))
                .province(Province.ON)
                .trustType(EstateIncomeTaxRequest.TrustType.INTER_VIVOS_TRUST)
                .trustCreated(LocalDate.parse("2005-06-01"))
                .holdings(List.of(EstateIncomeTaxRequest.Holding.builder()
                        .name("portfolio")
                        .costAmount(Money.of(1_000_000))
                        .fairMarketValue(Money.of(4_000_000))
                        .contributions(List.of(EstateIncomeTaxRequest.Contribution.builder()
                                .name("alex")
                                .share(ONE_THIRD)
                                .build()))
                        .build()))
                .build();
        var roundTripped = json.readValue(json.writeValueAsString(request), EstateIncomeTaxRequest.class);
        assertThat(roundTripped).isEqualTo(request);
        var direct = estateIncomeTaxCalculator.calculate(request);
        var fromJson = estateIncomeTaxCalculator.calculate(roundTripped);
        assertThat(fromJson.deemedDisposition().attributedGains().getFirst().amount())
                .isEqualTo(Money.of(1_000_000))
                .isEqualTo(
                        direct.deemedDisposition().attributedGains().getFirst().amount());
    }

    @Test
    void propertyAtDeathAndProbateOneThirdShareSurviveJson() {
        var deathRequest = PropertyAtDeathRequest.builder()
                .dateOfDeath(LocalDate.parse("2026-06-01"))
                .properties(List.of(PropertyAtDeathCalculator.Property.builder()
                        .id("cottage")
                        .type(PropertyAtDeathCalculator.Type.CAPITAL_PROPERTY)
                        .fairMarketValue(Money.of(3_000_000))
                        .adjustedCostBase(Money.of(300_000))
                        .deceasedShare(ONE_THIRD)
                        .build()))
                .build();
        var deathRoundTripped = json.readValue(json.writeValueAsString(deathRequest), PropertyAtDeathRequest.class);
        assertThat(deathRoundTripped).isEqualTo(deathRequest);
        assertThat(propertyAtDeathCalculator
                        .calculate(deathRoundTripped)
                        .properties()
                        .getFirst()
                        .capitalGain())
                .isEqualTo(Money.of(900_000))
                .isEqualTo(propertyAtDeathCalculator
                        .calculate(deathRequest)
                        .properties()
                        .getFirst()
                        .capitalGain());

        var probateRequest = ProbateRequest.builder()
                .province(Province.ON)
                .assets(List.of(ProbateRequest.RealEstate.builder()
                        .name("cottage")
                        .provinceOrState(Subdivision.CA_ON)
                        .fairMarketValue(Money.of(3_000_000))
                        .ownerShare(ONE_THIRD)
                        .build()))
                .build();
        var probateRoundTripped = json.readValue(json.writeValueAsString(probateRequest), ProbateRequest.class);
        assertThat(probateRoundTripped).isEqualTo(probateRequest);
        assertThat(probateCalculator.calculate(probateRoundTripped).valueOfEstate())
                .isEqualTo(Money.of(1_000_000))
                .isEqualTo(probateCalculator.calculate(probateRequest).valueOfEstate());
    }
}
