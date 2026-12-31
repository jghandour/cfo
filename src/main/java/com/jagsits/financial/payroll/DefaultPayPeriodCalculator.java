package com.jagsits.financial.payroll;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.payroll.IncomeTaxWithholding.PayTax;
import com.jagsits.financial.payroll.PayrollCalculator.Lapsed;
import com.jagsits.financial.payroll.PayrollCalculator.PayPeriodDeductions;
import com.jagsits.financial.payroll.PayrollCalculator.Recovered;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Predicate;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
class DefaultPayPeriodCalculator implements PayPeriodCalculator {

    private final TablesByYear tablesUsed = new TablesByYear();

    private final ContributionTables tables;
    private final IncomeTaxWithholding incomeTax;

    /**
     * The pay without its arrears and bonus: its gross pay and taxable benefits, the remuneration it's paid "in respect
     * of employment in the relevant pay period", so its ordinary remuneration (CPP Regulations s. 3).
     */
    private static Money regular(PayPeriodRequest request) {
        return request.getGrossPay().plus(request.getTaxableBenefits());
    }

    @Override
    public PaidYear payYear(Employment employment, InflationIndex prices, InflationIndex wages) {
        var pays = employment.pays();
        var contributory = employment.contributoryPeriod();
        // After the death no payment of remuneration is "made to the employee" (CPP Act s. 21(4), EI Act s. 82(6)):
        // the right to recover ends with it.
        var death = pays.stream()
                .flatMap(p -> p.request().findDateOfDeath().stream())
                .findFirst()
                .orElse(null);
        var year = new YearOfPays(
                employment.opening(),
                openingPaid(employment.opening(), pays.getFirst().request(), wages),
                outstanding(employment.notRecovered(), death),
                death,
                contributory,
                prices,
                wages);
        var refused = new ArrayList<ValidationError>();
        for (int k = 0; k < pays.size(); k++) {
            var pay = pays.get(k);
            var laterPays = laterPayPeriods(pay, pays.subList(k + 1, pays.size()));
            var lapsed = year.lapsing(r -> r.lastDay().isBefore(pay.paidOn()));
            work(year, withBenefit(inItsPayPeriod(pay, year), lapsed), lapsed, laterPays, true);
            String path = "pays[" + k + "]";
            year.deductions
                    .getLast()
                    .refusals()
                    .forEach(e -> refused.add(e.withField(e.field().isEmpty() ? path : path + "." + e.field())));
        }
        if (!refused.isEmpty()) {
            throw new InvalidRequestException(refused);
        }
        var last = pays.getLast();
        Year calendar = Year.from(last.paidOn());
        // A pay of its own before the death adds its own CPP not deducted, lapsing at the death: the days are taken in
        // turn until none is left.
        for (var next = year.nextLastDay(last.paidOn(), calendar);
                next.isPresent();
                next = year.nextLastDay(last.paidOn(), calendar)) {
            var day = next.get();
            var lapsed = year.lapsing(r -> r.lastDay().equals(day));
            var own = lapsePay(last, day, contributory, earlierOrdinary(year.worked, day));
            if (death != null && !day.isBefore(death)) {
                var extinguished = withOwnContributions(year, own, lapsed);
                work(year, withBenefit(own, extinguished), extinguished, PayTaxBasis.LaterPayPeriods.NONE, false);
            } else {
                work(year, withBenefit(own, lapsed), lapsed, PayTaxBasis.LaterPayPeriods.NONE, true);
            }
        }
        return PaidYear.builder()
                .pays(year.deductions)
                .worked(year.worked)
                .notRecovered(carried(year.outstanding, calendar))
                .build();
    }

    /**
     * A pay of its own at or after the death: its CPP and EI, required (CPP Act s. 12(1), s. 8(1)) but not deducted
     * (no cash), are paid by the employer, whose right to recover them ends that day (s. 21(4), EI Act s. 82(6)), so
     * they're a benefit at the death too (ITA s. 6(1)(a)), pensionable in turn: the lapsed amounts with the
     * least fixed point of the pay's own, reached from nil (each step adds the rates' share of the last one's increase,
     * the cents ending it).
     */
    private List<Lapsed> withOwnContributions(YearOfPays year, PayPeriodCalculator.Pay own, List<Lapsed> lapsed) {
        LocalDate day = own.paidOn();
        Money ownAmount = Money.ZERO;
        while (true) {
            var benefits = new ArrayList<>(lapsed);
            if (ownAmount.isPositive()) {
                benefits.add(Lapsed.builder()
                        .payDate(day)
                        .lastDay(day)
                        .amount(ownAmount)
                        .build());
            }
            var worked = withBenefit(own, benefits);
            var deducted = compute(
                    worked.toBuilder()
                            .request(worked.request().withYearToDate(year.toDate))
                            .build(),
                    year.contributory,
                    year.prices,
                    year.wages,
                    year.rest(worked, PayTaxBasis.LaterPayPeriods.NONE));
            Money notDeducted = deducted.cppNotDeducted()
                    .plus(deducted.secondAdditionalCppNotDeducted())
                    .plus(deducted.eiPremiumsNotDeducted());
            if (notDeducted.equals(ownAmount)) {
                return benefits;
            }
            ownAmount = notDeducted;
        }
    }

    /**
     * One pay worked in its turn: its deductions on the year to date, what it recovers, its own amounts not deducted
     * added to what's outstanding where they're {@code recoverable}, and the year to date after it.
     */
    private void work(
            YearOfPays year,
            PayPeriodCalculator.Pay worked,
            List<Lapsed> lapsed,
            PayTaxBasis.LaterPayPeriods laterPays,
            boolean recoverable) {
        var pay = worked.request();
        var toDate = year.toDate;
        LocalDate on = worked.paidOn();
        var rest = year.rest(worked, laterPays);
        var deducted = recovering(
                        worked.toBuilder().request(pay.withYearToDate(toDate)).build(),
                        year.outstanding,
                        p -> compute(p, year.contributory, year.prices, year.wages, rest),
                        year.wages)
                .toBuilder()
                .payDate(on)
                .deductionsNotRecoveredBenefit(lapsed)
                .build();
        if (recoverable) {
            year.outstanding.add(NotRecovered.builder()
                    .payDate(on)
                    .lastDay(rightEnds(on, year.death))
                    .cpp(deducted.cppNotDeducted())
                    .secondAdditionalCpp(deducted.secondAdditionalCppNotDeducted())
                    .eiPremiums(deducted.eiPremiumsNotDeducted())
                    .order(year.outstanding.size())
                    .build());
        }
        year.deductions.add(deducted);
        year.worked.add(worked);
        year.before.add(toDate);
        year.paid = year.paid.plus(paidInYear(deducted));
        year.toDate = toDate.toBuilder()
                // T4127's W: the year's pensionable earnings so far, bonuses included.
                .pensionableEarnings(
                        pay.isCppStopped()
                                ? toDate.getPensionableEarnings()
                                : toDate.getPensionableEarnings().plus(pay.remuneration()))
                .cpp(toDate.getCpp().plus(deducted.cpp()))
                .secondAdditionalCpp(toDate.getSecondAdditionalCpp().plus(deducted.secondAdditionalCpp()))
                .eiPremiums(toDate.getEiPremiums().plus(deducted.eiPremiums()))
                .bonuses(toDate.getBonuses().plus(pay.getBonus()))
                .bonusesCpp(deducted.bonusesCpp())
                .bonusesEiPremiums(deducted.bonusesEiPremiums())
                .bonusesCppDeducted(deducted.bonusesCppDeducted())
                .bonusesEiPremiumsDeducted(deducted.bonusesEiPremiumsDeducted())
                .bonusesEnhancedCpp(toDate.getBonusesEnhancedCpp().plus(deducted.bonusEnhancedCpp()))
                // T4127's F4: the bonuses' F3 as deducted (Income Tax Regulations s. 100(3): what the employer "deducts
                // or withholds"), not as directed.
                .bonusesRegisteredPlanContributions(toDate.getBonusesRegisteredPlanContributions()
                        .plus(deducted.bonusRegisteredPlanContributions()))
                .bonusesNonCashBenefits(toDate.getBonusesNonCashBenefits().plus(pay.getBonusNonCashBenefit()))
                .remuneration(
                        toDate.remunerationOr(toDate.getPensionableEarnings()).plus(pay.remuneration()))
                .mostRecentPay(mostRecentAfter(toDate, pay))
                .build();
    }

    /**
     * The pay with the benefits of the amounts whose right to recover ended before it among its taxable benefits: each
     * a benefit enjoyed when the right is extinguished (ITA s. 6(1)(a)), non-cash, so pensionable and taxed
     * with the pay but not insurable (T4130), given with the employer's first pay after it.
     */
    private static PayPeriodCalculator.Pay withBenefit(PayPeriodCalculator.Pay pay, List<Lapsed> lapsed) {
        Money benefit = lapsed.stream().map(Lapsed::amount).collect(Money.summing());
        if (benefit.isZero()) {
            return pay;
        }
        var request = pay.request();
        return pay.toBuilder()
                .request(
                        request.withTaxableBenefits(request.getTaxableBenefits().plus(benefit)))
                .deductionsNotRecoveredBenefit(benefit)
                .build();
    }

    /**
     * A pay of its own for the amounts lapsing on a day from the year's last pay given (T4130: the benefit added when
     * it's enjoyed): no cash and nothing directed, the employee's facts the last pay's (the estate's after the death),
     * CPP stopped outside the contributory period on its own day.
     */
    private static PayPeriodCalculator.Pay lapsePay(
            PayPeriodCalculator.Pay last,
            LocalDate day,
            ContributoryPeriod contributory,
            @Nullable Money earlierOrdinary) {
        var facts = last.request();
        var request = facts.toBuilder()
                .payDate(day)
                .payDay(null)
                .grossPay(Money.ZERO)
                .arrears(Money.ZERO)
                .bonus(Money.ZERO)
                .previousGrossPay(null)
                .retroactivePayPeriods(null)
                .payPeriodRegularRemuneration(null)
                .registeredPlanContributions(Money.ZERO)
                .bonusRegisteredPlanContributions(Money.ZERO)
                .bonusNonCashBenefit(Money.ZERO)
                .employerPaidRegisteredPlanContributions(Money.ZERO)
                .bonusEmployerPaidRegisteredPlanContributions(Money.ZERO)
                .rppContributions(Money.ZERO)
                .supportPayments(Money.ZERO)
                .unionDues(Money.ZERO)
                .cppNotDeducted(null)
                .secondAdditionalCppNotDeducted(null)
                .eiPremiumsNotDeducted(null)
                .supportPaymentsNotDeducted(null)
                .unionDuesNotDeducted(null)
                .registeredPlanContributionsNotDeducted(null)
                .bonusRegisteredPlanContributionsNotDeducted(null)
                .taxableBenefits(Money.ZERO)
                .additionalTax(Money.ZERO)
                // What lapses from a pay to the estate is the estate's too: withheld on as the estate's, the person
                // receiving it (Income Tax Regulations s. 100(1)), which filed no TD1 (ITA s. 227(3)).
                .owedAtDeath(facts.isOwedAtDeath())
                .notOnPayDay(earlierOrdinary == null)
                // On no pay day, no pay period's days (s. 3); on one, the last pay's period.
                .daysInPayPeriod(
                        earlierOrdinary == null
                                ? null
                                : facts.findDaysInPayPeriod().orElse(null))
                // Its own day's months, not the last pay's: one in a month a disability excludes stops that pay
                // alone. What lapses after the death isn't owed at it (its benefit arises after it), so it's
                // contributory only in the CPP months (CPP Act s. 12(1), s. 49(b)(ii)); an election is in them.
                .cppStopped(!contributory.covers(day))
                .build();
        return last.toBuilder()
                .request(request)
                .paidOn(day)
                .earlierOrdinary(earlierOrdinary == null ? Money.ZERO : earlierOrdinary)
                .build();
    }

