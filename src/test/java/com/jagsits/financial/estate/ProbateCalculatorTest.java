package com.jagsits.financial.estate;

import static com.jagsits.financial.estate.ProbateTestUtils.CALCULATOR;
import static com.jagsits.financial.estate.ProbateTestUtils.NORMALIZER;
import static com.jagsits.financial.estate.ProbateTestUtils.ONTARIO;
import static com.jagsits.financial.estate.ProbateTestUtils.calculate;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Subdivision;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.estate.ProbateCalculator.Probate;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.BankAccount;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.Investment;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.OtherAsset;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.RealEstate;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest.VehicleOrVessel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Pure JUnit unit, boundary, rounding, and validation tests for {@link DefaultProbateCalculator} and
 * {@link OntarioEstateAdministrationTax} (zero Spring).
 */
class ProbateCalculatorTest implements WithAssertions {

    @ParameterizedTest
    @CsvSource({
        "0.00, 0.00, 0.00",
        "49999.99, 0.00, 50000.00",
        "50000.00, 0.00, 50000.00",
        "50000.01, 15.00, 51000.00",
        "51000.00, 15.00, 51000.00",
        "51000.01, 30.00, 52000.00",
        "240000.00, 2850.00, 240000.00",
        "1000000.00, 14250.00, 1000000.00"
    })
    void ontarioThresholdAndCeilingPerThousand(String value, String expectedTax, String expectedRounded) {
        Probate result = calculate(ProbateRequest.builder()
                .province(Province.ON)
                .assets(List.of(BankAccount.builder()
                        .balance(Money.of(new BigDecimal(value)))
                        .build()))
                .build());
        assertThat(result.valueOfEstate()).isEqualTo(Money.of(new BigDecimal(value)));
        assertThat(result.tax()).isEqualTo(Money.of(new BigDecimal(expectedTax)));
        assertThat(result.singleWillTax()).isEqualTo(Money.of(new BigDecimal(expectedTax)));
        assertThat(result.dualWillSaving()).isEqualTo(Money.ZERO);
        var eir = (OntarioEstateInformationReturn) result.provincial();
        assertThat(eir.roundedEstateAssets()).isEqualTo(Money.of(new BigDecimal(expectedRounded)));
        assertThat(eir.taxOverExemption()).isEqualTo(Money.of(new BigDecimal(expectedTax)));
        assertThat(eir.taxPayable()).isEqualTo(Money.of(new BigDecimal(expectedTax)));
    }

    @Test
    void allFiveAssetKindsOwnerShareAndDollarRoundingOnReturn() {
        Probate result = calculate(ProbateRequest.builder()
                .province(Province.ON)
                .assets(List.of(
                        RealEstate.builder()
                                .fairMarketValue(Money.of(new BigDecimal("400000.40")))
                                .encumbrances(Money.of(new BigDecimal("100000.00")))
                                .ownerShare(Rate.of("0.5"))
                                .build(),
                        BankAccount.builder()
                                .balance(Money.of(new BigDecimal("20000.60")))
                                .build(),
                        Investment.builder()
                                .fairMarketValue(Money.of(new BigDecimal("30000.49")))
                                .build(),
                        VehicleOrVessel.builder()
                                .fairMarketValue(Money.of(new BigDecimal("15000.50")))
                                .build(),
                        OtherAsset.builder()
                                .fairMarketValue(Money.of(new BigDecimal("5000.10")))
                                .build()))
                .build());
        // Real estate net: 400,000.40 * 0.5 - 100,000 = 100,000.20 (in dollars: 100,000)
        // Bank: 20,000.60 (in dollars: 20,001)
        // Investment: 30,000.49 (in dollars: 30,000)
        // Vehicle: 15,000.50 (in dollars: 15,001)
        // Other: 5,000.10 (in dollars: 5,000)
        // Exact total: 170,001.89 -> rounded up to 171,000 -> over 50k = 121,000 -> tax = 1,815.00
        assertThat(result.valueOfEstate()).isEqualTo(Money.of(new BigDecimal("170001.89")));
        assertThat(result.tax()).isEqualTo(Money.of(1_815));
        var eir = (OntarioEstateInformationReturn) result.provincial();
        assertThat(eir.realEstate()).isEqualTo(Money.of(100_000));
        assertThat(eir.bankAccounts()).isEqualTo(Money.of(20_001));
        assertThat(eir.investments()).isEqualTo(Money.of(30_000));
        assertThat(eir.vehiclesAndVessels()).isEqualTo(Money.of(15_001));
        assertThat(eir.otherAssets()).isEqualTo(Money.of(5_000));
        assertThat(eir.totalEstateAssets()).isEqualTo(Money.of(170_002));
        assertThat(eir.roundedEstateAssets()).isEqualTo(Money.of(171_000));
    }

