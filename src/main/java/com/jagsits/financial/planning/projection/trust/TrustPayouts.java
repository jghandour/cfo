package com.jagsits.financial.planning.projection.trust;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.attribution.CorporateAttributionRequest;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.funding.TosiFree;
import com.jagsits.financial.planning.household.projector.AccountPlan.CorporateAttribution;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.household.projector.YearEndTax;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.shareholder.DesignatedPersons;
import com.jagsits.financial.planning.trust.Trust;
import com.jagsits.financial.planning.trust.TrustPayout;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What each trust pays its beneficiaries out of the dividends it receives, by its allocation, the day it receives them
 * (paid in the year, s. 104(24)): a taxpayer's into the household's cash-flow account, their income (s. 104(13)) of
 * the dividend's kind (s. 104(19)); a dependant's leaves the plan, as their own dividends do.
 */
public final class TrustPayouts {

    /** Receipts by day, payer and type. */
    private static final Comparator<TrustReceipt> ORDER = Comparator.comparing(TrustReceipt::date)
            .thenComparing(r -> r.payerId().value())
            .thenComparing(TrustReceipt::type);

    private TrustPayouts() {}

    /** The dividends among these flows paid to trusts, taken together by trust, payer, day and type, in their order. */
    static List<TrustReceipt> received(List<? extends CorporateFlow> flows) {
        var amounts = new LinkedHashMap<TrustReceipt, Money>();
        for (var flow : flows) {
            var trust = flow.findTrust();
            var type = flow.character().findDividendType();
            if (trust.isEmpty() || type.isEmpty()) {
                continue;
            }
            var key = TrustReceipt.builder()
                    .trustId(trust.get())
                    .payerId(flow.corporationId())
                    .date(flow.date())
                    .type(type.get())
                    .amount(Money.ZERO)
                    .build();
            amounts.merge(key, flow.amount(), Money::plus);
        }
        return amounts.entrySet().stream()
                .map(e -> e.getKey().toBuilder().amount(e.getValue()).build())
                .toList();
    }

    /**
     * The trusts' receipts as their payouts were decided, each on its day as received: a drawn capital dividend the
     * payer's year retyped past its CDA (CorporationsYear.retyped, a trust's part; retyped) as the capital dividend it
     * was paid as. A capital dividend is no income to pay out (s. 83(2)), so the trust paid nothing of it then; what its
     * payer's return makes taxable of it was neither paid nor payable in the year (s. 104(24)), so it's the trust's
     * income kept (s. 104(6) deducts none of it), and the beneficiaries' slips don't move. Unchanged where none was
     * retyped.
     */
    static List<TrustReceipt> asDecided(List<TrustReceipt> received, List<CorporationsYear> years) {
        var retyped = retyped(years);
        if (retyped.isEmpty()) {
            return received;
        }
        var amounts = new LinkedHashMap<TrustReceipt, Money>();
        received.forEach(r -> amounts.merge(r.key(), r.amount(), Money::plus));
        for (var r : retyped) {
            amounts.merge(r.key(), r.amount().negate(), Money::plus);
            amounts.merge(r.key().toBuilder().type(DividendType.CAPITAL).build(), r.amount(), Money::plus);
        }
        return amounts.entrySet().stream()
                .filter(e -> !e.getValue().isZero())
                .map(e -> e.getKey().toBuilder().amount(e.getValue()).build())
                .sorted(ORDER)
                .toList();
    }

