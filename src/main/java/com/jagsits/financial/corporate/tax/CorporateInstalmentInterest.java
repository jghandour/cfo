package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PrescribedRates;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Corporate instalment interest and penalties (ITA ss. 161(2), (2.2), (4.1), 163.1, 248(11), Reg. 4301(a); provincial
 * equivalents via {@link ProvincialCorporateTax}).
 */
final class CorporateInstalmentInterest {

    private CorporateInstalmentInterest() {}

    /**
     * Computes federal and provincial instalment interest (using the s. 161(2.2) offset method with daily compounding
     * under s. 248(11) at Reg. 4301(a) rates) and penalties (s. 163.1 and the province's Act).
     */
    static InstalmentCharges calculate(Input input) {
        var taxYear = input.taxYear();
        var balanceDueDay = input.balanceDueDay();
        var rates = input.rates();
        var arrearsRateAddition = input.arrearsRateAddition();
        var federalPenaltyRules = input.federalPenaltyRules();
        var provincial = input.provincial();
        boolean federalRequired = input.federalRequired();
        boolean provincialRequired = input.provincialRequired();
        var federalCandidates = input.federalCandidates();
        var provincialCandidates = input.provincialCandidates();
        var actualPayments = input.actualPayments();
        var order = new CandidateOrder(balanceDueDay, rates, arrearsRateAddition);
        boolean provincialLocked = provincialRequired && provincial.requiresFederalInstalmentOption();
        Candidate federalChosen = federalRequired
                ? order.least(federalCandidates, provincialLocked ? provincialCandidates : List.of())
                : null;
        Candidate provincialChosen = null;
        if (provincialRequired) {
            if (federalChosen != null && provincialLocked) {
                var federalOption = federalChosen.option();
                provincialChosen = provincialCandidates.stream()
                        .filter(c -> c.option() == federalOption)
                        .findFirst()
                        .orElseThrow();
            } else {
                provincialChosen = order.least(provincialCandidates, List.of());
            }
        }

        WorkingMoney federalDebit =
                federalChosen == null ? WorkingMoney.ZERO : order.debitInterest(federalChosen.instalments());
        WorkingMoney provincialDebit =
                provincialChosen == null ? WorkingMoney.ZERO : order.debitInterest(provincialChosen.instalments());

        Money federalTotalReq = federalChosen == null ? Money.ZERO : federalChosen.total();
        Money provincialTotalReq = provincialChosen == null ? Money.ZERO : provincialChosen.total();
        Money combinedTotalReq = federalTotalReq.plus(provincialTotalReq);

        WorkingMoney federalCredit = WorkingMoney.ZERO;
        WorkingMoney provincialCredit = WorkingMoney.ZERO;
        for (var payment : actualPayments) {
            if (payment.getDate().isAfter(balanceDueDay)) {
                continue;
            }
            // s. 161(2.2)(b)(iv) + s. 164(3)(d): payments on or before the first day of the year accrue from the
            // first day of the year.
            LocalDate fromExclusive = payment.getDate().isBefore(taxYear.start()) ? taxYear.start() : payment.getDate();
            WorkingMoney fedPart;
            WorkingMoney provPart;
            if (!federalRequired && !provincialRequired) {
                continue;
            } else if (!provincialRequired) {
                fedPart = payment.getAmount().toWorking();
                provPart = WorkingMoney.ZERO;
            } else if (!federalRequired) {
                fedPart = WorkingMoney.ZERO;
                provPart = payment.getAmount().toWorking();
            } else if (combinedTotalReq.isPositive()) {
                fedPart = payment.getAmount().proRata(federalTotalReq, combinedTotalReq);
                provPart = payment.getAmount().toWorking().minus(fedPart);
            } else {
                continue;
            }
            if (fedPart.isPositive()) {
                federalCredit = federalCredit.plus(
                        compoundInterest(rates, arrearsRateAddition, fedPart, fromExclusive, balanceDueDay));
            }
            if (provPart.isPositive()) {
                provincialCredit = provincialCredit.plus(
                        compoundInterest(rates, arrearsRateAddition, provPart, fromExclusive, balanceDueDay));
            }
        }

        Money federalNoInstalment = federalDebit.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money federalInterest =
                federalDebit.minus(federalCredit).atLeastZero().toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money federalPenalty = penalty(federalInterest, federalNoInstalment, federalPenaltyRules);

        Money provincialNoInstalment = provincialDebit.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money provincialInterest = provincial.instalmentInterest(provincialDebit, provincialCredit);
        Money provincialPenalty = provincial.instalmentPenalty(provincialInterest, provincialNoInstalment);

        Money totalInterest = federalInterest.plus(provincialInterest);
        Money totalPenalty = federalPenalty.plus(provincialPenalty);
        return InstalmentCharges.builder()
                .federalInterest(federalInterest)
                .provincialInterest(provincialInterest)
                .totalInterest(totalInterest)
                .federalPenalty(federalPenalty)
                .provincialPenalty(provincialPenalty)
                .totalPenalty(totalPenalty)
                .total(totalInterest.plus(totalPenalty))
                .federalNoInstalmentInterest(federalNoInstalment)
                .provincialNoInstalmentInterest(provincialNoInstalment)
                .federalInterestOption(federalChosen == null ? null : federalChosen.option())
                .provincialInterestOption(provincialChosen == null ? null : provincialChosen.option())
                .build();
    }