    @Test
    void underwaterRealEstateReducesOtherEstateAssets() {
        Probate result = calculate(ProbateRequest.builder()
                .province(Province.ON)
                .assets(List.of(
                        RealEstate.builder()
                                .fairMarketValue(Money.of(100_000))
                                .encumbrances(Money.of(150_000))
                                .build(),
                        BankAccount.builder().balance(Money.of(120_000)).build()))
                .build());
        // Net estate: -50,000 + 120,000 = 70,000 -> 20,000 over 50,000 -> $300 tax
        assertThat(result.valueOfEstate()).isEqualTo(Money.of(70_000));
        assertThat(result.tax()).isEqualTo(Money.of(300));
        var eir = (OntarioEstateInformationReturn) result.provincial();
        assertThat(eir.realEstate()).isEqualTo(Money.of(-50_000));
        assertThat(eir.totalEstateAssets()).isEqualTo(Money.of(70_000));
    }

    @Test
    void dualWillsOutsideEstateAndOutOfProvinceRealEstate() {
        Probate result = calculate(ProbateRequest.builder()
                .province(Province.ON)
                .assets(List.of(
                        BankAccount.builder()
                                .balance(Money.of(100_000))
                                .passesBy(PassesBy.PRIMARY_WILL)
                                .build(),
                        OtherAsset.builder()
                                .fairMarketValue(Money.of(500_000))
                                .passesBy(PassesBy.SECONDARY_WILL)
                                .build(),
                        Investment.builder()
                                .fairMarketValue(Money.of(200_000))
                                .passesBy(PassesBy.OUTSIDE_ESTATE)
                                .build(),
                        RealEstate.builder()
                                .fairMarketValue(Money.of(300_000))
                                .provinceOrState(Subdivision.CA_BC)
                                .passesBy(PassesBy.PRIMARY_WILL)
                                .build(),
                        RealEstate.builder()
                                .fairMarketValue(Money.of(400_000))
                                .provinceOrState(Subdivision.US_FL)
                                .passesBy(PassesBy.OUTSIDE_ESTATE)
                                .build(),
                        RealEstate.builder()
                                .fairMarketValue(Money.of(100_000))
                                .provinceOrState(Subdivision.CA_ON)
                                .passesBy(PassesBy.PRIMARY_WILL)
                                .build()))
                .build());

        assertThat(result.valueOfEstate()).isEqualTo(Money.of(200_000));
        assertThat(result.secondaryWillValue()).isEqualTo(Money.of(500_000));
        assertThat(result.outsideEstateValue()).isEqualTo(Money.of(600_000));
        assertThat(result.realEstateOutsideProvince()).isEqualTo(Money.of(300_000));
        // Primary only: 200k -> 150k * 15/1000 = 2,250
        // Single will (primary + secondary): 700k -> 650k * 15/1000 = 9,750
        assertThat(result.tax()).isEqualTo(Money.of(2_250));
        assertThat(result.singleWillTax()).isEqualTo(Money.of(9_750));
        assertThat(result.dualWillSaving()).isEqualTo(Money.of(7_500));
    }