    /**
     * What the payers' years paid the trusts taxable of the capital dividends drawn on them (CorporationsYear.retyped,
     * a trust's part), by trust, payer, day and the type it was paid instead, in their order: the trust's income kept
     * (asDecided).
     */
    static List<TrustReceipt> retyped(List<CorporationsYear> years) {
        var amounts = new LinkedHashMap<TrustReceipt, Money>();
        for (var year : years) {
            for (var retyped : year.retyped().entrySet()) {
                for (var part : retyped.getValue()) {
                    var trust = part.holderId() == null
                            ? null
                            : part.holderId().findTrust().orElse(null);
                    if (trust == null) {
                        continue;
                    }
                    var key = TrustReceipt.builder()
                            .trustId(trust)
                            .payerId(retyped.getKey())
                            .date(part.date())
                            .amount(Money.ZERO);
                    amounts.merge(
                            key.type(DividendType.ELIGIBLE).build(),
                            part.moved().eligible(),
                            Money::plus);
                    amounts.merge(
                            key.type(DividendType.NON_ELIGIBLE).build(),
                            part.moved().nonEligible(),
                            Money::plus);
                }
            }
        }
        return amounts.entrySet().stream()
                .filter(e -> !e.getValue().isZero())
                .map(e -> e.getKey().toBuilder().amount(e.getValue()).build())
                .sorted(ORDER)
                .toList();
    }