    /**
     * The ordinary remuneration of the pays given of the pay period whose pay day is {@code day}, made on a pay day, the
     * pay period's to date (CPP Regulations s. 5(2): one A and one B a pay period). Null where none is (none given, or
     * each `notOnPayDay`): no remuneration "ordinarily is paid" then, so it's no pay day (s. 3).
     */
    private static @Nullable Money earlierOrdinary(List<PayPeriodCalculator.Pay> worked, LocalDate day) {
        var on = onPayDay(worked, day);
        return on.isEmpty() ? null : ordinary(on);
    }

    /**
     * {@code pay} with its pay period's payments to date, and their ordinary remuneration (CPP Regulations s. 5(2)):
     * the dated pays given before it whose pay period's pay day is its own (each its payDay, else its date), made on a
     * pay day. A pay given no date is placed by the calculator, on a day that says nothing of its pay period, so is no
     * other's.
     */
    private static PayPeriodCalculator.Pay inItsPayPeriod(PayPeriodCalculator.Pay pay, YearOfPays year) {
        var request = pay.request();
        if (request.findPayDate().isEmpty() || request.isNotOnPayDay()) {
            return pay;
        }
        var earlier = new ArrayList<PayPeriodCalculator.EarlierPayment>();
        for (int i = 0; i < year.worked.size(); i++) {
            var worked = year.worked.get(i);
            if (worked.payDay().equals(pay.payDay())
                    && !worked.request().isNotOnPayDay()
                    && worked.request().findPayDate().isPresent()) {
                earlier.add(PayPeriodCalculator.EarlierPayment.builder()
                        .pay(worked)
                        .before(year.before.get(i))
                        .deducted(year.deductions.get(i))
                        .build());
            }
        }
        return pay.toBuilder()
                .earlierOrdinary(ordinary(earlier.stream()
                        .map(PayPeriodCalculator.EarlierPayment::pay)
                        .toList()))
                .earlierInPeriod(earlier)
                .build();
    }

    /** The pay period's earlier payments as Income Tax Regulations s. 106(1)'s expected year holds them: paid. */
    private static PayTaxBasis.EarlierInPeriod earlierInPeriod(PayPeriodCalculator.Pay paid) {
        var earlier = paid.earlierInPeriod();
        return PayTaxBasis.EarlierInPeriod.builder()
                .payment(sum(earlier, e -> e.deducted().deemedPayment()))
                .bonusPayment(sum(earlier, e -> e.deducted().deemedBonusPayment()))
                .remuneration(sum(earlier, e -> e.deducted().grossPay()))
                .pensionable(sum(earlier, e -> e.deducted().pensionableEarnings()))
                .insurable(sum(earlier, e -> e.deducted().insurableEarnings()))
                .build();
    }

    /** The gross pay where the employment is insurable, as a pay owed at death isn't. */
    private static Money insurable(PayPeriodRequest request) {
        return request.asWithheld().isEiExempt() ? Money.ZERO : request.getGrossPay();
    }

    /**
     * A pay as Income Tax Regulations s. 106(1)'s expected year holds it once it's paid: what s. 100(3) left of it and
     * of its bonus, the enhanced CPP the CPP Regulations deducted from each, its gross remuneration without its bonus
     * (the year to date's bonuses' own), and its pensionable and insurable earnings, its bonus's with them (none where
     * CPP or EI didn't apply to it).
     */
    private static PayTaxBasis.PaidInYear paidInYear(PayPeriodDeductions deducted) {
        return PayTaxBasis.PaidInYear.builder()
                .payment(deducted.deemedPayment())
                .bonusPayment(deducted.deemedBonusPayment())
                .remuneration(deducted.grossPay())
                .pensionable(deducted.pensionableEarnings())
                .insurable(deducted.insurableEarnings())
                .build();
    }

    /**
     * The year to date's pays as s. 106(1)'s expected year holds them: its remuneration (else its pensionable
     * earnings, as s. 103(1)'s) without its bonuses, less what s. 100(3) took off it that the year to date gives (its
     * F, else its RPP contributions less F4; its support payments, s. 100(3)(d); its union dues; the enhanced part of
     * its CPP, D's share at the rates and D2, less F5BYTD), at least nil; its bonuses less F4 and F5BYTD, at least nil
     * (a given total, so T4127's share of the enhanced CPP); its pensionable earnings as given (PIYTD); its insurable
     * earnings as given, else its remuneration less its bonuses' non-cash part where the first pay's employment is
     * insurable (SOR/97-33 s. 2(3)(a)), each with its bonuses.
     */
    private PayTaxBasis.PaidInYear openingPaid(
            PayPeriodRequest.YearToDate toDate, PayPeriodRequest first, InflationIndex wages) {
        if (!toDate.showsEarlierPays()) {
            return PayTaxBasis.PaidInYear.NONE;
        }
        var rates = tables.cpp().forYear(first.getYear(), wages).getEmployeeRates();
        Rate cppRate = rates.getBaseRate().plus(rates.getFirstAdditionalRate());
        Money gross = toDate.remunerationOr(toDate.getPensionableEarnings());
        Money bonuses = toDate.getBonuses();
        Money regular = gross.minus(bonuses).atLeastZero();
        Money enhanced = toDate.getCpp()
                .minus(baseShare(toDate.getCpp(), rates.getBaseRate(), cppRate))
                .plus(toDate.getSecondAdditionalCpp())
                .minus(toDate.getBonusesEnhancedCpp())
                .atLeastZero();
        return PayTaxBasis.PaidInYear.builder()
                .payment(regular.minus(toDate.registeredPlanContributionsOrRpp())
                        .minus(toDate.getSupportPayments())
                        .minus(toDate.getUnionDues())
                        .minus(enhanced)
                        .atLeastZero())
                .bonusPayment(bonuses.minus(toDate.getBonusesRegisteredPlanContributions())
                        .minus(toDate.getBonusesEnhancedCpp())
                        .atLeastZero())
                .remuneration(regular)
                .pensionable(toDate.getPensionableEarnings())
                .insurable(toDate.insurableEarningsOr(
                        first.isEiExempt()
                                ? Money.ZERO
                                : gross.minus(toDate.getBonusesNonCashBenefits())
                                        .atLeastZero()))
                .build();
    }

    private static Money sum(
            List<PayPeriodCalculator.EarlierPayment> earlier,
            Function<PayPeriodCalculator.EarlierPayment, Money> amount) {
        return earlier.stream().map(amount).collect(Money.summing());
    }

    private static List<PayPeriodCalculator.Pay> onPayDay(List<PayPeriodCalculator.Pay> worked, LocalDate day) {
        return worked.stream()
                .filter(p -> p.payDay().equals(day))
                .filter(p -> !p.request().isNotOnPayDay())
                .toList();
    }

    private static Money ordinary(List<PayPeriodCalculator.Pay> paid) {
        return paid.stream()
                .filter(p -> !p.request().isCppStopped())
                .map(DefaultPayPeriodCalculator::ordinary)
                .collect(Money.summing());
    }

    /**
     * What the employer may reasonably expect to pay after {@code pay} (Income Tax Regulations ss. 103(1), 106(1)): the
     * year's later pay periods the request gives, each once, at the pay's rate, as known at the pay; a later raise or
     * bonus isn't yet. The pay period is the unit (s. 102(1)(c), s. 106(1)(b)): the payments of one pay period (dated
     * pays made on a pay day whose pay period's pay day is the same, as {@link #inItsPayPeriod} has it) are one later
     * pay, and a later payment of this pay's own pay period is none. A later bonus paid on its own in a period whose
     * regular pay was paid on another day isn't a later period's pay, nor is a later payment not made on a pay day (a
     * one-time payment, a salary of a longer frequency paid for its own period), which pays no pay period, nor a pay at
     * another frequency than this pay's, another schedule's pay period; a pay given no date is on its schedule. A pay period the request doesn't give isn't paid
     * (the owner, 2026-12-16). Of them, those whose pay is in a month CPP covers (the pay not stopped, CPP Act s.
     * 12(1)) are pensionable.
     */
    private static PayTaxBasis.LaterPayPeriods laterPayPeriods(
            PayPeriodCalculator.Pay pay, List<PayPeriodCalculator.Pay> after) {
        var periods = new HashSet<LocalDate>();
        if (onPayDay(pay)) {
            periods.add(pay.payDay());
        }
        int later = 0;
        int contributing = 0;
        for (var p : after) {
            if (p.request().findBonusPeriodRegularRemuneration().isPresent()
                    || p.request().isNotOnPayDay()
                    || p.request().getFrequency() != pay.request().getFrequency()) {
                continue;
            }
            if (!onPayDay(p) || periods.add(p.payDay())) {
                later++;
                if (!p.request().isCppStopped()) {
                    contributing++;
                }
            }
        }
        return PayTaxBasis.LaterPayPeriods.builder()
                .all(later)
                .contributing(contributing)
                .build();
    }

    /** Whether a pay is dated and made on a pay day, so is one of its pay period's payments ({@link #inItsPayPeriod}). */
    private static boolean onPayDay(PayPeriodCalculator.Pay pay) {
        return pay.request().findPayDate().isPresent() && !pay.request().isNotOnPayDay();
    }

    /**
     * A pay's ordinary remuneration (CPP Regulations s. 3): its gross pay and taxable benefits but a lapse's benefit,
     * the contribution not recovered from an earlier payment, so in respect of that payment's employment, not this
     * pay period's.
     */
    private static Money ordinary(PayPeriodCalculator.Pay pay) {
        return regular(pay.request()).minus(pay.deductionsNotRecoveredBenefit());
    }

    /**
     * The year around a pay, as Income Tax Regulations ss. 103(1) and 106(1) expect it: what the year paid before the
     * pay's pay period, the pay periods given after it, and whose rate they're expected at.
     */
    @Builder(toBuilder = true)
    private record RestOfYear(PayTaxBasis.PaidInYear paid, PayTaxBasis.LaterPayPeriods laterPays, LaterRate rate) {

        private RestOfYear {
            requireNonNull(paid);
            requireNonNull(laterPays);
            requireNonNull(rate);
        }
    }

    /**
     * Whose regular pay the later pay periods are expected at (Income Tax Regulations s. 106(1): "reasonably be
     * expected"): this pay period's, or, for a payment not on a pay day or a bonus paid alone with no regular pay given
     * for its period, the most recent regular pay listed before it, else the year to date's most recent pay (T4127: "If
     * I = 0, use the most recent I"), else none (a convention: docs/model/payroll.md, Conventions).
     */
    private sealed interface LaterRate {

        LaterRate THIS_PAY = ThisPay.builder().build();

        @Builder(toBuilder = true)
        record ThisPay() implements LaterRate {}

        /** A regular pay listed before, as it was worked: its pay period's payments with it. */
        @Builder(toBuilder = true)
        record Listed(PayPeriodCalculator.Pay pay) implements LaterRate {}

        /** The year to date's most recent pay (its I), nil where it gives none. */
        @Builder(toBuilder = true)
        record Opening(Money remuneration) implements LaterRate {}
    }

    /**
     * Whether the later pay periods take their rate from another pay than {@code pay}'s period: it isn't made on a pay
     * day, or is a bonus paid alone, its pay period's regular pay neither with it nor given (s. 103(2)(a)(i)).
     */
    private static boolean takesAnotherRate(PayPeriodCalculator.Pay pay) {
        var request = pay.request();
        if (request.isNotOnPayDay()) {
            return true;
        }
        return request.getBonus().isPositive()
                && request.getArrears().isZero()
                && request.findBonusPeriodRegularRemuneration().isEmpty()
                && ordinary(pay)
                        .plus(sum(pay.earlierInPeriod(), e -> ordinary(e.pay())))
                        .isZero();
    }

    /** The year's pays as they're worked: the year to date, what's outstanding, and each pay's deductions. */
    private static final class YearOfPays {

        private PayPeriodRequest.YearToDate toDate;
        private final PayPeriodRequest.YearToDate opening;
        /** What the year has paid so far as Income Tax Regulations s. 106(1)'s expected year holds it. */
        private PayTaxBasis.PaidInYear paid;

        private final List<NotRecovered> outstanding;
        private final @Nullable LocalDate death;
        private final ContributoryPeriod contributory;
        private final InflationIndex prices;
        private final InflationIndex wages;
        private final List<PayPeriodDeductions> deductions = new ArrayList<>();
        private final List<PayPeriodCalculator.Pay> worked = new ArrayList<>();
        private final List<PayPeriodRequest.YearToDate> before = new ArrayList<>();

