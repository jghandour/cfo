package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

final class PersonLedger {

    private Money taxBalance;
    private TaxPaymentSchedule.InstalmentPlan instalments;
    /**
     * Last year's net tax owing (tax − withholding), for the instalment test of the year after; zero for the opening's
     * year before.
     */
    private Money netTaxOwing;
    /** Last year's CPP contributions payable on self-employment earnings (T1 line 42100), for CPP Act s. 33(3). */
    private Money selfEmployedCppPayable = Money.ZERO;

    private TablesUsed taxTables = TablesUsed.NONE;
    /**
     * At a death with a survivor, what last year's final return's refund adds to its probate, paid with the refund.
     */
    private ProbateDue probateDue = ProbateDue.NONE;
    /** At a death with a survivor, their will's gifts to charities the estate pays in a later year. */
    private HouseholdFlow.@Nullable GiftByWill giftByWillDue;
    /** Prior year's registered-plan excess taxes payable on their statutory due dates in the following year. */
    private ExcessTaxesDue excessTaxesDue = ExcessTaxesDue.NONE;

    private final Map<Year, EstimatedIncomes.ScheduledIncome> scheduledIncome = new HashMap<>();
    private final Map<Year, TaxAtYearEnd.WithoutPension> withoutPension = new HashMap<>();

    /** By base year, what the reworks of it so far found the benefits on it overpaid, all together. */
    private final Map<Year, BenefitOverpayments> overpaid = new HashMap<>();

    PersonLedger(Money taxBalance, TaxPaymentSchedule.InstalmentPlan instalments, Money netTaxOwing) {
        this.taxBalance = taxBalance;
        this.instalments = instalments;
        this.netTaxOwing = netTaxOwing;
    }

    Money taxBalance() {
        return taxBalance;
    }

    TaxPaymentSchedule.InstalmentPlan instalments() {
        return instalments;
    }

    Money netTaxOwing() {
        return netTaxOwing;
    }

    Money selfEmployedCppPayable() {
        return selfEmployedCppPayable;
    }

    TablesUsed taxTables() {
        return taxTables;
    }

    ProbateDue probateDue() {
        return probateDue;
    }

    void probateDue(ProbateDue due) {
        this.probateDue = due;
    }

    Optional<HouseholdFlow.GiftByWill> findGiftByWillDue() {
        return Optional.ofNullable(giftByWillDue);
    }

    void giftByWillDue(HouseholdFlow.GiftByWill due) {
        this.giftByWillDue = due;
    }

    void addTfsaExcessTaxDue(Money amount) {
        this.excessTaxesDue = excessTaxesDue.toBuilder()
                .tfsa(excessTaxesDue.tfsa().plus(amount))
                .build();
    }

    void addFhsaExcessTaxDue(Money amount) {
        this.excessTaxesDue = excessTaxesDue.toBuilder()
                .fhsa(excessTaxesDue.fhsa().plus(amount))
                .build();
    }

    void addRrspExcessTaxDue(Money amount) {
        this.excessTaxesDue = excessTaxesDue.toBuilder()
                .rrsp(excessTaxesDue.rrsp().plus(amount))
                .build();
    }

    void addRespExcessTaxDue(Money amount) {
        this.excessTaxesDue = excessTaxesDue.toBuilder()
                .resp(excessTaxesDue.resp().plus(amount))
                .build();
    }

    ExcessTaxesDue takeExcessTaxesDue() {
        var due = excessTaxesDue;
        excessTaxesDue = ExcessTaxesDue.NONE;
        return due;
    }

    void settled(
            Money balance, TaxPaymentSchedule.InstalmentPlan instalments, Money netTaxOwing, TablesUsed taxTables) {
        settled(balance, instalments, netTaxOwing, Money.ZERO, taxTables);
    }

    void settled(
            Money balance,
            TaxPaymentSchedule.InstalmentPlan instalments,
            Money netTaxOwing,
            Money selfEmployedCppPayable,
            TablesUsed taxTables) {
        this.taxBalance = balance;
        this.instalments = instalments;
        this.netTaxOwing = netTaxOwing;
        this.selfEmployedCppPayable = selfEmployedCppPayable;
        this.taxTables = taxTables;
        this.probateDue = ProbateDue.NONE;
    }

    /** The final return's balance and its probate paid by an estate leaving the household, not by the household. */
    void settledByEstate() {
        this.taxBalance = Money.ZERO;
        this.probateDue = ProbateDue.NONE;
        this.excessTaxesDue = ExcessTaxesDue.NONE;
    }

