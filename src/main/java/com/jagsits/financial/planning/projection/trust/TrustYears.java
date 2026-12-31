package com.jagsits.financial.planning.projection.trust;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.capital.CapitalPropertyResponse;
import com.jagsits.financial.common.CarryBackWindow;
import com.jagsits.financial.common.DividendType;
import com.jagsits.financial.common.InstalmentBases;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Maps;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.TrustDispositionDays;
import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.RecipientId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.estate.EstateIncomeTaxCalculator;
import com.jagsits.financial.estate.EstateIncomeTaxRequest;
import com.jagsits.financial.personal.attribution.SpousalAttributionRequest;
import com.jagsits.financial.personal.tax.BeneficiaryCode;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.GraduatedRateEstateTax;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.personal.tax.TaxPayments;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.corporation.model.SharesAtDeaths;
import com.jagsits.financial.planning.corporation.projector.CorporationsYear;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.household.projector.AccountSimulation.AccountsYear;
import com.jagsits.financial.planning.household.projector.HouseholdFlow;
import com.jagsits.financial.planning.household.projector.TaxPaymentSchedule;
import com.jagsits.financial.planning.investment.PropertyTrades;
import com.jagsits.financial.planning.investment.TradeRecord;
import com.jagsits.financial.planning.person.InstalmentMethod;
import com.jagsits.financial.planning.projection.DatedPlan;
import com.jagsits.financial.planning.projection.PlanRun;
import com.jagsits.financial.planning.shareholder.FrozenShares;
import com.jagsits.financial.planning.shareholder.HoldingValues;
import com.jagsits.financial.planning.trust.Rollout;
import com.jagsits.financial.planning.trust.Trust;
import com.jagsits.financial.planning.trust.TrustPayout;
import com.jagsits.financial.planning.trust.TrustReceipt;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Each trust's years from the one it was created in: its T3 on the dividends the corporations paid it, less what it
 * paid its beneficiaries out of them (s. 104(6); TrustPayouts, which the run paid them), its tax paid from its cash on
 * its balance-due day. Nothing else it does reaches the household or the corporations, so it's worked out once the run
 * is done.
 */
@RequiredArgsConstructor
final class TrustYears {

    private final EstateIncomeTaxCalculator calculator;
    private final TaxPayments payments;
    private final TrustAttributions attributions;
    private final CorporateTaxCalculator corporateTax;
    private final PersonalTaxRules taxRules;

    /** The trusts' years, and their investments' trades in each (TrustTrades). */
    @Builder(toBuilder = true)
    record Run(List<TrustYear> years, TrustTrades trades) {
        Run {
            years = List.copyOf(years);
            requireNonNull(trades);
        }
    }

    Run of(TrustProjector.Inputs inputs) {
        var plan = inputs.plan();
        var run = inputs.run();
        var rows = new ArrayList<TrustYear>();
        var traded = new LinkedHashMap<TrustId, Map<Year, PropertyTrades>>();
        // The trusts' own holdings: a trust inherits nothing at a death (s. 70(6)), so no first death's cost is read;
        // an earlier estate's shares redeemed leave its own as they were, but not the classes' issued shares.
        var shareholders = Shareholders.of(
                plan.request().getTrusts(),
                plan.request().getCorporations(),
                plan.events(),
                SharesAtDeaths.redeemedIn(plan.events()));
        var weighed = attributions.with(inputs.ranWith().earned());
        plan.request().getTrusts().forEach(trust -> {
            var trades = new LinkedHashMap<Year, PropertyTrades>();
            rows.addAll(years(
                    trust,
                    inputs,
                    new Dispositions(
                            plan,
                            run,
                            inputs.frozen(),
                            inputs.lawChanges(),
                            shareholders,
                            new TrustShareReceipts(trust, plan, shareholders)),
                    weighed,
                    trades));
            traded.put(trust.getId(), trades);
        });
        return Run.builder()
                .years(rows)
                .trades(TrustTrades.builder().byTrust(traded).build())
                .build();
    }

    /** Each trust's rollout's distributed shares, what they cost each beneficiary (s. 107(2)(b), (2.1)(b)). */
    static Map<TrustId, Map<PersonId, Map<CorporationId, Money>>> distributedCosts(List<TrustYear> years) {
        var costs = new LinkedHashMap<TrustId, Map<PersonId, Map<CorporationId, Money>>>();
        years.stream()
                .filter(y -> !y.distributedCosts().isEmpty())
                .forEach(y -> costs.put(y.trustId(), y.distributedCosts()));
        return costs;
    }

    private List<TrustYear> years(
            Trust trust,
            TrustProjector.Inputs inputs,
            Dispositions dispositions,
            TrustAttributions weighed,
            Map<Year, PropertyTrades> traded) {
        var plan = inputs.plan();
        var run = inputs.run();
        var dividends = inputs.dividends();
        var tosiFree = inputs.tosiFree();
        var warned = new HashSet<List<Object>>();
        var rows = new ArrayList<TrustYear>();
        var refiled = new HashMap<Year, Filed>();
        Year created = Year.from(trust.getCreated());
        @Nullable LocalDate death = lifetimeBeneficiaryDeath(trust, plan);
        var carried = Carryforwards.NONE;
        var years = plan.timeline().years().filter(y -> !y.isBefore(created)).toList();
        // Its T3s before the plan, where it was created before the plan's first year.
        boolean before = !years.isEmpty() && created.isBefore(years.getFirst());
        Money openingMinimumTaxExpired = Money.ZERO;
        if (before && !trust.getOpening().getMinimumTaxCarryover().isEmpty()) {
            Year first = years.getFirst();
            int carryForwardYears = taxRules.minimumTaxCarryForwardYears(first);
            // The opening names calendar years, each of the trust's taxation years being one; the T3 takes their last
            // days.
            var openingMinimumTax = new TreeMap<LocalDate, Money>();
            for (var entry : new TreeMap<>(trust.getOpening().getMinimumTaxCarryover()).entrySet()) {
                Money amount = entry.getValue();
                if (!amount.isPositive()) {
                    continue;
                }
                if (Years.between(entry.getKey(), first) > carryForwardYears) {
                    openingMinimumTaxExpired = openingMinimumTaxExpired.plus(amount);
                } else {
                    openingMinimumTax.put(TaxYear.calendar(entry.getKey()).end(), amount);
                }
            }
            carried = carried.toBuilder()
                    .minimumTaxCarryover(unmodifiableMap(openingMinimumTax))
                    .build();
        }
        Money owing = before ? trust.getOpening().getBalanceOwing() : Money.ZERO;
        InstalmentBases lastBases = before ? trust.getOpening().getInstalmentBases() : InstalmentBases.NONE;
        InstalmentBases yearBeforeBases =
                before ? trust.getOpening().getInstalmentBasesYearBefore() : InstalmentBases.NONE;
        var holdings = new TrustInvestments(trust, plan, run, weighed);
        var retyped = TrustPayouts.retyped(run.corporations());
        for (var year : years) {
            var received = dividends.ofYear(trust.getId(), year, run.corporations());
            // Its payouts as decided on the days it received them; what a payer retyped since, its income kept.
            var decided = TrustPayouts.decided(
                    trust,
                    year,
                    TrustPayouts.Receipts.builder()
                            .received(TrustPayouts.asDecided(received, run.corporations()).stream()
                                    .filter(r -> r.trustId().equals(trust.getId())
                                            && Year.from(r.date()).equals(year))
                                    .toList())
                            .retyped(retyped.stream()
                                    .filter(r -> r.trustId().equals(trust.getId())
                                            && Year.from(r.date()).equals(year))
                                    .toList())
                            .build(),
                    plan,
                    tosiFree,
                    weighed);
            var unweighed = decided.unweighed();
            var payouts = decided.payouts();
            Money interest = TrustLoans.interest(trust, year);
            boolean dies = death != null && Year.from(death).equals(year);
            @Nullable
            LocalDate deemedOn = TrustDispositionDays.in(
                            year, trust.getCreated(), trust.getTrustType().isLifetimeBenefit(), death)
                    .orElse(null);
            var gains = dispositions.gains(trust, year, deemedOn, received, payouts);
            var in = YearIn.builder()
                    .year(year)
                    .death(death)
                    .received(received)
                    .returned(capitalReturned(trust, year, run))
                    .payouts(payouts)
                    .dividends(attributions.dividendsOf(trust, year, unweighed, received, plan, tosiFree))
                    .interest(interest)
                    .owing(owing)
                    .deemedOn(deemedOn)
                    .gains(gains)
                    .carried(carried)
                    .before(TaxBefore.builder()
                            .lastYear(lastBases)
                            .yearBefore(yearBeforeBases)
                            .build())
                    .build();
            Money openingCash = holdings.cash();
            Money openingInvestments = holdings.investments();
            var due = instalments(trust, plan, in);
            // AUTO pays them only where the year's own tax is over the threshold too (s. 156.1(2)(b)): its T3 worked
            // without them, and with them, as what they're paid out of no longer earns.
            boolean checked = !due.isEmpty() && trust.getInstalments() == InstalmentMethod.AUTO;
            var trial = checked ? holdings.copy() : holdings;
            var instalments = checked ? Map.<LocalDate, Money>of() : due;
            var worked = worked(trust, inputs, dispositions, trial, in, instalments);
            var paid = checked && required(worked) ? worked(trust, inputs, dispositions, holdings, in, due) : null;
            if (paid != null && required(paid)) {
                instalments = due;
                worked = paid;
            } else {
                holdings = trial;
            }
            var earned = worked.earned();
            var paidOut = worked.paidOut();
            var request = worked.request();
            var response = worked.response();
            var tax = response.tax();
            var carriedBack = carryBack(year, rows, refiled, tax);
            var rolledOut = RolledOut.of(gains, response);
            var deemed = dispositions.reacquired(trust, gains, request, response, plan);
            dispositions.suspend(gains, response, worked.released());
            rows.add(TrustYear.builder()
                    .trustId(trust.getId())
                    .year(year)
                    .tax(tax)
                    .schedule1(response.schedule1())
                    .step5(response.step5())
                    .taxPaid(owing)
                    .balanceDueDay(payments.trustBalanceDueDay(year))
                    .openingCash(openingCash)
                    .openingInvestments(openingInvestments)
                    .cash(holdings.cash())
                    .investments(holdings.investments())
                    .suspendedLossesRealized(
                            worked.released().kept().isZero()
                                    ? null
                                    : worked.released().kept())
                    .request(request)
                    .paidOut(paidOut)
                    .attributedGains(Stream.of(
                                    withFunders(deemedOn, deemed, earned, plan, run.accounts()),
                                    rolledOut.attributed(),
                                    woundUp(trust, response, plan),
                                    worked.released().attributed())
                            .flatMap(List::stream)
                            .toList())
                    .retypedOfContributors(TrustPayouts.householdFlows(decided.ofRetyped(), plan))
                    .distributedCosts(rolledOut.costs())
                    .investmentIncome(worked.investmentIncome())
                    .lossCarryBack(carriedBack.isEmpty() ? null : carriedBack.carryBack())
                    .warnings(Stream.of(
                                    dependantWarnings(trust, year, payouts, paidOut, plan),
                                    tosiWarnings(trust, year, payouts, plan, warned),
                                    dispositionWarnings(
                                            trust,
                                            dies ? null : deemedOn,
                                            request,
                                            tax,
                                            deemed,
                                            gains.deemedHeld()
                                                    || earned.deemed().isPositive()
                                                    || earned.deemed().isNegative()),
                                    rolloutWarnings(trust, request, tax, rolledOut),
                                    shortWarnings(trust, year, interest, holdings.cash()),
                                    minimumTaxWarnings(
                                            trust,
                                            year,
                                            before && year.equals(years.getFirst())
                                                    ? openingMinimumTaxExpired
                                                    : Money.ZERO,
                                            tax.minimumTax().carryoverExpired()),
                                    t3Warnings(trust, response))
                            .flatMap(List::stream)
                            .toList())
                    .build());
            traded.put(year, holdings.trades());
            run.trades().trustFiled(trust.getId(), year, holdings.trades(), worked.denied());
            // Paid to the cent on its balance-due day: a fraction of a cent is no payment, nor a move of the holdings.
            // The earlier years' tax the loss carried back refunds comes with the year's own balance (T3A).
            owing = response.step5()
                    .balanceOwingOrRefund()
                    .minus(carriedBack.carryBack().refund());
            yearBeforeBases = lastBases;
            lastBases = tax.instalmentBases();
            carried = Carryforwards.of(tax)
                    .withNetCapitalLossLeft(TaxYear.calendar(year).end(), carriedBack.left());
        }
        return rows;
    }

