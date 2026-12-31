package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.person.Taxpayer;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Builder;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
final class DeathsAtYearEnd implements YearStep {

    private final ProbateTax probate;
    private final DeathDispositions dispositions;
    private final Map<PersonId, RealEstateAtDeath> realEstateAtDeath;
    private final AccountsAtDeath accounts;
    private final DeathRollovers rollovers;

    /**
     * @param noRollover accountId → the surviving spouse who had no RRSP to receive its rollover (taxed instead)
     * @param inheritances an account → who inherits it, passed on once the year is reported
     */
    @Builder(toBuilder = true)
    record Result(
            Map<PersonId, EstateAssets> estates,
            Map<PersonId, Money> probate,
            Map<PersonId, PersonLedger.ProbateDue> probateLater,
            Map<AccountId, PersonId> noRollover,
            Map<AccountId, AccountsAtDeath.Inheritance> inheritances,
            Map<PersonId, Money> fhsaToEstate) {

        Result {
            estates = unmodifiableMap(new LinkedHashMap<>(estates));
            probate = unmodifiableMap(new LinkedHashMap<>(probate));
            probateLater = unmodifiableMap(new LinkedHashMap<>(probateLater));
            noRollover = unmodifiableMap(new LinkedHashMap<>(noRollover));
            inheritances = unmodifiableMap(new LinkedHashMap<>(inheritances));
            fhsaToEstate = fhsaToEstate == null ? Map.of() : unmodifiableMap(new LinkedHashMap<>(fhsaToEstate));
        }
    }

    @Override
    public void run(YearContext context, YearBooks books, LocalDate yearEnd) {
        var estates = estates(context, books);
        bookRealEstateGains(context, books, yearEnd);
        var later = new LinkedHashMap<PersonId, PersonLedger.ProbateDue>();
        var probate = payProbate(context, books, estates, yearEnd, later);
        payGiftsByWill(context, books, yearEnd);
        var paid = rollovers.run(dispositions, context, books, yearEnd);
        var accountDeaths = accounts.run(dispositions, context, books, yearEnd);
        leaveToEstates(context, books, paid.toDeceased(), accountDeaths.inheritances(), yearEnd);
        books.report()
                .deaths(Result.builder()
                        .estates(estates)
                        .probate(probate)
                        .probateLater(later)
                        .noRollover(paid.noRollover())
                        .inheritances(accountDeaths.inheritances())
                        .fhsaToEstate(accountDeaths.fhsaToEstate())
                        .build());
    }

    /**
     * An estate leaving the household (LifeEvents.estateLeavesHousehold) takes what no one in it takes: the accounts
     * every holder of which dies in the year and no one inherits, their share each (a death benefit paid into one for
     * someone else left with it, AccountsAtDeath.estates), and what the deceased's registered plans paid as theirs into
     * the cash-flow account. Its real estate leaves too (the projection's Estates.heldValues).
     */
    private static void leaveToEstates(
            YearContext context,
            YearBooks books,
            Map<PersonId, Money> paidToDeceased,
            Map<AccountId, AccountsAtDeath.Inheritance> inheritances,
            LocalDate yearEnd) {
        var events = context.events();
        Year year = context.year();
        var leaving = context.timeline().people().stream()
                .map(Taxpayer::getId)
                .filter(p -> events.diesIn(p, year) && events.estateLeavesHousehold(p))
                .toList();
        if (leaving.isEmpty()) {
            return;
        }
        boolean cashLeaves = false;
        for (var ledger : books.ledgers()) {
            var holders = ledger.account().holderShares();
            if (inheritances.containsKey(ledger.account().getId())
                    || !holders.keySet().stream().allMatch(p -> events.diesIn(p, year))) {
                continue;
            }
            Money balance = ledger.balance();
            for (var deceased : leaving) {
                if (holders.containsKey(deceased)) {
                    cashLeaves |= ledger == books.cashFlowAccount();
                    Money held = balance.minus(books.booked()
                                    .deathBenefitsToOthers(
                                            ledger.account().getId(), deceased, events.getDeath(deceased)))
                            .atLeastZero();
                    books.toEstate(
                            ledger,
                            held.times(getRequired(holders, deceased)).toMoney(Precision.CENTS, RoundingMode.HALF_UP),
                            deceased,
                            yearEnd);
                }
            }
        }
        if (!cashLeaves) {
            for (var deceased : leaving) {
                books.toEstate(
                        books.cashFlowAccount(), paidToDeceased.getOrDefault(deceased, Money.ZERO), deceased, yearEnd);
            }
        }
    }

