package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.CPT30;
import static com.jagsits.financial.common.form.Form.T1;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_11;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_3;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_5;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_6;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_8;
import static com.jagsits.financial.common.form.Form.T1_SCHEDULE_9;
import static com.jagsits.financial.common.form.Form.T3_SCHEDULE_1;
import static com.jagsits.financial.common.form.Form.T4;
import static com.jagsits.financial.common.form.Form.T4127;
import static com.jagsits.financial.common.form.Form.T4A_OAS;
import static com.jagsits.financial.common.form.Form.T4A_P;
import static com.jagsits.financial.common.form.Form.T4RIF;
import static com.jagsits.financial.common.form.Form.T5;
import static com.jagsits.financial.common.form.Form.T691;
import static com.jagsits.financial.common.form.Form.T778;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.CarryBackFilings;
import com.jagsits.financial.common.Identifiable;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.LossRules;
import com.jagsits.financial.common.MedicalExpenseKind;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.ProvincialTuitionCarriedIn;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.FormLineByJurisdiction;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import com.jagsits.financial.common.validation.UniqueIds;
import com.jagsits.financial.payroll.PayrollDeductions;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonSerialize;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@KnownClaimants
@KnownEligibleIndividual
@KnownPensionSplitter
@SeparatedOnly
@ShareableApart
@UnionInTheYear
@DiesInTheYear
@CppMonthsKnown
@CppElectedAtAge
@CppRevokedAfterElection
@ChildCareFactsKnown
@ValidPrecedingYears
@NetCapitalLossYears
@NonCapitalLossYears
@FromFirstStoredYear(PersonalTaxCalculator.class)
public class PersonalTaxRequest implements YearsRead, CarryBackFilings.Filing<PersonalTaxRequest> {

    @Min(2000)
    @Max(2200)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Year year;

    /** Indexes amounts past the latest reference data. Default 0. */
    @NotNull
    @DecimalMin("-0.1")
    @DecimalMax("0.2")
    @Builder.Default
    @Given
    Rate inflationRate = Rate.ZERO;

    /**
     * The prices amounts past the latest reference data are indexed with, a rate of their own in some years (a path's);
     * left out: inflationRate from the year.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    InflationIndexRequest prices;

    public Optional<InflationIndexRequest> findPrices() {
        return Optional.ofNullable(prices);
    }

    /** What the YMPE, YAMPE and EI maximum grow by past the latest tables; empty: as the prices. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    InflationIndexRequest wages;

    public Optional<InflationIndexRequest> findWages() {
        return Optional.ofNullable(wages);
    }

    /**
     * Changes to the law the year is worked out under: a stress case's, set by the projection, never read from JSON.
     */
    @JsonIgnore
    @Builder.Default
    LawChanges lawChanges = LawChanges.NONE;

    /**
     * One person, or two: a couple (married or common-law) unless couple says otherwise.
     */
    @NotNull
    @Size(min = 1, max = 2)
    @UniqueIds
    @Builder.Default
    List<@Valid @NotNull Taxpayer> people = List.of();

    /** False for two who aren't (separated, or not yet in a union), each with only their own credits. */
    @Builder.Default
    boolean couple = true;

    /** How each election the request leaves out is chosen. Empty: each election's default policy. */
    @NotNull
    @Valid
    @Builder.Default
    PersonalTaxPolicy policy = PersonalTaxPolicy.DEFAULT;

    /**
     * The months of the year the couple's union covers, the month it began counting (s. 60.03(1) B, with each one's
     * day of death ending it).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "60.03(1) \"split-pension amount\"", name = "Split-pension amount")
    @Min(1)
    @Max(12)
    @Builder.Default
    int monthsMarried = 12;

    /**
     * A couple whose union began in the year after its first day: the day it began, each unmarried before it (s.
     * 118(1)(b)(i)(A), "at any time in the year"), the months married counting from its month. Empty: married all the
     * year, as far as (b) reads.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "118(1)(b)", name = "Wholly dependent person")
    @FormLine(form = T1_SCHEDULE_5, line = "55290", name = "Date marital status changed to married or common-law")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate unionDate;

    public Optional<LocalDate> findUnionDate() {
        return Optional.ofNullable(unionDate);
    }

    /**
     * Two people not a couple who separated in the year: each one's net income for the year while married and not
     * separated, on which the other may claim the spouse amount for them (s. 118(1)(a) C.1). One left out: the other
     * claims none for them.
     */
    @Builder.Default
    List<@Valid @NotNull SeparationIncome> netIncomesBeforeSeparation = List.of();

    /**
     * Whether each of two is the other's supporting person of the eligible children (s. 63(3) "supporting person": a
     * parent of the child or the spouse, who "resided with the taxpayer at any time during the year and at any time
     * within 60 days after the end of the year"), for line 21400 and a province's credit on it. Left out: true for a
     * couple neither of whom dies in the year, false for any other two (one who dies resides with no one after it).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "63(3) \"supporting person\"", name = "Supporting person")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Boolean supportingPersons;

    public Optional<Boolean> findSupportingPersons() {
        return Optional.ofNullable(supportingPersons);
    }

    /** As supportingPersons is, or its default for a request it was left out of. */
    @SuppressWarnings("ConstantValue")
    public boolean areSupportingPersons() {
        return Objects.requireNonNullElseGet(
                supportingPersons,
                () -> couple
                        && people.size() == 2
                        && people.stream().allMatch(p -> p != null && p.getDateOfDeath() == null));
    }

    /**
     * Where the incomes of two supporting persons are equal, the one whose income they jointly elect to treat as the
     * higher for the child care expenses (s. 63(2.1)). Empty: no election, and neither deducts them.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "63(2.1)", name = "Child care expenses of equal incomes")
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PersonId childCareElectedHigherIncomeId;

    public Optional<PersonId> findChildCareElectedHigherIncomeId() {
        return Optional.ofNullable(childCareElectedHigherIncomeId);
    }

    /** Gifts made in the year; claimed by whichever spouse lowers the tax most. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money donations = Money.ZERO;

    /**
     * Gifts of the five years before not yet claimed, by the year made (s. 118.1(1) "total charitable gifts"): claimed
     * with the year's, oldest first; the response's carriedForward gives what's left.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
    @Builder.Default
    Map<Year, @NotNull @PositiveOrZero Money> donationsCarriedForward = Map.of();

    /**
     * Dependants for the eligible dependant, caregiver, disability, medical, child care and provincial tax reduction
     * rules.
     */
    @Builder.Default
    List<@Valid @NotNull Dependant> dependants = List.of();

    /**
     * Up to three of the years before this one, each as last assessed, for the losses this year carries back to
     * reassess (ITA s. 111(1)(a), (b), s. 152(6)(c); Form T1A): each year they were carried to is reassessed, and each
     * later one with what the years before it now carry on (gifts, minimum tax, tuition), and the response gives its
     * tax before and after. This year's own carry-ins, given as the year before was last assessed, are filed as it now
     * carries them on. A year's people need not be this year's.
     */
    @Builder.Default
    List<@Valid @NotNull PersonalTaxRequest> precedingYears = List.of();

    @Override
    public List<YearRead> yearsRead() {
        return findYear().map(year -> List.of(YearRead.of(year, "year"))).orElse(List.of());
    }

    Optional<Year> findYear() {
        return Optional.ofNullable(year);
    }

    Optional<SeparationIncome> findSeparationIncome(PersonId personId) {
        return netIncomesBeforeSeparation.stream()
                .filter(s -> s.getPersonId().equals(personId))
                .findFirst();
    }

    Optional<Money> findNetIncomeBeforeSeparation(PersonId personId) {
        return findSeparationIncome(personId).map(SeparationIncome::getIncome);
    }

    /** Two people, a couple. */
    boolean twoOfACouple() {
        return people.size() == 2 && couple;
    }

    /** A couple from the year's first day: one domestic establishment all year, as s. 118(4)(b) reads it. */
    boolean coupleAllYear() {
        return twoOfACouple() && unionDate == null;
    }

    /**
     * Whether {@code personId} has a spouse in the year (s. 118(1)(a)): the other of a couple, or of two who separated
     * in the year, the other's income while married given (C.1).
     */
    public boolean spouseInTheYear(PersonId personId) {
        return people.size() == 2
                && (couple
                        || people.stream()
                                .filter(p -> !p.getId().equals(personId))
                                .anyMatch(other ->
                                        findSeparationIncome(other.getId()).isPresent()));
    }

    @Override
    @JsonIgnore
    public Year getYear() {
        return findYear().orElseThrow(() -> new IllegalStateException("No year until the calculator fills it in"));
    }

    /**
     * What a person enters for the tax calculator. Not the plan's {@code planning.person.Taxpayer} (calculators never
     * read the plan model), nor {@link TaxpayerIncome}, what the engine prepares from it.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @ForeignIncomeWithinInvestmentIncome
    @ForeignCarryingChargesWithinCarryingCharges
    @StateTaxWithUsSocialSecurity
    @CommissionExpensesWithinEmploymentExpenses
    @SplitDividendsWithinSlips
    @CppPensionFromEarliestAge
    @Pre1986BalanceWithinItsLosses
    @SelfEmployedMonthsKnown
    @SelfEmployedWithPayWorked
    public static class Taxpayer implements Identifiable<PersonId> {

        @NotNull
        @NotBlank
        PersonId id;

        @Nullable
        String name;

        /** On December 31. */
        @FormLine(form = T1, line = "province of residence", name = "Province or territory of residence on December 31")
        @NotNull
        @Builder.Default
        Province province = Province.DEFAULT;

        // Filled from birthDate before validation, so @NotNull reports a taxpayer with neither.
        @SuppressWarnings("MultipleNullnessAnnotations")
        @NotNull(message = "must not be null without a birthDate")
        @Min(0)
        @Max(120)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Integer age;

        @FormLine(form = T1, line = "date of birth", name = "Date of birth")
        @Nullable
        LocalDate birthDate;

        public Optional<Integer> findAge() {
            return Optional.ofNullable(age);
        }

        @JsonIgnore
        public int getAge() {
            return findAge().orElseThrow(() -> new IllegalStateException("Taxpayer " + id + " has no age"));
        }

        /** The age given, else the age attained in the year ({@link TaxpayerIncome#ageAttained}). */
        public Taxpayer withAgeIn(Year year) {
            if (age != null || birthDate == null) {
                return this;
            }
            return withAge(TaxpayerIncome.ageAttained(year, birthDate, dateOfDeath));
        }

        /** Line 19700: Schedule 3's lines' total, whose inclusion rate × is the taxable part. */
        @JsonIgnore
        public Money getTotalCapitalGains() {
            return sharesGainOrLoss
                    .plus(realEstateGainOrLoss)
                    .plus(bondsGainOrLoss)
                    .plus(personalUseGain)
                    .plus(slipCapitalGains)
                    .plus(getSlipCapitalGainsFromT5())
                    .plus(trustCapitalGains)
                    .plus(getSlipCapitalGainsFromT3());
        }

        public Optional<LocalDate> findDateOfDeath() {
            return Optional.ofNullable(dateOfDeath);
        }

        public Optional<Integer> findPensionableMonths() {
            return Optional.ofNullable(pensionableMonths);
        }

        public Optional<YearMonth> findCppElectedToStop() {
            return Optional.ofNullable(cppElectedToStop);
        }

        public Optional<YearMonth> findCppElectionRevoked() {
            return Optional.ofNullable(cppElectionRevoked);
        }

        public Optional<YearMonth> findCppRetirementPensionFirstPayment() {
            return Optional.ofNullable(cppRetirementPensionFirstPayment);
        }

        /**
         * Their joint election with their spouse as the pensioner (Form T1032, s. 60.03(1), (3): each pensioner "may
         * file only one joint election", so each may split to the other). Empty: chosen by policy.pensionSplit.
         */
        @JsonProperty
        @Valid
        @Getter(AccessLevel.NONE)
        @Nullable
        PensionSplitElection t1032;

        public Optional<PensionSplitElection> findT1032() {
            return Optional.ofNullable(t1032);
        }

        public Optional<PayDeductions> findPayDeductions() {
            return Optional.ofNullable(payDeductions);
        }

