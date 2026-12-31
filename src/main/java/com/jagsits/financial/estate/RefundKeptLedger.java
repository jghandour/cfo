package com.jagsits.financial.estate;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.estate.RefundKept.Paid;
import com.jagsits.financial.estate.RefundKept.Payee;
import com.jagsits.financial.estate.RefundKept.Pools;
import com.jagsits.financial.estate.RefundKept.Received;
import com.jagsits.financial.estate.RefundKept.Settlement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cross-corporation running ledger for {@link RefundKept#settle}: accumulates each payee's settled payout and any
 * convergence warnings while propagating passed-up cuts, Part IV, GRIP, and CDA changes to holding corporations.
 */
final class RefundKeptLedger {

    private final List<Paid> paid;
    private final List<Warning> warnings = new ArrayList<>();
    private final Map<CorporationId, Money> passedUp = new HashMap<>();
    private final Map<CorporationId, Pools> partIVChanges = new HashMap<>();
    private final Map<CorporationId, Money> gripChanges = new HashMap<>();
    private final Map<CorporationId, Money> capitalChanges = new HashMap<>();

    RefundKeptLedger(List<Payee> payees) {
        this.paid = new ArrayList<>(payees.size());
        for (var payee : payees) {
            this.paid.add(Paid.builder()
                    .off(Money.ZERO)
                    .partIII1(Money.ZERO)
                    .pastMeans(Money.ZERO)
                    .dividends(payee.paid())
                    .build());
        }
    }

    Money passed(CorporationId corporation) {
        return passedUp.getOrDefault(corporation, Money.ZERO);
    }

    Pools partIVChange(CorporationId corporation) {
        return partIVChanges.getOrDefault(corporation, Pools.NONE);
    }

    Money gripChange(CorporationId corporation) {
        return gripChanges.getOrDefault(corporation, Money.ZERO);
    }

    Money capitalChange(CorporationId corporation) {
        return capitalChanges.getOrDefault(corporation, Money.ZERO);
    }

    void record(
            CorporationId corporation,
            List<Integer> indices,
            List<Payee> payees,
            CorporationRefundSettler.Settled result,
            RefundKept context) {
        if (result.warning() != null) {
            warnings.add(result.warning());
        }
        var now = new LinkedHashMap<CorporationId, Received>();
        for (int j = 0; j < indices.size(); j++) {
            int i = indices.get(j);
            paid.set(
                    i,
                    Paid.builder()
                            .off(result.off().get(j))
                            .partIII1(result.partIII1().get(j))
                            .pastMeans(result.pastMeans().get(j))
                            .dividends(result.paidNow().get(j))
                            .build());
            var holder = payees.get(i).holderCorporationId();
            if (holder == null) {
                continue;
            }
            passedUp.merge(holder, result.off().get(j), Money::plus);
            now.merge(holder, Received.of(result.paidNow().get(j)), Received::plus);
            // s. 89(1) "capital dividend account" (b): the capital dividends it receives, beyond the wind-up's.
            capitalChanges.merge(
                    holder,
                    result.paidNow().get(j).capital().minus(payees.get(i).paid().capital()),
                    Money::plus);
        }
        for (var entry : now.entrySet()) {
            var holder = entry.getKey();
            var earlier = context.receivedBefore(corporation, holder);
            var year = entry.getValue().plus(earlier);
            var charged =
                    RefundKept.woundUpReceived(payees, corporation, holder).plus(earlier);
            gripChanges.merge(holder, year.eligible().minus(charged.eligible()), Money::plus);
            partIVChanges.merge(
                    holder,
                    context.holderPartIVChange(
                            corporation,
                            holder,
                            year,
                            charged,
                            RefundKept.PayerSettlement.builder()
                                    .taxable(result.taxable())
                                    .eligiblePaid(result.eligiblePaid())
                                    .refund(result.refund())
                                    .build()),
                    Pools::plus);
        }
    }

    Settlement toSettlement() {
        return Settlement.builder().paid(paid).warnings(warnings).build();
    }
}