    /**
     * The deemed disposition's parts s. 75(2) makes each contributor's, with each funder's share of a transferor's
     * holdings' part, the transferor's, that s. 74.2(1) makes the funder's moved to them
     * (TrustAttributions.deemedOfFunders).
     */
    private List<HouseholdFlow.DeemedIncome> withFunders(
            @Nullable LocalDate day,
            Deemed deemed,
            TrustInvestments.Earned earned,
            DatedPlan plan,
            List<AccountsYear> accounts) {
        if (day == null) {
            return deemed.attributed();
        }
        var owners = new LinkedHashMap<PersonId, Money>();
        var funders = new LinkedHashMap<PersonId, Money>();
        for (var transferred : earned.transferred()) {
            if (transferred.fundedBy().isEmpty()) {
                continue;
            }
            var moved = attributions.deemedOfFunders(
                    transferred.transferor(),
                    day,
                    transferred.deemedAttributed(),
                    transferred.fundedBy(),
                    plan,
                    accounts);
            moved.forEach((funder, amount) -> {
                owners.merge(transferred.transferor(), amount, Money::plus);
                funders.merge(funder, amount, Money::plus);
            });
        }
        if (funders.isEmpty()) {
            return deemed.attributed();
        }
        var net = new LinkedHashMap<PersonId, Money>();
        for (var part : deemed.attributed()) {
            net.merge(part.personId(), part.amount(), Money::plus);
        }
        owners.forEach((owner, moved) -> net.merge(owner, moved.negate(), Money::plus));
        funders.forEach((funder, amount) -> net.merge(funder, amount, Money::plus));
        var result = new ArrayList<HouseholdFlow.DeemedIncome>();
        net.forEach((person, amount) -> {
            if (!amount.isZero()) {
                result.add(HouseholdFlow.DeemedIncome.builder()
                        .date(day)
                        .amount(amount)
                        .personId(person)
                        .character(TaxCharacter.CAPITAL_GAIN)
                        .build());
            }
        });
        return result;
    }

    /**
     * The parts of each winding-up's gain or loss on the trust's shares s. 75(2) makes each contributor's, on their
     * returns its day, the spousal attribution calculator's answer, as a distribution's at fair market value.
     */
    private List<HouseholdFlow.DeemedIncome> woundUp(
            Trust trust, EstateIncomeTaxCalculator.EstateIncomeTax response, DatedPlan plan) {
        var attributed = new ArrayList<HouseholdFlow.DeemedIncome>();
        for (var windingUp : response.windingUps()) {
            if (windingUp.gain().isZero()) {
                continue;
            }
            attributions
                    .deemedCapitalGainOrLossOfThePerson(
                            trust, CorporationId.of(windingUp.name()), windingUp.gain(), windingUp.date(), false, plan)
                    .forEach((person, amount) -> {
                        if (!amount.isZero()) {
                            attributed.add(HouseholdFlow.DeemedIncome.builder()
                                    .date(windingUp.date())
                                    .amount(amount)
                                    .personId(person)
                                    .character(TaxCharacter.CAPITAL_GAIN)
                                    .build());
                        }
                    });
        }
        return attributed;
    }

    /** What a year of the trust takes besides its investments and instalments. */
    @Builder
    private record YearIn(
            Year year,
            @Nullable LocalDate death,
            List<TrustReceipt> received,
            Map<LocalDate, Money> returned,
            List<TrustPayout> payouts,
            TrustInvestmentIncome.ByTransferor dividends,
            Money interest,
            Money owing,
            @Nullable LocalDate deemedOn,
            Gains gains,
            Carryforwards carried,
            TaxBefore before) {

        YearIn {
            received = List.copyOf(received);
            returned = Maps.copyOf(returned);
            payouts = List.copyOf(payouts);
        }

        /** The lifetime beneficiary's death once it has come. */
        @Nullable
        LocalDate deathBy() {
            return death == null || death.isAfter(Years.lastDay(year)) ? null : death;
        }
    }

    /** A year's investments, payouts out of them and T3, with these instalments paid in it. */
    @Builder
    private record Worked(
            TrustInvestments.Earned earned,
            PropertyTrades.Denied denied,
            List<TrustInvestments.Payout> paidOut,
            TrustInvestmentIncome.ByTransferor investmentIncome,
            EstateIncomeTaxRequest request,
            EstateIncomeTaxCalculator.EstateIncomeTax response,
            Released released) {
        Worked {
            paidOut = List.copyOf(paidOut);
        }
    }

    /**
     * Its losses suspended and realized (s. 40(3.4)) are those of its trades and every other owner's in the run: what
     * it pays out of its gains by those before the payouts' sale, its T3 by those after it.
     */
    private Worked worked(
            Trust trust,
            TrustProjector.Inputs inputs,
            Dispositions dispositions,
            TrustInvestments holdings,
            YearIn in,
            Map<LocalDate, Money> instalments) {
        var plan = inputs.plan();
        var trades = inputs.run().trades();
        var accounts = inputs.run().accounts();
        Year year = in.year();
        var grown = holdings.year(year, moves(in, instalments), in.deemedOn());
        holdings.designated(
                year,
                TrustInvestments.designatedToCorporations(
                        trust, year, grown, plan, attributions.designatedPersonUnderAge()));
        var beforeSale = holdings.withLosses(grown, trades.trustDenied(trust.getId(), year, holdings.trades()));
        var paid = TrustInvestments.payouts(trust, year, beforeSale, plan, attributions.designatedPersonUnderAge());
        var sold = holdings.paidOut(grown, paid);
        var denied = trades.trustDenied(trust.getId(), year, holdings.trades());
        var earned = holdings.withLosses(sold, denied);
        var attributed = TrustInvestments.attributed(paid, beforeSale, earned);
        var paidOut = attributions.ofFunders(
                year,
                attributed,
                attributions.ofInvestments(year, attributed, earned, in.dividends(), plan),
                earned,
                plan,
                accounts);
        var death = in.death();
        var request = EstateIncomeTaxRequests.trustIncomeTax(
                plan,
                trust,
                year,
                in.deathBy(),
                EstateIncomeTaxRequests.TrustReturn.builder()
                        .dividends(income(in.received()))
                        .holdings(Stream.concat(
                                        in.gains().holdings().stream(),
                                        holdings.deemedHoldings(earned, in.deemedOn()).stream())
                                .toList())
                        .distributions(in.gains().distributions())
                        .invested(earned)
                        .dispositions(trades.trustSchedule1Gains(trust.getId(), year, holdings.trades()))
                        .interest(in.interest())
                        .carried(in.carried())
                        .instalmentsPaid(Money.sum(instalments.values().stream().toList()))
                        .allocations(allocations(trust, in.payouts(), paidOut, death, plan))
                        .build(),
                in.before());
        var response = calculator.calculate(request);
        // A loss suspended at a rollout released in the year: the trust's part on its T3 (s. 40(3.4)(b)).
        var released = dispositions.released(trust, year, in.gains(), response, plan, trades);
        if (released.kept().isPositive()) {
            request = request.toBuilder()
                    .capitalGains(request.getCapitalGains().minus(released.kept()))
                    .build();
            response = calculator.calculate(request);
        }
        return Worked.builder()
                .earned(earned)
                .denied(denied)
                .paidOut(paidOut)
                .investmentIncome(attributions.investmentsOf(earned, attributed))
                .request(request)
                .response(response)
                .released(released)
                .build();
    }

