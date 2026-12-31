package com.jagsits.financial.planning.corporation.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.solver.FixedPoint;
import com.jagsits.financial.common.solver.Solved;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.planning.corporation.model.Corporation;
import java.time.LocalDate;
import java.time.Year;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A cohort's rounds: the taxation years of corporations ending together, run again until each one's tax payments,
 * pay-ups, loans' flows, trusts' payouts and balance sheet agree with its return (FixedPoint). A member's own year is
 * read from its open year; what it reads of another corporation (a payer, a borrower, an associate) from {@link
 * Counterparties}.
 */
@RequiredArgsConstructor
final class CohortRounds {
    private static final int ROUNDS = 100;

    private final Year y;
    /** The cohort, in the plan's order. */
    private final List<Corporation> corporations;
    /** The cohort, payers first. */
    private final List<Corporation> order;

    private final Map<CorporationId, OpenCorporateYear> open;
    private final Counterparties counterparties;
    /** A year past the plan's end that a wind-up ends: the run stops before that day; none in the plan. */
    private final @Nullable LocalDate endsOn;
    /** Those associated last year and not this year, their own year-end capital grinding their limit. */
    private final Set<CorporationId> ownCapital;

    private final Context context;

    /** What the rounds ask of the simulation running them. */
    interface Context {
        /** The year's request and the calculator's answer, with the cohort's runs as they stand. */
        Computed computed(Year y, Map<CorporationId, OpenCorporateYear> open, Counterparties counterparties);

        /** What the trusts pay the cohort of the dividends its runs paid them; how far it moved. */
        Money receiveTrustPayouts(
                List<Corporation> order, Map<CorporationId, OpenCorporateYear> open, Counterparties counterparties);

        /** It and those it's associated with in the year. */
        Set<CorporationId> withAssociates(CorporationId id, Year y);

        /** Those whose losses carried back can move what one of these owes at the year's end. */
        Set<CorporationId> reaching(Set<CorporationId> sheets);

        /** Whether the household's draws on it take eligible dividends out of its GRIP. */
        boolean drawsOnGrip(CorporationId id, Year y);

        /**
         * What its returns reassessed since its last close, for a payer's year closed since on another day (s.
         * 186(1)(b)), owe with the balance of the year closing; nil where every year ends December 31.
         */
        Money reassessedAcrossOwing(CorporationId id);

        /**
         * A holder whose return filed on a payer's figures across year ends was reassessed when that payer's year was
         * reworked (superficial loss): recorded so it is taken with its next close.
         */
        void holderReassessedAcross(CorporationId holderId, TaxYear holderTaxYear, CorporationState.ByPayers change);

        /**
         * {@code id}'s return for {@code taxYear} was reopened from a reworked return already incorporating
         * cross-year-end adjustments: drop any pending closing-pool delta for that taxation year so it isn't
         * double-applied at the next close.
         */
        void reopenedAcross(CorporationId id, TaxYear taxYear);

        /**
         * Corporations that already closed on a wind-up in an earlier cohort: their closing return with {@code windUp}
         * intact, so a parent or holder closing in a later cohort can read the cost of shares distributed in kind
         * (s. 88(1)(c), s. 69(5)(b)).
         */
        Map<CorporationId, CorporateTax> closedWindUps();

        CorporationState state(CorporationId id);

        InterCorporateLoanBook loanBook();

        CorporateReworks reworks();

        OwnershipGraph graph();
    }

    /**
     * The rounds run: the payouts of the dividends to trusts known as the year opens (the class and pool dividends its
     * runs already pay) in the first round's key, so a year with nothing else to wait for agrees in its first round;
     * then each round until none moves anything.
     */
    Solved<Computed> run() {
        context.receiveTrustPayouts(order, open, counterparties);
        return FixedPoint.run(context.computed(y, open, counterparties), ROUNDS, this::round);
    }

