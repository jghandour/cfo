package com.jagsits.financial.planning.corporation.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.hst.HstRequest;
import com.jagsits.financial.planning.business.BusinessHstRequests;
import com.jagsits.financial.planning.business.HstMethod;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's HST requests (planning.business.BusinessHstRequests) on its taxation years
 * (Corporation.taxYearEndingIn), with its associates' supplies, for the projection and for Fill from plan (the
 * projection's HstMethod.Quick adds last year's revenue and the years the election was tested on, which Fill from plan
 * doesn't).
 */
public final class HstRequests {

    private static final int QUARTERS = 4;

    private HstRequests() {}

    /**
     * An associated corporation paired with its own last fiscal year ending in the registrant's threshold period
     * (Streamlined Accounting (GST/HST) Regulations s. 2(3)(b), ETA s. 249(1)(b)).
     */
    @Builder(toBuilder = true)
    public record AssociateYear(Corporation corporation, TaxYear lastFiscalYear) {
        public AssociateYear {
            requireNonNull(corporation);
            requireNonNull(lastFiscalYear);
        }
    }

    /** Its fiscal year ending in {@code year} (Corporation.taxYearEndingIn), its business earning the whole of it. */
    public static Optional<HstRequest> of(Corporation corporation, Year year, Market market) {
        return whole(corporation, corporation.taxYearEndingIn(year), market);
    }

    private static Optional<HstRequest> whole(Corporation corporation, TaxYear period, Market market) {
        return BusinessHstRequests.whole(
                corporation, corporation.getProvince(), period, yearBefore(corporation, period), market);
    }

    /** Its fiscal year's, as the projection works it (BusinessHstRequests.ofFiscalYear). */
    public static Optional<HstRequest> ofFiscalYear(
            Corporation corporation, TaxYear taxYear, LocalDate closes, Market market) {
        return BusinessHstRequests.ofFiscalYear(
                corporation, corporation.getProvince(), taxYear, yearBefore(corporation, taxYear), closes, market);
    }

    /**
     * The associate's last fiscal year ending in {@code period}: shortened to {@code closes} when it closed inside
     * {@code period} (ITA s. 249(1)(a), ETA s. 123(1) "fiscal year"), empty when it closed before {@code period} began
     * or has no fiscal year ending in {@code period}.
     */
    public static Optional<TaxYear> lastFiscalYearPeriodEndingIn(
            Corporation associate, TaxYear period, @Nullable LocalDate closes) {
        if (closes != null && closes.isBefore(period.start())) {
            return Optional.empty();
        }
        if (closes != null && !closes.isAfter(period.end())) {
            var regular = associate.taxYearContaining(closes);
            return Optional.of(regular.toBuilder().end(closes).build());
        }
        var last = lastEndingIn(associate, period);
        return period.contains(last.end()) ? Optional.of(last) : Optional.empty();
    }

    /**
     * Its fiscal year (its taxation year, ETA s. 123(1) "fiscal year") before {@code taxYear}: the one that ended the
     * day before it began, from its year end (Corporation.taxYearEndingIn), so a closing's short year's is the full
     * year before it. {@code taxYear} begins the day after a year end: the projection's always do.
     */
    static TaxYear yearBefore(Corporation corporation, TaxYear taxYear) {
        return corporation.taxYearEndingIn(Year.from(taxYear.start().minusDays(1)));
    }

    /**
     * With its associates' supplies in their last fiscal year (Streamlined Accounting (GST/HST) Regulations s.
     * 2(3)(b)): those associated with it at last year's end, each charging HST, its sales last year and the tax on
     * them, its revenue with HST less its sales (each at its own province's rate). Those of s. 2(3)(b)'s D and E: the
     * plan's sales are taxable supplies without financial services or sales of real property or capital assets. For the
     * plan's request: each associate's full year.
     *
     * @param associates the corporations associated with it at the end of last year
     */
    public static HstRequest withAssociates(
            HstRequest request, List<Corporation> associates, Year year, Market market, HstCalculator calculator) {
        return withAssociates(
                request,
                associates.stream()
                        .flatMap(a -> of(a, year.minusYears(1), market).stream())
                        .toList(),
                calculator);
    }

    /**
     * withAssociates with each associate's last fiscal year as the projection works its own (ofFiscalYear), annualized
     * by {@code 365 / days} when that fiscal year is not 365 days (Streamlined Accounting (GST/HST) Regulations s.
     * 2(3)(b): {@code (D + E) × (365 / F)}; ETA s. 249(1)(b): {@code C × (365 / D)}).
     *
     * @param associates each corporation associated with it at the end of that associate's own last fiscal year ending
     *     in the threshold period, with that fiscal year
     */
    static HstRequest withAssociatesFiscalYears(
            HstRequest request,
            List<AssociateYear> associates,
            Market market,
            HstCalculator calculator,
            HstMethod.AssociateSupply extra) {
        var total = extra;
        for (var associate : associates) {
            var last = associate.lastFiscalYear();
            var req = ofFiscalYear(associate.corporation(), last, last.end(), market);
            if (req.isPresent()) {
                total = total.plus(BusinessHstRequests.asAssociate(req.get(), last, calculator));
            }
        }
        return BusinessHstRequests.withAssociates(request, total);
    }

    /** The associate's last fiscal year ending in {@code period} (Corporation.taxYearEndingIn). */
    private static TaxYear lastEndingIn(Corporation associate, TaxYear period) {
        var endingThen = associate.taxYearEndingIn(Year.from(period.end()));
        return endingThen.end().isAfter(period.end())
                ? associate.taxYearEndingIn(Year.from(period.end()).minusYears(1))
                : endingThen;
    }

