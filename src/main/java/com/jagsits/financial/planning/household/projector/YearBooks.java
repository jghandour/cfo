package com.jagsits.financial.planning.household.projector;

import com.jagsits.financial.common.BenefitYear;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.FundingSourceId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.SpousalLoanId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.planning.account.ContributionRoom;
import com.jagsits.financial.planning.flow.FlowOrigin;
import com.jagsits.financial.planning.household.loan.SpousalLoanYear;
import com.jagsits.financial.planning.investment.Portfolio;
import com.jagsits.financial.planning.person.Dependant;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Moves go through here so the year's bookkeeping (each withdrawal and withholding booked as a flow, TFSA withdrawals
 * by month, funding a short payment) happens the same way for every step.
 */
interface YearBooks {

    Collection<HouseholdLedger> ledgers();

    /**
     * s. 146(2)(b.4): the last age at which an RRSP may remain unconverted (overridden from {@code
     * RrspRules.latestConversionAge()}).
     */
    default int latestRrspConversionAge() {
        return 71;
    }

    /** {@code owner}'s account the plan ranks first to take a rollover (Account.rolloverRank), if any. */
    default Optional<HouseholdLedger> rolloverAccount(PersonId owner) {
        return ledgers().stream()
                .filter(l -> l.account().findOwnerId().filter(owner::equals).isPresent()
                        && l.account().rolloverRank().isPresent())
                .min(Comparator.comparingInt(l -> l.account().rolloverRank().orElseThrow()));
    }

    /**
     * The unconverted RRSP the plan ranks first ({@code Account.rolloverRank}) to receive an RESP AIP rollover (ITA
     * ss. 204.94(2), 146(5)/(5.1)) where {@code contributor} is the RRSP contributor and the annuitant is alive in
     * {@code year} and has not passed {@link #latestRrspConversionAge()} (s. 146(2)(b.4)), if any.
     */
    default Optional<HouseholdLedger> aipRolloverAccount(
            PersonId contributor, Year year, Predicate<PersonId> isAnnuitantAlive) {
        int latestAge = latestRrspConversionAge();
        return ledgers().stream()
                .filter(l -> !l.stage().isConverted()
                        && l.account().rolloverRank().isPresent()
                        && l.account()
                                .findRoom()
                                .filter(ContributionRoom::isRrsp)
                                .map(ContributionRoom::personId)
                                .filter(contributor::equals)
                                .isPresent()
                        && l.account()
                                .findOwnerId()
                                .filter(isAnnuitantAlive)
                                .flatMap(ownerId -> room().findPerson(ownerId))
                                .filter(annuitant -> annuitant.ageIn(year) <= latestAge)
                                .isPresent())
                .min(Comparator.comparingInt(l -> l.account().rolloverRank().orElseThrow()));
    }

    HouseholdLedger ledger(AccountId id);

    HouseholdLedger cashFlowAccount();

    /** A dependant's own sole cash account (chequing first, else savings) if they have one, else the cash-flow account. */
    default HouseholdLedger cashAccountOf(PersonId personId) {
        return cashFlowAccount();
    }

    /**
     * Attribution funders for a deposit of {@code personId}'s cash into {@code target}: the target's own holders when
     * a dependant's cash lands in a taxpayer's cash-flow account (no spousal attribution), else {@code personId}.
     */
    default Map<HouseholdFlow.Funder, Ratio> funderFor(PersonId personId, HouseholdLedger target) {
        return Funders.by(personId);
    }

    PersonLedger person(PersonId id);

    BaseYearIncomes baseYearIncomes();

    Reassessment reworkSuperficialLosses(Year year);

    void recordResidenceCosts();

    /**
     * What the trusts holding a class the funding draws on pay out of the year's dividends, as their T3s decide them,
     * past what's booked of it (DividendLedger.rebook): once the year's draws and fills are in, before its tax.
     */
    void trustsPayOut(LocalDate date);

    /** Checks that what's booked of the trusts' payouts is their T3s' (DividendLedger.checkTrustsPaid). */
    void checkTrustsPaid(LocalDate date);

    /** Records what the year's returns read of each trust's slips (HouseholdFlow.TrustDesignation), its income all in. */
    void recordDesignations(LocalDate date);

    /**
     * Tax each person owes (refunded where negative) past what the year's own return settled: with their balance, paid
     * next year, or in the plan's last year on {@code date}, its refunds before its payments.
     */
    void settle(Map<PersonId, Money> owed, LocalDate date, TablesUsed tables);

    /** Syncs corporate dividends and closing capital gains booked for dependants this year into the tax calculator. */
    default void syncDependantIncome() {}

    /** Dependants in the plan. */
    default List<PersonId> dependantIds() {
        return List.of();
    }

    /** A dependant in the plan by id, if present. */
    default Optional<Dependant> findDependant(PersonId id) {
        return Optional.empty();
    }

    /** Net income (T1 line 23600) of {@code dependantId} in {@code year}, or zero when none was filed. */
    default Money dependantNetIncome(Year year, PersonId dependantId) {
        return Money.ZERO;
    }