    /**
     * The trust's payouts out of its dividends received (a capital dividend is no income to pay out, s. 83(2)), what
     * s. 75(2) makes a contributor's taken out, as the spousal attribution calculator deems it: of what's paid a
     * beneficiary but split income (which s. 75(2) doesn't reach, s. 74.5(13)), and of what it keeps. A payer's
     * dividends of a day are paid out together: the trust's income from them, every type's, net of the interest kept
     * back out of them (netOfInterest), rounded down to the cent so no payout passes the income (s. 104(6)(b),
     * (13)(a)), each beneficiary's part of it by its allocation at the cent; its types are designations of that
     * payment (s. 104(19)), each type's part of it as the type's part of the income, unrounded, adding up to it and
     * within each type's income. So a payment's cash is the day's income from the payer alone, whatever its types; the
     * fraction is kept. What a payer retyped of its capital dividends to the trust since (asDecided) is kept whole, its
     * own part: income from the shares (s. 75(2)), the contributors' as any kept part is.
     *
     * @param received the year's dividends to the trust as decided (asDecided), one receipt per payer, day and type
     * @param retyped  what its payers' years retyped of them (TrustPayouts.retyped), one receipt per payer, day and type
     * @param free     each payer's TOSI-free years through the trust (Tosi.freeThroughTrusts)
     */
    private static PaidOrKept paidOrKept(
            Trust trust,
            List<TrustReceipt> received,
            List<TrustReceipt> retyped,
            DatedPlan plan,
            Map<CorporationId, TosiFree> free,
            TrustAttributions attributions) {
        var dependants =
                plan.request().getDependants().stream().map(Dependant::getId).toList();
        var paidOrKept = new ArrayList<@Nullable TrustPayout>();
        var parts = new ArrayList<ContributedProperty.Part>();
        var byPayment = new LinkedHashMap<TrustReceipt, List<TrustReceipt>>();
        for (var dividend : received) {
            if (dividend.type() != DividendType.CAPITAL && dividend.trustId().equals(trust.getId())) {
                byPayment
                        .computeIfAbsent(dividend.paymentKey(), _ -> new ArrayList<>())
                        .add(dividend);
            }
        }
        for (var dividends : byPayment.values()) {
            LocalDate date = dividends.getFirst().date();
            var alive =
                    payable(trust, dividends.getFirst().payerId(), date, plan, attributions.designatedPersonUnderAge());
            Year year = Year.from(date);
            // Where its payouts pass its income, the last round's T3 paying out only a share of each, none of a payout
            // is included in a beneficiary's split income past that share, nor any where the interest leaves the trust
            // no income, its share nil (s. 104(13), s. 74.5(13); docs/model/trusts.md, Payouts past trust income).
            boolean noIncome = attributions.incomeParts(trust.getId(), year).passed();
            var incomes = dividends.stream()
                    .map(d -> netOfInterest(trust, d, received, year, plan))
                    .toList();
            Money income = WorkingMoney.sum(incomes).toMoney(Precision.CENTS, RoundingMode.DOWN);
            var incomesAtTheCent = Money.atTheCent(incomes);
            var paid = trust.getAllocation().paid(trust.getId(), income, alive, dependants);
            var designated = new LinkedHashMap<PartyId, Money>();
            WorkingMoney ofTypesSoFar = WorkingMoney.ZERO;
            for (int i = 0; i < dividends.size(); i++) {
                var dividend = dividends.get(i);
                ofTypesSoFar = ofTypesSoFar.plus(incomes.get(i));
                boolean last = i == dividends.size() - 1;
                Money ofType = Money.ZERO;
                for (var beneficiary : paid.entrySet()) {
                    PartyId person = beneficiary.getKey();
                    // Each type's part of the payment as its part of the income, unrounded: at the cent, the types'
                    // parts can't always both make the payment and stay within each type's income.
                    Money upTo = last || !income.isPositive()
                            ? beneficiary.getValue()
                            : beneficiary
                                    .getValue()
                                    .proRata(ofTypesSoFar, WorkingMoney.sum(incomes))
                                    .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                    Money amount = upTo.minus(designated.getOrDefault(person, Money.ZERO));
                    designated.put(person, upTo);
                    ofType = ofType.plus(amount);
                    // A corporation is no specified individual (s. 120.4(1)): its payout is no one's split income.
                    boolean split = !noIncome
                            && person.findPerson()
                                    .map(p -> dependants.contains(p)
                                            || !getRequired(free, dividend.payerId())
                                                    .isFree(p, date))
                                    .orElse(false);
                    paidOrKept.add(payout(trust, dividend, person, amount)
                            .kind(kind(person, dependants))
                            .build());
                    parts.add(ContributedProperty.Part.builder()
                            .dividend(dividend)
                            .payee(person)
                            .amount(amount)
                            .splitIncome(split)
                            .build());
                }
                // What it keeps: no one is paid it.
                paidOrKept.add(null);
                parts.add(ContributedProperty.Part.builder()
                        .dividend(dividend)
                        .amount(incomesAtTheCent.get(i).minus(ofType).atLeastZero())
                        .build());
            }
        }
        int retypedFrom = parts.size();
        for (var dividend : retyped) {
            if (dividend.trustId().equals(trust.getId())) {
                paidOrKept.add(null);
                parts.add(ContributedProperty.Part.builder()
                        .dividend(dividend)
                        .amount(dividend.amount())
                        .retyped(true)
                        .build());
            }
        }
        var deemed = attributions.deemedIncomeOfThePerson(trust, parts, plan);
        var payouts = new ArrayList<TrustPayout>();
        var ofRetyped = new ArrayList<TrustPayout>();
        for (int i = 0; i < parts.size(); i++) {
            var whole = paidOrKept.get(i);
            var part = parts.get(i);
            if (whole == null) {
                var to = i < retypedFrom ? payouts : ofRetyped;
                deemed.get(i)
                        .forEach((contributor, amount) -> to.add(payout(trust, part.dividend(), contributor, amount)
                                .attributedBy(TrustPayout.AttributedBy.SUBSECTION_75_2)
                                .kind(TrustPayout.Kind.KEPT)
                                .build()));
                continue;
            }
            Money left = whole.amount();
            for (var contributor : deemed.get(i).entrySet()) {
                payouts.add(whole.toBuilder()
                        .taxpayerId(contributor.getKey())
                        .attributedBy(TrustPayout.AttributedBy.SUBSECTION_75_2)
                        .amount(contributor.getValue())
                        .build());
                left = left.minus(contributor.getValue());
            }
            payouts.add(whole.toBuilder().amount(left).build());
        }
        return PaidOrKept.builder()
                .payouts(payouts.stream().filter(p -> p.amount().isPositive()).toList())
                .ofRetyped(
                        ofRetyped.stream().filter(p -> p.amount().isPositive()).toList())
                .build();
    }

    /**
     * @param payouts   out of its dividends as decided, s. 75(2)'s taken out
     * @param ofRetyped what s. 75(2) makes the contributors' of what its payers retyped since, kept
     */
    @Builder
    private record PaidOrKept(List<TrustPayout> payouts, List<TrustPayout> ofRetyped) {
        PaidOrKept {
            payouts = List.copyOf(payouts);
            ofRetyped = List.copyOf(ofRetyped);
        }
    }

