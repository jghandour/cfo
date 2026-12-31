package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SpousalLoanId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.attribution.CorporateAttributionCalculator;
import com.jagsits.financial.personal.attribution.SpousalAttributionCalculator;
import com.jagsits.financial.personal.registered.LumpSumWithholding;
import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.registered.TfsaLimits;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.common.AmountRule;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.funding.DrawdownPolicy;
import com.jagsits.financial.planning.household.loan.SpousalLoanYear;
import com.jagsits.financial.planning.household.projector.YearStep.YearContext;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.person.Timeline;
import java.time.LocalDate;
import java.time.Year;
import java.util.*;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

final class HouseholdBooks implements YearBooks {
    final Year year;
    final Timeline timeline;
    final HouseholdState state;
    final DividendLedger dividends;

    final YearContext context;
    final IncomeCaps caps;

    final YearSources sources;
    final HouseholdIncome householdIncome;
    final PaymentFunding funding;
    final AccountsYearReport report;
    final YearWarnings warnings;
    final BookedFlows booked;

    final YearRoom room;
    private final AccountMoves moves;
    private final HouseholdGrowth growth;
    private final Redeterminer redeterminer;
    private final List<PersonId> dependantIds;
    private final Set<PersonId> dependantIdSet;
    private final int latestRrspConversionAge;
    private @Nullable PersonId respBeneficiary;

    /**
     * What the year drew on the corporations' taxation years open past its last day (DividendLedger.drawnOnOpenYears),
     * with its shareholder loans' moves: what the next year's books start from.
     */
    EarlierDraws drawnOnOpenYears() {
        return dividends.drawnOnOpenYears().toBuilder()
                .loans(booked.loanMoves(sources.loansNotRepaid()))
                .build();
    }

    @Override
    public int latestRrspConversionAge() {
        return latestRrspConversionAge;
    }

    HouseholdBooks(
            Year year,
            HouseholdState state,
            DrawdownPolicy policy,
            YearIncome income,
            RrspRules rrspRules,
            LumpSumWithholding lumpSumWithholding,
            TfsaLimits tfsaLimits,
            List<AccountPlan.CorporateAttribution> attributions,
            CorporateAttributionCalculator attributionCalculator,
            SpousalAttributionCalculator spousalAttributionCalculator,
            Redeterminer redeterminer,
            EarlierDraws earlierDraws) {
        this.year = year;
        this.redeterminer = redeterminer;
        this.timeline = state.plan.timeline();
        this.state = state;
        this.dependantIds =
                state.plan.dependants().stream().map(Dependant::getId).toList();
        this.dependantIdSet = Set.copyOf(this.dependantIds);
        this.latestRrspConversionAge = rrspRules.latestConversionAge();
        state.spousalLoans.startYear(year);
        state.debts.startYear(year);
        var booked = new BookedFlows(
                state.ledgers.values().stream().map(HouseholdLedger::account).toList(), state.plan.trades(), year);
        this.booked = booked;
        if (!state.spousalLoans.isEmpty()) {
            booked.read(state.spousalLoans.tables());
        }
        var stages = new RetirementAccountStages(year, timeline, policy, state.plan.events());
        var ends = HouseholdIncome.attributionEnds(year, timeline.people(), state.plan.events());
        state.ledgers.values().forEach(l -> l.startYear(booked, stages.stageOf(l.account()), ends));
        state.ledgers
                .values()
                .forEach(l -> l.findPortfolio()
                        .ifPresent(
                                portfolio -> booked.openedProperties(l.account().getId(), portfolio, year.atDay(1))));
        state.plan.trades().take(state.ledgers.keySet(), LocalDate.MAX).forEach((held, days) -> {
            var ledger = getRequired(state.ledgers, held.account());
            ledger.addToCostBase(held, null, Money.sum(List.copyOf(days.values())));
        });
        this.room = new YearRoom(
                year,
                timeline,
                state.trackedRoomPeople,
                booked,
                state.tfsa,
                state.fhsa,
                state.rrsp,
                tfsaLimits.tablesUsed().plus(rrspRules.tablesUsed()));
        var context = YearContext.builder()
                .year(year)
                .timeline(timeline)
                .events(state.plan.events())
                .market(state.plan.market())
                .policy(policy)
                .earnings(state.plan.earnings())
                .plannedIncome(income)
                .stages(stages)
                .lossHarvesting(state.plan.lossHarvesting())
                .charitableGiftsByWill(state.plan.charitableGiftsByWill())
                .build();
        this.context = context;
        var incomeSoFar = new IncomeSoFar(context, booked);
        var caps = new IncomeCaps(
                year, policy.caps(), policy.gisCeiling(), state.plan.events(), incomeSoFar::of, incomeSoFar::gisOf);
        this.caps = caps;
        var dividends = new DividendLedger(
                year,
                state.plan.funding(),
                timeline,
                state.plan.events(),
                incomeSoFar::of,
                caps::findRoom,
                booked,
                state.cashFlowAccount.account().getId(),
                state.plan.tax(),
                earlierDraws,
                dependantIdSet,
                id -> cashAccountOf(id).account().getId());
        this.dividends = dividends;
        var withholding = new WithholdingTax(lumpSumWithholding, timeline);
        var identical = new IdenticalProperties(state.ledgers.values());
        var moves = new AccountMoves(
                state.cashFlowAccount, booked, identical, withholding, state.spousalLoans, state.debts);
        this.moves = moves;
        moves.onPaymentWithdrawal((from, balanceBefore, amount, date) -> {
            if (state.resp.isResp(from.account().getId())) {
                state.resp.recordWithdrawal(
                        from,
                        state.plan.tax(),
                        this,
                        RespBook.WithdrawalInput.builder()
                                .balanceBeforeWithdrawal(balanceBefore)
                                .year(year)
                                .amount(amount)
                                .date(date)
                                .preferredBeneficiary(respBeneficiary)
                                .build());
            }
        });
        var sources = new YearSources(
                state.ledgers.values(),
                state.plan.corporations(),
                state.plan.loans(),
                state.debts.drawdownSources(id -> getRequired(state.ledgers, id), moves),
                state.plan.funding(),
                context,
                moves,
                withholding,
                new WithdrawalWithholding(state.rrsp, timeline, state.plan.events(), booked),
                dividends.tiers(),
                year,
                earlierDraws,
                this::cashAccountOf,
                (accountId, date) -> {
                    Money respCap =
                            state.resp.isResp(accountId) ? state.resp.drawable(accountId, year, date, this) : null;
                    Money debtCap = state.debts.pledgedDrawableCap(
                            accountId, getRequired(state.ledgers, accountId).balance());
                    if (respCap == null) {
                        return debtCap;
                    }
                    return debtCap == null ? respCap : respCap.min(debtCap);
                });
        this.sources = sources;
        var dependantsById = new LinkedHashMap<PersonId, Dependant>();
        state.plan.dependants().forEach(d -> dependantsById.put(d.getId(), d));
        this.householdIncome = new HouseholdIncome(
                year,
                timeline.people(),
                dependantsById,
                state.plan.events(),
                state.ledgers.values(),
                booked,
                rrspRules,
                sources,
                dividends,
                state.rrsp,
                state.fhsa,
                state.resp,
                attributions,
                attributionCalculator,
                spousalAttributionCalculator,
                state.plan.trades(),
                policy,
                state.spousalLoans,
                state);
        var funding = new PaymentFunding(context, sources, caps, incomeSoFar.committed(sources));
        this.funding = funding;
        var warnings = new YearWarnings(
                year,
                timeline,
                dependantsById,
                id -> getRequired(state.ledgers, id).account(),
                a -> getRequired(state.ledgers, a.getId()).stage().isConverted(),
                rrspRules.spousalPremiumYears(year));
        this.warnings = warnings;
        this.report = new AccountsYearReport(
                context, state.people, dependantIdSet, funding, dividends, state.plan.corporations(), warnings);
        this.growth = new HouseholdGrowth(
                state.plan.market(), state.ledgers, this::cashAccountOf, dependantIdSet, booked, identical);
    }

