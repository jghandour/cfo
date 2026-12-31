package com.jagsits.financial.planning.projection.trust;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.Id;
import com.jagsits.financial.common.id.InvestmentId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.RecipientId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.estate.EstateIncomeTaxRequest;
import com.jagsits.financial.personal.attribution.SpousalAttributionRequest;
import com.jagsits.financial.personal.attribution.SpousalAttributionResponse.AttributedUnder;
import com.jagsits.financial.planning.account.CashAccount;
import com.jagsits.financial.planning.account.NonRegisteredAccount;
import com.jagsits.financial.planning.common.Market;
import com.jagsits.financial.planning.corporation.projector.CorporateFlow;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.investment.DistributionHandling;
import com.jagsits.financial.planning.investment.Distributions;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.person.Dependant;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.projection.PlanRun;
import com.jagsits.financial.planning.trust.Trust;
import com.jagsits.financial.planning.trust.TrustSlipPart;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * A trust's investments (planning.investment, as the household's and the corporations' are): what it keeps is bought
 * into them and what it pays is sold out of them, as its holdings trade, their distributions reinvested. Without
 * holdings, its cash earns nothing (a corporation's investments without a return earn none either).
 */
public final class TrustInvestments {

    /** The names of the kinds of income asked of the calculator, the calculator's keys for them. */
    private static final String INTEREST = "interest";

    private static final String FOREIGN_INCOME = "foreignIncome";
    private static final String ELIGIBLE_DIVIDENDS = "eligibleDividends";
    private static final String NON_ELIGIBLE_DIVIDENDS = "nonEligibleDividends";
    private static final String CAPITAL_GAINS = "capitalGains";

    private Portfolio portfolio;
    /** Its name on the T3's holdings: the trust's own investments. */
    private final String name;
    /** The last s. 104(4) day the holdings were deemed disposed of, and each transfer's share of them then. */
    private @Nullable LocalDate deemedDay;

    private @Nullable List<Rate> deemedShares;

    private final Market market;
    private LocalDate grownTo;
    /** Its cash outside the investments: all of it without any, what selling them couldn't pay with them. */
    private Money cash = Money.ZERO;

    /** The household's transfers of an account's holdings to it, by day; none for a trust given none. */
    private final List<Transfer> transfers;
    /** Their places in {@code transfers}, in the order the plan lists them: a tie for a cent goes to the first. */
    private final List<Integer> inPlanOrder;

    private final TrustId owner;
    /** Where the loss rules hold its investments: an account of the trust's own. */
    private final AccountId account;
    /** The year's trades of its investments, for the household's loss rules (s. 54, s. 251.1(1)(g)). */
    private PropertyTrades trades;

    private Year tradesYear;
    /**
     * What the household's superficial losses add to the cost base of what it bought (s. 53(1)(f)), by the day, not yet
     * added: each once its day comes and its holding is held.
     */
    private final TreeMap<LocalDate, Map<PropertyTrades.Held, Money>> costPending = new TreeMap<>();

    /** A s. 104(4) day on December 31: its disposition waits for the payouts' sale that day (paidOut). */
    private @Nullable LocalDate deemedAtYearEnd;

    /**
     * What each day's sales took of each transfer's share, as {@link Transfer#realized} takes it, and in all, by day:
     * whose a loss on them suspended and later realized is (s. 40(3.4)).
     */
    private final TreeMap<LocalDate, Sold> sold = new TreeMap<>();

    /**
     * @param run the run whose household transferred an account's holdings to it, where one did
     * @param attributions what asks the spousal attribution calculator what s. 75(2) deems the transferors'
     */
    TrustInvestments(Trust trust, DatedPlan plan, PlanRun run, TrustAttributions attributions) {
        name = trust.getId().value();
        market = plan.market();
        grownTo = later(plan.request().getStartDate(), trust.getCreated());
        transfers = transfers(trust, plan, run, attributions);
        inPlanOrder = inPlanOrder(transfers);
        portfolio = transfers.isEmpty() ? holdings(trust, plan) : new Portfolio(List.of());
        owner = trust.getId();
        account = accountOf(owner);
        run.toTrusts()
                .forEach((day, added) -> added.forEach((held, amount) -> {
                    if (held.account().equals(account)) {
                        costPending
                                .computeIfAbsent(day, _ -> new LinkedHashMap<>())
                                .merge(held, amount, Money::plus);
                    }
                }));
        tradesYear = Year.from(grownTo);
        trades = new PropertyTrades(Map.of(account, Set.of(owner)), Set.of());
        trades.opened(account, portfolio, grownTo);
        for (var transfer : transfers) {
            if (!transfer.on.isAfter(grownTo)) {
                land(transfer);
            }
        }
    }

    /** As this one stands, to work a year on apart from it. */
    private TrustInvestments(TrustInvestments other) {
        portfolio = other.portfolio.copy();
        name = other.name;
        market = other.market;
        grownTo = other.grownTo;
        cash = other.cash;
        transfers = other.transfers.stream().map(Transfer::new).toList();
        inPlanOrder = other.inPlanOrder;
        deemedAtYearEnd = other.deemedAtYearEnd;
        deemedDay = other.deemedDay;
        deemedShares = other.deemedShares;
        account = other.account;
        tradesYear = other.tradesYear;
        owner = other.owner;
        trades = other.trades.copy();
        other.costPending.forEach((day, added) -> costPending.put(day, new LinkedHashMap<>(added)));
        sold.putAll(other.sold);
    }

    /** A day's sales: what they sold, and of it each transfer's share's part, in order. */
    @Builder(toBuilder = true)
    private record Sold(Money amount, List<Money> parts) {
        Sold {
            requireNonNull(amount);
            parts = List.copyOf(parts);
        }

        Sold plus(Sold other) {
            var sum = new ArrayList<Money>();
            for (int i = 0; i < parts.size(); i++) {
                sum.add(parts.get(i).plus(other.parts.get(i)));
            }
            return Sold.builder().amount(amount.plus(other.amount)).parts(sum).build();
        }

        Ratio share(int transfer) {
            return Ratio.of(parts.get(transfer), amount);
        }
    }

    /** The account the loss rules hold a trust's investments in. */
    static AccountId accountOf(TrustId trust) {
        return AccountId.of("trust " + trust.value());
    }

    /** The year's trades of its investments, as it stands. */
    PropertyTrades trades() {
        return trades;
    }

    /** A new year's trades, its holdings opened at its start. */
    private void startYear(Year year) {
        if (year.equals(tradesYear)) {
            return;
        }
        tradesYear = year;
        trades = new PropertyTrades(Map.of(account, Set.of(owner)), Set.of());
        trades.opened(account, portfolio, year.atDay(1));
    }

    /**
     * What's added to the cost base by the end of the day, to the holdings held; one not held when its day comes is
     * none (the substitute is held at the period's end, s. 54(b): a later purchase of the property isn't it).
     */
    private void addCosts(LocalDate through) {
        var due = costPending.headMap(through, true);
        due.values()
                .forEach(day -> day.forEach((held, amount) -> {
                    if (portfolio.investments().stream().anyMatch(held::holds)) {
                        portfolio.addToCostBase(held::holds, amount);
                    }
                }));
        due.clear();
    }

    TrustInvestments copy() {
        return new TrustInvestments(this);
    }

    /**
     * One transfer of an account's holdings to the trust: who transferred them, on what day, and their share, with
     * property substituted for them (s. 248(5)), of the investments' value: all of them where they arrive into none,
     * their value's share where they join others, less as the trust invests what it keeps of its income (not that
     * property) in them. A sale takes each transfer's and the rest by their shares, as an account's funders' (Funders).
     */
    private static final class Transfer {
        private final PersonId transferor;
        private final LocalDate on;
        /** Its place in the plan's list of the trust's transfers (an account's owners in their order within it). */
        private final int rank;
        /** What the account gave, the trust's from {@code on}; null once it has arrived. */
        private @Nullable Portfolio arriving;
        /** Whose their income and gains are while s. 75(2) applies to them; none where it doesn't. */
        private final @Nullable Reversion reversion;
        /** Who funded what the account gave, by share (Funders). */
        private final Map<HouseholdFlow.Funder, Ratio> fundedBy;

        private Rate property = Rate.ZERO;
        /** The year's income from them and gains realized on their sale, whoever's the law makes them. */
        private Distributions fromProperty = Distributions.NONE;

        private Money fromPropertyRealized = Money.ZERO;
        /** Of those, what s. 75(2) makes the transferor's. */
        private Distributions attributed = Distributions.NONE;

        private Money attributedRealized = Money.ZERO;
        private Money deemedFromProperty = Money.ZERO;
        private Money deemedAttributed = Money.ZERO;

        private Transfer(
                PersonId transferor,
                LocalDate on,
                int rank,
                Portfolio arriving,
                @Nullable Reversion reversion,
                Map<HouseholdFlow.Funder, Ratio> fundedBy) {
            this.transferor = transferor;
            this.on = on;
            this.rank = rank;
            this.arriving = arriving;
            this.reversion = reversion;
            this.fundedBy = fundedBy;
        }

        private Transfer(Transfer other) {
            transferor = other.transferor;
            on = other.on;
            rank = other.rank;
            arriving = other.arriving == null ? null : other.arriving.copy();
            reversion = other.reversion;
            fundedBy = other.fundedBy;
            property = other.property;
            fromProperty = other.fromProperty;
            fromPropertyRealized = other.fromPropertyRealized;
            attributed = other.attributed;
            attributedRealized = other.attributedRealized;
            deemedFromProperty = other.deemedFromProperty;
            deemedAttributed = other.deemedAttributed;
        }

        /**
         * Of a gain or loss from disposing of the investments, what s. 75(2) deems the transferor's of the transfer's
         * share, as on the day.
         */
        private Money deemedGain(Money gain, Ratio share, LocalDate on) {
            return reversion == null
                    ? Money.ZERO
                    : reversion.deemedGain(gain, Rate.of(share), reversion.appliesOn(on), on);
        }

        private Money deemedGain(Money gain, Rate share, LocalDate on) {
            return reversion == null ? Money.ZERO : reversion.deemedGain(gain, share, reversion.appliesOn(on), on);
        }

        private boolean attributesAtEndOf(LocalDate day) {
            return reversion != null && reversion.appliesAtEndOf(day);
        }

        /** Their share of a sale's gain, the share taken before it, and of it what s. 75(2) deems the transferor's. */
        private void realized(Money gain, Money theirs, Rate share, LocalDate date) {
            fromPropertyRealized = fromPropertyRealized.plus(theirs);
            attributedRealized = attributedRealized.plus(deemedGain(gain, share, date));
        }

        /**
         * Their share of the year's distributions, and of it what s. 75(2) deems the transferor's: its income, and a
         * return of capital past the cost base, a gain from disposing of the units (s. 40(3)). The return of capital
         * itself is neither.
         *
         * @param theirs their share of them, at the cent
         */
        private void earned(Distributions distributions, Distributions theirs, LocalDate lastDay) {
            fromProperty = fromProperty.plus(theirs);
            if (reversion != null) {
                attributed = attributed
                        .plus(reversion.deemed(distributions, property, lastDay))
                        .plus(Distributions.builder()
                                .returnOfCapitalGain(deemedGain(distributions.returnOfCapitalGain(), property, lastDay))
                                .build());
            }
        }

        /** Their share of the s. 104(4) day's gain: what s. 75(2) deems the transferor's, and the rest. */
        private void deemed(LocalDate day, Money deemed, Money theirs) {
            deemedAttributed = deemedAtEndOf(day, deemed, property);
            deemedFromProperty = theirs.minus(deemedAttributed);
        }

        /** Of the s. 104(4) day's gain, what s. 75(2) deems the transferor's at its end, of {@code share}. */
        private Money deemedAtEndOf(LocalDate day, Money deemed, Rate share) {
            return reversion == null
                    ? Money.ZERO
                    : reversion.deemedGain(deemed, share, reversion.appliesAtEndOf(day), day);
        }

        /** The year's figures; the next year's start afresh. */
        private Transferred take() {
            var taken = Transferred.builder()
                    .transferor(transferor)
                    .reverts(reversion != null)
                    .fundedBy(fundedBy)
                    .property(property)
                    .fromProperty(fromProperty)
                    .fromPropertyRealized(fromPropertyRealized)
                    .attributed(attributed)
                    .attributedRealized(attributedRealized)
                    .deemedFromProperty(deemedFromProperty)
                    .deemedAttributed(deemedAttributed)
                    .build();
            fromProperty = Distributions.NONE;
            fromPropertyRealized = Money.ZERO;
            attributed = Distributions.NONE;
            attributedRealized = Money.ZERO;
            deemedFromProperty = Money.ZERO;
            deemedAttributed = Money.ZERO;
            return taken;
        }
    }

    /**
     * s. 75(2)'s person for the account's holdings, where the spousal attribution calculator answers the trust holds
     * them on its conditions (ContributionTerms: that they may revert to the account's owner, a capital beneficiary,
     * (a)(i)), an alter ego trust's settlor as a family trust's contributor (s. 75(3) excepts neither); their income and
     * gains are the owner's while the owner exists and is resident in Canada.
     */
    @Builder
    private record Reversion(Trust trust, PersonId transferor, DatedPlan plan, TrustAttributions attributions) {

        Reversion {
            requireNonNull(trust);
            requireNonNull(transferor);
            requireNonNull(plan);
            requireNonNull(attributions);
        }

        static @Nullable Reversion of(
                Trust trust, PersonId transferor, DatedPlan plan, TrustAttributions attributions) {
            return plan.contributionTerms().transferredIs(trust, transferor, AttributedUnder.SUBSECTION_75_2)
                    ? Reversion.builder()
                            .trust(trust)
                            .transferor(transferor)
                            .plan(plan)
                            .attributions(attributions)
                            .build()
                    : null;
        }

        /**
         * Of the distributions up to the day, each kind of income the transfer's share is from the holdings, what the
         * calculator answers s. 75(2) deems the transferor's (the transferor existing and resident in Canada on the
         * day); the foreign tax with the foreign income it was withheld from. Each at the cent, half up, as the trust's
         * T3 (its lines less these) and the transferor's slip write them. None asked where there's no income.
         */
        Distributions deemed(Distributions distributions, Rate share, LocalDate day) {
            var incomes = new LinkedHashMap<String, Money>();
            incomes.put(INTEREST, distributions.interest());
            incomes.put(FOREIGN_INCOME, distributions.foreignIncome());
            incomes.put(ELIGIBLE_DIVIDENDS, distributions.eligibleDividends());
            incomes.put(NON_ELIGIBLE_DIVIDENDS, distributions.nonEligibleDividends());
            incomes.put(CAPITAL_GAINS, distributions.capitalGains());
            if (incomes.values().stream().allMatch(m -> m.equals(Money.ZERO))) {
                return Distributions.NONE;
            }
            boolean exists = appliesOn(day);
            var deemed = attributions.deemedIncomeOfThePerson(
                    trust,
                    transferor,
                    incomes.entrySet().stream()
                            .map(income -> SpousalAttributionRequest.IncomeOrLoss.builder()
                                    .name(income.getKey())
                                    .amount(income.getValue())
                                    .fromPropertyShare(share)
                                    .personExistsAndResident(exists)
                                    .build())
                            .toList(),
                    Year.from(day),
                    plan);
            Money foreign = distributions.foreignIncome().times(share).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
            return Distributions.builder()
                    .interest(getRequired(deemed, INTEREST))
                    .foreignIncome(getRequired(deemed, FOREIGN_INCOME))
                    .foreignTax(
                            foreign.equals(Money.ZERO)
                                    ? Money.ZERO
                                    : distributions
                                            .foreignTax()
                                            .times(share)
                                            .proRata(getRequired(deemed, FOREIGN_INCOME), foreign)
                                            .toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                    .eligibleDividends(getRequired(deemed, ELIGIBLE_DIVIDENDS))
                    .nonEligibleDividends(getRequired(deemed, NON_ELIGIBLE_DIVIDENDS))
                    .capitalGains(getRequired(deemed, CAPITAL_GAINS))
                    .build();
        }

        /**
         * Of a gain or loss from disposing of the holdings (or property substituted for them), the transfer's share
         * from them, what the calculator answers s. 75(2) deems the transferor's; none asked of a nil one. The part is
         * named by what it is of, the trust's investments (the payer its payouts out of them name).
         *
         * @param existsResident the transferor exists and is resident in Canada when it arises
         */
        Money deemedGain(Money gain, Rate share, boolean existsResident, LocalDate day) {
            if (gain.equals(Money.ZERO)) {
                return Money.ZERO;
            }
            String investments = trust.getId().value();
            return getRequired(
                    attributions.deemedCapitalGainOrLossOfThePerson(
                            trust,
                            transferor,
                            List.of(SpousalAttributionRequest.IncomeOrLoss.builder()
                                    .name(investments)
                                    .amount(gain)
                                    .fromPropertyShare(share)
                                    .personExistsAndResident(existsResident)
                                    .build()),
                            Year.from(day),
                            plan),
                    investments);
        }

        boolean appliesOn(LocalDate date) {
            return ContributedProperty.existsResident(transferor, date, plan);
        }

        /** At the end of the day (s. 104(4)): not where the owner dies that day, an alter ego trust's death day. */
        boolean appliesAtEndOf(LocalDate day) {
            return ContributedProperty.existsResidentAtEndOf(transferor, day, plan);
        }
    }

    /**
     * Those who transferred an account's holdings to it by the day where s. 75(2) reaches them, as the spousal
     * attribution calculator answers (Reversion).
     */
    static List<PersonId> reversionaryOwners(Trust trust, LocalDate day, DatedPlan plan) {
        return trust.getTransfers().stream()
                .filter(t -> !trust.dateOf(t).isAfter(day))
                .flatMap(t -> owners(t, plan).keySet().stream())
                .distinct()
                .filter(owner -> plan.contributionTerms().transferredIs(trust, owner, AttributedUnder.SUBSECTION_75_2))
                .toList();
    }

    /**
     * Those who transferred an account's holdings to it (each owner of a co-owned account their share), in the order
     * they first did; none for a trust given none.
     */
    static List<PersonId> transferors(Trust trust, DatedPlan plan) {
        return trust.getTransfers().stream()
                .flatMap(t -> owners(t, plan).keySet().stream())
                .distinct()
                .toList();
    }

    /** The account's owners, each with their share of what it gives. */
    private static Map<PersonId, Rate> owners(Trust.Transfer transfer, DatedPlan plan) {
        return plan.request().getAccounts().stream()
                .filter(a -> a.getId().equals(transfer.getFromAccountId()))
                .map(a -> ((NonRegisteredAccount) a).holderShares())
                .findFirst()
                .orElse(Map.of());
    }

    private static Portfolio holdings(Trust trust, DatedPlan plan) {
        var assumed = plan.request().getAssumptions().getAnnualReturnRate();
        return trust.findHoldings()
                .flatMap(h -> h.normalized(assumed == null ? Rate.ZERO : assumed)
                        .findPortfolio(InvestmentId.of(trust.getId().value()), true))
                .orElseGet(() -> new Portfolio(List.of()));
    }

    /**
     * What the household's accounts gave it, each on its day at its value and cost base, the trust's from then: for each
     * transfer the run booked that gave holdings, each owner's share their own transfer, by day.
     */
    private static List<Transfer> transfers(Trust trust, DatedPlan plan, PlanRun run, TrustAttributions attributions) {
        if (trust.getTransfers().isEmpty()) {
            return List.of();
        }
        var transfers = new ArrayList<Transfer>();
        run.accounts().stream()
                .flatMap(year -> year.booked().stream())
                .flatMap(flow ->
                        flow instanceof HouseholdFlow.ToTrust t && t.trustId().equals(trust.getId())
                                ? Stream.of(t)
                                : Stream.empty())
                .sorted(Comparator.comparingInt(flow -> listed(trust, flow)))
                .forEach(flow -> flow.findHoldings().ifPresent(holdings -> {
                    var fundedBy = flow.findFundedBy().orElse(Map.of());
                    holdings.forEach((owner, given) -> transfers.add(new Transfer(
                            owner,
                            flow.date(),
                            transfers.size(),
                            given.copy(),
                            Reversion.of(trust, owner, plan, attributions),
                            fundedBy.getOrDefault(owner, Map.of()))));
                }));
        // The time they land in; a tie for a cent between them is the plan's list's order (inPlanOrder), not the day's.
        transfers.sort(Comparator.comparing(t -> t.on));
        return transfers;
    }

    /** The place in the trust's list of the transfer the flow carries out. */
    private static int listed(Trust trust, HouseholdFlow.ToTrust flow) {
        var listed = trust.getTransfers();
        for (int i = 0; i < listed.size(); i++) {
            var transfer = listed.get(i);
            if (transfer.getFromAccountId().equals(flow.fromAccountId())
                    && trust.dateOf(transfer).equals(flow.date())) {
                return i;
            }
        }
        return listed.size();
    }

    private static List<Integer> inPlanOrder(List<Transfer> transfers) {
        return IntStream.range(0, transfers.size())
                .boxed()
                .sorted(Comparator.comparingInt(i -> transfers.get(i).rank))
                .toList();
    }

    /**
     * Each trust's transfers of an account in the year: what each gives, out of the household on its day, the settlor's
     * share at its cost to their alter ego or joint trust (s. 73(1.01)(c)), anyone else's at its value (s. 69(1)(b)),
     * worked out then.
     */
    public static List<HouseholdFlow.Scheduled> transfersIn(Year year, DatedPlan plan) {
        var flows = new ArrayList<HouseholdFlow.Scheduled>();
        for (var trust : plan.request().getTrusts()) {
            for (var transfer : trust.getTransfers()) {
                LocalDate day = trust.dateOf(transfer);
                if (Year.from(day).equals(year)) {
                    flows.add(HouseholdFlow.ToTrust.builder()
                            .date(day)
                            .amount(Money.ZERO)
                            .fromAccountId(transfer.getFromAccountId())
                            .trustId(trust.getId())
                            .requested(transfer.findAmount().orElse(null))
                            .atCostFor(
                                    trust.getTrustType().isLifetimeBenefit()
                                            ? trust.findSettlorId()
                                                    .filter(settlor ->
                                                            ContributedProperty.existsResident(settlor, day, plan))
                                                    .orElse(null)
                                            : null)
                            .build());
                }
            }
        }
        return flows;
    }

    /** Money in (a positive amount) or out of the trust on a day. */
    @Builder(toBuilder = true)
    record Move(LocalDate date, Money amount) {
        Move {
            requireNonNull(date);
            requireNonNull(amount);
        }
    }

    /**
     * What the year's holdings earned (T3 lines 4, 5 and the dividends; s. 12(1)(c), (j), (k), s. 82(1)) and the gains
     * they realized on a sale (s. 38, s. 40(3)); on the s. 104(4) day, what they were then, as the T3 asks them.
     *
     * @param deemed the deemed disposition's gain, a loss negative
     * @param held the holdings at the end of the s. 104(4) day: their cost amount and value then
     * @param transferred what the account's holdings (and property substituted for them) earned and realized, by
     *     transferor, in the order they first transferred
     */
    @Builder(toBuilder = true)
    record Earned(
            Distributions distributions,
            Money realized,
            Money deemed,
            EstateIncomeTaxRequest.@Nullable Holding held,
            List<Transferred> transferred) {
        Earned {
            requireNonNull(distributions);
            requireNonNull(realized);
            requireNonNull(deemed);
            transferred = List.copyOf(transferred);
        }

        /** The transferor's; none for one who transferred nothing. */
        Optional<Transferred> findTransferred(PersonId transferor) {
            return transferred.stream()
                    .filter(t -> t.transferor().equals(transferor))
                    .findFirst();
        }

        /** Of the distributions, the account's holdings' (and property substituted for them), every transferor's. */
        Distributions fromProperty() {
            return transferred.stream().map(Transferred::fromProperty).reduce(Distributions.NONE, Distributions::plus);
        }

        /** Of theirs, what s. 75(2) makes the transferors'. */
        Distributions attributed() {
            return transferred.stream().map(Transferred::attributed).reduce(Distributions.NONE, Distributions::plus);
        }

        /** Every transferor's {@link Transferred#gainsFromProperty}. */
        Money gainsFromProperty() {
            return Money.sum(
                    transferred.stream().map(Transferred::gainsFromProperty).toList());
        }

        /** Each transferor's capital losses s. 75(2) makes theirs (Transferred.attributedCapitalGains), negative. */
        Money attributedCapitalLosses() {
            return Money.sum(transferred.stream()
                    .map(t -> t.attributedCapitalGains().min(Money.ZERO))
                    .toList());
        }

        /** Distributed and realized on a sale, as booked (its T3 takes the capital property calculator's Schedule 1). */
        Money capitalGains() {
            return distributions
                    .capitalGains()
                    .plus(distributions.returnOfCapitalGain())
                    .plus(realized);
        }

        /** A loss from the account's holdings is the transferor's (s. 75(2)): the gains paid out are without it. */
        Money payableCapitalGains() {
            return capitalGains().minus(attributedCapitalLosses()).atLeastZero();
        }

        Optional<EstateIncomeTaxRequest.Holding> findHeld() {
            return Optional.ofNullable(held);
        }

        /** With what the year earned and realized after these, by transferor (Transferred.andThen). */
        private Earned andThen(List<Transferred> later) {
            var byTransferor = new LinkedHashMap<PersonId, Transferred>();
            transferred.forEach(t -> byTransferor.put(t.transferor(), t));
            later.forEach(t -> byTransferor.merge(t.transferor(), t, Transferred::andThen));
            return toBuilder().transferred(List.copyOf(byTransferor.values())).build();
        }
    }

    /**
     * What one transferor's transfers of an account's holdings (and property substituted for them) earned and realized
     * in the year, whoever's the law makes it.
     *
     * @param reverts s. 75(2) reaches them: the transferor a capital beneficiary
     * @param fundedBy who funded what they transferred, by share (Funders): of several transfers, by their shares of the
     *     investments at the year's end
     * @param property their share of the investments at the year's end
     * @param fromProperty of the distributions, theirs
     * @param fromPropertyRealized of the gains realized on a sale, theirs
     * @param attributed of theirs, what s. 75(2) makes the transferor's
     * @param deemedFromProperty of the deemed disposition's gain, theirs, where s. 75(2) doesn't make it the
     *     transferor's
     * @param deemedAttributed of the deemed disposition's gain, theirs, where s. 75(2) makes it the transferor's
     */
    @Builder(toBuilder = true)
    record Transferred(
            PersonId transferor,
            boolean reverts,
            Map<HouseholdFlow.Funder, Ratio> fundedBy,
            Rate property,
            Distributions fromProperty,
            Money fromPropertyRealized,
            Distributions attributed,
            Money attributedRealized,
            Money deemedFromProperty,
            Money deemedAttributed) {
        Transferred {
            requireNonNull(transferor);
            fundedBy = unmodifiableMap(new LinkedHashMap<>(fundedBy));
            requireNonNull(property);
            requireNonNull(fromProperty);
            requireNonNull(fromPropertyRealized);
            requireNonNull(attributed);
            requireNonNull(attributedRealized);
            requireNonNull(deemedFromProperty);
            requireNonNull(deemedAttributed);
        }

        /**
         * The trust's gains over its losses from disposing of the holdings (and property substituted for them) that s.
         * 75(2) doesn't make the transferor's: its sales', a return of capital past their cost base's (s. 40(3)) and the
         * deemed disposition's. A fund's capital gains distributed are no disposition of the units (s. 104(21) deems a
         * gain from "the disposition of capital property" only for ss. 3 and 111).
         */
        Money gainsFromProperty() {
            return fromPropertyRealized
                    .minus(attributedRealized)
                    .plus(fromProperty.returnOfCapitalGain())
                    .minus(attributed.returnOfCapitalGain())
                    .plus(deemedFromProperty);
        }

        /** Of the capital gains, those s. 75(2) makes the transferor's: distributed and realized on a sale. */
        Money attributedCapitalGains() {
            return attributed
                    .capitalGains()
                    .plus(attributed.returnOfCapitalGain())
                    .plus(attributedRealized);
        }

        /** These and the same transferor's other transfers' together, each funder's share weighed by theirs. */
        private static Transferred of(List<Transferred> transfers) {
            var result = transfers.getFirst();
            for (var other : transfers.subList(1, transfers.size())) {
                result = result.plus(other);
            }
            Rate all = result.property;
            if (transfers.size() == 1 || !all.isPositive()) {
                return result;
            }
            Ratio allExact = Ratio.of(all);
            var funders = new LinkedHashMap<HouseholdFlow.Funder, Ratio>();
            for (var t : transfers) {
                Ratio weight = Ratio.of(t.property).dividedBy(allExact);
                t.fundedBy.forEach((p, share) -> funders.merge(p, share.times(weight), Ratio::plus));
            }
            return result.toBuilder().fundedBy(funders).build();
        }

        /** With what the same transferor's transfers earned and realized after these: their shares and funders then. */
        private Transferred andThen(Transferred later) {
            return plus(later).toBuilder()
                    .property(later.property)
                    .fundedBy(later.fundedBy)
                    .build();
        }

        private Transferred plus(Transferred other) {
            return toBuilder()
                    .reverts(reverts || other.reverts)
                    .property(property.plus(other.property))
                    .fromProperty(fromProperty.plus(other.fromProperty))
                    .fromPropertyRealized(fromPropertyRealized.plus(other.fromPropertyRealized))
                    .attributed(attributed.plus(other.attributed))
                    .attributedRealized(attributedRealized.plus(other.attributedRealized))
                    .deemedFromProperty(deemedFromProperty.plus(other.deemedFromProperty))
                    .deemedAttributed(deemedAttributed.plus(other.deemedAttributed))
                    .build();
        }
    }

    /**
     * A beneficiary's part of what the holdings earned in the year, paid at its end (s. 104(6), (13)): interest as
     * other income (T3 slip box 26), dividends designated as dividends (s. 104(19), boxes 49 and 23), gains designated
     * as gains (s. 104(21), box 21).
     *
     * @param personId whom it's paid (a person, or one of the plan's corporations), or the transferor for what the
     *     trust keeps that s. 75(2) makes theirs
     * @param taxpayerId whose income it is: the beneficiary's, or the transferor's (s. 75(2)), reported on a T3 slip in
     *     their name
     * @param toDependant a dependant's, leaving the plan
     * @param kept kept by the trust, the transferor's income all the same (s. 75(2)): no money comes with it
     * @param contributors the transferor's by s. 75(2), paid out or kept: no income of the trust's
     * @param foreignIncome s. 75(2)'s alone, as the holdings' slips report it, before its foreign tax (its T3 slip
     *     nets it)
     */
    @Builder(toBuilder = true)
    public record Payout(
            PartyId personId,
            PartyId taxpayerId,
            boolean toDependant,
            boolean kept,
            boolean contributors,

            @FormLine(form = Form.T3_SLIP, line = "26", name = "Other income", precision = Precision.CENTS)
            Money interest,

            @FormLine(
                    form = Form.T3_SLIP,
                    line = "49",
                    name = "Actual amount of eligible dividends",
                    precision = Precision.CENTS)
            Money eligibleDividends,

            @FormLine(
                    form = Form.T3_SLIP,
                    line = "23",
                    name = "Actual amount of dividends other than eligible dividends",
                    precision = Precision.CENTS)
            Money nonEligibleDividends,

            @FormLine(form = Form.T3_SLIP, line = "21", name = "Capital gains", precision = Precision.CENTS)
            Money capitalGains,

            @FormLine(form = Form.T5, line = "15", name = "Foreign income", precision = Precision.CENTS)
            Money foreignIncome,

            @FormLine(form = Form.T5, line = "16", name = "Foreign tax paid", precision = Precision.CENTS)
            Money foreignTax) {
        public Payout {
            requireNonNull(personId);
            requireNonNull(taxpayerId);
            requireNonNull(interest);
            requireNonNull(eligibleDividends);
            requireNonNull(nonEligibleDividends);
            requireNonNull(capitalGains);
            requireNonNull(foreignIncome);
            requireNonNull(foreignTax);
        }

        static PayoutBuilder builder() {
            return new PayoutBuilder().foreignIncome(Money.ZERO).foreignTax(Money.ZERO);
        }

        /** Paid to one of the plan's corporations, its own or s. 75(2)'s part. */
        boolean toCorporation() {
            return personId.findCorporation().isPresent();
        }

        public Money total() {
            return interest.plus(eligibleDividends)
                    .plus(nonEligibleDividends)
                    .plus(capitalGains)
                    .plus(foreignIncome);
        }

        /** Nothing of any kind: a loss is something. */
        boolean isNil() {
            return Stream.of(interest, eligibleDividends, nonEligibleDividends, capitalGains, foreignIncome)
                    .allMatch(Money::isZero);
        }

        Payout plus(Payout other) {
            return toBuilder()
                    .interest(interest.plus(other.interest))
                    .eligibleDividends(eligibleDividends.plus(other.eligibleDividends))
                    .nonEligibleDividends(nonEligibleDividends.plus(other.nonEligibleDividends))
                    .capitalGains(capitalGains.plus(other.capitalGains))
                    .foreignIncome(foreignIncome.plus(other.foreignIncome))
                    .foreignTax(foreignTax.plus(other.foreignTax))
                    .build();
        }

        Payout minus(Payout other) {
            return toBuilder()
                    .interest(interest.minus(other.interest))
                    .eligibleDividends(eligibleDividends.minus(other.eligibleDividends))
                    .nonEligibleDividends(nonEligibleDividends.minus(other.nonEligibleDividends))
                    .capitalGains(capitalGains.minus(other.capitalGains))
                    .foreignIncome(foreignIncome.minus(other.foreignIncome))
                    .foreignTax(foreignTax.minus(other.foreignTax))
                    .build();
        }
    }

    /**
     * What the trust pays out of what its holdings earned, by its allocation among those it may pay on December 31:
     * their interest, dividends and the gains distributed or realized on a sale (a net loss is kept, as its foreign
     * income and the deemed disposition's gain, which brings no money: docs/model/trusts.md, Conventions).
     */
    static List<Payout> payouts(Trust trust, Year year, Earned earned, DatedPlan plan, int designatedPersonUnderAge) {
        var d = earned.distributions();
        Money gains = earned.payableCapitalGains();
        if (d.interest()
                .plus(d.eligibleDividends())
                .plus(d.nonEligibleDividends())
                .plus(gains)
                .isZero()) {
            return List.of();
        }
        var payable = TrustPayouts.payable(trust, year.atDay(year.length()), plan, designatedPersonUnderAge);
        var dependants =
                plan.request().getDependants().stream().map(Dependant::getId).toList();
        var allocation = trust.getAllocation();
        // Each kind paid to the cent, rounded down so no payout of its income passes the income (s. 104(6)(b),
        // (13)(a)): the fraction is kept.
        var interest = allocation.paid(trust.getId(), centsOf(d.interest()), payable, dependants);
        var eligible = allocation.paid(trust.getId(), centsOf(d.eligibleDividends()), payable, dependants);
        var nonEligible = allocation.paid(trust.getId(), centsOf(d.nonEligibleDividends()), payable, dependants);
        var gained = allocation.paid(trust.getId(), centsOf(gains), payable, dependants);
        return payable.stream()
                .map(Trust.Beneficiary::getBeneficiaryId)
                .map(party -> Payout.builder()
                        .personId(party)
                        .taxpayerId(party)
                        .toDependant(
                                party.findPerson().filter(dependants::contains).isPresent())
                        .interest(interest.getOrDefault(party, Money.ZERO))
                        .eligibleDividends(eligible.getOrDefault(party, Money.ZERO))
                        .nonEligibleDividends(nonEligible.getOrDefault(party, Money.ZERO))
                        .capitalGains(gained.getOrDefault(party, Money.ZERO))
                        .build())
                .filter(p -> p.total().isPositive())
                .toList();
    }

    private static Money centsOf(Money income) {
        return income.roundedTo(Money.CENT, RoundingMode.DOWN);
    }

    /**
     * Sold out of the holdings at the year's end to pay these: the sale's gain is the trust's, realized once what it
     * pays out is decided. A s. 104(4) day on December 31 disposes of what's left at the end of it, after the sale.
     */
    Earned paidOut(Earned earned, List<Payout> payouts) {
        Money paid = Money.sum(payouts.stream().map(Payout::total).toList());
        var day = deemedAtYearEnd;
        if (!paid.isPositive() && day == null) {
            return earned;
        }
        var result = earned;
        if (paid.isPositive()) {
            var shares = shares();
            Money gain = apply(paid.negate(), grownTo.minusDays(1));
            var parts = gain.sharedByShares(byTransfer(shares));
            for (int i = 0; i < transfers.size(); i++) {
                var transfer = transfers.get(i);
                transfer.realized(gain, getRequired(parts, transfer), shares.get(i), grownTo.minusDays(1));
            }
            result = result.toBuilder().realized(result.realized().plus(gain)).build();
        }
        if (day != null) {
            deemedAtYearEnd = null;
            var held = held(day);
            result = result.toBuilder().held(held).deemed(disposeOf(day)).build();
        }
        return result.andThen(taken());
    }

    /**
     * Of the year's taxable dividends from the holdings, each type's part its payouts designate under s. 104(19) to the
     * plan's corporations, as the year's payouts pay them (s. 75(2)'s parts designated to the contributor), for s.
     * 112(3.2)(b) on the shares they were received on: a designation is of a portion of each dividend, which keeps its
     * type, and the return designates an amount of each type, so each dividend takes its type's share (a convention,
     * docs/model/trusts.md).
     */
    static Designated designatedToCorporations(
            Trust trust, Year year, Earned earned, DatedPlan plan, int designatedPersonUnderAge) {
        var d = earned.distributions();
        if (!d.eligibleDividends().plus(d.nonEligibleDividends()).isPositive()) {
            return Designated.NONE;
        }
        var toCorporations =
                attributed(payouts(trust, year, earned, plan, designatedPersonUnderAge), earned, earned).stream()
                        .filter(p -> p.toCorporation() && !p.contributors())
                        .toList();
        Money eligible =
                Money.sum(toCorporations.stream().map(Payout::eligibleDividends).toList());
        Money nonEligible = Money.sum(
                toCorporations.stream().map(Payout::nonEligibleDividends).toList());
        return Designated.builder()
                .eligible(share(eligible, d.eligibleDividends()))
                .nonEligible(share(nonEligible, d.nonEligibleDividends()))
                .build();
    }

    private static Ratio share(Money part, Money whole) {
        return part.isPositive() && whole.isPositive() ? Ratio.of(part, whole) : Ratio.ZERO;
    }

    /** The shares of the year's eligible and other taxable dividends designated to corporations. */
    @Builder
    record Designated(Ratio eligible, Ratio nonEligible) {
        static final Designated NONE = Designated.builder()
                .eligible(Ratio.ZERO)
                .nonEligible(Ratio.ZERO)
                .build();

        Designated {
            requireNonNull(eligible);
            requireNonNull(nonEligible);
        }
    }

    /** The year's shares of the holdings' taxable dividends designated to corporations (designatedToCorporations). */
    void designated(Year year, Designated shares) {
        trades.designatedToCorporations(account, year, shares.eligible(), shares.nonEligible());
    }

    /**
     * With the year's losses the loss rules suspend on its sales and realize of those suspended (s. 40(3.4)): each a
     * gain more, or less, of the trust's, and of each transfer its share of the sale's, s. 75(2)'s where it makes the
     * transferor's on the day the loss is the trust's.
     */
    Earned withLosses(Earned earned, PropertyTrades.Denied denied) {
        if (denied.suspended().isEmpty()
                && denied.realized().isEmpty()
                && denied.lessDividendsReceivedOn().isEmpty()
                && denied.lessDividendsReceivedDeemed().isEmpty()) {
            return earned;
        }
        Money realized = earned.realized();
        Money deemed = earned.deemed();
        var byTransferor = new LinkedHashMap<PersonId, Transferred>();
        earned.transferred().forEach(t -> byTransferor.put(t.transferor(), t));
        // s. 112(3.2), (3.3) on the s. 104(4) day: what they took off a property's loss is a gain more of the day's.
        for (var less : denied.lessDividendsReceivedDeemed().entrySet()) {
            if (less.getKey().equals(deemedDay)) {
                Money now = deemed.plus(less.getValue());
                heldBackDeemed(less.getKey(), deemed, now, byTransferor);
                deemed = now;
            }
        }
        // s. 112(3.2): what the dividends on the shares took off a sale's loss is no loss of the trust's.
        for (var less : denied.lessDividendsReceivedOn().entrySet()) {
            realized = realized.plus(less.getValue());
            heldBack(less.getKey(), less.getKey(), less.getValue(), byTransferor);
        }
        for (var loss : denied.suspended()) {
            realized = realized.plus(loss.loss());
            heldBack(loss.day(), loss.day(), loss.loss(), byTransferor);
        }
        for (var part : denied.realized()) {
            realized = realized.minus(part.loss());
            heldBack(part.sold(), part.day(), part.loss().negate(), byTransferor);
        }
        return earned.toBuilder()
                .realized(realized)
                .deemed(deemed)
                .transferred(List.copyOf(byTransferor.values()))
                .build();
    }

    /**
     * The s. 104(4) day's gain {@code was} become {@code now}: each transfer's share of it and what s. 75(2) deems the
     * transferor's of it, as the day shared them (disposeOf), moved by the difference.
     */
    private void heldBackDeemed(LocalDate day, Money was, Money now, Map<PersonId, Transferred> byTransferor) {
        var shares = requireNonNull(deemedShares);
        var wasParts = was.sharedByShares(byTransfer(shares));
        var nowParts = now.sharedByShares(byTransfer(shares));
        for (int i = 0; i < transfers.size(); i++) {
            var transfer = transfers.get(i);
            var theirs = byTransferor.get(transfer.transferor);
            if (theirs == null) {
                continue;
            }
            Money part = getRequired(nowParts, transfer).minus(getRequired(wasParts, transfer));
            Money attributed = transfer.deemedAtEndOf(day, now, shares.get(i))
                    .minus(transfer.deemedAtEndOf(day, was, shares.get(i)));
            byTransferor.put(
                    transfer.transferor,
                    theirs.toBuilder()
                            .deemedFromProperty(theirs.deemedFromProperty().plus(part.minus(attributed)))
                            .deemedAttributed(theirs.deemedAttributed().plus(attributed))
                            .build());
        }
    }

    /** A gain on the day's sales, each transfer's part of it by what they took of its share, theirs on {@code on}. */
    private void heldBack(LocalDate soldOn, LocalDate on, Money gain, Map<PersonId, Transferred> byTransferor) {
        var day = sold.get(soldOn);
        if (day == null || !day.amount().isPositive()) {
            return;
        }
        var shares = new ArrayList<Ratio>();
        for (int i = 0; i < transfers.size(); i++) {
            shares.add(day.share(i));
        }
        var byTransfer = new LinkedHashMap<Transfer, Ratio>();
        for (int i : inPlanOrder) {
            byTransfer.put(transfers.get(i), shares.get(i));
        }
        var parts = gain.sharedByExactShares(byTransfer);
        for (int i = 0; i < transfers.size(); i++) {
            var transfer = transfers.get(i);
            Money part = getRequired(parts, transfer);
            var theirs = byTransferor.get(transfer.transferor);
            if (part.isZero() || theirs == null) {
                continue;
            }
            byTransferor.put(
                    transfer.transferor,
                    theirs.toBuilder()
                            .fromPropertyRealized(theirs.fromPropertyRealized().plus(part))
                            .attributedRealized(
                                    theirs.attributedRealized().plus(transfer.deemedGain(gain, shares.get(i), on)))
                            .build());
        }
    }

    /** Each transfer's share of the investments, in order. */
    private List<Rate> shares() {
        return transfers.stream().map(t -> t.property).toList();
    }

    /** The transfers by {@code shares}, in the plan's order: each its own holder in a split at the cent. */
    private Map<Transfer, Rate> byTransfer(List<Rate> shares) {
        var byTransfer = new LinkedHashMap<Transfer, Rate>();
        for (int i : inPlanOrder) {
            byTransfer.put(transfers.get(i), shares.get(i));
        }
        return byTransfer;
    }

    /** Each transferor's year as it stands (Transferred.of), each transfer's started afresh: those arrived. */
    private List<Transferred> taken() {
        var byTransferor = new LinkedHashMap<PersonId, List<Transferred>>();
        for (int i : inPlanOrder) {
            var transfer = transfers.get(i);
            if (transfer.arriving == null) {
                byTransferor
                        .computeIfAbsent(transfer.transferor, _ -> new ArrayList<>())
                        .add(transfer.take());
            }
        }
        return byTransferor.values().stream().map(Transferred::of).toList();
    }

    /**
     * s. 75(2) on the account's holdings: of each payout of each kind, their share of the year's income of that kind
     * (and of its gains) is the transferor's income, its money still the beneficiary's; what the trust keeps of their
     * income and gains is the transferor's too, income no money comes with, as are a net loss from them and their
     * foreign income (net of its tax).
     *
     * @param before what the year earned before the payouts' sale
     * @param after with the sale's gain
     */
    static List<Payout> attributed(List<Payout> payouts, Earned before, Earned after) {
        var reverting =
                before.transferred().stream().filter(Transferred::reverts).toList();
        if (reverting.isEmpty()) {
            return payouts;
        }
        var d = before.distributions();
        Money gains = before.payableCapitalGains();
        var shares = new LinkedHashMap<PersonId, Shares>();
        for (var t : reverting) {
            var a = t.attributed();
            shares.put(
                    t.transferor(),
                    Shares.builder()
                            .interest(shareOf(a.interest(), d.interest()))
                            .eligible(shareOf(a.eligibleDividends(), d.eligibleDividends()))
                            .nonEligible(shareOf(a.nonEligibleDividends(), d.nonEligibleDividends()))
                            .gains(shareOf(t.attributedCapitalGains().atLeastZero(), gains))
                            .build());
        }
        var result = new ArrayList<Payout>();
        var paid = new LinkedHashMap<PersonId, Payout>();
        var transferors = List.copyOf(shares.keySet());
        for (var p : payouts) {
            // Each line shared at the cent among the transferors, the rest no one's, so the parts add up to the payout.
            var interest = p.interest().sharedByExactShares(line(shares, Shares::interest));
            var eligible = p.eligibleDividends().sharedByExactShares(line(shares, Shares::eligible));
            var nonEligible = p.nonEligibleDividends().sharedByExactShares(line(shares, Shares::nonEligible));
            var capitalGains = p.capitalGains().sharedByExactShares(line(shares, Shares::gains));
            var rest = p;
            var parts = new ArrayList<Payout>();
            for (int i = 0; i < transferors.size(); i++) {
                var theirs = p.toBuilder()
                        .interest(getRequired(interest, transferors.get(i)))
                        .eligibleDividends(getRequired(eligible, transferors.get(i)))
                        .nonEligibleDividends(getRequired(nonEligible, transferors.get(i)))
                        .capitalGains(getRequired(capitalGains, transferors.get(i)))
                        .taxpayerId(transferors.get(i))
                        .contributors(true)
                        .build();
                rest = rest.minus(theirs);
                parts.add(theirs);
                paid.merge(transferors.get(i), theirs, Payout::plus);
            }
            result.add(rest);
            result.addAll(parts);
        }
        for (var t : reverting) {
            var transferor = t.transferor();
            var a = t.attributed();
            var theirs = paid.getOrDefault(transferor, nil(transferor));
            Money saleGain = after.findTransferred(transferor)
                    .map(Transferred::attributedRealized)
                    .orElse(t.attributedRealized())
                    .minus(t.attributedRealized());
            result.add(Payout.builder()
                    .personId(transferor)
                    .taxpayerId(transferor)
                    .toDependant(false)
                    .kept(true)
                    .contributors(true)
                    .interest(a.interest().minus(theirs.interest()).atLeastZero())
                    .eligibleDividends(a.eligibleDividends()
                            .minus(theirs.eligibleDividends())
                            .atLeastZero())
                    .nonEligibleDividends(a.nonEligibleDividends()
                            .minus(theirs.nonEligibleDividends())
                            .atLeastZero())
                    // s. 75(2): their whole capital gain or loss from the property, regardless of losses on other
                    // holdings, less what payouts already attributed to them, plus the payout sale's part.
                    .capitalGains(t.attributedCapitalGains()
                            .minus(theirs.capitalGains())
                            .plus(saleGain))
                    .foreignIncome(a.foreignIncome())
                    .foreignTax(a.foreignTax())
                    .build());
        }
        return result.stream().filter(p -> !p.isNil()).toList();
    }

    /** A transferor's share of each kind of the year's income and gains, s. 75(2)'s. */
    @Builder
    private record Shares(Ratio interest, Ratio eligible, Ratio nonEligible, Ratio gains) {}

    /** Each transferor's share of a line. */
    private static Map<PersonId, Ratio> line(Map<PersonId, Shares> shares, Function<Shares, Ratio> line) {
        var byTransferor = new LinkedHashMap<PersonId, Ratio>();
        shares.forEach((transferor, theirs) -> byTransferor.put(transferor, line.apply(theirs)));
        return byTransferor;
    }

    private static Payout nil(PersonId person) {
        return Payout.builder()
                .personId(person)
                .taxpayerId(person)
                .interest(Money.ZERO)
                .eligibleDividends(Money.ZERO)
                .nonEligibleDividends(Money.ZERO)
                .capitalGains(Money.ZERO)
                .build();
    }

    private static Ratio shareOf(Money part, Money whole) {
        return part.isPositive() && whole.isPositive() ? Ratio.of(part, whole) : Ratio.ZERO;
    }

    /**
     * The taxpayers' payouts, into the household's cash-flow account on December 31, each their income of its kind as
     * far as it is of the trust's income (s. 104(13)(a)), the rest a payment of capital, no one's income
     * (EstateT3Slip.incomePayable); s. 75(2)'s the contributor's whole.
     */
    static List<HouseholdFlow.Scheduled> householdFlows(List<TrustYear> years, DatedPlan plan) {
        AccountId cashFlow =
                CashAccount.getCashFlowAccount(plan.request().getAccounts()).getId();
        var flows = new ArrayList<HouseholdFlow.Scheduled>();
        for (var year : years) {
            LocalDate end = year.year().atDay(year.year().length());
            var trust = plan.request().getTrusts().stream()
                    .filter(t -> t.getId().equals(year.trustId()))
                    .findFirst()
                    .orElseThrow();
            @Nullable LocalDate death = TrustYears.lifetimeBeneficiaryDeath(trust, plan);
            var incomes = ofIncome(year, death, plan);
            for (int i = 0; i < year.paidOut().size(); i++) {
                var p = year.paidOut().get(i);
                var ofIncome = incomes.get(i);
                // A dependant's money leaves the plan, a corporation's goes to its own year (corporateFlows); what s.
                // 75(2) makes the transferor's of it is theirs all the same.
                boolean moneyLeaves = p.kept() || p.toDependant() || p.toCorporation();
                if ((p.toDependant() || p.toCorporation()) && p.taxpayerId().equals(p.personId())) {
                    continue;
                }
                var part = TrustSlipPart.builder()
                        .deemedIncomeOfThePerson(p.contributors())
                        .individualWhoseDeathIsThatDeath(TrustYears.thatDeath(p.personId(), death, plan))
                        .build();
                Stream.of(
                                Map.entry(TaxCharacter.TRUST_INCOME, p.interest()),
                                Map.entry(TaxCharacter.TRUST_ELIGIBLE_DIVIDEND, p.eligibleDividends()),
                                Map.entry(TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND, p.nonEligibleDividends()),
                                // A loss too, "in brackets" on the slip's box 21 (T4013): Schedule 3 line 17600.
                                Map.entry(TaxCharacter.TRUST_CAPITAL_GAIN, p.capitalGains()),
                                // Foreign property income, its tax deducted on the slip: T1 line 12100.
                                Map.entry(TaxCharacter.INTEREST, foreignIncome(p, year)))
                        .filter(e -> !e.getValue().isZero())
                        .forEach(e -> {
                            Money paid = e.getValue();
                            Money income = getRequired(ofIncome, e.getKey());
                            @Nullable
                            TrustSlipPart slipPart = e.getKey() == TaxCharacter.TRUST_ELIGIBLE_DIVIDEND
                                            || e.getKey() == TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND
                                    ? part
                                    : null;
                            if (moneyLeaves) {
                                if (!income.isZero()) {
                                    flows.add(HouseholdFlow.DeemedIncome.builder()
                                            .date(end)
                                            .amount(income)
                                            .personId(p.taxpayerId().requirePerson())
                                            .character(e.getKey())
                                            .trustId(year.trustId())
                                            .trustSlipPart(slipPart)
                                            .build());
                                }
                                return;
                            }
                            if (!income.isZero()) {
                                flows.add(paid(
                                                end,
                                                income,
                                                cashFlow,
                                                p.taxpayerId().requirePerson(),
                                                e.getKey(),
                                                year.trustId())
                                        .toBuilder()
                                        .trustSlipPart(slipPart)
                                        .build());
                            }
                            Money capital = paid.minus(income);
                            if (!capital.isZero()) {
                                flows.add(paid(
                                        end,
                                        capital,
                                        cashFlow,
                                        p.taxpayerId().requirePerson(),
                                        TaxCharacter.NON_TAXABLE,
                                        year.trustId()));
                            }
                        });
            }
        }
        return flows;
    }

    /**
     * The plan's corporations' payouts, into each one's cash-flow account on December 31 (CorporateFlow
     * .FromTrustInvestments): each kind its income of its character as far as it is of the trust's income (s.
     * 104(13)(a)), the rest a payment of capital, NON_TAXABLE; s. 75(2)'s part the contributor's income (householdFlows),
     * the corporation's cash all NON_TAXABLE.
     */
    static List<CorporateFlow.Scheduled> corporateFlows(List<TrustYear> years, DatedPlan plan) {
        var flows = new ArrayList<CorporateFlow.Scheduled>();
        for (var year : years) {
            if (year.paidOut().stream().noneMatch(Payout::toCorporation)) {
                continue;
            }
            LocalDate end = year.year().atDay(year.year().length());
            var trust = plan.request().getTrusts().stream()
                    .filter(t -> t.getId().equals(year.trustId()))
                    .findFirst()
                    .orElseThrow();
            var incomes = ofIncome(year, TrustYears.lifetimeBeneficiaryDeath(trust, plan), plan);
            for (int i = 0; i < year.paidOut().size(); i++) {
                var p = year.paidOut().get(i);
                if (!p.toCorporation()) {
                    continue;
                }
                var corporation = p.personId().findCorporation().orElseThrow();
                var ofIncome = incomes.get(i);
                for (var kind : List.of(
                        Map.entry(TaxCharacter.TRUST_INCOME, p.interest()),
                        Map.entry(TaxCharacter.TRUST_ELIGIBLE_DIVIDEND, p.eligibleDividends()),
                        Map.entry(TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND, p.nonEligibleDividends()),
                        Map.entry(TaxCharacter.TRUST_CAPITAL_GAIN, p.capitalGains()))) {
                    Money paid = kind.getValue();
                    if (!paid.isPositive()) {
                        continue;
                    }
                    Money income = p.contributors() ? Money.ZERO : getRequired(ofIncome, kind.getKey());
                    var flow = CorporateFlow.FromTrustInvestments.builder()
                            .date(end)
                            .corporationId(corporation)
                            .trustId(year.trustId())
                            .accountId(accountOf(year.trustId()));
                    if (income.isPositive()) {
                        flows.add(flow.amount(income)
                                .character(corporations(kind.getKey()))
                                .build());
                    }
                    Money capital = paid.minus(income);
                    if (capital.isPositive()) {
                        flows.add(flow.amount(capital)
                                .character(TaxCharacter.NON_TAXABLE)
                                .build());
                    }
                }
            }
        }
        return flows;
    }

    /** A T3 slip's kind as a corporation books it: its dividends as a portfolio's (Schedule 3), the rest as they are. */
    private static TaxCharacter corporations(TaxCharacter kind) {
        return switch (kind) {
            case TRUST_ELIGIBLE_DIVIDEND -> TaxCharacter.ELIGIBLE_DIVIDEND;
            case TRUST_NON_ELIGIBLE_DIVIDEND -> TaxCharacter.NON_ELIGIBLE_DIVIDEND;
            default -> kind;
        };
    }

    /**
     * Of each payout in the year's order, the part of each kind that is of the trust's income (s. 104(13)(a)), its part
     * of its slip's as the T3 writes it (TrustIncomeParts): after the payouts before it on the slip, the dividends' of
     * the corporations in the year first (TrustYears.allocations); s. 75(2)'s whole.
     */
    private static List<Map<TaxCharacter, Money>> ofIncome(TrustYear year, @Nullable LocalDate death, DatedPlan plan) {
        var parts = TrustIncomeParts.of(year.request(), year.tax());
        var before = dividendsPaidBefore(year, death, plan);
        var incomes = new ArrayList<Map<TaxCharacter, Money>>();
        for (var p : year.paidOut()) {
            boolean thatDeath = TrustYears.thatDeath(p.personId(), death, plan);
            var kinds = new EnumMap<TaxCharacter, Money>(TaxCharacter.class);
            kinds.put(TaxCharacter.TRUST_INCOME, p.interest());
            kinds.put(TaxCharacter.TRUST_ELIGIBLE_DIVIDEND, p.eligibleDividends());
            kinds.put(TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND, p.nonEligibleDividends());
            kinds.put(TaxCharacter.TRUST_CAPITAL_GAIN, p.capitalGains());
            kinds.put(TaxCharacter.INTEREST, foreignIncome(p, year));
            kinds.replaceAll((kind, paid) -> {
                if (p.contributors()) {
                    return paid;
                }
                // A loss is no part of the allocation (TrustYears.allocations), so of no slip's part.
                if (paid.isLessThan(Money.ZERO)) {
                    return parts.ofNoSlip(paid);
                }
                var slip = TrustIncomeParts.Slip.of(p.taxpayerId(), thatDeath, kind);
                Money paidBefore = before.getOrDefault(slip, Money.ZERO);
                before.put(slip, paidBefore.plus(paid));
                return parts.of(slip, paidBefore, paid);
            });
            incomes.add(kinds);
        }
        return incomes;
    }

    /**
     * What the corporations' dividends paid out in the year came to on each slip but s. 75(2)'s, by type: the
     * allocation's dividends less the investments' payouts of them.
     */
    private static Map<TrustIncomeParts.Slip, Money> dividendsPaidBefore(
            TrustYear year, @Nullable LocalDate death, DatedPlan plan) {
        var before = new HashMap<TrustIncomeParts.Slip, Money>();
        for (var a : year.request().getAllocations()) {
            var recipient = a.getRecipientId();
            if (!a.isDeemedIncomeOfThePerson() && recipient != null) {
                before.merge(
                        TrustIncomeParts.Slip.of(
                                recipient, a.isIndividualWhoseDeathIsThatDeath(), TaxCharacter.TRUST_ELIGIBLE_DIVIDEND),
                        a.getEligibleDividends(),
                        Money::plus);
                before.merge(
                        TrustIncomeParts.Slip.of(
                                recipient,
                                a.isIndividualWhoseDeathIsThatDeath(),
                                TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND),
                        a.getNonEligibleDividends(),
                        Money::plus);
            }
        }
        for (var p : year.paidOut()) {
            if (!p.contributors()) {
                boolean thatDeath = TrustYears.thatDeath(p.personId(), death, plan);
                before.merge(
                        TrustIncomeParts.Slip.of(p.taxpayerId(), thatDeath, TaxCharacter.TRUST_ELIGIBLE_DIVIDEND),
                        p.eligibleDividends().negate(),
                        Money::plus);
                before.merge(
                        TrustIncomeParts.Slip.of(p.taxpayerId(), thatDeath, TaxCharacter.TRUST_NON_ELIGIBLE_DIVIDEND),
                        p.nonEligibleDividends().negate(),
                        Money::plus);
            }
        }
        return before;
    }

    /**
     * s. 75(2)'s, its transferor's alone, as their T3 slip reports it: the slip's whole box 25 goes to the one payout
     * the trust keeps for that transferor, which holds while the year has at most one (one kept payout a contributor
     * and year, the s. 75(2) part of the holdings' income); a second would be given the box twice.
     */
    private static Money foreignIncome(Payout payout, TrustYear year) {
        if (!payout.contributors() || !payout.kept()) {
            return Money.ZERO;
        }
        long reverting = year.paidOut().stream()
                .filter(p -> p.contributors() && p.kept() && p.taxpayerId().equals(payout.taxpayerId()))
                .count();
        if (reverting > 1) {
            throw new IllegalStateException("s. 75(2)'s foreign income of " + payout.taxpayerId() + " in "
                    + year.year() + " is the T3 slip's whole box 25, given to one kept payout, but the trust keeps "
                    + reverting);
        }
        return year.tax().deemedForeignIncome(RecipientId.of(payout.taxpayerId()));
    }

    private static HouseholdFlow.Income paid(
            LocalDate date, Money amount, AccountId to, PersonId person, TaxCharacter character, TrustId trust) {
        return HouseholdFlow.Income.builder()
                .date(date)
                .amount(amount)
                .toAccountId(to)
                .personId(person)
                .gross(amount)
                .withheld(Money.ZERO)
                .deductions(TaxableAmounts.NONE)
                .origin(FlowOrigin.SCHEDULED)
                .character(character)
                .trustId(trust)
                .build();
    }

    /**
     * What the last run's payouts differ by from those it ran with, where the runs stop before they settle: the household
     * got the run's before last, the slips are the last's. A warning in the first year they differ.
     */
    static List<Warning> unsettled(
            List<HouseholdFlow.Scheduled> paid,
            List<HouseholdFlow.Scheduled> ranWith,
            List<CorporateFlow.Scheduled> paidToCorporations,
            List<CorporateFlow.Scheduled> corporationsRanWith,
            List<Trust> trusts) {
        var byFlow = new TreeMap<LocalDate, Map<List<Object>, Money>>();
        paid.forEach(f -> byFlow.computeIfAbsent(f.date(), d -> new HashMap<>())
                .merge(List.of(f.findIncomeOf(), f.character()), f.amount(), Money::plus));
        ranWith.forEach(f -> byFlow.computeIfAbsent(f.date(), d -> new HashMap<>())
                .merge(List.of(f.findIncomeOf(), f.character()), f.amount().negate(), Money::plus));
        paidToCorporations.forEach(f -> byFlow.computeIfAbsent(f.date(), d -> new HashMap<>())
                .merge(List.of(f.corporationId(), f.character()), f.amount(), Money::plus));
        corporationsRanWith.forEach(f -> byFlow.computeIfAbsent(f.date(), d -> new HashMap<>())
                .merge(List.of(f.corporationId(), f.character()), f.amount().negate(), Money::plus));
        Money difference = Money.ZERO;
        @Nullable Year first = null;
        for (var day : byFlow.entrySet()) {
            for (Money d : day.getValue().values()) {
                if (!d.isZero()) {
                    difference = difference.plus(d.abs());
                    first = first == null ? Year.from(day.getKey()) : first;
                }
            }
        }
        if (first == null) {
            return List.of();
        }
        return List.of(Warning.builder()
                .year(first)
                .code("TRUST_PAYOUTS_UNSETTLED")
                .about(trusts.stream().<Id>map(Trust::getId).toList())
                .amount(difference)
                .message("The trusts' payouts out of their investments' income, to the household and to the plan's "
                        + "corporations, and the gains s. 75(2) makes a contributor's, didn't settle within the plan's "
                        + "runs: the household's and the corporations' returns take the run's before last, the "
                        + "trusts' slips the last's, apart by this amount in all.")
                .build());
    }

    /** The same payouts to the corporations, to the cent: a run with these pays them what it ran with. */
    static boolean sameCorporatePayouts(List<CorporateFlow.Scheduled> paid, List<CorporateFlow.Scheduled> ranWith) {
        if (paid.size() != ranWith.size()) {
            return false;
        }
        for (int i = 0; i < paid.size(); i++) {
            var a = paid.get(i);
            var b = ranWith.get(i);
            if (!a.date().equals(b.date())
                    || !a.corporationId().equals(b.corporationId())
                    || a.character() != b.character()
                    || !a.amount().minus(b.amount()).isZero()) {
                return false;
            }
        }
        return true;
    }

    /** The same flows, to the cent: a run with these pays what it ran with. */
    static boolean samePayouts(List<HouseholdFlow.Scheduled> paid, List<HouseholdFlow.Scheduled> ranWith) {
        if (paid.size() != ranWith.size()) {
            return false;
        }
        for (int i = 0; i < paid.size(); i++) {
            var a = paid.get(i);
            var b = ranWith.get(i);
            if (!a.date().equals(b.date())
                    || !a.findIncomeOf().equals(b.findIncomeOf())
                    || a.character() != b.character()
                    || !a.amount().minus(b.amount()).isZero()) {
                return false;
            }
        }
        return true;
    }

    /**
     * The year's moves, in date order, made on their days, the holdings grown between them to the year's end.
     *
     * @param deemedOn the s. 104(4) day (TrustDispositionDays), when it falls in the year: the holdings, at the end of
     *     it, deemed disposed of at their value then and reacquired at it, mid-year here; the T3 works the gain
     */
    Earned year(Year year, List<Move> moves, @Nullable LocalDate deemedOn) {
        startYear(year);
        var distributions = Distributions.NONE;
        Money realized = Money.ZERO;
        EstateIncomeTaxRequest.@Nullable Holding held = null;
        Money deemed = Money.ZERO;
        LocalDate end = year.plusYears(1).atDay(1);
        // On December 31 the payouts' sale that day comes before the day's end (paidOut).
        boolean atYearEnd = deemedOn != null && deemedOn.plusDays(1).equals(end);
        deemedAtYearEnd = atYearEnd ? deemedOn : null;
        LocalDate pending = atYearEnd ? null : deemedOn;
        for (var move : moves) {
            if (pending != null && pending.isBefore(move.date())) {
                distributions = distributions.plus(arrive(pending));
                distributions = distributions.plus(grow(pending.plusDays(1)));
                held = held(pending);
                deemed = disposeOf(pending);
                pending = null;
            }
            distributions = distributions.plus(arrive(move.date()));
            distributions = distributions.plus(grow(move.date()));
            var shares = shares();
            Money gain = apply(move.amount(), move.date());
            realized = realized.plus(gain);
            var parts = gain.sharedByShares(byTransfer(shares));
            for (int i = 0; i < transfers.size(); i++) {
                var transfer = transfers.get(i);
                transfer.realized(gain, getRequired(parts, transfer), shares.get(i), move.date());
            }
        }
        if (pending != null) {
            distributions = distributions.plus(arrive(pending));
            distributions = distributions.plus(grow(pending.plusDays(1)));
            held = held(pending);
            deemed = disposeOf(pending);
        }
        distributions = distributions.plus(arrive(end.minusDays(1)));
        distributions = distributions.plus(grow(end));
        return Earned.builder()
                .distributions(distributions)
                .realized(realized)
                .deemed(deemed)
                .held(held)
                .transferred(taken())
                .build();
    }

    /** The s. 104(4) day's disposition of the holdings: its gain, each transfer's share of it theirs. */
    private Money disposeOf(LocalDate day) {
        addCosts(day);
        var before = PropertyTrades.positions(account, portfolio);
        Money deemed = portfolio.disposeAtValue(Rate.ONE);
        trades.reacquired(account, portfolio, before, day);
        deemedDay = day;
        deemedShares = shares();
        var parts = deemed.sharedByShares(byTransfer(shares()));
        transfers.forEach(transfer -> transfer.deemed(day, deemed, getRequired(parts, transfer)));
        return deemed;
    }

    /**
     * Each transfer's holdings, the trust's on their day once a move or the year reaches it: the distributions of the
     * holdings grown to it.
     */
    private Distributions arrive(LocalDate by) {
        var distributions = Distributions.NONE;
        for (var transfer : transfers) {
            if (transfer.arriving != null && !by.isBefore(transfer.on)) {
                distributions = distributions.plus(grow(transfer.on));
                land(transfer);
            }
        }
        return distributions;
    }

    /**
     * The transfer's holdings into the investments: all of them where there were none, else their value's share of
     * them, the others' shares falling by it.
     */
    private void land(Transfer transfer) {
        var arriving = requireNonNull(transfer.arriving);
        transfer.arriving = null;
        var held = PropertyTrades.positions(account, portfolio);
        if (portfolio.isEmpty()) {
            portfolio = arriving;
            transfer.property = Rate.ONE;
            trades.traded(account, portfolio, held, transfer.on, true);
            addCosts(transfer.on);
            return;
        }
        Money before = portfolio.value();
        portfolio = portfolio.plus(arriving);
        trades.traded(account, portfolio, held, transfer.on, true);
        addCosts(transfer.on);
        Money after = portfolio.value();
        if (!after.isPositive()) {
            return;
        }
        Rate kept = before.atLeastZero().shareOf(after);
        for (var other : transfers) {
            if (other != transfer) {
                other.property = other.property.times(kept);
            }
        }
        transfer.property = arriving.value().atLeastZero().shareOf(after);
    }

    /**
     * The holdings as the T3 takes them for the s. 104(4) day: their cost amount and value at its end, each
     * transferor's share of them theirs while s. 75(2) applies; none empty.
     */
    private EstateIncomeTaxRequest.@Nullable Holding held(LocalDate day) {
        // Its cost amount as the day ends, what the household's losses added by then in it.
        addCosts(day);
        if (portfolio.isEmpty()) {
            return null;
        }
        var shares = new LinkedHashMap<PersonId, Rate>();
        for (var transfer : transfers) {
            if (transfer.attributesAtEndOf(day) && transfer.property.isPositive()) {
                shares.merge(transfer.transferor, transfer.property, Rate::plus);
            }
        }
        return EstateIncomeTaxRequest.Holding.builder()
                .name(name)
                .costAmount(portfolio.costBase())
                .fairMarketValue(portfolio.value())
                .contributions(shares.entrySet().stream()
                        .map(e -> EstateIncomeTaxRequest.Contribution.builder()
                                .name(e.getKey().value())
                                .share(e.getValue())
                                .build())
                        .toList())
                .build();
    }

    /**
     * The holdings the T3 takes for the s. 104(4) day {@code day} (Earned.held), a property each (B82): each its cost
     * amount and value at the day's end, the transferors' shares the holdings', and the dividends received on it as one
     * part (PropertyTrades.trustDeemed: its shares taken together, as a sale's), a receipt on the day for each day its
     * shares were acquired, with the facts s. 112(3.31), (3.32) and (3.2)(a)(ii)(C) ask, which the T3 applies; as one
     * where the trades record none.
     */
    List<EstateIncomeTaxRequest.Holding> deemedHoldings(Earned earned, @Nullable LocalDate day) {
        var whole = earned.held();
        if (whole == null || day == null) {
            return whole == null ? List.of() : List.of(whole);
        }
        var properties = trades.trustDeemed(account, day);
        if (properties.isEmpty()) {
            return List.of(whole);
        }
        return properties.stream()
                .map(p -> {
                    var holding = whole.toBuilder()
                            .name(whole.getName() + ": " + p.security())
                            .costAmount(p.costBase())
                            .fairMarketValue(p.value());
                    var received = p.received().stream()
                            .filter(PropertyTrades.DividendsOn::received)
                            .toList();
                    if (!received.isEmpty()) {
                        var part = EstateIncomeTaxRequest.DividendsOnTheShares.builder()
                                .shares(BigDecimal.ONE)
                                .deemedDispositionGainPerShare(
                                        p.deemedDispositionGain() == null
                                                ? null
                                                : UnitPrice.per(p.deemedDispositionGain(), BigDecimal.ONE));
                        var receipts = new ArrayList<EstateIncomeTaxRequest.Received>(received.size());
                        for (var on : received) {
                            receipts.add(EstateIncomeTaxRequest.Received.builder()
                                    .date(day)
                                    .ownedSince(on.ownedSince())
                                    .capitalDividendsPerShare(UnitPrice.per(on.capitalDividends(), BigDecimal.ONE))
                                    .taxableDividendsPerShare(UnitPrice.per(on.taxableDividends(), BigDecimal.ONE))
                                    .designatedToCorporationsPartnershipsOrTrustsPerShare(
                                            UnitPrice.per(on.designatedToCorporations(), BigDecimal.ONE))
                                    .fivePercentOrLessOfEachClassOwned(p.fivePercentOrLessOfEachClassOwned())
                                    .lessThanFivePercentOfEachClassOwned(
                                            on.designatedToCorporations().isPositive()
                                                    && p.lessThanFivePercentOfEachClassOwned())
                                    .build());
                        }
                        part.received(receipts);
                        var dividendsOnTheShares = new ArrayList<>(whole.getDividendsOnTheShares());
                        dividendsOnTheShares.add(part.build());
                        holding.dividendsOnTheShares(dividendsOnTheShares);
                    }
                    return holding.build();
                })
                .toList();
    }

    Money investments() {
        return portfolio.value();
    }

    Money cash() {
        return cash;
    }

    /**
     * Grown to the day, its distributions reinvested: the account's holdings' share of them is income from them, what
     * they buy not that property (as an account's reinvested income is its owner's own, Funders).
     */
    private Distributions grow(LocalDate to) {
        if (!to.isAfter(grownTo)) {
            return Distributions.NONE;
        }
        Money cost = portfolio.costBase();
        var held = PropertyTrades.positions(account, portfolio);
        var distributions = portfolio.grow(grownTo, to, market, DistributionHandling.REINVEST);
        trades.reinvested(account, portfolio, held, to.minusDays(1));
        grownTo = to;
        boolean any = false;
        var parts = distributions.sharedAmong(byTransfer(shares()));
        for (var transfer : transfers) {
            if (transfer.property.isPositive()) {
                transfer.earned(distributions, getRequired(parts, transfer), to.minusDays(1));
                any = true;
            }
        }
        if (any) {
            dilute(portfolio.costBase().minus(cost));
        }
        return distributions;
    }

    /** What isn't the account's holdings comes into the investments: each transfer's share of the value falls by it. */
    private void dilute(Money added) {
        Money value = portfolio.value();
        if (added.isPositive() && value.isPositive()) {
            Rate kept = value.minus(added).atLeastZero().shareOf(value);
            for (var transfer : transfers) {
                transfer.property = transfer.property.times(kept);
            }
        }
    }

    /** Bought with what comes in; sold for what goes out, cash first, booked as trades on the day. Returns the gain. */
    private Money apply(Money amount, LocalDate date) {
        addCosts(date);
        if (amount.isPositive()) {
            if (portfolio.isEmpty()) {
                cash = cash.plus(amount);
            } else {
                var held = PropertyTrades.positions(account, portfolio);
                portfolio.deposit(amount);
                trades.traded(account, portfolio, held, date, true);
                dilute(amount);
            }
            return Money.ZERO;
        }
        Money out = amount.negate();
        Money fromCash = cash.atLeastZero().min(out);
        cash = cash.minus(fromCash);
        Money sold = out.minus(fromCash).min(portfolio.value().atLeastZero());
        var held = PropertyTrades.positions(account, portfolio);
        Money gain = portfolio.withdraw(sold);
        if (sold.isPositive()) {
            trades.traded(account, portfolio, held, date, true);
            this.sold.merge(
                    date,
                    Sold.builder()
                            .amount(sold)
                            .parts(shares().stream()
                                    .map(s -> sold.times(s).toMoney(Precision.CENTS, RoundingMode.HALF_UP))
                                    .toList())
                            .build(),
                    Sold::plus);
        }
        cash = cash.minus(out.minus(fromCash).minus(sold));
        return gain;
    }

    private static LocalDate later(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }
}
