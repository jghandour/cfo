package com.jagsits.financial.planning.projection;

import static com.jagsits.financial.common.Jurisdiction.FEDERAL;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.PROJECTION_GUIDELINES;

import com.jagsits.financial.capital.CapitalPropertyBeanConfig;
import com.jagsits.financial.capital.CapitalPropertyCalculator;
import com.jagsits.financial.capital.CapitalPropertyRules;
import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.CommonBeanConfig;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.reference.PublishedYears;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Undated;
import com.jagsits.financial.corporate.association.AssociationCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.estate.EstateBeanConfig;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator;
import com.jagsits.financial.estate.ProbateCalculator;
import com.jagsits.financial.estate.PropertyAtDeathCalculator;
import com.jagsits.financial.estate.PropertyAtDeathRules;
import com.jagsits.financial.estate.ProvincialSuccession;
import com.jagsits.financial.estate.ProvincialTrustees;
import com.jagsits.financial.estate.SharesAtDeathCalculator;
import com.jagsits.financial.hst.HstBeanConfig;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.payroll.PayrollBeanConfig;
import com.jagsits.financial.payroll.PayrollCalculator;
import com.jagsits.financial.personal.attribution.CorporateAttributionRules;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.benefit.child.ChildBenefitBeanConfig;
import com.jagsits.financial.personal.benefit.child.ChildBenefitCalculator;
import com.jagsits.financial.personal.benefit.child.ChildBenefitRules;
import com.jagsits.financial.personal.benefit.cpp.CppPensionTables;
import com.jagsits.financial.personal.benefit.cpp.CppRules;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditBeanConfig;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator;
import com.jagsits.financial.personal.benefit.oas.OasCalculator;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.shareholder.ShareholderDebtCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxEngine;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.TaxBeanConfig;
import com.jagsits.financial.planning.account.AccountNormalizer;
import com.jagsits.financial.planning.account.SharedAccountBeanConfig;
import com.jagsits.financial.planning.budget.BudgetBeanConfig;
import com.jagsits.financial.planning.budget.BudgetNormalizer;
import com.jagsits.financial.planning.budget.BudgetProjector;
import com.jagsits.financial.planning.common.AmountTables;
import com.jagsits.financial.planning.corporation.model.CorporateModelBeanConfig;
import com.jagsits.financial.planning.corporation.model.CorporationNormalizer;
import com.jagsits.financial.planning.corporation.projector.CorporateProjector;
import com.jagsits.financial.planning.corporation.projector.CorporateProjectorBeanConfig;
import com.jagsits.financial.planning.debt.DebtBeanConfig;
import com.jagsits.financial.planning.debt.DebtProjector;
import com.jagsits.financial.planning.household.account.AccountBeanConfig;
import com.jagsits.financial.planning.household.account.AccountConversions;
import com.jagsits.financial.planning.household.account.HouseholdAccountsNormalizer;
import com.jagsits.financial.planning.household.business.BusinessBeanConfig;
import com.jagsits.financial.planning.household.business.BusinessNormalizer;
import com.jagsits.financial.planning.household.drawdown.DrawdownBeanConfig;
import com.jagsits.financial.planning.household.drawdown.DrawdownNormalizer;
import com.jagsits.financial.planning.household.drawdown.DrawdownPlanner;
import com.jagsits.financial.planning.household.income.IncomeBeanConfig;
import com.jagsits.financial.planning.household.income.IncomeNormalizer;
import com.jagsits.financial.planning.household.income.IncomeProjector;
import com.jagsits.financial.planning.household.projector.AccountProjector;
import com.jagsits.financial.planning.household.projector.HouseholdBeanConfig;
import com.jagsits.financial.planning.household.projector.ProvincialResidenceMapping;
import com.jagsits.financial.planning.insurance.InsuranceBeanConfig;
import com.jagsits.financial.planning.insurance.LifeInsuranceNormalizer;
import com.jagsits.financial.planning.insurance.LifeInsuranceProjector;
import com.jagsits.financial.planning.person.PersonBeanConfig;
import com.jagsits.financial.planning.person.RelationshipNormalizer;
import com.jagsits.financial.planning.person.TaxpayerNormalizer;
import com.jagsits.financial.planning.projection.trust.TrustBeanConfig;
import com.jagsits.financial.planning.projection.trust.TrustProjector;
import com.jagsits.financial.planning.property.PropertyBeanConfig;
import com.jagsits.financial.planning.property.PropertyNormalizer;
import com.jagsits.financial.planning.property.PropertyProjector;
import com.jagsits.financial.planning.shareholder.ShareholderBeanConfig;
import com.jagsits.financial.planning.shareholder.Tosi;
import com.jagsits.financial.realty.LandTransferTaxCalculator;
import com.jagsits.financial.realty.RealPropertyCalculator;
import com.jagsits.financial.realty.RealtyBeanConfig;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.time.Clock;
import java.util.List;
import org.hibernate.validator.HibernateValidatorFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.AsyncTaskExecutor;

