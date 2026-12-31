package com.jagsits.financial.personal.benefit.oas;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.ProvincialTypes;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.reference.FromFirstStoredYear;
import com.jagsits.financial.common.reference.YearsRead;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.annotation.JsonTypeIdResolver;

/**
 * The GIS for a {@code month} (its quarter's amounts), on the base calendar year's income (the year before the
 * July-June benefit year): net income without OAS or GIS (dividends grossed up), employment income included, of the
 * person and, with a spouse, of the spouse. Without a month, {@code year}'s January (the pages ask by year); without
 * either, this month. An empty spouse is NONE, other empty amounts zero; quarters after the published one are indexed
 * with {@code inflation}.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@SurvivorWithoutSpouse
@EstimatedIncomeForPeriod
@SpouseEstimateWithSpouse
@IncomeOrReturn
@ProvincialEstimateInProvince
@CaseFromPersonalInformation
@AllowanceApplication
@KnownCountriesAbroad
@FromFirstStoredYear(GisCalculator.class)
public class GisRequest implements YearsRead {

    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Year year;

    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    YearMonth month;

    /**
     * A pensioner, for the GIS (and their spouse's Allowance), or a survivor aged 60 to 64, for the Allowance for the
     * Survivor (OAS Act s. 21).
     */
    @NotNull
    @Builder.Default
    Applicant applicant = Applicant.PENSIONER;

    @NotNull
    @Builder.Default
    Spouse spouse = Spouse.NONE;

    /**
     * Where the pensioner lives: the province whose top-up to the GIS is paid with it, where it has one.
     */
    @NotNull
    @Builder.Default
    Province province = Province.DEFAULT;

    /**
     * The base year's income for the GIS, OAS Act s. 2's with its deductions (a)(ii), (iii) and (d) taken, the
     * employment exemption (b.1) not; or, in its place, baseYearReturn.
     */
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Money income;

    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2 \"income\" (b.1)", name = "Employment income exemption")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money employmentIncome = Money.ZERO;

    /**
     * The base year's return, the income for the GIS worked out from its lines (s. 2 "income"), in place of income and
     * employmentIncome.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    BaseYearReturn baseYearReturn;

    /** The spouse's, in place of spouseIncome and spouseEmploymentIncome. */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    BaseYearReturn spouseBaseYearReturn;

    public Optional<Money> findIncome() {
        return Optional.ofNullable(income);
    }

    @JsonIgnore
    public Money getIncome() {
        return findIncome()
                .orElseThrow(() -> new IllegalStateException("No income until it's worked out from baseYearReturn"));
    }

    public Optional<BaseYearReturn> findBaseYearReturn() {
        return Optional.ofNullable(baseYearReturn);
    }

    public Optional<BaseYearReturn> findSpouseBaseYearReturn() {
        return Optional.ofNullable(spouseBaseYearReturn);
    }

    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money spouseIncome = Money.ZERO;

    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2 \"income\" (b.1)", name = "Employment income exemption")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money spouseEmploymentIncome = Money.ZERO;

    @NotNull
    @DecimalMin("-0.1")
    @DecimalMax("0.2")
    @Builder.Default
    @Given
    Rate inflationRate = Rate.ZERO;

    /**
     * The prices the quarters after the published one are indexed with (a plan's, a path's); left out: inflationRate
     * from the month's year.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    InflationIndexRequest prices;

    /**
     * The applicant's years of residence in Canada after 18, as of the month before: the pensioner's as their OAS
     * counts them (a partial pensioner's maximum GIS is higher by the pension they don't get, OAS Act s. 12(5), A − B),
     * or the survivor's; under ten (only under an agreement), each amount is that many tenths (s. 2 "special
     * qualifying factor"). Empty: forty.
     */
    @Min(0)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Integer residencyYears;

    public OptionalInt findResidencyYears() {
        return residencyYears == null ? OptionalInt.empty() : OptionalInt.of(residencyYears);
    }

    /**
     * A spouse on the Allowance's years of residence in Canada after 18, as of the month before: under ten (only under
     * an agreement), their special qualifying factor multiplies the Allowance (s. 22(3), 22.1(2)) and the pension
     * equivalent the residual joint income leaves out (s. 22(1)). Empty: ten or more.
     */
    @Min(0)
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Integer spouseResidencyYears;

    public OptionalInt findSpouseResidencyYears() {
        return spouseResidencyYears == null ? OptionalInt.empty() : OptionalInt.of(spouseResidencyYears);
    }

    /**
     * The first month for which a pension may be paid to a spouse without one in the month: from it the spouse is a
     * pensioner (s. 12(1)(b)(ii)); before it in the same payment quarter, the pensioner is s. 12(1)(b)(i)'s, the top-up
     * s. 12.1(2)'s; in an earlier quarter of the same payment period no top-up is determined (s. 12.1(1)'s C has no
     * words for one whose spouse may be paid a benefit for a month of the period). Empty: none in the year.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    YearMonth spousePensionFrom;

    public Optional<YearMonth> findSpousePensionFrom() {
        return Optional.ofNullable(spousePensionFrom);
    }

    /**
     * Whether a spouse without a pension in the month may be paid a benefit (a pension, the GIS or an Allowance) for
     * another month of the asked month's payment period: s. 12.1(1)'s C then has no words for the pensioner (only (b),
     * a spouse "to whom no benefit may be paid for any month in the current payment period"), so no top-up is added.
     */
    @Builder.Default
    boolean spouseBenefitInPeriod = false;

    /**
     * Whether a spouse receiving the OAS pension is entitled to the province's top-up in the month, which its Act may
     * ask of a couple.
     */
    @Builder.Default
    boolean spouseReceivesProvincialSupplement = true;

    /**
     * The pensioner's own OAS pension for the month without a deferral's increase, the 75+ increase included (s.
     * 12(5)'s B, "the pensioner's monthly pension", which s. 2.1(2) takes as "not ... increased under subsection 7.1(1)
     * or (2)"). Empty: the residence share of the full pension.
     */
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "12", name = "Amount of supplement")
    Money oasPension;

    /**
     * The full monthly pension for the pensioner, the 75+ increase included (s. 12(5), A(b); s. 7(5)), which the
     * province's top-up may read too. Empty: the maximum without it.
     */
    @PositiveOrZero
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "12", name = "Amount of supplement")
    Money fullOasPension;

    public Optional<Money> findOasPension() {
        return Optional.ofNullable(oasPension);
    }

    public Optional<Money> findFullOasPension() {
        return Optional.ofNullable(fullOasPension);
    }

    public Optional<InflationIndexRequest> findPrices() {
        return Optional.ofNullable(prices);
    }

    /**
     * The incomes of the base calendar year for the other benefit year that month's calendar year spans: January to
     * June when the month is July or later, else July to December. Only the year's annual amounts use it. Empty: the
     * same incomes.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    BaseYearIncome otherBaseYear;

    /**
     * The applicant's statement of estimated income (OAS Act s. 14(2) to (6); s. 26(1) for the Allowance for the
     * Survivor), filed for the asked month's payment period: its months from the first it applies to take the estimate
     * in place of the base year's income. The other benefit year the calendar year spans keeps its base year's.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    EstimatedIncome estimatedIncome;

    /**
     * The spouse's statement of estimated income, a spouse who filed a statement of their own income (s. 14(2) to (6),
     * by s. 15(2)(a); s. 26(1) for the Allowance), for the asked month's payment period as the applicant's is.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    EstimatedIncome spouseEstimatedIncome;

    /**
     * The applicant's statement of estimated income for the province's top-up, where the province's Act gives one of its
     * own (its type the province's), for the asked month's payment period: the top-up reads it as the GIS reads
     * estimatedIncome, each filed on its own. Left out: the top-up reads the base year's income.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    ProvincialEstimatedIncome provincialEstimatedIncome;

    /** The spouse's, as the applicant's is. */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    ProvincialEstimatedIncome spouseProvincialEstimatedIncome;

    /**
     * The applicant's own facts that the Act's eligibility rules read (ISP-3550 Sections A to C; ISP-3008 questions 4, 9
     * and 13). Given, the calculator works out each month's case from them, in place of applicant, spouse,
     * spousePensionFrom and spouseBenefitInPeriod: a pensioner paid the GIS (OAS Act s. 11(7)), the spouse of one paid
     * the Allowance (s. 19) or a survivor paid the Allowance for the Survivor (s. 21), and the spouse's case (s. 12(6),
     * 12.1(1), 22). Left out, the request's case is the asked month's as given.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PersonalInformation personalInformation;

    /** The spouse or common-law partner's (ISP-3550 C7; ISP-3008 9(a)), with personalInformation. */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    PersonalInformation spouseInformation;

    /**
     * A survivor's deceased spouse or common-law partner (ISP-3008 9(b); OAS Act s. 2 "survivor"), with
     * personalInformation and no spouse.
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    DeceasedSpouse deceasedSpouse;

    /**
     * What an earlier determination paid for months of the asked month's payment period, on the base year's incomes it
     * showed, now that the base year's income is determined (this request's): the response's overpaid adjusts it (OAS
     * Act s. 18, 26, 37(1); the province's Act).
     */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Paid paid;

    /** What is still to be withheld as of the asked month, from an earlier overpaid: from its payment on. */
    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    Recovering recovering;

    public Optional<Paid> findPaid() {
        return Optional.ofNullable(paid);
    }

    /** s. 18: "months in the payment period", the asked month's. */
    @AssertTrue(message = "must be months of the asked month's payment period")
    @JsonIgnore
    // Bean Validation reads it by reflection.
    @SuppressWarnings({"unused", "ConstantValue"})
    boolean isPaidInThePeriod() {
        if (paid == null || (month == null && year == null)) {
            return true;
        }
        var period = BenefitYear.of(askedMonth());
        return paid.getMonths().stream()
                .allMatch(m -> m == null
                        || m.getMonth() == null
                        || BenefitYear.of(m.getMonth()).equals(period));
    }

    public Optional<Recovering> findRecovering() {
        return Optional.ofNullable(recovering);
    }

    public Optional<PersonalInformation> findPersonalInformation() {
        return Optional.ofNullable(personalInformation);
    }

    @JsonIgnore
    PersonalInformation getPersonalInformation() {
        return findPersonalInformation().orElseThrow(() -> new IllegalStateException("No facts given"));
    }

    public Optional<PersonalInformation> findSpouseInformation() {
        return Optional.ofNullable(spouseInformation);
    }

    public Optional<DeceasedSpouse> findDeceasedSpouse() {
        return Optional.ofNullable(deceasedSpouse);
    }

    public Optional<ProvincialEstimatedIncome> findProvincialEstimatedIncome() {
        return Optional.ofNullable(provincialEstimatedIncome);
    }

    public Optional<ProvincialEstimatedIncome> findSpouseProvincialEstimatedIncome() {
        return Optional.ofNullable(spouseProvincialEstimatedIncome);
    }

    public Optional<EstimatedIncome> findEstimatedIncome() {
        return Optional.ofNullable(estimatedIncome);
    }

    public Optional<EstimatedIncome> findSpouseEstimatedIncome() {
        return Optional.ofNullable(spouseEstimatedIncome);
    }

    Optional<BaseYearIncome> findOtherBaseYear() {
        return Optional.ofNullable(otherBaseYear);
    }

    /**
     * The calendar year of the month asked is the table read, all twelve of its months: the quarters from the July
     * before it that its payment periods reach back to are the table's own (reference/oas: earlierQuarters), not a
     * year of their own.
     */
    @Override
    public List<YearRead> yearsRead() {
        if (month != null) {
            return List.of(reading(month, "month"));
        }
        return findYear().map(y -> List.of(reading(y.atMonth(1), "year"))).orElse(List.of());
    }

    private static YearRead reading(YearMonth asked, String field) {
        return YearRead.of(Year.from(asked), field);
    }

    Optional<Year> findYear() {
        return Optional.ofNullable(year);
    }

    @JsonIgnore
    public Year getYear() {
        return findYear().orElseThrow(() -> new IllegalStateException("No year without a month"));
    }

    Optional<YearMonth> findMonth() {
        return Optional.ofNullable(month);
    }

    /** The month asked: without one, the year's January. */
    YearMonth askedMonth() {
        return findMonth().orElseGet(() -> getYear().atMonth(1));
    }

    @JsonIgnore
    public YearMonth getMonth() {
        return findMonth().orElseThrow(() -> new IllegalStateException("No month until the calculator fills it in"));
    }

    InflationIndex inflation() {
        return findPrices()
                .map(InflationIndexRequest::index)
                .orElseGet(() -> InflationIndex.of(Year.from(getMonth()), inflationRate));
    }

    public enum Applicant {
        PENSIONER,
        SURVIVOR
    }

    /** OAS Act s. 12. */
    public enum Spouse {
        NONE,
        RECEIVES_OAS,
        WITHOUT_OAS,
        /**
         * Aged 60-64 and qualified for the Allowance (its age and residence; OAS Act s. 19(1)): the spouse-receives-OAS
         * rate, on the couple's income less what the Allowance's pension equivalent takes of it (16 × the OAS maximum a
         * month: its 4/3, a year), in a month their incomes give the Allowance; in one they don't, a spouse without a
         * pension (s. 12(6)(b), 22(5)).
         */
        RECEIVES_ALLOWANCE;

        public GisCase gisCase() {
            return switch (this) {
                case NONE -> GisCase.SINGLE;
                case RECEIVES_OAS -> GisCase.SPOUSE_PENSIONER;
                case WITHOUT_OAS -> GisCase.SPOUSE_NOT_PENSIONER;
                case RECEIVES_ALLOWANCE -> GisCase.SPOUSE_ON_ALLOWANCE;
            };
        }
    }

    /**
     * An earlier determination: each month it paid, and the base year's incomes it showed (s. 18's "shown income": the
     * applicant's on their statement, s. 14(1); the spouse's, s. 15(2)), each as the request's own fields are.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Paid {
        @NotEmpty
        List<@Valid @NotNull PaidMonth> months;

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Money income;

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2 \"income\" (b.1)", name = "Employment income exemption")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money employmentIncome = Money.ZERO;

        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        BaseYearReturn baseYearReturn;

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money spouseIncome = Money.ZERO;

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2 \"income\" (b.1)", name = "Employment income exemption")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money spouseEmploymentIncome = Money.ZERO;

        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        BaseYearReturn spouseBaseYearReturn;

        /**
         * The applicant's statement of estimated income with the province (its type the province's) the top-up was paid
         * on, as it showed the year; the request's own provincialEstimatedIncome is the year as determined. Left out:
         * paid on the base year's income.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        ProvincialEstimatedIncome provincialEstimatedIncome;

        /** Paid on the request's own incomes and province's statement, as it gives them, the months given. */
        public static Paid onTheIncomesOf(GisRequest request, List<PaidMonth> months) {
            return Paid.builder()
                    .months(months)
                    .income(request.findIncome().orElse(null))
                    .employmentIncome(request.getEmploymentIncome())
                    .baseYearReturn(request.findBaseYearReturn().orElse(null))
                    .spouseIncome(request.getSpouseIncome())
                    .spouseEmploymentIncome(request.getSpouseEmploymentIncome())
                    .spouseBaseYearReturn(request.findSpouseBaseYearReturn().orElse(null))
                    .provincialEstimatedIncome(
                            request.findProvincialEstimatedIncome().orElse(null))
                    .build();
        }

        public Optional<Money> findIncome() {
            return Optional.ofNullable(income);
        }

        public Optional<BaseYearReturn> findBaseYearReturn() {
            return Optional.ofNullable(baseYearReturn);
        }

        public Optional<BaseYearReturn> findSpouseBaseYearReturn() {
            return Optional.ofNullable(spouseBaseYearReturn);
        }

        public Optional<ProvincialEstimatedIncome> findProvincialEstimatedIncome() {
            return Optional.ofNullable(provincialEstimatedIncome);
        }

        /** The request on the incomes shown, the applicant's and the spouse's, and the province's statement shown. */
        GisRequest shown(GisRequest request) {
            return ownActual(request).toBuilder()
                    .income(income)
                    .employmentIncome(employmentIncome)
                    .baseYearReturn(baseYearReturn)
                    .provincialEstimatedIncome(provincialEstimatedIncome)
                    .build();
        }

        /** The request on the applicant's own actual income and the spouse's shown (s. 18's "would have been paid"). */
        GisRequest ownActual(GisRequest request) {
            return request.toBuilder()
                    .spouseIncome(spouseIncome)
                    .spouseEmploymentIncome(spouseEmploymentIncome)
                    .spouseBaseYearReturn(spouseBaseYearReturn)
                    .build();
        }
    }

    /**
     * A month an earlier determination paid: the applicant's supplement (its base and top-up), their own Allowance or
     * Allowance for the Survivor, and the province's top-up.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class PaidMonth {
        @NotNull
        YearMonth month;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "12", name = "Amount of supplement")
        Money supplement = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "22(3)", name = "Amount of allowance")
        Money allowance = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @StatuteByJurisdiction(by = ProvincialGisSupplement.class, method = "monthly")
        Money provincialSupplement = Money.ZERO;
    }

    /**
     * What is still to be withheld: the federal, out of any later benefit under the Act (s. 18(a), 37(2.1)); the
     * province's recoveries, each out of its top-up by its Act's limits (ProvincialGisSupplement.Adjustment).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Recovering {
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(
                act = Act.OLD_AGE_SECURITY_ACT,
                section = "37(1)",
                name = "Return of benefit where recipient not entitled")
        Money federal = Money.ZERO;

        /**
         * The province's recoveries outstanding, oldest first: each withheld out of what the month's top-up has left
         * after the ones before it.
         */
        @NotNull
        @Builder.Default
        List<@NotNull @Valid ProvincialRecovery> provincial = List.of();
    }

    /** One of the province's recoveries still to be withheld out of its top-up. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class ProvincialRecovery {
        @NotNull
        @Positive
        @StatuteByJurisdiction(by = ProvincialGisSupplement.class, method = "adjustments")
        Money amount;

        /** The last month the deduction may begin with. */
        @NotNull
        YearMonth deductionBy;

        /** Something of it has been withheld. */
        @Builder.Default
        boolean begun = false;

        /**
         * Whether it may be withheld from the month's top-up: in its window, or begun where the province's Act lets a
         * deduction begun go on.
         */
        public boolean withheldIn(YearMonth month, boolean continuesOnceBegun) {
            return (begun && continuesOnceBegun) || !month.isAfter(deductionBy);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class BaseYearIncome {
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
        @NotNull
        @PositiveOrZero
        Money income;

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2 \"income\" (b.1)", name = "Employment income exemption")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money employmentIncome = Money.ZERO;

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money spouseIncome = Money.ZERO;

        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2 \"income\" (b.1)", name = "Employment income exemption")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money spouseEmploymentIncome = Money.ZERO;
    }

    /**
     * A statement of estimated income (OAS Act s. 14(2) to (6)): the event, its month, and the three parts of the
     * estimate the subsection totals. Which subsection, the year it estimates and the months it applies to follow from
     * the month against the payment period.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class EstimatedIncome {
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "14", name = "Statement of estimated income")
        @NotNull
        Event event;

        /**
         * The event's month (OAS Regulations s. 13): the month of the last day paid by the office or employment, of the
         * last day actively carrying on the business, or of the pension's termination or reduction. The type is the
         * applicant's statement and the spouse's: ISP-3550's C2 and C3 ask the applicant's, C8 and C9 the spouse's.
         */
        @FormLine(form = Form.ISP_3550, line = "C2", name = "Date of retirement")
        @FormLine(form = Form.ISP_3550, line = "C3", name = "Date of reduction")
        @FormLine(form = Form.ISP_3550, line = "C8", name = "Date of the spouse's retirement")
        @FormLine(form = Form.ISP_3550, line = "C9", name = "Date of the spouse's reduction")
        @NotNull
        YearMonth month;

        /**
         * Pension income (OAS Regulations s. 14: annuities, support, EI, private disability benefits, CPP benefits but
         * the death benefit, superannuation and pensions but OAS, workers' compensation and the adjustment programmes'
         * benefits) received in the part of the estimated year the subsection counts, before it's annualized: after
         * the month of a cessation, from the month of a pension's loss; the whole year where the event's in December of
         * the year before (s. 14(3)) or in the base year (s. 14(5)(a), (6)(a)).
         */
        @Statute(act = Act.OLD_AGE_SECURITY_REGULATIONS, section = "14", name = "Pension income")
        @NotNull
        @PositiveOrZero
        Money pensionIncome;

        /**
         * The estimated year's employment income but the office or employment that ceased (s. 14(2)(b)); after a
         * pension's loss, all of it (s. 14(4)(b)): before the employee's EI premiums and CPP contributions on it, which
         * the calculator takes off as s. 2 "income" (a)(ii), (iii) does, the estimate being the person's income for the
         * year; the employment exemption ((b.1)) is the calculator's too.
         */
        @NotNull
        @PositiveOrZero
        @FormLine(form = Form.T1, line = "10100", name = "Employment income", precision = Precision.CENTS)
        Money otherEmploymentIncome;

        /**
         * The estimated year's net self-employment income from any business other than one that ceased (s. 14(2)(b));
         * after a pension's loss, all of it (s. 14(4)(b)): signed, before the CPP contributions on it (s. 2 "income"
         * (b)(i)).
         */
        @NotNull
        @Builder.Default
        @FormLine(form = Form.T1, line = "27", name = "Net self-employment income", precision = Precision.CENTS)
        Money otherBusinessIncome = Money.ZERO;

        /** CPP contributions on the estimated year's otherBusinessIncome (s. 2 "income" (b)(i)). */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1,
                line = "42100",
                name = "CPP contributions payable on self-employment income and other earnings",
                precision = Precision.CENTS)
        Money otherBusinessCppContributions = Money.ZERO;

        /** The employee's EI premiums on the estimated year's otherEmploymentIncome (s. 2 "income" (a)(ii)). */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1,
                line = "31200",
                name = "Employment insurance premiums through employment",
                precision = Precision.CENTS)
        Money eiPremiums = Money.ZERO;

        /** The employee's base CPP contributions on the estimated year's otherEmploymentIncome (s. 2 "income" (a)(iii)). */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1,
                line = "30800",
                name = "Base CPP or QPP contributions through employment income",
                precision = Precision.CENTS)
        Money cppContributions = Money.ZERO;

        /**
         * The employee's enhanced CPP contributions on the estimated year's otherEmploymentIncome: contributions too (s.
         * 2 "income" (a)(iii)), though net income deducts them (ITA s. 60(e.1)).
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1,
                line = "22215",
                name = "Deduction for CPP or QPP enhanced contributions on employment income",
                precision = Precision.CENTS)
        Money enhancedCppContributions = Money.ZERO;

        /**
         * The base year's income as though it had no income from an office, employment or business and no pension
         * income (s. 14(2)(c)): its income for the GIS (s. 2) without them. Empty with the person's base year's return:
         * worked out from it.
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "14(2)", name = "Retirement in the payment period")
        Money otherBaseYearIncome;

        /** Whether a statement of its event's month can be for the period: in it, or in the eighteen months before. */
        public boolean isForPeriod(BenefitYear period) {
            return BenefitYear.of(month).equals(period)
                    || Year.from(month).equals(period.baseYear())
                    || (Year.from(month).equals(period.startYear()) && month.isBefore(period.firstMonth()));
        }

        public Optional<Money> findOtherBaseYearIncome() {
            return Optional.ofNullable(otherBaseYearIncome);
        }

        @JsonIgnore
        public Money getOtherBaseYearIncome() {
            return findOtherBaseYearIncome()
                    .orElseThrow(() -> new IllegalStateException("Not until it's worked out from the return"));
        }

        public enum Event {
            /** s. 14(2), (3), (5): ceases to hold an office or employment. */
            CEASED_EMPLOYMENT,
            /** s. 14(2), (3), (5): ceases to carry on a business. */
            CEASED_BUSINESS,
            /** s. 14(4), (6): a loss of income due to termination of or reduction in pension income. */
            PENSION_REDUCED;

            boolean ceases() {
                return this != PENSION_REDUCED;
            }
        }
    }

    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
    @JsonTypeIdResolver(ProvincialTypes.class)
    public interface ProvincialEstimatedIncome {

        Province province();

        /** The event's month. */
        YearMonth month();

        /** Whether the province's Act gives a statement for the event in the payment period. */
        boolean isFor(BenefitYear period);
    }

    /**
     * What the Act's eligibility rules read of a person: their birth, death and OAS pension, where they've lived and
     * when an Allowance application was received or approved.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class PersonalInformation {
        /** The spouse's: ISP-3550 C7, ISP-3008 9(a). The Allowance's months run from the 60th birthday to the 65th. */
        @NotNull
        @FormLine(form = Form.ISP_3550, line = "A5", name = "Date of birth")
        @FormLine(form = Form.ISP_3008, line = "4", name = "Date of birth")
        LocalDate birthDate;

        /** No benefit for a month that begins after it. */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate dateOfDeath;

        /**
         * The first month the OAS pension may be paid, as approved: the GIS is paid only for a month a pension may be
         * paid for (s. 11(7)(b)), and a spouse paid it is a pensioner (s. 12(1)(b)(ii)). Empty: none.
         */
        @FormLine(form = Form.ISP_3550, line = "B1", name = "When do you want your OAS pension to start?")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth oasPensionFrom;

        /** The months the OAS pension's payment is suspended in (s. 9(1), (3)), as the OAS calculator gives them. */
        @Builder.Default
        List<OasEstimate.Suspension> oasSuspensions = List.of();

        /**
         * Each period outside Canada of six months or more, the Act's absences and periods of non-residence (s.
         * 11(7)(c), (d), 19(6)(c), 21(9)(b)). A country is refused but one whose agreement the OAS reads (the United
         * States): no other country's agreement is in scope, and none changes the GIS.
         */
        @FormLine(form = Form.ISP_3550, line = "B6", name = "Residence history")
        @FormLine(form = Form.ISP_3008, line = "13", name = "Residence history")
        @Builder.Default
        List<@Valid PeriodAbroad> periodsAbroad = List.of();

        /**
         * The years of residence in Canada after 18 at 65, as the OAS pension counts them, and residencyMonths the
         * months past them; the Allowance's ten years (s. 19(1), 21(1)) are counted back from them. Empty: forty.
         */
        @Min(0)
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Integer residencyYears;

        @Min(0)
        @Max(11)
        @Builder.Default
        int residencyMonths = 0;

        /**
         * The month an application for an Allowance was approved, as its approval is effective (Regulations s. 12):
         * payment starts the month after (Act s. 23(1)), and the eve of its first day (of the 60th birthday where that's
         * in the month) is the day s. 19(1)(c) and 21(1)(b) test residence on, under 20 years; a survivor's joint
         * application with the late spouse, approved by the month of the death, pays from the month after the death (s.
         * 21(5), (6)). Empty: worked out from allowanceApplicationReceived.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth allowanceApproved;

        /**
         * The day an application for an Allowance was received (Regulations s. 12: "the day on which the application
         * was received"): its approval is effective the day they became entitled (s. 19 or 21), but not before a year
         * before it (s. 12(1) to (3)); a couple's joint one received before the late spouse's death is the survivor's
         * while it covers the payment period of the death or the next (Act s. 21(5)). Empty, with allowanceApproved
         * empty: made as soon as they were entitled, the couple's jointly while both lived.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate allowanceApplicationReceived;

        /**
         * The day a survivor married or became a common-law partner again (ISP-3008 9(f) too), no longer a survivor from
         * it (s. 2 "survivor").
         */
        @FormLine(
                form = Form.ISP_3008,
                line = "9(e)",
                name = "Have you married since the death of your former spouse or common-law partner?")
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        LocalDate marriedSinceDeath;

        public Optional<LocalDate> findDateOfDeath() {
            return Optional.ofNullable(dateOfDeath);
        }

        public Optional<YearMonth> findOasPensionFrom() {
            return Optional.ofNullable(oasPensionFrom);
        }

        public OptionalInt findResidencyYears() {
            return residencyYears == null ? OptionalInt.empty() : OptionalInt.of(residencyYears);
        }

        public Optional<YearMonth> findAllowanceApproved() {
            return Optional.ofNullable(allowanceApproved);
        }

        public Optional<LocalDate> findMarriedSinceDeath() {
            return Optional.ofNullable(marriedSinceDeath);
        }

        public Optional<LocalDate> findAllowanceApplicationReceived() {
            return Optional.ofNullable(allowanceApplicationReceived);
        }
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class DeceasedSpouse {
        @NotNull
        @FormLine(form = Form.ISP_3008, line = "9(b)", name = "Date of death")
        LocalDate dateOfDeath;

        /**
         * The late spouse's OAS pension's first month, where they were a pensioner: the survivor was then their spouse
         * entitled to the Allowance (s. 19(1)), whose joint application can stand for the Allowance for the Survivor
         * (s. 21(5)). Empty: not a pensioner, or not known.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        YearMonth oasPensionFrom;

        public Optional<YearMonth> findOasPensionFrom() {
            return Optional.ofNullable(oasPensionFrom);
        }
    }

    /** A base calendar year's return, as the income for the GIS reads it (OAS Act s. 2 "income"). */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class BaseYearReturn {
        @NotNull
        @FormLine(form = Form.T1, line = "23600", name = "Net income", precision = Precision.CENTS)
        Money netIncome;

        /**
         * Net income on the return as though the year had no income from an office, employment or business and no
         * pension income (s. 14(2)(c) and the other subsections' (c)), its deductions as they'd be then (the OAS
         * recovery's, line 23500, among them). Asked where a statement of estimated income takes its base-year part
         * from the return.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "14(2)", name = "Retirement in the payment period")
        Money netIncomeWithoutEmploymentBusinessOrPension;

        public Optional<Money> findNetIncomeWithoutEmploymentBusinessOrPension() {
            return Optional.ofNullable(netIncomeWithoutEmploymentBusinessOrPension);
        }

        @JsonIgnore
        public Money getNetIncomeWithoutEmploymentBusinessOrPension() {
            return findNetIncomeWithoutEmploymentBusinessOrPension()
                    .orElseThrow(() -> new IllegalStateException("Asked only with a statement of estimated income"));
        }

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T1, line = "11300", name = "Old age security pension", precision = Precision.CENTS)
        Money oasPension = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T1, line = "14600", name = "Net federal supplements paid", precision = Precision.CENTS)
        Money netFederalSupplements = Money.ZERO;

        /** In other income (line 13000), left out (c)(ii). */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
        Money cppDeathBenefit = Money.ZERO;

        /** The federal dividend tax credit past the tax otherwise payable (Schedule 1), its multiple left out (d). */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "2", name = "Income")
        Money unusedDividendTaxCredit = Money.ZERO;

        /**
         * The same on the return as though the year had no income from an office, employment or business and no pension
         * income, its tax otherwise payable lower without them: (d) in the base-year part of a statement of estimated
         * income (s. 14(2)(c) and the other subsections' (c)).
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.OLD_AGE_SECURITY_ACT, section = "14(2)", name = "Retirement in the payment period")
        Money unusedDividendTaxCreditWithoutEmploymentBusinessOrPension = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(form = Form.T1, line = "10100", name = "Employment income", precision = Precision.CENTS)
        Money employmentIncome = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1,
                line = "31200",
                name = "Employment insurance premiums through employment",
                precision = Precision.CENTS)
        Money eiPremiums = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1,
                line = "30800",
                name = "Base CPP or QPP contributions through employment income",
                precision = Precision.CENTS)
        Money cppContributions = Money.ZERO;

        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1,
                line = "22215",
                name = "Deduction for CPP or QPP enhanced contributions on employment income",
                precision = Precision.CENTS)
        Money enhancedCppContributions = Money.ZERO;

        /** Net self-employment income (T1 line 27, OAS Act s. 2 "income" (b), (b.1)): signed, a loss is negative. */
        @NotNull
        @Builder.Default
        @FormLine(form = Form.T1, line = "27", name = "Net self-employment income", precision = Precision.CENTS)
        Money selfEmploymentIncome = Money.ZERO;

        /** CPP contributions on self-employment income (T1 line 42100, OAS Act s. 2 "income" (b)(i)). */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1,
                line = "42100",
                name = "CPP contributions payable on self-employment income and other earnings",
                precision = Precision.CENTS)
        Money selfEmployedCppContributions = Money.ZERO;

        /** OAS Regulations s. 14's, which a statement of estimated income leaves out (OAS Act s. 14(2)(c)). */
        @Statute(act = Act.OLD_AGE_SECURITY_REGULATIONS, section = "14", name = "Pension income")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money pensionIncome = Money.ZERO;
    }
}