    /**
     * The death s. 104(4)(a) fixes for an alter ego or joint trust (Trust.lifetimeBeneficiaryDeath). The plan's deaths
     * are on December 31 (Timeline), so the taxation year s. 104(13.4)(a) ends on it is the calendar year.
     */
    static @Nullable LocalDate lifetimeBeneficiaryDeath(Trust trust, DatedPlan plan) {
        var lifetime =
                trust.lifetimeBeneficiaryDeath(id -> Optional.of(plan.events().getDeath(id)));
        if (lifetime.isEmpty()) {
            return null;
        }
        LocalDate death = lifetime.get();
        if (!death.equals(Years.lastDay(Year.from(death)))) {
            throw new IllegalStateException("A lifetime beneficiary's death ends the trust's year early: " + death);
        }
        return death;
    }

    /**
     * Interest paid from cash the trust doesn't have: the plan lets its cash go below nil rather than leave the
     * interest unpaid (docs/model/trusts.md, Conventions), so it's warned: unpaid by January 30, s. 74.5(2)(c) would
     * attribute the loan's income that year and every year after.
     */
    private static List<Warning> shortWarnings(Trust trust, Year year, Money interest, Money cash) {
        if (!interest.isPositive() || !cash.isNegative()) {
            return List.of();
        }
        return List.of(Warning.builder()
                .year(year)
                .code("TRUST_CASH_SHORT")
                .about(List.of(trust.getId()))
                .amount(cash.negate())
                .message(String.format(
                        "%s ends the year short of cash by this amount after paying its loans' interest: the plan "
                                + "takes the interest as paid. Unpaid by January 30, the loan's income would be the "
                                + "lender's (s. 74.5(2)(c)) this year and every year after.",
                        trust.displayName()))
                .build());
    }

    /**
     * The tax its deemed disposition adds to the year's T3: the gain it keeps (docs/model/trusts.md, Conventions), and
     * what s. 75(2) makes its contributors' instead, on their returns.
     */
    private List<Warning> dispositionWarnings(
            Trust trust,
            @Nullable LocalDate day,
            EstateIncomeTaxRequest request,
            GraduatedRateEstateTax tax,
            Deemed deemed,
            boolean held) {
        if (day == null || !held) {
            return List.of();
        }
        Year year = request.getYear();
        boolean attributed =
                deemed.attributed().stream().anyMatch(d -> !d.amount().isZero());
        String whose;
        if (!attributed) {
            whose = "the gain is kept and taxed in the trust (this amount, its tax)";
        } else if (deemed.kept().isZero()) {
            whose = "the gain is its contributors' (s. 75(2)), on their returns, the trust keeping none of it (this "
                    + "amount, the tax it adds to the trust's, nil)";
        } else {
            whose = "the part of the gain s. 75(2) makes its contributors' is on their returns, the rest kept and "
                    + "taxed in the trust (this amount, its tax)";
        }
        return List.of(Warning.builder()
                .year(year)
                .code("TRUST_21_YEAR_DISPOSITION")
                .about(List.of(trust.getId()))
                .amount(added(request, tax, deemed.kept()))
                .message(String.format(
                        "%s is deemed to dispose of its capital property (its shares and investments) at its fair "
                                + "market value at the end of %s, 21 years after %s (s. 104(4)): %s. Distributing "
                                + "the property to its capital beneficiaries before then (s. 107(2)) passes it at its "
                                + "cost.",
                        trust.displayName(),
                        day,
                        trust.getTrustType().isLifetimeBenefit()
                                ? "its lifetime beneficiary's death"
                                : "it was created",
                        whose))
                .build());
    }

    /** s. 107(4), (4.1): the tax a rollout at fair market value adds to the year's T3, the gain kept. */
    private List<Warning> rolloutWarnings(
            Trust trust, EstateIncomeTaxRequest request, GraduatedRateEstateTax tax, RolledOut rolledOut) {
        var distributedAt = rolledOut.findAtFairMarketValue();
        if (distributedAt.isEmpty()) {
            return List.of();
        }
        LocalDate date = distributedAt.get();
        return List.of(Warning.builder()
                .year(Year.from(date))
                .code("TRUST_ROLLOUT_AT_FAIR_MARKET_VALUE")
                .about(List.of(trust.getId()))
                .amount(added(request, tax, rolledOut.kept()))
                .message(String.format(
                        trust.getTrustType().isLifetimeBenefit()
                                ? "%s's distribution of shares on %s to beneficiaries other than its lifetime "
                                        + "beneficiaries, before the death, or than the contributor of property s. "
                                        + "75(2) applied to or their spouse, is at fair market value (s. 107(4), "
                                        + "(4.1), (2.1)), not their cost: the gain is kept and taxed in the trust (this "
                                        + "amount, its tax), but for what s. 75(2) makes a contributor in the plan's, on "
                                        + "their return."
                                : "s. 75(2) applied to property of %s, so its distribution of shares on %s to "
                                        + "beneficiaries other than the contributor or their spouse is at fair market "
                                        + "value (s. 107(4.1), (2.1)), not their cost: the gain is kept and taxed in "
                                        + "the trust (this amount, its tax), but for what s. 75(2) makes a contributor "
                                        + "in the plan's, on their return.",
                        trust.displayName(),
                        date))
                .build());
    }

    /** What a gain on the year's T3 adds to its tax: the T3 asked again without it. */
    private Money added(EstateIncomeTaxRequest request, GraduatedRateEstateTax tax, Money gain) {
        Money without = calculator
                .calculate(request.toBuilder()
                        .capitalGains(request.getCapitalGains().minus(gain))
                        .build())
                .tax()
                .totalTax();
        return tax.totalTax().minus(without);
    }

    /**
     * The year's shares as the T3 asks them: its holdings for the s. 104(4) day and its rollout's distributions of
     * shares of them, which the T3 works out.
     *
     * @param deemedHeld the trust still held shares at the end of its s. 104(4) day
     * @param costBases each holding's cost as entered, of the holders it was valued with
     * @param kept the share of them it keeps after the year's rollout
     * @param rolloutDate its day, where the year has one
     */
    @Builder
    record Gains(
            @Nullable LocalDate deemedOn,
            boolean deemedHeld,
            List<EstateIncomeTaxRequest.Holding> holdings,
            List<EstateIncomeTaxRequest.Distribution> distributions,
            Map<CorporationId, Money> costBases,
            Rate kept,
            @Nullable LocalDate rolloutDate) {

        static final Gains NONE = Gains.builder()
                .holdings(List.of())
                .distributions(List.of())
                .costBases(Map.of())
                .kept(Rate.ONE)
                .build();

        Gains {
            holdings = List.copyOf(holdings);
            distributions = List.copyOf(distributions);
            costBases = Map.copyOf(costBases);
            requireNonNull(kept);
        }
    }

    /**
     * The deemed disposition as the T3 answered it (s. 104(4)).
     *
     * @param attributed the parts of its gains s. 75(2) makes each contributor's, on their returns the day's
     * @param kept its gains the trust keeps, its shares' and its investments'
     */
    @Builder
    record Deemed(List<HouseholdFlow.DeemedIncome> attributed, Money kept) {

        static final Deemed NONE =
                Deemed.builder().attributed(List.of()).kept(Money.ZERO).build();

        Deemed {
            attributed = List.copyOf(attributed);
            requireNonNull(kept);
        }
    }