    /**
     * Each is booked as it's applied, naming the account it uses (the cash-flow account when it names none), before the
     * moves that fund it. The day's payments are funded together ({@link PaymentFunding#day}); a transfer is booked
     * with what it moved once the day is funded.
     */
    void apply(List<List<HouseholdFlow.Scheduled>> day) {
        var transfers = new ArrayList<Moved>();
        var settledLoans = new ArrayList<Runnable>();
        funding.day(
                day.getFirst().getFirst().date(),
                funds -> day.forEach(group -> apply(group, funds, transfers, settledLoans)));
        for (var moved : transfers) {
            if (!moved.amount.isZero()) {
                booked.book(moved.transfer.toBuilder().amount(moved.amount).build());
            }
        }
        settledLoans.forEach(Runnable::run);
    }

    @RequiredArgsConstructor
    private static final class Moved {

        private final HouseholdFlow.Transfer transfer;
        private final HouseholdLedger target;
        /**
         * What its target took of it: TFSA room is used when the transfer is booked, once the day is funded, so the
         * day's later transfers count it against theirs.
         */
        private final Money accepted;

        private Money amount = Money.ZERO;
    }

    /** A transfer worked out on its day, or a loan repaid at a death, isn't known ahead: its own day draws for it. */
    void drawAhead(List<List<List<HouseholdFlow.Scheduled>>> days) {
        if (days.isEmpty()) {
            return;
        }
        var cash = state.cashFlowAccount;
        LocalDate date = days.getFirst().getFirst().getFirst().date();
        Money need = days.stream()
                .flatMap(List::stream)
                .flatMap(List::stream)
                .map(flow -> flow.fromCashFlowAccount(cash.account().getId()))
                .collect(Money.summing())
                .minus(sources.source(cash).offer(date).fundable());
        if (need.isPositive()) {
            moves.drawingAhead(true);
            funding.drawAhead(need, date);
            moves.drawingAhead(false);
        }
    }

