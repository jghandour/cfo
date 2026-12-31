package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import java.util.List;
import lombok.Builder;

/**
 * The dependants Ontario's tax reduction counts on a couple's return whose s. 20(12) deduction could change which of
 * the two incomes exceeds the other's (Taxation Act, 2007 s. 20(2)), which is all s. 20(2) reads of them: the three
 * answers, taken as the return's net income compares with the spouse's as filed.
 */
@Builder(toBuilder = true)
record OntarioDependants(
        Money spouseIncome,
        List<ClaimedDependant> aboveSpouse,
        List<ClaimedDependant> equalToSpouse,
        List<ClaimedDependant> belowSpouse)
        implements TaxpayerIncome.ProvincialDependants {

    OntarioDependants {
        requireNonNull(spouseIncome);
        aboveSpouse = List.copyOf(aboveSpouse);
        equalToSpouse = List.copyOf(equalToSpouse);
        belowSpouse = List.copyOf(belowSpouse);
    }

    @Override
    public List<ClaimedDependant> at(Money netIncome) {
        int order = netIncome.compareTo(spouseIncome);
        return order > 0 ? aboveSpouse : order < 0 ? belowSpouse : equalToSpouse;
    }

    @Override
    public TaxpayerIncome.ProvincialDependants withSpouseIncome(Money spouseIncome) {
        return toBuilder().spouseIncome(spouseIncome).build();
    }
}