    /**
     * The rollout as the T3 answered it (s. 107(2), (2.1), (4.1)).
     *
     * @param costs each beneficiary's cost of what it distributed them, by corporation
     * @param attributed the parts of its gains s. 75(2) makes each contributor's, on their returns the rollout's day
     * @param kept its gains the trust keeps
     * @param atFairMarketValue its day, where s. 107(4.1) put a distribution at fair market value
     */
    @Builder
    record RolledOut(
            Map<PersonId, Map<CorporationId, Money>> costs,
            List<HouseholdFlow.DeemedIncome> attributed,
            Money kept,
            @Nullable LocalDate atFairMarketValue) {

        RolledOut {
            costs = Map.copyOf(costs);
            attributed = List.copyOf(attributed);
            requireNonNull(kept);
        }

        /**
         * The parts of each distribution's gains s. 75(2) makes each contributor's, as the estate income tax
         * calculator gives them (the gains of the parts that went at fair market value, s. 107(4.1)): none where it
         * was at cost, which makes no gain.
         */
        static RolledOut of(Gains gains, EstateIncomeTaxCalculator.EstateIncomeTax response) {
            var costs = new LinkedHashMap<PersonId, Map<CorporationId, Money>>();
            var attributed = new ArrayList<HouseholdFlow.DeemedIncome>();
            Money kept = Money.ZERO;
            boolean atValue = false;
            for (var distribution : response.distributions()) {
                var cost = new LinkedHashMap<CorporationId, Money>();
                for (var property : distribution.properties()) {
                    cost.put(CorporationId.of(property.name()), property.cost());
                    kept = kept.plus(property.gain());
                }
                costs.put(PersonId.of(distribution.name()), cost);
                atValue |= distribution.atFairMarketValue();
                if (!distribution.atFairMarketValue()) {
                    continue;
                }
                LocalDate day = requireNonNull(gains.rolloutDate());
                for (var part : distribution.attributedGains()) {
                    kept = kept.minus(part.amount());
                    if (!part.amount().isZero()) {
                        attributed.add(HouseholdFlow.DeemedIncome.builder()
                                .date(day)
                                .amount(part.amount())
                                .personId(PersonId.of(part.name()))
                                .character(TaxCharacter.CAPITAL_GAIN)
                                .build());
                    }
                }
            }
            return RolledOut.builder()
                    .costs(costs)
                    .attributed(attributed)
                    .kept(kept)
                    .atFairMarketValue(atValue ? gains.rolloutDate() : null)
                    .build();
        }

        Optional<LocalDate> findAtFairMarketValue() {
            return Optional.ofNullable(atFairMarketValue);
        }
    }

    /**
     * A rollout's loss s. 40(3.4)(a) deemed nil, the trust's at the later time (b) sets.
     *
     * @param beneficiary who the shares were distributed to
     * @param contributions the parts of the shares s. 75(2) reached at the rollout, by contributor
     */
    @Builder
    record Suspended(PersonId beneficiary, CorporationId corporation, Money loss, Map<PersonId, Ratio> contributions) {
        Suspended {
            requireNonNull(beneficiary);
            requireNonNull(corporation);
            requireNonNull(loss);
            contributions = Map.copyOf(contributions);
        }
    }

    /**
     * The suspended losses released in a year (s. 40(3.4)(b)(i)).
     *
     * @param kept the trust's part, on its T3
     * @param attributed the parts s. 75(2)'s closing words make each contributor's, on their returns
     * @param losses those released
     */
    @Builder
    record Released(Money kept, List<HouseholdFlow.DeemedIncome> attributed, List<Suspended> losses) {

        static final Released NONE = Released.builder()
                .kept(Money.ZERO)
                .attributed(List.of())
                .losses(List.of())
                .build();

        Released {
            requireNonNull(kept);
            attributed = List.copyOf(attributed);
            losses = List.copyOf(losses);
        }
    }

    /**
     * Who takes the shares distributed to the beneficiary at each death, by deceased: their heir (findHeir), and so on;
     * one who dies with no heir, their estate (Associations.estateOf), which keeps them (s. 70(5)(b), 70(6)).
     */
    static Map<PartyId, PartyId> takers(PersonId beneficiary, DatedPlan plan) {
        var takers = new LinkedHashMap<PartyId, PartyId>();
        PersonId owner = beneficiary;
        while (plan.events().findDeath(owner).isPresent() && !takers.containsKey(owner)) {
            var heir = plan.events().findHeir(owner);
            if (heir.isEmpty()) {
                takers.put(owner, Associations.estateOf(owner));
                break;
            }
            takers.put(owner, heir.get());
            owner = heir.get();
        }
        return takers;
    }

    /**
     * The facts the T3 asks for the year's dispositions of the trust's shares (s. 104(4), s. 107(2)), and what it
     * answers read back for the years after: each corporation's shares the trust holds as the year's rollout finds
     * them, their cost amount (the holdings' adjusted cost base and a freeze's subscription, or what the last
     * disposition left) and their values at the year's end and the one before (HoldingValues, the year's own where the
     * plan has none before; the T3 takes the one its convention reads for each day), each share the rollout
     * distributes, its parts received on s. 75(2)'s terms and s. 107(4.1)'s facts.
     */
    @RequiredArgsConstructor
    private final class Dispositions {

        private final DatedPlan plan;
        private final PlanRun run;
        private final Map<CorporationId, FrozenShares> frozen;
        private final LawChanges lawChanges;
        private final Shareholders shareholders;
        /** What the trust received on its shares, against a loss on them (s. 112(3.2), (3.3)). */
        private final TrustShareReceipts receipts;
        /**
         * Each corporation's shares' cost amount after the last deemed disposition or rollout (the T3's); shares it
         * subscribes for since add their cost as entered (since).
         */
        private final Map<CorporationId, Money> reacquired = new HashMap<>();
        /** Each corporation's shares' cost as entered then, of those it then kept. */
        private final Map<CorporationId, Money> since = new HashMap<>();
        /** The share of its holdings the trust still holds: all but what its rollout distributed. */
        private Rate held = Rate.ONE;
        /** Its rollout's losses s. 40(3.4)(a) suspended, not yet released. */
        private final List<Suspended> suspended = new ArrayList<>();

        /**
         * @param deemedOn the year's s. 104(4) day, if one falls in it
         * @param received the dividends the trust received in the year, by payer, day and type
         * @param payouts  the year's payouts of them
         */
        Gains gains(
                Trust trust,
                Year year,
                @Nullable LocalDate deemedOn,
                List<TrustReceipt> received,
                List<TrustPayout> payouts) {
            receipts.open(year, received, payouts);
            var rollout = trust.findRollout().filter(r -> Year.from(r.getDate()).equals(year));
            var closings = closings(year, plan);
            if (deemedOn == null && rollout.isEmpty() && closings.isEmpty()) {
                return Gains.NONE;
            }
            // Until the rollout's day the trust holds all it held: its distributions take their shares of that.
            var holders = rollout.isPresent() ? shareholders.before(trust.getId()) : shareholders;
            var days = Stream.concat(Stream.ofNullable(deemedOn), rollout.map(Rollout::getDate).stream())
                    .sorted()
                    .toList();
            var atYearEnd = new LinkedHashMap<>(valuesOn(days, true, trust, holders, plan, run));
            var atYearBefore = new LinkedHashMap<>(valuesOn(days, false, trust, holders, plan, run));
            // A corporation wound up in the year, valued on its closing day where no other day reaches it.
            closings.forEach((corporation, closing) -> {
                if (!atYearEnd.containsKey(corporation) && !atYearBefore.containsKey(corporation)) {
                    boolean yearEnd = closing.equals(Years.lastDay(year));
                    var held = valuesOn(List.of(closing), yearEnd, trust, holders, plan, run)
                            .get(corporation);
                    if (held != null) {
                        (yearEnd ? atYearEnd : atYearBefore).put(corporation, held);
                    }
                }
            });
            var corporations = new LinkedHashSet<CorporationId>();
            corporations.addAll(atYearBefore.keySet());
            corporations.addAll(atYearEnd.keySet());
            var costBases = new LinkedHashMap<CorporationId, Money>();
            var holdings = new ArrayList<EstateIncomeTaxRequest.Holding>();
            for (var corporation : corporations) {
                // The cost as entered of the earliest day's valuation.
                var preferred = !days.isEmpty() && days.getFirst().equals(Years.lastDay(year))
                        ? atYearEnd.get(corporation)
                        : atYearBefore.get(corporation);
                var first = preferred != null
                        ? preferred
                        : atYearBefore.getOrDefault(corporation, atYearEnd.get(corporation));
                Money costBase = requireNonNull(first).costBase();
                costBases.put(corporation, costBase);
                @Nullable LocalDate closing = closings.get(corporation);
                holdings.add(EstateIncomeTaxRequest.Holding.builder()
                        .name(corporation.value())
                        .costAmount(costAmount(corporation, costBase))
                        // Dissolved at its closing, its shares are no one's property: worth nothing after.
                        .yearEndValue(
                                closing == null ? value(atYearEnd, corporation) : valueOrNil(atYearEnd, corporation))
                        .previousYearEndValue(
                                closing == null
                                        ? value(atYearBefore, corporation)
                                        : valueOrNil(atYearBefore, corporation))
                        .contributions(
                                deemedOn == null
                                        ? List.of()
                                        : contributions(ContributedProperty.reversionaryAtEndOf(
                                                trust, corporation, deemedOn, plan)))
                        .dividendsOnTheShares(receipts.dividendsOnTheShares(corporation))
                        .windingUp(
                                closing == null
                                        ? null
                                        : EstateIncomeTaxRequest.WindingUp.builder()
                                                .date(closing)
                                                .proceedsOfDisposition(
                                                        capitalReturned(trust, corporation, closing, run))
                                                .contributions(contributions(ContributedProperty.reversionary(
                                                        trust, corporation, closing, plan)))
                                                .build())
                        .build());
            }
            // A distribution on the s. 104(4) day itself comes before the end of that day.
            boolean rolledOutFirst = rollout.isPresent()
                    && (deemedOn == null || !rollout.get().getDate().isAfter(deemedOn));
            Rate before = held;
            var distributions = rollout.map(r -> distribute(
                            trust,
                            r,
                            corporations.stream()
                                    .filter(c -> !shareholders.closedBefore(c, r.getDate()))
                                    .collect(Collectors.toCollection(LinkedHashSet::new)),
                            plan))
                    .orElse(List.of());
            return Gains.builder()
                    .deemedOn(deemedOn)
                    .deemedHeld(deemedOn != null && (rolledOutFirst ? held : before).isPositive())
                    .holdings(holdings)
                    .distributions(distributions)
                    .costBases(costBases)
                    .kept(rollout.isPresent() ? held : Rate.ONE)
                    .rolloutDate(rollout.map(Rollout::getDate).orElse(null))
                    .build();
        }