    YearStep passOn() {
        return (_, books, _) ->
                accounts.passOn(books, books.report().getDeaths().inheritances());
    }

    /**
     * What a final return's refund, and what the province owes on its top-up to the GIS (ProvincialGisAdjustment.determine, paid in
     * January), add to the probate at a death with a survivor, paid with the refund on its balance-due day
     * (PersonLedger.probateDue): what CRA and the province owe the deceased was theirs at the death, so it's in the
     * value of the estate (the province's probate tax), known only once the year's tax is done. At the
     * last death the estate's probate includes them (the projection's Estates).
     */
    YearStep probateOnRefund() {
        return (context, books, _) -> {
            if (lastDeath(context)) {
                return;
            }
            Year year = context.year();
            var balances = books.report().getTax().balances();
            var later = books.report().getDeaths().probateLater();
            books.report().getDeaths().estates().forEach((person, values) -> {
                if (context.events().estateLeavesHousehold(person)) {
                    books.person(person).settledByEstate();
                    return;
                }
                var due = later.getOrDefault(person, PersonLedger.ProbateDue.NONE);
                books.person(person).probateDue(due);
                Money owed = balances.getOrDefault(person, Money.ZERO)
                        .negate()
                        .atLeastZero()
                        .plus(books.report().getSupplementsOwed().getOrDefault(person, Money.ZERO));
                if (!owed.isPositive()) {
                    return;
                }
                var taxpayer = context.timeline().getPerson(person);
                var province = taxpayer.provinceIn(year);
                var grant = ProbateTax.Grant.of(taxpayer, context.events().getDeath(person));
                var with = probate.on(province, values, owed, grant);
                Money more = with.tax()
                        .minus(probate.on(province, values, Money.ZERO, grant).tax());
                if (more.isPositive()) {
                    books.person(person)
                            .probateDue(due.toBuilder()
                                    .amount(more)
                                    .paid(with.paid())
                                    .tables(due.tables().plus(with.tables()))
                                    .build());
                }
            });
        };
    }

    private Map<PersonId, EstateAssets> estates(YearContext context, YearBooks books) {
        var estates = new LinkedHashMap<>(accounts.estates(context, books));
        Year year = context.year();
        context.timeline().people().stream()
                .filter(p -> context.events().diesIn(p.getId(), year))
                .forEach(p -> estates.put(
                        p.getId(),
                        estates.getOrDefault(p.getId(), EstateAssets.NONE)
                                .plus(realEstateAtDeath
                                        .getOrDefault(p.getId(), RealEstateAtDeath.NONE)
                                        .assets())));
        return estates;
    }

    /**
     * The gains on real estate deemed sold at a death with a survivor, on the final return: the household's tax settles
     * them as any, the heir keeping the property paying the estate's debts from the household's cash. At the last death
     * the estate pays them from what it holds, so they're reported, not booked (the plan ends).
     */
    private void bookRealEstateGains(YearContext context, YearBooks books, LocalDate yearEnd) {
        if (lastDeath(context)) {
            return;
        }
        context.timeline().people().stream()
                .filter(p -> context.events().diesIn(p.getId(), context.year()))
                .forEach(p -> {
                    Money gain = realEstateAtDeath
                            .getOrDefault(p.getId(), RealEstateAtDeath.NONE)
                            .gain();
                    if (!gain.isZero()) {
                        books.booked()
                                .book(HouseholdFlow.RealEstateGainAtDeath.builder()
                                        .date(yearEnd)
                                        .amount(gain)
                                        .personId(p.getId())
                                        .build());
                    }
                });
    }