    private void apply(
            List<HouseholdFlow.Scheduled> group,
            PaymentFunding.Day funds,
            List<Moved> transfers,
            List<Runnable> settledLoans) {
        var payment = group.getFirst();
        switch (payment) {
            case HouseholdFlow.TaxBalance b -> {
                booked.book(b);
                payTax(b.amount(), b.date(), b.personId(), funds);
            }
            case HouseholdFlow.WorkersBenefitAdvance a -> {
                booked.book(a);
                payTax(a.amount().negate(), a.date(), a.personId(), funds);
            }
            case HouseholdFlow.TaxInstalment i -> {
                Money due = person(i.personId()).instalments().lessWithheld()
                        ? booked.instalmentDue(i.personId(), i.amount())
                        : i.amount();
                if (!due.isZero()) {
                    booked.book(i.toBuilder().amount(due).build());
                    payTax(due, i.date(), i.personId(), funds);
                }
            }
            case HouseholdFlow.Probate p -> {
                booked.book(p);
                payTax(p.amount(), p.date(), p.personId(), funds);
            }
            case HouseholdFlow.TfsaExcessTax t -> {
                booked.book(t);
                payTax(t.amount(), t.date(), t.personId(), funds);
            }
            case HouseholdFlow.FhsaExcessTax f -> {
                booked.book(f);
                payTax(f.amount(), f.date(), f.personId(), funds);
            }
            case HouseholdFlow.RrspExcessTax r -> {
                booked.book(r);
                payTax(r.amount(), r.date(), r.personId(), funds);
            }
            case HouseholdFlow.RespExcessTax r -> {
                booked.book(r);
                payTax(r.amount(), r.date(), r.personId(), funds);
            }
            case HouseholdFlow.GiftByWill g -> {
                booked.book(g);
                funds.pay(g.amount(), state.cashFlowAccount, FlowOrigin.MANDATORY);
            }
            case HouseholdFlow.Deposit d -> {
                booked.book(d);
                moves.credit(ledger(d.toAccountId()), d.amount(), d.date(), ownersOf(d.toAccountId()));
            }
            case HouseholdFlow.Benefit b -> {
                booked.book(b);
                b.byChild().forEach((childId, share) -> {
                    if (share.isPositive()) {
                        state.childBenefitsPool.merge(childId, share, Money::plus);
                    }
                });
                moves.credit(ledger(b.toAccountId()), b.amount(), b.date(), Funders.by(b.personId()));
            }
            case HouseholdFlow.Income i -> {
                booked.book(i);
                var target = ledger(i.toAccountId());
                moves.credit(target, i.amount(), i.date(), funderFor(i.personId(), target));
            }
            case HouseholdFlow.Expense e when e.inKind() -> moves.giftInKind(e, ledger(e.fromAccountId()), funds);
            case HouseholdFlow.Expense e when e.findDayAmount().isPresent() -> payBalanceExpense(e, funds);
            case HouseholdFlow.DynamicDebtEvent e -> state.debts.handleEvent(e, this);
            case HouseholdFlow.Expense _,
                    HouseholdFlow.BusinessExpense _,
                    HouseholdFlow.CarryingCharge _,
                    HouseholdFlow.DebtPayment _,
                    HouseholdFlow.PaidForCorporation _,
                    HouseholdFlow.Premium _,
                    HouseholdFlow.RepaidToCorporation _,
                    HouseholdFlow.SubscribedForShares _,
                    HouseholdFlow.BenefitSetOff _ -> payBills(group, funds);
            case HouseholdFlow.DeathBenefit b -> {
                booked.book(b);
                moves.credit(ledger(b.toAccountId()), b.amount(), b.date(), ownersOf(b.toAccountId()));
            }
            case HouseholdFlow.RealEstateSaleProceeds p -> {
                booked.book(p);
                moves.credit(ledger(p.toAccountId()), p.amount(), p.date(), ownersOf(p.toAccountId()));
            }
            case HouseholdFlow.RealEstateRentalCash c -> {
                booked.book(c);
                moves.credit(ledger(c.toAccountId()), c.amount(), c.date(), ownersOf(c.toAccountId()));
            }
            case HouseholdFlow.RealEstateSaleGain g -> booked.book(g);
            case HouseholdFlow.RealEstateRentalIncome r -> booked.book(r);
            case HouseholdFlow.LoanRepayment r -> {
                Money repaid = sources.loan(r.loanAccountId()).call(r.amount(), r.date());
                if (repaid.isPositive()) {
                    booked.book(r.toBuilder().amount(repaid).build());
                    moves.credit(ledger(r.getToAccountId()), repaid, r.date(), Funders.by(r.shareholderId()));
                }
            }
            case HouseholdFlow.Transfer t -> transfer(t, funds, transfers);
            case HouseholdFlow.ToTrust t -> moves.toTrust(ledger(t.fromAccountId()), t);
            case HouseholdFlow.SpousalLoanAdvance a -> {
                var from = ledger(a.fromAccountId());
                var to = ledger(a.toAccountId());
                Money[] moved = {Money.ZERO};
                funds.transfer(a.amount(), from, to, received -> {
                    moves.credit(to, received, a.date(), Funders.byLoan(a.lenderId(), a.loanId()));
                    state.spousalLoans.advanceCredit(a.loanId(), to.account(), received, a.date());
                    moved[0] = moved[0].plus(received);
                });
                settledLoans.add(() -> {
                    Money advanced = moved[0];
                    if (advanced.isPositive()) {
                        booked.book(a.toBuilder().amount(advanced).build());
                    }
                    state.spousalLoans.advance(a.loanId(), a.date(), advanced);
                    if (advanced.isLessThan(a.amount())) {
                        warnings.spousalLoanPrincipalShort(
                                state.spousalLoans.loan(a.loanId()), a.amount().minus(advanced));
                    }
                });
            }
            case HouseholdFlow.SpousalLoanRepayment r -> {
                Money asked = r.amount().min(state.spousalLoans.outstanding(r.loanId()));
                if (asked.isPositive()) {
                    var from = ledger(r.fromAccountId());
                    var to = ledger(r.toAccountId());
                    Money[] moved = {Money.ZERO};
                    funds.transfer(asked, from, to, received -> {
                        moves.credit(to, received, r.date(), Funders.by(r.lenderId()));
                        moved[0] = moved[0].plus(received);
                    });
                    settledLoans.add(() -> {
                        Money repaid = moved[0];
                        if (repaid.isPositive()) {
                            booked.book(r.toBuilder().amount(repaid).build());
                            state.spousalLoans.repay(r.loanId(), r.date(), repaid);
                        }
                        if (repaid.isLessThan(asked)) {
                            warnings.spousalLoanRepaymentShort(
                                    state.spousalLoans.loan(r.loanId()), asked.minus(repaid));
                        }
                    });
                }
            }
            case HouseholdFlow.TaxableBenefit _ -> throw new IllegalStateException("A taxable benefit moves no money");
            case HouseholdFlow.DeemedIncome _ -> throw new IllegalStateException("Deemed income moves no money");
            case HouseholdFlow.TrustPays t -> credit(dividends.rebook(t.trustId(), t.date()), t.date());
        }
    }

