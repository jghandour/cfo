package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.form.Form.T1;
import static com.jagsits.financial.common.form.Form.T4RIF;
import static com.jagsits.financial.common.form.Form.T691;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.NetCapitalLosses;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.payroll.PayrollDeductions;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.SortedMap;
import java.util.TreeMap;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * What the tax engine takes for one person and year: total income by line, and what the deductions and credits need. It
 * is what the engine prepares from the request's {@code Taxpayer} (what a person enters), the split income apart.
 *
 * @param province           province or territory of residence on December 31 (or date of death)
 * @param age                age attained before year-end (for age-gated rules; {@link #ageAttained} accounts for date of death)
 * @param calendarYearEndAge age at December 31 if alive ({@link #ageAtYearEnd(Year, LocalDate)}), for ITA s. 122.7(12)(b)
 *     when dying after June 30; null when birth date is not given (falls back to {@code age})
 * @param status             dates, union, separation and student status facts ({@link Status})
 * @param lines              total income by line (OAS before the recovery tax), with split income left out
 * @param sources            T5 slips, T3 slips and business statements ({@link Sources})
 * @param splitIncome        split income (TOSI) dividends and trust box 26 other income taxed at top rates outside
 *     the brackets ({@link SplitDividends})
 * @param pension            RRIF payments, eligible and qualified pension income, split-pension deduction and CPP
 *     disability benefits ({@link Pension})
 * @param usSocialSecurity   U.S. social security benefits, treaty deductions and state tax ({@link UsSocialSecurity})
 * @param deductions         deductions in computing net income (Division B and Division C-adjacent payroll/child
 *     care/relocation items; {@link Deductions})
 * @param taxableDeductions  loss carry-forwards and northern residents deduction in computing taxable income
 *     ({@link TaxableDeductions})
 * @param tuition            tuition fees, carry-forwards and designations ({@link Tuition})
 * @param credits            personal credit facts, gifts, CWB advances and minimum tax carryovers ({@link Credits})
 * @param separateReturns    rights or things election (s. 70(2)), s. 118.93 line/section 110 caps and separate return
 *     claims ({@link SeparateReturns})
 * @param elections          explicitly given deduction, credit and loss elections ({@link Elections})
 * @param claims             household-level resolved dependant, spouse, medical and donation claims ({@link Claims})
 * @param rules              how the return chooses ungiven claims; null, the pure engine refuses ungiven elections
 *     ({@link ElectingPersonalTaxEngine} sets them)
 * @param lawChanges         changes to the law the return is worked out under (a stress case's); none: the law
 */
@With
@Builder(toBuilder = true)
public record TaxpayerIncome(
        Province province,
        int age,
        @Nullable Integer calendarYearEndAge,
        Status status,
        T1Income lines,
        Sources sources,
        SplitDividends splitIncome,
        Pension pension,
        UsSocialSecurity usSocialSecurity,
        Deductions deductions,
        TaxableDeductions taxableDeductions,
        Tuition tuition,
        Credits credits,
        SeparateReturns separateReturns,
        Elections elections,
        Claims claims,
        @Nullable ReturnRules rules,
        LawChanges lawChanges) {

    public TaxpayerIncome {
        requireNonNull(province);
        requireNonNull(status);
        requireNonNull(lines);
        requireNonNull(sources);
        requireNonNull(splitIncome);
        requireNonNull(pension);
        requireNonNull(usSocialSecurity);
        requireNonNull(deductions);
        requireNonNull(taxableDeductions);
        requireNonNull(tuition);
        requireNonNull(credits);
        requireNonNull(separateReturns);
        requireNonNull(elections);
        requireNonNull(claims);
        requireNonNull(lawChanges);
    }

    /**
     * The age attained before the end of {@code year} (s. 118(2) "has attained", s. 122.51(1) "eligible individual"
     * (b)): one who dies in the year before their birthday never attains its age.
     */
    public static int ageAttained(Year year, LocalDate birthDate, @Nullable LocalDate dateOfDeath) {
        int attained = year.getValue() - birthDate.getYear();
        boolean diesBeforeBirthday = dateOfDeath != null
                && Year.from(dateOfDeath).equals(year)
                && dateOfDeath.isBefore(birthDate.withYear(year.getValue()));
        return diesBeforeBirthday ? attained - 1 : attained;
    }

    /**
     * The age the individual would be at the end of {@code year} if alive (ITA s. 122.7(12)(b), for a death after
     * June 30).
     */
    public static int ageAtYearEnd(Year year, LocalDate birthDate) {
        return year.getValue() - birthDate.getYear();
    }

    /** Age at the end of the calendar year if alive (falls back to {@link #age} when birth date was not given). */
    public int ageAtYearEnd() {
        return calendarYearEndAge != null ? calendarYearEndAge : age;
    }

    public static TaxpayerIncomeBuilder builder() {
        return new TaxpayerIncomeBuilder()
                .status(Status.NONE)
                .lines(T1Income.NONE)
                .sources(Sources.NONE)
                .splitIncome(SplitDividends.NONE)
                .pension(Pension.NONE)
                .usSocialSecurity(UsSocialSecurity.NONE)
                .deductions(Deductions.NONE)
                .taxableDeductions(TaxableDeductions.NONE)
                .tuition(Tuition.NONE)
                .credits(Credits.NONE)
                .separateReturns(SeparateReturns.NONE)
                .elections(Elections.NONE)
                .claims(Claims.NONE)
                .lawChanges(LawChanges.NONE);
    }

    /**
     * The dividend lines as the filer writes them from the slips (lines 12000 and 12010: T5 boxes 24 and 10, T3 boxes 49
     * and 23, added), less the split income's, where the dividends came on slips; as they are where none did.
     */
    TaxpayerIncome dividendsFromSlips() {
        if (sources.t5Slips().isEmpty() && sources.t3Slips().isEmpty()) {
            return this;
        }
        return withLines(lines.toBuilder()
                .eligibleDividends(
                        DividendSlip.sum(sources.t5Slips(), sources.t3Slips(), DividendSlip::getEligibleDividends)
                                .minus(splitIncome.eligible()))
                .nonEligibleDividends(
                        DividendSlip.sum(sources.t5Slips(), sources.t3Slips(), DividendSlip::getNonEligibleDividends)
                                .minus(splitIncome.nonEligible()))
                .build());
    }

    /**
     * With the RRIF's payments on their line and in eligible pension income: line 11500 at {@code pensionFromAge} or
     * older (the payments are then "pension income" for the credit, s. 118(7)), line 13000 before.
     */
    TaxpayerIncome pensionPlaced(int pensionFromAge) {
        Money rrifPayments = pension.rrifPayments();
        if (!rrifPayments.isPositive()) {
            return this;
        }
        boolean isPension = age >= pensionFromAge;
        return toBuilder()
                .lines(lines.toBuilder()
                        .pensionIncome(lines.pensionIncome().plus(isPension ? rrifPayments : Money.ZERO))
                        .otherIncome(lines.otherIncome().plus(isPension ? Money.ZERO : rrifPayments))
                        .build())
                .pension(pension.toBuilder()
                        .eligible(pension.eligible().plus(rrifPayments))
                        .rrifPayments(Money.ZERO)
                        .build())
                .build();
    }

    /**
     * Pays non-business-income tax to credit (s. 126(1)(a)): on the foreign income (T5 box 16), or a U.S. state's on
     * the U.S. social security benefits.
     */
    boolean paysForeignNonBusinessTax() {
        return lines.foreignNonBusinessTaxPaid().isPositive()
                || usSocialSecurity.stateTaxPaid().isPositive();
    }

    /**
     * Whether the year may deduct a net capital loss of its own (s. 111(2)): in the year of death or the year before,
     * with the year's capital losses past its gains (Schedule 3 line 19900).
     */
    boolean claimsYearsNetCapitalLoss() {
        return status.diesThisYearOrNext() && lines.totalCapitalGains().isNegative();
    }

    /** Whether the final return takes losses the estate elects under s. 164(6)(c) or (d). */
    boolean takesEstateLosses() {
        return lines.findCapitalLossesTransferred().isPresent()
                || deductions.terminalLossTransferred().isPositive()
                || deductions.rentalTerminalLossTransferred().isPositive();
    }

    /** The year as it would be without the estate's elections under s. 164(6)(c) and (d): s. 164(6)(f)'s measure. */
    TaxpayerIncome withoutEstateLosses() {
        var builder = toBuilder()
                .lines(lines.toBuilder().capitalLossesTransferred(null).build());
        if (deductions.terminalLossTransferred().isPositive()
                || deductions.rentalTerminalLossTransferred().isPositive()) {
            builder.deductions(deductions.toBuilder()
                    .terminalLossTransferred(Money.ZERO)
                    .rentalTerminalLossTransferred(Money.ZERO)
                    .build());
        }
        return builder.build();
    }

    public Optional<Money> findForeignTaxDeductionClaimed() {
        return Optional.ofNullable(elections.foreignTaxDeduction());
    }

    public Optional<Money> findGiftsClaimed() {
        return elections.gifts().findGiven();
    }

    public Optional<Money> findSplitPensionAmount() {
        return Optional.ofNullable(elections.splitPensionAmount());
    }

    public Optional<Money> findNetIncomeBeforeSeparation(Money yearOasRecovery) {
        return Optional.ofNullable(status.separationIncome())
                .map(s -> s.netIncome(deductions.rrsp(), lines.oasPension(), yearOasRecovery));
    }

    /** Personal status in the year: marriage/separation, death milestones, and student status. */
    @With
    @Builder(toBuilder = true)
    public record Status(
            Factor marriedMonthsFactor,
            boolean widowed,
            boolean unmarriedBeforeUnion,
            @Nullable SeparationIncome separationIncome,
            boolean diesThisYear,
            boolean diesThisYearOrNext,
            boolean diesBeforeJuly,
            boolean diesBeforeYearEnd,

            @Statute(
                    act = Act.INCOME_TAX_ACT,
                    section = "122.7(1) \"ineligible individual\"",
                    name = "Ineligible individual (Canada workers benefit)")
            boolean fullTimeStudentOver13Weeks) {

        public static final Status NONE = builder().build();

        public Status {
            requireNonNull(marriedMonthsFactor);
        }

        public static StatusBuilder builder() {
            return new StatusBuilder().marriedMonthsFactor(Factor.ONE);
        }
    }

    /** Information slips (T5 and T3) and self-employed business schedules (T2125) supporting the T1 lines. */
    @With
    @Builder(toBuilder = true)
    public record Sources(List<T5Slip> t5Slips, List<T3Slip> t3Slips, List<T2125Lines> businesses) {

        public static final Sources NONE = builder().build();

        public Sources {
            t5Slips = t5Slips.isEmpty() ? List.of() : List.copyOf(t5Slips);
            t3Slips = t3Slips.isEmpty() ? List.of() : List.copyOf(t3Slips);
            businesses = businesses.isEmpty() ? List.of() : List.copyOf(businesses);
        }

        public static SourcesBuilder builder() {
            return new SourcesBuilder().t5Slips(List.of()).t3Slips(List.of()).businesses(List.of());
        }
    }

    /** Pension, RRIF, pension-splitting base/deduction, and CPP disability benefit inputs. */
    @With
    @Builder(toBuilder = true)
    public record Pension(
            @FormLine(form = T4RIF, line = "16", name = "Taxable amounts", precision = Precision.CENTS)
            Money rrifPayments,

            @FormLine(
                    form = Form.T1_FEDERAL_WORKSHEET,
                    line = "31400 line 8",
                    name = "Eligible pension income",
                    precision = Precision.CENTS)
            Money eligible,

            Money qualified,

            @FormLine(
                    form = T1,
                    line = "21000",
                    name = "Deduction for elected split-pension amount",
                    precision = Precision.CENTS)
            Money splitDeduction,

            @FormLine(
                    form = T1,
                    line = "21000",
                    name = "Deduction for elected split-pension amount",
                    precision = Precision.CENTS)
            Money splitDeductionLastYear,

            Money cppDisabilityBenefits) {

        public static final Pension NONE = builder().build();

        public Pension {
            requireNonNull(rrifPayments);
            requireNonNull(eligible);
            requireNonNull(qualified);
            requireNonNull(splitDeduction);
            requireNonNull(splitDeductionLastYear);
            requireNonNull(cppDisabilityBenefits);
        }

        public static PensionBuilder builder() {
            return new PensionBuilder()
                    .rrifPayments(Money.ZERO)
                    .eligible(Money.ZERO)
                    .qualified(Money.ZERO)
                    .splitDeduction(Money.ZERO)
                    .splitDeductionLastYear(Money.ZERO)
                    .cppDisabilityBenefits(Money.ZERO);
        }
    }

    /** U.S. social security benefits and any U.S. state income tax paid on them. */
    @With
    @Builder(toBuilder = true)
    public record UsSocialSecurity(
            Money benefits, boolean sinceBefore1996, Money stateTaxPaid, Money benefitsStateTaxed) {

        public static final UsSocialSecurity NONE = builder().build();

        public UsSocialSecurity {
            requireNonNull(benefits);
            requireNonNull(stateTaxPaid);
            requireNonNull(benefitsStateTaxed);
        }

        public static UsSocialSecurityBuilder builder() {
            return new UsSocialSecurityBuilder()
                    .benefits(Money.ZERO)
                    .stateTaxPaid(Money.ZERO)
                    .benefitsStateTaxed(Money.ZERO);
        }
    }

    /** T1 Step 3 deductions from total income to net income (excluding line 21000 split-pension deduction). */
    @With
    @Builder(toBuilder = true)
    public record Deductions(
            Money baseCppContributions,
            Money enhancedCppContributions,
            SelfEmployedCpp selfEmployedCpp,
            Money eiPremiums,
            Money rrsp,
            Money fhsa,
            Money carryingCharges,
            Money foreignCarryingCharges,

            @FormLine(
                    form = T1,
                    line = "21200",
                    name = "Annual union, professional, or like dues",
                    precision = Precision.CENTS)
            Money unionDues,

            @FormLine(form = T1, line = "22900", name = "Other employment expenses", precision = Precision.CENTS)
            Money employmentExpenses,

            @FormLine(
                    form = T691,
                    line = "Part 1 line 70",
                    name = "Employment expenses claimed and calculated as a commission employee (excluding amounts"
                            + " claimed as a salaried employee)",
                    precision = Precision.CENTS)
            @FormLine(
                    form = Form.T691,
                    line = "67926",
                    name = "Allowed office and employment expenses",
                    precision = Precision.CENTS)
            Money commissionEmployeeExpenses,

            @FormLine(form = T1, line = "22000", name = "Support payments made", precision = Precision.CENTS)
            Money supportPayments,

            @FormLine(form = T1, line = "21400", name = "Child care expenses", precision = Precision.CENTS)
            Money childCare,

            @Nullable T778Lines t778,

            @FormLine(form = T1, line = "21500", name = "Disability supports deduction", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "64", name = "Disability supports deduction")
            Money disabilitySupports,

            @FormLine(form = T1, line = "21900", name = "Moving expenses", precision = Precision.CENTS)
            @Statute(act = Act.INCOME_TAX_ACT, section = "62(1)", name = "Moving expenses")
            Money movingExpenses,

            Money shareholderLoanRepaid,
            Money terminalLossTransferred,
            Money rentalTerminalLossTransferred) {

        public static final Deductions NONE = builder().build();

        public Deductions {
            requireNonNull(baseCppContributions);
            requireNonNull(enhancedCppContributions);
            requireNonNull(selfEmployedCpp);
            requireNonNull(eiPremiums);
            requireNonNull(rrsp);
            requireNonNull(fhsa);
            requireNonNull(carryingCharges);
            requireNonNull(foreignCarryingCharges);
            requireNonNull(unionDues);
            requireNonNull(employmentExpenses);
            requireNonNull(commissionEmployeeExpenses);
            requireNonNull(supportPayments);
            requireNonNull(childCare);
            requireNonNull(disabilitySupports);
            requireNonNull(movingExpenses);
            requireNonNull(shareholderLoanRepaid);
            terminalLossTransferred = terminalLossTransferred == null ? Money.ZERO : terminalLossTransferred;
            rentalTerminalLossTransferred =
                    rentalTerminalLossTransferred == null ? Money.ZERO : rentalTerminalLossTransferred;
        }

        public static DeductionsBuilder builder() {
            return new DeductionsBuilder()
                    .baseCppContributions(Money.ZERO)
                    .enhancedCppContributions(Money.ZERO)
                    .selfEmployedCpp(SelfEmployedCpp.NONE)
                    .eiPremiums(Money.ZERO)
                    .rrsp(Money.ZERO)
                    .fhsa(Money.ZERO)
                    .carryingCharges(Money.ZERO)
                    .foreignCarryingCharges(Money.ZERO)
                    .unionDues(Money.ZERO)
                    .employmentExpenses(Money.ZERO)
                    .commissionEmployeeExpenses(Money.ZERO)
                    .supportPayments(Money.ZERO)
                    .childCare(Money.ZERO)
                    .disabilitySupports(Money.ZERO)
                    .movingExpenses(Money.ZERO)
                    .shareholderLoanRepaid(Money.ZERO)
                    .terminalLossTransferred(Money.ZERO)
                    .rentalTerminalLossTransferred(Money.ZERO);
        }
    }

    /** T1 Step 4 taxable income deductions: carried-in loss balances and northern residents deduction. */
    @With
    @Builder(toBuilder = true)
    public record TaxableDeductions(
            NetCapitalLosses<Year> netCapitalLosses,
            Money pre1986CapitalLossBalance,
            SortedMap<Year, Money> nonCapitalLosses,
            Money northernResidents) {

        public static final TaxableDeductions NONE = builder().build();

        public TaxableDeductions {
            requireNonNull(netCapitalLosses);
            requireNonNull(pre1986CapitalLossBalance);
            nonCapitalLosses = nonCapitalLosses.isEmpty()
                    ? Collections.emptySortedMap()
                    : Collections.unmodifiableSortedMap(new TreeMap<>(nonCapitalLosses));
            requireNonNull(northernResidents);
        }

        public static TaxableDeductionsBuilder builder() {
            return new TaxableDeductionsBuilder()
                    .netCapitalLosses(NetCapitalLosses.none())
                    .pre1986CapitalLossBalance(Money.ZERO)
                    .nonCapitalLosses(Collections.emptySortedMap())
                    .northernResidents(Money.ZERO);
        }
    }

    /** Schedule 11 tuition fees, unused carry-forwards, and transfers. */
    @With
    @Builder(toBuilder = true)
    public record Tuition(
            Money fees,
            Money carriedForward,
            Money provincialCarriedForward,
            Money designated,
            List<Money> fromChildren) {

        public static final Tuition NONE = builder().build();

        public Tuition {
            requireNonNull(fees);
            requireNonNull(carriedForward);
            requireNonNull(provincialCarriedForward);
            requireNonNull(designated);
            fromChildren = fromChildren.isEmpty() ? List.of() : List.copyOf(fromChildren);
        }

        public static TuitionBuilder builder() {
            return new TuitionBuilder()
                    .fees(Money.ZERO)
                    .carriedForward(Money.ZERO)
                    .provincialCarriedForward(Money.ZERO)
                    .designated(Money.ZERO)
                    .fromChildren(List.of());
        }
    }

    /** Taxpayer-level tax credit, donation, minimum-tax carryover, and CWB advance inputs (T1 Step 5 and T691). */
    @With
    @Builder(toBuilder = true)
    public record Credits(
            boolean disability,
            @Nullable Boolean claimsDisabilityAmount,
            List<PersonalTaxRequest.MedicalExpense> medicalExpenses,

            @FormLine(
                    form = Form.T1_FEDERAL_WORKSHEET,
                    line = "31600 line 3",
                    name = "Total of child care and attendant care expenses for you",
                    precision = Precision.CENTS)
            Money disabilityCareExpenses,

            boolean infirm,
            boolean supportsSpouse,
            boolean childCareSupportingPerson,
            List<Money> adoptionExpenses,
            Money homeBuyersAmount,
            Money ownGifts,
            Money estateGifts,
            WorkersBenefitAdvancesPaid workersBenefitAdvancesPaid,
            Money workersBenefitAddBack,
            Money minimumTaxCarryover,
            Money giftedSecuritiesCapitalGains,
            Money respAipAdditionalTax) {

        public static final Credits NONE = builder().build();

        public Credits {
            medicalExpenses =
                    medicalExpenses == null || medicalExpenses.isEmpty() ? List.of() : List.copyOf(medicalExpenses);
            disabilityCareExpenses = disabilityCareExpenses == null ? Money.ZERO : disabilityCareExpenses;
            adoptionExpenses = adoptionExpenses.isEmpty() ? List.of() : List.copyOf(adoptionExpenses);
            requireNonNull(homeBuyersAmount);
            requireNonNull(ownGifts);
            requireNonNull(estateGifts);
            requireNonNull(workersBenefitAdvancesPaid);
            requireNonNull(workersBenefitAddBack);
            requireNonNull(minimumTaxCarryover);
            requireNonNull(giftedSecuritiesCapitalGains);
            requireNonNull(respAipAdditionalTax);
        }

        public static CreditsBuilder builder() {
            return new CreditsBuilder()
                    .medicalExpenses(List.of())
                    .disabilityCareExpenses(Money.ZERO)
                    .adoptionExpenses(List.of())
                    .homeBuyersAmount(Money.ZERO)
                    .ownGifts(Money.ZERO)
                    .estateGifts(Money.ZERO)
                    .workersBenefitAdvancesPaid(WorkersBenefitAdvancesPaid.NONE)
                    .workersBenefitAddBack(Money.ZERO)
                    .minimumTaxCarryover(Money.ZERO)
                    .giftedSecuritiesCapitalGains(Money.ZERO)
                    .respAipAdditionalTax(Money.ZERO);
        }
    }

    /** Separate return of rights or things (s. 70(2)) and cross-return s. 118.93 / s. 114.2 claim caps. */
    @With
    @Builder(toBuilder = true)
    public record SeparateReturns(
            @Statute(act = Act.INCOME_TAX_ACT, section = "70(2)", name = "Rights or things return")
            Money rightsOrThings,

            @Nullable Boolean elected,
            PersonalTaxRequest.@Nullable SeparateReturnClaims finalReturnClaims,
            PersonalTaxRequest.@Nullable SeparateReturnClaims rightsOrThingsClaims,
            @Nullable Boolean claimsSpouseAmount,
            @Nullable ProvincialClaim provincialClaim,
            @Nullable ProvincialClaim rightsOrThingsProvincialClaim,
            boolean separateReturn,
            LineCaps federalLineCaps,
            LineCaps provincialLineCaps,
            Section110Caps section110Caps) {

        public static final SeparateReturns NONE = builder().build();

        public SeparateReturns {
            requireNonNull(rightsOrThings);
            requireNonNull(federalLineCaps);
            requireNonNull(provincialLineCaps);
            requireNonNull(section110Caps);
        }

        public static SeparateReturnsBuilder builder() {
            return new SeparateReturnsBuilder()
                    .rightsOrThings(Money.ZERO)
                    .federalLineCaps(LineCaps.NONE)
                    .provincialLineCaps(LineCaps.NONE)
                    .section110Caps(Section110Caps.NONE);
        }
    }

    /** Return elections and optional claim amounts (given vs left to the electing engine). */
    @With
    @Builder(toBuilder = true)
    public record Elections(
            @Nullable Money foreignTaxDeduction,
            Claim foreignTaxCredit,
            Claim netCapitalLosses,
            Claim netCapitalLossForYear,
            Claim nonCapitalLosses,
            Claim minimumTaxCarryover,
            Claim gifts,
            @Nullable Money splitPensionAmount,
            @Nullable Boolean claimsSpouseAmount) {

        public static final Elections NONE = builder().build();

        public Elections {
            foreignTaxCredit = foreignTaxCredit == null ? Claim.LeftOut.LEFT_OUT : foreignTaxCredit;
            netCapitalLosses = netCapitalLosses == null ? Claim.LeftOut.LEFT_OUT : netCapitalLosses;
            netCapitalLossForYear = netCapitalLossForYear == null ? Claim.LeftOut.LEFT_OUT : netCapitalLossForYear;
            nonCapitalLosses = nonCapitalLosses == null ? Claim.LeftOut.LEFT_OUT : nonCapitalLosses;
            minimumTaxCarryover = minimumTaxCarryover == null ? Claim.LeftOut.LEFT_OUT : minimumTaxCarryover;
            gifts = gifts == null ? Claim.LeftOut.LEFT_OUT : gifts;
        }

        public static ElectionsBuilder builder() {
            return new ElectionsBuilder()
                    .foreignTaxCredit(Claim.LeftOut.LEFT_OUT)
                    .netCapitalLosses(Claim.LeftOut.LEFT_OUT)
                    .netCapitalLossForYear(Claim.LeftOut.LEFT_OUT)
                    .nonCapitalLosses(Claim.LeftOut.LEFT_OUT)
                    .minimumTaxCarryover(Claim.LeftOut.LEFT_OUT)
                    .gifts(Claim.LeftOut.LEFT_OUT);
        }
    }

    /**
     * In the year a couple separated, a person's income while married and not separated (s. 118(1)(a) C.1), before the
     * period's RRSP deduction (s. 146(5)) and prorated OAS recovery (s. 60(w), s. 180.2(2)).
     */
    @Builder(toBuilder = true)
    public record SeparationIncome(Money income, Money rrspPremiumsWhileMarried, Money oasPensionWhileMarried) {

        public static SeparationIncomeBuilder builder() {
            return new SeparationIncomeBuilder()
                    .income(Money.ZERO)
                    .rrspPremiumsWhileMarried(Money.ZERO)
                    .oasPensionWhileMarried(Money.ZERO);
        }

        public SeparationIncome {
            requireNonNull(income);
            requireNonNull(rrspPremiumsWhileMarried);
            requireNonNull(oasPensionWhileMarried);
        }

        Money netIncome(Money rrspDeduction, Money yearOas, Money yearOasRecovery) {
            Money rrsp = rrspDeduction.min(rrspPremiumsWhileMarried);
            Money recovery = oasPensionWhileMarried.isPositive() && yearOas.isPositive()
                    ? yearOasRecovery.times(Ratio.of(oasPensionWhileMarried.min(yearOas), yearOas))
                    : Money.ZERO;
            return income.minus(rrsp).minus(recovery).atLeastZero();
        }
    }

    /**
     * The incomes from the businesses, a loss not netted: s. 63(3) "earned income" (c) and s. 122.7(1) "working income"
     * (c).
     */
    @FormLine(
            form = Form.T1_SCHEDULE_6,
            line = "3",
            name = "Total self-employment income (excluding losses)",
            precision = Precision.CENTS)
    Money businessIncomes() {
        var businesses = sources.businesses();
        if (businesses.isEmpty()) {
            return Money.ZERO;
        }
        Money total = Money.ZERO;
        for (int i = 0; i < businesses.size(); i++) {
            Money net = businesses.get(i).netIncome();
            if (net.isPositive()) {
                total = total.plus(net);
            }
        }
        return total;
    }

    /** The losses from the businesses, each a source's (s. 111(8) E(a)). */
    Money businessLosses() {
        var businesses = sources.businesses();
        if (businesses.isEmpty()) {
            return Money.ZERO;
        }
        Money total = Money.ZERO;
        for (int i = 0; i < businesses.size(); i++) {
            Money net = businesses.get(i).netIncome();
            if (net.isNegative()) {
                total = total.minus(net);
            }
        }
        return total;
    }

    /**
     * The year's CPP contributions on self-employed earnings, as Schedule 8 Part 4 or 5 works them.
     *
     * @param earnings  line 1: line 27 prorated by Part 2 line A's months (CPP Act s. 13(1)), a loss kept (line 3
     *     floors it); nil without a business
     * @param required  s. 10's base, first and second additional contributions (Part 4 lines 10 to 12, Part 5 lines
     *     43 to 45)
     * @param credit    line 31000 (s. 118.7 B(c))
     * @param deduction line 22200 (s. 60(e))
     * @param payable   line 42100
     */
    @Builder(toBuilder = true)
    public record SelfEmployedCpp(
            Money earnings, PayrollDeductions.CppContributions required, Money credit, Money deduction, Money payable) {

        public static final SelfEmployedCpp NONE = builder()
                .earnings(Money.ZERO)
                .required(PayrollDeductions.CppContributions.NONE)
                .credit(Money.ZERO)
                .deduction(Money.ZERO)
                .payable(Money.ZERO)
                .build();

        public SelfEmployedCpp {
            requireNonNull(earnings);
            requireNonNull(required);
            requireNonNull(credit);
            requireNonNull(deduction);
            requireNonNull(payable);
        }
    }

    /** Whether any positive attendant or nursing-home expense on this taxpayer bars s. 118.3(1) (s. 118.3(1)(c)). */
    public boolean hasAttendantMedical() {
        var expenses = credits.medicalExpenses();
        for (int i = 0; i < expenses.size(); i++) {
            var e = expenses.get(i);
            if (e.getAmount().isPositive() && e.getKind().barsDisabilityAmount()) {
                return true;
            }
        }
        return false;
    }

    /** Whether this taxpayer is entitled to deduct under s. 118.3(1) (used by s. 122.7(3) CWB disability supplement). */
    @FormLine(form = Form.T1_SCHEDULE_6, line = "38103", name = "Are you eligible for the disability tax credit (DTC)?")
    public boolean entitledToDisabilityAmount() {
        return credits.disability() && !hasAttendantMedical();
    }

    /**
     * Per-jurisdiction medical expense totals for a taxpayer: {@code selfAndChildren} (T1 line 33099 and its
     * provincial counterpart, before the taxpayer's 3% threshold) and {@code otherDependants} (T1 line 33199 and its
     * provincial counterpart, after each dependant's own threshold and any provincial per-dependant cap).
     */
    @Builder(toBuilder = true)
    public record MedicalAmounts(
            Money selfAndChildren,

            @FormLine(
                    form = Form.T1_FEDERAL_WORKSHEET,
                    line = "33199 line 4",
                    name = "Allowable amount of medical expenses for other dependants",
                    precision = Precision.CENTS)
            Money otherDependants) {
        public static final MedicalAmounts NONE = MedicalAmounts.builder()
                .selfAndChildren(Money.ZERO)
                .otherDependants(Money.ZERO)
                .build();

        public MedicalAmounts {
            requireNonNull(selfAndChildren);
            requireNonNull(otherDependants);
        }

        public boolean isPositive() {
            return selfAndChildren.isPositive() || otherDependants.isPositive();
        }
    }

    /**
     * The deceased's own figures as their final return has them, on which a separate return of rights or things works
     * the credits s. 70(2)(c) gives it: "the deductions to which the taxpayer was entitled ... in computing the
     * taxpayer's ... tax payable", the taxpayer's entitlement carried over, not its formula run again on the return's
     * own income (s. 70(2)(b)). Each income-measured amount of s. 118 to 118.7 reads them: s. 118(1)'s and (2)'s
     * income tests, s. 118.2(1) C, s. 118(10)'s income from employment, s. 118.1(1) "total gifts"' income, s. 118.1(3)
     * D (b)(ii)'s amount taxable, and s. 118.61(2)(b)'s (and the province's like) tuition room.
     *
     * @param adjustedIncome        net income as if nothing were deductible under s. 20(1)(ww) (s. 118(4)(a.2))
     * @param taxableIncome         the amount taxable for s. 117(2), which s. 118.1(3) D (b)(ii) reads
     * @param federalTuitionRoom    the final return's s. 118.61(2)(b) tuition room; null where it has no tuition
     * @param provincialTuitionRoom the final return's provincial tuition room; null where it has none
     */
    @Builder(toBuilder = true)
    public record TaxpayersFigures(
            Money netIncome,
            Money adjustedIncome,
            Money employmentIncome,
            Money taxableIncome,
            @Nullable Money federalTuitionRoom,
            @Nullable Money provincialTuitionRoom) {
        public TaxpayersFigures {
            requireNonNull(netIncome);
            requireNonNull(adjustedIncome);
            requireNonNull(employmentIncome);
            requireNonNull(taxableIncome);
        }
    }

    /**
     * What the household's claims put on this person's return.
     *
     * @param spouseIncome                 the spouse's income when this person claims the spouse amount, as if nothing
     *     were deductible under s. 20(1)(ww) (s. 118(4)(a.2)); null when they don't
     * @param infirmSpouseIncome           the spouse's income for the year (s. 118(1)(d) E, read as spouseIncome is)
     *     when this person claims the spouse amount for a spouse dependent on them by reason of infirmity; null
     *     otherwise
     * @param eligibleDependant            s. 118(1)(b); null when they claim none
     * @param agreedEligibleDependant      on a final return beside a separate return of rights or things, a dependant
     *     another in the household could claim s. 118(1)(b) for too whom they agree is this person's (s. 118(4)(b)),
     *     for the separate return to claim (s. 70(2)(c)); null where none is
     * @param entitledSpouseIncome         the spouse's income, as spouseIncome, where this return claims the amount for
     *     an eligible dependant, or neither it nor the spouse amount, but the person is entitled to the spouse amount
     *     (s. 118(1)(a)'s facts); null otherwise
     * @param entitledInfirmSpouseIncome   the same, as infirmSpouseIncome, where that spouse is infirm
     * @param entitledEligibleDependants   the dependants the person is entitled to the amount for an eligible dependant
     *     for, but for one this return claims it for: none beside a claim (s. 118(4)(a) leaves one deducting (b) for a
     *     person entitled to it for no other, as (1)(e)'s "but for paragraph (4)(c)" and (4)(b)'s "otherwise entitled"
     *     read the subsection): with
     *     entitledSpouseIncome, what a province's like credits, asking only the entitlement, may take instead
     *     ({@link #provincialChoices})
     * @param barredCaregivers             infirm adults this person is entitled to claim the amount for an eligible
     *     dependant for, other than the one they claim it for: the caregiver amount for them barred (s. 118(4)(c)), what it would
     *     exceed that amount by is theirs (s. 118(1)(e))
     * @param provincialDependants         the dependants the province counts on this return for what it gives per
     *     dependant (a tax reduction), by its rule (ProvincialTax.dependants)
     * @param transferFromSpouseFederal    Schedule 2
     * @param partnerAdjustedIncome        the spouse's adjusted income (net income with split income, ITA s. 122.6)
     *     when both of a couple are alive (for a province's credit on family income); else null
     * @param partnerIncomeBeforeChildCare the same spouse's income as if nothing were deductible under ITA s.
     *     20(1)(ww), 60(v.1), 60(w) or 63 (for a province's credit on child care expenses); null as partnerAdjustedIncome
     * @param employmentAmountClaimed      on a separate return of rights or things, the Canada employment amount the
     *     final return claimed, which this one's comes after: across the returns no more than one return's (s. 118.93)
     * @param employmentAmountEntitled     on a separate return of rights or things, the employment income one return
     *     would have with no separate return filed, s. 118.93's cap on the two returns' Canada employment amounts
     * @param taxpayersFigures             on a separate return of rights or things, the figures its credits are worked
     *     on; null on any other return, which works them on its own
     * @param donationCreditLeft           on a separate return of rights or things, the most its gifts' federal credit
     *     may be: one return's credit for all the gifts with no separate return filed, less the final return's (s.
     *     118.93); null on any other return
     * @param provincialClaim              the province's spouse amount or amount for an eligible dependant given for this
     *     return, which the claims chosen for it carry; null: chosen
     */
    @With
    @Builder(toBuilder = true)
    public record Claims(
            @Nullable Money spouseIncome,
            @Nullable Money infirmSpouseIncome,
            MedicalAmounts federalMedical,
            MedicalAmounts provincialMedical,
            List<ClaimedDependant> dependants,
            @Nullable ClaimedDependant eligibleDependant,
            @Nullable ClaimedDependant agreedEligibleDependant,
            @Nullable Money entitledSpouseIncome,
            @Nullable Money entitledInfirmSpouseIncome,
            List<ClaimedDependant> entitledEligibleDependants,
            List<ClaimedDependant> barredCaregivers,
            ProvincialDependants provincialDependants,
            Money donations,
            boolean claimsHouseholdDonations,
            Money transferFromSpouseFederal,
            @Nullable Schedule2Lines schedule2,
            @Nullable Money partnerAdjustedIncome,
            @Nullable Money partnerIncomeBeforeChildCare,
            Money transferFromSpouseProvincial,
            Schedule2.@Nullable ProvincialLines provincialSchedule2,
            Money employmentAmountClaimed,
            @Nullable Money employmentAmountEntitled,
            @Nullable TaxpayersFigures taxpayersFigures,
            @Nullable Money donationCreditLeft,
            @Nullable ProvincialClaim provincialClaim) {

        public static final Claims NONE = Claims.builder().build();

        public Claims {
            federalMedical = federalMedical == null ? MedicalAmounts.NONE : federalMedical;
            provincialMedical = provincialMedical == null ? MedicalAmounts.NONE : provincialMedical;
            dependants = List.copyOf(dependants);
            entitledEligibleDependants = List.copyOf(entitledEligibleDependants);
            barredCaregivers = List.copyOf(barredCaregivers);
            requireNonNull(provincialDependants);
            requireNonNull(donations);
            requireNonNull(transferFromSpouseFederal);
            requireNonNull(transferFromSpouseProvincial);
            requireNonNull(employmentAmountClaimed);
        }

        public static ClaimsBuilder builder() {
            return new ClaimsBuilder()
                    .federalMedical(MedicalAmounts.NONE)
                    .provincialMedical(MedicalAmounts.NONE)
                    .dependants(List.of())
                    .entitledEligibleDependants(List.of())
                    .barredCaregivers(List.of())
                    .provincialDependants(ProvincialDependants.NONE)
                    .donations(Money.ZERO)
                    .transferFromSpouseFederal(Money.ZERO)
                    .transferFromSpouseProvincial(Money.ZERO)
                    .employmentAmountClaimed(Money.ZERO);
        }

        public boolean hasMedicalExpenses() {
            return federalMedical.isPositive() || provincialMedical.isPositive();
        }

        /**
         * The claims of s. 118(1)(a) or (b) a province's like credits may take, each asking only that the person be
         * entitled to the federal deduction, s. 118(4)(a) allowing one of them for one person: these claims first, then
         * the spouse amount's (entitledSpouseIncome), then each of entitledEligibleDependants'. An infirm adult the
         * choice no longer claims under (b) is a barred caregiver, one it claims no longer is (s. 118(4)(c)).
         */
        // The household's dependants are told apart by instance: two with the same facts are two people.
        @SuppressWarnings("ReferenceEquality")
        public List<Claims> provincialChoices(int adultFromAge) {
            if (entitledSpouseIncome == null
                    && entitledEligibleDependants.isEmpty()
                    && spouseIncome == null
                    && eligibleDependant == null) {
                return List.of(this);
            }
            var barred = new ArrayList<>(barredCaregivers);
            if (eligibleDependant != null && eligibleDependant.infirm() && eligibleDependant.age() >= adultFromAge) {
                barred.add(eligibleDependant);
            }
            var choices = new ArrayList<Claims>();
            choices.add(this);
            if (entitledSpouseIncome != null) {
                choices.add(asChoice()
                        .spouseIncome(entitledSpouseIncome)
                        .infirmSpouseIncome(entitledInfirmSpouseIncome)
                        .eligibleDependant(null)
                        .barredCaregivers(barred)
                        .build());
            }
            for (var dependant : entitledEligibleDependants) {
                choices.add(asChoice()
                        .spouseIncome(null)
                        .infirmSpouseIncome(null)
                        .eligibleDependant(dependant)
                        .barredCaregivers(
                                barred.stream().filter(d -> d != dependant).toList())
                        .build());
            }
            if (spouseIncome != null || eligibleDependant != null) {
                // Provincial personal credits are permissive: claiming neither spouse nor eligible dependant is lawful
                // when given explicitly; listed last so automatic selection still picks the greatest credit amount,
                // federal on a tie.
                choices.add(asChoice()
                        .spouseIncome(null)
                        .infirmSpouseIncome(null)
                        .eligibleDependant(null)
                        .barredCaregivers(barred)
                        .build());
            }
            return choices;
        }

        /**
         * {@link #provincialChoices}, or where a claim is given ({@code provincialClaim}) the one it makes; refused where
         * these claims leave none (the household's search tries another option), or leave a choice the return has no
         * {@code rules} for.
         */
        public List<Claims> provincialChoicesAsGiven(int adultFromAge, @Nullable ReturnRules rules) {
            var choices = provincialChoices(adultFromAge);
            var given = provincialClaim;
            if (given == null) {
                if (provincialChoiceOpen()) {
                    ReturnRules.require(rules, ReturnRules.PROVINCIAL_CHOICE);
                }
                // Automatic selection weighs only claiming choices, keeping the federal claim when it is the only one.
                return provincialChoiceOpen() ? choices : List.of(this);
            }
            var chosen = choices.stream()
                    .filter(c ->
                            given.spouse() ? c.spouseIncome() != null : c.spouseIncome() == null && given.claims(c))
                    .limit(1)
                    .toList();
            if (chosen.isEmpty()) {
                throw new ProvincialClaimUnfileable(given.claimant(), given.rightsOrThings());
            }
            return chosen;
        }

        /** Whether {@link #provincialChoicesAsGiven} leaves more than one choice: none given, and more than one open. */
        public boolean provincialChoiceOpen() {
            return provincialClaim == null && (entitledSpouseIncome != null || !entitledEligibleDependants.isEmpty());
        }

        private ClaimsBuilder asChoice() {
            return toBuilder()
                    .entitledSpouseIncome(null)
                    .entitledInfirmSpouseIncome(null)
                    .entitledEligibleDependants(List.of());
        }
    }

    /**
     * Per-line caps on credit amounts for a return sharing amounts with a separate return of rights or things (ITA s.
     * 118.93 and each province's counterpart): null on any line means the return's full entitlement.
     */
    @With
    @Builder(toBuilder = true)
    record LineCaps(
            @Nullable Money disability,
            @Nullable Money dependantDisability,
            @Nullable Money medicalExpenses,
            @Nullable Money canadaEmployment,
            @Nullable Money tuition,
            @Nullable Money tuitionFromChildren,
            @Nullable Money homeBuyers,
            @Nullable Money adoptionExpenses,
            @Nullable Money pension,
            @Nullable Money cppEi) {

        static final LineCaps NONE = LineCaps.builder().build();

        static LineCaps federal(PersonalTaxRequest.SeparateReturnClaims c) {
            return LineCaps.builder()
                    .disability(c.findDisabilityAmount().orElse(null))
                    .dependantDisability(
                            c.findDisabilityAmountTransferredFromDependant().orElse(null))
                    .medicalExpenses(c.findAllowableMedicalExpenses().orElse(null))
                    .canadaEmployment(c.findCanadaEmploymentAmount().orElse(null))
                    .tuition(c.findTuitionAmount().orElse(null))
                    .tuitionFromChildren(c.findTuitionTransferredFromChild().orElse(null))
                    .homeBuyers(c.findHomeBuyersAmount().orElse(null))
                    .adoptionExpenses(c.findAdoptionExpenses().orElse(null))
                    .pension(c.findPensionAmount().orElse(null))
                    .cppEi(c.findCppEiAmounts().orElse(null))
                    .build();
        }

        static LineCaps provincial(PersonalTaxRequest.SeparateReturnClaims c) {
            return LineCaps.builder()
                    .disability(c.findProvincialDisabilityAmount().orElse(null))
                    .dependantDisability(c.findProvincialDisabilityAmountTransferredFromDependant()
                            .orElse(null))
                    .medicalExpenses(c.findProvincialAllowableMedicalExpenses().orElse(null))
                    .tuition(c.findProvincialTuitionAmount().orElse(null))
                    .adoptionExpenses(c.findProvincialAdoptionExpenses().orElse(null))
                    .pension(c.findProvincialPensionAmount().orElse(null))
                    .cppEi(c.findProvincialCppEiAmounts().orElse(null))
                    .build();
        }
    }

    /** Per-line caps on Division C s. 110 deductions shared across a deceased's returns under s. 114.2. */
    @Builder(toBuilder = true)
    record Section110Caps(
            @Nullable Money otherPayments,
            @Nullable Money treatyExempt,
            @Nullable Money usSocialSecurity) {

        static final Section110Caps NONE = Section110Caps.builder().build();

        static Section110Caps of(PersonalTaxRequest.@Nullable SeparateReturnClaims c) {
            if (c == null) {
                return NONE;
            }
            return Section110Caps.builder()
                    .otherPayments(c.findOtherPaymentsDeduction().orElse(null))
                    .treatyExempt(c.findTreatyExemptDeduction().orElse(null))
                    .usSocialSecurity(c.findUsSocialSecurityDeduction().orElse(null))
                    .build();
        }

        boolean isNone() {
            return otherPayments == null && treatyExempt == null && usSocialSecurity == null;
        }
    }

    /**
     * The spouse amount or amount for an eligible dependant a province's like credit claims, given (s. 118(4)(a) as the
     * province applies it: one of them, for one person).
     *
     * @param claimant           whose return claims it
     * @param rightsOrThings     on their separate return of rights or things, not the final return
     * @param spouse             the spouse amount; else the amount for an eligible dependant for the dependant naming
     *     the claimant for this return ({@link ClaimedDependant#provincialClaimant}), or neither
     * @param dependantNamed     where not the spouse amount, a dependant names the claimant for this return
     */
    @Builder
    public record ProvincialClaim(PersonId claimant, boolean rightsOrThings, boolean spouse, boolean dependantNamed) {
        public ProvincialClaim {
            requireNonNull(claimant);
        }

        /** Claims whose amount for an eligible dependant, or none, is the one this claim names. */
        boolean claims(Claims claims) {
            var dependant = claims.eligibleDependant();
            return dependantNamed
                    ? dependant != null && claimant.equals(dependant.provincialClaimant(rightsOrThings))
                    : dependant == null;
        }
    }

    /**
     * The dependants a province counts on a return for what it gives per dependant, by its own rule
     * (ProvincialTax.dependants). The return's income moves with its s. 20(12) deduction, which the province's credits
     * move in turn, so a rule that reads it against the cohabiting spouse's is read on each round of the return.
     */
    public interface ProvincialDependants {

        ProvincialDependants NONE = of(List.of());

        static ProvincialDependants of(List<ClaimedDependant> dependants) {
            return Counted.builder().dependants(dependants).build();
        }

        /** Those counted where the return's net income is {@code netIncome}. */
        List<ClaimedDependant> at(Money netIncome);

        /** The spouse's net income as filed, which {@link #at} reads against; null where it reads none. */
        @Nullable
        Money spouseIncome();

        /** Read against the spouse's net income as filed; the same where it reads none. */
        ProvincialDependants withSpouseIncome(Money spouseIncome);

        /** The same dependants whatever the return's income. */
        @Builder
        record Counted(List<ClaimedDependant> dependants) implements ProvincialDependants {

            public Counted {
                dependants = List.copyOf(dependants);
            }

            @Override
            public List<ClaimedDependant> at(Money netIncome) {
                return dependants;
            }

            @Override
            public @Nullable Money spouseIncome() {
                return null;
            }

            @Override
            public ProvincialDependants withSpouseIncome(Money spouseIncome) {
                return this;
            }
        }
    }
}
