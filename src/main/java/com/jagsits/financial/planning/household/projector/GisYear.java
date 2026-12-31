package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.AllowanceAmounts;
import com.jagsits.financial.personal.benefit.oas.GisCalculator;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.planning.common.RequestCache;
import java.time.Year;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What the year asked of the GIS calculator, each request once: a request names the first month of its benefit year's
 * half of the calendar year, whose months all read the same base year; what each person was paid each month so far;
 * and for the province's statements of estimated income, each person's half asked again, each year's other income and
 * each half's events. A half asked again is asked through {@link #again()}: there the province's statements aren't
 * tried, and what it asks isn't kept for the year.
 */
final class GisYear {

    /** More than the distinct requests a year asks of the GIS calculator (a projection asks about 900 in all). */
    private static final int ASKED_A_YEAR = 1_000;

    final Map<Asked, GisFiling> chosenCache;
    final Map<PersonMonth, Money> paid;
    final Map<PersonMonth, Money> paidProvincially;
    final Map<PersonMonth, Optional<GisCalculator.GisResponse>> askedAgainCache;
    final Map<OtherIncome, GisRequest.BaseYearReturn> otherIncomeReturnsCache;
    final Map<WithPay, Optional<TaxAtYearEnd.AsFiled>> withPayCache;
    final Map<PersonMonth, List<EstimatedIncomes.ProvincialEvent>> events;
    final Map<PersonPair, GisRequest.PersonalInformation> factsCache;
    final Map<PersonId, Optional<GisRequest.DeceasedSpouse>> deceasedSpouseCache;
    final boolean askingAgain;
    final Set<PersonId> arrearsPaid = new HashSet<>();
    /**
     * The calculator's answer to each request the year asked, shared by a half asked again: weighing the statements a
     * couple could file, each half and the next, asked the same request again about a third of the time.
     */
    private final RequestCache<GisRequest, GisCalculator.GisResponse> answerCache;

    /** @param calculator the GIS calculator, asked each request once a year */
    GisYear(Function<GisRequest, GisCalculator.GisResponse> calculator) {
        this(
                new HashMap<>(),
                new HashMap<>(),
                new HashMap<>(),
                new HashMap<>(),
                new HashMap<>(),
                new HashMap<>(),
                new HashMap<>(),
                new HashMap<>(),
                new RequestCache<>(calculator, ASKED_A_YEAR),
                false);
    }

    private GisYear(
            Map<PersonMonth, Money> paid,
            Map<PersonMonth, Money> paidProvincially,
            Map<PersonMonth, Optional<GisCalculator.GisResponse>> askedAgain,
            Map<OtherIncome, GisRequest.BaseYearReturn> otherIncomeReturnsCache,
            Map<WithPay, Optional<TaxAtYearEnd.AsFiled>> withPayCache,
            Map<PersonMonth, List<EstimatedIncomes.ProvincialEvent>> events,
            Map<PersonPair, GisRequest.PersonalInformation> factsCache,
            Map<PersonId, Optional<GisRequest.DeceasedSpouse>> deceasedSpouseCache,
            RequestCache<GisRequest, GisCalculator.GisResponse> cache,
            boolean askingAgain) {
        this.chosenCache = new HashMap<>();
        this.answerCache = cache;
        this.paid = paid;
        this.paidProvincially = paidProvincially;
        this.askedAgainCache = askedAgain;
        this.otherIncomeReturnsCache = otherIncomeReturnsCache;
        this.withPayCache = withPayCache;
        this.events = events;
        this.factsCache = factsCache;
        this.deceasedSpouseCache = deceasedSpouseCache;
        this.askingAgain = askingAgain;
    }

    /** The year as a half asked again sees it: its own responses, the rest shared. */
    GisYear again() {
        return askingAgain
                ? this
                : new GisYear(
                        paid,
                        paidProvincially,
                        askedAgainCache,
                        otherIncomeReturnsCache,
                        withPayCache,
                        events,
                        factsCache,
                        deceasedSpouseCache,
                        answerCache,
                        true);
    }

    /** The calculator's answer to a request, once a year. */
    GisCalculator.GisResponse answer(GisRequest request) {
        return answerCache.answer(request);
    }

    /**
     * The top-up the person received in the month, as a later statement's income received in its part reads it: net of
     * what the province's adjustment recovers out of it, with what it pays in it, as the ledger books them.
     */
    void receivedProvincially(PersonId id, YearMonth month, Money amount) {
        paidProvincially.merge(PersonMonth.of(id, month), amount, Money::plus);
    }

    /** What the person is paid for the month: their GIS, Allowance or Allowance for the Survivor. */
    static Money received(GisCalculator.GisMonth month) {
        return month.gis()
                .total()
                .plus(month.findAllowance().orElse(AllowanceAmounts.NONE).total())
                .plus(month.findSurvivorAllowance()
                        .orElse(AllowanceAmounts.NONE)
                        .total());
    }

    /** The first month of the month's half of the calendar year, whose months all read the same base year. */
    static YearMonth half(YearMonth month) {
        return month.withMonth(month.getMonthValue() <= 6 ? 1 : 7);
    }

    /** A person's month: for a half or a year, its first. */
    @Builder(toBuilder = true)
    record PersonMonth(PersonId person, YearMonth month) {
        PersonMonth {
            requireNonNull(person);
            requireNonNull(month);
        }

        static PersonMonth of(PersonId id, YearMonth month) {
            return PersonMonth.builder().person(id).month(month).build();
        }
    }

    /** A request asked of the calculator for whom: the statements each could file are theirs. */
    @Builder(toBuilder = true)
    record Asked(
            GisRequest request,
            PersonId applicant,
            @Nullable PersonId spouse) {
        Asked {
            requireNonNull(request);
            requireNonNull(applicant);
        }
    }

    /** A year that has run's return asked again with only a pay: the person, the year, the pay. */
    @Builder(toBuilder = true)
    record WithPay(PersonId person, Year year, EstimatedIncomes.Pay pay) {
        WithPay {
            requireNonNull(person);
            requireNonNull(year);
            requireNonNull(pay);
        }
    }

    /** A person and their spouse for caching year-invariant {@link GisRequest.PersonalInformation}. */
    @Builder(toBuilder = true)
    record PersonPair(PersonId person, @Nullable PersonId other) {
        PersonPair {
            requireNonNull(person);
        }

        static PersonPair of(PersonId person, @Nullable PersonId other) {
            return PersonPair.builder().person(person).other(other).build();
        }
    }

    /** A year's other income asked: the person, the year that ran, the as-though return it reads (none: OAS Act's). */
    @Builder(toBuilder = true)
    record OtherIncome(PersonId person, Year year, TaxAtYearEnd.@Nullable AsFiled asThough) {
        OtherIncome {
            requireNonNull(person);
            requireNonNull(year);
        }
    }
}
