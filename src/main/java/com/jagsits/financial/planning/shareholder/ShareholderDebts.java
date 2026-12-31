package com.jagsits.financial.planning.shareholder;

import static java.util.Comparator.comparing;
import static java.util.Objects.requireNonNull;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.SharedMutable;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.id.UnresolvedId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.association.AssociationResponse;
import com.jagsits.financial.personal.shareholder.RepaymentWindows;
import com.jagsits.financial.personal.shareholder.ShareholderDebtCalculator;
import com.jagsits.financial.personal.shareholder.ShareholderDebtRequest;
import com.jagsits.financial.personal.shareholder.ShareholderDebtResponse;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.household.income.Income;
import com.jagsits.financial.planning.person.OutsidePerson;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.trust.Trust;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * What people (shareholders and persons connected with them, ITA s. 15(2)(b), (2.1), s. 80.4(2)(b), (8)) owe the
 * plan corporations (DUE_FROM_SHAREHOLDER), over the plan, as the shareholder debts calculator works it out: what's
 * lent during the plan, while the borrower lives and the corporation runs (none after); each debt is called at the
 * borrower's death, or on the corporation's last day before it (its closing, or the day before an earlier estate winds
 * it up, LifeEvents.findLastDay), if that's in the plan.
 */
public final class ShareholderDebts {
    private final List<Lent> advances = new ArrayList<>();
    private final List<Repaid> repayments = new ArrayList<>();
    private final List<Benefit> benefits = new ArrayList<>();
    private final List<Included> included = new ArrayList<>();
    private final List<InterestPaid> interestPaid = new ArrayList<>();

    /** @param incomes the dated plan's, those a repayment is set off against among them */
    public ShareholderDebts(
            List<Corporation> corporations,
            List<Account> accounts,
            List<Income> incomes,
            List<Trust> trusts,
            List<Taxpayer> taxpayers,
            List<OutsidePerson> outsidePeople,
            Timeline timeline,
            LifeEvents events,
            Associations associations,
            ShareholderDebtCalculator calculator) {
        var context = ConnectionContext.builder()
                .trusts(trusts.stream().collect(toMap(Trust::getId, identity(), (a, _) -> a)))
                .taxpayers(taxpayers.stream().collect(toMap(Taxpayer::getId, identity(), (a, _) -> a)))
                .outsideRelated(outsidePeople.stream()
                        .collect(toMap(OutsidePerson::getId, p -> Set.copyOf(p.getRelatedPersonIds()), (a, _) -> a)))
                .events(events)
                .associations(associations)
                .build();
        var runContext = RunContext.builder()
                .accounts(accounts)
                .incomes(incomes)
                .timeline(timeline)
                .connections(context)
                .calculator(calculator)
                .build();
        for (int i = 0; i < corporations.size(); i++) {
            var corporation = corporations.get(i);
            for (var account : corporation.dueFromShareholders()) {
                String field = "corporations[" + i + "].accounts["
                        + corporation.getAccounts().indexOf(account) + "]";
                run(corporation, account, field, runContext);
            }
        }
        advances.sort(comparing(Lent::date));
        repayments.sort(comparing(Repaid::date));
        benefits.sort(comparing(Benefit::date));
        included.sort(comparing(Included::date));
        interestPaid.sort(comparing(InterestPaid::date));
    }

    /** What's lent during the plan, each from the corporation's cash to the borrower's chequing account. */
    public List<Lent> advances() {
        return List.copyOf(advances);
    }

    public List<Repaid> repayments() {
        return List.copyOf(repayments);
    }

    /**
     * Each borrower's interest benefit for each year, booked on December 31 (on the day a death or a closing calls the
     * debt, in its year).
     */
    public List<Benefit> benefits() {
        return List.copyOf(benefits);
    }

    /**
     * What of each advance lent in the plan's years is still owed when its window closes (s. 15(2.6)): income for the
     * year it was lent (s. 15(2)), booked on its December 31. The plan's repayments are known when that year's return
     * is filed, so it's filed with them, nothing reassessed (CRA Folio S3-F1-C2 para. 2.34: the borrower files on what
     * they expect to repay).
     */
    public List<Included> included() {
        return List.copyOf(included);
    }