        /**
         * The T3's answer read back: each holding's cost amount at the year's end, and the parts of the deemed
         * disposition's gains s. 75(2) makes each contributor's (on their returns the day's), the spousal attribution
         * calculator's answer: of a corporation's shares, each gift's (ContributedProperty); of an account's holdings,
         * each transferor's by the share of them the T3 was given as theirs.
         */
        Deemed reacquired(
                Trust trust,
                Gains gains,
                EstateIncomeTaxRequest request,
                EstateIncomeTaxCalculator.EstateIncomeTax response,
                DatedPlan plan) {
            for (var holding : response.holdings()) {
                var corporation = CorporationId.of(holding.name());
                var costBase = gains.costBases().get(corporation);
                if (costBase != null) {
                    reacquired.put(corporation, holding.costAmount());
                    since.put(corporation, costBase.times(gains.kept()).toMoney(Precision.CENTS, RoundingMode.HALF_UP));
                }
            }
            var deemed = response.findDeemedDisposition();
            if (deemed.isEmpty() || gains.deemedOn() == null) {
                return Deemed.NONE;
            }
            LocalDate day = gains.deemedOn();
            receipts.deemed(day, deemed.get());
            var attributed = new ArrayList<HouseholdFlow.DeemedIncome>();
            Money kept = Money.ZERO;
            var parts = new LinkedHashMap<PersonId, Money>();
            for (var property : deemed.get().properties()) {
                kept = kept.plus(property.gain());
                deemedOfThePerson(trust, property, gains, request, day, plan)
                        .forEach((person, amount) -> parts.merge(person, amount, Money::plus));
            }
            for (var part : parts.entrySet()) {
                kept = kept.minus(part.getValue());
                if (!part.getValue().isZero()) {
                    attributed.add(HouseholdFlow.DeemedIncome.builder()
                            .date(day)
                            .amount(part.getValue())
                            .personId(part.getKey())
                            .character(TaxCharacter.CAPITAL_GAIN)
                            .build());
                }
            }
            return Deemed.builder().attributed(attributed).kept(kept).build();
        }

        /**
         * Of the property's gain at the end of the s. 104(4) day, what s. 75(2) deems each contributor's: a
         * corporation's shares, each gift's; an account's holdings, each transferor's by the share the T3 was given.
         */
        private Map<PersonId, Money> deemedOfThePerson(
                Trust trust,
                EstateIncomeTaxCalculator.DisposedProperty property,
                Gains gains,
                EstateIncomeTaxRequest request,
                LocalDate day,
                DatedPlan plan) {
            var corporation = CorporationId.of(property.name());
            if (gains.costBases().containsKey(corporation)) {
                return attributions.deemedCapitalGainOrLossOfThePerson(
                        trust, corporation, property.gain(), day, true, plan);
            }
            var deemed = new LinkedHashMap<PersonId, Money>();
            if (property.gain().equals(Money.ZERO)) {
                return deemed;
            }
            request.getHoldings().stream()
                    .filter(h -> h.getName().equals(property.name()))
                    .flatMap(h -> h.getContributions().stream())
                    .forEach(c -> {
                        var transferor = PersonId.of(c.getName());
                        deemed.merge(
                                transferor,
                                getRequired(
                                        attributions.deemedCapitalGainOrLossOfThePerson(
                                                trust,
                                                transferor,
                                                List.of(SpousalAttributionRequest.IncomeOrLoss.builder()
                                                        .name(property.name())
                                                        .amount(property.gain())
                                                        .fromPropertyShare(c.getShare())
                                                        .personExistsAndResident(
                                                                ContributedProperty.existsResidentAtEndOf(
                                                                        transferor, day, plan))
                                                        .build()),
                                                Year.from(day),
                                                plan),
                                        property.name()),
                                Money::plus);
                    });
            return deemed;
        }

        /**
         * Each suspended loss, the year's own rollout's among them, realized in the year as the capital property
         * calculator gives it (s. 40(3.4)(b)(i); TradeRecord.rolloutLossRealized: the shares distributed held by the
         * beneficiary, then by whoever takes them at each death, takers). s. 75(2)'s closing words: the parts of the
         * shares held on its conditions at the rollout are each contributor's, while they exist and are resident in
         * Canada; a contributor outside the plan's part is theirs too (taken as existing), on no return the plan has,
         * so the trust keeps none of it.
         */
        Released released(
                Trust trust,
                Year year,
                Gains gains,
                EstateIncomeTaxCalculator.EstateIncomeTax response,
                DatedPlan plan,
                TradeRecord trades) {
            var candidates = Stream.concat(suspended.stream(), suspendedBy(gains, response).stream())
                    .toList();
            if (candidates.isEmpty()) {
                return Released.NONE;
            }
            LocalDate rolledOut = trust.findRollout().map(Rollout::getDate).orElseThrow();
            Money kept = Money.ZERO;
            var attributed = new ArrayList<HouseholdFlow.DeemedIncome>();
            var losses = new ArrayList<Suspended>();
            for (var loss : candidates) {
                var realized = realizedIn(trust, year, loss, rolledOut, plan, trades);
                if (realized.isEmpty()) {
                    continue;
                }
                LocalDate day = realized.get();
                losses.add(loss);
                Money theirs = Money.ZERO;
                var deemed = attributions.deemedCapitalGainOrLossOfThePerson(
                        trust,
                        ContributedProperty.ShareGain.builder()
                                .corporation(loss.corporation())
                                .gain(loss.loss().negate())
                                .contributedBy(rolledOut)
                                .realizedOn(day)
                                .endOfDay(false)
                                .build(),
                        plan);
                for (var entry : deemed.entrySet()) {
                    if (!entry.getValue().isZero()) {
                        theirs = theirs.plus(entry.getValue().negate());
                        attributed.add(HouseholdFlow.DeemedIncome.builder()
                                .date(day)
                                .amount(entry.getValue())
                                .personId(entry.getKey())
                                .character(TaxCharacter.CAPITAL_GAIN)
                                .build());
                    }
                }
                Money outside = loss.loss()
                        .times(ContributedProperty.reversionaryOutside(trust, loss.corporation(), rolledOut, plan));
                kept = kept.plus(loss.loss().minus(theirs).minus(outside).atLeastZero());
            }
            return Released.builder()
                    .kept(kept)
                    .attributed(attributed.stream()
                            .filter(p -> !p.amount().isZero())
                            .toList())
                    .losses(losses)
                    .build();
        }

        /** The day in the year the calculator realizes the loss on; none, while it stays suspended through it. */
        private Optional<LocalDate> realizedIn(
                Trust trust, Year year, Suspended loss, LocalDate rolledOut, DatedPlan plan, TradeRecord trades) {
            String security = loss.corporation().value();
            var account = AccountId.of(trust.getId().value() + " rollout " + security + " " + loss.beneficiary());
            var shares = PropertyTrades.distributed(
                    account, loss.beneficiary(), security, rolledOut, takers(loss.beneficiary(), plan));
            return trades
                    .rolloutLossRealized(
                            trust.getId(),
                            shares,
                            security,
                            rolledOut,
                            loss.loss(),
                            plan.timeline().getLastYear())
                    .stream()
                    .map(CapitalPropertyResponse.Realization::date)
                    .filter(d -> Year.from(d).equals(year))
                    .findFirst();
        }

        /** The year's T3 read back: its rollout's suspended losses kept, those released dropped. */
        void suspend(Gains gains, EstateIncomeTaxCalculator.EstateIncomeTax response, Released released) {
            suspended.addAll(suspendedBy(gains, response));
            suspended.removeAll(released.losses());
        }

        /** The year's rollout's losses s. 40(3.4)(a) deemed nil, each with the parts s. 75(2) reached. */
        private static List<Suspended> suspendedBy(Gains gains, EstateIncomeTaxCalculator.EstateIncomeTax response) {
            var losses = new ArrayList<Suspended>();
            for (var distribution : response.distributions()) {
                for (var property : distribution.properties()) {
                    if (!property.suspendedLoss().isPositive()) {
                        continue;
                    }
                    var contributions = new LinkedHashMap<PersonId, Ratio>();
                    gains.distributions().stream()
                            .filter(d -> d.getName().equals(distribution.name()))
                            .flatMap(d -> d.getProperties().stream())
                            .filter(p -> p.getName().equals(property.name()))
                            .flatMap(p -> p.getContributions().stream())
                            .forEach(c -> contributions.merge(PersonId.of(c.getName()), c.exactShare(), Ratio::plus));
                    losses.add(Suspended.builder()
                            .beneficiary(PersonId.of(distribution.name()))
                            .corporation(CorporationId.of(property.name()))
                            .loss(property.suspendedLoss())
                            .contributions(contributions)
                            .build());
                }
            }
            return losses;
        }

        /** The cost amount of what it holds of the corporation: the last disposition's, plus what it paid since. */
        private Money costAmount(CorporationId corporation, Money costBase) {
            var last = reacquired.get(corporation);
            return last == null ? costBase : last.plus(costBase.minus(getRequired(since, corporation)));
        }

