package com.jagsits.financial.planning.person;

import static java.util.Comparator.naturalOrder;
import static java.util.stream.Collectors.toSet;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PeriodAbroad;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.ProvincialTuitionCarriedIn;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.FormLineByJurisdiction;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.Growth;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.common.PlanReference;
import com.jagsits.financial.planning.event.LifeEvent;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

@Value
@With
@Builder(toBuilder = true)
@Jacksonized
@RetiresBeforeLifeExpectancy
@ValidInfirmity
@ValidPensionStarts
@ValidOasPeriodsAbroad
@KnownOasAgreements
@ValidOasResidenceBefore1952
@ValidOasJuly1977
public class Taxpayer implements Person {

    @NotNull
    @NotBlank
    PersonId id;

    @Nullable
    String name;

    @NotNull
    LocalDate birthDate;

    @NotNull
    LocalDate retirementDate;

    /** Alive through the calendar year they reach it. */
    @NotNull
    @PositiveOrZero
    @Max(150)
    Integer lifeExpectancy;

    @NotNull
    @Valid
    @Builder.Default
    Opening opening = Opening.builder().build();

    /** How they pay tax not withheld. Left out, AUTO. */
    @NotNull
    @Builder.Default
    InstalmentMethod instalments = InstalmentMethod.AUTO;

    @Statute(act = Act.INCOME_TAX_ACT, section = "118.3(1)", name = "Credit for mental or physical impairment")
    boolean disabilityTaxCredit;

    /**
     * The spouse claiming the spouse amount for them adds the infirmity amount and the caregiver amount past it (ITA s.
     * 118(1)(a) C, (d)(ii)(A), (e)). Left out when dating an infirmity with infirmFrom/infirmTo.
     */
    boolean infirm;

    /**
     * The first day they depend on their spouse because of mental or physical infirmity (ITA s. 118(1)(a) C,
     * (d)(ii)(A): "at any time in the year", so any calendar year overlapping infirmFrom to infirmTo counts). Empty with
     * no infirmTo: use infirm.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate infirmFrom;

    /**
     * The last day they depend on their spouse because of mental or physical infirmity; empty with infirmFrom: no end.
     */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    LocalDate infirmTo;

    @Override
    public Optional<LocalDate> findInfirmFrom() {
        return Optional.ofNullable(infirmFrom);
    }

    @Override
    public Optional<LocalDate> findInfirmTo() {
        return Optional.ofNullable(infirmTo);
    }

    /**
     * Where the couple's incomes are equal, theirs is the income they jointly elect to treat as the higher for the child
     * care expenses (ITA s. 63(2.1)); neither: neither deducts them that year.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "63(2.1)", name = "Child care expenses of equal incomes")
    boolean childCareElectedHigherIncome;

    /**
     * Meets s. 110(1)(h)(i) (resident in Canada continuously, and receiving U.S. social security benefits each year,
     * since before 1996) or (ii) (the surviving spouse of one who did, resident since the death, the benefits received
     * by either each year since before 1996): 35% of their U.S. social security benefits more deducted on line 25600.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "110(1)(h)", name = "U.S. social security benefits")
    boolean usSocialSecurityBenefitsSinceBefore1996;

    /**
     * Their will shows a contrary intention: its gifts to their spouse stand though the province's succession law
     * would revoke them on a separation (docs/model/estates.md). Left out: it shows none.
     */
    boolean contraryIntentionAppearsByWill;

