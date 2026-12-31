package com.jagsits.financial.personal.benefit.credit;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.validation.ValidatingNormalizer;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;

class DefaultSalesTaxCreditNormalizer extends ValidatingNormalizer<SalesTaxCreditsRequest>
        implements SalesTaxCreditNormalizer {

    private final Clock clock;

    DefaultSalesTaxCreditNormalizer(Validator validator, Clock clock) {
        super(validator);
        this.clock = clock;
    }

    @Override
    protected SalesTaxCreditsRequest complete(SalesTaxCreditsRequest request) {
        return withPeople(withBenefitYear(request));
    }

    private SalesTaxCreditsRequest withBenefitYear(SalesTaxCreditsRequest request) {
        return request.findBenefitYear().isPresent()
                ? request
                : request.withBenefitYear(BenefitYear.of(YearMonth.now(clock)));
    }

    @SuppressWarnings("ConstantValue")
    private SalesTaxCreditsRequest withPeople(SalesTaxCreditsRequest request) {
        if (request.getIndividual() == null) {
            return request;
        }
        LocalDate baseYearEnd = Years.lastDay(request.getBenefitYear().baseYear());
        return request.withIndividual(completed(request.getIndividual(), baseYearEnd))
                .withSpouse(request.findSpouse()
                        .map(spouse -> completed(spouse, baseYearEnd))
                        .orElse(null));
    }

    private static Person completed(Person person, LocalDate baseYearEnd) {
        return withEligibleDependants(withBaseYearProvince(withAdjustedIncome(person)), baseYearEnd);
    }

    /**
     * Without a move given, they lived in the base year where they live now.
     */
    @SuppressWarnings("ConstantValue")
    private static Person withBaseYearProvince(Person person) {
        if (person.findBaseYearProvince().isPresent() || person.getProvince() == null) {
            return person;
        }
        return person.withBaseYearProvince(person.getProvince());
    }

    /**
     * Without split income, the adjusted income is the net income.
     */
    @SuppressWarnings("ConstantValue")
    private static Person withAdjustedIncome(Person person) {
        if (person.findAdjustedIncome().isPresent() || person.getNetIncome() == null) {
            return person;
        }
        return person.withAdjustedIncome(person.getNetIncome());
    }

    /**
     * A child born after the base year couldn't have been an eligible dependant in it.
     */
    @SuppressWarnings("ConstantValue")
    private static Person withEligibleDependants(Person person, LocalDate baseYearEnd) {
        if (person.getChildren() == null) {
            return person;
        }
        return person.withChildren(person.getChildren().stream()
                .map(child -> child == null
                                || child.getBirthDate() == null
                                || child.findEligibleDependant().isPresent()
                        ? child
                        : child.withEligibleDependant(!child.getBirthDate().isAfter(baseYearEnd)))
                .toList());
    }
}