    private static HstRequest withAssociates(HstRequest request, List<HstRequest> theirs, HstCalculator calculator) {
        if (theirs.isEmpty()) {
            return request;
        }
        Money supplies = Money.ZERO;
        Money tax = Money.ZERO;
        for (var their : theirs) {
            Money sales = their.getSales();
            supplies = supplies.plus(sales);
            tax = tax.plus(calculator.compare(their).quick().fiscalYearRevenue().minus(sales));
        }
        return request.toBuilder()
                .associatedSupplies(supplies)
                .associatedTax(tax)
                .build();
    }

    /**
     * Its fiscal year ending in {@code year}, dated for the page's returns, with the calendar years' sales by their
     * quarters as their months' fall (BusinessHstRequests.byQuarter), with its associates' (`withAssociates`), theirs
     * each year by their quarters alike: those associated with it at the beginning of the year's first quarter, the end
     * of last year (ETA s. 148(1)(a): an associate "at the beginning of the particular calendar quarter"; the
     * calculator takes them as associated throughout the quarters given). For the pages: the projection's own HST
     * doesn't read it.
     *
     * @param associates those associated with it at the end of last year
     */
    private static Optional<HstRequest> withCalendarQuarters(
            PageInputs inputs, Year year, List<Corporation> associates) {
        var corporation = inputs.corporation();
        var market = inputs.market();
        var calculator = inputs.calculator();
        var extraAssociates = inputs.extraAssociates();
        var extraCalendarQuarters = inputs.extraCalendarQuarters();
        return of(corporation, year, market).map(request -> {
            var calendarQuarters = new ArrayList<HstRequest.CalendarQuarter>();
            // The small supplier test's quarters are calendar quarters whatever the fiscal year (ETA s. 148(1)):
            // each calendar year's sales by its quarters.
            Stream.of(year.minusYears(2), year.minusYears(1), year).forEach(y -> {
                var own = requireNonNull(
                        whole(corporation, TaxYear.calendar(y), market).orElse(null));
                var ours = BusinessHstRequests.byQuarter(own, own.getSales());
                var theirs = associates.stream()
                        .flatMap(a -> whole(a, TaxYear.calendar(y), market).stream())
                        .map(their -> BusinessHstRequests.byQuarter(their, their.getSales()))
                        .toList();
                var extraQ = extraCalendarQuarters.apply(y);
                IntStream.range(0, QUARTERS).forEach(q -> {
                    Money corpAssoc = theirs.stream().map(t -> t.get(q)).collect(Money.summing());
                    Money extra = extraQ.size() == QUARTERS ? extraQ.get(q) : Money.ZERO;
                    calendarQuarters.add(HstRequest.CalendarQuarter.builder()
                            .taxableSupplies(ours.get(q))
                            .associatedSupplies(corpAssoc.plus(extra))
                            .build());
                });
            });
            return BusinessHstRequests.withAssociates(
                            withAssociates(request, associates, year, market, calculator), extraAssociates)
                    .toBuilder()
                    .fiscalYearStart(corporation.taxYearEndingIn(year).start())
                    .smallSupplier(HstRequest.SmallSupplierQuarters.builder()
                            .fromYear(year.minusYears(2))
                            .fromQuarter(1)
                            .quarters(calendarQuarters)
                            .build())
                    .build();
        });
    }

    /** Inputs to {@link #pageRequest(PageInputs)}. */
    @Builder(toBuilder = true)
    public record PageInputs(
            Corporation corporation,
            LocalDate startDate,
            Market market,
            List<Corporation> corporations,
            Associations associations,
            HstCalculator calculator,
            HstMethod.AssociateSupply extraAssociates,
            Function<Year, List<Money>> extraCalendarQuarters) {

        public static PageInputsBuilder builder() {
            return new PageInputsBuilder()
                    .extraAssociates(HstMethod.AssociateSupply.NONE)
                    .extraCalendarQuarters(_ -> List.of());
        }

        public PageInputs {
            requireNonNull(corporation);
            requireNonNull(startDate);
            requireNonNull(market);
            corporations = List.copyOf(corporations);
            requireNonNull(associations);
            requireNonNull(calculator);
            requireNonNull(extraAssociates);
            requireNonNull(extraCalendarQuarters);
        }
    }

    /**
     * Its business's HST year as the projection asks it for the plan's first year (HstRequests.withCalendarQuarters),
     * last year's revenue with HST left to this year's, with the calendar quarters of the two years before and this one
     * for the small supplier test and its associates' supplies; no sales for a corporation whose business charges none.
     * Those years are the plan's first and before it, whose association a run values at the opening
     * (Associations.valuedBy), as the prepared plan's does.
     */
    public static HstRequest pageRequest(
            Corporation corporation,
            LocalDate startDate,
            Market market,
            List<Corporation> corporations,
            Associations associations,
            HstCalculator calculator) {
        return pageRequest(PageInputs.builder()
                .corporation(corporation)
                .startDate(startDate)
                .market(market)
                .corporations(corporations)
                .associations(associations)
                .calculator(calculator)
                .build());
    }

    /** {@link #pageRequest} with associated sole proprietorships' supplies and calendar-quarter supplies. */
    public static HstRequest pageRequest(PageInputs inputs) {
        var corporation = inputs.corporation();
        var year = Year.from(inputs.startDate());
        var associates = inputs.associations()
                .associatesAtEndOf(corporation.getId(), corporation.taxYearEndingIn(year.minusYears(1)));
        return withCalendarQuarters(
                        inputs,
                        year,
                        inputs.corporations().stream()
                                .filter(c -> associates.contains(c.getId()))
                                .toList())
                .orElseGet(() -> BusinessHstRequests.withoutSales(corporation.getProvince()));
    }
}