@Configuration(proxyBeanMethods = false)
@Import({
    CommonBeanConfig.class,
    PayrollBeanConfig.class,
    BudgetBeanConfig.class,
    BusinessBeanConfig.class,
    IncomeBeanConfig.class,
    TaxBeanConfig.class,
    AccountBeanConfig.class,
    HouseholdBeanConfig.class,
    DrawdownBeanConfig.class,
    CorporateProjectorBeanConfig.class,
    InsuranceBeanConfig.class,
    PropertyBeanConfig.class,
    DebtBeanConfig.class,
    PersonBeanConfig.class,
    CorporateModelBeanConfig.class,
    SharedAccountBeanConfig.class,
    EstateBeanConfig.class,
    ShareholderBeanConfig.class,
    ChildBenefitBeanConfig.class,
    SalesTaxCreditBeanConfig.class,
    HstBeanConfig.class,
    CapitalPropertyBeanConfig.class,
    RealtyBeanConfig.class,
    TrustBeanConfig.class
})
public class ProjectionBeanConfig {

    @Bean
    PlanNormalizer planNormalizer(
            Clock clock,
            ValidatorFactory validatorFactory,
            ReferenceData reference,
            PropertyNormalizer propertyNormalizer,
            LifeInsuranceNormalizer lifeInsuranceNormalizer,
            BudgetNormalizer budgetNormalizer,
            BusinessNormalizer businessNormalizer,
            IncomeNormalizer incomeNormalizer,
            TaxpayerNormalizer taxpayerNormalizer,
            Undated<CppPensionTables> cppPensionTables,
            OasRules oasRules,
            RelationshipNormalizer relationshipNormalizer,
            CorporationNormalizer corporationNormalizer,
            HouseholdAccountsNormalizer householdAccountsNormalizer,
            AccountNormalizer accountNormalizer,
            DrawdownNormalizer drawdownNormalizer) {
        var guidelines = reference.read(
                ReferenceTable.of(PROJECTION_GUIDELINES, FEDERAL),
                "planning/guidelines.json",
                ProjectionGuidelines.class);
        return new DefaultPlanNormalizer(
                clock,
                validatorFactory.unwrap(HibernateValidatorFactory.class),
                propertyNormalizer,
                lifeInsuranceNormalizer,
                budgetNormalizer,
                businessNormalizer,
                incomeNormalizer,
                taxpayerNormalizer,
                cppPensionTables.file(),
                cppPensionTables.used(),
                oasRules,
                relationshipNormalizer,
                corporationNormalizer,
                householdAccountsNormalizer,
                accountNormalizer,
                drawdownNormalizer,
                guidelines.file(),
                guidelines.used());
    }

    @Bean
    PaidIncomes paidIncomes(IncomeProjector incomeProjector, Tosi tosi) {
        return new DefaultPaidIncomes(incomeProjector, tosi);
    }

    @Bean
    FreezeTerms freezeTerms(
            CorporateTaxCalculator corporateTaxCalculator,
            Undated<PrescribedRates> prescribedRates,
            Tosi tosi,
            CapitalPropertyRules capitalPropertyRules,
            CorporateAttributionRules corporateAttributionRules) {
        return new DefaultFreezeTerms(
                corporateTaxCalculator, prescribedRates, tosi, capitalPropertyRules, corporateAttributionRules);
    }

    @Bean
    PlanEstates planEstates(
            CorporateTaxCalculator corporateTaxCalculator,
            SharesAtDeathCalculator sharesAtDeathCalculator,
            ProbateCalculator probateCalculator,
            EstateIncomeTaxCalculator estateIncomeTaxCalculator,
            CapitalPropertyRules capitalPropertyRules) {
        return new DefaultPlanEstates(
                corporateTaxCalculator,
                sharesAtDeathCalculator,
                probateCalculator,
                estateIncomeTaxCalculator,
                capitalPropertyRules);
    }

    @Bean
    YearRunner yearRunner(
            AccountProjector accountProjector,
            CorporateProjector corporateProjector,
            DrawdownPlanner drawdownPlanner,
            ProbateCalculator probateCalculator,
            PropertyAtDeathCalculator propertyAtDeathCalculator,
            AssociationCalculator associationCalculator,
            CapitalPropertyCalculator capitalPropertyCalculator,
            CapitalPropertyRules capitalPropertyRules,
            CorporateAttributionRules corporateAttributionRules,
            TrustProjector trustProjector,
            Undated<PrescribedRates> prescribedRates,
            ByProvince<ProvincialTrustees> trusteeLaw) {
        return new DefaultYearRunner(
                accountProjector,
                corporateProjector,
                drawdownPlanner,
                probateCalculator,
                propertyAtDeathCalculator,
                associationCalculator,
                capitalPropertyCalculator,
                capitalPropertyRules,
                corporateAttributionRules,
                trustProjector,
                prescribedRates,
                trusteeLaw);
    }