        /**
         * Salary and bonuses: CPP and EI are worked out on it.
         */
        @FormLine(form = T1, line = "10100", name = "Employment income", precision = Precision.CENTS)
        @FormLine(form = T4, line = "14", name = "Employment income", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money employmentIncome = Money.ZERO;

        /**
         * The year's union, professional or like dues deducted under s. 8(1)(i), as paid less what is reimbursed or
         * reimbursable and less what s. 8(5) excludes. Past employment income, the excess is an employment loss.
         */
        @FormLine(
                form = T1,
                line = "21200",
                name = "Annual union, professional, or like dues",
                precision = Precision.CENTS)
        @FormLine(form = T4, line = "44", name = "Union dues", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "8(1)(i)", name = "Dues and other expenses of performing duties")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money unionDues = Money.ZERO;

        /**
         * The year's employment expenses deducted under s. 8 (Form T777's total, certified by the employer on T2200, s.
         * 8(10)): a commission employee's, travel, a motor vehicle's, supplies, a home office. One amount: the request
         * has none of the facts each kind's limit reads (docs/model/personal-tax.md, Scope).
         */
        @FormLine(form = T1, line = "22900", name = "Other employment expenses", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money employmentExpenses = Money.ZERO;

        /**
         * Of employmentExpenses, those deducted as a commission employee under s. 8(1)(f) (T777's, as a commission
         * employee): minimum tax adds back half of the rest (s. 127.52(1)(j)(i)), none of these.
         */
        @FormLine(
                form = T691,
                line = "Part 1 line 70",
                name = "Employment expenses claimed and calculated as a commission employee (excluding amounts claimed"
                        + " as a salaried employee)",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money commissionEmployeeExpenses = Money.ZERO;

        /**
         * Disability supports deduction claimed on T1 line 21500 (Form T929, ITA s. 64): deducted in computing net
         * income (line 23600) and added back by half for minimum tax (s. 127.52(1)(j)(vi), T691 Part 1 line 55).
         */
        @FormLine(form = T1, line = "21500", name = "Disability supports deduction", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "64", name = "Disability supports deduction")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money disabilitySupportsDeduction = Money.ZERO;

        /**
         * Moving expenses claimed on T1 line 21900 for an eligible relocation (Form T1-M, ITA s. 62(1)): deducted in
         * computing net income (line 23600) and added back by half for minimum tax (s. 127.52(1)(j)(iv), T691 Part 1
         * line 56).
         */
        @FormLine(form = T1, line = "21900", name = "Moving expenses", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "62(1)", name = "Moving expenses")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money movingExpenses = Money.ZERO;

        /**
         * No EI premiums (e.g. an owner-manager with more than 40% of the voting shares).
         */
        boolean eiExempt;

        /**
         * CPP and EI as deducted from the year's pay (its T4s). Empty: worked out from employmentIncome, as one
         * employer's for the whole year.
         */
        @JsonProperty
        @Valid
        @Getter(AccessLevel.NONE)
        @Nullable
        PayDeductions payDeductions;

        /**
         * Without payDeductions, in a year CPP covers only some months of (the 18th or 70th birthday's, a death's, one
         * with disabledMonths, a cppElectedToStop or a cppElectionRevoked in it): the pay received in the months CPP
         * covers (CPP Act ss. 12(1), 17, 19), from the month after the 18th birthday to the month of the 70th or of
         * death, through the month an election to stop is made in or from the month after it's revoked in, and outside
         * the disabled months. Other years: all of employmentIncome.
         */
        @FormLine(form = T4, line = "26", name = "CPP/QPP pensionable earnings", precision = Precision.CENTS)
        @PositiveOrZero
        @Nullable
        Money pensionableEarnings;

        /**
         * Without payDeductions, in those years: the months CPP covers, which prorate its basic exemption and
         * maximums (T4127's PM; in the year of an election to stop, those before the month it's made in, s. 17(b); of
         * its revocation, those after the month it's revoked in, s. 17(c)). Empty: from birthDate, dateOfDeath,
         * disabledMonths, cppElectedToStop and cppElectionRevoked.
         */
        @FormLine(
                form = T4127,
                line = "PM",
                name = "Total number of months during which CPP and/or QPP contributions are required to be deducted")
        @Min(0)
        @Max(12)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Integer pensionableMonths;

        /**
         * Without payDeductions: the months of the year excluded from the contributory period by reason of disability
         * (a CPP or QPP disability pension payable for them): none of the pay received in them is contributory (CPP Act
         * s. 12(1)(b)), and the year's basic exemption and maximums are prorated by the months left (ss. 17(a),
         * 17.1(a), 19(a)). Empty: none.
         */
        @FormLine(form = T1_SCHEDULE_8, line = "Part 2 (b)", name = "Receiving a CPP or QPP disability pension")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "12(1)(b)", name = "Contributory salary and wages")
        @Builder.Default
        Set<@NotNull @Min(1) @Max(12) Integer> disabledMonths = Set.of();

        /**
         * Without payDeductions: the month an election to stop contributing was made in (form CPT30, from 65 to 70
         * while a retirement pension is payable, CPP Act s. 12(1)(c)), in effect from the next (s. 12(1.1)(b)): no CPP
         * on the pay received after it. In its year the basic exemption and maximums are prorated by the months before
         * it (s. 17(b), 17.1(b), 19(b)); one made in an earlier year leaves none of the year's pay contributory until
         * it's revoked (cppElectionRevoked). Empty: none in effect.
         */
        @FormLine(form = CPT30, line = "Part C", name = "Election to stop making CPP contributions")
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "50372",
                name = "Election to stop contributing to the CPP on self-employment earnings")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "12(1)(c)(ii)", name = "Contributory salary and wages")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth cppElectedToStop;