    /**
     * A budget transfer is one of four, by what the plan says of it and, for one between plans, by its accounts on the
     * day: an FHSA's qualifying withdrawal, an RRSP's HBP or LLP withdrawal, a direct transfer between plans (the three
     * tax-free: {@link HouseholdFlow.TaxFreeTransfer}), or an ordinary one, a withdrawal and a deposit. What it asks is
     * worked out on its day for all four, the tax-free ones from their source's whole balance.
     */
    private void transfer(HouseholdFlow.Transfer t, PaymentFunding.Day funds, List<Moved> transfers) {
        var to = ledger(t.toAccountId());
        var from = ledger(t.fromAccountId());
        boolean direct = movesDirectly(from, to);
        var rrspPlan = t.findRrspWithdrawal();
        boolean fhsaQualifying = t.fhsaQualifyingWithdrawal();
        Money asked = t.findDayAmount()
                .map(day -> day.on(
                        holdings(t.date(), transfers, direct || rrspPlan.isPresent() || fhsaQualifying),
                        t.fromAccountId(),
                        t.toAccountId()))
                .orElse(t.amount());
        if (fhsaQualifying) {
            fhsaQualifyingWithdrawal(t, from, to, asked, transfers);
        } else if (rrspPlan.isPresent()) {
            rrspPlanWithdrawal(t, rrspPlan.get(), from, to, asked, transfers);
        } else if (direct) {
            transferDirectly(t, from, to, asked);
        } else {
            transferThroughCash(t, from, to, asked, funds, transfers);
        }
    }

    /** Only from an FHSA: one from another account is no qualifying withdrawal, and moves nothing. */
    private void fhsaQualifyingWithdrawal(
            HouseholdFlow.Transfer t, HouseholdLedger from, HouseholdLedger to, Money asked, List<Moved> transfers) {
        if (from.account().findRoom().filter(r -> r.isFhsa()).isPresent()) {
            Money accepted = accept(to, asked, roomTaken(to, transfers), t.date());
            Money amount = refusesTransfer(to, accepted) ? Money.ZERO : accepted.min(from.balance());
            moves.transferFhsaQualifying(from, to, amount, t.date(), t.transferId());
        }
    }

    /** Only from an RRSP not yet a RRIF: one from another plan moves nothing. */
    private void rrspPlanWithdrawal(
            HouseholdFlow.Transfer t,
            com.jagsits.financial.planning.budget.Transfer.RrspWithdrawal program,
            HouseholdLedger from,
            HouseholdLedger to,
            Money asked,
            List<Moved> transfers) {
        if (from.account().becomesRrif() && !from.account().isRetirementIncomeFund(from.stage())) {
            Money accepted = accept(to, asked, roomTaken(to, transfers), t.date());
            Money amount = refusesTransfer(to, accepted) ? Money.ZERO : accepted.min(from.balance());
            moves.transferRrspPlan(from, to, amount, t.date(), t.transferId(), program);
        }
    }

    /**
     * Only what the source holds moves: no other account funds a transfer between plans. A RRIF keeps what's left of
     * the year's minimum (s. 146.3(2)(e.1), (e.2)), and a TFSA pledged to a PLOC keeps the collateral required by
     * {@code maxLtvRate} (ITA s. 146.2(3), (4)).
     */
    private void transferDirectly(HouseholdFlow.Transfer t, HouseholdLedger from, HouseholdLedger to, Money asked) {
        Money amount = refusesTransfer(to, asked) ? Money.ZERO : asked.min(directDrawable(from));
        moves.transferDirectly(from, to, amount, t.date(), t.transferId());
    }

    private Money directDrawable(HouseholdLedger from) {
        return directAvailable(from)
                .min(from.balance().minus(from.minimumLeft()).atLeastZero());
    }

    private Money directAvailable(HouseholdLedger from) {
        Money balance = from.balance().atLeastZero();
        Money pledgedCap = state.debts.pledgedDrawableCap(from.account().getId(), balance);
        return pledgedCap == null ? balance : balance.min(pledgedCap);
    }