    /**
     * The run of a plan: stateless, as its parts are (each run holds its own state), so built once rather than for each
     * run.
     */
    @Bean
    PlanProjection planProjection(
            PlanNormalizer planNormalizer,
            BudgetProjector budgetProjector,
            IncomeProjector incomeProjector,
            PersonalTaxEngine taxEngine,
            PersonalTaxRules personalTaxRules,
            Tosi tosi,
            AccountConversions accountConversions,
            DrawdownPlanner drawdownPlanner,
            LifeInsuranceProjector lifeInsuranceProjector,
            PropertyProjector propertyProjector,
            DebtProjector debtProjector,
            PropertyAtDeathCalculator propertyAtDeathCalculator,
            PropertyAtDeathRules propertyAtDeathRules,
            RealPropertyCalculator realPropertyCalculator,
            LandTransferTaxCalculator landTransferTaxCalculator,
            Undated<PrescribedRates> prescribedRates,
            PersonalTaxCalculator personalTaxCalculator,
            OasCalculator oasCalculator,
            ChildBenefitRules childBenefitRules,
            ByProvince<ProvincialSuccession> succession,
            ShareholderDebtCalculator shareholderDebtCalculator,
            SpousalAttributionCalculator spousalAttributionCalculator,
            AmountTables amountTables,
            PaidIncomes paidIncomes,
            FreezeTerms freezeTerms,
            PlanEstates planEstates,
            YearRunner yearRunner,
            TrustProjector trustProjector,
            HstCalculator hstCalculator) {
        return new DefaultPlanProjection(
                planNormalizer,
                budgetProjector,
                incomeProjector,
                taxEngine,
                personalTaxCalculator,
                personalTaxRules,
                tosi,
                accountConversions,
                drawdownPlanner,
                lifeInsuranceProjector,
                propertyProjector,
                debtProjector,
                shareholderDebtCalculator,
                paidIncomes,
                freezeTerms,
                planEstates,
                yearRunner,
                oasCalculator,
                childBenefitRules,
                propertyAtDeathCalculator,
                propertyAtDeathRules.separateClassCost(),
                realPropertyCalculator,
                landTransferTaxCalculator,
                succession,
                trustProjector,
                spousalAttributionCalculator,
                prescribedRates,
                amountTables,
                hstCalculator);
    }

    @Bean
    ProjectionEngine projectionEngine(
            PlanNormalizer planNormalizer,
            PlanProjection planProjection,
            Tosi tosi,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultProjectionEngine(planNormalizer, planProjection, tosi, engineVersion);
    }

    @Bean
    FromPlan fromPlan(
            PlanNormalizer planNormalizer,
            PlanProjection planProjection,
            Validator validator,
            PersonalTaxCalculator personalTaxCalculator,
            CppRules cppRules,
            OasRules oasRules,
            ByProvince<ProvincialResidenceMapping> residenceMappings,
            HstCalculator hstCalculator,
            PropertyAtDeathRules propertyAtDeathRules,
            @Value("${financial.engine-version}") String engineVersion) {
        return new DefaultFromPlan(
                planNormalizer,
                planProjection,
                validator,
                personalTaxCalculator,
                cppRules,
                oasRules,
                residenceMappings,
                hstCalculator,
                propertyAtDeathRules.separateClassCost(),
                engineVersion);
    }

    @Bean
    PlanProvinces planProvinces(
            PersonalTaxCalculator personalTaxCalculator,
            ChildBenefitCalculator childBenefitCalculator,
            SalesTaxCreditCalculator salesTaxCreditCalculator,
            ProbateCalculator probateCalculator,
            PayrollCalculator payrollCalculator,
            CorporateTaxCalculator corporateTaxCalculator,
            HstCalculator hstCalculator,
            PublishedYears publishedYears) {
        return new DefaultPlanProvinces(
                List.of(
                        personalTaxCalculator,
                        childBenefitCalculator,
                        salesTaxCreditCalculator,
                        probateCalculator,
                        payrollCalculator),
                List.of(corporateTaxCalculator, hstCalculator, payrollCalculator),
                publishedYears);
    }

    @Bean
    PlanInputSummarizer planInputSummarizer() {
        return new DefaultPlanInputSummarizer();
    }

    @Bean
    ProjectionComparator projectionComparator(
            Validator validator,
            ProjectionEngine projectionEngine,
            @Value("${financial.engine-version}") String engineVersion,
            AsyncTaskExecutor parallelRuns) {
        return new DefaultProjectionComparator(validator, projectionEngine, engineVersion, parallelRuns);
    }

    @Bean
    ProjectionController projectionController(
            ProjectionEngine projectionEngine,
            ProjectionComparator projectionComparator,
            FromPlan fromPlan,
            PlanProvinces planProvinces,
            PlanInputSummarizer planInputSummarizer) {
        return new ProjectionController(
                projectionEngine, projectionComparator, fromPlan, planProvinces, planInputSummarizer);
    }

    @Bean
    PlanAmountsController planAmountsController() {
        return new PlanAmountsController();
    }
}
