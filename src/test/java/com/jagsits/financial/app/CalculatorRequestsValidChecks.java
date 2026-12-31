package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.validation.RequestNormalizer;
import com.jagsits.financial.corporate.tax.CorporateTaxNormalizer;
import com.jagsits.financial.estate.ProbateNormalizer;
import com.jagsits.financial.estate.PropertyAtDeathNormalizer;
import com.jagsits.financial.hst.HstNormalizer;
import com.jagsits.financial.payroll.PayrollNormalizer;
import com.jagsits.financial.personal.benefit.child.ChildBenefitNormalizer;
import com.jagsits.financial.personal.benefit.cpp.CppEstimateNormalizer;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditNormalizer;
import com.jagsits.financial.personal.benefit.oas.OasEstimateNormalizer;
import com.jagsits.financial.personal.registered.RrspNormalizer;
import com.jagsits.financial.personal.registered.WithdrawalLimitsNormalizer;
import com.jagsits.financial.personal.tax.PersonalTaxNormalizer;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest.Subject;
import java.util.ArrayList;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Every request a plan maps to a calculator (the *Requests classes, what the pages fill from the plan) passes that
 * calculator's normalizer, validation included: the calculators validate nothing themselves, so a mapping that builds
 * a request they wouldn't take is caught here. The projection's own calls are guarded by the validating calculators
 * of the tests' contexts (ValidatingCalculatorsBeanConfig). The shares at death request isn't checked: the page opens
 * it on a corporation for the user to complete (the deceased and the wind-up), and the projection doesn't use it.
 */
final class CalculatorRequestsValidChecks implements WithAssertions {

    @Autowired
    PersonalTaxNormalizer personalTax;

    @Autowired
    CorporateTaxNormalizer corporateTax;

    @Autowired
    CppEstimateNormalizer cpp;

    @Autowired
    OasEstimateNormalizer oas;

    @Autowired
    PayrollNormalizer payroll;

    @Autowired
    ProbateNormalizer probate;

    @Autowired
    PropertyAtDeathNormalizer propertyAtDeath;

    @Autowired
    RrspNormalizer rrsp;

    @Autowired
    WithdrawalLimitsNormalizer withdrawalLimits;

    @Autowired
    HstNormalizer hst;

    @Autowired
    ChildBenefitNormalizer childBenefits;

    @Autowired
    SalesTaxCreditNormalizer salesTaxCredits;

    void everyMappedRequestIsOneTheCalculatorTakes(PlanCase plan) {
        var request = plan.request();
        var years = plan.projection().years();
        var subjects = new ArrayList<@Nullable Subject>();
        subjects.add(null);
        subjects.add(Subject.OfYear.builder().year(years.getFirst().year()).build());
        subjects.add(Subject.OfYear.builder().year(years.getLast().year()).build());
        request.getTaxpayers()
                .forEach(p -> subjects.add(
                        Subject.OfPerson.builder().personId(p.getId()).build()));
        request.getAccounts()
                .forEach(a -> subjects.add(
                        Subject.OfAccount.builder().accountId(a.getId()).build()));
        request.getCorporations()
                .forEach(c -> subjects.add(
                        Subject.OfCorporation.builder().corporationId(c.getId()).build()));
        var rejected = new ArrayList<String>();
        for (var subject : subjects) {
            var requests = plan.calculatorRequests(subject);
            check(rejected, subject, "personal tax", personalTax, requests.personalTax());
            check(rejected, subject, "corporate tax", corporateTax, requests.corporateTax());
            if (requests.secondYearCorporateTax() != null) {
                for (var second : requests.secondYearCorporateTax()) {
                    check(rejected, subject, "second-year corporate tax", corporateTax, second);
                }
            }
            check(rejected, subject, "CPP", cpp, requests.cpp());
            check(rejected, subject, "OAS", oas, requests.oas());
            check(rejected, subject, "payroll", payroll, requests.payroll());
            check(rejected, subject, "probate", probate, requests.probate());
            check(rejected, subject, "property at death", propertyAtDeath, requests.propertyAtDeath());
            check(rejected, subject, "RRSP", rrsp, requests.rrsp());
            check(rejected, subject, "withdrawal limits", withdrawalLimits, requests.withdrawalLimits());
            check(rejected, subject, "HST", hst, requests.hst());
            check(rejected, subject, "child benefits", childBenefits, requests.childBenefits());
            check(rejected, subject, "sales tax credits", salesTaxCredits, requests.salesTaxCredits());
        }
        assertThat(rejected).isEmpty();
    }

    /** The request as the page gets it and posts it back: through the JSON, so a field it drops is seen. */
    @SuppressWarnings("unchecked") // read back as the class it was written from
    private static <Q> void check(
            List<String> rejected,
            @Nullable Subject subject,
            String calculator,
            RequestNormalizer<Q> normalizer,
            @Nullable Q request) {
        if (request == null) {
            return;
        }
        try {
            var mapper = Json.mapper();
            normalizer.normalize((Q) mapper.readValue(mapper.writeValueAsString(request), request.getClass()));
        } catch (RuntimeException e) {
            rejected.add(calculator + " for " + subject + ": " + e.getMessage());
        }
    }
}
