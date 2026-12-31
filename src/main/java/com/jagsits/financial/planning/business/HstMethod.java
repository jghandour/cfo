package com.jagsits.financial.planning.business;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.hst.HstComparison;
import com.jagsits.financial.hst.HstRequest;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.function.Supplier;
import lombok.Builder;
import org.jspecify.annotations.Nullable;
import org.springframework.util.function.SingletonSupplier;

/** How a business's HST method keeps part of what it collects, whoever carries it on. */
public sealed interface HstMethod {

    /**
     * Empty in the plan's first year, or after a year without HST business income: worked out from last year's and the
     * year before's requests.
     */
    Kept kept(Requests requests, @Nullable Carry carried);

    @Builder(toBuilder = true)
    public record Requests(HstRequest year, Supplier<HstRequest> lastYear, Supplier<HstRequest> yearBefore) {
        public Requests {
            requireNonNull(year);
            requireNonNull(lastYear);
            requireNonNull(yearBefore);
        }
    }

    /** Empty: worked out when asked. The election carries into the next year per s. 16(2). */
    @Builder(toBuilder = true)
    public record Carry(@Nullable Money revenue, @Nullable Money revenueBefore, boolean inEffectNextYear) {}

    @Builder(toBuilder = true)
    public record Regular() implements HstMethod {
        @Override
        public Kept kept(Requests requests, @Nullable Carry carried) {
            return Kept.NONE.toBuilder()
                    .carry(Carry.builder()
                            .revenueBefore(carried == null ? null : carried.revenue())
                            .inEffectNextYear(false)
                            .build())
                    .build();
        }
    }

    /**
     * What the calculator keeps for the year. The plan's election (its method last year the quick method,
     * BusinessHstRequests) is asked with the threshold periods it was tested on: in the plan's first year, the year
     * before last, last year's threshold period (its first year's, the default of the four-quarter periods s. 15(3)(a)
     * lets it choose, or one it was in effect, s. 15(3)(b); the plan knows no earlier), a year of 365 days as the
     * plan's yearly figures are; after it, none, last year's answer having carried it (the calculator's
     * inEffectNextYear). Where it isn't in effect, it's made again while the plan stays on the quick method, taking
     * effect on the year's first day (no day given), its threshold period either four quarters ending in the last two
     * fiscal quarters before it (Streamlined Accounting (GST/HST) Regulations s. 15(3)(a)): the five quarters before
     * the year, each year's revenue by its quarters as its months' sales fall (BusinessHstRequests.byQuarter).
     */
    @Builder(toBuilder = true)
    public record Quick(HstCalculator calculator) implements HstMethod {
        private static final int QUARTERS = 4;

        public Quick {
            requireNonNull(calculator);
        }

        @Override
        public Kept kept(Requests requests, @Nullable Carry carried) {
            Money carriedLast = carried == null ? null : carried.revenue();
            Money carriedBefore = carried == null ? null : carried.revenueBefore();
            Money last = carriedLast != null
                    ? carriedLast
                    : lastFiscalYearRevenue(requests.lastYear().get());
            var before = SingletonSupplier.of(() -> carriedBefore != null
                    ? carriedBefore
                    : lastFiscalYearRevenue(requests.yearBefore().get()));
            var year = requests.year().toBuilder().priorRevenue(last).build();
            boolean elected =
                    year.findQuickElectionDay().isPresent() && (carried == null || carried.inEffectNextYear());
            HstComparison comparison = null;
            if (elected) {
                HstRequest electedYear = year;
                if (carried == null) {
                    var periods = new ArrayList<>(year.getElectionThresholdPeriods());
                    periods.add(HstRequest.ThresholdPeriod.builder()
                            .revenue(before.obtain())
                            .build());
                    electedYear =
                            year.toBuilder().electionThresholdPeriods(periods).build();
                }
                comparison = calculator.compare(electedYear);
            }
            if (comparison == null || !comparison.quick().eligible()) {
                comparison = calculator.compare(madeAgain(
                        year,
                        last,
                        requests.lastYear().get(),
                        before.obtain(),
                        requests.yearBefore().get()));
            }
            var quick = comparison.quick();
            var carry = Carry.builder()
                    .revenue(quick.fiscalYearRevenue())
                    .revenueBefore(last)
                    .inEffectNextYear(quick.inEffectNextYear())
                    .build();
            Money quickRemitted = quick.eligible()
                    ? quick.totalTaxAndAdjustments().minus(quick.totalCreditsAndAdjustments())
                    : Money.ZERO;
            Money quickCollected = quick.eligible() ? quick.kept().plus(quickRemitted) : Money.ZERO;
            return Kept.builder()
                    .kept(quick.eligible() ? quick.keptAfterForgoneCredits() : Money.ZERO)
                    .beforeStart(Money.ZERO)
                    .collected(comparison.regular().collected())
                    .quickCollected(quickCollected)
                    .quickRemitted(quickRemitted)
                    .forgoneInputTaxCredits(quick.eligible() ? quick.forgoneInputTaxCredits() : Money.ZERO)
                    .ineligible(!quick.eligible())
                    .tables(comparison.engine().tablesUsed())
                    .carry(carry)
                    .build();
        }