    HouseholdSource source(FundingSourceId id);

    void withdraw(HouseholdLedger from, Money amount, LocalDate date, HouseholdFlow.Reason reason, FlowOrigin origin);

    void withdraw(
            HouseholdLedger from,
            Money gross,
            Money withheld,
            LocalDate date,
            HouseholdFlow.Reason reason,
            FlowOrigin origin);

    /**
     * Puts money into an account: a deposit of the account's character (a contribution to a TFSA or an RRSP, else
     * none), funded {@code by} those people (each their share), for attribution.
     */
    void deposit(
            HouseholdLedger to,
            Money amount,
            LocalDate date,
            HouseholdFlow.Reason reason,
            FlowOrigin origin,
            Map<HouseholdFlow.Funder, Ratio> by);

    /**
     * Moves money between registered plans without tax (unlocking, a rollover): a transfer, not a withdrawal, so it
     * has a destination, and the ledgers count it as neither a withdrawal (RRIF/LIF limits) nor a contribution (room).
     */
    void transferTaxFree(
            HouseholdLedger from,
            HouseholdLedger to,
            Money amount,
            LocalDate date,
            HouseholdFlow.Reason reason,
            FlowOrigin origin);

    Money withdrawTaxable(
            HouseholdLedger from, Money gross, LocalDate date, HouseholdFlow.Reason reason, FlowOrigin origin);

    /** Each owner's cost base of each security in it averaged over their holdings (identical properties, s. 47(1)). */
    void averageIdentical(HouseholdLedger ledger);

    /** One holder's cost base of each security averaged over all their taxable accounts (s. 47(1)). */
    void averageIdentical(PersonId owner);

    /**
     * A gain realized on purpose (sold and bought back), as {@code sale} realizes it in the portfolio at the cost the
     * last averaging left ({@link #averageIdentical}): no money moves.
     */
    void realize(HouseholdLedger ledger, Function<Portfolio, Money> sale, LocalDate date);

    void rebalance(HouseholdLedger ledger, LocalDate date);

    /**
     * A loss realized by selling below cost and switching to a similar fund, as {@code sale} realizes it once each
     * owner's cost base is averaged ({@link #averageIdentical}): no money moves. Returns the loss.
     */
    Money harvest(HouseholdLedger ledger, Function<Portfolio, Money> sale, LocalDate date);

    /**
     * A non-registered account taxed as sold at its value at its owners' deaths (s. 70(5)), each holding's gain
     * (in order) the property at death calculator's, shared as they share it: no money moves.
     */
    void taxAsSoldAtDeath(HouseholdLedger ledger, List<Money> gains, LocalDate date);

    /**
     * A deceased joint owner's share taxed as sold at its value, each holding's gain the calculator's and theirs
     * alone (s. 70(5)): no money moves.
     */
    void taxShareAsSoldAtDeath(HouseholdLedger ledger, Rate share, PersonId owner, List<Money> gains, LocalDate date);

    /**
     * Of a deceased holder's interest in each holding, the part {@code sold} taxed as sold at its value, the units
     * elected out of the spousal rollover (s. 70(6.2)), each holding's gain the calculator's and theirs alone; the rest
     * rolls over at its cost (s. 70(6)): no money moves.
     */
    void taxPartsAsSoldAtDeath(
            HouseholdLedger ledger, PersonId owner, List<Rate> sold, List<Money> gains, LocalDate date);

    void taxAtDeath(HouseholdLedger from, Money amount, LocalDate date);

    /** A refund of premiums, designated benefit, or FHSA death distribution taxed on the beneficiary's return. */
    void taxAtDeathToBeneficiary(
            HouseholdLedger from, Money amount, LocalDate date, PersonId beneficiary, boolean designatedBenefit);

    /** What no one in the household takes, out of it to the deceased's estate (HouseholdFlow.ToEstate). */
    void toEstate(HouseholdLedger from, Money amount, PersonId deceased, LocalDate date);

    BookedFlows booked();

    YearRoom room();

    RespBook resp();

    /** Adds other income (such as an RESP EAP) to a dependant's return for {@code year}. */
    void addDependantOtherIncome(Year year, PersonId dependantId, Money amount);

    /**
     * The household's adjusted income of the benefit year's base taxation year: its filed returns' where that year has
     * run in the plan, else the year's own incomes as filed.
     */
    Money familyAdjustedIncome(BenefitYear benefitYear);

    HouseholdIncome income();

    AccountsYearReport report();

    YearWarnings warnings();

    void pay(Money amount, HouseholdLedger source, LocalDate date, FlowOrigin origin);

    /**
     * What a deposit into the account can take: none when it takes no deposits (a locked-in account, an RRSP now a
     * RRIF, a TFSA or RRSP whose owner has died), a TFSA up to its owner's room, any other all of it. What it refuses
     * is reported and stays where it was.
     */
    Money accept(HouseholdLedger target, Money amount);

    /** Settles December 31 annual interest on direct spousal loans. */
    void settleSpousalLoans(LocalDate date);

    Map<SpousalLoanId, SpousalLoanYear> spousalLoanYears();
}