        /**
         * Each distribution's share of each holding leaves the trust (s. 107(2), (2.1), (4.1)): the parts s. 75(2)
         * reaches, and s. 107(4.1)'s facts.
         */
        private List<EstateIncomeTaxRequest.Distribution> distribute(
                Trust trust, Rollout rollout, Set<CorporationId> corporations, DatedPlan plan) {
            var distributions = new ArrayList<EstateIncomeTaxRequest.Distribution>();
            for (var distribution : rollout.getDistributions()) {
                held = held.minus(distribution.getShare());
                distributions.add(EstateIncomeTaxRequest.Distribution.builder()
                        .name(distribution.getPersonId().value())
                        .date(rollout.getDate())
                        .properties(corporations.stream()
                                .map(corporation -> EstateIncomeTaxRequest.DistributedProperty.builder()
                                        .name(corporation.value())
                                        .share(distribution.getShare())
                                        .contributions(contributions(ContributedProperty.reversionary(
                                                trust, corporation, rollout.getDate(), plan)))
                                        .receivedFrom(receivedFrom(
                                                trust,
                                                corporation,
                                                rollout.getDate(),
                                                distribution.getPersonId(),
                                                plan))
                                        .build())
                                .toList())
                        .subsection75Applied(subsection75Applied(trust, rollout.getDate(), plan))
                        .lifetimeBeneficiary(lifetimeBeneficiary(trust, distribution.getPersonId()))
                        .affiliated(affiliated(trust, distribution.getPersonId(), rollout.getDate(), plan))
                        .build());
            }
            return distributions;
        }

        /**
         * The holdings' values at a year end the days read: the year's own for a December 31 (the end of that day), as
         * the deceased's own shares at the last death are; else the year end before, as a freeze's (the year's own
         * where the plan has none before). None where no day reads it.
         */
        private Map<CorporationId, HoldingValues.Held> valuesOn(
                List<LocalDate> days, boolean yearEnd, Trust trust, Shareholders holders, DatedPlan plan, PlanRun run) {
            var day = days.stream()
                    .filter(d -> d.equals(Years.lastDay(Year.from(d))) == yearEnd)
                    .findFirst();
            if (day.isEmpty()) {
                return Map.of();
            }
            return HoldingValues.of(HoldingValues.Inputs.builder()
                    .corporateTax(corporateTax)
                    .entered(plan.request().getCorporations())
                    .yearEnd(yearEndOf(run, day.get()))
                    .frozen(frozen)
                    .lawChanges(lawChanges)
                    .windUpLosses(run.windUpLosses())
                    .holder(trust.getId())
                    .shareholders(holders)
                    .day(day.get())
                    .build());
        }

        private static @Nullable Money value(Map<CorporationId, HoldingValues.Held> values, CorporationId id) {
            var held = values.get(id);
            return held == null ? null : held.value();
        }

        private static Money valueOrNil(Map<CorporationId, HoldingValues.Held> values, CorporationId id) {
            var held = values.get(id);
            return held == null ? Money.ZERO : held.value();
        }

        /**
         * The plan's corporations that close in the year while the trust holds their shares at the end of the closing
         * day, each its closing day: what it holds cancelled on its winding-up (s. 84(2)). A rollout that day comes
         * first, as the plan has it (Shareholders) and the T3 takes it.
         */
        private Map<CorporationId, LocalDate> closings(Year year, DatedPlan plan) {
            var closings = new LinkedHashMap<CorporationId, LocalDate>();
            for (var corporation : plan.request().getCorporations()) {
                plan.events()
                        .findClosing(corporation.getId())
                        .filter(day -> Year.from(day).equals(year) && receipts.holds(corporation, day))
                        .ifPresent(day -> closings.put(corporation.getId(), day));
            }
            return closings;
        }

        /**
         * The paid-up capital the corporation's winding-up returned the trust (s. 84(2)): its pay-up, on or after its
         * closing day (the plan books it at the closing year's end, docs/model/corporations.md).
         */
        private static Money capitalReturned(Trust trust, CorporationId corporation, LocalDate closing, PlanRun run) {
            return Money.sum(
                    run.corporationsIn(Year.from(closing)).booked().getOrDefault(corporation, List.of()).stream()
                            .filter(f -> f.corporationId().equals(corporation)
                                    && !f.date().isBefore(closing))
                            .map(f -> f.capitalReturnedTo(trust.getId()))
                            .toList());
        }

        /**
         * s. 75(2): the parts of a corporation's shares from property contributed on its conditions, their
         * contributors' while they exist and are resident in Canada (ContributedProperty); the rest is the trust's.
         */
        private static List<EstateIncomeTaxRequest.Contribution> contributions(Map<PersonId, Ratio> reversionary) {
            return reversionary.entrySet().stream()
                    .map(c -> EstateIncomeTaxRequest.Contribution.builder()
                            .name(c.getKey().value())
                            .share(Rate.of(c.getValue()))
                            .exactShareGiven(c.getValue())
                            .build())
                    .toList();
        }

        /** s. 40(3.3)(b): whether the beneficiary is affiliated with the trust on the day (MajorityInterest). */
        private static boolean affiliated(Trust trust, PersonId beneficiary, LocalDate date, DatedPlan plan) {
            return MajorityInterest.on(trust, beneficiary, date, plan);
        }

        /**
         * s. 107(4)(a): an alter ego or joint trust's settlor, or a joint trust's settlor's spouse or common-law
         * partner, its beneficiaries with an income interest (LifetimeBenefitTrusts); any other trust's every
         * beneficiary.
         */
        private static boolean lifetimeBeneficiary(Trust trust, PersonId beneficiary) {
            return !trust.getTrustType().isLifetimeBenefit()
                    || trust.getBeneficiaries().stream()
                            .anyMatch(b -> b.isIncome() && b.getBeneficiaryId().equals(beneficiary));
        }

        /**
         * s. 107(4.1)(b): s. 75(2) applied to property of the trust by then (residence aside, "any property" of the
         * trust: a gift held on its conditions, or the holdings of an account whose owner is a capital beneficiary).
         */
        private static boolean subsection75Applied(Trust trust, LocalDate date, DatedPlan plan) {
            return trust.getContributions().stream()
                            .anyMatch(contribution -> !contribution.getDate().isAfter(date)
                                    && ContributedProperty.heldOnConditions(trust, contribution, plan))
                    || !TrustInvestments.reversionaryOwners(trust, date, plan).isEmpty();
        }

        /**
         * s. 107(4.1)(c), (d): the parts of the corporation's shares by the plan's person whose contributions bought
         * them, whether the beneficiary is them or their spouse ((c)(ii): one s. 73(1) would reach on a transfer from
         * them is their spouse or common-law partner, s. 73(1.01)(a), a married spouse until a divorce, separated or
         * not, any of them, affiliatedSpousesOn) and whether they exist ((d)). A part from outside the plan isn't
         * listed: its person taken as living, and not the beneficiary.
         */
        private static List<EstateIncomeTaxRequest.ReceivedFrom> receivedFrom(
                Trust trust, CorporationId corporation, LocalDate date, PersonId beneficiary, DatedPlan plan) {
            return ContributedProperty.receivedFrom(trust, corporation, date).entrySet().stream()
                    .map(part -> {
                        PersonId person = part.getKey();
                        return EstateIncomeTaxRequest.ReceivedFrom.builder()
                                .name(person.value())
                                .share(Rate.of(part.getValue()))
                                .exactShareGiven(part.getValue())
                                .beneficiaryOrSpouse(person.equals(beneficiary)
                                        || (plan.events()
                                                        .affiliatedSpousesOn(person, date)
                                                        .contains(beneficiary)
                                                && ContributedProperty.existsResident(person, date, plan)
                                                && ContributedProperty.existsResident(beneficiary, date, plan)))
                                .inExistence(!date.isAfter(plan.events().getDeath(person)))
                                .build();
                    })
                    .toList();
        }

        /**
         * The year end a day's values are taken at: the day's own where it is December 31 (the end of that day), as the
         * deceased's own shares at the last death are; else the year end before, as a freeze's (the year's own where
         * the plan has none before): the corporations as they stood at that December 31.
         */
        private static CorporationsYear yearEndOf(PlanRun run, LocalDate date) {
            Year year = Year.from(date);
            if (date.equals(Years.lastDay(year))) {
                return run.corporationsIn(year).atYearEnd();
            }
            return run.corporations().stream()
                    .filter(y -> y.year().isBefore(year))
                    .reduce((first, second) -> second)
                    .orElseGet(() -> run.corporationsIn(year))
                    .atYearEnd();
        }
    }

    /**
     * The paid-up capital the plan's corporations returned the trust in the year, by day: a winding-up's (s. 84(2)), its
     * cash.
     */
    private static Map<LocalDate, Money> capitalReturned(Trust trust, Year year, PlanRun run) {
        var byDay = new TreeMap<LocalDate, Money>();
        run.corporations().stream()
                .filter(c -> c.year().equals(year))
                .forEach(c -> c.calendarBooked()
                        .forEach((payer, flows) -> flows.stream()
                                .filter(f -> f.corporationId().equals(payer))
                                .forEach(f -> {
                                    Money amount = f.capitalReturnedTo(trust.getId());
                                    if (!amount.isZero()) {
                                        byDay.merge(f.date(), amount, Money::plus);
                                    }
                                })));
        return byDay;
    }