    private FixedPoint.Round<Computed> round(Computed computed) {
        var loanBook = context.loanBook();
        var reworks = context.reworks();
        Money changed = Money.ZERO;
        var closingYears = new LinkedHashMap<CorporationId, TaxYear>(corporations.size());
        for (var c : corporations) {
            closingYears.put(c.getId(), member(c.getId()).taxYear());
        }
        loanBook.reconcile(y, closingYears, counterparties, endsOn);
        for (var c : corporations) {
            changed = changed.max(member(c.getId())
                    .receiveLoanFlows(
                            loanBook.flowsFor(
                                    c.getId(), member(c.getId()).inputs().taxYear()),
                            loanBook.closingOwedByBorrower(c.getId())));
        }
        changed = changed.max(context.receiveTrustPayouts(order, open, counterparties));
        var taxes = computed.response().corporations();
        // Its taxable capital for this year as well as last year's tells whether it may pay quarterly (s. 157(1.2)(b):
        // "for the taxation year, or for the preceding taxation year"), so a year that doesn't on last year's is asked
        // again on this year's.
        // Only one that deducts under s. 125 this year or last can be a small-CCPC ((1.2)(c)); one that doesn't still
        // has its sheet settled where an associate deducts, its year-end capital in that associate's total (s.
        // 157(1.4)(b)).
        var sheets = new HashSet<CorporationId>();
        for (var c : order) {
            var id = c.getId();
            if (ownCapital.contains(id)) {
                sheets.add(id);
            } else if (!getRequired(taxes, id).payments().qualifiesForQuarterly()) {
                for (var m : context.withAssociates(id, y)) {
                    if (counterparties.deductsSmallBusiness(m, taxes)) {
                        sheets.add(id);
                        break;
                    }
                }
            }
        }
        boolean anyLoss = false;
        if (!sheets.isEmpty()) {
            for (var tax : taxes.values()) {
                if (CorporateReworks.hasLoss(tax)) {
                    anyLoss = true;
                    break;
                }
            }
        }
        var carryBackOwing = !anyLoss
                ? Map.<CorporationId, Money>of()
                : reworks.carryBackOwing(
                        y,
                        open,
                        CorporateTaxRequests.filed(computed.request(), open, counterparties, computed.response()),
                        computed,
                        context.reaching(sheets));
        // A holder wound up before it in the year (in this cohort or an earlier one) passed its parent its shares at
        // the cost its wind-up gives.
        var woundUp = new LinkedHashMap<CorporationId, CorporateTax>(context.closedWindUps());
        taxes.forEach((id, tax) -> {
            if (member(id).inputs().closing()) {
                woundUp.put(id, tax);
            }
        });
        for (var c : order) {
            var year = member(c.getId());
            var tax = getRequired(taxes, c.getId());
            changed = changed.max(year.receive(context.state(c.getId()).holdersReceiving(woundUp)));
            changed = changed.max(year.settle(tax, paidUp(c), context.drawsOnGrip(c.getId(), y)));
            if (sheets.contains(c.getId())) {
                Money owing = carryBackOwing.getOrDefault(c.getId(), Money.ZERO);
                Money across = context.reassessedAcrossOwing(c.getId());
                changed = changed.max(year.settleBalanceSheet(tax, across.isZero() ? owing : owing.plus(across)));
            }
        }
        changed = changed.max(
                reworks.reworkSuperficialLosses(y, open, context::holderReassessedAcross, context::reopenedAcross));
        return FixedPoint.Round.of(changed.isZero() ? computed : context.computed(y, open, counterparties), changed);
    }

    /** A member's open year. */
    private OpenCorporateYear member(CorporationId id) {
        return getRequired(open, id);
    }

    /** What its payers among the cohort paid up to it. */
    private List<CorporateFlow> paidUp(Corporation c) {
        return CorporateTaxRequests.paidUp(c, corporations, counterparties, context.graph());
    }

    /** The year's request, the calculator's answer to it, and each corporation's CDA by day and capital past it. */
    @Builder(toBuilder = true)
    record Computed(
            CorporateTaxRequest request,
            CorporateTaxResponse response,
            Map<CorporationId, CapitalDividendAccountDays> cdaDays,
            Map<CorporationId, Map<LocalDate, Money>> pastCda) {

        Computed {
            requireNonNull(request);
            requireNonNull(response);
            cdaDays = unmodifiableMap(new LinkedHashMap<>(cdaDays));
            pastCda = unmodifiableMap(new LinkedHashMap<>(pastCda));
        }
    }
}