    /**
     * The estate trustees their will names, whom a reference to their estate is read to include (ITA s. 104(1)): its
     * shares are owned by them, together where there are several, for s. 256 and s. 251 (docs/model/association.md).
     * Each the plan's person, or one of its outsidePeople. A trustee who has died controls nothing from the death: the
     * association request's periods from the death's day leave them out, the last one's successors in their place
     * (newEstateTrusteeIds, else their own estate trustees where the province's trustee law has them act). They act
     * too for the trusts the taxpayer is the last trustee of, from the death, where that law has them do so. Left out,
     * none named.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(1)", name = "Reference to trust or estate")
    @Builder.Default
    List<
                    @NotNull @NotBlank
                    @PlanReference(
                            value = PlanReference.Kind.PERSON_OR_OUTSIDE_PERSON,
                            message = "must be a person id or an outsidePeople id")
                    PersonId>
            estateTrusteeIds = List.of();

    /**
     * The estate trustees appointed in place of the last of their estateTrusteeIds to die, whom the estate is read to
     * include from that death (ITA s. 104(1); the plan gives no day of its own, a convention), in place of that
     * trustee's personal representatives. Each the plan's person or one of its outsidePeople, neither the taxpayer nor
     * one of their estateTrusteeIds. Left out, none appointed.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "104(1)", name = "Reference to trust or estate")
    @Builder.Default
    List<@NotNull @NotBlank PersonId> newEstateTrusteeIds = List.of();

    /**
     * Those their will gives the residue to where the gift to their spouse doesn't take effect (no spouse in the plan
     * outlives the year of the death), each deemed to own the part of the estate's shares their share is (ITA s.
     * 256(1.2)(f)(iii)). The plan's property passing to them still leaves the household (docs/model/estates.md); they
     * reach the estate's association alone. Left out, none named.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.2)(f)(iii)", name = "Beneficiary deemed owner")
    @Builder.Default
    List<@NotNull @Valid GiftOverBeneficiary> giftOverBeneficiaries = List.of();

    /**
     * What their will gives to registered charities (a gift by will is their estate's, ITA s. 118.1(4.1)(a), (5)), in
     * startDate dollars grown with inflation to the death: paid by the estate on the day probate is
     * applied for and claimed on their final return, then the year before, then the estate's T3 (docs/model/estates.md).
     * Left out, none.
     */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(4.1)", name = "Gifts — deaths after 2015")
    Money charitableGiftsByWill = Money.ZERO;

    /**
     * The days after their death their estate representative applies for probate, the province's
     * tax paid with it (a planner's convention, docs/model/probate.md): within the year after the death. Defaults to 1
     * (the day after the death, in the estate's first taxation year, matching the wind-up's default day).
     */
    @NotNull
    @PositiveOrZero
    @Max(365)
    @Builder.Default
    Integer probateAppliedDaysAfterDeath = 1;

    /** The days after the application probate is granted, the province's return of the estate due from it. */
    @NotNull
    @PositiveOrZero
    @Max(730)
    @Builder.Default
    Integer probateGrantedDaysAfterApplication = 0;

    /** Where the province's act allows it (the sales tax credits' singlePayment). */
    boolean provincialCreditSinglePayment;

    /** What only the province's credits ask of the principal residence. Left out: none. */
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Valid
    @Nullable
    ProvincialHome provincialHome;

    public Optional<ProvincialHome> findProvincialHome() {
        return Optional.ofNullable(provincialHome);
    }

    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    CppPension cpp;

    @Valid
    @JsonProperty
    @Getter(AccessLevel.NONE)
    @Nullable
    OasPension oas;

    /**
     * From each date on, the first also before its date; empty: their spouse's at the start, else Province.DEFAULT,
     * throughout (TaxpayerNormalizer).
     */
    @NotNull
    @Builder.Default
    List<@NotNull @Valid Residence> residences = List.of();

    /**
     * The plan's corporations in whose business they're actively engaged on a regular basis, holding its shares or not
     * (ITA s. 120.4(1) "related business" (a)(ii)): a related person's dividends from it derive from a related business.
     */
    @Builder.Default
    List<
                    @NotNull
                    @PlanReference(value = PlanReference.Kind.CORPORATION, message = "must be a corporation id")
                    CorporationId>
            activeIn = List.of();

    /**
     * The plan's corporations whose business and affairs they manage, while under 18, without a significant degree of
     * influence by a parent (ITA s. 256(1.3)'s exception).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "256(1.3)", name = "Parent deemed to own shares")
    @Builder.Default
    List<
                    @NotNull
                    @PlanReference(value = PlanReference.Kind.CORPORATION, message = "must be a corporation id")
                    CorporationId>
            independentlyManagedCorporationIds = List.of();

    /**
     * The hours they worked a week, on average, in a plan corporation's business in the part of a year it operated, by
     * year, before the plan as well as in it: 20 or more is actively engaged on a regular, continuous and substantial
     * basis (ITA s. 120.4(1.1)(a)), that year and, as an earlier year, for "excluded business" (b). Where none is given
     * for a year, a shareholding's activeInBusiness stands for 20 in a plan year the business runs and the holding is
     * active, and, before the plan, from the year they attain 18 where the business ran then (docs/model/tosi.md).
     */
    @Builder.Default
    List<@NotNull @Valid HoursWorked> hoursWorked = List.of();

