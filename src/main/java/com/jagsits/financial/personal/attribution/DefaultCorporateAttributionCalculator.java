package com.jagsits.financial.personal.attribution;

import static java.util.Comparator.naturalOrder;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeSet;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

/**
 * (d): simple interest on the outstanding amount (s. 74.4(3)) at each period's prescribed rate, for its days over the
 * year's, on the days after the transfer throughout which a person who is a specified shareholder in the year as (a)
 * reads it is a designated person (s. 74.5(5), but a spouse living apart, s. 74.5(4)); less (e) the interest received,
 * (f) the taxable dividends (grossed up, s. 82(1)) on the shares but those deemed by s. 84, and (g) the split income
 * from the benefit of each such designated person who is a specified individual; the rest, if any, is deemed interest.
 * The periods are cut where the outstanding amount or a person's designation changes, each piece's interest on the
 * amount outstanding at its start. (d) is a working figure, unrounded (the response shows it at the cent); the deemed
 * interest is written to the cent, half up, as line 12100 takes it.
 */
@RequiredArgsConstructor
class DefaultCorporateAttributionCalculator implements CorporateAttributionCalculator {

    private final String engineVersion;
    private final PersonalTaxRules taxRules;
    private final CorporateAttributionRules rules;
    private final TablesUsed rulesUsed;

    @Override
    public TablesUsed tablesUsed(Year year) {
        return taxRules.tablesUsed(year).plus(rulesUsed);
    }

    @Override
    public CorporateAttributionResponse calculate(CorporateAttributionRequest request) {
        Year year = request.getYear();
        var specified =
                request.getPersons().stream().filter(this::specifiedShareholder).toList();
        var cuts = cuts(request, rules.getDesignatedPersonUnderAge());
        LocalDate after = request.findTransfer()
                .map(transfer -> transfer.getDate().plusDays(1))
                .orElseGet(() -> request.findLoan().stream()
                        .flatMap(loan -> loan.getAdvances().stream())
                        .map(CorporateAttributionRequest.Advance::getDate)
                        .min(naturalOrder())
                        .map(d -> d.plusDays(1))
                        .orElse(null));
        Set<PersonId> theirs = new HashSet<>();
        WorkingMoney rateDays = WorkingMoney.ZERO;
        if (after != null) {
            for (var period : request.getPeriods()) {
                LocalDate start = after.isAfter(period.getStartDate()) ? after : period.getStartDate();
                while (!start.isAfter(period.getEndDate())) {
                    LocalDate cut = cuts.higher(start);
                    LocalDate end =
                            cut == null || cut.isAfter(period.getEndDate()) ? period.getEndDate() : cut.minusDays(1);
                    LocalDate day = start;
                    var designated = specified.stream()
                            .filter(person ->
                                    Designation.attributedOn(person, day, rules.getDesignatedPersonUnderAge()))
                            .map(CorporateAttributionRequest.Person::getId)
                            .toList();
                    if (!designated.isEmpty()) {
                        theirs.addAll(designated);
                        long days = ChronoUnit.DAYS.between(start, end) + 1;
                        rateDays = rateDays.plus(outstanding(request, start)
                                .toWorking()
                                .times(period.getPrescribedRate())
                                .times(days));
                    }
                    start = end.plusDays(1);
                }
            }
        }
        // (d) for all its periods, the year's days dividing their sum once.
        WorkingMoney prescribed = rateDays.dividedBy(year.length());
        var grossUps = GrossUps.builder()
                .eligible(taxRules.eligibleDividendGrossUpRate(year))
                .nonEligible(taxRules.nonEligibleDividendGrossUpRate(year))
                .build();
        Money onShares = taxable(
                grossUps,
                request.getDividendsOnShares().stream()
                        .filter(d -> !d.isDeemedBySection84())
                        .toList());
        Money split = request.getPersons().stream()
                .filter(person -> theirs.contains(person.getId()) && specifiedIndividual(person, year))
                .map(person -> taxable(grossUps, person.getSplitIncomeDividends()))
                .collect(Money.summing());
        return CorporateAttributionResponse.builder()
                .engine(Engine.of(engineVersion, tablesUsed(year)))
                .year(year)
                .prescribedInterest(cents(prescribed))
                .interestReceived(request.getInterestReceived())
                .dividendsOnShares(onShares)
                .splitIncome(split)
                .deemedInterest(cents(prescribed
                        .minus(request.getInterestReceived()
                                .plus(onShares)
                                .plus(split)
                                .toWorking())
                        .atLeastZero()))
                .build();
    }

    @Override
    public Money deemedDividend(Money paid, Money paidUpCapital) {
        return paid.minus(paidUpCapital).atLeastZero();
    }