    /**
     * The beneficiaries the trust may pay on the day: alive, and not barred while a designated person
     * (`designatedPersonsExcluded`, s. 74.4(4)(c)).
     */
    static List<Trust.Beneficiary> payable(Trust trust, LocalDate date, DatedPlan plan, int designatedPersonUnderAge) {
        return trust.getBeneficiaries().stream()
                .filter(b -> b.getBeneficiaryId()
                        .findPerson()
                        .map(person -> isAlive(person, date, plan)
                                && (!trust.isDesignatedPersonsExcluded()
                                        || !isDesignated(person, date, plan, designatedPersonUnderAge)))
                        .orElseGet(() ->
                                exists(b.getBeneficiaryId().findCorporation().orElseThrow(), date, plan)))
                .toList();
    }

    /**
     * The beneficiaries the trust may pay out of the payer's dividends of the day ({@link #payable}): a corporation
     * neither the payer nor one holding its shares, directly or through other corporations (the owner's decision 3,
     * DividendsThroughTrusts.mayReceive): under EQUAL the others share its part, under SHARES its share is kept.
     */
    public static List<Trust.Beneficiary> payable(
            Trust trust, CorporationId payerId, LocalDate date, DatedPlan plan, int designatedPersonUnderAge) {
        var payable = payable(trust, date, plan, designatedPersonUnderAge);
        if (payable.stream()
                .noneMatch(b -> b.getBeneficiaryId().findCorporation().isPresent())) {
            return payable;
        }
        var receipts = plan.dividendsThroughTrusts();
        return payable.stream()
                .filter(b -> b.getBeneficiaryId()
                        .findCorporation()
                        .map(c -> receipts.mayReceive(c, payerId))
                        .orElse(true))
                .toList();
    }

    /**
     * The corporation exists on the day: not closed before it (closing on the day, it's paid that day, before its
     * winding-up's distribution), nor wound up by an earlier death's estate. A corporation is no designated person (s.
     * 74.5(5)), so the deed's designatedPersonsExcluded never bars it (s. 74.4(4) can't take its shareholders out).
     */
    public static boolean exists(CorporationId corporationId, LocalDate date, DatedPlan plan) {
        return plan.events()
                .findLastDay(corporationId)
                .map(last -> !date.isAfter(last))
                .orElse(true);
    }

    /**
     * The corporation's last day is before the year's end: it has no taxation year in which the trust's year ends, so s.
     * 104(19) can't designate what the trust pays it that year ("in the taxpayer's taxation year in which the particular
     * taxation year ends"), nor s. 104(13)(a) include it (docs/model/trusts.md).
     */
    static boolean ceasesBeforeTheYearEnds(CorporationId corporationId, Year year, DatedPlan plan) {
        return plan.events()
                .findLastDay(corporationId)
                .filter(last -> last.isBefore(Years.lastDay(year)))
                .isPresent();
    }

    /**
     * The dividend's part of the trust's income for the year: the year's interest on what was lent to it (s. 20(1)(c))
     * kept back to pay the lender, as s. 104(6)(b) deducts only what's payable out of the income (docs/model/trusts.md,
     * Conventions): out of the part of each of its taxable dividends s. 75(2) doesn't make a contributor's (openPart),
     * income s. 75(2) deems a contributor's not being the trust's to pay it out of, in date order until used up, a
     * day's alike: each payer's and type's dividend of the day one receipt, those known as the year starts and the
     * funding's together.
     */
    private static WorkingMoney netOfInterest(
            Trust trust, TrustReceipt dividend, List<TrustReceipt> order, Year year, DatedPlan plan) {
        Money interest = TrustLoans.interest(trust, year);
        if (!interest.isPositive()) {
            return dividend.amount().toWorking();
        }
        Ratio before = Ratio.ZERO;
        Ratio onTheDay = Ratio.ZERO;
        for (var r : order) {
            if (ofYear(r, trust, year)) {
                if (r.date().isBefore(dividend.date())) {
                    before = before.plus(openPart(trust, r, plan));
                } else if (r.date().equals(dividend.date())) {
                    onTheDay = onTheDay.plus(openPart(trust, r, plan));
                }
            }
        }
        Ratio left = Ratio.inDollars(interest).minus(before);
        if (!onTheDay.isPositive() || !left.isPositive()) {
            return dividend.amount().toWorking();
        }
        return WorkingMoney.ofDollars(Ratio.inDollars(dividend.amount())
                .minus(openPart(trust, dividend, plan).times(left.min(onTheDay).dividedBy(onTheDay))));
    }

