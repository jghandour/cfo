package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1;
import static com.jagsits.financial.common.form.Form.T1206;
import static com.jagsits.financial.common.form.Form.T1_FEDERAL_WORKSHEET;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import java.util.EnumSet;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * A jurisdiction's non-refundable credit amounts, before its credit rate (T1 Step 5 Part B; a province's own lines are
 * on its own record). The builder presets each line to nil.
 *
 * @param caregiverEligibleDependant what the caregiver amount for an infirm eligible dependant 18+ would exceed the
 *     eligible dependant amount by (ITA s. 118(1)(e); a province's form may put it on its caregiver line)
 * @param caregiverAdults           the caregiver amount for infirm dependants 18+ but an eligible dependant
 * @param transferFromSpouse        Schedule 2, and the province's
 */
@Builder(toBuilder = true)
public record CreditAmounts(
        @FormLine(form = T1, line = "30000", name = "Basic personal amount", precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "30000 line 11",
                name = "Basic personal amount",
                precision = Precision.CENTS)
        Money basicPersonal,

        @FormLine(form = T1, line = "30100", name = "Age amount", precision = Precision.CENTS)
        @FormLine(form = T1_FEDERAL_WORKSHEET, line = "30100 line 7", name = "Age amount", precision = Precision.CENTS)
        Money age,

        @FormLine(form = T1, line = "30300", name = "Spouse or common-law partner amount", precision = Precision.CENTS)
        Money spouse,

        @FormLine(form = T1, line = "30400", name = "Amount for an eligible dependant", precision = Precision.CENTS)
        Money eligibleDependant,

        @FormLine(
                form = T1,
                line = "30425",
                name =
                        "Canada caregiver amount for spouse or common-law partner, or eligible dependant age 18 or older",
                precision = Precision.CENTS)
        Money caregiverEligibleDependant,

        @FormLine(
                form = T1,
                line = "30450",
                name = "Canada caregiver amount for other infirm dependants age 18 or older",
                precision = Precision.CENTS)
        Money caregiverAdults,

        @FormLine(
                form = T1,
                line = "30500",
                name = "Canada caregiver amount for infirm children under 18 years of age",
                precision = Precision.CENTS)
        Money caregiverChildren,

        @FormLine(
                form = T1,
                line = "30800",
                name = "Base CPP or QPP contributions through employment income",
                precision = Precision.CENTS)
        Money cppContributions,

        @FormLine(
                form = T1,
                line = "31000",
                name = "Base CPP or QPP contributions on self-employment income and other earnings",
                precision = Precision.CENTS)
        Money selfEmployedCppContributions,

        @FormLine(
                form = T1,
                line = "31200",
                name = "Employment insurance premiums through employment",
                precision = Precision.CENTS)
        Money eiPremiums,

        @FormLine(form = T1, line = "31260", name = "Canada employment amount", precision = Precision.CENTS)
        Money canadaEmployment,

        @FormLine(form = T1, line = "31270", name = "Home buyers' amount", precision = Precision.CENTS)
        Money homeBuyers,

        @FormLine(form = T1, line = "31300", name = "Adoption expenses", precision = Precision.CENTS)
        Money adoptionExpenses,

        @FormLine(form = T1, line = "31400", name = "Pension income amount", precision = Precision.CENTS)
        Money pension,

        @FormLine(form = T1, line = "31600", name = "Disability amount for self", precision = Precision.CENTS)
        @FormLine(
                form = T1_FEDERAL_WORKSHEET,
                line = "31600 line 7",
                name = "Disability amount for self",
                precision = Precision.CENTS)
        @FormLine(form = T1206, line = "11", name = "Disability amount for self", precision = Precision.CENTS)
        Money disability,

        @FormLine(
                form = T1,
                line = "31800",
                name = "Disability amount transferred from a dependant",
                precision = Precision.CENTS)
        @FormLine(
                form = T1206,
                line = "12",
                name = "Disability amount transferred from a dependant",
                precision = Precision.CENTS)
        Money dependantDisability,

        @FormLine(form = T1, line = "32300", name = "Your federal tuition amount", precision = Precision.CENTS)
        Money tuition,

        @FormLine(
                form = T1,
                line = "32400",
                name = "Tuition amount transferred from a child or grandchild",
                precision = Precision.CENTS)
        Money tuitionFromChildren,

        @FormLine(
                form = T1,
                line = "32600",
                name = "Amounts transferred from your spouse or common-law partner",
                precision = Precision.CENTS)
        Money transferFromSpouse,

        @FormLine(form = T1, line = "33200", name = "Allowable amount of medical expenses", precision = Precision.CENTS)
        Money medicalExpenses)
        implements Deflatable<CreditAmounts> {

    public CreditAmounts {
        requireNonNull(basicPersonal);
        requireNonNull(age);
        requireNonNull(spouse);
        requireNonNull(eligibleDependant);
        requireNonNull(caregiverEligibleDependant);
        requireNonNull(caregiverAdults);
        requireNonNull(caregiverChildren);
        requireNonNull(cppContributions);
        requireNonNull(selfEmployedCppContributions);
        requireNonNull(eiPremiums);
        requireNonNull(canadaEmployment);
        requireNonNull(homeBuyers);
        requireNonNull(adoptionExpenses);
        requireNonNull(pension);
        requireNonNull(disability);
        requireNonNull(dependantDisability);
        requireNonNull(tuition);
        requireNonNull(tuitionFromChildren);
        requireNonNull(transferFromSpouse);
        requireNonNull(medicalExpenses);
    }

    /**
     * The lines in the form's order, each read and set through its component: what {@link #total}, {@link #map} and
     * the groups each jurisdiction's rules name ({@link #sum}) go through.
     */
    @RequiredArgsConstructor
    enum Line {
        BASIC_PERSONAL(CreditAmounts::basicPersonal, CreditAmountsBuilder::basicPersonal),
        AGE(CreditAmounts::age, CreditAmountsBuilder::age),
        SPOUSE(CreditAmounts::spouse, CreditAmountsBuilder::spouse),
        ELIGIBLE_DEPENDANT(CreditAmounts::eligibleDependant, CreditAmountsBuilder::eligibleDependant),
        CAREGIVER_ELIGIBLE_DEPENDANT(
                CreditAmounts::caregiverEligibleDependant, CreditAmountsBuilder::caregiverEligibleDependant),
        CAREGIVER_ADULTS(CreditAmounts::caregiverAdults, CreditAmountsBuilder::caregiverAdults),
        CAREGIVER_CHILDREN(CreditAmounts::caregiverChildren, CreditAmountsBuilder::caregiverChildren),
        CPP_CONTRIBUTIONS(CreditAmounts::cppContributions, CreditAmountsBuilder::cppContributions),
        SELF_EMPLOYED_CPP_CONTRIBUTIONS(
                CreditAmounts::selfEmployedCppContributions, CreditAmountsBuilder::selfEmployedCppContributions),
        EI_PREMIUMS(CreditAmounts::eiPremiums, CreditAmountsBuilder::eiPremiums),
        CANADA_EMPLOYMENT(CreditAmounts::canadaEmployment, CreditAmountsBuilder::canadaEmployment),
        HOME_BUYERS(CreditAmounts::homeBuyers, CreditAmountsBuilder::homeBuyers),
        ADOPTION_EXPENSES(CreditAmounts::adoptionExpenses, CreditAmountsBuilder::adoptionExpenses),
        PENSION(CreditAmounts::pension, CreditAmountsBuilder::pension),
        DISABILITY(CreditAmounts::disability, CreditAmountsBuilder::disability),
        DEPENDANT_DISABILITY(CreditAmounts::dependantDisability, CreditAmountsBuilder::dependantDisability),
        TUITION(CreditAmounts::tuition, CreditAmountsBuilder::tuition),
        TUITION_FROM_CHILDREN(CreditAmounts::tuitionFromChildren, CreditAmountsBuilder::tuitionFromChildren),
        TRANSFER_FROM_SPOUSE(CreditAmounts::transferFromSpouse, CreditAmountsBuilder::transferFromSpouse),
        MEDICAL_EXPENSES(CreditAmounts::medicalExpenses, CreditAmountsBuilder::medicalExpenses);

        @SuppressWarnings("ImmutableEnumChecker") // a method reference, so immutable
        private final Function<CreditAmounts, Money> amount;

        @SuppressWarnings("ImmutableEnumChecker") // a method reference, so immutable
        private final BiConsumer<CreditAmountsBuilder, Money> setter;
    }

    private static final List<Line> ALL = List.of(Line.values());

    /**
     * The credits before the tuition (ITA s. 118.61(2)(b), each province's own): all but the medical expenses, the
     * transfers and the tuition itself.
     */
    static final List<Line> BEFORE_TUITION = List.copyOf(EnumSet.complementOf(
            EnumSet.of(Line.TUITION, Line.TUITION_FROM_CHILDREN, Line.TRANSFER_FROM_SPOUSE, Line.MEDICAL_EXPENSES)));

    /** ITA s. 118.3's, and each province's: the disability amounts, one's own and a dependant's. */
    static final List<Line> DISABILITY_AMOUNTS = List.of(Line.DISABILITY, Line.DEPENDANT_DISABILITY);

    /**
     * The non-gift lines listed in ITA s. 118.93 (ss. 118(3), 118(10), 118.01, 118.05, 118.2, 118.3, 118.5, 118.61,
     * 118.7, 118.9), whose credits across final and separate returns are capped together against one return.
     */
    static final List<Line> SEPARATE_RETURN_LISTED = List.of(
            Line.PENSION,
            Line.CANADA_EMPLOYMENT,
            Line.ADOPTION_EXPENSES,
            Line.HOME_BUYERS,
            Line.MEDICAL_EXPENSES,
            Line.DISABILITY,
            Line.DEPENDANT_DISABILITY,
            Line.TUITION,
            Line.CPP_CONTRIBUTIONS,
            Line.SELF_EMPLOYED_CPP_CONTRIBUTIONS,
            Line.EI_PREMIUMS,
            Line.TUITION_FROM_CHILDREN);

    private static final CreditAmounts ZERO = new CreditAmountsBuilder()
            .basicPersonal(Money.ZERO)
            .age(Money.ZERO)
            .spouse(Money.ZERO)
            .eligibleDependant(Money.ZERO)
            .caregiverEligibleDependant(Money.ZERO)
            .caregiverAdults(Money.ZERO)
            .caregiverChildren(Money.ZERO)
            .cppContributions(Money.ZERO)
            .selfEmployedCppContributions(Money.ZERO)
            .eiPremiums(Money.ZERO)
            .canadaEmployment(Money.ZERO)
            .homeBuyers(Money.ZERO)
            .adoptionExpenses(Money.ZERO)
            .pension(Money.ZERO)
            .disability(Money.ZERO)
            .dependantDisability(Money.ZERO)
            .tuition(Money.ZERO)
            .tuitionFromChildren(Money.ZERO)
            .transferFromSpouse(Money.ZERO)
            .medicalExpenses(Money.ZERO)
            .build();

    static CreditAmountsBuilder builder() {
        return ZERO.toBuilder();
    }

    @JsonProperty
    @FormLine(
            form = T1,
            line = "33500",
            name = "Total federal non-refundable tax credit amounts",
            precision = Precision.CENTS)
    public Money total() {
        long cents = Math.addExact(basicPersonal.cents(), age.cents());
        cents = Math.addExact(cents, spouse.cents());
        cents = Math.addExact(cents, eligibleDependant.cents());
        cents = Math.addExact(cents, caregiverEligibleDependant.cents());
        cents = Math.addExact(cents, caregiverAdults.cents());
        cents = Math.addExact(cents, caregiverChildren.cents());
        cents = Math.addExact(cents, cppContributions.cents());
        cents = Math.addExact(cents, selfEmployedCppContributions.cents());
        cents = Math.addExact(cents, eiPremiums.cents());
        cents = Math.addExact(cents, canadaEmployment.cents());
        cents = Math.addExact(cents, homeBuyers.cents());
        cents = Math.addExact(cents, adoptionExpenses.cents());
        cents = Math.addExact(cents, pension.cents());
        cents = Math.addExact(cents, disability.cents());
        cents = Math.addExact(cents, dependantDisability.cents());
        cents = Math.addExact(cents, tuition.cents());
        cents = Math.addExact(cents, tuitionFromChildren.cents());
        cents = Math.addExact(cents, transferFromSpouse.cents());
        cents = Math.addExact(cents, medicalExpenses.cents());
        return Money.CENT.times(cents);
    }

    /** By index: asked for several groups of every return, so no iterator. */
    Money sum(List<Line> lines) {
        long cents = 0;
        for (int i = 0; i < lines.size(); i++) {
            cents = Math.addExact(cents, lines.get(i).amount.apply(this).cents());
        }
        return Money.CENT.times(cents);
    }

    @Override
    public CreditAmounts deflate(Factor inflationFactor) {
        return map(amount -> amount.deflate(inflationFactor));
    }

    CreditAmounts map(UnaryOperator<Money> f) {
        var builder = new CreditAmountsBuilder();
        for (var line : ALL) {
            line.setter.accept(builder, f.apply(line.amount.apply(this)));
        }
        return builder.build();
    }
}