    /** The interest each borrower pays, from their chequing account to the corporation, by the debt's call. */
    public List<InterestPaid> interestPaid() {
        return List.copyOf(interestPaid);
    }

    @Builder(toBuilder = true)
    private record RunContext(
            @SharedMutable("transient read-once parameter record")
            List<Account> accounts,

            @SharedMutable("transient read-once parameter record")
            List<Income> incomes,

            Timeline timeline,
            ConnectionContext connections,
            ShareholderDebtCalculator calculator) {

        RunContext {
            requireNonNull(accounts);
            requireNonNull(incomes);
            requireNonNull(timeline);
            requireNonNull(connections);
            requireNonNull(calculator);
        }
    }

    private void run(Corporation corporation, DueFromShareholderAccount account, String field, RunContext run) {
        var accounts = run.accounts();
        var incomes = run.incomes();
        var timeline = run.timeline();
        var context = run.connections();
        var calculator = run.calculator();
        var events = context.events();
        CorporationId corporationId = corporation.getId();
        LocalDate start = timeline.startDate();
        LocalDate last = Years.lastDay(timeline.getLastYear());
        PersonId borrower = account.getShareholderId();
        LocalDate death = events.getDeath(borrower);
        var call = DebtCall.builder()
                .start(start)
                .last(last)
                .death(death)
                .closing(events.findLastDay(corporationId).orElse(null))
                .lenderTaxYearEnd(corporation.findTaxYearEnd().orElse(null))
                .build();
        refuseOnTheCall(account, call, field);
        LocalDate called = call.called();
        boolean calledInPlan = call.calledInPlan();
        var lent = account.getAdvances().stream()
                .filter(a -> a.findDate()
                        .filter(day -> day.isAfter(called) || day.isAfter(last))
                        .isEmpty())
                .toList();
        var connections = new HashMap<LocalDate, ShareholderDebtRequest.Connection>();
        var paid = account.getInterestPaid().stream().filter(call::counts).toList();
        var response = calculator.calculate(ShareholderDebtRequests.of(
                call,
                connections.computeIfAbsent(start, d -> context.on(corporationId, borrower, d)),
                lent,
                d -> connections.computeIfAbsent(d, day -> context.on(corporationId, borrower, day)),
                account.getRepayments(),
                paid));
        refuseOwedBeforeThePlan(account, lent, response, start, field);
        var from = ShareholderLoans.chequing(accounts, borrower);
        boolean estateLeaves = events.estateLeavesHousehold(borrower);
        paid.stream()
                .filter(p -> p.getAmount().isPositive())
                .forEach(p -> interestPaid.add(interestPaid(corporation, account, p, last)
                        .date(p.getDate())
                        .amount(p.getAmount())
                        .paidInPlan(!p.getDate().isAfter(last))
                        .corporationId(corporationId)
                        .accountId(account.getId())
                        .shareholderId(borrower)
                        .from(payer(p.getDate(), death, from, accounts, estateLeaves))
                        .build()));
        lent.forEach(a -> a.findDate()
                .filter(day -> a.getAmount().isPositive())
                .ifPresent(day -> advances.add(Lent.builder()
                        .date(day)
                        .amount(a.getAmount())
                        .corporationId(corporationId)
                        .accountId(account.getId())
                        .to(from)
                        .build())));
        var sources = sources(account, incomes, field + ".repayments", from, call);
        var made = account.getRepayments().stream()
                .filter(r -> !r.isPartOfASeries() && r.getAmount().isPositive())
                .filter(r -> !r.getDate().isAfter(calledInPlan ? called : last))
                .sorted(comparing(DueFromShareholderAccount.Repayment::getDate))
                .iterator();
        for (var r : response.repayments()) {
            // Each repayment the calculator gives but the call is one made, in date order.
            var paidFrom = !r.called() && made.hasNext() ? sources.get(made.next()) : from;
            repayments.add(Repaid.builder()
                    .date(r.date())
                    .deductible(r.deductible())
                    .other(r.other())
                    .corporationId(corporationId)
                    .accountId(account.getId())
                    .shareholderId(borrower)
                    .from(paidFrom == null ? from : paidFrom)
                    .build());
        }
        // A series' repayment is paid, but repays nothing for s. 15(2) (the calculator leaves it out): none deducted.
        account.getRepayments().stream()
                .filter(r -> r.isPartOfASeries() && r.getAmount().isPositive())
                .filter(r -> !r.getDate().isAfter(calledInPlan ? called : last))
                .forEach(r -> repayments.add(Repaid.builder()
                        .date(r.getDate())
                        .deductible(Money.ZERO)
                        .other(r.getAmount())
                        .corporationId(corporationId)
                        .accountId(account.getId())
                        .shareholderId(borrower)
                        .from(from)
                        .build()));
        response.advances().stream()
                .filter(a -> !a.year().isBefore(timeline.getStartYear())
                        && a.included().isPositive())
                .forEach(a -> included.add(Included.builder()
                        .date(Years.lastDay(a.year()))
                        .amount(a.included())
                        .personId(borrower)
                        .corporationId(corporationId)
                        .build()));
        response.benefits()
                .forEach(b -> benefits.add(Benefit.builder()
                        .date(b.date())
                        .amount(b.amount())
                        .personId(borrower)
                        .corporationId(corporationId)
                        .tables(response.engine().tablesUsed())
                        .build()));
    }