    /**
     * The dividend's part s. 75(2) doesn't make a contributor's, exact in dollars (the share it reaches held so): the
     * interest is kept back out of it.
     */
    private static Ratio openPart(Trust trust, TrustReceipt dividend, DatedPlan plan) {
        return Ratio.inDollars(dividend.amount())
                .times(Ratio.ONE.minus(ContributedProperty.reached(trust, dividend, plan)));
    }

    /**
     * The trust's income from each payer's taxable dividends in the year, each net of the interest kept back out of it
     * (netOfInterest), as its payouts divide it.
     */
    static Map<CorporationId, Money> incomeByPayer(
            Trust trust, Year year, List<TrustReceipt> received, DatedPlan plan) {
        var incomes = new HashMap<CorporationId, WorkingMoney>();
        for (var r : received) {
            if (ofYear(r, trust, year)) {
                incomes.merge(r.payerId(), netOfInterest(trust, r, received, year, plan), WorkingMoney::plus);
            }
        }
        var atTheCent = new HashMap<CorporationId, Money>();
        incomes.forEach((payer, income) -> atTheCent.put(payer, income.toMoney(Precision.CENTS, RoundingMode.DOWN)));
        return atTheCent;
    }

    /** A taxable dividend to the trust in the year. */
    private static boolean ofYear(TrustReceipt r, Trust trust, Year year) {
        return r.type() != DividendType.CAPITAL
                && r.trustId().equals(trust.getId())
                && Year.from(r.date()).equals(year);
    }

    /** Paid to a taxpayer, a dependant or a corporation. */
    private static TrustPayout.Kind kind(PartyId beneficiary, List<PersonId> dependants) {
        if (beneficiary.findCorporation().isPresent()) {
            return TrustPayout.Kind.TO_CORPORATION;
        }
        return dependants.contains(beneficiary.requirePerson()) ? TrustPayout.Kind.TO_DEPENDANT : TrustPayout.Kind.PAID;
    }

    private static TrustPayout.TrustPayoutBuilder payout(
            Trust trust, TrustReceipt dividend, PartyId person, Money amount) {
        return TrustPayout.builder()
                .trustId(trust.getId())
                .payerId(dividend.payerId())
                .personId(person)
                .taxpayerId(person)
                .date(dividend.date())
                .type(dividend.type())
                .kind(TrustPayout.Kind.PAID)
                .amount(amount)
                // Decided once the attributions have moved it (decide).
                .income(amount);
    }

    /**
     * @param received the year's dividends to the trust as decided (asDecided), one receipt per payer, day and type
     * @param retyped  what its payers' years retyped of them since (TrustPayouts.retyped): none in a round's
     */
    @Builder(toBuilder = true)
    record Receipts(
            @SharedMutable("transient read-once parameter record")
            List<TrustReceipt> received,

            @SharedMutable("transient read-once parameter record")
            List<TrustReceipt> retyped) {

        static ReceiptsBuilder builder() {
            return new ReceiptsBuilder().retyped(List.of());
        }

        Receipts {
            requireNonNull(received);
            requireNonNull(retyped);
        }
    }