    /**
     * Withdrawn from its source (the funding order drawing what it lacks) and deposited into its target, booked once
     * the day is funded; what it moves is a spousal loan's and an RESP's too.
     */
    private void transferThroughCash(
            HouseholdFlow.Transfer t,
            HouseholdLedger from,
            HouseholdLedger to,
            Money asked,
            PaymentFunding.Day funds,
            List<Moved> transfers) {
        boolean gross = t.findDayAmount().filter(AmountRule.DayAmount::gross).isPresent();
        var source = sources.source(from);
        Money net = gross ? source.netOf(asked, t.date()) : asked;
        var moved = new Moved(t, to, accept(to, net, roomTaken(to, transfers), t.date()));
        transfers.add(moved);
        var by = t.childBenefits() ? Funders.by(to.ownerId()) : from.fundedBy();
        var usedBefore = state.spousalLoans.snapshotUsed(from.account().getId());
        if (gross && moved.accepted.equals(net)) {
            // All of what it asks comes out of its source, the withholding on it too (Reg. 103(4)).
            Money received = source.payOut(asked, t.date());
            moves.credit(to, received, t.date(), by);
            moved.amount = received;
        } else {
            funds.transfer(moved.accepted, from, to, received -> {
                moves.credit(to, received, t.date(), by);
                moved.amount = moved.amount.plus(received);
            });
        }
        if (t.childBenefits() && moved.amount.isPositive()) {
            state.childBenefitsPool.computeIfPresent(
                    to.ownerId(),
                    (_, available) -> available.minus(moved.amount).atLeastZero());
        }
        state.spousalLoans.transferUsed(from.account().getId(), to.account(), t.date(), usedBefore);
        if (moved.amount.isPositive() && state.resp.isResp(to.account().getId())) {
            state.resp.recordContribution(to.account().getId(), year, moved.amount, t.date());
        }
    }

    /**
     * With the room the day's earlier transfers took. One between the same person's plans withholds nothing, so its
     * source gives its whole balance less any collateral required by a pledged debt.
     */
    private AmountRule.Holdings holdings(LocalDate date, List<Moved> transfers, boolean direct) {
        return new AmountRule.Holdings() {
            @Override
            public Money available(AccountId account) {
                return direct
                        ? directAvailable(ledger(account))
                        : sources.source(ledger(account)).offer(date).netOfAll();
            }

            @Override
            public Money drawable(AccountId account) {
                return direct
                        ? directAvailable(ledger(account))
                        : sources.source(ledger(account)).offer(date).grossOfAll();
            }

            @Override
            public Money minimum(AccountId account) {
                return sources.source(ledger(account)).offer(date).minimum();
            }

            @Override
            public Money tfsaRoom(AccountId account) {
                var target = ledger(account);
                return room.findTfsaRoom(target)
                        .map(open -> open.minus(roomTaken(target, transfers)).atLeastZero())
                        .orElse(Money.ZERO);
            }

            @Override
            public Money fhsaRoom(AccountId account) {
                var target = ledger(account);
                return room.findFhsaRoom(target)
                        .map(open -> open.minus(roomTaken(target, transfers)).atLeastZero())
                        .orElse(Money.ZERO);
            }

            @Override
            public Money cesgMaximum(AccountId account, boolean catchUp) {
                var target = ledger(account);
                return state.resp
                        .cesgMaximumRemaining(account, year, HouseholdBooks.this, catchUp)
                        .minus(roomTaken(target, transfers))
                        .atLeastZero();
            }

            @Override
            public Money childBenefits(AccountId account) {
                var childId = ledger(account).ownerId();
                Money alreadyTaken = transfers.stream()
                        .filter(m ->
                                m.transfer.childBenefits() && m.target.ownerId().equals(childId))
                        .map(m -> m.accepted)
                        .collect(Money.summing());
                return state.childBenefitsPool
                        .getOrDefault(childId, Money.ZERO)
                        .minus(alreadyTaken)
                        .atLeastZero();
            }

            @Override
            public Money rrspNewRoom(AccountId account) {
                return room.findRrspNewRoom(ledger(account)).orElse(Money.ZERO);
            }

            @Override
            public Money rrspRoom(AccountId account) {
                var target = ledger(account);
                return room.findRrspRoom(target)
                        .map(open -> open.minus(roomTaken(target, transfers)).atLeastZero())
                        .orElse(Money.ZERO);
            }
        };
    }

    @Override
    public HouseholdLedger cashFlowAccount() {
        return state.cashFlowAccount;
    }

    @Override
    public Collection<HouseholdLedger> ledgers() {
        return state.ledgers.values();
    }

    @Override
    public HouseholdLedger ledger(AccountId id) {
        return getRequired(state.ledgers, id);
    }

    /**
     * What this year's and last year's superficial losses add to the cost base of its own holdings by the end of each
     * day before {@code day} (s. 53(1)(f): from the 30-day period's end), so a sale after it carries it; a registered
     * plan's adds to nothing taxed.
     */
    void addSuperficialCosts(LocalDate day) {
        booked.takeCostAddedBefore(day, state.ledgers.keySet(), state.priorCostAdded(year.minusYears(1)))
                .forEach((target, amount) -> getRequired(
                                state.ledgers, target.held().account())
                        .addToCostBase(
                                target.held(), target.owner().findPerson().orElse(null), amount));
    }

    @Override
    public Reassessment reworkSuperficialLosses(Year year) {
        var more = SuperficialRework.rework(
                state, year, this.year, (baseYear, before) -> redeterminer.owed(this, baseYear, before), null);
        state.overpaid(more.benefits());
        if (this.year.equals(timeline.getLastYear())) {
            setOffAfterPlan(this.year.atMonth(12).atEndOfMonth());
        }
        return more;
    }