        /**
         * The five quarters before the year: the year before's last, then last year's, each year's as its months fall.
         */
        private static HstRequest madeAgain(
                HstRequest year, Money last, HstRequest lastYear, Money before, HstRequest yearBefore) {
            var priorQuarters = new ArrayList<>(year.getPriorQuarterRevenue());
            priorQuarters.add(BusinessHstRequests.byQuarter(yearBefore, before).get(QUARTERS - 1));
            priorQuarters.addAll(BusinessHstRequests.byQuarter(lastYear, last));
            return year.toBuilder()
                    .quickElectionDay(null)
                    .priorQuarterRevenue(priorQuarters)
                    .build();
        }

        private Money lastFiscalYearRevenue(HstRequest year) {
            return calculator.compare(year).quick().fiscalYearRevenue();
        }
    }

    /**
     * Associated businesses' supplies and tax in their last fiscal year (Streamlined Accounting (GST/HST) Regulations
     * s. 2(3)(b)), passed across corporate and proprietorship boundaries by {@code planning.projection}.
     */
    @Builder(toBuilder = true)
    public record AssociateSupply(Money supplies, Money tax) {
        public static final AssociateSupply NONE =
                AssociateSupply.builder().supplies(Money.ZERO).tax(Money.ZERO).build();

        public AssociateSupply {
            requireNonNull(supplies);
            requireNonNull(tax);
        }

        public boolean isZero() {
            return supplies.isZero() && tax.isZero();
        }

        public AssociateSupply plus(AssociateSupply other) {
            return other.isZero()
                    ? this
                    : AssociateSupply.builder()
                            .supplies(supplies.plus(other.supplies))
                            .tax(tax.plus(other.tax))
                            .build();
        }
    }

    /**
     * The HST the quick method keeps in a year.
     *
     * @param kept                   the plan's part, from its start (net of forgone ITCs)
     * @param beforeStart            the rest of the fiscal year's, kept before the plan's start
     * @param collected              all HST collected on the fiscal year's sales (T2125 line 3B/3I)
     * @param quickCollected         HST collected on quick-method eligible sales (T2125 line 3D/3K)
     * @param quickRemitted          HST remitted for quick-method periods (T2125 line 3E/3L; quickCollected -
     *                               quickRemitted = quick.kept, ITA s. 12(1)(x))
     * @param forgoneInputTaxCredits non-recoverable HST on taxable operating costs under the quick method (deductible
     *                               on T2125 line 9270)
     * @param carry                  empty for a year without HST business income
     */
    @Builder(toBuilder = true)
    public record Kept(
            Money kept,
            Money beforeStart,
            Money collected,
            Money quickCollected,
            Money quickRemitted,
            Money forgoneInputTaxCredits,
            boolean ineligible,
            TablesUsed tables,
            @Nullable Carry carry) {
        public static final Kept NONE = Kept.builder()
                .kept(Money.ZERO)
                .beforeStart(Money.ZERO)
                .collected(Money.ZERO)
                .quickCollected(Money.ZERO)
                .quickRemitted(Money.ZERO)
                .forgoneInputTaxCredits(Money.ZERO)
                .ineligible(false)
                .tables(TablesUsed.NONE)
                .build();

        public Kept {
            requireNonNull(kept);
            requireNonNull(beforeStart);
            requireNonNull(collected);
            requireNonNull(quickCollected);
            requireNonNull(quickRemitted);
            requireNonNull(forgoneInputTaxCredits);
            requireNonNull(tables);
        }

        /** The fiscal year's kept split at the plan's start: {@code share} of it the plan's, the rest before. */
        public Kept fromStart(Rate share) {
            Money fromStart = kept.times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            return toBuilder()
                    .kept(fromStart)
                    .beforeStart(kept.minus(fromStart))
                    .build();
        }
    }
}