    /**
     * The trust's payouts of the year (TrustYears: its T3; TrustPaying: the household's), decided on its receipts:
     * out of each payer's dividends of a day ({@link #paidOrKept}, s. 75(2)'s taken out), then s. 74.3 and s. 56(4.1)
     * weighed over the year's dividends (the attribution calculators), then each one's split income and its part of the
     * trust's income. What s. 75(2) makes a contributor's of what its payers retyped since it decided them is theirs
     * whole, kept: s. 74.3 and s. 56(4.1) weigh the payouts as decided on the receipts as decided.
     */
    static Decided decided(
            Trust trust,
            Year year,
            List<TrustReceipt> received,
            DatedPlan plan,
            Map<CorporationId, TosiFree> free,
            TrustAttributions attributions) {
        return decided(
                trust,
                year,
                Receipts.builder().received(received).retyped(List.of()).build(),
                plan,
                free,
                attributions);
    }

    static Decided decided(
            Trust trust,
            Year year,
            Receipts receipts,
            DatedPlan plan,
            Map<CorporationId, TosiFree> free,
            TrustAttributions attributions) {
        var received = receipts.received();
        var retyped = receipts.retyped();
        var paidOrKept = paidOrKept(trust, received, retyped, plan, free, attributions);
        @Nullable LocalDate death = TrustYears.lifetimeBeneficiaryDeath(trust, plan);
        var ofRetyped = decide(paidOrKept.ofRetyped(), free, attributions, death, plan);
        var payouts = new ArrayList<>(decide(
                attributions.of(trust, year, paidOrKept.payouts(), received, plan, free),
                free,
                attributions,
                death,
                plan));
        payouts.addAll(ofRetyped);
        var unweighed = new ArrayList<>(paidOrKept.payouts());
        unweighed.addAll(paidOrKept.ofRetyped());
        return Decided.builder()
                .unweighed(unweighed)
                .payouts(payouts)
                .ofRetyped(ofRetyped)
                .build();
    }

    /**
     * @param unweighed its payouts out of each dividend, s. 75(2)'s taken out, before the year's weighing; what s.
     *     75(2) makes the contributors' of what was retyped since among them
     * @param payouts   its payouts as decided, those of what was retyped among them
     * @param ofRetyped what s. 75(2) makes the contributors' of what its payers retyped since it decided its payouts,
     *     kept, as decided: income with no money the household's books don't have (the trusts' next round adds it)
     */
    @Builder
    record Decided(List<TrustPayout> unweighed, List<TrustPayout> payouts, List<TrustPayout> ofRetyped) {

        Decided {
            unweighed = List.copyOf(unweighed);
            payouts = List.copyOf(payouts);
            ofRetyped = List.copyOf(ofRetyped);
        }
    }

    /**
     * Each payout with what of it is split income, a beneficiary's not free of TOSI or a dependant's (s. 104(19), s.
     * 120.4(1) "split income" (a)(i)), what of it is the trust's income (ofIncome), and whether it's for the individual
     * whose death s. 104(4)(a) fixes (TrustYears.thatDeath).
     */
    private static List<TrustPayout> decide(
            List<TrustPayout> payouts,
            Map<CorporationId, TosiFree> free,
            TrustAttributions attributions,
            @Nullable LocalDate death,
            DatedPlan plan) {
        var before = new HashMap<TrustIncomeParts.Slip, Money>();
        var decided = new ArrayList<TrustPayout>(payouts.size());
        for (var p : payouts) {
            // A corporation is no individual whose death s. 104(4)(a) fixes, nor a specified individual (s. 120.4(1)).
            boolean thatDeath = p.personId()
                    .findPerson()
                    .map(person -> TrustYears.thatDeath(person, death, plan))
                    .orElse(death == null);
            decided.add(p.toBuilder()
                    .split(p.beneficiarys() && !p.toCorporation() && (p.toDependant() || !isFree(p, free)))
                    .income(ofIncome(p, thatDeath, before, attributions))
                    .notDesignated(p.toCorporation()
                            && p.beneficiarys()
                            && ceasesBeforeTheYearEnds(
                                    p.personId().findCorporation().orElseThrow(), Year.from(p.date()), plan))
                    .individualWhoseDeathIsThatDeath(thatDeath)
                    .build());
        }
        return decided;
    }