    /**
     * In the household's last year, what is still to be recovered under the OAS Act, no later payment being left to
     * withhold it from: a debt due (s. 37(2)), the estate's, paid out of the cash-flow account at the year's end, less
     * what is still owed to them; a balance owed to them is paid into it.
     */
    private void setOffAfterPlan(LocalDate date) {
        state.gisAdjustments.takeFederalDebts().forEach((id, debt) -> {
            if (debt.isPositive()) {
                booked.book(HouseholdFlow.BenefitSetOff.builder()
                        .date(date)
                        .amount(debt)
                        .fromAccountId(state.cashFlowAccount.account().getId())
                        .personId(id)
                        .build());
                pay(debt, cashFlowAccount(), date, FlowOrigin.MANDATORY);
            } else if (debt.isNegative() && !debt.isZero()) {
                deposit(
                        cashFlowAccount(),
                        debt.negate(),
                        date,
                        HouseholdFlow.Reason.PAYMENT,
                        FlowOrigin.MANDATORY,
                        Funders.by(id));
            }
        });
    }

    @Override
    public void settle(Map<PersonId, Money> owed, LocalDate date, TablesUsed tables) {
        if (!year.equals(timeline.getLastYear())) {
            owed.forEach((id, amount) -> person(id).owes(amount));
            return;
        }
        owed.forEach((id, amount) -> {
            booked.book(HouseholdFlow.TaxBalance.builder()
                    .date(date)
                    .amount(amount)
                    .personId(id)
                    .tables(tables)
                    .build());
            if (amount.isNegative()) {
                var target = cashAccountOf(id);
                deposit(
                        target,
                        amount.negate(),
                        date,
                        HouseholdFlow.Reason.TAX_REFUND,
                        FlowOrigin.TAX,
                        funderFor(id, target));
            }
        });
        owed.forEach((id, amount) -> {
            if (amount.isPositive()) {
                pay(amount, cashAccountOf(id), date, FlowOrigin.TAX);
            }
        });
    }

    @Override
    public List<PersonId> dependantIds() {
        return dependantIds;
    }

    @Override
    public Optional<Dependant> findDependant(PersonId id) {
        return state.plan.dependants().stream()
                .filter(d -> d.getId().equals(id))
                .findFirst();
    }

    @Override
    public Money dependantNetIncome(Year year, PersonId dependantId) {
        return state.plan.tax().dependantNetIncome(year, dependantId);
    }

    @Override
    public void syncDependantIncome() {
        if (dependantIds.isEmpty()) {
            return;
        }
        state.plan.tax().setDependantBookedIncome(year, dependantBookedIncome());
    }

    /**
     * Corporate dividends (scheduled, closing, pool, and funding draws) and closing capital gains booked for dependants
     * in {@link #year}.
     */
    Map<PersonId, DependantBookedIncome> dependantBookedIncome() {
        return householdIncome.dependantBookedIncome();
    }

    boolean isDependant(PersonId personId) {
        return dependantIdSet.contains(personId);
    }

    /** A dependant's own sole cash account (chequing first, else savings) if they have one, else the cash-flow account. */
    @Override
    public HouseholdLedger cashAccountOf(PersonId personId) {
        if (!dependantIdSet.contains(personId)) {
            return state.cashFlowAccount;
        }
        return CashAccount.findSoleCashAccount(
                        state.ledgers.values().stream()
                                .map(HouseholdLedger::account)
                                .toList(),
                        personId)
                .map(a -> ledger(a.getId()))
                .orElse(state.cashFlowAccount);
    }

    /**
     * When a dependant's cash lands in a taxpayer's cash-flow account (no own cash account), it does not trigger
     * spousal attribution on that account.
     */
    @Override
    public Map<HouseholdFlow.Funder, Ratio> funderFor(PersonId personId, HouseholdLedger target) {
        if (dependantIdSet.contains(personId)
                && !personId.equals(target.account().getOwnerId())) {
            return ownersOf(target.account().getId());
        }
        return Funders.by(personId);
    }

    @Override
    public void trustsPayOut(LocalDate date) {
        credit(dividends.rebookAll(date), date);
    }

    @Override
    public void checkTrustsPaid(LocalDate date) {
        dividends.checkTrustsPaid(date);
    }

    @Override
    public void recordDesignations(LocalDate date) {
        booked.income()
                .designations()
                .forEach((slip, designated) -> booked.book(HouseholdFlow.TrustDesignation.builder()
                        .date(date)
                        .personId(slip.personId().requirePerson())
                        .trustId(TrustId.of(slip.trustId().value()))
                        .deemedIncomeOfThePerson(slip.part().deemedIncomeOfThePerson())
                        .individualWhoseDeathIsThatDeath(slip.part().individualWhoseDeathIsThatDeath())
                        .eligibleDividends(designated.eligible())
                        .nonEligibleDividends(designated.nonEligible())
                        .dividendsNotDesignated(designated.notDesignated())
                        .build()));
    }

    /** What the trusts paid into the cash-flow account, each beneficiary's their own (a same-day fall taken back). */
    private void credit(Map<PersonId, Money> paid, LocalDate date) {
        Money cash = Money.sum(paid.values());
        if (!cash.isZero()) {
            moves.credit(state.cashFlowAccount, cash, date, Funders.byAmounts(paid));
        }
    }

    @Override
    public void recordResidenceCosts() {
        state.residenceCosts.put(year, booked.residenceCosts());
    }

    @Override
    public BaseYearIncomes baseYearIncomes() {
        return state.baseYearIncomes;
    }

