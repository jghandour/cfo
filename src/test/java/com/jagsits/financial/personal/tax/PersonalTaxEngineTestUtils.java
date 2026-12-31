package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.TimeLimitsTestUtils;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceDataTestUtils;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import com.jagsits.financial.payroll.ContributionTables;
import com.jagsits.financial.payroll.ContributionTablesTestUtils;
import com.jagsits.financial.payroll.PayrollDeductionCalculator;
import com.jagsits.financial.payroll.ReturnTax;
import com.jagsits.financial.personal.benefit.cpp.CppTestUtils;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Test factory for the personal tax engine, its rules and the tax payments without Spring, as {@link TaxBeanConfig}
 * and {@link OntarioTaxBeanConfig} wire them: what a calculator of another package that files a return takes (the
 * estate's T3).
 */
public final class PersonalTaxEngineTestUtils {

    private static final ReferenceData REFERENCE = ReferenceDataTestUtils.of();
    private static final TaxBeanConfig CONFIG = new TaxBeanConfig();
    private static final OntarioTaxBeanConfig ONTARIO = new OntarioTaxBeanConfig();

    private static final IndexedByYear<TaxTables.Federal> FEDERAL = CONFIG.federalTaxTables(REFERENCE);
    private static final IndexedByYear<OntarioTaxTables> ONTARIO_TABLES = ONTARIO.ontarioTaxTables(REFERENCE, FEDERAL);
    private static final ByProvince<ProvincialTax> PROVINCIAL_TAXES =
            ByProvince.of(List.of(ONTARIO.ontarioTax(ONTARIO_TABLES)), ProvincialTax::province);
    private static final ByProvince<ProvincialTrustTax> PROVINCIAL_TRUST_TAXES =
            ByProvince.of(List.of(ONTARIO.ontarioTrustTax(ONTARIO_TABLES)), ProvincialTrustTax::province);
    private static final PensionSplitSearch PENSION_SPLIT_SEARCH = CONFIG.pensionSplitSearch();
    private static final TaxPayments TAX_PAYMENTS = CONFIG.taxPayments(REFERENCE, TimeLimitsTestUtils.of());
    private static final PersonalTaxRules RULES = CONFIG.personalTaxRules(FEDERAL, PROVINCIAL_TAXES);
    private static final PayrollDeductionCalculator PAYROLL_DEDUCTIONS = ContributionTablesTestUtils.deductions();
    private static final PersonalTaxEngine TAX_ENGINE =
            CONFIG.taxEngine(FEDERAL, PROVINCIAL_TAXES, PROVINCIAL_TRUST_TAXES, PENSION_SPLIT_SEARCH, TAX_PAYMENTS);
    private static final ReturnTax RETURN_TAX = CONFIG.returnTax(TAX_ENGINE);

    private static final ZoneId TORONTO = ZoneId.of("America/Toronto");

    private static final ContributionTables TABLES = ContributionTablesTestUtils.of();

    private static final PersonalTaxCalculator CALCULATOR = CONFIG.personalTaxCalculator(
            FEDERAL,
            PROVINCIAL_TAXES,
            PROVINCIAL_TRUST_TAXES,
            PENSION_SPLIT_SEARCH,
            RULES,
            PAYROLL_DEDUCTIONS,
            TAX_PAYMENTS,
            "test");

    private static final Map<Class<? extends ConstraintValidator<?, ?>>, Supplier<? extends ConstraintValidator<?, ?>>>
            VALIDATORS = Map.of(
                    CppElectedAtAge.Validator.class,
                    () -> new CppElectedAtAge.Validator(TABLES),
                    CppMonthsKnown.Validator.class,
                    () -> new CppMonthsKnown.Validator(TABLES),
                    CppPensionFromEarliestAge.Validator.class,
                    () -> new CppPensionFromEarliestAge.Validator(CppTestUtils.RULES),
                    CppRevokedAfterElection.Validator.class,
                    () -> new CppRevokedAfterElection.Validator(TABLES),
                    ParentsAreAdults.Validator.class,
                    () -> new ParentsAreAdults.Validator(RULES),
                    ShareableApart.Validator.class,
                    () -> new ShareableApart.Validator(RULES));

    private static final Validator VALIDATOR = ValidatorTestUtils.of(VALIDATORS, CALCULATOR);

    private static final PersonalTaxNormalizer NORMALIZER = CONFIG.personalTaxNormalizer(
            VALIDATOR,
            Clock.fixed(LocalDate.parse("2026-10-30").atStartOfDay(TORONTO).toInstant(), TORONTO));

    private PersonalTaxEngineTestUtils() {}

    public static TaxPayments taxPayments() {
        return TAX_PAYMENTS;
    }

    public static PersonalTaxEngine taxEngine() {
        return TAX_ENGINE;
    }

    public static PersonalTaxRules rules() {
        return RULES;
    }

    public static IndexedByYear<TaxTables.Federal> federalTables() {
        return FEDERAL;
    }

    public static ByProvince<ProvincialTax> provincialTaxes() {
        return PROVINCIAL_TAXES;
    }

    public static ByProvince<ProvincialTrustTax> provincialTrustTaxes() {
        return PROVINCIAL_TRUST_TAXES;
    }

    public static PensionSplitSearch pensionSplitSearch() {
        return PENSION_SPLIT_SEARCH;
    }

    public static ReturnTax returnTax() {
        return RETURN_TAX;
    }

    public static PayrollDeductionCalculator payrollDeductionCalculator() {
        return PAYROLL_DEDUCTIONS;
    }

    public static Validator validator() {
        return VALIDATOR;
    }

    /** The calculator over its own engines, as {@link TaxBeanConfig#personalTaxCalculator} wires it. */
    public static PersonalTaxCalculator calculator() {
        return CALCULATOR;
    }

    /** The request's normalizer, its tests' clock October 30, 2026 in Toronto as every test context's is. */
    public static PersonalTaxNormalizer normalizer() {
        return NORMALIZER;
    }

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    public static PersonalTaxResponse calculate(PersonalTaxRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    public static PersonalTax tax(PersonalTaxResponse response, PersonId id) {
        return getRequired(response.people(), id).tax();
    }

    public static PersonalTaxRequest withPeople(
            PersonalTaxRequest request, UnaryOperator<PersonalTaxRequest.Taxpayer> change) {
        return request.toBuilder()
                .people(request.getPeople().stream().map(change).toList())
                .build();
    }

    /** The custom constraint validators that {@link PersonalTaxRequest} needs when validated without Spring. */
    public static Map<Class<? extends ConstraintValidator<?, ?>>, Supplier<? extends ConstraintValidator<?, ?>>>
            validators() {
        return VALIDATORS;
    }
}