    @Builder
    private record Interest(PersonId personId, @Nullable Rate value) {}

    @Builder
    private record ConnectionFlags(boolean shareholder, boolean notAtArmsLength, boolean affiliated) {}

    @Builder
    private record ConnectionContext(
            Map<TrustId, Trust> trusts,
            Map<PersonId, Taxpayer> taxpayers,
            Map<PersonId, Set<PersonId>> outsideRelated,
            LifeEvents events,
            Associations associations) {

        ConnectionContext {
            trusts = Maps.copyOf(trusts);
            taxpayers = Maps.copyOf(taxpayers);
            outsideRelated = Maps.copyOf(outsideRelated);
        }

        /**
         * Who the borrower is to {@code lender} on {@code day} under ITA ss. 15(2), (2.1), 80.4(2), (8): direct
         * shareholder or shareholder of a related corporation, or not dealing at arm's length with or affiliated with
         * a shareholder (individual, corporation, trust, or estate) of {@code lender} or a corporation related to it.
         */
        ShareholderDebtRequest.Connection on(CorporationId lender, PersonId borrower, LocalDate day) {
            var response = associations.duringDay(day).orElse(null);
            if (response == null) {
                return ShareholderDebtRequest.Connection.builder().build();
            }
            var relevant = new LinkedHashSet<CorporationId>();
            relevant.add(lender);
            var lenderInfo = response.corporations().get(lender);
            if (lenderInfo != null) {
                relevant.addAll(lenderInfo.relatedCorporations());
            }
            var spouses = events.affiliatedSpousesOn(borrower, day);
            boolean shareholder = false;
            boolean notAtArmsLength = false;
            boolean affiliated = false;
            for (var corpId : relevant) {
                var shares = associations.duringDayShareholdings(corpId, day).orElse(null);
                if (shares == null) {
                    continue;
                }
                var holders = shares.getShareholders().stream()
                        .filter(h -> h.getShares().signum() > 0)
                        .map(Shareholding::getHolderId)
                        .distinct()
                        .toList();
                for (var holderId : holders) {
                    var flags = ofHolder(holderId, borrower, day, spouses, response);
                    shareholder |= flags.shareholder();
                    notAtArmsLength |= flags.notAtArmsLength();
                    affiliated |= flags.affiliated();
                }
            }
            return ShareholderDebtRequest.Connection.builder()
                    .shareholder(shareholder)
                    .notAtArmsLength(notAtArmsLength)
                    .affiliated(affiliated)
                    .build();
        }

        private ConnectionFlags ofHolder(
                PartyId holderId,
                PersonId borrower,
                LocalDate day,
                Set<PersonId> spouses,
                AssociationResponse response) {
            return switch (holderId) {
                case PersonId s ->
                    borrower.equals(s)
                            ? ConnectionFlags.builder().shareholder(true).build()
                            : ConnectionFlags.builder()
                                    .notAtArmsLength(events.isRelatedOn(borrower, s, day))
                                    .affiliated(spouses.contains(s))
                                    .build();
                case CorporationId h -> corporationFlags(h, borrower, spouses, response);
                case TrustId t -> trustFlags(t, borrower, day, spouses, response);
                case UnresolvedId u -> throw new IllegalStateException("Unresolved holder " + u);
            };
        }

        private ConnectionFlags corporationFlags(
                CorporationId h, PersonId borrower, Set<PersonId> spouses, AssociationResponse response) {
            var info = response.corporations().get(h);
            if (info == null) {
                return ConnectionFlags.builder().build();
            }
            boolean affiliated = info.affiliatedPersons().contains(borrower)
                    || info.controlledBy().stream()
                            .flatMap(List::stream)
                            .flatMap(p -> p.findPerson().stream())
                            .anyMatch(p -> p.equals(borrower) || spouses.contains(p));
            return ConnectionFlags.builder()
                    .notAtArmsLength(info.notAtArmsLengthPersons().contains(borrower))
                    .affiliated(affiliated)
                    .build();
        }

        /**
         * A plan trust's: a living beneficiary who is the borrower or related to them (s. 251(1)(b)), or a corporate
         * one the day's association answer has (one closed is in none) whose flags for the borrower are set: one not
         * dealing at arm's length with the borrower is beneficially interested in the trust ((b)), and a borrower
         * affiliated with it is affiliated with the trust, a family trust's beneficiary being a majority-interest
         * beneficiary (s. 251.1(1)(g)(ii), (4)(d)).
         */
        private ConnectionFlags trustFlags(
                TrustId t, PersonId borrower, LocalDate day, Set<PersonId> spouses, AssociationResponse response) {
            var trust = trusts.get(t);
            if (trust != null) {
                var living = trust.getBeneficiaries().stream()
                        .filter(b -> b.getBeneficiaryId()
                                .findPerson()
                                .map(person -> isAliveOn(person, day))
                                .orElse(false))
                        .toList();
                var corporate = trust.getBeneficiaries().stream()
                        .flatMap(b -> b.getBeneficiaryId().findCorporation().stream())
                        .map(c -> corporationFlags(c, borrower, spouses, response))
                        .toList();
                boolean notAtArmsLength = living.stream()
                                .anyMatch(b -> borrower.equals(b.getBeneficiaryId())
                                        || events.isRelatedOn(
                                                borrower, b.getBeneficiaryId().requirePerson(), day))
                        || corporate.stream().anyMatch(ConnectionFlags::notAtArmsLength);
                boolean affiliated = isAffiliatedWithTrust(trust, living, borrower, spouses)
                        || corporate.stream().anyMatch(ConnectionFlags::affiliated);
                return ConnectionFlags.builder()
                        .notAtArmsLength(notAtArmsLength)
                        .affiliated(affiliated)
                        .build();
            }
            var deceased = events.findDeceasedOf(t).orElse(null);
            if (deceased == null) {
                return ConnectionFlags.builder().build();
            }
            if (events.giftOverTakesEffect(deceased)) {
                var giftOver = Optional.ofNullable(taxpayers.get(deceased))
                        .map(Taxpayer::getGiftOverBeneficiaries)
                        .orElse(List.of())
                        .stream()
                        .filter(b -> isAliveOn(b.getId(), day))
                        .toList();
                boolean notAtArmsLength = giftOver.stream()
                        .anyMatch(b -> borrower.equals(b.getId())
                                || events.isRelatedOn(borrower, b.getId(), day)
                                || isOutsideRelated(b.getId(), borrower));
                boolean affiliated = isMajorityInterest(
                        giftOver.stream()
                                .map(b -> Interest.builder()
                                        .personId(b.getId())
                                        .value(b.findInterestValue().orElse(null))
                                        .build())
                                .toList(),
                        borrower,
                        spouses);
                return ConnectionFlags.builder()
                        .notAtArmsLength(notAtArmsLength)
                        .affiliated(affiliated)
                        .build();
            }
            var heirs = events.estateHeirs(deceased).stream()
                    .filter(h -> isAliveOn(h, day))
                    .toList();
            boolean notAtArmsLength =
                    heirs.stream().anyMatch(h -> borrower.equals(h) || events.isRelatedOn(borrower, h, day));
            boolean affiliated = isMajorityInterest(
                    heirs.stream()
                            .map(h -> Interest.builder().personId(h).build())
                            .toList(),
                    borrower,
                    spouses);
            return ConnectionFlags.builder()
                    .notAtArmsLength(notAtArmsLength)
                    .affiliated(affiliated)
                    .build();
        }

        private boolean isAliveOn(PersonId person, LocalDate day) {
            return events.findBirthDate(person).filter(b -> b.isAfter(day)).isEmpty()
                    && events.findDeath(person).filter(d -> d.isBefore(day)).isEmpty();
        }

        private boolean isOutsideRelated(PersonId beneficiary, PersonId borrower) {
            return outsideRelated.getOrDefault(beneficiary, Set.of()).contains(borrower)
                    || outsideRelated.getOrDefault(borrower, Set.of()).contains(beneficiary);
        }

        private static boolean isAffiliatedWithTrust(
                Trust trust, List<Trust.Beneficiary> living, PersonId borrower, Set<PersonId> spouses) {
            if (!trust.getTrustType().isLifetimeBenefit()) {
                return living.stream()
                        .anyMatch(b -> borrower.equals(b.getBeneficiaryId()) || spouses.contains(b.getBeneficiaryId()));
            }
            if (living.stream()
                    .anyMatch(b -> b.isIncome()
                            && (borrower.equals(b.getBeneficiaryId()) || spouses.contains(b.getBeneficiaryId())))) {
                return true;
            }
            return isMajorityInterest(
                    living.stream()
                            .filter(Trust.Beneficiary::isCapital)
                            .map(b -> Interest.builder()
                                    .personId(b.getBeneficiaryId().requirePerson())
                                    .value(b.findInterestValue().orElse(null))
                                    .build())
                            .toList(),
                    borrower,
                    spouses);
        }

        private static boolean isMajorityInterest(List<Interest> interests, PersonId borrower, Set<PersonId> spouses) {
            if (interests.isEmpty()) {
                return false;
            }
            BigDecimal left = BigDecimal.ONE;
            int unvalued = 0;
            for (var interest : interests) {
                if (interest.value() != null) {
                    left = left.subtract(interest.value().value());
                } else {
                    unvalued++;
                }
            }
            BigDecimal each = unvalued == 0
                    ? BigDecimal.ZERO
                    : left.max(BigDecimal.ZERO).divide(BigDecimal.valueOf(unvalued), MathContext.DECIMAL128);
            BigDecimal total = BigDecimal.ZERO;
            BigDecimal held = BigDecimal.ZERO;
            for (var interest : interests) {
                BigDecimal weight = interest.value() != null ? interest.value().value() : each;
                total = total.add(weight);
                if (interest.personId().equals(borrower) || spouses.contains(interest.personId())) {
                    held = held.add(weight);
                }
            }
            return total.signum() > 0 && held.multiply(BigDecimal.TWO).compareTo(total) > 0;
        }
    }