    @Override
    public PersonLedger person(PersonId id) {
        return getRequired(state.people, id);
    }

    @Override
    public YearWarnings warnings() {
        return warnings;
    }

    private void payBalanceExpense(HouseholdFlow.Expense e, PaymentFunding.Day funds) {
        var from = ledger(e.fromAccountId());
        Money asked = e.findDayAmount()
                .orElseThrow()
                .on(holdings(e.date(), List.of(), false), e.fromAccountId(), e.fromAccountId());
        if (!asked.isPositive()) {
            return;
        }
        booked.book(e.toBuilder().amount(asked).dayAmount(null).build());
        funds.pay(asked, from, e.origin());
    }

    private void payBills(List<HouseholdFlow.Scheduled> bills, PaymentFunding.Day funds) {
        var first = bills.getFirst();
        var from = ledger(first.getBillFrom());
        Money total = Money.ZERO;
        for (var bill : bills) {
            booked.book(bill);
            if (bill instanceof HouseholdFlow.Expense e && e.schoolCost() && e.forPersonId() != null) {
                Money remaining = paySchoolCostFromResp(e, from);
                total = total.plus(remaining);
            } else {
                total = total.plus(bill.amount());
            }
        }
        if (total.isPositive()) {
            funds.pay(total, from, first.origin());
        }
    }

    /**
     * Funds a post-secondary school cost from the student's live RESP(s) first (EAPs before contributions, targeted to
     * {@code e.forPersonId()}), returning any remainder to be paid from {@code from}.
     */
    private Money paySchoolCostFromResp(HouseholdFlow.Expense e, HouseholdLedger from) {
        PersonId student = e.forPersonId();
        if (student == null) {
            return e.amount();
        }
        List<AccountId> resps = state.resp.isResp(from.account().getId())
                ? List.of(from.account().getId())
                : state.resp.findRespsForStudent(student, year);
        Money remaining = e.amount();
        for (var respId : resps) {
            if (!remaining.isPositive()) {
                break;
            }
            Money available = state.resp.drawable(respId, year, e.date(), this);
            Money take = remaining.min(available);
            if (!take.isPositive()) {
                continue;
            }
            var respLedger = ledger(respId);
            PersonId previous = respBeneficiary;
            respBeneficiary = student;
            try {
                moves.withdraw(respLedger, take, e.date(), HouseholdFlow.Reason.PAYMENT, e.origin());
            } finally {
                respBeneficiary = previous;
            }
            remaining = remaining.minus(take);
        }
        return remaining;
    }

    @Override
    public void pay(Money amount, HouseholdLedger source, LocalDate date, FlowOrigin origin) {
        funding.pay(amount, source, date, origin);
    }

    @Override
    public void withdraw(
            HouseholdLedger from, Money amount, LocalDate date, HouseholdFlow.Reason reason, FlowOrigin origin) {
        moves.withdraw(from, amount, date, reason, origin);
    }

    @Override
    public void withdraw(
            HouseholdLedger from,
            Money gross,
            Money withheld,
            LocalDate date,
            HouseholdFlow.Reason reason,
            FlowOrigin origin) {
        moves.withdraw(from, gross, withheld, date, reason, origin);
    }

    private Map<HouseholdFlow.Funder, Ratio> ownersOf(AccountId account) {
        return Funders.byShares(ledger(account).account().holderShares());
    }

    AccountMoves moves() {
        return moves;
    }

    @Override
    public void settleSpousalLoans(LocalDate date) {
        state.spousalLoans.settleYearEnd(this, date);
    }

    @Override
    public Map<SpousalLoanId, SpousalLoanYear> spousalLoanYears() {
        return state.spousalLoans.yearResults(householdIncome.loanDeductions());
    }

    @Override
    public void deposit(
            HouseholdLedger to,
            Money amount,
            LocalDate date,
            HouseholdFlow.Reason reason,
            FlowOrigin origin,
            Map<HouseholdFlow.Funder, Ratio> by) {
        moves.deposit(to, amount, date, reason, origin, by);
    }

    @Override
    public void transferTaxFree(
            HouseholdLedger from,
            HouseholdLedger to,
            Money amount,
            LocalDate date,
            HouseholdFlow.Reason reason,
            FlowOrigin origin) {
        moves.transferTaxFree(from, to, amount, date, reason, origin);
    }

    @Override
    public Money withdrawTaxable(
            HouseholdLedger from, Money gross, LocalDate date, HouseholdFlow.Reason reason, FlowOrigin origin) {
        return sources.source(from).withdrawGross(gross, date, reason, origin);
    }

    @Override
    public void taxAtDeath(HouseholdLedger from, Money amount, LocalDate date) {
        moves.taxAtDeath(from, amount, date, HouseholdFlow.TaxedAtDeath.builder());
    }

    @Override
    public void taxAtDeathToBeneficiary(
            HouseholdLedger from, Money amount, LocalDate date, PersonId beneficiary, boolean designatedBenefit) {
        var target = cashAccountOf(beneficiary);
        moves.taxAtDeath(
                from,
                amount,
                date,
                HouseholdFlow.TaxedAtDeath.builder().spouseId(beneficiary).designatedBenefit(designatedBenefit),
                target,
                dependantIdSet.contains(beneficiary) ? funderFor(beneficiary, target) : from.fundedBy());
    }

    @Override
    public void toEstate(HouseholdLedger from, Money amount, PersonId deceased, LocalDate date) {
        moves.toEstate(from, amount, deceased, date);
    }