    @Value
    @Builder(toBuilder = true)
    @Jacksonized
    public static class HoursWorked {

        @NotNull
        @PlanReference(value = PlanReference.Kind.CORPORATION, message = "must be a corporation id")
        CorporationId corporationId;

        @NotNull
        Year year;

        @NotNull
        @DecimalMin("0")
        @DecimalMax("168")
        @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(a)", name = "Actively engaged by hours")
        BigDecimal averageWeeklyHours;
    }

    /** One their will gives a share of the residue to where the gift to their spouse doesn't take effect. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class GiftOverBeneficiary {

        /** The plan's person, or one of its outsidePeople. */
        @NotNull
        @NotBlank
        @PlanReference(
                value = PlanReference.Kind.PERSON_OR_OUTSIDE_PERSON,
                message = "must be a person id or an outsidePeople id")
        PersonId id;

        /**
         * The fair market value of their beneficial interest in the residue as a share of all of them
         * (ITA s. 256(1.2)(f)(iii)). Left out, an equal share with the others left out of what the given ones leave.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @DecimalMin(value = "0", inclusive = false)
        @DecimalMax("1")
        @Given
        Rate interestValue;

        public Optional<Rate> findInterestValue() {
            return Optional.ofNullable(interestValue);
        }
    }

    /** Their will's gifts to charities, grown with inflation from {@code startDate} to their {@code death}. */
    public Money charitableGiftsByWillAt(LocalDate startDate, LocalDate death, Market market) {
        return charitableGiftsByWill
                .times(Growth.inflation().between(startDate, death, market))
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * A year's province is the one they live in on December 31 (ITA s. 120(1), Reg. 2601).
     */
    public Province provinceIn(Year year) {
        return provinceOn(year.atDay(year.length()));
    }

    public Province provinceOn(LocalDate date) {
        return findProvince(date)
                .orElseThrow(() -> new IllegalStateException("No residence until the taxpayer is normalized"));
    }

    /**
     * Where their residences say they live on the date: the latest move by then (the first listed of a date's), or
     * before their first move, the first; empty with none listed.
     */
    public Optional<Province> findProvince(LocalDate date) {
        Residence latest = null;
        Residence first = null;
        for (var residence : residences) {
            if (!residence.from().isAfter(date)
                    && (latest == null || residence.from().isAfter(latest.from()))) {
                latest = residence;
            }
            if (first == null || residence.from().isBefore(first.from())) {
                first = residence;
            }
        }
        return Optional.ofNullable(latest != null ? latest : first).map(Residence::province);
    }

    public Set<Province> residenceProvinces() {
        return residences.stream().map(Residence::province).collect(toSet());
    }

    public Year lastYear() {
        return Year.of(birthDate.getYear() + lifeExpectancy);
    }

    /**
     * What the person's own dates give, before the plan's other events are worked out: their retirement, their birth,
     * and their death at the end of their last year. Validation reads it before a missing date is reported, so an event
     * whose date is missing is left out.
     */
    @SuppressWarnings("ConstantValue")
    public List<LifeEvent> ownEvents() {
        if (id == null) {
            return List.of();
        }
        var events = new ArrayList<LifeEvent>();
        if (retirementDate != null) {
            events.add(LifeEvent.Retirement.builder()
                    .personId(id)
                    .date(retirementDate)
                    .build());
        }
        if (birthDate != null) {
            events.add(LifeEvent.Birth.builder()
                    .personId(id)
                    .parents(List.of())
                    .date(birthDate)
                    .build());
            if (lifeExpectancy != null) {
                events.add(LifeEvent.Death.builder()
                        .personId(id)
                        .date(Years.lastDay(lastYear()))
                        .build());
            }
        }
        return events;
    }

    /** The last year any of them is alive: the plan's last. */
    public static Year lastYearOfAny(List<Taxpayer> people) {
        return people.stream().map(Taxpayer::lastYear).max(naturalOrder()).orElseThrow();
    }

    /**
     * The periods in which they ceased to reside in Canada (ITA s. 250, OAS Act s. 9(3)), in order, at any age: their
     * OAS periods abroad of that type.
     */
    public List<PeriodAbroad> periodsCeasedToReside() {
        return findOas().stream()
                .flatMap(oas -> oas.getPeriodsAbroad().stream())
                .filter(p -> p.getType() == PeriodAbroad.Type.CEASED_TO_RESIDE)
                .toList();
    }

    /** Whether they are not resident at some time from the day on: a period of having ceased to reside not over by it. */
    public boolean nonResidentAtAnyTimeFrom(LocalDate day) {
        return periodsCeasedToReside().stream().anyMatch(p -> p.until().isAfter(day));
    }

    public Optional<CppPension> findCpp() {
        return Optional.ofNullable(cpp);
    }

    public Optional<OasPension> findOas() {
        return Optional.ofNullable(oas);
    }

    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class Opening {
        /**
         * T1172 line 5: the accumulated income payments the RRSP deductions already reduced in earlier years, toward s.
         * 204.94(2)'s lifetime $50,000.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @FormLine(
                form = Form.T1172,
                line = "5",
                name = "Prior amounts used to reduce AIP additional tax",
                precision = Precision.CENTS)
        Money aipRrspReductionsUsed = Money.ZERO;

        /** On the projection's start date, shared across their TFSAs. Negative: already over-contributed. */
        @NotNull
        @Builder.Default
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "207.01(1) \"unused TFSA contribution room\"",
                name = "Unused TFSA contribution room")
        Money tfsaRoom = Money.ZERO;

        /**
         * The calendar year they first opened an FHSA (or became a successor holder); empty: taken from any FHSA
         * account's openedYear or the plan's start year when they hold one.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.6(1) \"maximum participation period\"",
                name = "Maximum participation period")
        Year fhsaFirstOpenedYear;

        /**
         * The calendar year of their first FHSA qualifying withdrawal, if made before the plan's start.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.6(1) \"maximum participation period\"",
                name = "Maximum participation period")
        Year fhsaFirstQualifyingWithdrawalYear;

        /** Schedule 15 line 15: FHSA carryforward at the start of the projection's first year (up to $8,000). */
        @FormLine(
                form = Form.T1_SCHEDULE_15,
                line = "15",
                name = "Your FHSA carryforward for the year",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money fhsaCarryforward = Money.ZERO;

        /** Schedule 15 line 42: total annual FHSA limits for all years before the projection's start. */
        @FormLine(
                form = Form.T1_SCHEDULE_15,
                line = "42",
                name = "Total annual FHSA limits for prior years",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money fhsaLifetimeContributed = Money.ZERO;

        /** Schedule 15 line 52: unused FHSA contributions from earlier years available to deduct. */
        @FormLine(
                form = Form.T1_SCHEDULE_15,
                line = "52",
                name = "Unused FHSA contributions available to deduct in future years",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money unusedFhsaContributions = Money.ZERO;

        /**
         * Taxation years already designated as a principal residence on properties disposed of before the plan's start
         * (T2091(IND), ITA s. 54 "principal residence" (c)(ii)(B)).
         */
        @NotNull
        @Builder.Default
        Set<Year> principalResidenceYearsDesignated = Set.of();

        /**
         * Last calendar year before the plan's start in which the taxpayer or their spouse of the time owned a home
         * occupied by the taxpayer (ITA s. 118.05(1) "qualifying home" (ii)-(iii)); left out, none.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        Year homeOwnedSince;

        public Optional<Year> findHomeOwnedSince() {
            return Optional.ofNullable(homeOwnedSince);
        }

        /** RC728 Schedule A: excess FHSA amount at the end of the year before the projection's start. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "207.01(1) \"excess FHSA amount\"", name = "Excess FHSA amount")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money fhsaExcess = Money.ZERO;

        /**
         * From the latest notice of assessment, shared across their RRSPs, group RRSPs and the spousal RRSPs they
         * contribute to.
         */
        @NotNull
        @Builder.Default
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146(1) \"unused RRSP deduction room\"",
                name = "Unused RRSP deduction room")
        Money rrspRoom = Money.ZERO;

        /**
         * Of earlier years not yet deducted, from the latest notice of assessment: deductible within the deduction
         * limit.
         */
        @FormLine(
                form = Form.T1_SCHEDULE_7,
                line = "1",
                name = "Unused RRSP contributions previously reported and available to deduct",
                precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money unusedRrspContributions = Money.ZERO;

        /**
         * The undeducted RRSP premiums the over-contribution tax starts from (s. 204.2(1.2) H): the unused
         * contributions less what was received out of the plans as income (each year's J), other than refunds deducted
         * under s. 146(8.2) (already off the unused contributions, s. 146(5)(a)(iii)), which no notice shows. Empty:
         * the unused contributions, as if nothing had been received.
         */
        @PositiveOrZero
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        @Statute(act = Act.INCOME_TAX_ACT, section = "204.2(1.2)", name = "Undeducted RRSP premiums")
        Money undeductedRrspPremiums;

        /**
         * The Home Buyers' Plan's participation period as the HBP statement of account gives it at the start (ITA s.
         * 146.01); empty: no balance. The projection designates each year's minimum repayment out of the year's RRSP
         * contributions, as far as they reach; what it falls short of is income.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        HomeBuyersPlanAtStart homeBuyersPlan;

        /** The Lifelong Learning Plan's, as the HBP's (s. 146.02). */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Valid
        @Nullable
        LifelongLearningPlanAtStart lifelongLearningPlan;

        /**
         * As the notice of assessment shows them: one balance for each loss year, keyed by it, the allowable part at
         * the loss year's inclusion rate, as the personal tax request's netCapitalLosses are.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(8) \"net capital loss\"", name = "Net capital loss")
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(b)", name = "Net capital losses")
        @Builder.Default
        Map<Year, @NotNull @PositiveOrZero Money> netCapitalLosses = Map.of();

        /**
         * As the notice of assessment shows them (e.g. a former business's, or carrying charges past income): one
         * balance for each loss year, keyed by it, as the personal tax request's nonCapitalLosses are.
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "111(1)(a)", name = "Non-capital losses")
        @Builder.Default
        Map<Year, @NotNull @PositiveOrZero Money> nonCapitalLosses = Map.of();

        /**
         * The pre-1986 capital loss balance for the start year, as the taxpayer's records give it (T4037 ch. 5): the net
         * capital losses of before May 23, 1985 not yet applied, less the capital gains deductions claimed since. With
         * it, what line 25300 claims past a year's taxable gains comes off other income, up to $2,000 a year (s.
         * 111(1.1)(b)); each year's return carries the rest into the next.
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
         * Last year's tax still owing at the start (T1 line 48500; negative: a refund due, line 48400), settled on the
         * first balance-due day, or on the start when that's later. Neither line holds a signed amount, so it takes no
         * form line.
         */
        @NotNull
        @Builder.Default
        @Given
        Money taxOwing = Money.ZERO;

        /**
         * Last year's net tax owing, never below nil (s. 156.1(1), s. 257: line 42000 with line 41500, line 42200 and line 42800, less line 43700
         * and the credits payable by the balance-due day, lines 45300, 45200 and 47900): with the year before's, whether this year's instalments are due and what CRA's reminders ask (s. 156.1(2)(b),
         * 161(4.01)(d)), as each year's is for the next.
         */
        @NotNull
        @PositiveOrZero
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "156.1(1) \"net tax owing\"", name = "Net tax owing")
        Money netTaxOwing = Money.ZERO;

        /**
         * The year before last's net tax owing (s. 156.1(1), as netTaxOwing is): CRA's reminders ask a quarter of it in March
         * and June (the no-calculation option, s. 156(1)(b)(i)); none given, none.
         */
        @Nullable
        @PositiveOrZero
        @Statute(act = Act.INCOME_TAX_ACT, section = "156.1(1) \"net tax owing\"", name = "Net tax owing")
        Money netTaxOwingYearBefore;

        /**
         * Last year's instalment bases, one a tax: the prior-year option's (s. 156(1)(a)(ii)) when they pay every
         * quarter; none given, none.
         */
        @Valid
        @Nullable
        InstalmentBases instalmentBases;

        /**
         * Last year's deduction for the split-pension amount elected with their spouse (line 21000, s. 60(c); s.
         * 60.03(1) "split-pension amount"): the first year's optimal split is the one nearest it among those near the
         * least tax, where last year's spouse is still this year's, as each year's is for the next.
         */
        @FormLine(
                form = Form.T1,
                line = "21000",
                name = "Deduction for elected split-pension amount",
                precision = Precision.CENTS)
        @Statute(act = Act.INCOME_TAX_ACT, section = "60.03(1) \"split-pension amount\"", name = "Split-pension amount")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money splitPensionDeduction = Money.ZERO;

        /**
         * Donations of earlier years not yet claimed, by the year made (Schedule 9): the household claims them with its
         * own, oldest first, until five years after.
         */
        @Builder.Default
        @Statute(act = Act.INCOME_TAX_ACT, section = "118.1(1)", name = "Total charitable gifts")
        Map<Year, @NotNull @PositiveOrZero Money> donations = Map.of();

        /**
         * Alternative minimum tax of earlier years not yet recovered, by the year paid (T691 Part 8): recovered against
         * later regular tax above the minimum amount, until seven years after.
         */
        @FormLine(
                form = Form.T691,
                line = "Part 8 line 1",
                name = "Minimum tax carryover from previous years",
                precision = Precision.CENTS)
        @Builder.Default
        Map<Year, @NotNull @PositiveOrZero Money> minimumTaxCarryover = Map.of();

        /**
         * The unused federal tuition amount, as the notice of assessment shows it (Schedule 11's carry-forward): claimed
         * as far as each year's tax takes it, with no end (ITA s. 118.61).
         */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "118.61(1)",
                name = "Unused tuition, textbook and education tax credits")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money tuitionCarriedForward = Money.ZERO;

        /**
         * The province's unused tuition and education credits, as its notice of assessment shows them, as an amount:
         * claimed as far as each year's provincial tax takes it, by the province's own Act (the personal tax request's
         * provincialTuitionCarriedForward).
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
         * The GIS and the Allowance paid in the start year before the start, as the year's T4A(OAS) has them so far:
         * income of the start year's return (ITA s. 56(1)(a)(i), line 14600), moving no money (the balances at the
         * start hold them).
         */
        @FormLine(form = Form.T4A_OAS, line = "21", name = "Net supplements paid", precision = Precision.CENTS)
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money netSupplementsPaidBeforeStart = Money.ZERO;

        /**
         * Assessed income from the taxation year before the plan's start year (base year for July–December benefits
         * and OAS recovery withholding in the start year, and January–June of the following year). Empty: none.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        BaseYearIncome yearBefore;

        /**
         * Assessed income from two taxation years before the plan's start year (base year for January–June benefits
         * and OAS recovery withholding in the start year). Empty: none.
         */
        @Valid
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        BaseYearIncome twoYearsBefore;

        public Optional<BaseYearIncome> findYearBefore() {
            return Optional.ofNullable(yearBefore);
        }

        public Optional<BaseYearIncome> findTwoYearsBefore() {
            return Optional.ofNullable(twoYearsBefore);
        }

        public Optional<Year> findFhsaFirstOpenedYear() {
            return Optional.ofNullable(fhsaFirstOpenedYear);
        }

        public Optional<Year> findFhsaFirstQualifyingWithdrawalYear() {
            return Optional.ofNullable(fhsaFirstQualifyingWithdrawalYear);
        }

        public Optional<Money> findNetTaxOwingYearBefore() {
            return Optional.ofNullable(netTaxOwingYearBefore);
        }

        public Optional<InstalmentBases> findInstalmentBases() {
            return Optional.ofNullable(instalmentBases);
        }

        public Optional<Money> findUndeductedRrspPremiums() {
            return Optional.ofNullable(undeductedRrspPremiums);
        }

        public Optional<HomeBuyersPlanAtStart> findHomeBuyersPlan() {
            return Optional.ofNullable(homeBuyersPlan);
        }

        public Optional<LifelongLearningPlanAtStart> findLifelongLearningPlan() {
            return Optional.ofNullable(lifelongLearningPlan);
        }

        /** The projection's opening book of them: the unused contributions when not given (s. 204.2(1.2) H). */
        @JsonIgnore
        public Money getUndeductedRrspPremiums() {
            return findUndeductedRrspPremiums().orElse(unusedRrspContributions);
        }
    }

    /**
     * A pre-plan base taxation year's assessed return (net income, T1 line 23600, and optional adjusted income):
     * feeds child benefits (ITA s. 122.6), sales tax credits (s. 122.5), GIS/Allowance (OAS Act s. 2), RESP
     * income-tested grants (CESA ss. 5–6), and OAS recovery withholding (s. 180.2(3)).
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class BaseYearIncome {

        /** T1 line 23600 net income for the base taxation year. */
        @NotNull
        @FormLine(form = Form.T1, line = "23600", name = "Net income", precision = Precision.CENTS)
        Money netIncome;

        /**
         * Adjusted income for the base taxation year (net income plus split income, ITA ss. 122.5(1), 122.6, 180.2(1)).
         * Empty: taken as {@code netIncome}.
         */
        @JsonProperty
        @Getter(AccessLevel.NONE)
        @Nullable
        // Error Prone reads the annotation after the doc comment as a malformed Javadoc tag: there's none.
        @SuppressWarnings("UnrecognisedJavadocTag")
        @Statute(act = Act.INCOME_TAX_ACT, section = "122.6", name = "Adjusted income")
        Money adjustedIncome;

        public Optional<Money> findAdjustedIncome() {
            return Optional.ofNullable(adjustedIncome);
        }

        @JsonIgnore
        public Money effectiveAdjustedIncome() {
            return findAdjustedIncome().orElse(netIncome);
        }
    }