        private YearOfPays(
                PayPeriodRequest.YearToDate opening,
                PayTaxBasis.PaidInYear paid,
                List<NotRecovered> outstanding,
                @Nullable LocalDate death,
                ContributoryPeriod contributory,
                InflationIndex prices,
                InflationIndex wages) {
            this.toDate = opening;
            this.opening = opening;
            this.paid = paid;
            this.outstanding = outstanding;
            this.death = death;
            this.contributory = contributory;
            this.prices = prices;
            this.wages = wages;
        }

        /**
         * The rest of the year as {@code worked} expects it: what the year paid before its pay period (its period's
         * earlier payments its own), the later pay periods given, and whose rate they're at.
         */
        private RestOfYear rest(PayPeriodCalculator.Pay worked, PayTaxBasis.LaterPayPeriods laterPays) {
            var inPeriod = worked.earlierInPeriod().stream()
                    .map(e -> paidInYear(e.deducted()))
                    .reduce(PayTaxBasis.PaidInYear.NONE, PayTaxBasis.PaidInYear::plus);
            return RestOfYear.builder()
                    .paid(paid.minus(inPeriod))
                    .laterPays(laterPays)
                    .rate(takesAnotherRate(worked) ? mostRecentRate() : LaterRate.THIS_PAY)
                    .build();
        }

        /** The most recent regular pay listed, else the year to date's most recent pay. */
        private LaterRate mostRecentRate() {
            for (var w : worked.reversed()) {
                if (!w.request().isNotOnPayDay() && ordinary(w).isPositive()) {
                    return LaterRate.Listed.builder().pay(w).build();
                }
            }
            return LaterRate.Opening.builder()
                    .remuneration(opening.findMostRecentPay().orElse(Money.ZERO))
                    .build();
        }

        /**
         * The amounts whose right to recover has ended, each taken out of what's outstanding, by their pays' dates,
         * those of a day in the order given (a convention).
         */
        private List<Lapsed> lapsing(Predicate<NotRecovered> ended) {
            var lapsed = new ArrayList<Lapsed>();
            for (int i = 0; i < outstanding.size(); i++) {
                var r = outstanding.get(i);
                Money amount = r.total();
                if (amount.isPositive() && ended.test(r)) {
                    lapsed.add(Lapsed.builder()
                            .payDate(r.payDate())
                            .lastDay(r.lastDay())
                            .amount(amount)
                            .build());
                    outstanding.set(
                            i,
                            r.recoveredCpp().toBuilder().eiPremiums(Money.ZERO).build());
                }
            }
            lapsed.sort(Comparator.comparing(Lapsed::payDate));
            return lapsed;
        }

        /** The first day in the year, from the last pay's, that an amount still outstanding lapses on. */
        private Optional<LocalDate> nextLastDay(LocalDate lastPay, Year year) {
            return outstanding.stream()
                    .filter(r -> r.total().isPositive())
                    .map(NotRecovered::lastDay)
                    .filter(d -> !d.isBefore(lastPay) && Year.from(d).equals(year))
                    .min(Comparator.naturalOrder());
        }
    }

    /** The earlier payments' amounts as of the first pay, in the order given. */
    private static List<NotRecovered> outstanding(
            List<PayPeriodRequest.DeductionNotRecovered> given, @Nullable LocalDate death) {
        var outstanding = new ArrayList<NotRecovered>();
        for (var entry : given) {
            outstanding.add(NotRecovered.builder()
                    .payDate(entry.getPayDate())
                    .lastDay(rightEnds(entry.getPayDate(), death))
                    .cpp(entry.getCpp())
                    .secondAdditionalCpp(entry.getSecondAdditionalCpp())
                    .eiPremiums(entry.getEiPremiums())
                    .order(outstanding.size())
                    .build());
        }
        return outstanding;
    }

    /**
     * What's left unrecovered whose 12 months run past the year, into the next year's pays, by date, those of one day
     * as listed: the order they're recovered in.
     */
    private static List<PayPeriodRequest.DeductionNotRecovered> carried(List<NotRecovered> outstanding, Year year) {
        return outstanding.stream()
                .filter(r -> r.total().isPositive())
                .filter(r -> Year.from(r.lastDay()).isAfter(year))
                .sorted(Comparator.comparing(NotRecovered::payDate))
                .map(r -> PayPeriodRequest.DeductionNotRecovered.builder()
                        .payDate(r.payDate())
                        .cpp(r.cpp())
                        .secondAdditionalCpp(r.secondAdditionalCpp())
                        .eiPremiums(r.eiPremiums())
                        .build())
                .toList();
    }

    /**
     * The pay with what it recovers of earlier pays' CPP and EI not deducted (CPP Act s. 21(4), EI Act s. 82(6)): at
     * most one of each, whole, a payment within the 12 months after the earlier pay's (after its day, Interpretation
     * Act s. 28(b), to the same day 12 months on, s. 28(c)), from the cash left after its own deductions; the oldest
     * that fits first, of one day the larger, then the earlier listed (conventions: the Acts' "may"), CPP's before
     * EI's. A CPP recovery's enhanced part comes off the payment its tax is worked on (Income Tax Regulations s.
     * 100(3)(e)), so each candidate is tried in that order with the pay worked again on it: the first that fits the
     * cash that pay leaves is the one. The recovery is deducted "in addition to" the pay's own deductions (s. 21(4)),
     * so those are the pay's without it, held while each candidate is tried, its refusals with them. A pay with no cash
     * recovers nothing.
     */
    private PayPeriodDeductions recovering(
            PayPeriodCalculator.Pay pay,
            List<NotRecovered> outstanding,
            Function<PayPeriodCalculator.Pay, PayPeriodDeductions> worked,
            InflationIndex wages) {
        LocalDate on = pay.paidOn();
        var deducted = worked.apply(pay);
        NotRecovered cpp = null;
        for (var candidate : recoverable(outstanding, on, deducted.cashPay(), NotRecovered::contributions)) {
            Money enhanced = enhancedShare(candidate, wages);
            var with = enhanced.isZero()
                    ? deducted
                    : worked.apply(pay.toBuilder()
                            .recoveredEnhancedCpp(enhanced)
                            .own(deducted)
                            .build());
            if (!candidate.contributions().isGreaterThan(with.netPay())) {
                cpp = candidate;
                deducted = with;
                break;
            }
        }
        if (cpp != null) {
            outstanding.set(outstanding.indexOf(cpp), cpp.recoveredCpp());
        }
        Money left = deducted.netPay().minus(cpp == null ? Money.ZERO : cpp.contributions());
        var ei = recoverable(outstanding, on, left, NotRecovered::eiPremiums).stream()
                .findFirst();
        ei.ifPresent(r -> outstanding.set(
                outstanding.indexOf(r), r.toBuilder().eiPremiums(Money.ZERO).build()));
        return deducted.toBuilder()
                .cppRecovered(
                        cpp == null
                                ? null
                                : Recovered.builder()
                                        .payDate(cpp.payDate())
                                        .amount(cpp.contributions())
                                        .build())
                .eiPremiumsRecovered(ei.map(r -> Recovered.builder()
                                .payDate(r.payDate())
                                .amount(r.eiPremiums())
                                .build())
                        .orElse(null))
                .build();
    }

    /** The amounts a payment on {@code on} may recover that {@code left} covers, in the order they're recovered. */
    private static List<NotRecovered> recoverable(
            List<NotRecovered> outstanding, LocalDate on, Money left, Function<NotRecovered, Money> amount) {
        return outstanding.stream()
                .filter(r -> amount.apply(r).isPositive())
                .filter(r -> !amount.apply(r).isGreaterThan(left))
                .filter(r -> on.isAfter(r.payDate()) && !on.isAfter(r.lastDay()))
                .sorted(Comparator.comparing(NotRecovered::payDate)
                        .thenComparing(amount, Comparator.reverseOrder())
                        .thenComparingInt(NotRecovered::order))
                .toList();
    }

    /**
     * The enhanced part of an earlier pay's CPP not deducted (ITA s. 60(e.1)): its C's first additional share at its
     * year's rates, to the cent as F5 is (T4127), with its C2.
     */
    private Money enhancedShare(NotRecovered amount, InflationIndex wages) {
        var rates = tables.cpp().forYear(Year.from(amount.payDate()), wages).getEmployeeRates();
        return enhanced(
                amount.cpp(),
                amount.secondAdditionalCpp(),
                rates.getFirstAdditionalRate(),
                rates.getBaseRate().plus(rates.getFirstAdditionalRate()));
    }

    /**
     * The last day a later payment may recover a pay's amount not deducted: the same day 12 months on (Interpretation
     * Act s. 28(c)), or the employee's death before then (no later payment is "made to the employee", CPP Act s. 21(4),
     * EI Act s. 82(6)); a pay after the death, its own day, no later one recovering it.
     */
    private static LocalDate rightEnds(LocalDate payDate, @Nullable LocalDate death) {
        LocalDate twelveMonths = payDate.plusMonths(12);
        if (death == null || death.isAfter(twelveMonths)) {
            return twelveMonths;
        }
        return death.isBefore(payDate) ? payDate : death;
    }

    /**
     * One earlier pay's CPP (C and C2, together one amount, CPP Act s. 21(4)) and EI not deducted and not yet
     * recovered.
     *
     * @param lastDay the last day a later payment may recover it (rightEnds)
     */
    @Builder(toBuilder = true)
    private record NotRecovered(
            LocalDate payDate, LocalDate lastDay, Money cpp, Money secondAdditionalCpp, Money eiPremiums, int order) {

        Money contributions() {
            return cpp.plus(secondAdditionalCpp);
        }

        Money total() {
            return contributions().plus(eiPremiums);
        }

        NotRecovered recoveredCpp() {
            return toBuilder().cpp(Money.ZERO).secondAdditionalCpp(Money.ZERO).build();
        }
    }

    /** T4127's most recent I after {@code pay}: its own where it has one, else the one before. */
    private static @Nullable Money mostRecentAfter(PayPeriodRequest.YearToDate toDate, PayPeriodRequest pay) {
        Money i = pay.regularRemuneration();
        return i.isPositive() ? i : toDate.findMostRecentPay().orElse(null);
    }

    @Override
    public ContributoryPeriod contributoryMonths(PayPeriodRequest request) {
        Year year = request.getYear();
        var ages = tables.cpp().forYear(year, InflationIndex.of(year, request.getInflationRate()));
        int age = request.getAge();
        int months = request.findPensionableMonths().orElseGet(() -> ages.contributesAt(age) ? 12 : 0);
        var period = ContributoryPeriod.inYear(year, firstMonth(request, ages, months), months);
        return request.findCppElectionRevoked()
                .map(period::revokedIn)
                .or(() -> request.findCppElectedToStop().map(period::electedToStopIn))
                .orElse(period);
    }

    /**
     * The first of the year's CPP months (1 for January, 13 for none): in the year CPP starts, the month after the
     * birthday's where the birth date is given (CPP Act s. 19(a), so a period a death ends in that year starts there),
     * else the year's last {@code months}; otherwise January.
     */
    private static int firstMonth(PayPeriodRequest request, ContributionTables.Cpp ages, int months) {
        if (!ages.contributionStartsAt(request.getAge())) {
            return 1;
        }
        Year year = request.getYear();
        return request.findBirthDate()
                .map(birth -> ContributoryPeriod.of(birth, ages).from())
                .map(from -> from.getYear() > year.getValue() ? 13 : from.getMonthValue())
                .orElse(13 - months);
    }