    /**
     * The year's money in and out, netted by day, in date order: each dividend received and capital returned less what
     * was paid out of it,
     * the loans' interest on December 31 and last year's tax on its balance-due day.
     */
    private List<TrustInvestments.Move> moves(YearIn in, Map<LocalDate, Money> instalments) {
        Year year = in.year();
        var byDay = new TreeMap<LocalDate, Money>();
        instalments.forEach((day, amount) -> byDay.merge(day, amount.negate(), Money::plus));
        in.received().forEach(r -> byDay.merge(r.date(), r.amount(), Money::plus));
        in.returned().forEach((day, amount) -> byDay.merge(day, amount, Money::plus));
        in.payouts().stream()
                .filter(p -> !p.kept())
                .forEach(p -> byDay.merge(p.date(), p.amount().negate(), Money::plus));
        byDay.merge(year.atDay(year.length()), in.interest().negate(), Money::plus);
        byDay.merge(
                payments.trustBalanceDueDay(year.minusYears(1)).paymentDate(),
                in.owing().negate(),
                Money::plus);
        return byDay.entrySet().stream()
                .filter(e -> e.getValue().compareTo(Money.ZERO) != 0)
                .map(e -> TrustInvestments.Move.builder()
                        .date(e.getKey())
                        .amount(e.getValue())
                        .build())
                .toList();
    }

    /**
     * The year's instalments as the T3 calculator gives them on the two T3s before (its opening's before the plan), the
     * year's own figures left out, by the trust's method as a taxpayer's are (TaxPaymentSchedule.of), paid out of its
     * cash and investments on their days.
     */
    private Map<LocalDate, Money> instalments(Trust trust, DatedPlan plan, YearIn in) {
        if (trust.getInstalments() == InstalmentMethod.NONE) {
            return Map.of();
        }
        var due = calculator
                .calculate(EstateIncomeTaxRequests.trustInstalments(plan, trust, in.year(), in.deathBy(), in.before()))
                .instalments();
        var chosen = TaxPaymentSchedule.of(trust.getInstalments(), due);
        var byDay = new TreeMap<LocalDate, Money>();
        for (var instalment : due.instalments()) {
            Money amount = chosen.on(instalment.paymentDate());
            if (amount.isPositive()) {
                byDay.merge(instalment.paymentDate(), amount, Money::plus);
            }
        }
        return byDay;
    }

    /** Whether the year's instalments are required, the year's own T3 over the threshold too (s. 156.1(2)(b)). */
    private static boolean required(Worked worked) {
        return worked.response().instalments().required();
    }

    private static Map<DividendType, Money> byType(List<TrustReceipt> received) {
        var byType = new EnumMap<DividendType, Money>(DividendType.class);
        received.forEach(r -> byType.merge(r.type(), r.amount(), Money::plus));
        return byType;
    }

    /**
     * The trust's dividends by type, all it received: what s. 75(2) makes a contributor's is reported on its T3 all the
     * same, allocated to them (T4013, Exceptions and limits to income allocations).
     */
    private static Map<DividendType, Money> income(List<TrustReceipt> received) {
        return byType(received);
    }

    /**
     * A T3 slip for each person whose income the trust's is: what it paid them, or what the law makes another's, in
     * that person's name (T4013: the slip "reporting the income as that of the transferor", s. 74.3 and s. 56(4.1), "as
     * that of the contributor", s. 75(2), what the trust keeps of it too, its foreign income, and a loss on a slip of
     * its own); the beneficiaries first in the trust's order.
     * An alter ego or joint trust's names who is the individual whose death is the one s. 104(4)(a) fixes, the later of
     * a joint trust's two (s. 104(6)(b) B(i)(A)), from the plan's deaths.
     *
     * @param death that death, an alter ego or joint trust's
     */
    private static List<EstateIncomeTaxRequest.Allocation> allocations(
            Trust trust,
            List<TrustPayout> payouts,
            List<TrustInvestments.Payout> paidOut,
            @Nullable LocalDate death,
            DatedPlan plan) {
        var people = new LinkedHashSet<PartyId>();
        trust.getBeneficiaries().forEach(b -> people.add(b.getBeneficiaryId()));
        payouts.forEach(p -> people.add(p.taxpayerId()));
        paidOut.forEach(p -> people.add(p.taxpayerId()));
        var allocations = new ArrayList<EstateIncomeTaxRequest.Allocation>();
        for (var person : people) {
            // Their own, then what s. 75(2) makes theirs (no income of the trust's), each a slip; s. 104(6)(b)'s B asks
            // to whom each became payable, so what s. 74.3 makes theirs of another's payout is a slip of its own where
            // that payee's death differs.
            // A corporation is no individual whose death s. 104(4)(a) fixes.
            boolean theirDeath =
                    person.findPerson().map(p -> thatDeath(p, death, plan)).orElse(death == null);
            var code = person.findCorporation().isPresent() ? BeneficiaryCode.CORPORATION : BeneficiaryCode.INDIVIDUAL;
            String name = person.findPerson()
                    .map(p -> plan.request().getPerson(p).displayName())
                    .orElseGet(() -> plan.request()
                            .getCorporation(person.findCorporation().orElseThrow())
                            .displayName());
            for (boolean contributors : List.of(false, true)) {
                for (boolean payeesDeath : List.of(theirDeath, !theirDeath)) {
                    var theirs = payouts.stream()
                            .filter(p -> (!p.kept() || p.contributors())
                                    && p.contributors() == contributors
                                    && p.taxpayerId().equals(person)
                                    && p.individualWhoseDeathIsThatDeath() == payeesDeath)
                            .toList();
                    var invested = paidOut.stream()
                            .filter(p -> p.contributors() == contributors
                                    && p.taxpayerId().equals(person)
                                    && thatDeath(p.personId(), death, plan) == payeesDeath)
                            .toList();
                    if (theirs.isEmpty() && invested.isEmpty()) {
                        continue;
                    }
                    var income = EstateIncomeTaxRequest.Allocation.builder()
                            .name(name)
                            .recipientId(RecipientId.of(person))
                            .beneficiaryCode(code)
                            .eligibleDividends(paid(theirs, DividendType.ELIGIBLE)
                                    .plus(sum(invested, TrustInvestments.Payout::eligibleDividends)))
                            .nonEligibleDividends(paid(theirs, DividendType.NON_ELIGIBLE)
                                    .plus(sum(invested, TrustInvestments.Payout::nonEligibleDividends)))
                            .otherIncome(sum(invested, TrustInvestments.Payout::interest))
                            .capitalGains(sum(invested, p -> p.capitalGains().atLeastZero()))
                            .foreignIncome(
                                    contributors ? sum(invested, TrustInvestments.Payout::foreignIncome) : Money.ZERO)
                            .foreignTaxPaid(
                                    contributors ? sum(invested, TrustInvestments.Payout::foreignTax) : Money.ZERO)
                            .individualWhoseDeathIsThatDeath(payeesDeath)
                            // A corporation's in a year it ends before the trust's: s. 104(19) designates none.
                            .dividendsDesignated(theirs.stream().noneMatch(TrustPayout::notDesignated))
                            .deemedIncomeOfThePerson(contributors)
                            .build();
                    if (!theirs.isEmpty() || invested.stream().anyMatch(TrustYears::withIncome)) {
                        allocations.add(income);
                    }
                    // A loss s. 75(2) makes theirs, off the T3's gains, on a slip of its own (T4013).
                    Money loss = sum(invested, p -> p.capitalGains().min(Money.ZERO));
                    if (contributors && loss.isNegative()) {
                        allocations.add(EstateIncomeTaxRequest.Allocation.builder()
                                .name(name)
                                .recipientId(RecipientId.of(person))
                                .capitalGains(loss)
                                .individualWhoseDeathIsThatDeath(payeesDeath)
                                .deemedIncomeOfThePerson(true)
                                .build());
                    }
                }
            }
        }
        return allocations;
    }

    /** Something besides a loss: a payout of a loss alone is on a slip of its own. */
    private static boolean withIncome(TrustInvestments.Payout payout) {
        return payout.total().minus(payout.capitalGains().min(Money.ZERO)).isPositive();
    }

    /**
     * The party is the individual whose death s. 104(4)(a) fixes (anyone, where the trust has no such death): a
     * corporation never is one.
     */
    static boolean thatDeath(PartyId party, @Nullable LocalDate death, DatedPlan plan) {
        return party.findPerson().map(p -> thatDeath(p, death, plan)).orElse(death == null);
    }

    /**
     * The person is the individual whose death s. 104(4)(a) fixes (anyone, where the trust has no such death): a
     * taxpayer, a dependant no lifetime beneficiary.
     */
    static boolean thatDeath(PersonId person, @Nullable LocalDate death, DatedPlan plan) {
        return death == null
                || (plan.request().findTaxpayer(person).isPresent()
                        && plan.events().getDeath(person).equals(death));
    }

    private static Money sum(List<TrustInvestments.Payout> payouts, Function<TrustInvestments.Payout, Money> amount) {
        return Money.sum(payouts.stream().map(amount).toList());
    }

    private static Money paid(List<TrustPayout> payouts, DividendType type) {
        return Money.sum(payouts.stream()
                .filter(p -> p.type() == type)
                .map(TrustPayout::amount)
                .toList());
    }