    /**
     * The account each repayment is paid from: one set off against a dividend or salary, the account that income is
     * paid into, on its day, so only what's left of the payment reaches the person (a set-off of more than the payment
     * repays the rest in cash from that account, still a repayment within s. 15(2.6)); the others, their chequing
     * account. The income must pay on the repayment's day, a fact only the dated plan shows.
     */
    private static Map<DueFromShareholderAccount.Repayment, AccountId> sources(
            DueFromShareholderAccount account, List<Income> incomes, String field, AccountId chequing, DebtCall call) {
        var sources = new IdentityHashMap<DueFromShareholderAccount.Repayment, AccountId>();
        var made = account.getRepayments();
        for (int k = 0; k < made.size(); k++) {
            var repayment = made.get(k);
            var named = repayment.findSetOffAgainst();
            if (named.isEmpty()) {
                sources.put(repayment, chequing);
                continue;
            }
            var income = incomes.stream()
                    .filter(n -> n.getId().equals(named.get()))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("Income " + named.get() + " isn't in the plan"));
            LocalDate until = Stream.of(
                            income.findEndDate().orElse(income.getStartDate()),
                            call.death(),
                            call.last(),
                            call.runsTo())
                    .min(LocalDate::compareTo)
                    .orElseThrow();
            LocalDate day = repayment.getDate();
            boolean paysThatDay = income.getFrequency()
                    .paymentDates(income.getStartDate())
                    .takeWhile(d -> !d.isAfter(until))
                    .anyMatch(day::equals);
            if (!paysThatDay && !day.isAfter(until)) {
                throw new InvalidRequestException(List.of(ValidationError.of(
                        field + "[" + k + "].setOffAgainst",
                        "must name an income paid on the repayment's day (" + day + ")")));
            }
            sources.put(repayment, income.getToAccountId());
        }
        return sources;
    }

    /**
     * An advance during the plan, from the corporation's cash into the borrower's chequing account (else the cash-flow
     * account).
     */
    @Builder(toBuilder = true)
    public record Lent(LocalDate date, Money amount, CorporationId corporationId, AccountId accountId, AccountId to) {

        public Lent {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(accountId);
            requireNonNull(to);
        }
    }

    /**
     * A repayment, from the borrower's chequing account (else the cash-flow account) to the corporation.
     *
     * @param deductible what it repays of advances that were income (s. 20(1)(j))
     * @param other      what it repays of the rest
     */
    @Builder(toBuilder = true)
    public record Repaid(
            LocalDate date,
            Money deductible,
            Money other,
            CorporationId corporationId,
            AccountId accountId,
            PersonId shareholderId,
            AccountId from) {

        public Repaid {
            requireNonNull(date);
            requireNonNull(deductible);
            requireNonNull(other);
            requireNonNull(corporationId);
            requireNonNull(accountId);
            requireNonNull(shareholderId);
            requireNonNull(from);
        }

        public Money amount() {
            return deductible.plus(other);
        }
    }

    /**
     * The projection's own refusal on the dated plan, whose closing may follow a pension's start or a conversion: a
     * series' repayment not replaced in full by the call, interest paid by it but the estate's (DebtCall).
     */
    private static void refuseOnTheCall(DueFromShareholderAccount account, DebtCall call, String field) {
        var errors = new ArrayList<ValidationError>();
        var unreplaced = call.unreplaced(account);
        unreplaced.borrowings().stream()
                .sorted()
                .forEach(k -> errors.add(
                        ValidationError.of(field + ".advances[" + k + "].amount", DebtCall.UNREPLACED_BORROWING)));
        unreplaced.repayments().stream()
                .sorted()
                .forEach(k -> errors.add(ValidationError.of(
                        field + ".repayments[" + k + "].partOfASeries", DebtCall.unreplacedRepayment(call.runsTo()))));
        var interest = account.getInterestPaid();
        for (int k = 0; k < interest.size(); k++) {
            if (!call.allows(interest.get(k))) {
                errors.add(ValidationError.of(field + ".interestPaid[" + k + "].date", DebtCall.INTEREST_AFTER_CALL));
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    /**
     * The first advance lent before the start's year, by the calculator's order, whose window is open at the start and
     * that's still owed in part when it closes (its {@code included}): income for the year it was lent (s. 15(2)), a
     * year the plan doesn't run, so refused. The calculator's advances are the account's lent by the call or the end, a
     * series' borrowings left out, in its order ({@link RepaymentWindows#ORDER_LENT}).
     */
    private static void refuseOwedBeforeThePlan(
            DueFromShareholderAccount account,
            List<DueFromShareholderAccount.Advance> lent,
            ShareholderDebtResponse response,
            LocalDate start,
            String field) {
        var all = account.getAdvances();
        // By identity on purpose: two advances equal in value are two advances, each its own place in the order.
        @SuppressWarnings("ReferenceEquality")
        var asked = IntStream.range(0, all.size())
                .filter(i -> !all.get(i).isPartOfASeries())
                .filter(i -> lent.stream().anyMatch(a -> a == all.get(i)))
                .boxed()
                .toList();
        var order = asked.stream()
                .sorted(comparing(i -> ShareholderDebtRequests.advance(all.get(i)), RepaymentWindows.ORDER_LENT))
                .toList();
        for (int m = 0; m < order.size(); m++) {
            var advance = response.advances().get(m);
            if (advance.year().isBefore(Year.from(start))
                    && !advance.windowCloses().isBefore(start)
                    && advance.included().isPositive()) {
                int k = order.get(m);
                throw new InvalidRequestException(List.of(ValidationError.of(
                        field + ".advances[" + k + "]",
                        "must be repaid by " + advance.windowCloses() + " (ITA s. 15(2.6)): lent in " + advance.year()
                                + ", it's otherwise income for " + advance.year()
                                + " (s. 15(2)), which the plan can't reassess")));
            }
        }
    }

    /**
     * Who pays interest paid on {@code date}: the borrower's chequing account, theirs and then their estate's to the
     * year end of their death; after it, the estate pays as the household pays the deceased's other debts (the final
     * return's balance), from the cash-flow account, or, an estate leaving the household, outside its books (none).
     */
    private static @Nullable AccountId payer(
            LocalDate date, LocalDate death, AccountId chequing, List<Account> accounts, boolean estateLeaves) {
        if (!Year.from(date).isAfter(Year.from(death))) {
            return chequing;
        }
        return estateLeaves ? null : CashAccount.getCashFlowAccount(accounts).getId();
    }

    /**
     * When interest paid is the corporation's income (s. 12(3): interest "that accrues to it to the end of the year, or
     * becomes receivable or is received by it before the end of the year, to the extent that the interest was not
     * included in computing its income for a preceding taxation year"): at each of its year ends in the plan before
     * the day paid, what accrued to it less what was included before ({@link DueFromShareholderAccount.InterestPaid#includedBy});
     * the rest the day paid. What was included by its last year end before the start was in the last return. The
     * corporation's years come from it, so a December 31 corporation includes a year's interest paid after it at that
     * year's end, and a June 30 one January to June's at June 30 and the rest at the next year end or the day paid.
     */
    private static InterestPaid.InterestPaidBuilder interestPaid(
            Corporation corporation,
            DueFromShareholderAccount account,
            DueFromShareholderAccount.InterestPaid p,
            LocalDate last) {
        var accrued = new ArrayList<Accrued>();
        Money included = p.includedBy(account.getLastYearEnd());
        for (var year = corporation.taxYearContaining(account.getStart());
                year.end().isBefore(p.getDate()) && !year.end().isAfter(last);
                year = corporation.taxYearAfter(year)) {
            Money by = p.includedBy(year.end());
            if (by.isGreaterThan(included)) {
                accrued.add(Accrued.builder()
                        .date(year.end())
                        .income(by.minus(included))
                        .build());
                included = by;
            }
        }
        return InterestPaid.builder().accrued(accrued).income(p.getAmount().minus(included));
    }

    /**
     * Interest the borrower pays, from their chequing account (else the cash-flow account) to the corporation; after
     * the year of their death, their estate.
     *
     * @param accrued what of it is the corporation's income at its year ends in the plan before {@code date} (s. 12(3)),
     *     owed to it until paid
     * @param income what of it is the corporation's income on {@code date}: the rest, none of what was included at a
     *     year end, in the plan or before it
     * @param paidInPlan whether {@code date} is in the plan: the estate's after the last death is paid after it, the
     *     corporation's income booked, its cash not
     * @param from the household's account it's paid from; none: by an estate that left the household
     */
    @Builder(toBuilder = true)
    public record InterestPaid(
            List<Accrued> accrued,
            Money income,
            LocalDate date,
            Money amount,
            boolean paidInPlan,
            CorporationId corporationId,
            AccountId accountId,
            PersonId shareholderId,
            @Nullable AccountId from) {

        public Optional<AccountId> findFrom() {
            return Optional.ofNullable(from);
        }

        public InterestPaid {
            accrued = List.copyOf(accrued);
            requireNonNull(income);
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(corporationId);
            requireNonNull(accountId);
            requireNonNull(shareholderId);
        }
    }

    /** What of interest paid later is the corporation's income at its year end {@code date} (s. 12(3)). */
    @Builder(toBuilder = true)
    public record Accrued(LocalDate date, Money income) {

        public Accrued {
            requireNonNull(date);
            requireNonNull(income);
        }
    }

    /** What of an advance is included in the borrower's income for the year it was lent (s. 15(2)). */
    @Builder(toBuilder = true)
    public record Included(LocalDate date, Money amount, PersonId personId, CorporationId corporationId) {

        public Included {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
            requireNonNull(corporationId);
        }
    }

    @Builder(toBuilder = true)
    public record Benefit(
            LocalDate date, Money amount, PersonId personId, CorporationId corporationId, TablesUsed tables) {

        public Benefit {
            requireNonNull(date);
            requireNonNull(amount);
            requireNonNull(personId);
            requireNonNull(corporationId);
            requireNonNull(tables);
        }
    }
}