    /**
     * The days the outstanding amount or a person's designation may change: the day after each receipt and advance,
     * and each day a person becomes or ceases to be a designated person.
     */
    private static NavigableSet<LocalDate> cuts(CorporateAttributionRequest request, int designatedPersonUnderAge) {
        var cuts = new TreeSet<LocalDate>();
        request.findTransfer()
                .ifPresent(transfer -> transfer.getExchanges()
                        .forEach(r -> cuts.add(r.getDate().plusDays(1))));
        request.findLoan().ifPresent(loan -> {
            loan.getAdvances().forEach(a -> cuts.add(a.getDate().plusDays(1)));
            loan.getRepayments().forEach(r -> cuts.add(r.getDate().plusDays(1)));
        });
        for (var person : request.getPersons()) {
            Designation.changes(person, designatedPersonUnderAge).stream()
                    .filter(day -> Designation.attributedOn(person, day, designatedPersonUnderAge)
                            != Designation.attributedOn(person, day.minusDays(1), designatedPersonUnderAge))
                    .forEach(cuts::add);
        }
        return cuts;
    }

    /**
     * s. 74.4(3) at the start of the day: (a) the property's fair market value less the consideration that isn't
     * excluded consideration and what was received for the excluded consideration before the day; (b) the principal
     * lent before the day less the repayments received before it; each not below nil. A receipt that isn't excluded
     * consideration reduces it from the day after (whole days).
     */
    private static Money outstanding(CorporateAttributionRequest request, LocalDate day) {
        var transfer = request.findTransfer();
        if (transfer.isPresent()) {
            return transfer.get()
                    .getFairMarketValue()
                    .minus(transfer.get().getConsideration())
                    .minus(receivedBefore(transfer.get().getExchanges(), day))
                    .atLeastZero();
        }
        var loan = request.findLoan().orElseThrow();
        return loan.getAdvances().stream()
                .filter(a -> a.getDate().isBefore(day))
                .map(CorporateAttributionRequest.Advance::getPrincipalAmount)
                .collect(Money.summing())
                .minus(receivedBefore(loan.getRepayments(), day))
                .atLeastZero();
    }

    private static Money receivedBefore(List<CorporateAttributionRequest.Receipt> receipts, LocalDate day) {
        return receipts.stream()
                .filter(r -> !r.isExcludedConsideration() && r.getDate().isBefore(day))
                .map(CorporateAttributionRequest.Receipt::getFairMarketValue)
                .collect(Money.summing());
    }

    /**
     * s. 248(1) "specified shareholder" as s. 74.4(2)(a) reads it: owning {@code specifiedShareholderThreshold} or more
     * of a class's issued shares, of the corporation or a related one that isn't a small business corporation, at any
     * time in the year.
     */
    private boolean specifiedShareholder(CorporateAttributionRequest.Person person) {
        BigDecimal threshold = rules.getSpecifiedShareholderThreshold().value();
        return person.getSharesOwned().stream()
                .anyMatch(
                        shares -> shares.getOwned().compareTo(shares.getIssued().multiply(threshold)) >= 0);
    }

    /**
     * s. 120.4(1) "specified individual": resident in Canada at the end of the year (or immediately before a death in
     * it) and, not {@code specifiedIndividualAge} before the year, with a parent resident in Canada at any time in it.
     */
    private boolean specifiedIndividual(CorporateAttributionRequest.Person person, Year year) {
        return !person.isNotResidentInCanada()
                && (person.getBirthDate()
                                .plusYears(rules.getSpecifiedIndividualAge())
                                .isBefore(year.atDay(1))
                        || !person.isNoParentResidentInCanada());
    }

    /**
     * Grossed up at the year's rate for each dividend's type (s. 82(1)(b)), each taxable amount written to the cent as
     * its T5 has it (box 25 or 11).
     */
    private static Money taxable(GrossUps grossUps, List<CorporateAttributionRequest.Dividend> dividends) {
        return dividends.stream()
                .map(d -> cents(d.getAmount().toWorking().times(Rate.ONE.plus(grossUps.rate(d.getType())))))
                .collect(Money.summing());
    }

    /** Half up to the cent, as a line or slip writes it. */
    private static Money cents(WorkingMoney amount) {
        return amount.toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }

    /** The year's gross-up rates (s. 82(1)(b)(ii) and (i)). */
    @Builder(toBuilder = true)
    private record GrossUps(Rate eligible, Rate nonEligible) {
        GrossUps {
            requireNonNull(eligible);
            requireNonNull(nonEligible);
        }

        Rate rate(DividendType type) {
            return switch (type) {
                case ELIGIBLE -> eligible;
                case NON_ELIGIBLE -> nonEligible;
                case CAPITAL -> throw new IllegalArgumentException("A capital dividend isn't a taxable dividend");
            };
        }
    }
}