    @Override
    public void averageIdentical(HouseholdLedger ledger) {
        moves.averageIdentical(ledger);
    }

    @Override
    public void averageIdentical(PersonId owner) {
        moves.averageIdentical(owner);
    }

    @Override
    public void realize(HouseholdLedger ledger, Function<Portfolio, Money> sale, LocalDate date) {
        moves.realize(ledger, sale, date);
    }

    @Override
    public void rebalance(HouseholdLedger ledger, LocalDate date) {
        moves.rebalance(ledger, date);
    }

    @Override
    public Money harvest(HouseholdLedger ledger, Function<Portfolio, Money> sale, LocalDate date) {
        return moves.harvest(ledger, sale, date);
    }

    @Override
    public void taxAsSoldAtDeath(HouseholdLedger ledger, List<Money> gains, LocalDate date) {
        moves.taxAsSoldAtDeath(ledger, gains, date);
    }

    @Override
    public void taxShareAsSoldAtDeath(
            HouseholdLedger ledger, Rate share, PersonId owner, List<Money> gains, LocalDate date) {
        moves.taxShareAsSoldAtDeath(ledger, share, owner, gains, date);
    }

    @Override
    public void taxPartsAsSoldAtDeath(
            HouseholdLedger ledger, PersonId owner, List<Rate> sold, List<Money> gains, LocalDate date) {
        moves.taxPartsAsSoldAtDeath(ledger, owner, sold, gains, date);
    }

    @Override
    public BookedFlows booked() {
        return booked;
    }

    @Override
    public YearRoom room() {
        return room;
    }

    @Override
    public RespBook resp() {
        return state.resp;
    }

    @Override
    public void addDependantOtherIncome(Year year, PersonId dependantId, Money amount) {
        state.plan.tax().addDependantOtherIncome(year, dependantId, amount);
    }

    @Override
    public Money familyAdjustedIncome(BenefitYear benefitYear) {
        Year baseYear = benefitYear.baseYear();
        return state.baseYearIncomes
                .familyAdjustedIncome(baseYear)
                .orElseGet(() -> Money.sum(state.plan
                        .tax()
                        .adjustedIncomes(year, householdIncome.filed().byPerson())
                        .values()));
    }

    @Override
    public HouseholdIncome income() {
        return householdIncome;
    }

    @Override
    public AccountsYearReport report() {
        return report;
    }

    @Override
    public HouseholdSource source(FundingSourceId id) {
        return sources.source(id);
    }

    private void payTax(Money amount, LocalDate date, PersonId person, PaymentFunding.Day funds) {
        var target = cashAccountOf(person);
        if (amount.isNegative()) {
            deposit(
                    target,
                    amount.negate(),
                    date,
                    HouseholdFlow.Reason.TAX_REFUND,
                    FlowOrigin.TAX,
                    funderFor(person, target));
        } else {
            funds.pay(amount, target, FlowOrigin.TAX);
        }
    }

    @Override
    public Money accept(HouseholdLedger target, Money amount) {
        return accept(target, amount, Money.ZERO, year.atDay(1));
    }

    private Money accept(HouseholdLedger target, Money amount, Money taken, LocalDate date) {
        if (refuses(target, amount, date)) {
            return Money.ZERO;
        }
        var openRoom = room.findTfsaRoom(target)
                .or(() -> room.findFhsaRoom(target))
                .map(r -> r.minus(taken).atLeastZero());
        if (openRoom.isEmpty() || amount.compareTo(openRoom.get()) <= 0) {
            return amount;
        }
        report.roomLimited(target.account().getId(), amount.minus(openRoom.get()));
        return openRoom.get();
    }

    private boolean refuses(HouseholdLedger target, Money amount, LocalDate date) {
        var account = target.account();
        if (account.refusesDeposits()
                || (state.resp.isResp(account.getId()) && !state.resp.canContribute(account.getId(), date))
                || (account.findRoom().isPresent()
                        && (target.stage().isConverted() || !context.events().isAlive(account.getOwnerId(), year)))) {
            report.depositBlocked(account.getId(), amount);
            return true;
        }
        return false;
    }

    /** A RRIF takes one (s. 146.3(2)(f)(i), (ii)). */
    private boolean refusesTransfer(HouseholdLedger target, Money amount) {
        if (!context.events().isAlive(target.account().getOwnerId(), year)) {
            report.depositBlocked(target.account().getId(), amount);
            return true;
        }
        return false;
    }

    private static boolean movesDirectly(HouseholdLedger from, HouseholdLedger to) {
        return from.account().transfersDirectlyTo(to.account(), from.stage(), to.stage());
    }

    private static Money roomTaken(HouseholdLedger target, List<Moved> transfers) {
        return target.account()
                .findRoom()
                .map(room -> transfers.stream()
                        .filter(m -> m.target
                                .account()
                                .findRoom()
                                .filter(room::equals)
                                .isPresent())
                        .map(m -> m.accepted)
                        .collect(Money.summing()))
                .orElse(Money.ZERO);
    }

    void grow(LocalDate from, LocalDate to) {
        growth.grow(from, to);
    }

    /** What a rework of last year changes of the benefits the books' year paid on it (BenefitSchedule.overpaid). */
    @FunctionalInterface
    interface Redeterminer {

        Map<PersonId, BenefitOverpayments> owed(
                HouseholdBooks books, Year baseYear, Map<PersonId, AssessedIncome> before);
    }
}