    /**
     * s. 146.01(4)'s A, B and C for the participation period before the plan's start year: its HBP balance (s.
     * 146.01(1)) is what was withdrawn less what was repaid and included in income.
     */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class HomeBuyersPlanAtStart {

        /** The statement's total withdrawals: the period's eligible amounts received. */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(4)", name = "Home Buyers' Plan repayment")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eligibleAmountsReceived = Money.ZERO;

        /** The statement's total repayments: designated under s. 146.01(3). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(3)", name = "Home Buyers' Plan repayment designation")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money repaymentsDesignated = Money.ZERO;

        /** What was included in income for repayments not made (s. 146.01(4), (5)). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(4)", name = "Home Buyers' Plan repayment")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money amountsIncluded = Money.ZERO;

        /** October 1 of the year after the withdrawals (s. 146.01(1) "completion date"). */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.01(1) \"completion date\"", name = "Completion date")
        @NotNull
        LocalDate completionDate;
    }

    /** s. 146.02(4)'s A, B and C before the plan's start year, as the HBP's, with what places its repayment period. */
    @Value
    @With
    @Builder(toBuilder = true)
    @Jacksonized
    public static class LifelongLearningPlanAtStart {

        @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(4)", name = "Lifelong Learning Plan repayment")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money eligibleAmountsReceived = Money.ZERO;

        @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(3)", name = "Lifelong Learning Plan repayment designation")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money repaymentsDesignated = Money.ZERO;

        @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(4)", name = "Lifelong Learning Plan repayment")
        @NotNull
        @PositiveOrZero
        @Builder.Default
        Money amountsIncluded = Money.ZERO;

        /** The year of the period's first withdrawal (s. 146.02(1) "participation period"). */
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "146.02(1) \"participation period\"",
                name = "Participation period")
        @NotNull
        Year participationPeriodStart;

        /** The student the withdrawals were for: you, or your spouse (Schedule 7 line 26400). */
        @FormLine(
                form = Form.T1_SCHEDULE_7,
                line = "26400",
                name = "Designate your spouse or common-law partner as the student")
        @NotNull
        @Builder.Default
        Student student = Student.INDIVIDUAL;

        /**
         * The period's years in which the student is a qualifying student for at least three months (s. 146.02(1)
         * "repayment period"), past and planned; a year not listed is none (the plan models no study).
         */
        @Statute(act = Act.INCOME_TAX_ACT, section = "146.02(1) \"repayment period\"", name = "Repayment period")
        @Builder.Default
        Set<@NotNull Year> qualifyingStudentYears = Set.of();

        /** s. 146.02(1) "eligible amount" (b). */
        public enum Student {
            INDIVIDUAL,
            SPOUSE
        }
    }
}