    @Test
    void depositRefundAndDueDateRollingOffWeekendOrHoliday() {
        // Issued 2026-01-04 -> +180 days = 2026-07-03 (Friday, Ministry open)
        Probate weekday = calculate(ProbateRequest.builder()
                .province(Province.ON)
                .probateApplied(LocalDate.parse("2025-12-15"))
                .probateGranted(LocalDate.parse("2026-01-04"))
                .deposit(Money.of(1_000))
                .assets(List.of(BankAccount.builder().balance(Money.of(100_000)).build()))
                .build());
        assertThat(weekday.deposited()).isEqualTo(LocalDate.parse("2025-12-15"));
        var weekdayEir = (OntarioEstateInformationReturn) weekday.provincial();
        assertThat(weekdayEir.deposit()).isEqualTo(Money.of(1_000));
        assertThat(weekdayEir.netTaxOwing()).isEqualTo(Money.of(-250)); // 750 tax - 1000 deposit
        assertThat(weekdayEir.findReturnDue()).isPresent();
        assertThat(weekdayEir.findReturnDue().get().dueDate()).isEqualTo(LocalDate.parse("2026-07-03"));
        assertThat(weekdayEir.findReturnDue().get().paymentDate()).isEqualTo(LocalDate.parse("2026-07-03"));
        assertThat(weekday.engine().tables()).hasSizeGreaterThan(1);

        // Issued 2026-01-05 -> +180 days = 2026-07-04 (Saturday -> rolls to Monday 2026-07-06)
        Probate weekend = calculate(ProbateRequest.builder()
                .province(Province.ON)
                .probateGranted(LocalDate.parse("2026-01-05"))
                .assets(List.of(BankAccount.builder().balance(Money.of(100_000)).build()))
                .build());
        assertThat(weekend.deposited()).isNull();
        assertThat(weekend.provincial().findReturnDue().orElseThrow().dueDate())
                .isEqualTo(LocalDate.parse("2026-07-04"));
        assertThat(weekend.provincial().findReturnDue().orElseThrow().paymentDate())
                .isEqualTo(LocalDate.parse("2026-07-06"));
    }

    @Test
    void tablesUsedAndNonAvoidingProvinceSecondaryWillPath() {
        assertThat(CALCULATOR.tablesUsed(Year.of(2026)).read()).isNotEmpty();

        ProvincialProbate probatesSecondary = new ProvincialProbate() {
            @Override
            public Province province() {
                return ONTARIO.province();
            }

            @Override
            public com.jagsits.financial.common.reference.TablesUsed tablesUsed() {
                return ONTARIO.tablesUsed();
            }

            @Override
            public com.jagsits.financial.common.reference.TablesUsed datesTablesUsed() {
                return ONTARIO.datesTablesUsed();
            }

            @Override
            public Money value(ProbateRequest.Asset asset) {
                return ONTARIO.value(asset);
            }

            @Override
            public Money tax(Money valueOfEstate) {
                return ONTARIO.tax(valueOfEstate);
            }

            @Override
            public boolean reaches(ProbateRequest.Asset asset) {
                return ONTARIO.reaches(asset);
            }

            @Override
            public LocalDate paidOn(LocalDate applied) {
                return ONTARIO.paidOn(applied);
            }

            @Override
            public boolean secondaryWillAvoidsProbate() {
                return false;
            }

            @Override
            public Probate.ProvincialReturn estateReturn(
                    List<ProbateRequest.Asset> assets, Money tax, Money deposit, LocalDate issued) {
                return ONTARIO.estateReturn(assets, tax, deposit, issued);
            }
        };
        var calc = new DefaultProbateCalculator(
                ByProvince.of(List.of(probatesSecondary), ProvincialProbate::province), "test");
        Probate res = calc.calculate(ProbateRequest.builder()
                .province(Province.ON)
                .assets(List.of(OtherAsset.builder()
                        .fairMarketValue(Money.of(100_000))
                        .passesBy(PassesBy.SECONDARY_WILL)
                        .build()))
                .build());
        assertThat(res.valueOfEstate()).isEqualTo(Money.of(100_000));
        assertThat(res.secondaryWillValue()).isEqualTo(Money.ZERO);
        assertThat(res.tax()).isEqualTo(Money.of(750));
        assertThat(res.dualWillSaving()).isEqualTo(Money.ZERO);
    }