        /**
         * Without payDeductions: the month cppElectedToStop, made in an earlier year, was revoked in (form CPT30 Part
         * D), ceasing to have effect from the next (CPP Act s. 12(1.1)(c)): the pay received after it contributory
         * again. In its year the basic exemption and maximums are prorated by the months after it, less those after 70
         * or a death (s. 17(c), 17.1(c), 19(c)). Empty: not revoked.
         */
        @FormLine(form = CPT30, line = "Part D", name = "Revocation of a prior election")
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "50374",
                name = "Revocation of a prior election to stop contributing to the CPP on self-employment earnings")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "12(1.1)(c)", name = "Election")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth cppElectionRevoked;

        /**
         * Without payDeductions: the month their CPP or QPP retirement pension is first paid for, payable from its
         * beginning (CPP Act s. 62(2)). In its year the basic exemption is s. 19(d)'s, despite (a) to (c): that of the
         * months before it, increased where the contributory pay exceeds the YMPE of those months; a birthDate is asked
         * for ((d)(i)(B) reads the months after 70). Empty: none becomes payable in the year.
         */
        @FormLine(form = T1_SCHEDULE_8, line = "Part 2 note", name = "Started receiving CPP retirement benefits")
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "19(d)", name = "Basic exemption")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth cppRetirementPensionFirstPayment;

        /**
         * A RRIF's or LIF's taxable payments (a LIF being a locked-in RRIF, taxed as one: T4040): placed on line 11500
         * from the age the pension income amount takes them (s. 118(3), (7) "pension income" (a)(iii)), on line 13000
         * before, and in eligible pension income. One received as a consequence of a spouse's death is
         * pensionPlanIncome (s. 118(7) "qualified pension income" (b)).
         */
        @FormLine(form = T4RIF, line = "16", name = "Taxable amounts", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money rrifPayments = Money.ZERO;

        /** s. 118(7) "qualified pension income", s. 60.03(1); on line 11500 at any age. */
        @FormLine(form = T1, line = "11500", name = "Other pensions and superannuation", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money pensionPlanIncome = Money.ZERO;

        /**
         * Benefits under the United States' social security legislation received in the year, Medicare premiums paid
         * from them included: taxed as though CPP benefits (so not pension income for the pension income amount or a
         * split, s. 118(8)(b)), on line 11500, with 15% of them exempt and deducted on line 25600 (s. 110(1)(f)(i)).
         */
        @FormLine(form = T1, line = "11500", name = "Other pensions and superannuation", precision = Precision.CENTS)
        @Statute(
                act = Act.CANADA_UNITED_STATES_TAX_CONVENTION,
                section = "XVIII(5)(a)",
                name = "Pensions and Annuities")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money usSocialSecurityBenefits = Money.ZERO;

        /**
         * Income tax paid to a U.S. state on usSocialSecurityBenefits (the convention covers only the U.S. federal tax,
         * Art. II): non-business-income tax less its part relating to s. 110(1)(f)(i)'s exempt share (s. 126(7) (i)),
         * credited with the other foreign tax; not deductible under s. 20(11) or (12), the benefits being neither
         * business nor property income. Its portion of the benefits is usSocialSecurityBenefitsStateTaxed.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "126(7)", name = "non-business-income tax")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money usSocialSecurityStateTaxPaid = Money.ZERO;

        /**
         * The portion of usSocialSecurityBenefits the state's tax was imposed on: "deemed to be income from a separate
         * source" (s. 126(6)(c)), not tax-exempt income, so U.S. qualifying income less its exempt share (s.
         * 126(9)(a)(i)); the rest stays tax-exempt income, left out (s. 126(9)(a)(iii)). Given with the tax, at most
         * the benefits; nil without it.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "126(6)(c)", name = "Rules of construction")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money usSocialSecurityBenefitsStateTaxed = Money.ZERO;

        /**
         * Meets s. 110(1)(h)(i) (resident in Canada continuously, and receiving U.S. social security benefits each
         * year, since before 1996) or (ii) (the surviving spouse of one who did, resident since the death, the benefits
         * received by either each year since before 1996): 35% of usSocialSecurityBenefits more is deducted on line
         * 25600.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "110(1)(h)", name = "U.S. social security benefits")
        boolean usSocialSecurityBenefitsSinceBefore1996;

        /**
         * Interest and other investment income, Canadian and foreign (foreign before the tax withheld abroad).
         */
        @FormLine(form = T1, line = "12100", name = "Interest and other investment income", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money interestAndInvestmentIncome = Money.ZERO;

        /** From abroad (T2209). */
        @FormLine(form = T5, line = "15", name = "Foreign income", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money foreignNonBusinessIncome = Money.ZERO;

        /**
         * Foreign tax withheld on it: credited (federal, then provincial); above 15% of it, deducted.
         */
        @FormLine(form = T5, line = "16", name = "Foreign tax paid", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money foreignNonBusinessTaxPaid = Money.ZERO;

        /**
         * The part of line 23200 deducted under s. 20(12) ("any amount that the taxpayer claims that does not exceed
         * the non-business-income tax paid"), at most the foreign tax paid less what s. 20(11) deducts, only that tax's
         * rest credited (s. 126(7)). Empty: chosen, the least that leaves none of the tax neither credited nor deducted
         * (docs/model/personal-tax.md, Foreign tax).
         */
        @FormLine(form = T1, line = "23200", name = "Other deductions", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "20(12)", name = "Foreign non-business income tax deduction")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money foreignNonBusinessIncomeTaxDeducted;

        public Optional<Money> findForeignNonBusinessIncomeTaxDeducted() {
            return Optional.ofNullable(foreignNonBusinessIncomeTaxDeducted);
        }

        /**
         * The part of the foreign tax left after s. 20(11) and (12) claimed as the federal credit (s. 126(1)(a), "such
         * part ... as the taxpayer may claim"): line 40500 is the least of it and what s. 126(1) allows (T2209 line 3),
         * past that taken to it with a warning; at most T2209 line 1. The province's credit reads what s. 126(1)
         * allows, whatever is claimed. Empty: chosen, in full (line 1).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "126(1)", name = "Foreign tax credit")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money foreignTaxCreditClaimed;

        /**
         * Pays non-business-income tax to credit (s. 126(1)(a)): on the foreign income, or a U.S. state's on the U.S.
         * social security benefits.
         */
        public boolean paysForeignNonBusinessTax() {
            return foreignNonBusinessTaxPaid.isPositive()
                    || getSlipForeignTaxPaid().isPositive()
                    || usSocialSecurityStateTaxPaid.isPositive();
        }

        public Optional<Money> findForeignTaxCreditClaimed() {
            return Optional.ofNullable(foreignTaxCreditClaimed);
        }

        /** Negative: a loss. On the final return, as first filed: before rentalTerminalLossTransferred. */
        @FormLine(form = T1, line = "12600", name = "Net rental income", precision = Precision.CENTS)
        @NotNull
        @Builder.Default
        Money rentalIncome = Money.ZERO;

        /**
         * Each business carried on alone, its Form T2125 (one a business): its net income on T1 line 13500, 13700 or
         * 13900, CPP on line 27 (Schedule 8 Parts 4 and 5).
         */
        @Builder.Default
        List<@Valid @NotNull T2125> businesses = List.of();

        /**
         * On the final return, the part of the graduated rate estate's terminal loss of a class of the rental property
         * whose rents rentalIncome holds (s. 20(16)) the legal representative elects deductible in computing the
         * deceased's income for their last taxation year (s. 164(6)(b), (d)): deducted in computing their income from
         * that property, so line 12600 less it (the T776 takes a rental property's terminal loss; T1-ADJ, s.
         * 164(6)(e)), what passes the rents a rental loss. No amount of it may an earlier year deduct (s. 164(6)(f)).
         * Refused positive on a person not dying in the year.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "164(6)(d)",
                name = "Graduated rate estate's terminal loss carried back")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money rentalTerminalLossTransferred = Money.ZERO;

        @FormLine(form = T1, line = "12900", name = "RRSP income", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money rrspIncome = Money.ZERO;

        /** Taxable FHSA withdrawals and holder cessation amounts (T4FHSA boxes 22 and 26; ITA s. 146.6(6)). */
        @FormLine(
                form = T1,
                line = "12905",
                name = "Taxable first home savings account (FHSA) income",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money fhsaIncome = Money.ZERO;

        /**
         * Taxable FHSA beneficiary distributions and security-for-a-loan amounts (T4FHSA boxes 24, 26 and 28; ITA s.
         * 146.6(11), (14)).
         */
        @FormLine(form = T1, line = "12906", name = "Taxable FHSA income – other", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money fhsaOtherIncome = Money.ZERO;

        /**
         * Other taxable income, e.g. LIF payments under 65.
         */
        @FormLine(form = T1, line = "13000", name = "Other income", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money otherIncome = Money.ZERO;

        /**
         * The GIS and the Allowance received: in net income (which the credits and benefits read), not taxed.
         */
        @FormLine(form = T1, line = "14600", name = "Net federal supplements paid", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money netFederalSupplements = Money.ZERO;

        @FormLine(form = T1, line = "11400", name = "CPP or QPP benefits", precision = Precision.CENTS)
        @FormLine(form = T4A_P, line = "20", name = "Taxable CPP benefits", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money cppBenefits = Money.ZERO;

        /**
         * Of cppBenefits, the CPP disability pension: earned income for the child care expense deduction (s. 63(3)).
         */
        @FormLine(
                form = T1,
                line = "11410",
                name = "Disability benefits included on line 11400",
                precision = Precision.CENTS)
        @FormLine(form = T4A_P, line = "16", name = "Disability benefit", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money cppDisabilityBenefits = Money.ZERO;

        /** Before any recovery tax. */
        @FormLine(form = T1, line = "11300", name = "Old age security pension", precision = Precision.CENTS)
        @FormLine(form = T4A_OAS, line = "18", name = "Taxable pension paid", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money oasPension = Money.ZERO;

        /**
         * Each employer's T4 boxes 16, 16A, 18, 24 and 26, for Schedule 8 Part 3 or Part 5 (with self-employment) and
         * T2204: mutually exclusive with payDeductions.
         */
        @Builder.Default
        List<@Valid @NotNull T4Slip> t4Slips = List.of();

        /**
         * The T5 slips the year's dividends came on, a payer each (a corporation, an account): the return grosses their
         * boxes 24 and 10 up (lines 12000 and 12010) and takes their federal credit (line 40425). A payer's two slips
         * are two entries.
         */
        @Builder.Default
        List<@Valid @NotNull T5Slip> t5Slips = List.of();

        /** The T3 slips a trust's dividends came on, its boxes 49 and 23: on the same lines as the T5s'. */
        @Builder.Default
        List<@Valid @NotNull T3Slip> t3Slips = List.of();

        /**
         * Of the slips' boxes 24 and 49, the dividends that are split income (TOSI, Form T1206): taxed at the top rates
         * apart from the brackets, with only the dividend tax credit.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"split income\"", name = "Split income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money splitEligibleDividends = Money.ZERO;

        /** Of the slips' boxes 10 and 23, those that are split income. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"split income\"", name = "Split income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money splitNonEligibleDividends = Money.ZERO;

        /**
         * Of line 13000's other income, what a trust paid or made payable out of a private corporation's dividends but
         * didn't designate (s. 104(13)(a), T3 box 26): split income at the top rates apart from the brackets, with no
         * dividend tax credit.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"split income\"", name = "Split income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money splitOtherIncome = Money.ZERO;

        /** The slips' eligible dividends in all (T5 box 24, T3 box 49), split income's too. */
        @JsonIgnore
        public Money getSlipEligibleDividends() {
            return DividendSlip.sum(t5Slips, t3Slips, DividendSlip::getEligibleDividends);
        }

        /** The slips' other dividends in all (T5 box 10, T3 box 23), split income's too. */
        @JsonIgnore
        public Money getSlipNonEligibleDividends() {
            return DividendSlip.sum(t5Slips, t3Slips, DividendSlip::getNonEligibleDividends);
        }

        /** The T5 slips' Canadian interest (box 13, T1 line 12100). */
        @JsonIgnore
        public Money getSlipInterest() {
            if (t5Slips.isEmpty()) {
                return Money.ZERO;
            }
            Money total = Money.ZERO;
            for (int i = 0; i < t5Slips.size(); i++) {
                total = total.plus(t5Slips.get(i).getInterest());
            }
            return total;
        }

        /** The T5 and T3 slips' foreign non-business income (T5 box 15, T3 box 25; T1 line 12100). */
        @JsonIgnore
        public Money getSlipForeignIncome() {
            if (t5Slips.isEmpty() && t3Slips.isEmpty()) {
                return Money.ZERO;
            }
            Money total = Money.ZERO;
            for (int i = 0; i < t5Slips.size(); i++) {
                total = total.plus(t5Slips.get(i).getForeignIncome());
            }
            for (int i = 0; i < t3Slips.size(); i++) {
                total = total.plus(t3Slips.get(i).getForeignNonBusinessIncome());
            }
            return total;
        }

        /** The T5 and T3 slips' foreign non-business-income tax paid (T5 box 16, T3 box 34). */
        @JsonIgnore
        public Money getSlipForeignTaxPaid() {
            if (t5Slips.isEmpty() && t3Slips.isEmpty()) {
                return Money.ZERO;
            }
            Money total = Money.ZERO;
            for (int i = 0; i < t5Slips.size(); i++) {
                total = total.plus(t5Slips.get(i).getForeignTaxPaid());
            }
            for (int i = 0; i < t3Slips.size(); i++) {
                total = total.plus(t3Slips.get(i).getForeignNonBusinessIncomeTaxPaid());
            }
            return total;
        }

        /** Total foreign non-business income, slipped and unslipped. */
        @JsonIgnore
        public Money getTotalForeignNonBusinessIncome() {
            return foreignNonBusinessIncome.plus(getSlipForeignIncome());
        }

        /** Total foreign non-business-income tax paid, slipped and unslipped. */
        @JsonIgnore
        public Money getTotalForeignNonBusinessTaxPaid() {
            return foreignNonBusinessTaxPaid.plus(getSlipForeignTaxPaid());
        }

        /** The T5 slips' capital gains dividends (box 18, Schedule 3 line 17400). */
        @JsonIgnore
        public Money getSlipCapitalGainsFromT5() {
            if (t5Slips.isEmpty()) {
                return Money.ZERO;
            }
            Money total = Money.ZERO;
            for (int i = 0; i < t5Slips.size(); i++) {
                total = total.plus(t5Slips.get(i).getCapitalGainsDividends());
            }
            return total;
        }

        /** The T3 slips' capital gains (box 21, Schedule 3 line 17600, s. 104(21)). */
        @JsonIgnore
        public Money getSlipCapitalGainsFromT3() {
            if (t3Slips.isEmpty()) {
                return Money.ZERO;
            }
            Money total = Money.ZERO;
            for (int i = 0; i < t3Slips.size(); i++) {
                total = total.plus(t3Slips.get(i).getCapitalGains());
            }
            return total;
        }

        /** The T3 slips' qualifying pension income (box 31, T1 line 11500, s. 104(27)). */
        @JsonIgnore
        public Money getSlipQualifyingPensionIncome() {
            if (t3Slips.isEmpty()) {
                return Money.ZERO;
            }
            Money total = Money.ZERO;
            for (int i = 0; i < t3Slips.size(); i++) {
                total = total.plus(t3Slips.get(i).getQualifyingPensionIncome());
            }
            return total;
        }

        /** The T3 slips' other income past box 31 (box 26 less box 31, T1 line 13000). */
        @JsonIgnore
        public Money getSlipOtherIncome() {
            if (t3Slips.isEmpty()) {
                return Money.ZERO;
            }
            Money total = Money.ZERO;
            for (int i = 0; i < t3Slips.size(); i++) {
                var s = t3Slips.get(i);
                total = total.plus(
                        s.getOtherIncome().minus(s.getQualifyingPensionIncome()).atLeastZero());
            }
            return total;
        }

        /** The slips' eligible dividends that aren't split income: on line 12000 at the brackets. */
        @JsonIgnore
        public Money getEligibleDividends() {
            return getSlipEligibleDividends().minus(splitEligibleDividends);
        }

        /** The slips' other dividends that aren't split income. */
        @JsonIgnore
        public Money getNonEligibleDividends() {
            return getSlipNonEligibleDividends().minus(splitNonEligibleDividends);
        }

        /** Publicly traded shares, mutual fund units and other shares (a loss negative). */
        @FormLine(form = T1_SCHEDULE_3, line = "13200", name = "Total gain or loss", precision = Precision.CENTS)
        @NotNull
        @Builder.Default
        Money sharesGainOrLoss = Money.ZERO;

        /** Real estate, depreciable property and other properties (a loss negative). */
        @FormLine(
                form = T1_SCHEDULE_3,
                line = "13800",
                name = "Total gain or loss on real estate",
                precision = Precision.CENTS)
        @NotNull
        @Builder.Default
        Money realEstateGainOrLoss = Money.ZERO;

        /** Bonds, debentures, promissory notes and other similar properties (a loss negative). */
        @FormLine(
                form = T1_SCHEDULE_3,
                line = "15300",
                name = "Total gain or loss on bonds",
                precision = Precision.CENTS)
        @NotNull
        @Builder.Default
        Money bondsGainOrLoss = Money.ZERO;

        /** Personal-use property: a gain only (a loss on it is nil, s. 40(2)(g)(iii)). */
        @FormLine(
                form = T1_SCHEDULE_3,
                line = "15800",
                name = "Total gain on personal-use property",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money personalUseGain = Money.ZERO;

        /** From T5, T5013 and T4PS slips (a T5's box 18). */
        @FormLine(
                form = T1_SCHEDULE_3,
                line = "17400",
                name = "Capital gains or losses from T5, T5013 and T4PS slips",
                precision = Precision.CENTS)
        @NotNull
        @Builder.Default
        Money slipCapitalGains = Money.ZERO;

        /** From T3 slips (box 21: a mutual fund trust's distributions). */
        @FormLine(
                form = T1_SCHEDULE_3,
                line = "17600",
                name = "Capital gains or losses from T3 slips",
                precision = Precision.CENTS)
        @NotNull
        @Builder.Default
        Money trustCapitalGains = Money.ZERO;

        /**
         * Capital gains on gifts of publicly listed securities to qualified donees (Form T1170 column 7 lines 68230 and
         * 68250): nil taxable inclusion for regular tax (s. 38(a.1)) and no 25% s. 118.1(1) B addition to the donation
         * limit; 30% included in adjusted taxable income for minimum tax (s. 127.52(1)(d.1), Form T691 Part 1 lines 24
         * to 26). Losses on gifted securities remain in sharesGainOrLoss (s. 38(b)).
         */
        @FormLine(
                form = T691,
                line = "Part 1 line 24",
                name = "Capital gains on gifts of publicly listed securities",
                precision = Precision.CENTS)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "38(a.1)",
                name = "Taxable capital gain on gift of qualifying securities")
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "127.52(1)(d.1)",
                name = "Gifted securities capital gains in adjusted taxable income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money giftedSecuritiesCapitalGains = Money.ZERO;

        /**
         * Net capital losses of other years not yet applied, as assessed: one balance for each year a loss was incurred
         * in, keyed by that year (the loss year), as CRA keeps them (T4037 ch. 5, "Keep separate balances of unapplied
         * net capital losses for each year"). Each is the allowable part at its loss year's inclusion rate: the law's,
         * one-half for every loss year the request may give (s. 38(a)), or a stress case's from its year; line 25300
         * deducts it at the year's rate (s. 111(1.1)(a): the balance claimed × the year's rate ÷ the loss year's, to
         * the cent). Applied oldest first (s. 111(3)(b)(ii)): the year's claim takes each balance at the year's rate,
         * the last one taken in part, what is taken coming off it at its own rate (the part claimed × the loss year's
         * rate ÷ the year's, to the cent; all of it where the claim covers it). A loss year from 1988 to 2000, whose
         * rate was not one-half, is refused (docs/model/README.md, Scope); so are the year itself, whose own loss the
         * return works out (Schedule 3 line 19900), and a year more than three after it (s. 111(1)(b)): a later year's
         * is a loss carried back, as a reassessment of the year adds it.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(8) \"net capital loss\"", name = "Net capital loss")
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        @Builder.Default
        Map<Year, @NotNull @PositiveOrZero Money> netCapitalLosses = Map.of();

        /**
         * The pre-1986 capital loss balance for the year (s. 111(8); T4037 ch. 5, "your pre-1986 capital loss balance
         * available"): the net capital losses incurred before May 23, 1985 not yet applied (those of the loss years
         * before 1986 among netCapitalLosses, at most them), less the capital gains deductions claimed since. With it,
         * what line 25300 claims past the year's taxable gains comes off other income, up to the least of $2,000, the
         * balance and what is left of the losses (s. 111(1.1)(b)); not in the year of death or the year before, where
         * all of it may (s. 111(2)(b)). The response's carriedForward gives next year's: the balance less what the
         * year claimed of those loss years' losses.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "111(8) \"pre-1986 capital loss balance\"",
                name = "Pre-1986 capital loss balance")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money pre1986CapitalLossBalance = Money.ZERO;

        /**
         * Whether a loss year's net capital loss is one a pre-1986 capital loss balance is of (s. 111(8): A's, of the
         * years ending before 1985, and B's, of 1985).
         */
        static boolean inPre1986Balance(Year lossYear) {
            return lossYear.isBefore(LossRules.current().getPre1986CapitalLossBalanceBefore());
        }

        /**
         * Non-capital losses of other years not yet applied, as assessed: one balance for each year a loss was incurred
         * in, keyed by that year (the loss year), as netCapitalLosses are. Line 25200 deducts them from taxable income,
         * after the net capital losses, the oldest first (s. 111(3)(b)(i)). The year itself, whose own loss the return
         * works out, and a year more than three after it are refused: a later year's is a loss carried back, as a
         * reassessment of the year adds it, deducted after the earlier years'.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
        @Builder.Default
        Map<Year, @NotNull @PositiveOrZero Money> nonCapitalLosses = Map.of();

        /**
         * Of netCapitalLosses, what line 25300 claims (s. 111(1)(b), "such portion as the taxpayer may claim"), at the
         * year's inclusion rate: at most the balances, each at the year's rate (s. 111(1.1)(a)), refused past; deducted
         * up to the year's taxable gains (s. 111(1.1)(a); whole in the year of death and the year before, s.
         * 111(2)(b); with a pre-1986 capital loss balance, up to the least of $2,000 and it more, s. 111(1.1)(b)), past
         * net income a non-capital loss (s. 111(8) E(b)), the whole claim off the balances, oldest
         * first (s. 111(3)(a)(i.1), (b)(ii)). Empty: chosen, the most the year can use. The final return's own year's
         * loss is claimed after it, as without a claim.
         */
        @FormLine(form = T1, line = "25300", name = "Net capital losses of other years", precision = Precision.CENTS)
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money netCapitalLossesClaimed;

        public Optional<Money> findNetCapitalLossesClaimed() {
            return Optional.ofNullable(netCapitalLossesClaimed);
        }

        /**
         * Of nonCapitalLosses, what line 25200 claims (s. 111(1)(a)): at most the balances, refused past; past the
         * taxable income the other deductions leave, taken to it; the whole claim off the balances, the oldest first
         * (s. 111(3)(a)(i), (b)(i)). Empty: chosen, the most the year can use.
         */
        @FormLine(form = T1, line = "25200", name = "Non-capital losses of other years", precision = Precision.CENTS)
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money nonCapitalLossesClaimed;

        public Optional<Money> findNonCapitalLossesClaimed() {
            return Optional.ofNullable(nonCapitalLossesClaimed);
        }

        /**
         * In the year of death or the year before, of the year's own net capital loss (Schedule 3 line 19900, at the
         * year's rate), what the year deducts on line 25300 against any income (s. 111(1)(b) as s. 111(2)(a) reads it:
         * "net capital losses for all taxation years not claimed ... for any other taxation year"), after every balance
         * of earlier years (s. 111(3)(b)(ii)); the rest is the T1A's to carry back. Refused positive on a person
         * neither dying in the year nor the next. Empty: chosen with the carry-back.
         */
        @FormLine(form = T1, line = "25300", name = "Net capital losses of other years", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(2)", name = "Year of death")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money netCapitalLossForYearClaimed;

        public Optional<Money> findNetCapitalLossForYearClaimed() {
            return Optional.ofNullable(netCapitalLossForYearClaimed);
        }

        /**
         * On the final return, the parts of the graduated rate estate's capital losses the legal representative elects
         * to be the deceased's, in full (before the inclusion rate): deemed capital losses of the deceased in their
         * last taxation year (s. 164(6)(c)), no amount of which an earlier year may deduct (s. 164(6)(f)). The estate's
         * T3 Schedule 1 line 1646 (no T1 line has it). Refused positive on a person not dying in the year.
         */
        @FormLine(
                form = T3_SCHEDULE_1,
                line = "1646",
                name = "Total capital losses transferred under subsection 164(6)",
                precision = Precision.CENTS)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "164(6)(c)",
                name = "Part of graduated rate estate's loss carried back")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money capitalLossesTransferred = Money.ZERO;

        /**
         * On the final return, the part of the graduated rate estate's terminal loss (the undepreciated capital cost of
         * a class it wholly disposed of, s. 20(16)) the legal representative elects to be deductible in computing the
         * deceased's income for their last taxation year (s. 164(6)(b), (d)), of a class whose business or property has
         * no income on the return (a rental property's whose rents it holds is rentalTerminalLossTransferred): a loss
         * from that source (s. 3(d), s. 9(2)). No amount of it may an earlier year deduct (s. 164(6)(f)). No T1 or T3
         * line has it: the election is made by letter with a T1-ADJ (T4013). Refused positive on a person not dying in
         * the year.
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "164(6)(d)",
                name = "Graduated rate estate's terminal loss carried back")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money terminalLossTransferred = Money.ZERO;

        /**
         * Of the minimum tax carried forward and not expired, what line 40427 claims (s. 120.2(1), "may be deducted"):
         * at most it, refused past; past what s. 120.2(1)(b) lets the year deduct, taken to it. Empty: chosen, the most
         * the year can use.
         */
        @FormLine(form = T1, line = "40427", name = "Minimum tax carryover", precision = Precision.CENTS)
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money minimumTaxCarryoverClaimed;

        public Optional<Money> findMinimumTaxCarryoverClaimed() {
            return Optional.ofNullable(minimumTaxCarryoverClaimed);
        }

        /**
         * The year's own losses carried back to the three years before (Form T1A), each line granted no more than what
         * the lines before it leave of the year's loss; the year's closing losses (the response's carriedForward) are
         * after them. The earlier years' returns take them among their losses carried in. With precedingYears, the
         * lines of a kind left out are chosen, and lines past the year's loss, to a year the person didn't file in or
         * for a person who died in one of them are refused; without them, nothing is carried back that isn't given,
         * and lines past the loss are cut.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        T1ALossCarryback lossCarryback;

        public Optional<T1ALossCarryback> findLossCarryback() {
            return Optional.ofNullable(lossCarryback);
        }

        @FormLine(form = T1, line = "20800", name = "RRSP deduction", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money rrspDeduction = Money.ZERO;

        /** FHSA deduction claimed from Schedule 15 line 57 (ITA s. 146.6(5)). */
        @FormLine(form = T1, line = "20805", name = "FHSA deduction", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money fhsaDeduction = Money.ZERO;

        /**
         * Additional 20% Part X.5 tax on RESP accumulated income payments (Form T1172, ITA s. 204.94(2)), added on T1
         * line 41800 into net federal tax (line 42000).
         */
        @FormLine(form = T1, line = "41800", name = "Special taxes", precision = Precision.CENTS)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "204.94(2)",
                name = "Additional tax on accumulated income payments")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money respAipAdditionalTax = Money.ZERO;

        /**
         * Carrying charges: interest on money borrowed to invest and investment counsel fees (ITA s. 20(1)(c), (bb)),
         * deducted in computing net income.
         */
        @FormLine(
                form = T1,
                line = "22100",
                name = "Carrying charges, interest expenses and other expenses",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money carryingCharges = Money.ZERO;

        /**
         * The part of carryingCharges applicable to foreign non-business income (ITA ss. 4(1)(a), 4(3), 126(1)(b)(i)):
         * deducted from foreign non-business income in T2209 line 43300 and provincial foreign tax credit limits, at
         * most carryingCharges.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "126(1)", name = "Foreign tax credit")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money foreignCarryingCharges = Money.ZERO;

        /**
         * What they repaid a corporation of loans that were income in an earlier year (ITA s. 15(2)): deducted in
         * computing net income (s. 20(1)(j), T1 line 23200).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "20(1)(j)", name = "Shareholder's loan repaid")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money shareholderLoanRepaid = Money.ZERO;

        /**
         * Alternative minimum tax not yet recovered (T691 Part 8 line 1), by the year paid: that of the seven years
         * before is recovered, oldest first (s. 120.2(1)(a)); older has expired. The response's carriedForward gives
         * what's left and what expired.
         */
        @FormLine(
                form = T691,
                line = "Part 8 line 1",
                name = "Minimum tax carryover from previous years",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.2(1)", name = "Minimum tax carry-over")
        @Builder.Default
        Map<Year, @NotNull @PositiveOrZero Money> minimumTaxCarriedForward = Map.of();

        /**
         * On a final return, salary or wages owed at death for a pay period ended before it (rights or things, s.
         * 70(2)): on the final return or, by election, on a separate return with its own personal amounts (s. 118(1),
         * (2), 118.93), whichever leaves less tax.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money employmentIncomeOwedAtDeath = Money.ZERO;

        /**
         * The legal representative's election to file a separate return of the rights or things (s. 70(2)): present,
         * given (elected, the salary owed at death on it with its own personal amounts, unless its elected is false).
         * Refused without salary owed at death. Absent: chosen, elected where it leaves the household less tax.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return")
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        RightsOrThingsReturn rightsOrThingsReturn;

        public Optional<RightsOrThingsReturn> findRightsOrThingsReturn() {
            return Optional.ofNullable(rightsOrThingsReturn);
        }

        @JsonIgnore
        public RightsOrThingsReturn getRightsOrThingsReturn() {
            return findRightsOrThingsReturn()
                    .orElseThrow(() -> new IllegalStateException("Taxpayer " + id + " has no rights or things return"));
        }

        /**
         * Beside a separate return of rights or things, what the final return claims of the amounts listed in s. 118.93
         * (and the province's counterpart), one total of the credits both returns claim, the gifts' among them: each
         * field given stands as given; each absent is claimed in full on the final return (the deceased's own
         * entitlement), but those absent together never past what the total leaves after every claim given on either
         * return (these, rightsOrThingsReturn.claims, the gifts claims: the person's giftsClaimed absent counted at the
         * most the final return can claim, the separate return's absent at none) and the final return's tuition, taken
         * in the order lines 33200, 31600, 31800, 31260, 31400, the CPP and EI amounts, 31300, 31270 (the province's
         * the same with its own lines and total; docs/model/personal-tax.md, Conventions, s. 118.93's one total).
         * Refused without the separate return elected, with giftsClaimed (use the person's giftsClaimed), with a line
         * past what the final return may deduct, or where the claims given alone pass the total. Absent (with
         * rightsOrThingsReturn.claims absent too): of the ways policy.finalReturnClaims weighs, the one leaving the
         * household the least tax: the final return's least of the s. 118.3 and s. 118.2 amounts that leaves its tax as
         * all of them would, or all the s. 118.3 amounts on it; and, with line 33200 first on the final return or all
         * of it on the separate return, the final return's least of the other listed lines that leaves its tax as all
         * of them would, or this field's own default (each absent), the separate return the rest of one return's total;
         * each way under every option of the household's claims (docs/model/personal-tax.md, Final returns and
         * rights-or-things returns).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.93", name = "Credits in separate returns")
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        SeparateReturnClaims finalReturnClaims;

        public Optional<SeparateReturnClaims> findFinalReturnClaims() {
            return Optional.ofNullable(finalReturnClaims);
        }

        /**
         * The Canada workers benefit's basic advances paid them for the year (RC210 box 10): of a sixth of the
         * preceding year's benefit deemed paid in each of July and October and the next January (ITA s. 122.72(1),
         * (4)), the basic amount's. Paid out already, so a return takes them back from the year's benefit (s.
         * 117(2.1)): of a couple, the basic CWB claimant's, both spouses' box 10 (Schedule 6 lines 44 and 45).
         */
        @FormLine(
                form = T1_SCHEDULE_6,
                line = "38120",
                name = "Total basic ACWB paid to you",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.72(1)", name = "Canada workers benefit advance payments")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money basicAdvancedWorkersBenefit = Money.ZERO;

        /**
         * The disability supplement's advances paid them for the year (RC210 box 11), which their own return takes back
         * (s. 117(2.1)(b), Schedule 6 line 47), a couple's other spouse's too.
         */
        @FormLine(
                form = T1_SCHEDULE_6,
                line = "38122",
                name = "Total ACWB disability supplement paid to you",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.72(1)", name = "Canada workers benefit advance payments")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money advancedWorkersBenefitDisabilitySupplement = Money.ZERO;

        /**
         * Enrolled as a full-time student at a designated educational institution for a total of more than 13 weeks in
         * the year: excluded from the Canada workers benefit and not an eligible spouse unless the individual has an
         * eligible dependant at the end of the year (ITA s. 122.7(1) "ineligible individual" (b), Schedule 6).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "122.7(1) \"ineligible individual\"",
                name = "Ineligible individual (Canada workers benefit)")
        boolean fullTimeStudentOver13Weeks;

        /** RC210's boxes 10 and 11. */
        @JsonIgnore
        public WorkersBenefitAdvancesPaid getAdvancesPaid() {
            return WorkersBenefitAdvancesPaid.builder()
                    .basic(basicAdvancedWorkersBenefit)
                    .disabilitySupplement(advancedWorkersBenefitDisabilitySupplement)
                    .build();
        }

        /** Withheld from pay, pensions and benefits in the year (the slips' income tax deducted). */
        @FormLine(form = T1, line = "43700", name = "Total income tax deducted", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money incomeTaxDeducted = Money.ZERO;

        /** Contributed from pay past the year's maximum (T2204). */
        @FormLine(form = T1, line = "44800", name = "CPP or QPP overpayment", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money cppOverpayment = Money.ZERO;

        /** Premiums from pay past the year's maximum (T2204). */
        @FormLine(
                form = T1,
                line = "45000",
                name = "Employment insurance (EI) overpayment",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eiOverpayment = Money.ZERO;

        @FormLine(form = T1, line = "47600", name = "Tax paid by instalments", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money instalmentsPaid = Money.ZERO;

        /** The preceding year's instalment bases, one a tax: the prior-year option's (s. 156(1)(a)(ii)). */
        @NotNull
        @Valid
        @Builder.Default
        InstalmentBases instalmentBasesLastYear = InstalmentBases.NONE;

        /**
         * The preceding year's split-pension deduction, as the pensioner elected it on T1032 with this year's spouse:
         * an optimal split keeps near it where the couple's tax ties within five cents (PensionSplitting.LeastTax).
         */
        @FormLine(
                form = T1,
                line = "21000",
                name = "Deduction for elected split-pension amount",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money splitPensionDeductionLastYear = Money.ZERO;

        /** The second preceding year's instalment bases: the no-calculation option's (s. 156(1)(b)). */
        @NotNull
        @Valid
        @Builder.Default
        InstalmentBases instalmentBasesYearBefore = InstalmentBases.NONE;

        /**
         * The preceding year's net tax owing (tax payable less tax withheld and the credits deemed paid): whether
         * instalments are required, and CRA's reminders. Never below nil (s. 257 on s. 156.1(1)'s formula): refused
         * below it, where an instalment base may be (instalmentBasesLastYear.provincial).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "156.1(1) \"net tax owing\"", name = "Net tax owing")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money netTaxOwingLastYear = Money.ZERO;

        /** The second preceding year's: the same test, and the reminders' (s. 161(4.01)(d)); never below nil. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "156.1(1) \"net tax owing\"", name = "Net tax owing")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money netTaxOwingYearBefore = Money.ZERO;

        /**
         * The CPP contributions required on the preceding year's self-employed earnings (its Schedule 8 Part 4 line 14
         * or Part 5 line 47): the prior-year option for this year's contributions by instalments (CPP Act s.
         * 33(3)(a)(ii)), and the no-calculation option's (b)(ii).
         */
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "33(3)", name = "Other persons")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money selfEmployedContributionsLastYear = Money.ZERO;

        /** The second preceding year's: the no-calculation option's (CPP Act s. 33(3)(b)). */
        @Statute(act = Act.CANADA_PENSION_PLAN, section = "33(3)", name = "Other persons")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money selfEmployedContributionsYearBefore = Money.ZERO;

        /**
         * The day they died, in the year: their final return (no minimum tax, donations up to all of net income, and
         * net capital losses, the year's and those carried in, off any income: s. 111(2)); a death after October and
         * before the next May puts the balance-due day six months after it (s. 248(1) "balance-due day" (b)). The
         * spouse who outlives it in the year was unmarried at a time in it (s. 118(1)(b)), and it ends the deceased's
         * months for the pension split (s. 60.03(1) C).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "248(1) \"balance-due day\"", name = "Balance-due day")
        @Nullable
        LocalDate dateOfDeath;

        @Statute(act = Act.INCOME_TAX_ACT, section = "118.3(1)", name = "Credit for mental or physical impairment")
        boolean disability;

        /**
         * Whether their return claims the disability amount for self (T1 line 31600, s. 118.3(1)): false declines it so
         * attendant care or nursing-home expenses under s. 118.2(2)(b), (c) or (d) may be claimed instead (s.
         * 118.3(1)(c)). Refused when true without disability. Absent: claimed when disability is true.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.3(1)", name = "Credit for mental or physical impairment")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean claimsDisabilityAmount;

        public Optional<Boolean> findClaimsDisabilityAmount() {
            return Optional.ofNullable(claimsDisabilityAmount);
        }

        /**
         * Eligible medical expenses incurred for this taxpayer, each naming the taxpayer who paid it (ITA s. 118.2(1)
         * B(d)): self, or spouse when couple is true.
         */
        @FormLine(
                form = T1,
                line = "33099",
                name = "Medical expenses for self, spouse or common-law partner, and children under 18")
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.2(1)", name = "Medical expense credit")
        @Builder.Default
        List<@Valid @NotNull MedicalExpense> medicalExpenses = List.of();

        /**
         * Claiming the spouse amount for them, the other adds the infirmity amount (s. 118(1)(a) C) and the caregiver
         * amount past it (s. 118(1)(d)(ii)(A), (e): line 30425).
         */
        boolean infirm;

        /**
         * Supports the spouse: the spouse amount is theirs to claim (ITA s. 118(1)(a)); both of a couple may be named,
         * and neither named means neither supports the other.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118(1)", name = "Personal credits")
        boolean supportsSpouse;

        /**
         * Whether their return claims the spouse amount (T1 line 30300, s. 118(1)(a) "may be deducted"): false leaves
         * the entitlement for a province's like credit. Refused where they have no spouse in the year, beside the
         * eligible dependant amount, or where they are not named as supporting their spouse (supportsSpouse). Empty:
         * chosen, at most one of a couple claiming it, the one leaving the household the least tax.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118(1)", name = "Personal credits")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean claimsSpouseAmount;

        public Optional<Boolean> findClaimsSpouseAmount() {
            return Optional.ofNullable(claimsSpouseAmount);
        }

        /**
         * Where the province's like credits are their own choice among the federal entitlements, whether their return
         * claims the province's spouse amount: true, it does; false, the province's amount for an eligible dependant
         * for the dependant whose claims name them as provincialEligibleDependantClaimantId, or neither where none
         * does. Refused in a province whose credits follow the federal claim, and where the return's entitlements leave
         * no such claim. Empty: chosen, the greatest amounts, the federal claim on a tie.
         */
        @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "spouseAmount")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean claimsProvincialSpouseAmount;

        public Optional<Boolean> findClaimsProvincialSpouseAmount() {
            return Optional.ofNullable(claimsProvincialSpouseAmount);
        }

        /** claimsProvincialSpouseAmount, the separate return of rights or things' where {@code rightsOrThings}. */
        public Optional<Boolean> findClaimsProvincialSpouseAmount(boolean rightsOrThings) {
            return rightsOrThings
                    ? findRightsOrThingsReturn().flatMap(RightsOrThingsReturn::findClaimsProvincialSpouseAmount)
                    : findClaimsProvincialSpouseAmount();
        }

        /**
         * Where their income is the couple's higher: the weeks of the year the child care expenses were incurred in and
         * throughout which the other was a student, infirm, confined or living apart through a breakdown of their union
         * (s. 63(2) C(i)), which let them deduct the children's periodic amounts for each.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "63(2)", name = "Child care expenses of the higher income")
        @Min(0)
        @Max(53)
        int weeksSupportingPersonUnavailable;

        /**
         * Child care expenses paid in the year by this taxpayer, per eligible child (Form T778 Part A, ITA s. 63(1),
         * (3)). Supporting persons pool what either paid (s. 63(1)(b)); others deduct only what they paid. Also reduces
         * the child's under-18 disability supplement past the care expense threshold (s. 118.3(1) C(a)).
         */
        @FormLine(form = T778, line = "Part A", name = "Child care expenses paid")
        @Statute(act = Act.INCOME_TAX_ACT, section = "63(1)", name = "Child care expenses")
        @Builder.Default
        List<@Valid @NotNull ChildCarePayment> childCarePayments = List.of();

        /**
         * Gifts made in the year that only their return claims: those made when the other in the request wasn't their
         * spouse (common-law partners aren't through a breakdown's separation of at least 90 days, from its first day,
         * s. 248(1); a married couple living apart are still spouses), which the household's donations don't pool (s.
         * 118.1(1) "total charitable gifts" (c)(i)(A): made by the individual, or the individual's spouse).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money ownGifts = Money.ZERO;

        /**
         * Their own gifts of the five years before not yet claimed, by the year made: those made when the other in the
         * request wasn't their spouse, which only their return claims (s. 118.1(1) "total charitable gifts" (c)(i)(A),
         * the donor's status at the gift), with the household's carried forward, oldest first (s. 118.1(2.1)). The
         * response's carriedForward gives what's left.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
        @Builder.Default
        Map<Year, @NotNull @PositiveOrZero Money> ownGiftsCarriedForward = Map.of();

        /**
         * The gifts their return claims (Schedule 9 line 34000, s. 118.1(3) "there may be deducted"), the final
         * return's too: at most their own gifts and the household's, refused past, and with the other's claim at most
         * the household's (their own claimed first); past line 9's limit, taken to it. Empty: chosen, one of them
         * claiming the household's gifts, each return what its federal tax can use. On a death, the separate return of
         * rights or things claims what the final return's limit leaves.
         */
        @FormLine(
                form = T1_SCHEDULE_9,
                line = "34000",
                name = "Charitable donations up to the limit",
                precision = Precision.CENTS)
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money giftsClaimed;

        public Optional<Money> findGiftsClaimed() {
            return Optional.ofNullable(giftsClaimed);
        }

        /**
         * Of the household's donations, the gifts made by them before they died: with their ownGifts, what the year
         * before may claim (s. 118.1(1) "total charitable gifts" (c)(i)(B): a gift made "by the individual in the year
         * in which the individual dies"). Read on a final return only. That each was made on or before the day of death
         * is the caller's to say: the request doesn't date a gift.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money giftsMadeByThem = Money.ZERO;

        /**
         * On a final return, the year before's gifts claimed as reassessed for the gifts of the year of death (Schedule
         * 9 line 34000 of the preceding year, s. 118.1(3); reassessed under s. 152(6)(c)), its earlier years' gifts
         * first (s. 118.1(2.1)); past that year's line 9 limit, taken to it; past the gifts it may claim, refused.
         * Empty: chosen.
         */
        @FormLine(
                form = T1_SCHEDULE_9,
                line = "34000",
                name = "Charitable donations up to the limit",
                precision = Precision.CENTS)
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money giftsClaimedInYearBefore;

        public Optional<Money> findGiftsClaimedInYearBefore() {
            return Optional.ofNullable(giftsClaimedInYearBefore);
        }

        @JsonIgnore
        public Money getGiftsClaimedInYearBefore() {
            return findGiftsClaimedInYearBefore()
                    .orElseThrow(
                            () -> new IllegalStateException("Taxpayer " + id + " claims no gifts in the year before"));
        }

        /**
         * Their graduated rate estate's gifts (a gift by their will is the estate's, s. 118.1(5)) that the legal
         * representative brings to this return: on a final return or the year before it alone, refused on another;
         * only this return's, never the household's, and taken after every other gift its claim can take (s.
         * 118.1(2.1)). The response's carriedForward.estateGifts gives what the return leaves the estate's T3s. That
         * s. 118.1(5.1) applies (made within 60 months of the death, of property the estate took on it) is the
         * caller's to say: the request doesn't date a gift.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money estateGifts = Money.ZERO;

        /**
         * The estate's gifts this return may claim: s. 118.1(1) "total charitable gifts" (c)(i)(C) reaches "the
         * taxation year in which the individual dies or the preceding taxation year" alone; on another return none
         * (estateGifts refused there), counting in no pool.
         */
        @JsonIgnore
        public Money getEstateGiftsItMayClaim() {
            return findDateOfDeath().isPresent() || diesNextYear ? estateGifts : Money.ZERO;
        }

        /**
         * Dies the next year: donations count up to all of net income, as in the year of death.
         */
        boolean diesNextYear;

        /**
         * Each eligible child (under 18 when the adoption order is issued or recognized, s. 118.01(1)) whose adoption
         * period ended in the year and whose credit this return claims: each up to the year's maximum. A child's whole
         * credit is on one return: s. 118.01(3) lets two who adopt the child divide it, which the request can't
         * express.
         */
        @FormLine(form = T1, line = "31300", name = "Adoption expenses")
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.01(2)", name = "Adoption expense credit")
        @Builder.Default
        List<@Valid @NotNull Adoption> adoptions = List.of();

        /**
         * The fees for their tuition paid in respect of the year that s. 118.5(1) allows (over $100 at each
         * institution, s. 118.5(1.1)): Schedule 11's eligible tuition fees. The Canada training credit's reduction (s.
         * 118.5(1.2)) isn't expressible: the request has no training credit.
         */
        @FormLine(
                form = T1_SCHEDULE_11,
                line = "32000",
                name = "Eligible tuition fees paid to Canadian educational institutions",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.5(1)", name = "Tuition credit")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eligibleTuitionFees = Money.ZERO;

        /**
         * The unused federal tuition amount at the end of the year before, as the notice of assessment gives it
         * (Schedule 11's carry-forward): claimed before the year's fees, as far as the tax takes it. The response's
         * carriedForward gives what's left.
         */
        @FormLine(
                form = T1_SCHEDULE_11,
                line = "9",
                name = "Unused federal tuition from your notice of assessment",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.61(2)", name = "Deduction of carryforward")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money tuitionCarriedForward = Money.ZERO;

        /**
         * The province's unused tuition and education credits at the end of the year before, as its notice of
         * assessment gives them, as an amount (the credit ÷ the province's lowest rate): claimed as far as its tax
         * takes it, by the province's own Act (the notice of assessment already reflects any prior-year residency
         * conditions of the province's Act, and the province's rules apply only to its year-end residents). The
         * response's carriedForward gives what's left.
         */
        @FormLineByJurisdiction(
                by = ProvincialTuitionCarriedIn.class,
                method = "tuitionCarriedIn",
                precision = Precision.CENTS)
        @StatuteByJurisdiction(by = ProvincialTuitionCarriedIn.class, method = "tuitionCarriedIn")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money provincialTuitionCarriedForward = Money.ZERO;

        /**
         * Of the year's tuition amount, what they designate for their spouse in a couple (s. 118.8 A), else for a
         * parent or grandparent (s. 118.9), as an amount: the transfer is the lesser of it and the year's fees up to
         * $5,000 less what their own tax takes (s. 118.81), and comes off their carry-forward (s. 118.61(1) E). A
         * married student's transfer to a parent isn't expressible.
         */
        @FormLine(
                form = T1_SCHEDULE_11,
                line = "32700",
                name = "Federal tuition amount transferred",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.81", name = "Tuition credit transferred")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money tuitionDesignated = Money.ZERO;

        /**
         * One for each child or grandchild who designates this return the only one for the year (s. 118.9), their
         * spouse claiming nothing for them: the amount on their Schedule 11, each up to $5,000 (s. 118.81(a)).
         */
        @FormLine(
                form = T1,
                line = "32400",
                name = "Tuition amount transferred from a child or grandchild",
                precision = Precision.CENTS)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "118.9",
                name = "Transfer of tuition credit to a parent or grandparent")
        @Builder.Default
        List<@NotNull @PositiveOrZero Money> tuitionTransfersFromChildren = List.of();

        /**
         * A qualifying home acquired in the year (s. 118.05(1): the first in five years for them and their spouse, or
         * one for a related person with a disability): the part of s. 118.05(3)'s $10,000 this return claims, all of it
         * where they alone claim the home's; two entitled for one home divide it (s. 118.05(4)).
         */
        @FormLine(form = T1, line = "31270", name = "Home buyers' amount", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.05(3)", name = "Home buyers' tax credit")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money homeBuyersAmount = Money.ZERO;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Adoption {

        /**
         * s. 118.01(2) C: s. 118.01(1) "eligible adoption expense", paid for expenses incurred in the adoption period.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.01(2)", name = "Adoption expense credit")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eligibleAdoptionExpenses = Money.ZERO;

        /**
         * D: the reimbursements and other assistance anyone is or was entitled to for them, but what is in income and
         * not deductible in computing taxable income.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.01(2)", name = "Adoption expense credit")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money reimbursements = Money.ZERO;

        /** C − D, before the year's maximum. */
        Money net() {
            return eligibleAdoptionExpenses.minus(reimbursements).atLeastZero();
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class SeparationIncome {

        @NotNull
        @NotBlank
        PersonId personId;

        /**
         * With any split income added back (ITA s. 118(4)(a.2)), before the period's RRSP deduction and OAS recovery
         * when rrspPremiumsWhileMarried or oasPensionWhileMarried is given.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Given
        Money income = Money.ZERO;

        /** RRSP premiums paid while married before the separation (s. 146(5) with s. 118(1)(a) C.1). */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Given
        Money rrspPremiumsWhileMarried = Money.ZERO;

        /** OAS pension received while married before the separation, for prorating s. 60(w) / s. 180.2(2) recovery. */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Given
        Money oasPensionWhileMarried = Money.ZERO;
    }

    /**
     * A separate return of rights or things, elected (s. 70(2)), with the spouse amount or an amount for an eligible
     * dependant it claims (s. 70(2)(c), s. 118(4)(a): one of them, for one person).
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @JsonSerialize
    public static class RightsOrThingsReturn {

        /**
         * Whether the legal representative elects the separate return (s. 70(2)): false, given as not elected, the
         * salary owed at death on the final return, nothing else of this return given.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return")
        @Builder.Default
        boolean elected = true;

        /**
         * Whether the separate return claims the spouse amount (line 30300): true, it does (the final return's, or the
         * one a person supporting their spouse was entitled to there); false, it claims the amount for an eligible
         * dependant whose claims name the person as its rightsOrThingsEligibleDependantClaimantId, or neither where
         * none does. Refused where true for one not supporting their spouse or beside such a dependant, and where the
         * returns can't file it: an amount for an eligible dependant beside the final return's spouse amount, or for
         * one another in the home claims or is entitled to without agreeing (s. 118(4)(b)), or neither where the final
         * return claims one. Empty: chosen, the claim leaving the separate return the least tax, the final return's on
         * a tie, an amount for an eligible dependant only for a dependant whose claims are absent (a dependant's claims
         * given name who claims it, rightsOrThingsEligibleDependantClaimantId: left out, nobody).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118(4)(a)", name = "One person only")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean claimsSpouseAmount;

        public Optional<Boolean> findClaimsSpouseAmount() {
            return Optional.ofNullable(claimsSpouseAmount);
        }

        /**
         * The separate return's, as the person's claimsProvincialSpouseAmount, its dependant named by
         * rightsOrThingsProvincialEligibleDependantClaimantId.
         */
        @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "spouseAmount")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Boolean claimsProvincialSpouseAmount;

        public Optional<Boolean> findClaimsProvincialSpouseAmount() {
            return Optional.ofNullable(claimsProvincialSpouseAmount);
        }

        /**
         * What the separate return claims of the provisions capped across final and separate returns (s. 118.93 and
         * the province's counterpart), one total of the credits both returns claim, the gifts' among them: each line
         * given stands as given; beside claims given (these or finalReturnClaims), the final return's lines absent are
         * claimed first, then the lines absent here take the rest of the total (every listed amount one return with the
         * rights or things could deduct, its tuition among them, with the gifts' credit the two returns leave at the
         * lowest rate) less the final return's claims (its tuition among them) and the lines given: giftsClaimed absent
         * first, then in the order line 33200, 31600, 31800, 31260, 31400, the CPP and EI amounts, 31300, 31270, each
         * within the deceased's entitlement on the final return's figures (whatever the final return claims of it) and,
         * but line 33200, one return's (the province's apart; docs/model/personal-tax.md, Conventions, s. 118.93's one
         * total); the tuition lines absent nil. Refused when the separate return isn't elected, past the separate
         * return's entitlement on any line, or where the claims given alone pass the total.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.93", name = "Credits in separate returns")
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        SeparateReturnClaims claims;

        public Optional<SeparateReturnClaims> findClaims() {
            return Optional.ofNullable(claims);
        }

        @JsonIgnore
        public SeparateReturnClaims getClaims() {
            return findClaims()
                    .orElseThrow(
                            () -> new IllegalStateException("The rights or things return's claims aren't written"));
        }
    }

    /**
     * What a final return ({@code finalReturnClaims}) or a separate return of rights or things
     * ({@code rightsOrThingsReturn.claims}) claims of the provisions capped together across returns (ITA s. 118.93 and
     * the province's counterpart). Every field is optional: on the final return, absent means claimed in full up to
     * what one return's total leaves ({@link Taxpayer#finalReturnClaims}); on the separate return, absent takes the
     * rest of one return's total ({@link RightsOrThingsReturn#claims}).
     */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    @JsonSerialize
    public static class SeparateReturnClaims {

        /** The person's own disability amount claimed on this return (line 31600, s. 118.3(1)). */
        @FormLine(form = T1, line = "31600", name = "Disability amount for self", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.3(1)", name = "Credit for mental or physical impairment")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money disabilityAmount;

        public Optional<Money> findDisabilityAmount() {
            return Optional.ofNullable(disabilityAmount);
        }

        /** The disability amount transferred from dependants claimed on this return (line 31800, s. 118.3(2)). */
        @FormLine(
                form = T1,
                line = "31800",
                name = "Disability amount transferred from a dependant",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.3(2)", name = "Dependant having impairment")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money disabilityAmountTransferredFromDependant;

        public Optional<Money> findDisabilityAmountTransferredFromDependant() {
            return Optional.ofNullable(disabilityAmountTransferredFromDependant);
        }

        /** The allowable amount of medical expenses claimed on this return (line 33200, s. 118.2(1)). */
        @FormLine(form = T1, line = "33200", name = "Allowable amount of medical expenses", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.2(1)", name = "Medical expense credit")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money allowableMedicalExpenses;

        public Optional<Money> findAllowableMedicalExpenses() {
            return Optional.ofNullable(allowableMedicalExpenses);
        }

        /** The Canada employment amount claimed on this return (line 31260, s. 118(10)). */
        @FormLine(form = T1, line = "31260", name = "Canada employment amount", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118(10)", name = "Canada employment credit")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money canadaEmploymentAmount;

        public Optional<Money> findCanadaEmploymentAmount() {
            return Optional.ofNullable(canadaEmploymentAmount);
        }

        /** The tuition amount claimed on this return (line 32300, ss. 118.5(1), 118.61(2)). */
        @FormLine(form = T1, line = "32300", name = "Your federal tuition amount", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.5(1)", name = "Tuition credit")
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.61(2)", name = "Deduction of carryforward")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money tuitionAmount;

        public Optional<Money> findTuitionAmount() {
            return Optional.ofNullable(tuitionAmount);
        }

        /** The tuition amount transferred from a child or grandchild claimed on this return (line 32400, s. 118.9). */
        @FormLine(
                form = T1,
                line = "32400",
                name = "Tuition amount transferred from a child or grandchild",
                precision = Precision.CENTS)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "118.9",
                name = "Transfer of tuition credit to a parent or grandparent")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money tuitionTransferredFromChild;

        public Optional<Money> findTuitionTransferredFromChild() {
            return Optional.ofNullable(tuitionTransferredFromChild);
        }

        /** The home buyers' amount claimed on this return (line 31270, s. 118.05(3)). */
        @FormLine(form = T1, line = "31270", name = "Home buyers' amount", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.05(3)", name = "Home buyers' tax credit")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money homeBuyersAmount;

        public Optional<Money> findHomeBuyersAmount() {
            return Optional.ofNullable(homeBuyersAmount);
        }

        /** Adoption expenses claimed on this return (line 31300, s. 118.01(2)). */
        @FormLine(form = T1, line = "31300", name = "Adoption expenses", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.01(2)", name = "Adoption expense credit")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money adoptionExpenses;

        public Optional<Money> findAdoptionExpenses() {
            return Optional.ofNullable(adoptionExpenses);
        }

        /** The pension income amount claimed on this return (line 31400, s. 118(3)). */
        @FormLine(form = T1, line = "31400", name = "Pension income amount", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118(3)", name = "Pension credit")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money pensionAmount;

        public Optional<Money> findPensionAmount() {
            return Optional.ofNullable(pensionAmount);
        }

        /** Base CPP contributions (employment and self-employed) and EI premiums claimed on this return (lines 30800, 31000 and 31200, s. 118.7). */
        @FormLine(
                form = T1,
                line = "30800",
                name = "Base CPP or QPP contributions through employment income",
                precision = Precision.CENTS)
        @FormLine(
                form = T1,
                line = "31000",
                name = "Base CPP or QPP contributions on self-employment income and other earnings",
                precision = Precision.CENTS)
        @FormLine(
                form = T1,
                line = "31200",
                name = "Employment insurance premiums through employment",
                precision = Precision.CENTS)
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "118.7",
                name = "Credit for EI and QPIP premiums and CPP contributions")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money cppEiAmounts;

        public Optional<Money> findCppEiAmounts() {
            return Optional.ofNullable(cppEiAmounts);
        }

        /**
         * Charitable gifts claimed on the separate return (Schedule 9 line 34000, s. 118.1(3)), the legal
         * representative's split of them with the final return's giftsClaimed (s. 118.93): separate return only;
         * refused on finalReturnClaims (use giftsClaimed on the person). Empty: chosen, what the final return's claim
         * leaves, as far as the separate return's federal tax can use it within what s. 118.93's one total leaves after
         * the final return's claims (its lines left out claimed first) and this return's lines given
         * (policy.giftsClaimed).
         */
        @FormLine(
                form = T1_SCHEDULE_9,
                line = "34000",
                name = "Charitable donations up to the limit",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(3)", name = "Deduction by individuals for gifts")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money giftsClaimed;

        public Optional<Money> findGiftsClaimed() {
            return Optional.ofNullable(giftsClaimed);
        }

        /**
         * Other payments deduction claimed on this return (line 25000, s. 110(1)(f)), shared with the other return
         * under s. 114.2.
         */
        @FormLine(form = T1, line = "25000", name = "Other payments deduction", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "110(1)(f)", name = "Deductions for payments")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money otherPaymentsDeduction;

        public Optional<Money> findOtherPaymentsDeduction() {
            return Optional.ofNullable(otherPaymentsDeduction);
        }

        /**
         * Treaty-exempt share of U.S. social security benefits claimed on this return (part of line 25600, s.
         * 110(1)(f)(i)), shared with the other return under s. 114.2.
         */
        @FormLine(form = T1, line = "25600", name = "Additional deductions", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "110(1)(f)", name = "Deductions for payments")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money treatyExemptDeduction;

        public Optional<Money> findTreatyExemptDeduction() {
            return Optional.ofNullable(treatyExemptDeduction);
        }

        /**
         * Additional 35% U.S. social security deduction claimed on this return (part of line 25600, s. 110(1)(h)),
         * shared with the other return under s. 114.2.
         */
        @FormLine(form = T1, line = "25600", name = "Additional deductions", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "110(1)(h)", name = "U.S. social security benefits")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money usSocialSecurityDeduction;

        public Optional<Money> findUsSocialSecurityDeduction() {
            return Optional.ofNullable(usSocialSecurityDeduction);
        }

        /** The province's own disability amount claimed on this return. */
        @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "ownDisabilityAmount")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money provincialDisabilityAmount;

        public Optional<Money> findProvincialDisabilityAmount() {
            return Optional.ofNullable(provincialDisabilityAmount);
        }

        /** The province's disability amount transferred from dependants claimed on this return. */
        @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "dependantDisabilityAmount")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money provincialDisabilityAmountTransferredFromDependant;

        public Optional<Money> findProvincialDisabilityAmountTransferredFromDependant() {
            return Optional.ofNullable(provincialDisabilityAmountTransferredFromDependant);
        }

        /** The province's allowable amount of medical expenses claimed on this return. */
        @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "medicalExpenseAmount")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money provincialAllowableMedicalExpenses;

        public Optional<Money> findProvincialAllowableMedicalExpenses() {
            return Optional.ofNullable(provincialAllowableMedicalExpenses);
        }

        /** The province's unused tuition and education amount claimed on this return. */
        @FormLineByJurisdiction(
                by = PersonalTax.Provincial.class,
                method = "tuitionClaimed",
                precision = Precision.CENTS)
        @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "tuitionClaimed")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money provincialTuitionAmount;

        public Optional<Money> findProvincialTuitionAmount() {
            return Optional.ofNullable(provincialTuitionAmount);
        }

        /** The province's adoption expenses claimed on this return. */
        @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "adoptionExpensesAmount")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money provincialAdoptionExpenses;

        public Optional<Money> findProvincialAdoptionExpenses() {
            return Optional.ofNullable(provincialAdoptionExpenses);
        }

        /** The province's pension income amount claimed on this return. */
        @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "pensionAmount")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money provincialPensionAmount;

        public Optional<Money> findProvincialPensionAmount() {
            return Optional.ofNullable(provincialPensionAmount);
        }

        /** The province's CPP and EI amounts claimed on this return. */
        @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "cppEiAmounts")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money provincialCppEiAmounts;

        public Optional<Money> findProvincialCppEiAmounts() {
            return Optional.ofNullable(provincialCppEiAmounts);
        }
    }

    /** A pensioner's joint election to split their pension income with their spouse (Form T1032). */
    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class PensionSplitElection {

        /**
         * The split-pension amount the pensioner elects (s. 60.03(1), "not exceeding" T1032 line 21's maximum): their
         * line 21000 deduction, the spouse's line 11600. Refused past line 21, or without a spouse or pension income to
         * split.
         */
        @FormLine(form = Form.T1032, line = "22", name = "Elected split-pension amount", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "60.03(1) \"split-pension amount\"", name = "Split-pension amount")
        @NotNull
        @PositiveOrZero
        Money splitPensionAmount;
    }

    /**
     * Form T2125, one business carried on alone in the request's year, its fiscal period the calendar year (s.
     * 249.1(1)). Each amount is the line's as the form has it; what the form doesn't hold (a partnership's lines, Part
     * 5's 5A to 9943) is out of scope (docs/model/README.md, Scope).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @SalesTaxWithinGrossSales
    @CostOfGoodsSoldOfBusinessIncome
    public static class T2125 {

        @FormLine(form = Form.T2125, line = "Part 1", name = "Business name")
        @Nullable
        String name;

        /** Which T1 lines its gross and net incomes go on, and whether Part 3A or 3B; left out, business income. */
        @NotNull
        @Builder.Default
        T2125.Type type = T2125.Type.BUSINESS;

        /**
         * With the GST/HST collected or collectible: Part 3A's for business or commission income, Part 3B's for
         * professional.
         */
        @FormLine(
                form = Form.T2125,
                line = "3A",
                name = "Gross sales, commissions, or fees",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T2125,
                line = "3H",
                name = "Gross professional fees including work-in-progress (WIP) and GST/HST collected or collectible",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money grossSales = Money.ZERO;

        /** Included in grossSales. */
        @FormLine(
                form = Form.T2125,
                line = "3B",
                name = "GST/HST, provincial sales tax, returns, allowances, discounts, and GST/HST adjustments",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T2125,
                line = "3I",
                name = "GST/HST, provincial sales tax, returns, allowances, discounts, and GST/HST adjustments",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money salesTaxAndAdjustments = Money.ZERO;

        /**
         * Under the quick method: the government assistance it gives is this less quickMethodTaxRemitted (s. 12(1)(x)).
         */
        @FormLine(
                form = Form.T2125,
                line = "3D",
                name = "GST/HST collected or collectible on sales, commissions, and fees eligible for the quick method",
                precision = Precision.CENTS)
        @FormLine(
                form = Form.T2125,
                line = "3K",
                name = "GST/HST collected or collectible on professional fees eligible for the quick method",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money quickMethodTaxCollected = Money.ZERO;

        @FormLine(form = Form.T2125, line = "3E", name = "GST/HST remitted", precision = Precision.CENTS)
        @FormLine(form = Form.T2125, line = "3L", name = "GST/HST remitted", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money quickMethodTaxRemitted = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8290", name = "Reserves deducted last year", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money reservesDeductedLastYear = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8230", name = "Other income", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money otherIncome = Money.ZERO;

        /** Part 3D, the business part of the costs: business or commission income alone. */
        @FormLine(form = Form.T2125, line = "8300", name = "Opening inventory", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money openingInventory = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8320", name = "Purchases during the year", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money purchases = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8340", name = "Direct wage costs", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money directWageCosts = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8360", name = "Subcontracts", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money subcontracts = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8450", name = "Other costs", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money otherCosts = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8500", name = "Closing inventory", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money closingInventory = Money.ZERO;

        /** Part 4, the business part only (s. 18(1)(a), (h)). */
        @FormLine(form = Form.T2125, line = "8521", name = "Advertising", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money advertising = Money.ZERO;

        /**
         * Food, beverages and entertainment paid, the business part: line 8523 takes 50% of it (s. 67.1(1); the amount
         * paid, the reasonable part of it, s. 67.1(1)(b), asserted by the filer).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "67.1(1)", name = "Expenses for food, beverages and entertainment")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money mealsAndEntertainment = Money.ZERO;

        /**
         * A long-haul truck driver's food and beverages paid during eligible travel periods, the business part: line
         * 8523 takes the specified percentage of it (s. 67.1(1.1), (5)).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "67.1(5) \"specified percentage\"",
                name = "Long-haul truck drivers' meals")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money longHaulTruckDriverMeals = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8590", name = "Bad debts", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money badDebts = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8690", name = "Insurance", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money insurance = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8710", name = "Interest and bank charges", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money interestAndBankCharges = Money.ZERO;

        @FormLine(
                form = Form.T2125,
                line = "8760",
                name = "Business taxes, licences, and memberships",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money businessTaxesLicencesAndMemberships = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8810", name = "Office expenses", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money officeExpenses = Money.ZERO;

        @FormLine(
                form = Form.T2125,
                line = "8811",
                name = "Office stationery and supplies",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money officeStationeryAndSupplies = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8860", name = "Professional fees", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money professionalFees = Money.ZERO;

        @FormLine(
                form = Form.T2125,
                line = "8871",
                name = "Management and administration fees",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money managementAndAdministrationFees = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8910", name = "Rent", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money rent = Money.ZERO;

        @FormLine(form = Form.T2125, line = "8960", name = "Repairs and maintenance", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money repairsAndMaintenance = Money.ZERO;

        @FormLine(form = Form.T2125, line = "9060", name = "Salaries, wages, and benefits", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money salariesWagesAndBenefits = Money.ZERO;

        @FormLine(form = Form.T2125, line = "9180", name = "Property taxes", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money propertyTaxes = Money.ZERO;

        @FormLine(form = Form.T2125, line = "9200", name = "Travel expenses", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money travelExpenses = Money.ZERO;

        @FormLine(form = Form.T2125, line = "9220", name = "Utilities", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money utilities = Money.ZERO;

        @FormLine(form = Form.T2125, line = "9224", name = "Fuel costs", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money fuelCosts = Money.ZERO;

        @FormLine(
                form = Form.T2125,
                line = "9275",
                name = "Delivery, freight, and express",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money deliveryFreightAndExpress = Money.ZERO;

        @FormLine(form = Form.T2125, line = "9281", name = "Motor vehicle expenses", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money motorVehicleExpenses = Money.ZERO;

        /** Claimed as the filer chooses (Reg. 1100(1)), given. */
        @FormLine(form = Form.T2125, line = "9936", name = "Capital cost allowance (CCA)", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money capitalCostAllowance = Money.ZERO;

        @FormLine(form = Form.T2125, line = "9270", name = "Other expenses", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money otherExpenses = Money.ZERO;

        /**
         * Part 7, a work space in the home that is the principal place of business or used only to earn the business
         * income and regularly to meet clients (s. 18(12)(a)): the business part of its expenses (7A to 7G less the
         * personal part). Limited to the business's income before it (s. 18(12)(b)), the rest carried to the next year.
         */
        @FormLine(
                form = Form.T2125,
                line = "7J",
                name = "Subtotal: Amount 7H minus amount 7I",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money workSpaceInHomeExpenses = Money.ZERO;

        @FormLine(
                form = Form.T2125,
                line = "7K",
                name = "Capital cost allowance (business part only)",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money workSpaceInHomeCapitalCostAllowance = Money.ZERO;

        /** Last year's line 7O (s. 18(12)(c)). */
        @FormLine(
                form = Form.T2125,
                line = "7L",
                name = "Amount carried forward from previous year",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money workSpaceInHomeCarriedForward = Money.ZERO;

        /**
         * What a T2125's income is: business income (Part 3A, T1 lines 13499 and 13500), professional income (Part 3B,
         * 13699 and 13700) or commission income (Part 3A, 13899 and 13900).
         */
        public enum Type {
            BUSINESS,
            PROFESSIONAL,
            COMMISSION;

            /** Whether its sales are Part 3B's and Part 3D isn't filled ("If you have business income"). */
            public boolean professional() {
                return this == PROFESSIONAL;
            }
        }
    }

    /**
     * One employer's T4 slip boxes used by Schedule 8 Part 3 or Part 5 (CPP contributions and pensionable earnings)
     * and Form T2204 (EI premiums and insurable earnings).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class T4Slip {

        @FormLine(form = T4, line = "16", name = "Employee's CPP contributions", precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "50340",
                name = "Actual total contributions on CPP pensionable earnings",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money cpp = Money.ZERO;

        @FormLine(form = T4, line = "16A", name = "Employee's second CPP contributions", precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "50341",
                name = "Actual second additional contributions on CPP pensionable earnings",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money secondAdditionalCpp = Money.ZERO;

        @FormLine(form = T4, line = "18", name = "Employee's EI premiums", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eiPremiums = Money.ZERO;

        @FormLine(form = T4, line = "24", name = "EI insurable earnings", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money insurableEarnings = Money.ZERO;

        @FormLine(form = T4, line = "26", name = "CPP/QPP pensionable earnings", precision = Precision.CENTS)
        @FormLine(
                form = T1_SCHEDULE_8,
                line = "50339",
                name = "Total CPP pensionable earnings",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money pensionableEarnings = Money.ZERO;
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class PayDeductions {

        @FormLine(
                form = T1,
                line = "30800",
                name = "Base CPP or QPP contributions through employment income",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money baseCppContributions = Money.ZERO;

        /**
         * The first and second additional contributions.
         */
        @FormLine(
                form = T1,
                line = "22215",
                name = "Deduction for CPP or QPP enhanced contributions on employment income",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money enhancedCppContributions = Money.ZERO;

        @FormLine(
                form = T1,
                line = "31200",
                name = "Employment insurance premiums through employment",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eiPremiums = Money.ZERO;

        static PayDeductions of(PayrollDeductions payroll) {
            return builder()
                    .baseCppContributions(payroll.getCppBase())
                    .enhancedCppContributions(payroll.getCppEnhanced())
                    .eiPremiums(payroll.eiPremiums())
                    .build();
        }

        Money total() {
            return baseCppContributions.plus(enhancedCppContributions).plus(eiPremiums);
        }
    }

    /**
     * One eligible medical expense incurred for a patient (taxpayer or dependant), naming the taxpayer who paid it
     * (ITA s. 118.2(1) B(d), (2)) and any care or supervision portion reducing an under-18 disability supplement (s.
     * 118.3(1) C(a)(ii)(A)).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class MedicalExpense {

        @Statute(act = Act.INCOME_TAX_ACT, section = "118.2(1)", name = "Medical expense credit")
        @NotNull
        @NotBlank
        PersonId payerId;

        /** Eligible medical expense paid for the patient, net of reimbursements (ITA s. 118.2(1), (2)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.2(1)", name = "Medical expense credit")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money amount = Money.ZERO;

        @Statute(act = Act.INCOME_TAX_ACT, section = "118.2(1)", name = "Medical expense credit")
        @NotNull
        @Builder.Default
        MedicalExpenseKind kind = MedicalExpenseKind.OTHER;

        /**
         * For MedicalExpenseKind.OTHER, the part paid for the care or supervision of an under-18 patient (ITA
         * s. 118.3(1) C(a)(ii)(A)); must not exceed amount. Attendant and nursing-home kinds count their
         * allowable amount in full.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.3(1)", name = "Credit for mental or physical impairment")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money careOrSupervision = Money.ZERO;
    }

    /** One per-child child care expense payment (Form T778 Part A, ITA s. 63(1), s. 118.3(1) C(a)). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class ChildCarePayment {

        @NotNull
        @NotBlank
        PersonId dependantId;

        /** Child care expenses paid in the year for this eligible child (Form T778 Part A, ITA s. 63(1)). */
        @FormLine(form = T778, line = "Part A", name = "Child care expenses paid", precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "63(1)", name = "Child care expenses")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money amount = Money.ZERO;
    }

    /**
     * The calculator's own dependant, not the plan's {@code planning.person.Dependant} (calculators never read the
     * plan).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    @ParentsAreAdults
    public static class Dependant {

        /**
         * Identifier for this dependant, unique across people[].id and non-null dependants[].id:
         * required when referenced by childCarePayments.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PersonId id;

        public Optional<PersonId> findId() {
            return Optional.ofNullable(id);
        }

        @Min(0)
        @Max(120)
        int age;

        @Statute(act = Act.INCOME_TAX_ACT, section = "251(6)", name = "Blood relationship, etc.")
        @Statute(act = Act.INCOME_TAX_ACT, section = "252(1)", name = "Words referring to a child")
        @NotNull
        @Builder.Default
        Dependant.Type type = Dependant.Type.CHILD;

        /**
         * Eligible for the disability tax credit: what their own tax doesn't use of their disability amount is
         * transferred to the claimant.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.3(1)", name = "Credit for mental or physical impairment")
        boolean disabilityTaxCredit;

        /**
         * Relies on the claimant by reason of impairment: the caregiver amount (the child's under 18, else the
         * adult's, reduced by their net income).
         */
        @FormLine(
                form = T1_SCHEDULE_5,
                line = "30400 dependant infirmity",
                name = "Does this dependant have a mental or physical infirmity?")
        boolean infirm;

        /**
         * With any split income added back: the caregiver amount's income test reads income as if nothing were
         * deductible under s. 20(1)(ww) (ITA s. 118(4)(a.2)).
         */
        @FormLine(form = T1_SCHEDULE_5, line = "51106", name = "Dependant's net income", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "118(4)(a.2)", name = "Income with split income")
        Money netIncome = Money.ZERO;

        /**
         * Who may claim them: a parent, or a parent's spouse (a parent or grandparent: a child or grandchild, or their
         * spouse, ITA s. 252(2)(a), (d)); empty: either person.
         */
        @Builder.Default
        List<@NotNull PersonId> claimantIds = List.of();

        /**
         * Of the claimants, those who may not claim the amount for an eligible dependant for them (ITA s. 118(1)(b)):
         * who at no time in the year, without a spouse, supported them in a home they kept and both lived in; empty,
         * none, each claimant as the rest of s. 118(1)(b) allows. Listed as those who may not, so a list left out and
         * an empty one say the same (docs/api.md: empty lists are left out).
         */
        @Builder.Default
        List<@NotNull PersonId> notEligibleDependantClaimantIds = List.of();

        /**
         * Of the claimants, the one who was their eligible individual (ITA s. 122.6) last in the year: at its end, or,
         * where they ceased to be a qualified dependant in it (at 18, or at that one's death) and became no one else's,
         * immediately before. A province's rule for who counts a dependant may read it. Absent: of the claimants,
         * those alive at the end of the year, else the one who outlived the other, else either.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.6 \"eligible individual\"", name = "Eligible individual")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        PersonId eligibleIndividualId;

        public Optional<PersonId> findEligibleIndividualId() {
            return Optional.ofNullable(eligibleIndividualId);
        }

        /**
         * Eligible medical expenses incurred for this dependant, each naming the claimant who paid it (ITA s. 118.2(1)
         * B for a child under 18, D for any other s. 118(6) dependant).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.2(1)", name = "Medical expense credit")
        @Builder.Default
        List<@Valid @NotNull MedicalExpense> medicalExpenses = List.of();

        /**
         * Who claims which of their amounts: given, each field is that claim, one left out claimed by nobody; absent,
         * chosen with the household's other claims, the one leaving the household the least tax.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Claims claims;

        public Optional<Claims> findClaims() {
            return Optional.ofNullable(claims);
        }

        /** The household's claims for one dependant. */
        @Value
        @Builder(toBuilder = true)
        @Jacksonized
        public static class Claims {

            /**
             * Who claims the amount for an eligible dependant for them (T1 line 30400, s. 118(1)(b)); naming one of two
             * entitled is their agreement (s. 118(4)(b)). Left out: nobody. Refused for one not among their claimants
             * or those who may claim it, one with a spouse all year, one claiming the spouse amount, one claiming it
             * for another dependant (s. 118(4)(a)), or a dependant who can't be one.
             */
            @FormLine(form = T1, line = "30400", name = "Amount for an eligible dependant")
            @Statute(act = Act.INCOME_TAX_ACT, section = "118(1)", name = "Personal credits")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            PersonId eligibleDependantClaimantId;

            public Optional<PersonId> findEligibleDependantClaimantId() {
                return Optional.ofNullable(eligibleDependantClaimantId);
            }

            /**
             * Who claims the caregiver amount for them (T1 line 30500 for an infirm child under 18, s. 118(1)(b.1);
             * line 30450 for an infirm adult, s. 118(1)(d)). Left out: nobody. Refused for one not among their
             * claimants, a dependant not infirm, an under-18 non-child, or one another's entitlement to the amount for
             * an eligible dependant bars (s. 118(4)(c), (b.1)(ii)).
             */
            @FormLine(
                    form = T1,
                    line = "30450",
                    name = "Canada caregiver amount for other infirm dependants age 18 or older")
            @FormLine(
                    form = T1,
                    line = "30500",
                    name = "Canada caregiver amount for infirm children under 18 years of age")
            @Statute(act = Act.INCOME_TAX_ACT, section = "118(1)", name = "Personal credits")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            PersonId caregiverClaimantId;

            public Optional<PersonId> findCaregiverClaimantId() {
                return Optional.ofNullable(caregiverClaimantId);
            }

            /**
             * Who claims the disability amount transferred from them (T1 line 31800, s. 118.3(2)). Left out: nobody.
             * Refused for one not among their claimants, a dependant without the disability tax credit, or one who
             * neither claimed nor could have claimed s. 118(1)(b) or (d) for them (read with s. 118(4)(b), (c)).
             */
            @FormLine(form = T1, line = "31800", name = "Disability amount transferred from a dependant")
            @Statute(act = Act.INCOME_TAX_ACT, section = "118.3(2)", name = "Dependant having impairment")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            PersonId disabilityClaimantId;

            public Optional<PersonId> findDisabilityClaimantId() {
                return Optional.ofNullable(disabilityClaimantId);
            }

            /**
             * Whose separate return of rights or things claims the amount for an eligible dependant for them (T1 line
             * 30400, s. 70(2)(c)), given with that return's claimsSpouseAmount false; naming one another in the home is
             * entitled to it beside is their agreement (s. 118(4)(b)). Refused for one not among the people, not filing
             * such a return, claiming the spouse amount on it, not entitled to it for them (s. 118(1)(b)), or claiming
             * it for another dependant there (s. 118(4)(a)).
             */
            @FormLine(form = T1, line = "30400", name = "Amount for an eligible dependant")
            @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            PersonId rightsOrThingsEligibleDependantClaimantId;

            public Optional<PersonId> findRightsOrThingsEligibleDependantClaimantId() {
                return Optional.ofNullable(rightsOrThingsEligibleDependantClaimantId);
            }

            /**
             * Whose return claims the province's amount for an eligible dependant for them, where the province's like
             * credits are their own choice, given with that person's claimsProvincialSpouseAmount false. Refused for
             * one not among the people, without that claim given false, or claiming it for another dependant.
             */
            @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "eligibleDependantAmount")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            PersonId provincialEligibleDependantClaimantId;

            public Optional<PersonId> findProvincialEligibleDependantClaimantId() {
                return Optional.ofNullable(provincialEligibleDependantClaimantId);
            }

            /** The separate return of rights or things', as provincialEligibleDependantClaimantId. */
            @StatuteByJurisdiction(by = PersonalTax.Provincial.class, method = "eligibleDependantAmount")
            @JsonProperty
            @Getter(AccessLevel.NONE)
            @Nullable
            PersonId rightsOrThingsProvincialEligibleDependantClaimantId;

            public Optional<PersonId> findRightsOrThingsProvincialEligibleDependantClaimantId() {
                return Optional.ofNullable(rightsOrThingsProvincialEligibleDependantClaimantId);
            }
        }

        /**
         * Their relationship to the claimants, by blood, marriage, common-law partnership or adoption (ITA s. 251(6)),
         * as the line 30400 and 30450 worksheets ask it: who may be an eligible dependant (s. 118(1)(b)(ii)(C):
         * related), at what age ((D)), and who has the caregiver amount for an infirm child (s. 118(1)(b.1)). Each is a
         * dependant for the caregiver amount at 18 or older (s. 118(6)).
         */
        @RequiredArgsConstructor
        public enum Type {
            /**
             * The claimants' child (s. 252(1): a spouse's too, and one wholly dependent on them in their custody and
             * control): an eligible dependant under 18 at some time in the year or infirm (s. 118(1)(b)(ii)(D)), and
             * under 18 a child's amounts (s. 118(1)(b.1); a province's).
             */
            CHILD(false, true, true),
            /**
             * An eligible dependant at any age, infirm or not (s. 118(1)(b)(ii)(D): "except in the case of a parent or
             * grandparent"; s. 252(2)(a), (d)).
             */
            PARENT_OR_GRANDPARENT(true, true, false),
            /**
             * A grandchild not the claimants' child: as a child but for s. 118(1)(b.1); an infirm one under 18 claimed
             * as an eligible dependant has (b)(iv)'s D(II) instead.
             */
            GRANDCHILD(false, true, false),
            /** As a grandchild (s. 251(6)(a): connected by blood). */
            BROTHER_OR_SISTER(false, true, false),
            /**
             * Not related (s. 251(6)), so never an eligible dependant: the caregiver amount at 18 or older only (s.
             * 118(6)(b)).
             */
            NIECE_OR_NEPHEW(false, false, false),
            /** As a niece or nephew. */
            UNCLE_OR_AUNT(false, false, false);

            @Getter(AccessLevel.PACKAGE)
            private final boolean eligibleDependantAtAnyAge;

            /** Related to the claimant (s. 118(1)(b)(ii)(C)): may be an eligible dependant. */
            @Getter(AccessLevel.PACKAGE)
            private final boolean related;

            /** The claimant's child: s. 118(1)(b.1)'s caregiver amount under 18. */
            @Getter(AccessLevel.PACKAGE)
            private final boolean child;
        }
    }
}
