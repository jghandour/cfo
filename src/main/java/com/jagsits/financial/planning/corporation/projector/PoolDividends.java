package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.planning.common.DividendPool;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.flow.FlowOrigin;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * Each what its pool holds then less what the corporation's earlier ones took (DividendTranches, in the order it lists
 * them), spread evenly over the dividend's payments in the year, each paid to the class's holders that day
 * (Shareholders); a corporation's or a trust's a flow, a person's for the run to pay (to them, or their heir). A capital
 * dividend's year is the CDA at the year's start; a payment pays no more than the account immediately before its day
 * leaves (s. 83(2)(a)), as the last run's corporate tax calculator found it (DividendCapacity.Tranche.amountOn): the
 * payments are decided as the year starts, the trusts' payouts reading them, so a figure of the year's own run can't
 * cap them; the year's later payments catch up. The
 * part of a capital dividend the corporation elects to treat as a separate taxable dividend (s. 184(3)) is paid as one,
 * and so is the share of an eligible one it elects (s. 185.1(2)).
 *
 * @param taken pool → what the year's dividends take of it
 */
@Builder(toBuilder = true)
record PoolDividends(
        List<CorporateFlow.Scheduled> flows,
        List<CorporateSimulation.DividendToPerson> toPeople,
        Map<DividendPool, Money> taken) {

    PoolDividends {
        flows = List.copyOf(flows);
        toPeople = List.copyOf(toPeople);
        taken = unmodifiableMap(new LinkedHashMap<>(taken));
    }

    /**
     * Inputs to {@link #of(Inputs)}.
     *
     * @param from the first day of the plan; a payment before it was made before the plan
     * @param to   the corporation's last day (its closing, else none)
     */
    @Builder(toBuilder = true)
    record Inputs(
            Corporation corporation,
            Shareholders shareholders,
            DividendTranches.Balances balances,
            TaxYear taxYear,
            LocalDate from,
            LocalDate to,

            @SharedMutable("transient read-once parameter record")
            SortedMap<LocalDate, Ratio> eligibleElected) {
        Inputs {
            requireNonNull(corporation);
            requireNonNull(shareholders);
            requireNonNull(balances);
            requireNonNull(taxYear);
            requireNonNull(from);
            requireNonNull(to);
            requireNonNull(eligibleElected);
        }
    }

    static PoolDividends of(Inputs inputs) {
        var corporation = inputs.corporation();
        var shareholders = inputs.shareholders();
        var balances = inputs.balances();
        var taxYear = inputs.taxYear();
        var from = inputs.from();
        var to = inputs.to();
        var eligibleElected = inputs.eligibleElected();
        var flows = new ArrayList<CorporateFlow.Scheduled>();
        var toPeople = new ArrayList<CorporateSimulation.DividendToPerson>();
        var payer = new Payer(corporation.getId(), flows, toPeople);
        var taken = new EnumMap<DividendPool, Money>(DividendPool.class);
        var tranches = new DividendTranches(balances);
        for (var dividend : corporation.getDividends()) {
            var pool = dividend.getAmount().findPool();
            if (pool.isEmpty()) {
                continue;
            }
            LocalDate windowStart = taxYear.start().isAfter(from) ? taxYear.start() : from;
            LocalDate windowEnd = dividend.getEndDate().isBefore(to) ? dividend.getEndDate() : to;
            if (taxYear.end().isBefore(windowEnd)) {
                windowEnd = taxYear.end();
            }
            var dates = dividend.getFrequency().paymentDates(dividend.getStartDate(), windowStart, windowEnd);
            if (dates.isEmpty()) {
                continue;
            }
            var tranche = tranches.next(pool.get(), 0);
            // The year's figure to the cent, rounded down so it never passes its pool (s. 83(2), s. 89(14), s. 184(2));
            // each payment to the cent, the year's share through it rounded, the last taking the rest. The CDA's is
            // the account at the year's start, as the GRIP's and the RDTOH's are: its additions in the year arise on
            // days the year's start can't know (the owner's decision 2), and are paid by the next year's.
            Money yearly = (tranche.type() == DividendType.CAPITAL ? tranche.amount() : tranche.yearAmount())
                    .atLeastZero()
                    .roundedTo(Money.CENT, RoundingMode.DOWN);
            taken.merge(pool.get(), yearly, Money::plus);
            Money paid = Money.ZERO;
            for (int i = 0; i < dates.size(); i++) {
                LocalDate date = dates.get(i);
                var holders = holders(shareholders.on(corporation, date), dividend);
                Money due = (i == dates.size() - 1
                                ? yearly
                                : yearly.times(i + 1)
                                        .dividedBy(dates.size())
                                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                        .minus(paid);
                // No more than the pool can have paid through the day: its CDA's then (s. 83(2)(a)).
                due = due.min(tranche.amountOn(date)
                                .roundedTo(Money.CENT, RoundingMode.DOWN)
                                .minus(paid))
                        .atLeastZero();
                paid = paid.plus(due);
                if (holders.isEmpty()) {
                    continue;
                }
                for (var holder : due.sharedAmong(holders).entrySet()) {
                    Money share = holder.getValue();
                    // Each holder's pro rata part of what's elected (s. 185.1(2)(c)(ii)(B)).
                    Money elected = dividend.getType() == DividendType.ELIGIBLE
                            ? share.times(eligibleElected.getOrDefault(date, Ratio.ZERO))
                            : Money.ZERO;
                    payer.pay(
                            date,
                            elected,
                            DividendType.NON_ELIGIBLE,
                            true,
                            dividend.getShareClassId(),
                            holder.getKey());
                    payer.pay(
                            date,
                            share.minus(elected),
                            dividend.getType(),
                            false,
                            dividend.getShareClassId(),
                            holder.getKey());
                }
            }
        }
        return PoolDividends.builder()
                .flows(flows)
                .toPeople(toPeople)
                .taken(taken)
                .build();
    }

    @RequiredArgsConstructor(access = AccessLevel.PRIVATE)
    private static final class Payer {
        private final CorporationId corporationId;
        private final List<CorporateFlow.Scheduled> flows;
        private final List<CorporateSimulation.DividendToPerson> toPeople;

        void pay(
                LocalDate date,
                Money amount,
                DividendType type,
                boolean elected,
                ShareClassId shareClassId,
                PartyId holder) {
            if (!amount.isPositive()) {
                return;
            }
            if (holder.findCorporation().isPresent() || holder.findTrust().isPresent()) {
                flows.add(CorporateFlow.Dividend.builder()
                        .date(date)
                        .amount(amount)
                        .corporationId(corporationId)
                        .type(type)
                        .recipientId(holder)
                        .shareClassId(shareClassId)
                        .elected(elected)
                        .origin(FlowOrigin.SCHEDULED)
                        .build());
            }
            holder.findPerson()
                    .ifPresent(person -> toPeople.add(CorporateSimulation.DividendToPerson.builder()
                            .date(date)
                            .amount(amount)
                            .corporationId(corporationId)
                            .holderId(person)
                            .type(type)
                            .elected(elected)
                            .build()));
        }
    }

    private static Map<PartyId, BigDecimal> holders(
            List<Corporation.Shareholder> holders, Corporation.ClassDividend dividend) {
        var shares = new LinkedHashMap<PartyId, BigDecimal>();
        holders.forEach(holder -> holder.getHoldings().stream()
                .filter(holding -> holding.getShareClassId().equals(dividend.getShareClassId()))
                .forEach(holding -> shares.merge(holder.getHolderId(), holding.getShares(), BigDecimal::add)));
        return shares;
    }

    Money taken(DividendPool pool) {
        return taken.getOrDefault(pool, Money.ZERO);
    }

    Money total() {
        return Money.sum(taken.values());
    }
}