    @Test
    void rejectsProbateGrantedBeforeApplication() {
        ProbateRequest invalid = ProbateRequest.builder()
                .province(Province.ON)
                .probateApplied(LocalDate.parse("2026-05-10"))
                .probateGranted(LocalDate.parse("2026-05-09"))
                .assets(List.of(BankAccount.builder().balance(Money.of(100_000)).build()))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(invalid))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .containsExactly(new ValidationError(
                                        "probateGranted",
                                        "must be on or after probateApplied: probate is granted on an application")));

        // Same-day application and issuance is valid, as is application without issuance
        ProbateRequest sameDay = invalid.toBuilder()
                .probateGranted(LocalDate.parse("2026-05-10"))
                .build();
        assertThatCode(() -> NORMALIZER.normalize(sameDay)).doesNotThrowAnyException();

        ProbateRequest appliedOnly = invalid.toBuilder().probateGranted(null).build();
        assertThatCode(() -> NORMALIZER.normalize(appliedOnly)).doesNotThrowAnyException();

        // Asset and deposit field constraints
        ProbateRequest invalidFields = ProbateRequest.builder()
                .assets(List.of(
                        Investment.builder()
                                .name("Investments")
                                .fairMarketValue(Money.of(-1))
                                .build(),
                        RealEstate.builder()
                                .name("Cottage")
                                .encumbrances(Money.of(-5))
                                .build(),
                        BankAccount.builder()
                                .name("Joint savings")
                                .balance(Money.of(1_000))
                                .ownerShare(Rate.ZERO)
                                .build(),
                        OtherAsset.builder()
                                .name("Art")
                                .fairMarketValue(Money.of(1_000))
                                .ownerShare(Rate.of("1.5"))
                                .build()))
                .deposit(Money.of(-1))
                .build();
        assertThatThrownBy(() -> NORMALIZER.normalize(invalidFields))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        ex -> assertThat(ex.getErrors())
                                .containsExactlyInAnyOrder(
                                        new ValidationError("assets[3].ownerShare", "must be less than or equal to 1"),
                                        new ValidationError("assets[1].fairMarketValue", "must not be null"),
                                        new ValidationError("assets[2].ownerShare", "must be greater than 0"),
                                        new ValidationError(
                                                "assets[1].encumbrances", "must be greater than or equal to 0"),
                                        new ValidationError("deposit", "must be greater than or equal to 0"),
                                        new ValidationError(
                                                "assets[0].fairMarketValue", "must be greater than or equal to 0")));
    }

    /** What a year's projection reads of it before any estate is asked: the province's tables, the undated request's. */
    @Test
    void aYearsTablesAreTheProvincesTables() {
        Probate undated = calculate(ProbateRequest.builder()
                .province(Province.ON)
                .assets(List.of(BankAccount.builder().balance(Money.of(100_000)).build()))
                .build());

        // Its own calculator: the tables are kept by year once read.
        var calculator =
                new DefaultProbateCalculator(ByProvince.of(List.of(ONTARIO), ProvincialProbate::province), "test");
        assertThat(calculator.tablesUsed(Year.of(2026)))
                .isEqualTo(undated.engine().tablesUsed());
        assertThat(undated.engine().tables()).isNotEmpty();
    }

    /** A plan's real dollars: every amount of the result and of the province's return divided, its dates kept. */
    @Test
    void deflatesEveryAmountAndKeepsItsDates() {
        Probate nominal = calculate(ProbateRequest.builder()
                        .province(Province.ON)
                        .probateApplied(LocalDate.parse("2025-12-15"))
                        .probateGranted(LocalDate.parse("2026-01-04"))
                        .deposit(Money.of(1_000))
                        .assets(List.of(
                                RealEstate.builder()
                                        .fairMarketValue(Money.of(400_000))
                                        .build(),
                                RealEstate.builder()
                                        .fairMarketValue(Money.of(300_000))
                                        .provinceOrState(Subdivision.CA_BC)
                                        .build(),
                                BankAccount.builder().balance(Money.of(100_000)).build(),
                                Investment.builder()
                                        .fairMarketValue(Money.of(60_000))
                                        .build(),
                                VehicleOrVessel.builder()
                                        .fairMarketValue(Money.of(20_000))
                                        .build(),
                                OtherAsset.builder()
                                        .fairMarketValue(Money.of(10_000))
                                        .build(),
                                OtherAsset.builder()
                                        .fairMarketValue(Money.of(500_000))
                                        .passesBy(PassesBy.SECONDARY_WILL)
                                        .build(),
                                Investment.builder()
                                        .fairMarketValue(Money.of(200_000))
                                        .passesBy(PassesBy.OUTSIDE_ESTATE)
                                        .build()))
                        .build())
                .withAmountsTaken(List.of(Warning.builder()
                        .code("TAKEN")
                        .about(List.of())
                        .amount(Money.of(50))
                        .message("an amount taken")
                        .build()));

        Probate real = nominal.deflate(Factor.of(2));

        assertThat(real.valueOfEstate()).isEqualTo(Money.of(295_000));
        assertThat(real.secondaryWillValue()).isEqualTo(Money.of(250_000));
        assertThat(real.outsideEstateValue()).isEqualTo(Money.of(100_000));
        assertThat(real.realEstateOutsideProvince()).isEqualTo(Money.of(150_000));
        // 590,000 over 50,000 at $15 a $1,000 is 8,100; with the secondary will's 500,000, 15,600.
        assertThat(real.tax()).isEqualTo(Money.of(4_050));
        assertThat(real.singleWillTax()).isEqualTo(Money.of(7_800));
        assertThat(real.dualWillSaving()).isEqualTo(Money.of(3_750));
        assertThat(real.warnings()).extracting(Warning::amount).containsExactly(Money.of(25));
        assertThat(real.deposited()).isEqualTo(nominal.deposited());
        assertThat(real.engine()).isEqualTo(nominal.engine());
        var realReturn = (OntarioEstateInformationReturn) real.provincial();
        assertThat(realReturn.realEstate()).isEqualTo(Money.of(200_000));
        assertThat(realReturn.bankAccounts()).isEqualTo(Money.of(50_000));
        assertThat(realReturn.investments()).isEqualTo(Money.of(30_000));
        assertThat(realReturn.vehiclesAndVessels()).isEqualTo(Money.of(10_000));
        assertThat(realReturn.otherAssets()).isEqualTo(Money.of(5_000));
        assertThat(realReturn.totalEstateAssets()).isEqualTo(Money.of(295_000));
        assertThat(realReturn.roundedEstateAssets()).isEqualTo(Money.of(295_000));
        assertThat(realReturn.taxOverExemption()).isEqualTo(Money.of(4_050));
        assertThat(realReturn.taxPayable()).isEqualTo(Money.of(4_050));
        assertThat(realReturn.deposit()).isEqualTo(Money.of(500));
        assertThat(realReturn.netTaxOwing()).isEqualTo(Money.of(3_550));
        assertThat(realReturn.findReturnDue())
                .isEqualTo(nominal.provincial().findReturnDue())
                .isPresent();
    }
}
