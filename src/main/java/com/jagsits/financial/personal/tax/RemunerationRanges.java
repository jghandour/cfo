package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Frequency;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/**
 * reference/payroll/remuneration-ranges/federal.json: the Income Tax Regulations' Schedule I.
 */
@Value
@Builder
class RemunerationRanges implements ReferenceFile {
    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;
    List<PayPeriod> payPeriods;
    List<CreditRange> personalCredits;

    /**
     * Schedule I s. 1's paragraph for a pay at this frequency; none for a period it makes no provision for (s.
     * 106(1)(a)).
     */
    Optional<PayPeriod> findPayPeriod(Frequency frequency) {
        return payPeriods.stream().filter(p -> p.frequency == frequency).findFirst();
    }

    /** Schedule I s. 2: the mid-point of the range the personal credits fall in; past the last range, (k). */
    Money personalCreditsMidpoint(Money credits) {
        return personalCredits.stream()
                .filter(r -> !credits.isGreaterThan(r.upTo))
                .findFirst()
                .map(CreditRange::getMidpoint)
                .orElse(credits);
    }

    @Value
    @Builder
    static class PayPeriod {
        String period;

        /** The pay period the paragraph is for. */
        Frequency frequency;

        List<Ranges> ranges;

        /**
         * Where the last range ends: the cent after its "up to and including", as each range runs to the cent before
         * the next.
         */
        Money end() {
            return ranges.getLast().upTo.plus(Money.CENT);
        }

        /**
         * s. 102(1)(c)'s A: the mid-point of the range the payment falls in, each range one increment wide from its
         * start to the cent before the next (the ".99" names the last cent in it), so half an increment above its
         * start; none below the first range or past the last.
         */
        Optional<Money> midpoint(WorkingMoney payment) {
            return ranges.stream()
                    .filter(r -> !payment.isLessThan(r.from.toWorking())
                            && payment.isLessThan(r.upTo.plus(Money.CENT).toWorking()))
                    .findFirst()
                    .map(r -> r.from.plus(payment.minus(r.from.toWorking()).toMoney(r.increment, RoundingMode.DOWN))
                            .plus(r.increment.dividedBy(2).toMoney(Precision.CENTS, RoundingMode.HALF_UP)));
        }
    }

    @Value
    @Builder
    static class Ranges {
        Money from;
        Money increment;
        Money upTo;
    }

    @Value
    @Builder
    static class CreditRange {
        Money upTo;
        Money midpoint;
    }
}