    /** ITA s. 163.1 (and the province's Act): 50% of interest exceeding max($1,000, 25% of no-instalment interest). */
    static Money penalty(Money interest, Money noInstalmentInterest, CorporateTaxTables.Penalty rules) {
        if (!interest.isPositive()) {
            return Money.ZERO;
        }
        Money shareOfNoInstalment = noInstalmentInterest
                .times(rules.getNoInstalmentInterestShare())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money threshold = rules.getThreshold().max(shareOfNoInstalment);
        return interest.minus(threshold)
                .atLeastZero()
                .times(rules.getRate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /**
     * Daily compounded interest under ITA s. 248(11) at Reg. 4301(a) arrears rates (base + {@code arrearsRateAddition})
     * from {@code fromExclusive + 1} through {@code toInclusive} inclusive, using each calendar year's actual length
     * (365 or 366 days).
     */
    static WorkingMoney compoundInterest(
            PrescribedRates rates,
            Rate arrearsRateAddition,
            WorkingMoney principal,
            LocalDate fromExclusive,
            LocalDate toInclusive) {
        if (!principal.isPositive() || !fromExclusive.isBefore(toInclusive)) {
            return WorkingMoney.ZERO;
        }
        LocalDate start = fromExclusive.plusDays(1);
        BigDecimal factor = BigDecimal.ONE;
        for (var span : rates.spans(start, toInclusive)) {
            BigDecimal annualRate = span.rate().plus(arrearsRateAddition).value();
            LocalDate cursor = span.start();
            while (!cursor.isAfter(span.end())) {
                LocalDate yearEnd = LocalDate.of(cursor.getYear(), 12, 31);
                LocalDate segEnd = yearEnd.isBefore(span.end()) ? yearEnd : span.end();
                int days = (int) ChronoUnit.DAYS.between(cursor, segEnd) + 1;
                BigDecimal dailyRate =
                        annualRate.divide(BigDecimal.valueOf(cursor.lengthOfYear()), MathContext.DECIMAL128);
                BigDecimal segFactor = BigDecimal.ONE.add(dailyRate).pow(days, MathContext.DECIMAL128);
                factor = factor.multiply(segFactor, MathContext.DECIMAL128);
                cursor = segEnd.plusDays(1);
            }
        }
        return principal.times(factor.subtract(BigDecimal.ONE, MathContext.DECIMAL128));
    }

    @RequiredArgsConstructor
    private static final class CandidateOrder {
        private final LocalDate balanceDueDay;
        private final PrescribedRates rates;
        private final Rate arrearsRateAddition;

        /**
         * s. 161(4.1)(a): least total instalments for the year, tie-broken by least no-instalment debit interest, and
         * when the province locks to the federal option, by least provincial total and provincial debit interest.
         */
        @Nullable
        Candidate least(List<Candidate> candidates, List<Candidate> tiedProvincial) {
            Candidate best = null;
            WorkingMoney bestDebit = WorkingMoney.ZERO;
            for (var candidate : candidates) {
                WorkingMoney debit = debitInterest(candidate.instalments());
                if (best == null) {
                    best = candidate;
                    bestDebit = debit;
                    continue;
                }
                if (isBetter(candidate, debit, best, bestDebit, tiedProvincial)) {
                    best = candidate;
                    bestDebit = debit;
                }
            }
            return best;
        }

        private boolean isBetter(
                Candidate candidate,
                WorkingMoney debit,
                Candidate best,
                WorkingMoney bestDebit,
                List<Candidate> tiedProvincial) {
            int byTotal = candidate.total().compareTo(best.total());
            if (byTotal != 0) {
                return byTotal < 0;
            }
            int byDebit = debit.compareTo(bestDebit);
            if (byDebit != 0) {
                return byDebit < 0;
            }
            if (tiedProvincial.isEmpty()) {
                return false;
            }
            var provCandidate = findOption(tiedProvincial, candidate.option());
            var provBest = findOption(tiedProvincial, best.option());
            if (provCandidate == null || provBest == null) {
                return false;
            }
            int byProvTotal = provCandidate.total().compareTo(provBest.total());
            if (byProvTotal != 0) {
                return byProvTotal < 0;
            }
            return debitInterest(provCandidate.instalments()).compareTo(debitInterest(provBest.instalments())) < 0;
        }

        WorkingMoney debitInterest(List<Instalment> instalments) {
            WorkingMoney total = WorkingMoney.ZERO;
            for (var instalment : instalments) {
                total = total.plus(compoundInterest(
                        rates,
                        arrearsRateAddition,
                        instalment.amount().toWorking(),
                        instalment.paymentDate(),
                        balanceDueDay));
            }
            return total;
        }
    }

    private static @Nullable Candidate findOption(List<Candidate> candidates, InstalmentOption option) {
        for (var c : candidates) {
            if (c.option() == option) {
                return c;
            }
        }
        return null;
    }

    @Builder(toBuilder = true)
    record Input(
            TaxYear taxYear,
            LocalDate balanceDueDay,
            PrescribedRates rates,
            Rate arrearsRateAddition,
            CorporateTaxTables.Penalty federalPenaltyRules,
            ProvincialCorporateTax provincial,
            boolean federalRequired,
            boolean provincialRequired,

            @SharedMutable("transient read-once parameter record")
            List<Candidate> federalCandidates,

            @SharedMutable("transient read-once parameter record")
            List<Candidate> provincialCandidates,

            @SharedMutable("transient read-once parameter record")
            List<InstalmentPayment> actualPayments) {
        Input {
            requireNonNull(taxYear);
            requireNonNull(balanceDueDay);
            requireNonNull(rates);
            requireNonNull(arrearsRateAddition);
            requireNonNull(federalPenaltyRules);
            requireNonNull(provincial);
            requireNonNull(federalCandidates);
            requireNonNull(provincialCandidates);
            requireNonNull(actualPayments);
        }
    }

    @Builder(toBuilder = true)
    record Candidate(InstalmentOption option, List<Instalment> instalments, Money total) {
        Candidate {
            requireNonNull(option);
            instalments = List.copyOf(instalments);
            requireNonNull(total);
        }
    }
}