    /**
     * Tax of earlier years owed (given back where negative: a loss carried back), paid with the year's balance.
     */
    void owes(Money amount) {
        this.taxBalance = taxBalance.plus(amount);
    }

    /** The year's return as though without pension income, and without each salary that ended in it. */
    Optional<TaxAtYearEnd.WithoutPension> findWithoutPension(Year year) {
        return Optional.ofNullable(withoutPension.get(year));
    }

    void recordWithoutPension(Year year, TaxAtYearEnd.WithoutPension returns) {
        withoutPension.put(year, returns);
    }

    Optional<EstimatedIncomes.ScheduledIncome> findScheduledIncome(Year year) {
        return Optional.ofNullable(scheduledIncome.get(year));
    }

    void recordScheduledIncome(Year year, EstimatedIncomes.ScheduledIncome income) {
        scheduledIncome.put(year, income);
    }

    /** What the reworks of {@code baseYear} so far found the benefits on it overpaid, all together. */
    BenefitOverpayments overpaid(Year baseYear) {
        return overpaid.getOrDefault(baseYear, BenefitOverpayments.NONE);
    }

    void recordOverpaid(Year baseYear, BenefitOverpayments all) {
        overpaid.put(baseYear, all);
    }

    Snapshot snapshot() {
        return new Snapshot(
                taxBalance,
                instalments,
                netTaxOwing,
                selfEmployedCppPayable,
                taxTables,
                probateDue,
                giftByWillDue,
                excessTaxesDue,
                new HashMap<>(scheduledIncome),
                new HashMap<>(withoutPension),
                new HashMap<>(overpaid));
    }

    void restore(Snapshot snapshot) {
        taxBalance = snapshot.taxBalance;
        instalments = snapshot.instalments;
        netTaxOwing = snapshot.netTaxOwing;
        selfEmployedCppPayable = snapshot.selfEmployedCppPayable;
        taxTables = snapshot.taxTables;
        probateDue = snapshot.probateDue;
        giftByWillDue = snapshot.giftByWillDue;
        excessTaxesDue = snapshot.excessTaxesDue;
        scheduledIncome.clear();
        scheduledIncome.putAll(snapshot.scheduledIncome);
        withoutPension.clear();
        withoutPension.putAll(snapshot.withoutPension);
        overpaid.clear();
        overpaid.putAll(snapshot.overpaid);
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    static final class Snapshot {
        private final Money taxBalance;
        private final TaxPaymentSchedule.InstalmentPlan instalments;
        private final Money netTaxOwing;
        private final Money selfEmployedCppPayable;
        private final TablesUsed taxTables;
        private final ProbateDue probateDue;
        private final HouseholdFlow.@Nullable GiftByWill giftByWillDue;
        private final ExcessTaxesDue excessTaxesDue;
        private final Map<Year, EstimatedIncomes.ScheduledIncome> scheduledIncome;
        private final Map<Year, TaxAtYearEnd.WithoutPension> withoutPension;
        private final Map<Year, BenefitOverpayments> overpaid;
    }

    /**
     * @param deposit the probate paid with the application for probate, where it's made in the year
     *     after the death, on {@code depositPaid}
     * @param amount what the final return's refund adds, paid with the refund, or with the deposit where it's later
     *     ({@code paid} the province's day for it)
     */
    @Builder(toBuilder = true)
    record ProbateDue(
            Money deposit,
            @Nullable LocalDate depositPaid,
            Money amount,
            @Nullable LocalDate paid,
            TablesUsed tables) {

        static final ProbateDue NONE = ProbateDue.builder()
                .deposit(Money.ZERO)
                .amount(Money.ZERO)
                .tables(TablesUsed.NONE)
                .build();

        ProbateDue {
            requireNonNull(deposit);
            requireNonNull(amount);
            requireNonNull(tables);
        }
    }

    /** Prior year's TFSA/FHSA (Part XI.01) and RRSP/RESP (Parts X.1 / X.4) excess taxes payable next year. */
    @Builder(toBuilder = true)
    record ExcessTaxesDue(Money tfsa, Money fhsa, Money rrsp, Money resp) {

        static final ExcessTaxesDue NONE = ExcessTaxesDue.builder()
                .tfsa(Money.ZERO)
                .fhsa(Money.ZERO)
                .rrsp(Money.ZERO)
                .resp(Money.ZERO)
                .build();

        ExcessTaxesDue {
            requireNonNull(tfsa);
            requireNonNull(fhsa);
            requireNonNull(rrsp);
            requireNonNull(resp);
        }

        boolean any() {
            return tfsa.isPositive() || fhsa.isPositive() || rrsp.isPositive() || resp.isPositive();
        }
    }
}