    /**
     * Each will's gifts to charities at a death with a survivor (ITA s. 118.1(4.1)(a)), which the estate pays out of
     * what passes to them, from the cash-flow account, on the day probate is applied for, as the probate
     * is (a planner's convention, docs/model/estates.md): on December 31 where that's in the year, else in the next
     * year, through PersonLedger.giftByWillDue. An estate leaving the household pays them from what it takes (its
     * afterTaxEstate), and the last death's estate from all that's left, so neither is paid here.
     */
    private static void payGiftsByWill(YearContext context, YearBooks books, LocalDate yearEnd) {
        if (lastDeath(context)) {
            return;
        }
        var events = context.events();
        for (var person : context.timeline().people()) {
            var id = person.getId();
            if (!events.diesIn(id, context.year()) || events.estateLeavesHousehold(id)) {
                continue;
            }
            Money gifts = context.charitableGiftsByWill().get(id);
            if (gifts == null) {
                continue;
            }
            LocalDate death = events.getDeath(id);
            var applied = ProbateTax.Grant.of(person, death).applied();
            var gift = HouseholdFlow.GiftByWill.builder()
                    .date(applied)
                    .amount(gifts)
                    .personId(id)
                    .build();
            if (applied.isAfter(yearEnd)) {
                books.person(id).giftByWillDue(gift);
            } else {
                books.booked().book(gift.toBuilder().date(yearEnd).build());
                books.pay(gifts, books.cashFlowAccount(), yearEnd, FlowOrigin.MANDATORY);
            }
        }
    }

    private static boolean lastDeath(YearContext context) {
        Year next = context.year().plusYears(1);
        return context.timeline().people().stream()
                .noneMatch(p -> context.events().isAlive(p.getId(), next));
    }

    /**
     * Probate on each estate's primary-will part. With a survivor it's paid from the cash-flow account (out of what's
     * passing on) when the province has it paid, with the application for probate: on December 31 where
     * the application is made on the death, else in the next year (laterProbate, through PersonLedger.probateDue); what
     * the final return's refund adds to it later (probateOnRefund). At the last death the estate settles it from all
     * that's left, real estate too, so it's reported, not paid (the plan ends).
     */
    private Map<PersonId, Money> payProbate(
            YearContext context,
            YearBooks books,
            Map<PersonId, EstateAssets> estates,
            LocalDate yearEnd,
            Map<PersonId, PersonLedger.ProbateDue> later) {
        Year year = context.year();
        var paid = new LinkedHashMap<PersonId, Money>();
        estates.forEach((person, values) -> {
            var taxpayer = context.timeline().getPerson(person);
            var assessed = probate.on(
                    taxpayer.provinceIn(year),
                    values,
                    Money.ZERO,
                    ProbateTax.Grant.of(taxpayer, context.events().getDeath(person)));
            Money tax = assessed.tax();
            paid.put(person, tax);
            if (!tax.isPositive() || lastDeath(context) || context.events().estateLeavesHousehold(person)) {
                books.booked().read(assessed.tables());
            } else if (assessed.paid().isAfter(yearEnd)) {
                books.booked().read(assessed.tables());
                later.put(
                        person,
                        PersonLedger.ProbateDue.builder()
                                .deposit(tax)
                                .depositPaid(assessed.paid())
                                .amount(Money.ZERO)
                                .tables(assessed.tables())
                                .build());
            } else {
                books.booked()
                        .book(HouseholdFlow.Probate.builder()
                                .date(yearEnd)
                                .amount(tax)
                                .personId(person)
                                .tables(assessed.tables())
                                .build());
                books.pay(tax, books.cashFlowAccount(), yearEnd, FlowOrigin.TAX);
            }
        });
        return paid;
    }
}