    /**
     * A taxpayer's payout not free of TOSI that year is split income (s. 104(19), s. 120.4(1) "split income" (a)(i)),
     * as far as it is of the trust's income.
     */
    public static void addSplitIncome(List<TrustPayout> payouts, YearEndTax tax, Year year) {
        payouts.stream()
                .filter(p -> p.split() && !p.toDependant() && p.income().isPositive())
                .forEach(
                        p -> tax.addSplit(year, p.personId().requirePerson(), SplitDividends.of(p.type(), p.income())));
    }

    /**
     * The part of the payout that is of the trust's income (s. 104(13)(a), s. 104(6)(b) A), the rest a payment of
     * capital, no one's income: s. 75(2)'s the contributor's whole. Of a payout on its T3's allocation, its part of the
     * slip's (TrustIncomeParts), after those before it of the slip and type, in the order TrustYears.allocations adds
     * them.
     *
     * @param before what the year's payouts so far came to, by slip and type: added to
     */
    private static Money ofIncome(
            TrustPayout payout,
            boolean thatDeath,
            Map<TrustIncomeParts.Slip, Money> before,
            TrustAttributions attributions) {
        if (payout.contributors()) {
            return payout.amount();
        }
        var parts = attributions.incomeParts(payout.trustId(), Year.from(payout.date()));
        if (payout.kept()) {
            return parts.ofNoSlip(payout.amount());
        }
        var slip = TrustIncomeParts.Slip.of(payout.taxpayerId(), thatDeath, payout.type());
        Money paidBefore = before.getOrDefault(slip, Money.ZERO);
        before.put(slip, paidBefore.plus(payout.amount()));
        return parts.of(slip, paidBefore, payout.amount());
    }

    static boolean isFree(TrustPayout payout, Map<CorporationId, TosiFree> free) {
        return getRequired(free, payout.payerId()).isFree(payout.personId().requirePerson(), payout.date());
    }

    /**
     * The taxpayers' payouts, into the household's cash-flow account, each the income of whom the law makes it as far
     * as it is of the trust's income, the rest cash with no income; what the trust keeps or pays a dependant that s.
     * 75(2) makes a contributor's, income no money comes with.
     */
    public static List<HouseholdFlow.Scheduled> householdFlows(List<TrustPayout> payouts, DatedPlan plan) {
        AccountId cashFlow =
                CashAccount.getCashFlowAccount(plan.request().getAccounts()).getId();
        var flows = new ArrayList<HouseholdFlow.Scheduled>();
        payouts.stream()
                .filter(p -> (!p.toDependant() && !p.toCorporation()) || !p.beneficiarys())
                .forEach(p -> {
                    Money income = p.income();
                    // What s. 75(2) makes a contributor's of a corporation's payout is their income, the cash the
                    // corporation's (CorporateFlow.FromTrust).
                    if (p.kept() || p.toDependant() || p.toCorporation()) {
                        if (income.isPositive()) {
                            flows.add(HouseholdFlow.DeemedIncome.builder()
                                    .date(p.date())
                                    .amount(income)
                                    .personId(p.taxpayerId().requirePerson())
                                    .character(TaxCharacter.fromTrust(p.type()))
                                    .trustId(p.trustId())
                                    .trustSlipPart(p.slipPart())
                                    .build());
                        }
                        return;
                    }
                    if (income.isPositive()) {
                        flows.add(paid(p, income, cashFlow, TaxCharacter.fromTrust(p.type())));
                    }
                    Money capital = p.amount().minus(income);
                    if (capital.isPositive()) {
                        flows.add(paid(p, capital, cashFlow, TaxCharacter.NON_TAXABLE));
                    }
                });
        return flows;
    }

    private static HouseholdFlow.Income paid(TrustPayout p, Money amount, AccountId to, TaxCharacter character) {
        return HouseholdFlow.Income.builder()
                .date(p.date())
                .amount(amount)
                .toAccountId(to)
                .personId(p.taxpayerId().requirePerson())
                .gross(amount)
                .withheld(Money.ZERO)
                .deductions(TaxableAmounts.NONE)
                .origin(FlowOrigin.SCHEDULED)
                .character(character)
                .trustId(p.trustId())
                .trustSlipPart(character == TaxCharacter.NON_TAXABLE ? null : p.slipPart())
                .build();
    }