    /** One pay in its year of pay periods (T4127's P) with the employee's CPP months. */
    private PayPeriodDeductions compute(
            PayPeriodCalculator.Pay paid,
            ContributoryPeriod contributory,
            InflationIndex prices,
            InflationIndex wages,
            RestOfYear rest) {
        var request = paid.request().asWithheld();
        int pays = paid.payPeriods();
        Year year = request.getYear();
        var cpp = tables.cpp().forYear(year, wages);
        var ei = tables.ei().forYear(year, wages);
        // Arrears are remuneration of the period they're paid in (Income Tax Regulations s. 102(1)), insurable with the
        // pay and part of T4127's I. EI's remuneration (IE) is the pay alone, without its taxable benefits.
        Money gross = request.getGrossPay().plus(request.getArrears());
        Money remuneration = gross.plus(request.getTaxableBenefits());
        Money bonus = request.getBonus();
        // For the CPP they're paid on this pay day in respect of employment in an earlier pay period, so aren't
        // ordinary remuneration ("in respect of employment in the relevant pay period", CPP Regulations s. 3), nor is a
        // lapse's benefit, the contribution not recovered from an earlier payment: with a bonus, s. 5(3)'s one portion
        // that isn't a qualifying payment.
        Money ordinary = ordinary(paid);
        Money notOrdinary = request.getArrears().plus(paid.deductionsNotRecoveredBenefit());
        // Its non-cash benefit is neither insurable (SOR/97-33 s. 2(3)(a)) nor in the take-home pay.
        Money cashBonus = bonus.minus(request.getBonusNonCashBenefit());
        var toDate = request.getYearToDate();
        var rates = cpp.getEmployeeRates();
        var cppRate = rates.getBaseRate().plus(rates.getFirstAdditionalRate());
        // The election's month isn't before it, though its pay is contributory: it contributes where the earlier
        // months left room.
        int months = contributory.maximumMonths(year);
        // T4127's maximums × PM/12, the person's maximum pensionable earnings and basic exemption (CPP Act ss. 17, 19),
        // worked unrounded; the pay's share of the basic exemption isn't prorated.
        Factor pm = Factor.of(months).dividedBy(Factor.of(12));
        Money pensionableRange = cpp.getYmpe().minus(cpp.getBasicExemption());
        WorkingMoney maximumBase =
                pensionableRange.toWorking().times(rates.getBaseRate()).times(pm);
        // C's (i), the year's maximum × PM/12 less D, to the cent below: what's deducted "shall not exceed" the maximum
        // (CPP Regulations s. 5(8)), where T4127 chapter 6 rounds it half up.
        Money remaining = pensionableRange
                .toWorking()
                .times(cppRate)
                .times(pm)
                .minus(toDate.getCpp().toWorking())
                .toMoney(Precision.CENTS, RoundingMode.FLOOR);
        boolean contributes = !request.isCppStopped() && months > 0;
        // The month an election to stop is made in is contributory (CPP Act s. 12(1.1)(b): in effect from the next),
        // though its maximums may leave nothing to deduct.
        Money pensionable =
                !request.isCppStopped() && contributory.months(year) > 0 ? remuneration.plus(bonus) : Money.ZERO;
        var cppOn = contributes
                ? payPeriodCpp(request, paid.earlierOrdinary(), pays, cpp, remaining, pm)
                : PayPeriodCpp.NONE;
        // A lapse's benefit is enjoyed once, so is in none of the year's later pay periods (s. 106(1)), as arrears
        // aren't.
        Money lapsedBenefit = paid.deductionsNotRecoveredBenefit();
        var periodRegular = request.findBonusPeriodRegularRemuneration();
        // The pay at the previous rate with its own benefits, not a lapse's (enjoyed once, and s. 5(3)'s, not s.
        // 5(2)'s A).
        Money previousRemuneration = request.findPreviousGrossPay()
                .orElse(Money.ZERO)
                .plus(request.getTaxableBenefits())
                .minus(lapsedBenefit);
        CppContributions withBonus = cppOn.on(ordinary, notOrdinary.plus(bonus));
        CppContributions regularCpp = cppOn.on(ordinary, notOrdinary);
        // A pay period paid once takes its whole share (CPP Regulations s. 5(2)): the pay without its arrears.
        var ownPeriod = cppOn.toBuilder().earlierOrdinary(Money.ZERO).build();
        // A retroactive increase's rates, each as a pay period's only payment on its pay day would deduct, whatever
        // day this payment is made: a rate is a regular period's pay (Income Tax Regulations s. 103(3), each rate
        // deemed by s. 100(3)).
        var aRate = !contributes
                ? PayPeriodCpp.NONE
                : request.isNotOnPayDay()
                        ? payPeriodCpp(request.withNotOnPayDay(false), Money.ZERO, pays, cpp, remaining, pm)
                        : ownPeriod;
        CppContributions previousCpp = aRate.on(previousRemuneration, Money.ZERO);
        CppContributions newRateCpp = aRate.on(ordinary, Money.ZERO);
        // The pay without its arrears, as the year's later pay periods would deduct (s. 106(1)'s expected year).
        CppContributions withoutArrearsCpp = ownPeriod.on(ordinary, Money.ZERO);
        // A bonus's period's regular pay without its arrears, as the year's later pay periods at its rate would deduct.
        CppContributions periodWithoutArrearsCpp = ownPeriod.on(
                periodRegular
                        .map(r -> r.getGrossPay().plus(r.getTaxableBenefits()))
                        .orElse(Money.ZERO),
                Money.ZERO);
        Money contributions = withBonus.cpp();
        Money regularContributions = regularCpp.cpp();
        Money secondAdditional = withBonus.secondAdditional();
        Money regularSecond = regularCpp.secondAdditional();
        Money maximumEi = ei.getMaxInsurableEarnings()
                .toWorking()
                .times(ei.getEmployeeRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money eiLeft = maximumEi.minus(toDate.getEiPremiums());
        Money regularEi = request.isEiExempt() ? Money.ZERO : premiumOn(gross, eiLeft, ei.getEmployeeRate());
        Money eiPremiums =
                request.isEiExempt() ? Money.ZERO : premiumOn(gross.plus(cashBonus), eiLeft, ei.getEmployeeRate());
        // The year's credit amounts: this pay's for each pay, or the maximum once it's reached (T4127's K2 note).
        boolean cppReached = !regularContributions.isLessThan(remaining);
        WorkingMoney cppCredit = !contributes
                ? WorkingMoney.ZERO
                : cppReached
                        ? maximumBase
                        : baseShare(regularContributions, rates.getBaseRate(), cppRate)
                                .times(pays)
                                .toWorking()
                                .min(maximumBase);
        boolean eiReached = !toDate.getEiPremiums().plus(regularEi).isLessThan(maximumEi);
        Money eiCredit = request.isEiExempt()
                ? Money.ZERO
                : eiReached ? maximumEi : regularEi.times(pays).min(maximumEi);
        // The CPP and EI credits with the year's bonuses, the earlier ones' contributions as deducted, each to the cent
        // as a contribution is, and their base share (as T4127's example has them): deducted before, they count in a
        // pay that deducts none. Left out, they're at the year's rates where this pay deducts them.
        Money earlierBonusesCpp = contributes
                ? earlierBonusesCpp(toDate, cppRate)
                : toDate.findBonusesCpp().orElse(Money.ZERO);
        WorkingMoney cppBefore = cppCredit
                .plus(baseShare(earlierBonusesCpp, rates.getBaseRate(), cppRate).toWorking())
                .min(maximumBase);
        // The earlier bonuses were paid in life with EI deducted: a pay owed at death is exempt as the estate's alone
        // (SOR/97-33 s. 2(1)(a)), not theirs.
        Money earlierBonusesEi = paid.request().isEiExempt()
                ? toDate.findBonusesEiPremiums().orElse(Money.ZERO)
                : earlierBonusesEi(toDate, ei.getEmployeeRate());
        Money eiBefore = eiCredit.plus(earlierBonusesEi).min(maximumEi);
        // What T4127's (B − F3 − F5B) and (B1 − F4 − F5BYTD) can't go below after CPP and EI: the bonus's own (the pay
        // with it less without it), and the base CPP and EI deducted from the earlier bonuses (Income Tax Regulations
        // s. 100(3): "the balance remaining after the deducting or withholding").
        Money earlierBonusesCppDeducted = toDate.findBonusesCppDeducted().orElse(earlierBonusesCpp);
        Money bonusCppAndEi = contributions
                .minus(regularContributions)
                .plus(secondAdditional.minus(regularSecond))
                .plus(eiPremiums.minus(regularEi));
        Money earlierBonusesEiDeducted = toDate.findBonusesEiPremiumsDeducted().orElse(earlierBonusesEi);
        Money toDateBaseCppAndEi = baseShare(earlierBonusesCppDeducted, rates.getBaseRate(), cppRate)
                .plus(earlierBonusesEiDeducted);
        Money periodEnhancedWithoutArrears = periodWithoutArrearsCpp.enhanced(rates.getFirstAdditionalRate(), cppRate);
        PayTaxBasis.InRespectOf inRespectOf = switch (request.getBonusType()) {
            case BONUS -> PayTaxBasis.InRespectOf.BONUS;
            case RETROACTIVE_INCREASE ->
                PayTaxBasis.InRespectOf.RetroactiveIncrease.builder()
                        .remuneration(previousRemuneration)
                        .prescribedEnhancedCpp(previousCpp.enhanced(rates.getFirstAdditionalRate(), cppRate))
                        .newRateEnhancedCpp(newRateCpp.enhanced(rates.getFirstAdditionalRate(), cppRate))
                        .payPeriods(request.findRetroactivePayPeriods().orElse(0))
                        .build();
        };
        var laterPays = laterPays(paid, contributory, prices, wages, rest);
        var bonusBasis = PayTaxBasis.NonPeriodic.builder()
                .amount(bonus)
                .inRespectOf(inRespectOf)
                .enhancedCpp(Money.ZERO)
                .prescribedEnhancedCpp(Money.ZERO)
                .registeredPlanContributions(request.getBonusRegisteredPlanContributions())
                .nonCashBenefit(request.getBonusNonCashBenefit())
                .cppAndEi(bonusCppAndEi)
                .toDate(toDate.getBonuses())
                .toDateEnhancedCpp(toDate.getBonusesEnhancedCpp())
                .toDateRegisteredPlanContributions(toDate.getBonusesRegisteredPlanContributions())
                .toDateBaseCppAndEi(toDateBaseCppAndEi)
                .mostRecentPay(toDate.findMostRecentPay().orElse(Money.ZERO))
                .cppCredit(cppBefore
                        .plus(baseShare(contributions.minus(regularContributions), rates.getBaseRate(), cppRate)
                                .toWorking())
                        .min(maximumBase))
                .cppCreditBefore(cppBefore)
                .eiCredit(eiBefore.plus(eiPremiums.minus(regularEi)).min(maximumEi))
                .eiCreditBefore(eiBefore)
                .remuneration(toDate.remunerationOr(toDate.getPensionableEarnings())
                        .plus(remuneration)
                        .plus(bonus)
                        .plus(laterPays.ordinary().times(rest.laterPays().all())))
                .periodRegular(periodRegular
                        .map(r -> periodRegular(r, request.isEiExempt(), periodEnhancedWithoutArrears))
                        .orElse(null))
                .build();
        var basis = PayTaxBasis.builder()
                .province(request.getProvince())
                .frequency(request.getFrequency())
                .paysPerYear(pays)
                .grossPay(remuneration)
                .arrears(request.getArrears())
                .deductionsNotRecoveredBenefit(lapsedBenefit)
                .insurablePay(request.isEiExempt() ? Money.ZERO : gross)
                .registeredPlanContributions(request.getRegisteredPlanContributions())
                .supportPayments(request.getSupportPayments())
                .unionDues(request.getUnionDues())
                .authorizedDeductions(request.authorizedDeductionsForWithholding(pays))
                .northernResidentsDeduction(request.getNorthernResidentsDeduction())
                .enhancedCpp(Money.ZERO)
                .prescribedEnhancedCpp(Money.ZERO)
                .prescribedEnhancedCppWithoutArrears(
                        withoutArrearsCpp.enhanced(rates.getFirstAdditionalRate(), cppRate))
                .cppCredit(cppCredit)
                .eiCredit(eiCredit)
                .contributions(PayTaxBasis.Contributions.builder()
                        .eiRate(ei.getEmployeeRate())
                        .maximumEiPremium(request.isEiExempt() ? Money.ZERO : maximumEi)
                        .cppBaseRate(rates.getBaseRate())
                        .basicExemption(cpp.getBasicExemption())
                        .proratedBasicExemption(
                                cpp.getBasicExemption().toWorking().times(pm))
                        .maximumBaseCpp(months > 0 ? maximumBase : WorkingMoney.ZERO)
                        .build())
                .federalClaim(request.findFederalClaim().orElse(null))
                .provincialClaim(request.findProvincialClaim().orElse(null))
                .provincialReductionDependants(request.getProvincialReductionDependants())
                .additionalTax(request.getAdditionalTax())
                .nonPeriodic(bonusBasis)
                .laterPays(laterPays)
                .earlierInPeriod(earlierInPeriod(paid))
                .paidInYear(rest.paid())
                .pensionablePay(pensionable)
                .laterPayPeriods(rest.laterPays())
                .build();
        // The cash bears the tax first, then C, then C2, then EI (CPP Act s. 21(1), EI Act s. 82(1), ITA s. 153(1)),
        // then the deductions the employee directs, none where a source deduction is short. No Act sizes the part of a
        // deduction a short pay takes, so what's deducted is the employer's, as the request states it, else each line
        // whole where the cash bears it with its tax, else none (docs/model/payroll.md, Readings).
        Money cash = gross.plus(cashBonus);
        var sources = Sources.builder()
                .contributions(contributions)
                .regular(regularContributions)
                .secondAdditional(secondAdditional)
                .regularSecond(regularSecond)
                .eiPremiums(eiPremiums)
                .regularEi(regularEi)
                .build();
        var directed = Directed.of(request);
        Rate firstRate = rates.getFirstAdditionalRate();
        Money recovered = paid.recoveredEnhancedCpp();
        // The tax on the source and directed deductions taken: F5A and F5B on the CPP deducted, T4127's bonus-term
        // floor on the bonus's CPP and EI deducted (docs/model/payroll.md, Readings).
        Map<Deducting, PayTax> taxCache = new HashMap<>();
        BiFunction<Directed, Sources, PayTax> taxOn = (taken, deducting) -> taxCache.computeIfAbsent(
                Deducting.builder().directed(taken).sources(deducting).build(),
                _ -> incomeTax.perPay(
                        year,
                        deducting.on(taken.on(basis), remuneration, bonus, firstRate, cppRate, recovered),
                        prices));
        BiPredicate<Directed, Sources> bears = (taken, deducting) -> {
            var tax = taxOn.apply(taken, deducting);
            return !deducting
                    .total()
                    .plus(taken.total())
                    .plus(tax.perPay())
                    .plus(tax.bonusTax())
                    .isGreaterThan(cash);
        };
        var deducted = deducted(request, paid.own(), sources, directed, bears);
        Directed deductedDirected = deducted.directed();
        Sources deductedSources = deducted.sources();
        var enhancement = Enhancement.of(deductedSources, remuneration, bonus, firstRate, cppRate);
        var tax = taxOn.apply(deductedDirected, deductedSources);
        var taxed = deductedSources.on(deductedDirected.on(basis), remuneration, bonus, firstRate, cppRate, recovered);
        Money taxRequired = tax.perPay().plus(tax.bonusTax());
        Money regularEnhanced = enhancement.regular();
        Money bonusEnhanced = enhancement.bonus();
        boolean bonusesCppKnown = contributes
                || toDate.findBonusesCpp().isPresent()
                || toDate.getBonuses().isZero();
        return PayPeriodDeductions.builder()
                .paysPerYear(pays)
                .grossPay(remuneration)
                .cashPay(gross.plus(cashBonus))
                .deemedPayment(taxed.grossPay()
                        .minus(taxed.registeredPlanContributions())
                        .minus(taxed.supportPayments())
                        .minus(taxed.unionDues())
                        .minus(taxed.prescribedEnhancedCpp()))
                .deemedBonusPayment(taxed.nonPeriodic()
                        .amount()
                        .minus(taxed.nonPeriodic().registeredPlanContributions())
                        .minus(taxed.nonPeriodic().prescribedEnhancedCpp())
                        .atLeastZero())
                .employerPaidPremiums(request.getEmployerPaidRegisteredPlanContributions()
                        .plus(request.getBonusEmployerPaidRegisteredPlanContributions()))
                .bonus(bonus)
                .registeredPlanContributions(deductedDirected.registeredPlanContributionsWithEmployerPaid())
                .bonusRegisteredPlanContributions(deductedDirected.bonusRegisteredPlanContributionsWithEmployerPaid())
                .supportPayments(deductedDirected.supportPayments())
                .unionDues(deductedDirected.unionDues())
                .registeredPlanContributionsNotDeducted(
                        directed.registeredPlanContributions().minus(deductedDirected.registeredPlanContributions()))
                .bonusRegisteredPlanContributionsNotDeducted(directed.bonusRegisteredPlanContributions()
                        .minus(deductedDirected.bonusRegisteredPlanContributions()))
                .supportPaymentsNotDeducted(directed.supportPayments().minus(deductedDirected.supportPayments()))
                .unionDuesNotDeducted(directed.unionDues().minus(deductedDirected.unionDues()))
                .pensionableEarnings(pensionable)
                .insurableEarnings(request.isEiExempt() ? Money.ZERO : gross.plus(cashBonus))
                .cpp(contributions)
                .secondAdditionalCpp(secondAdditional)
                .eiPremiums(eiPremiums)
                .enhancedCpp(regularEnhanced)
                .bonusEnhancedCpp(bonusEnhanced)
                .tax(tax)
                .bonusTax(tax.bonusTax())
                .incomeTaxNotWithheld(taxRequired.minus(cash).atLeastZero())
                .cppNotDeducted(contributions.minus(deductedSources.contributions()))
                .secondAdditionalCppNotDeducted(secondAdditional.minus(deductedSources.secondAdditional()))
                .eiPremiumsNotDeducted(eiPremiums.minus(deductedSources.eiPremiums()))
                .employerCpp(contributions
                        .plus(secondAdditional)
                        .times(cpp.getEmployerFactor())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                .employerEi(eiPremiums.times(ei.getEmployerFactor()).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                // What the bonuses require, deducted or not, carried to the next pay: the credits are on what's
                // "payable" (ITA s. 118.7(a), (b); CPP Act s. 8(1), EI Act s. 67; docs/model/payroll.md, Readings).
                // Earlier ones left out stay left out through a pay that deducts no CPP, for the next that does to
                // take at the year's rates; EI has no such pay after one that deducts none, an employee's exemption
                // being the year's.
                .bonusesCpp(
                        bonusesCppKnown
                                ? earlierBonusesCpp(toDate, cppRate).plus(contributions.minus(regularContributions))
                                : null)
                .bonusesEiPremiums(earlierBonusesEi.plus(eiPremiums.minus(regularEi)))
                .bonusesCppDeducted(
                        bonusesCppKnown
                                ? toDate.findBonusesCppDeducted()
                                        .orElseGet(() -> earlierBonusesCpp(toDate, cppRate))
                                        .plus(deductedSources.bonusContributions())
                                : toDate.findBonusesCppDeducted().orElse(null))
                .bonusesEiPremiumsDeducted(earlierBonusesEiDeducted.plus(deductedSources.bonusEiPremiums()))
                .bonusCpp(contributions.minus(regularContributions))
                .bonusSecondAdditionalCpp(secondAdditional.minus(regularSecond))
                .bonusEiPremiums(eiPremiums.minus(regularEi))
                .tables(tables.cpp().used(year).plus(tables.ei().used(year)).plus(tax.tables()))
                .refusals(deducted.refusals())
                .build();
    }

    /** A pay whose stated directed deductions its cash can't bear after the tax, CPP and EI, on the pay's path. */
    private static ValidationError pastTheCash(String pay) {
        return ValidationError.of(
                pay, "deducts more of the directed deductions than the cash bears after the tax, CPP and EI");
    }

    /**
     * What a pay deducts of its source and directed deductions, where its cash {@code bears} them with their tax.
     * Everything where everything fits: the directed lines lower the payment the tax is worked on, so with them the
     * source deductions can be whole where without them they're short. Otherwise the stated lines with each left out
     * taken whole where the cash bears it; a source deduction is short only where even that isn't borne, and then
     * nothing directed is deducted, a pay stating some refused, and the source lines are as stated, each left out whole
     * where the cash bears it, else none. A recovery's pay ({@code own}, the pay without it) deducts its own as they
     * are without it (CPP Act s. 21(4): "in addition to").
     */
    private static Deducted deducted(
            PayPeriodRequest request,
            @Nullable PayPeriodDeductions own,
            Sources sources,
            Directed directed,
            BiPredicate<Directed, Sources> bears) {
        var refusals = new ArrayList<>(sources.statedPast(request));
        Sources statedSources = sources.stated(request);
        Sources wholeSources = statedSources.withLeftOut(request, sources, _ -> true);
        Directed none = directed.none();
        Directed stated = directed.stated(request);
        Predicate<Directed> bearsWithSources = taken -> bears.test(taken, wholeSources);
        Directed all = stated.withLeftOut(request, directed, _ -> true);
        if (own != null) {
            return Deducted.builder()
                    .directed(directed.less(own))
                    .sources(sources.less(own))
                    .refusals(own.refusals())
                    .build();
        }
        Directed taken = bearsWithSources.test(all) ? all : stated.withLeftOut(request, directed, bearsWithSources);
        if (bearsWithSources.test(taken)) {
            return Deducted.builder()
                    .directed(taken)
                    .sources(wholeSources)
                    .refusals(refusals)
                    .build();
        }
        Sources shortSources = statedSources.withLeftOut(request, sources, s -> bears.test(none, s));
        if (stated.total().isPositive()) {
            refusals.add(pastTheCash(""));
        }
        if (statedSources.total().isPositive() && !bears.test(none, shortSources)) {
            refusals.add(sourcesPastTheCash());
        }
        return Deducted.builder()
                .directed(none)
                .sources(shortSources)
                .refusals(refusals)
                .build();
    }

    /** The source and directed deductions a pay takes, and its stated ones refused. */
    @Builder(toBuilder = true)
    private record Deducted(Directed directed, Sources sources, List<ValidationError> refusals) {

        Deducted {
            refusals = List.copyOf(refusals);
        }
    }

    /** A pay whose stated CPP and EI deducted its cash can't bear after the tax. */
    private static ValidationError sourcesPastTheCash() {
        return ValidationError.of("", "deducts more of the CPP and EI than the cash bears after the tax");
    }

    /** What a pay's tax is worked on: the directed and source deductions it takes. */
    @Builder
    private record Deducting(Directed directed, Sources sources) {}

    /**
     * Each of the year's later pay periods in Income Tax Regulations s. 106(1)'s expected year (and s. 103(1)'s): the
     * pay period's regular pay in all, without arrears, a lapse's benefit (enjoyed once) or a bonus. A bonus paid on its
     * own takes its pay period's regular pay paid on another day, as that pay deducted. Where the later pays aren't
     * this pay repeated (it has arrears, a bonus or a lapse's benefit, is a later payment of its pay period, states
     * what it didn't deduct, or deducts no CPP before later pays that do), what each deducts (s. 100(3): what the
     * employer "deducts or withholds") is worked as one pay of its own, this pay's with its period's earlier payments',
     * after the year to date its pay period began with (a convention: no Act sizes what a pay only expected deducts),
     * its cash bearing its tax, CPP and directed deductions as far as it goes, with the period's whole share of the
     * basic exemption (CPP Regulations s. 5(2)), its own tax worked on a year of pays like it: one CPP covers on a year
     * of covered pays, one it doesn't ({@link #outsideCpp}) on a year of pays it doesn't.
     */
    private PayTaxBasis.LaterPays laterPays(
            PayPeriodCalculator.Pay paid,
            ContributoryPeriod contributory,
            InflationIndex prices,
            InflationIndex wages,
            RestOfYear rest) {
        if (rest.laterPays().all() == 0) {
            return PayTaxBasis.LaterPays.NONE;
        }
        var request = paid.request().asWithheld();
        var periodRegular = request.findBonusPeriodRegularRemuneration();
        if (periodRegular.isPresent()) {
            var regular = periodRegular.get();
            return PayTaxBasis.LaterPays.builder()
                    .ordinary(regular.getGrossPay().plus(regular.getTaxableBenefits()))
                    .insurable(request.isEiExempt() ? Money.ZERO : regular.getGrossPay())
                    .coveredEnhancedCpp(
                            request.isCppStopped()
                                            && rest.laterPays().contributing() > 0
                                            && !regular.getArrears().isZero()
                                    ? coveredEnhancedCpp(paid, regular, contributory, prices, wages, rest)
                                    : null)
                    .build();
        }
        var thisPays = rest.toBuilder().rate(LaterRate.THIS_PAY).build();
        // A later pay CPP covers, worked as a pay of its own on a year of pays like it, as one it doesn't cover is
        // (outsideCpp): its own tax isn't worked on the year's mix of later pays.
        var covered = allCovered(rest);
        var toDate = paid.request().getYearToDate();
        switch (rest.rate()) {
            case LaterRate.ThisPay _ -> {}
            case LaterRate.Listed listed -> {
                var pay = listed.pay();
                var alone = periodAlone(pay, toDate);
                return laterPaysAlone(
                                ordinary(pay).plus(sum(pay.earlierInPeriod(), e -> ordinary(e.pay()))),
                                insurable(pay.request())
                                        .plus(sum(
                                                pay.earlierInPeriod(),
                                                e -> insurable(e.pay().request()))),
                                compute(alone, contributory, prices, wages, covered))
                        .withDeductedOutsideCpp(outsideCpp(alone, contributory, prices, wages, thisPays));
            }
            case LaterRate.Opening opening -> {
                Money i = opening.remuneration();
                if (i.isZero()) {
                    return PayTaxBasis.LaterPays.NONE;
                }
                var given = paid.toBuilder()
                        .request(paid.request().toBuilder()
                                .grossPay(i)
                                .taxableBenefits(Money.ZERO)
                                .registeredPlanContributions(Money.ZERO)
                                .employerPaidRegisteredPlanContributions(Money.ZERO)
                                .rppContributions(Money.ZERO)
                                .unionDues(Money.ZERO)
                                .supportPayments(Money.ZERO)
                                .notOnPayDay(false)
                                .build())
                        .earlierInPeriod(List.of())
                        .build();
                var alone = periodAlone(given, toDate);
                return laterPaysAlone(
                                i,
                                request.isEiExempt() ? Money.ZERO : i,
                                compute(alone, contributory, prices, wages, covered))
                        .withDeductedOutsideCpp(outsideCpp(alone, contributory, prices, wages, thisPays));
            }
        }
        Money lapsedBenefit = paid.deductionsNotRecoveredBenefit();
        var earlier = paid.earlierInPeriod();
        Money ordinary = ordinary(paid).plus(sum(earlier, e -> ordinary(e.pay())));
        Money insurable =
                insurable(request).plus(sum(earlier, e -> insurable(e.pay().request())));
        var firstInPeriod = earlier.isEmpty() ? toDate : earlier.getFirst().before();
        // What a payment states it didn't deduct is its own fact, not what its later pays may be expected to deduct.
        if (request.getArrears().isZero()
                && request.getBonus().isZero()
                && lapsedBenefit.isZero()
                && paid.earlierOrdinary().isZero()
                && earlier.isEmpty()
                && !request.statesNotDeducted()
                && !(request.isCppStopped() && rest.laterPays().contributing() > 0)) {
            // This pay repeated, but for the later pays CPP doesn't cover where this one is covered.
            return PayTaxBasis.LaterPays.builder()
                    .ordinary(ordinary)
                    .insurable(insurable)
                    .deductedOutsideCpp(
                            request.isCppStopped()
                                    ? null
                                    : outsideCpp(
                                            periodAlone(paid, firstInPeriod), contributory, prices, wages, thisPays))
                    .build();
        }
        var alone = periodAlone(paid, firstInPeriod);
        return laterPaysAlone(ordinary, insurable, compute(alone, contributory, prices, wages, covered))
                .withDeductedOutsideCpp(outsideCpp(alone, contributory, prices, wages, thisPays));
    }

    /**
     * The enhanced CPP a later pay period in a month CPP covers deducts after a bonus paid alone in one it doesn't,
     * where its period's regular pay had arrears (without them the F5A given is what a later pay deducts): the regular
     * pay without its arrears as one pay of its own that contributes.
     */
    private Money coveredEnhancedCpp(
            PayPeriodCalculator.Pay paid,
            PayPeriodRequest.RegularRemuneration regular,
            ContributoryPeriod contributory,
            InflationIndex prices,
            InflationIndex wages,
            RestOfYear rest) {
        var given = paid.toBuilder()
                .request(paid.request().toBuilder()
                        .grossPay(regular.getGrossPay())
                        .taxableBenefits(regular.getTaxableBenefits())
                        .registeredPlanContributions(regular.getRegisteredPlanContributions())
                        .employerPaidRegisteredPlanContributions(Money.ZERO)
                        .unionDues(regular.getUnionDues())
                        .supportPayments(regular.getSupportPayments())
                        .notOnPayDay(false)
                        .build())
                .earlierInPeriod(List.of())
                .build();
        return compute(
                        periodAlone(given, paid.request().getYearToDate()),
                        contributory,
                        prices,
                        wages,
                        allCovered(rest))
                .enhancedCpp();
    }

    /** The rest of the year as a pay of its own would see it: each later pay period at this pay's rate, all covered. */
    private static RestOfYear allCovered(RestOfYear rest) {
        return rest.toBuilder()
                .rate(LaterRate.THIS_PAY)
                .laterPays(rest.laterPays().toBuilder()
                        .contributing(rest.laterPays().all())
                        .build())
                .build();
    }

    /**
     * What a later pay period in a month CPP doesn't cover deducts: its regular pay alone with no CPP, so its cash
     * bears the directed deductions the CPP would have taken the cash of (s. 100(3)(d): what the employer "deducts").
     * None where every later pay period is in a month CPP covers.
     */
    private PayTaxBasis.LaterPays.@Nullable Deducted outsideCpp(
            PayPeriodCalculator.Pay alone,
            ContributoryPeriod contributory,
            InflationIndex prices,
            InflationIndex wages,
            RestOfYear thisPays) {
        var later = thisPays.laterPays();
        if (later.all() == later.contributing()) {
            return null;
        }
        var stopped =
                alone.toBuilder().request(alone.request().withCppStopped(true)).build();
        // Its own tax, which its cash bears first, on a year whose later pays are as it is (and so no further turn).
        var alike = thisPays.toBuilder()
                .laterPays(later.toBuilder().contributing(0).build())
                .build();
        var deducted = compute(stopped, contributory, prices, wages, alike);
        return PayTaxBasis.LaterPays.Deducted.builder()
                .registeredPlanContributions(deducted.registeredPlanContributions())
                .supportPayments(deducted.supportPayments())
                .unionDues(deducted.unionDues())
                .enhancedCpp(Money.ZERO)
                .build();
    }

    /** A later pay period at {@code ordinary}, deducting what its regular pay alone does. */
    private static PayTaxBasis.LaterPays laterPaysAlone(Money ordinary, Money insurable, PayPeriodDeductions alone) {
        return PayTaxBasis.LaterPays.builder()
                .ordinary(ordinary)
                .insurable(insurable)
                .deducted(PayTaxBasis.LaterPays.Deducted.builder()
                        .registeredPlanContributions(alone.registeredPlanContributions())
                        .supportPayments(alone.supportPayments())
                        .unionDues(alone.unionDues())
                        .enhancedCpp(alone.enhancedCpp())
                        .build())
                .build();
    }

    /**
     * A pay period's regular pay as one pay of its own on {@code toDate}: the pay's with its period's earlier payments',
     * without arrears, a lapse's benefit or a bonus, nothing stated not deducted (each payment's own fact: a pay
     * expected deducts by the rule), and contributing (its enhanced CPP what a later pay in a month CPP covers deducts).
     */
    private static PayPeriodCalculator.Pay periodAlone(
            PayPeriodCalculator.Pay paid, PayPeriodRequest.YearToDate toDate) {
        var request = paid.request();
        var earlier = paid.earlierInPeriod();
        var regular = request.toBuilder()
                .yearToDate(toDate)
                .grossPay(request.getGrossPay()
                        .plus(sum(earlier, e -> e.pay().request().getGrossPay())))
                .arrears(Money.ZERO)
                .taxableBenefits(request.getTaxableBenefits()
                        .minus(paid.deductionsNotRecoveredBenefit())
                        .plus(sum(
                                earlier,
                                e -> e.pay()
                                        .request()
                                        .getTaxableBenefits()
                                        .minus(e.pay().deductionsNotRecoveredBenefit()))))
                .registeredPlanContributions(request.getRegisteredPlanContributions()
                        .plus(sum(earlier, e -> e.pay().request().getRegisteredPlanContributions())))
                .employerPaidRegisteredPlanContributions(request.getEmployerPaidRegisteredPlanContributions()
                        .plus(sum(earlier, e -> e.pay().request().getEmployerPaidRegisteredPlanContributions())))
                .unionDues(request.getUnionDues()
                        .plus(sum(earlier, e -> e.pay().request().getUnionDues())))
                .supportPayments(request.getSupportPayments()
                        .plus(sum(earlier, e -> e.pay().request().getSupportPayments())))
                .bonus(Money.ZERO)
                .bonusNonCashBenefit(Money.ZERO)
                .bonusRegisteredPlanContributions(Money.ZERO)
                .bonusEmployerPaidRegisteredPlanContributions(Money.ZERO)
                .cppStopped(false)
                .cppNotDeducted(null)
                .secondAdditionalCppNotDeducted(null)
                .eiPremiumsNotDeducted(null)
                .supportPaymentsNotDeducted(null)
                .unionDuesNotDeducted(null)
                .registeredPlanContributionsNotDeducted(null)
                .bonusRegisteredPlanContributionsNotDeducted(null)
                .previousGrossPay(null)
                .retroactivePayPeriods(null)
                .payPeriodRegularRemuneration(null)
                .build();
        return paid.toBuilder()
                .request(regular)
                .deductionsNotRecoveredBenefit(Money.ZERO)
                .earlierOrdinary(Money.ZERO)
                .earlierInPeriod(List.of())
                .recoveredEnhancedCpp(Money.ZERO)
                .own(null)
                .build();
    }

    /**
     * The deductions the employee directs from the pay's cash (T4127's F2, U1, and F and F3 less the premiums the
     * employer pays the plan itself), in the order the cash bears them: F2 (support a legal document has deducted),
     * then U1, then F, then F3, a convention (no Act ranks them).
     */
    @Builder(toBuilder = true)
    private record Directed(
            Money supportPayments,
            Money unionDues,
            Money registeredPlanContributions,
            Money bonusRegisteredPlanContributions,
            Money employerPaid,
            Money bonusEmployerPaid) {

        static Directed of(PayPeriodRequest request) {
            Money employerPaid = request.getEmployerPaidRegisteredPlanContributions();
            Money bonusEmployerPaid = request.getBonusEmployerPaidRegisteredPlanContributions();
            return builder()
                    .supportPayments(request.getSupportPayments())
                    .unionDues(request.getUnionDues())
                    .registeredPlanContributions(
                            request.getRegisteredPlanContributions().minus(employerPaid))
                    .bonusRegisteredPlanContributions(
                            request.getBonusRegisteredPlanContributions().minus(bonusEmployerPaid))
                    .employerPaid(employerPaid)
                    .bonusEmployerPaid(bonusEmployerPaid)
                    .build();
        }

        Money total() {
            return supportPayments
                    .plus(unionDues)
                    .plus(registeredPlanContributions)
                    .plus(bonusRegisteredPlanContributions);
        }

        /** These less what {@code pay} didn't deduct of each. */
        Directed less(PayPeriodDeductions pay) {
            return toBuilder()
                    .supportPayments(supportPayments.minus(pay.supportPaymentsNotDeducted()))
                    .unionDues(unionDues.minus(pay.unionDuesNotDeducted()))
                    .registeredPlanContributions(
                            registeredPlanContributions.minus(pay.registeredPlanContributionsNotDeducted()))
                    .bonusRegisteredPlanContributions(
                            bonusRegisteredPlanContributions.minus(pay.bonusRegisteredPlanContributionsNotDeducted()))
                    .build();
        }

        /** None of them deducted. */
        Directed none() {
            return toBuilder()
                    .supportPayments(Money.ZERO)
                    .unionDues(Money.ZERO)
                    .registeredPlanContributions(Money.ZERO)
                    .bonusRegisteredPlanContributions(Money.ZERO)
                    .build();
        }

        /**
         * The lines the request states deducted, as it states them (directed less not deducted); those left out nil.
         */
        Directed stated(PayPeriodRequest request) {
            return toBuilder()
                    .supportPayments(request.findSupportPaymentsNotDeducted()
                            .map(supportPayments::minus)
                            .orElse(Money.ZERO))
                    .unionDues(request.findUnionDuesNotDeducted()
                            .map(unionDues::minus)
                            .orElse(Money.ZERO))
                    .registeredPlanContributions(request.findRegisteredPlanContributionsNotDeducted()
                            .map(registeredPlanContributions::minus)
                            .orElse(Money.ZERO))
                    .bonusRegisteredPlanContributions(request.findBonusRegisteredPlanContributionsNotDeducted()
                            .map(bonusRegisteredPlanContributions::minus)
                            .orElse(Money.ZERO))
                    .build();
        }

        /**
         * These with each line the request leaves out, F2, then U1, then F, then F3, taken whole from {@code directed}
         * where the cash {@code bears} it with all those taken before, else none and the next tried.
         */
        Directed withLeftOut(PayPeriodRequest request, Directed directed, Predicate<Directed> bears) {
            Directed taken = this;
            if (request.findSupportPaymentsNotDeducted().isEmpty()) {
                taken = taken.orWith(
                        taken.toBuilder()
                                .supportPayments(directed.supportPayments)
                                .build(),
                        bears);
            }
            if (request.findUnionDuesNotDeducted().isEmpty()) {
                taken = taken.orWith(
                        taken.toBuilder().unionDues(directed.unionDues).build(), bears);
            }
            if (request.findRegisteredPlanContributionsNotDeducted().isEmpty()) {
                taken = taken.orWith(
                        taken.toBuilder()
                                .registeredPlanContributions(directed.registeredPlanContributions)
                                .build(),
                        bears);
            }
            if (request.findBonusRegisteredPlanContributionsNotDeducted().isEmpty()) {
                taken = taken.orWith(
                        taken.toBuilder()
                                .bonusRegisteredPlanContributions(directed.bonusRegisteredPlanContributions)
                                .build(),
                        bears);
            }
            return taken;
        }

        private Directed orWith(Directed more, Predicate<Directed> bears) {
            return more.equals(this) || !bears.test(more) ? this : more;
        }

        Money registeredPlanContributionsWithEmployerPaid() {
            return registeredPlanContributions.plus(employerPaid);
        }

        Money bonusRegisteredPlanContributionsWithEmployerPaid() {
            return bonusRegisteredPlanContributions.plus(bonusEmployerPaid);
        }

        /** The withholding's basis with these deducted (Income Tax Regulations s. 100(3)(b) to (d)). */
        PayTaxBasis on(PayTaxBasis basis) {
            return basis.toBuilder()
                    .registeredPlanContributions(registeredPlanContributionsWithEmployerPaid())
                    .supportPayments(supportPayments)
                    .unionDues(unionDues)
                    .nonPeriodic(basis.nonPeriodic().toBuilder()
                            .registeredPlanContributions(bonusRegisteredPlanContributionsWithEmployerPaid())
                            .build())
                    .build();
        }
    }

    /**
     * A pay's source deductions after its tax: its contributions at the base and first additional rates (T4127's C),
     * its second additional (C2) and its EI premiums, each with the regular pay's part, the rest the bonus's.
     */
    @Builder(toBuilder = true)
    private record Sources(
            Money contributions,
            Money regular,
            Money secondAdditional,
            Money regularSecond,
            Money eiPremiums,
            Money regularEi) {

        /**
         * The lines the request states deducted, each its amount less what it states not deducted (at most the
         * amount); those left out nil.
         */
        Sources stated(PayPeriodRequest request) {
            return deducting(
                    request.findCppNotDeducted().map(this::lessCpp).orElse(Money.ZERO),
                    request.findSecondAdditionalCppNotDeducted()
                            .map(n -> secondAdditional.minus(n.min(secondAdditional)))
                            .orElse(Money.ZERO),
                    request.findEiPremiumsNotDeducted()
                            .map(n -> eiPremiums.minus(n.min(eiPremiums)))
                            .orElse(Money.ZERO));
        }

        /** These less what {@code pay} didn't deduct of each, the regular pay's part first. */
        Sources less(PayPeriodDeductions pay) {
            return deducting(
                    contributions.minus(pay.cppNotDeducted()),
                    secondAdditional.minus(pay.secondAdditionalCppNotDeducted()),
                    eiPremiums.minus(pay.eiPremiumsNotDeducted()));
        }

        private Money lessCpp(Money notDeducted) {
            return contributions.minus(notDeducted.min(contributions));
        }

        /**
         * These with each line the request leaves out, C, then C2, then EI, taken whole from {@code whole} where the
         * cash {@code bears} it with all those taken before, else none and the next tried.
         */
        Sources withLeftOut(PayPeriodRequest request, Sources whole, Predicate<Sources> bears) {
            Sources taken = this;
            if (request.findCppNotDeducted().isEmpty()) {
                taken = taken.orWith(
                        whole.deducting(whole.contributions, taken.secondAdditional, taken.eiPremiums), bears);
            }
            if (request.findSecondAdditionalCppNotDeducted().isEmpty()) {
                taken = taken.orWith(
                        whole.deducting(taken.contributions, whole.secondAdditional, taken.eiPremiums), bears);
            }
            if (request.findEiPremiumsNotDeducted().isEmpty()) {
                taken = taken.orWith(
                        whole.deducting(taken.contributions, taken.secondAdditional, whole.eiPremiums), bears);
            }
            return taken;
        }

        private Sources orWith(Sources more, Predicate<Sources> bears) {
            return more.equals(this) || !bears.test(more) ? this : more;
        }

        /** The lines the request states not deducted past the pay's own, each on its field. */
        List<ValidationError> statedPast(PayPeriodRequest request) {
            var past = new ArrayList<ValidationError>();
            if (request.findCppNotDeducted()
                    .filter(n -> n.isGreaterThan(contributions))
                    .isPresent()) {
                past.add(
                        ValidationError.of("cppNotDeducted", "is more than the pay's contributions, " + contributions));
            }
            if (request.findSecondAdditionalCppNotDeducted()
                    .filter(n -> n.isGreaterThan(secondAdditional))
                    .isPresent()) {
                past.add(ValidationError.of(
                        "secondAdditionalCppNotDeducted",
                        "is more than the pay's second additional contributions, " + secondAdditional));
            }
            if (request.findEiPremiumsNotDeducted()
                    .filter(n -> n.isGreaterThan(eiPremiums))
                    .isPresent()) {
                past.add(ValidationError.of("eiPremiumsNotDeducted", "is more than the pay's premiums, " + eiPremiums));
            }
            return past;
        }

        /** These amounts deducted of each line, the regular pay's part first, as it takes the year's room first. */
        private Sources deducting(Money c, Money c2, Money e) {
            return builder()
                    .contributions(c)
                    .regular(regular.min(c))
                    .secondAdditional(c2)
                    .regularSecond(regularSecond.min(c2))
                    .eiPremiums(e)
                    .regularEi(regularEi.min(e))
                    .build();
        }

        Money total() {
            return contributions.plus(secondAdditional).plus(eiPremiums);
        }

        Money bonusContributions() {
            return contributions.minus(regular);
        }

        Money bonusEiPremiums() {
            return eiPremiums.minus(regularEi);
        }

        /**
         * The withholding's basis with these deducted: F5A and F5B on the CPP, and T4127's bonus-term floor ("cannot be
         * negative after deducting CPP and EI") on the bonus's own CPP and EI.
         */
        PayTaxBasis on(
                PayTaxBasis basis,
                Money remuneration,
                Money bonus,
                Rate firstAdditionalRate,
                Rate cppRate,
                Money recoveredEnhanced) {
            var enhanced = Enhancement.of(this, remuneration, bonus, firstAdditionalRate, cppRate)
                    .on(basis, recoveredEnhanced);
            return enhanced.toBuilder()
                    .nonPeriodic(enhanced.nonPeriodic().toBuilder()
                            .cppAndEi(bonusContributions()
                                    .plus(secondAdditional.minus(regularSecond))
                                    .plus(bonusEiPremiums()))
                            .build())
                    .build();
        }
    }

    /**
     * The enhanced CPP of what's deducted: F5 split between the regular pay (F5A) and the bonus (F5B) by their shares
     * of the pay, each to the cent as a contribution for the pay period is (T4127, Rounding procedures; its bonus
     * example's F5, F5A and F5B), and what CPP Regulations ss. 5 and 5.1 deduct from each payment, the regular pay's
     * first: Income Tax Regulations s. 100(3)(e)'s amount deductible under ITA s. 60(e.1); {@code bonusAlone}, the pay
     * a bonus with no regular pay (T4127's I nil).
     */
    @Builder
    private record Enhancement(
            Money regular, Money bonus, Money prescribedOnRegular, Money prescribedOnBonus, boolean bonusAlone) {

        static Enhancement of(
                Sources deducted, Money remuneration, Money bonusPaid, Rate firstAdditionalRate, Rate cppRate) {
            Money enhanced = deducted.contributions()
                    .toWorking()
                    .times(firstAdditionalRate)
                    .dividedBy(cppRate)
                    .plus(deducted.secondAdditional().toWorking())
                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            Money total = remuneration.plus(bonusPaid);
            return builder()
                    .regular(
                            bonusPaid.isPositive()
                                    ? enhanced.proRata(remuneration, total)
                                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                                    : enhanced)
                    .bonus(
                            bonusPaid.isPositive()
                                    ? enhanced.proRata(bonusPaid, total).toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                                    : Money.ZERO)
                    .prescribedOnRegular(
                            enhanced(deducted.regular(), deducted.regularSecond(), firstAdditionalRate, cppRate))
                    .prescribedOnBonus(enhanced(
                            deducted.contributions().minus(deducted.regular()),
                            deducted.secondAdditional().minus(deducted.regularSecond()),
                            firstAdditionalRate,
                            cppRate))
                    .bonusAlone(bonusPaid.isPositive() && remuneration.isZero())
                    .build();
        }

        /**
         * The withholding's basis with these deducted, and a recovery's enhanced part deducted from the payment too (s.
         * 100(3)(e)): with the regular pay's (a convention where there's a bonus), or, with no regular pay, with the
         * bonus's, the one payment it's deducted from, once; s. 106(1)'s later pay periods, this pay repeated, deduct what its
         * cash bore of the regular pay's, at most what the pay without its arrears requires (s. 100(3)(e): what the
         * employer "deducts"), and no recovery.
         */
        PayTaxBasis on(PayTaxBasis basis, Money recoveredEnhanced) {
            Money onRegular = bonusAlone ? Money.ZERO : recoveredEnhanced;
            Money onBonus = recoveredEnhanced.minus(onRegular);
            return basis.toBuilder()
                    .enhancedCpp(regular.plus(onRegular))
                    .prescribedEnhancedCpp(prescribedOnRegular.plus(onRegular))
                    .prescribedEnhancedCppWithoutArrears(
                            basis.prescribedEnhancedCppWithoutArrears().min(prescribedOnRegular))
                    .nonPeriodic(basis.nonPeriodic().toBuilder()
                            .enhancedCpp(bonus.plus(onBonus))
                            .prescribedEnhancedCpp(prescribedOnBonus.plus(onBonus))
                            .build())
                    .build();
        }
    }

    /**
     * A bonus's pay period's regular remuneration paid on another day, as its tax reads it: insurable but for its
     * benefits, and its enhanced CPP without its arrears, for s. 106(1)'s later pay periods, the given F5A where it had none.
     */
    private static PayTaxBasis.PeriodRegular periodRegular(
            PayPeriodRequest.RegularRemuneration regular, boolean eiExempt, Money enhancedWithoutArrears) {
        return PayTaxBasis.PeriodRegular.builder()
                .grossPay(regular.remuneration())
                .arrears(regular.getArrears())
                .insurablePay(eiExempt ? Money.ZERO : regular.getGrossPay().plus(regular.getArrears()))
                .registeredPlanContributions(regular.getRegisteredPlanContributions())
                .supportPayments(regular.getSupportPayments())
                .unionDues(regular.getUnionDues())
                .enhancedCpp(regular.getEnhancedCpp())
                .enhancedCppWithoutArrears(
                        regular.getArrears().isZero() ? regular.getEnhancedCpp() : enhancedWithoutArrears)
                .build();
    }

    /** The base and first additional CPP deducted from the year's earlier bonuses: as given, else at the rates. */
    private static Money earlierBonusesCpp(PayPeriodRequest.YearToDate toDate, Rate cppRate) {
        return toDate.findBonusesCpp()
                .orElseGet(() -> toDate.getBonuses().times(cppRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }

    /** The EI premiums deducted from the year's earlier bonuses: as given, else at the rate. */
    private static Money earlierBonusesEi(PayPeriodRequest.YearToDate toDate, Rate eiRate) {
        return toDate.findBonusesEiPremiums()
                .orElseGet(() -> toDate.getBonuses().times(eiRate).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
    }

    /**
     * The pay's CPP terms. The pay period's share of the basic exemption by its frequency, to the cent below (CPP
     * Regulations s. 5(5)(a); T4127 Table 6.1), or for an employee ordinarily paid at none, s. 5(5)(c)'s on the days
     * given, unrounded ("the product"); a payment not made on a pay day isn't ordinary remuneration (s. 3), so takes
     * none: s. 5(3)'s rate on all of it. In a year of 27 bi-weekly or 53 weekly pays the period adds the share's excess
     * over the year's exemption ÷ 27 or 53, at the rates, to the cent (s. 5(6)), of s. 5(5)'s "applicable" share,
     * (a)'s.
     *
     * @param earlierOrdinary the ordinary remuneration of the payments made earlier the same pay day: s. 5(2)'s A is
     *     "the qualifying payment of remuneration for the pay period" and B the period's one share, so the period is
     *     worked as a whole
     */
    private static PayPeriodCpp payPeriodCpp(
            PayPeriodRequest request,
            Money earlierOrdinary,
            int pays,
            ContributionTables.Cpp cpp,
            Money cppLeft,
            Factor pm) {
        var rates = cpp.getEmployeeRates();
        Rate cppRate = rates.getBaseRate().plus(rates.getFirstAdditionalRate());
        WorkingMoney ympe = cpp.getYmpe().toWorking().times(pm);
        int ordinary = request.getFrequency().getPaymentsPerYear();
        var days = request.findDaysInPayPeriod();
        WorkingMoney period = days.map(d -> otherCaseShare(cpp.getBasicExemption(), d))
                .orElseGet(() -> share(cpp.getBasicExemption(), ordinary).toWorking());
        WorkingMoney share = request.isNotOnPayDay() ? WorkingMoney.ZERO : period;
        Money extra =
                !request.isPaidWeeklyOrBiweekly() || pays == ordinary || request.isNotOnPayDay() || days.isPresent()
                        ? Money.ZERO
                        : period.minus(share(cpp.getBasicExemption(), pays).toWorking())
                                .times(cppRate)
                                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        var toDate = request.getYearToDate();
        Rate secondRate = rates.getSecondAdditionalRate();
        return PayPeriodCpp.builder()
                .contributes(true)
                .noneQualifies(request.isNotOnPayDay())
                .exemption(period)
                .share(share)
                .earlierOrdinary(earlierOrdinary)
                .extra(extra)
                .rate(cppRate)
                .cppLeft(cppLeft)
                // C2's (i), the year's maximum × PM/12 less D2, to the cent below (s. 5.1(3)).
                .secondLeft(cpp.getYampe()
                        .minus(cpp.getYmpe())
                        .toWorking()
                        .times(secondRate)
                        .times(pm)
                        .minus(toDate.getSecondAdditionalCpp().toWorking())
                        .toMoney(Precision.CENTS, RoundingMode.FLOOR))
                .pensionableToDate(toDate.getPensionableEarnings())
                .counted(toDate.getPensionableEarnings().toWorking().max(ympe))
                .secondRate(secondRate)
                .build();
    }

    /**
     * A pay's CPP terms (payPeriodCpp), {@code NONE} where it contributes nothing.
     *
     * @param noneQualifies whether none of the payment is ordinary remuneration (a payment off a pay day), so that all
     *     of it is s. 5(3)'s portion
     * @param exemption "the employee's basic exemption for the pay period" (s. 5(5)), the figure s. 5(7) holds a
     *     payment against
     * @param share the pay period's share of the basic exemption, with s. 5(6)'s {@code extra} contribution
     * @param earlierOrdinary the ordinary remuneration paid earlier in the pay period
     * @param rate the base and first additional rates together
     * @param cppLeft what's left of C's maximum for the year (C's (i))
     * @param secondLeft what's left of C2's maximum for the year (C2's (i))
     * @param counted the year's pensionable earnings C2 is past (T4127's W): the YMPE × PM/12, or what's been counted
     *     past it
     */
    @Builder(toBuilder = true)
    private record PayPeriodCpp(
            boolean contributes,
            boolean noneQualifies,
            WorkingMoney exemption,
            WorkingMoney share,
            Money earlierOrdinary,
            Money extra,
            Rate rate,
            Money cppLeft,
            Money secondLeft,
            Money pensionableToDate,
            WorkingMoney counted,
            Rate secondRate) {

        static final PayPeriodCpp NONE = builder()
                .contributes(false)
                .noneQualifies(false)
                .exemption(WorkingMoney.ZERO)
                .share(WorkingMoney.ZERO)
                .earlierOrdinary(Money.ZERO)
                .extra(Money.ZERO)
                .rate(Rate.ZERO)
                .cppLeft(Money.ZERO)
                .secondLeft(Money.ZERO)
                .pensionableToDate(Money.ZERO)
                .counted(WorkingMoney.ZERO)
                .secondRate(Rate.ZERO)
                .build();

        /**
         * CPP Regulations ss. 5 and 5.1: the contributions on a payment's ordinary remuneration and the rest of it
         * (arrears, a lapse's benefit and a bonus, s. 5(3)'s one portion that isn't a qualifying payment). C: s. 5(2)
         * and (6) on the pay period's ordinary remuneration to date less what they gave on the earlier payments', and
         * the portion (no share, s. 5(3)) to the cent apart, where T4127 rounds their sum once, so a pay under its
         * share leaves the portion's whole; a payment off a pay day is no ordinary remuneration, so all of it is (3)'s
         * one portion, one product to the cent; at least a cent on a payment that itself exceeds the pay period's basic
         * exemption (s. 5(7): "a payment ... exceeds the amount of the employee's basic exemption for the pay period",
         * (5)'s figure whole, whatever an earlier payment of the period was), at most what's left of the year's maximum
         * (s. 5(8)). C2: on the year's pensionable earnings past {@code counted}, at most what's left of its maximum
         * (s. 5.1(3)).
         */
        CppContributions on(Money ordinary, Money notOrdinary) {
            if (!contributes) {
                return CppContributions.NONE;
            }
            Money paid = ordinary.plus(notOrdinary);
            Money contribution = noneQualifies
                    ? notQualifying(paid)
                    : periodContribution(earlierOrdinary.plus(ordinary))
                            .minus(periodContribution(earlierOrdinary))
                            .plus(notQualifying(notOrdinary));
            return CppContributions.builder()
                    .cpp(cppLeft.min(atLeastCent(contribution, paid.toWorking().isGreaterThan(exemption)))
                            .atLeastZero())
                    .secondAdditional(secondLeft
                            .toWorking()
                            .min(pensionableToDate
                                    .plus(paid)
                                    .toWorking()
                                    .minus(counted)
                                    .times(secondRate))
                            .atLeastZero()
                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .build();
        }

        private Money periodContribution(Money ordinary) {
            return qualifyingContribution(ordinary, share, rate, extra);
        }

        /** s. 5(3): the portion of a payment that isn't a qualifying payment, at the rate, to the cent. */
        private Money notQualifying(Money portion) {
            return portion.isZero() ? Money.ZERO : portion.times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        }
    }

    /**
     * A payment's CPP contributions: at the base and first additional rates (T4127's C), and the second additional
     * (C2).
     */
    @Builder(toBuilder = true)
    private record CppContributions(Money cpp, Money secondAdditional) {

        static final CppContributions NONE =
                builder().cpp(Money.ZERO).secondAdditional(Money.ZERO).build();

        /** The enhanced CPP of these (ITA s. 60(e.1)). */
        Money enhanced(Rate firstAdditionalRate, Rate cppRate) {
            return DefaultPayPeriodCalculator.enhanced(cpp, secondAdditional, firstAdditionalRate, cppRate);
        }
    }

    /**
     * The first additional share of contributions at the base and first additional rates, to the cent, with the second
     * additional: the enhanced CPP (ITA s. 60(e.1)).
     */
    private static Money enhanced(Money contributions, Money second, Rate firstAdditionalRate, Rate cppRate) {
        return contributions
                .toWorking()
                .times(firstAdditionalRate)
                .dividedBy(cppRate)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                .plus(second);
    }

    /**
     * CPP Regulations s. 5(2) with (6): (A − B) × rate to the cent, negative where the ordinary remuneration is under
     * its share, plus s. 5(6)'s {@code extra}; nil where the sum is below nil. (2) is "subject to" (6), so its figure
     * isn't the amount deducted until (6)'s is added, and (6) adds "for each pay period", not only to a pay over its
     * share.
     */
    static Money qualifyingContribution(Money ordinary, WorkingMoney exemption, Rate rate, Money extra) {
        return toTheCentTiesHigher(ordinary.toWorking().minus(exemption).times(rate))
                .plus(extra)
                .atLeastZero();
    }

    /**
     * CPP Regulations s. 5(2)'s rounding: to the nearest cent, a tie "to the higher of them", so toward nil for a
     * negative figure.
     */
    static Money toTheCentTiesHigher(WorkingMoney figure) {
        return figure.toMoney(Precision.CENTS, figure.signum() < 0 ? RoundingMode.HALF_DOWN : RoundingMode.HALF_UP);
    }

    private static Money share(Money basicExemption, int pays) {
        return basicExemption.toWorking().dividedBy(pays).toMoney(Precision.CENTS, RoundingMode.DOWN);
    }

    /**
     * CPP Regulations s. 5(5)(c): "the greater of (i) the product obtained when $3,500 [the basic exemption, CPP Act s.
     * 19] is multiplied by the fraction that the number of days in the period is of 365, and (ii) $67.30", (a)(iii)'s
     * weekly share. The product is unrounded: only s. 5(2)'s contribution is rounded.
     */
    private static WorkingMoney otherCaseShare(Money basicExemption, int days) {
        return basicExemption
                .toWorking()
                .proRata(days, 365)
                .max(share(basicExemption, 52).toWorking());
    }

    /**
     * SOR/97-33 s. 3(3)-(5): the premium on insurable earnings, at least a cent on any, at most what's left of the
     * year's maximum.
     */
    private static Money premiumOn(Money insurable, Money left, Rate rate) {
        return left.min(atLeastCent(
                        insurable.times(rate).toMoney(Precision.CENTS, RoundingMode.HALF_UP), insurable.isPositive()))
                .atLeastZero();
    }

    private static Money atLeastCent(Money deduction, boolean applies) {
        return applies ? deduction.max(Money.CENT) : deduction;
    }

    /**
     * The base contribution within contributions at the base and first additional rates (T4127's C × 0.0495/0.0595), to
     * the cent as a contribution for the pay period is (its rounding procedures; K2 in its bonus example).
     */
    private static Money baseShare(Money contributions, Rate baseRate, Rate cppRate) {
        return contributions
                .toWorking()
                .times(baseRate)
                .dividedBy(cppRate)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(
                year,
                y -> tables.cpp()
                        .used(y)
                        .plus(tables.ei().used(y))
                        .plus(incomeTax.tablesUsed(y))
                        .plus(incomeTax.lowIncomeTablesUsed()));
    }
}