    /** A beneficiary's payouts out of a corporation's dividends that are split income: warned the first year. */
    private static List<Warning> tosiWarnings(
            Trust trust, Year year, List<TrustPayout> payouts, DatedPlan plan, Set<List<Object>> warned) {
        var warnings = new ArrayList<Warning>();
        for (var p : payouts) {
            if (!p.split() || p.toDependant() || !warned.add(List.of(p.personId(), p.payerId()))) {
                continue;
            }
            Money split = Money.sum(payouts.stream()
                    .filter(q -> q.beneficiarys()
                            && q.personId().equals(p.personId())
                            && q.payerId().equals(p.payerId()))
                    .map(TrustPayout::amount)
                    .toList());
            warnings.add(Warning.builder()
                    .year(year)
                    .code("TOSI")
                    .about(List.of(p.personId(), trust.getId(), p.payerId()))
                    .amount(split)
                    .message(String.format(
                            "What %s pays %s out of %s's dividends is split income (TOSI): no exclusion applies, so "
                                    + "it's taxed at the top rate with only the dividend tax credit.",
                            trust.displayName(),
                            plan.request()
                                    .getPerson(p.personId().requirePerson())
                                    .displayName(),
                            plan.request().getCorporation(p.payerId()).displayName()))
                    .build());
        }
        return warnings;
    }

    /** What's paid to a dependant leaves the plan; the trust deducts it all the same (s. 104(6)). */
    private static List<Warning> dependantWarnings(
            Trust trust, Year year, List<TrustPayout> payouts, List<TrustInvestments.Payout> paidOut, DatedPlan plan) {
        var warnings = new ArrayList<Warning>();
        for (var beneficiary : trust.getBeneficiaries()) {
            Money paid = Money.sum(payouts.stream()
                            .filter(p -> p.toDependant() && p.personId().equals(beneficiary.getBeneficiaryId()))
                            .map(TrustPayout::amount)
                            .toList())
                    .plus(Money.sum(paidOut.stream()
                            .filter(p -> p.toDependant() && p.personId().equals(beneficiary.getBeneficiaryId()))
                            .map(TrustInvestments.Payout::total)
                            .toList()));
            if (paid.isPositive()) {
                warnings.add(Warning.builder()
                        .year(year)
                        .code("TRUST_DEPENDANT_ALLOCATION")
                        .about(List.of(trust.getId(), beneficiary.getBeneficiaryId()))
                        .amount(paid)
                        .message(String.format(
                                "What %s pays %s (this amount) leaves the plan: the trust deducts it, but dependants "
                                        + "aren't taxed here, and TOSI usually applies to them.",
                                trust.displayName(),
                                plan.request()
                                        .getPerson(
                                                beneficiary.getBeneficiaryId().requirePerson())
                                        .displayName()))
                        .build());
            }
        }
        return warnings;
    }

    private List<Warning> minimumTaxWarnings(Trust trust, Year year, Money openingExpired, Money yearEndExpired) {
        var warnings = new ArrayList<Warning>();
        int carryForwardYears = taxRules.minimumTaxCarryForwardYears(year);
        if (openingExpired.isPositive()) {
            warnings.add(Warning.builder()
                    .year(year)
                    .code("MINIMUM_TAX_EXPIRED")
                    .about(List.of(trust.getId()))
                    .amount(openingExpired)
                    .message("Carried forward from more than %s years before the start: expired, so not used."
                            .formatted(carryForwardYears))
                    .build());
        }
        if (yearEndExpired.isPositive()) {
            warnings.add(Warning.builder()
                    .year(year)
                    .code("MINIMUM_TAX_EXPIRED")
                    .about(List.of(trust.getId()))
                    .amount(yearEndExpired)
                    .message(
                            "Alternative minimum tax paid %s years ago expires unrecovered: no year since had regular tax above its minimum amount."
                                    .formatted(carryForwardYears))
                    .build());
        }
        return warnings;
    }

    /** The T3 calculator's warnings on the return, naming the trust where they have no subject yet. */
    private static List<Warning> t3Warnings(Trust trust, EstateIncomeTaxCalculator.EstateIncomeTax response) {
        return response.warnings().stream()
                .map(warning -> warning.about().isEmpty()
                        ? warning.toBuilder().about(List.of(trust.getId())).build()
                        : warning)
                .toList();
    }

    /**
     * s. 111(1)(b): the year's net capital loss carried back to the three taxation years before it the trust filed in
     * the plan (T3A), the oldest first, each refiled with it as a loss of a later year (line 35, the calculator's
     * netCapitalLosses); the earlier returns' tax less what it is with it is refunded. What none of them takes is
     * carried forward. The trust carries a loss back wherever it lowers an earlier year's tax.
     */
    private CarriedBack carryBack(
            Year year, List<TrustYear> rows, Map<Year, Filed> refiled, GraduatedRateEstateTax tax) {
        // Each of a plan's trust's taxation years is a calendar year (EstateIncomeTaxRequests.trustIncomeTax).
        LocalDate lossYear = TaxYear.calendar(year).end();
        Money loss = tax.netCapitalLosses().getOrDefault(lossYear, Money.ZERO);
        if (!loss.isPositive()) {
            return CarriedBack.none(loss);
        }
        var used = new LinkedHashMap<LocalDate, Money>();
        Money refund = Money.ZERO;
        for (int i = 0; i < rows.size() && loss.isPositive(); i++) {
            var row = rows.get(i);
            if (Years.between(row.year(), year) > CarryBackWindow.YEARS
                    || !row.year().isBefore(year)) {
                continue;
            }
            var filed = refiled.getOrDefault(
                    row.year(),
                    Filed.builder().request(row.request()).tax(row.tax()).build());
            var netCapitalLosses = new LinkedHashMap<>(filed.request().getNetCapitalLosses());
            netCapitalLosses.put(lossYear, loss);
            var request = filed.request().toBuilder()
                    .netCapitalLosses(netCapitalLosses)
                    .build();
            var again = calculator.calculate(request).tax();
            Money left = again.netCapitalLosses().getOrDefault(lossYear, Money.ZERO);
            Money saved = filed.tax().totalTax().minus(again.totalTax());
            if (left.isLessThan(loss) && saved.isPositive()) {
                used.put(TaxYear.calendar(row.year()).end(), loss.minus(left));
                refund = refund.plus(saved);
                refiled.put(
                        row.year(), Filed.builder().request(request).tax(again).build());
                loss = left;
            }
        }
        return CarriedBack.builder()
                .carryBack(LossCarryBack.builder()
                        .netCapitalLosses(used)
                        .nonCapitalLosses(Map.of())
                        .refund(refund)
                        .build())
                .left(loss)
                .build();
    }

    /** An earlier year's T3 as last refiled with a later year's loss carried back to it. */
    @Builder
    private record Filed(EstateIncomeTaxRequest request, GraduatedRateEstateTax tax) {}

    /** What the year's net capital loss was carried back to, and what is left of it to carry forward. */
    @Builder
    record CarriedBack(LossCarryBack carryBack, Money left) {
        CarriedBack {
            requireNonNull(carryBack);
            requireNonNull(left);
        }

        static CarriedBack none(Money left) {
            return CarriedBack.builder()
                    .carryBack(LossCarryBack.builder()
                            .netCapitalLosses(Map.of())
                            .nonCapitalLosses(Map.of())
                            .refund(Money.ZERO)
                            .build())
                    .left(left)
                    .build();
        }

        boolean isEmpty() {
            return carryBack.netCapitalLosses().isEmpty();
        }
    }

    /** The two T3s' instalment bases before the year's: its instalments' facts. */
    @Builder
    record TaxBefore(InstalmentBases lastYear, InstalmentBases yearBefore) {
        TaxBefore {
            requireNonNull(lastYear);
            requireNonNull(yearBefore);
        }
    }

    /**
     * What a T3 carries to the next year's.
     *
     * @param netCapitalLosses by the loss year's last day
     * @param nonCapitalLosses by the loss year's last day
     * @param minimumTaxCarryover by the last day of the taxation year each arose in
     */
    @Builder(toBuilder = true)
    record Carryforwards(
            Map<LocalDate, Money> netCapitalLosses,
            Map<LocalDate, Money> nonCapitalLosses,
            Money donations,
            Map<LocalDate, Money> minimumTaxCarryover) {

        static final Carryforwards NONE = Carryforwards.builder()
                .netCapitalLosses(Map.of())
                .nonCapitalLosses(Map.of())
                .donations(Money.ZERO)
                .minimumTaxCarryover(Map.of())
                .build();

        Carryforwards {
            netCapitalLosses = unmodifiableMap(new LinkedHashMap<>(netCapitalLosses));
            nonCapitalLosses = unmodifiableMap(new LinkedHashMap<>(nonCapitalLosses));
            requireNonNull(donations);
            minimumTaxCarryover = unmodifiableMap(new LinkedHashMap<>(minimumTaxCarryover));
        }

        /** With the net capital loss of the year ending on {@code lossYear}, the return's own, what carrying it back left. */
        Carryforwards withNetCapitalLossLeft(LocalDate lossYear, Money left) {
            if (!netCapitalLosses.containsKey(lossYear)) {
                return this;
            }
            var losses = new LinkedHashMap<>(netCapitalLosses);
            if (left.isPositive()) {
                losses.put(lossYear, left);
            } else {
                losses.remove(lossYear);
            }
            return toBuilder().netCapitalLosses(losses).build();
        }

        static Carryforwards of(GraduatedRateEstateTax tax) {
            return Carryforwards.builder()
                    .netCapitalLosses(tax.netCapitalLosses())
                    .nonCapitalLosses(tax.nonCapitalLosses())
                    .donations(tax.donationsCarriedForward())
                    .minimumTaxCarryover(tax.minimumTax().carryoverByYear())
                    .build();
        }
    }
}