    /** The dividends the corporations paid trusts, as paid: each year's dated in it (CorporationsYear.calendarBooked). */
    static List<CorporateFlow> booked(List<CorporationsYear> years) {
        return years.stream()
                .flatMap(c -> c.calendarBooked().entrySet().stream()
                        .flatMap(e -> e.getValue().stream()
                                .filter(flow -> flow.corporationId().equals(e.getKey()))))
                .filter(flow -> flow.findTrust().isPresent()
                        && flow.character().findDividendType().isPresent())
                .toList();
    }

    /** The dividends the corporations paid trusts dated in the year, as paid. */
    public static List<CorporateFlow> booked(Year year, List<CorporationsYear> years) {
        return booked(years.stream().filter(c -> c.year().equals(year)).toList());
    }

    /** A designated person in respect of a taxpayer in the plan (s. 74.5(5)) on the day. */
    private static boolean isDesignated(PersonId person, LocalDate date, DatedPlan plan, int designatedPersonUnderAge) {
        return plan.request().getTaxpayers().stream()
                .anyMatch(t -> isDesignated(person, t.getId(), date, plan, designatedPersonUnderAge));
    }

    /** A designated person in respect of the individual (s. 74.5(5)) on the day. */
    static boolean isDesignated(
            PersonId person, PersonId individual, LocalDate date, DatedPlan plan, int designatedPersonUnderAge) {
        var birthDates = DesignatedPersons.birthDates(
                plan.request().getDependants(), plan.request().getTaxpayers());
        // One the plan gives no birth date is of age.
        LocalDate born = birthDates.getOrDefault(person, date.minusYears(designatedPersonUnderAge));
        return DesignatedPersons.isDesignatedOn(
                person, individual, date, plan.events(), born, designatedPersonUnderAge);
    }

    /**
     * The attribution terms with a trust's payouts out of the corporation to its designated persons in their split
     * income: dividends received by them (s. 104(19)), which reduce the deemed interest (s. 74.4(2)(g)). A dependant's
     * always is (CorporateAttributions.dependantsSplitIncome), though it leaves the plan.
     */
    public static List<CorporateAttribution> withSplitIncome(
            List<CorporateAttribution> terms, List<TrustPayout> payouts) {
        return terms.stream()
                .map(term -> {
                    var updated = term;
                    for (var person : term.designatedPersons().keySet()) {
                        updated = updated.withSplitIncome(
                                person,
                                payouts.stream()
                                        .filter(p -> p.split()
                                                && p.payerId().equals(term.corporationId())
                                                && p.personId().equals(person))
                                        .map(p -> CorporateAttributionRequest.Dividend.builder()
                                                .amount(p.income())
                                                .type(p.type())
                                                .build())
                                        .filter(d -> d.getAmount().isPositive())
                                        .toList());
                    }
                    return updated;
                })
                .toList();
    }

    /** A person alive on the day (isAlive), a corporation existing on it (exists). */
    static boolean isThere(PartyId beneficiary, LocalDate date, DatedPlan plan) {
        return beneficiary
                .findPerson()
                .map(person -> isAlive(person, date, plan))
                .orElseGet(() -> exists(beneficiary.findCorporation().orElseThrow(), date, plan));
    }

    /** A dependant from their birth through their {@code lifeExpectancy} year if set; a taxpayer through the day they die. */
    static boolean isAlive(PersonId person, LocalDate date, DatedPlan plan) {
        var dependant = plan.request().findDependant(person);
        if (dependant.isPresent()) {
            return !date.isBefore(dependant.get().getBirthDate())
                    && dependant.get().isAliveAfter(date.minusDays(1));
        }
        return !date.isAfter(plan.events().getDeath(person));
    }
}
