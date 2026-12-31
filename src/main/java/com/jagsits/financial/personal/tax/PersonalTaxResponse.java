package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_9;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.ElectionMade;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Warned;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.payroll.PayrollDeductions;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * The household's returns for the year, each person's with the elections chosen for them: where it carries losses back
 * to {@code precedingYears}, the year after its carry-backs, its carry-ins as the years reassessed leave them.
 *
 * @param carriedForward what the returns carry into the next year (gifts, minimum tax) and what expired
 * @param precedingYears the years before reassessed for the losses and a final return's gifts carried back to them
 *     (s. 152(6)(c)), the latest first
 * @param warnings       a search that stopped short (the pension split's)
 */
@With
@Builder(toBuilder = true)
public record PersonalTaxResponse(
        Engine engine,
        Year year,
        Map<PersonId, Person> people,
        CarriedForward carriedForward,

        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "152(6)(c)",
                name = "Reassessment where certain deductions claimed")
        List<ReassessedYear> precedingYears,

        List<Warning> warnings)
        implements Warned<PersonalTaxResponse> {

    public static PersonalTaxResponseBuilder builder() {
        return new PersonalTaxResponseBuilder().precedingYears(List.of());
    }

    @Override
    public PersonalTaxResponse withAmountsTaken(List<Warning> taken) {
        return toBuilder().warnings(Warned.plus(warnings, taken)).build();
    }

    public PersonalTaxResponse {
        requireNonNull(engine);
        requireNonNull(year);
        requireNonNull(carriedForward);
        people = unmodifiableMap(new LinkedHashMap<>(people));
        precedingYears = List.copyOf(precedingYears);
        warnings = List.copyOf(warnings);
    }

    @Planner
    @JsonProperty
    public Money grossIncome() {
        return sum(Person::grossIncome);
    }

    /**
     * Every return's tax, a separate return of rights or things' with its final return's ({@link
     * PersonalTax#everyReturnsTax}), without the CPP contributions on self-employed earnings line 43500 holds (line
     * 42100): they are no tax, as an employee's, deducted from the pay, aren't.
     */
    @Planner
    @JsonProperty
    public Money totalTax() {
        return sum(p -> p.tax().everyReturnsTax().minus(p.tax().selfEmployedCppPayable()));
    }

    /**
     * totalTax ÷ grossIncome; none without income.
     */
    @Planner
    @JsonProperty
    public @Nullable Rate averageRate() {
        Money income = grossIncome();
        return income.isPositive() ? Rate.of(totalTax().ratioTo(income)) : null;
    }

    @Planner
    @JsonProperty
    public Money afterTaxIncome() {
        return sum(Person::afterTaxIncome);
    }

    private Money sum(Function<Person, Money> amount) {
        Money total = Money.ZERO;
        for (var person : people.values()) {
            total = total.plus(amount.apply(person));
        }
        return total;
    }

    /**
     * One preceding year reassessed for the losses carried back to it (ITA s. 152(6)(c)): each person's tax as last
     * assessed and as reassessed, the spouse's too (a carry-back is a Division C deduction, so net income and the
     * Canada workers benefit stay as they were).
     */
    @With
    @Builder(toBuilder = true)
    public record ReassessedYear(Year year, Map<PersonId, Reassessed> people) {

        public ReassessedYear {
            requireNonNull(year);
            people = unmodifiableMap(new LinkedHashMap<>(people));
        }
    }

    /**
     * What reassessing a person's year changes of its gifts claimed and its total payable.
     *
     * @param giftsClaimedBefore the year's gifts claimed as last assessed
     * @param giftsClaimedAfter  as reassessed: raised where a final return's gifts went back to it (s. 118.1(1) "total
     *     charitable gifts" (c)(i)(B))
     * @param rightsOrThingsTaxBefore the tax of the person's separate return of rights or things for the year (s.
     *     70(2)) as last assessed, which totalTaxBefore leaves out; none without that return
     * @param rightsOrThingsTaxAfter  that return's tax as reassessed: a line it left out is filled again within the
     *     one total the reassessment leaves the two returns (s. 118.93)
     * @param taxChange          the change of the person's tax on every return filed for them: totalTaxAfter less
     *     totalTaxBefore and, with a separate return, rightsOrThingsTaxAfter less rightsOrThingsTaxBefore (negative:
     *     refunded)
     */
    @With
    @Builder(toBuilder = true)
    public record Reassessed(
            @FormLine(
                    form = T1_SCHEDULE_9,
                    line = "34000",
                    name = "Charitable donations up to the limit",
                    precision = Precision.CENTS)
            Money giftsClaimedBefore,

            @FormLine(
                    form = T1_SCHEDULE_9,
                    line = "34000",
                    name = "Charitable donations up to the limit",
                    precision = Precision.CENTS)
            Money giftsClaimedAfter,

            @FormLine(form = T1, line = "43500", name = "Total payable", precision = Precision.CENTS)
            Money totalTaxBefore,

            @FormLine(form = T1, line = "43500", name = "Total payable", precision = Precision.CENTS)
            Money totalTaxAfter,

            @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return") @Nullable
            Money rightsOrThingsTaxBefore,

            @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return") @Nullable
            Money rightsOrThingsTaxAfter,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "152(6)(c)",
                    name = "Reassessment where certain deductions claimed")
            Money taxChange) {

        public Reassessed {
            requireNonNull(giftsClaimedBefore);
            requireNonNull(giftsClaimedAfter);
            requireNonNull(totalTaxBefore);
            requireNonNull(totalTaxAfter);
            requireNonNull(taxChange);
        }
    }

    /**
     * One person's returns and what the calculator worked out for them.
     *
     * @param grossIncome what they received in the year before tax, on every return filed for them (salary owed at
     *     death with it, s. 70(2))
     * @param payroll CPP and EI on the employment income (with the employer's share, for reference); none when the
     * request gave what was deducted
     * @param elections each of their elections the request left out, as chosen, and the policy that chose it
     */
    @With
    @Builder(toBuilder = true)
    public record Person(
            @Nullable String name,
            @Planner Money grossIncome,
            @Nullable PayrollDeductions payroll,
            @JsonIgnore @Planner Money deducted,
            PersonalTax tax,
            T1Step6 step6,
            Instalments instalments,
            InstalmentReminder instalmentReminder,

            @Statute(act = Act.INCOME_TAX_ACT, section = "248(1) \"balance-due day\"", name = "Balance-due day")
            DueDay balanceDueDay,

            List<ElectionMade> elections) {

        @SuppressWarnings({"ConstantValue", "DataFlowIssue"}) // the builder leaves elections out where none was chosen
        public Person {
            requireNonNull(grossIncome);
            requireNonNull(deducted);
            requireNonNull(tax);
            requireNonNull(step6);
            requireNonNull(instalments);
            requireNonNull(instalmentReminder);
            requireNonNull(balanceDueDay);
            elections = elections == null ? List.of() : List.copyOf(elections);
        }

        /**
         * grossIncome less what was deducted and every return's tax, plus the refundable credits deemed paid (Canada
         * workers benefit, refundable medical expense supplement, and provincial refundable credits).
         */
        @Planner
        @JsonProperty
        public Money afterTaxIncome() {
            // Line 41500 takes back the advances, paid out in the year as the benefit they're of.
            return grossIncome
                    .minus(deducted)
                    .minus(tax.everyReturnsTax())
                    .plus(tax.advancedWorkersBenefitAddBack())
                    .plus(tax.paymentsDeemed().total());
        }
    }
}
