package com.jagsits.financial.personal.registered;

import static com.jagsits.financial.common.Money.MC;

import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/** Reg. 7308. A RRIF pays at least its minimum whatever its LIF maximum (s. 146.3(1) "retirement income fund"). */
@RequiredArgsConstructor
class DefaultWithdrawalLimitsCalculator implements WithdrawalLimitsCalculator {

    private final TablesByYear tablesUsed = new TablesByYear();

    private final RrifMinimumRules minimumRates;
    private final LifMaximumRules lifMaximumRules;
    private final LockedInRules lockedInRules;
    private final String engineVersion;

    @Override
    public WithdrawalLimits calculate(WithdrawalLimitsRequest request) {
        return switch (request) {
            case WithdrawalLimitsRequest.Rrif rrif -> rrifLimits(rrif);
            case WithdrawalLimitsRequest.Lif lif -> lifLimits(lif);
        };
    }

    private RrifLimits rrifLimits(WithdrawalLimitsRequest.Rrif request) {
        return RrifLimits.builder()
                .engine(Engine.of(engineVersion, minimumTablesUsed(request)))
                .year(request.getYear())
                .minimumAge(request.minimumAge())
                .minimum(minimum(request))
                .build();
    }

    private LifLimits lifLimits(WithdrawalLimitsRequest.Lif request) {
        var minimum = minimum(request);
        var tablesUsed = minimumTablesUsed(request).plus(maximumTablesUsed(request));
        var unlocking = request.findUnlocking().map(facts -> unlocking(request, facts));
        return LifLimits.builder()
                .engine(Engine.of(
                        engineVersion,
                        unlocking
                                .map(u -> tablesUsed.plus(u.engine().tablesUsed()))
                                .orElse(tablesUsed)))
                .year(request.getYear())
                .minimumAge(request.minimumAge())
                .minimum(minimum)
                .maximum(maximum(request, minimum.amount()))
                .unlocking(unlocking.orElse(null))
                .build();
    }

    /**
     * The legislation's ways out of a locked-in account, as its reference file has them
     * (locked-in/<jurisdiction>.json).
     */
    private Unlocking unlocking(WithdrawalLimitsRequest.Lif request, WithdrawalLimitsRequest.Unlocking facts) {
        var jurisdiction = request.getJurisdiction();
        Year year = request.getYear();
        var wages =
                facts.findWages().map(InflationIndexRequest::index).orElseGet(() -> InflationIndex.of(year, Rate.ZERO));
        Rate share = oneTimeUnlockShare(request, facts);
        return Unlocking.builder()
                .engine(Engine.of(
                        engineVersion,
                        facts.findLockedInTotal().isPresent()
                                ? lockedInRules.smallBalanceThresholdTablesUsed(jurisdiction, year)
                                : lockedInRules.rulesTablesUsed(jurisdiction)))
                .shortenedLifeExpectancy(facts.isShortenedLifeExpectancyStated())
                .shortenedLifeExpectancyAllowsPart(lockedInRules.allowsPartOnShortenedLifeExpectancy(jurisdiction))
                .nonResident(facts.findDepartureFromCanada()
                        .filter(departure -> lockedInRules.isNonResidentLongEnough(
                                jurisdiction, departure, facts.getApplicationDate()))
                        .isPresent())
                .nonResidencyAllowsPart(lockedInRules.allowsPartOnNonResidency(jurisdiction))
                .smallBalance(facts.findLockedInTotal()
                        .map(total -> smallBalance(jurisdiction, year, facts, total, wages))
                        .orElse(null))
                .oneTimeUnlockShare(share)
                .oneTimeUnlockMaximum(oneTimeUnlockMaximum(request, facts, share))
                .earliestLifYear(earliestLifYear(jurisdiction, facts))
                .build();
    }

    /**
     * The share that may move: nil unless the kind of fund has the one-time unlock, the money didn't come from where or
     * how the jurisdiction denies it, the application is within the days after the transfer in and the owner's age when
     * the fund was established by it meets the rules.
     */
    private Rate oneTimeUnlockShare(WithdrawalLimitsRequest.Lif request, WithdrawalLimitsRequest.Unlocking facts) {
        var jurisdiction = request.getJurisdiction();
        boolean allowed = lockedInRules.hasOneTimeUnlock(jurisdiction, fund(request))
                && !deniedForAnotherLif(jurisdiction, facts)
                && !(facts.isFromVariableBenefitAccount()
                        && lockedInRules.deniesOneTimeUnlockForVariableBenefitAccount(jurisdiction))
                && !(facts.isFromTransferRequiredIntoLifeIncomeFund()
                        && lockedInRules.deniesOneTimeUnlockForTransferRequiredIntoLifeIncomeFund(jurisdiction))
                && facts.findTransferredInDate()
                        .filter(transferred -> lockedInRules.isWithinOneTimeUnlockWindow(
                                        jurisdiction, transferred, facts.getApplicationDate())
                                && lockedInRules.isOneTimeUnlockAge(jurisdiction, facts.getBirthDate(), transferred))
                        .isPresent();
        return allowed ? lockedInRules.oneTimeUnlockShare(jurisdiction) : Rate.ZERO;
    }

    /**
     * The share of what the jurisdiction's words make it of: what was transferred in, less what earlier applications
     * took of it; or the funds in the fund on the application, once.
     */
    private Money oneTimeUnlockMaximum(
            WithdrawalLimitsRequest.Lif request, WithdrawalLimitsRequest.Unlocking facts, Rate share) {
        var maximum = switch (lockedInRules.oneTimeUnlockBase(request.getJurisdiction())) {
            case TRANSFERRED_IN ->
                facts.findTransferredIn()
                        .orElse(request.getBalance())
                        .times(share)
                        .minus(facts.getOneTimeUnlocked().toWorking())
                        .atLeastZero();
            case FUNDS_IN_FUND ->
                facts.getOneTimeUnlocked().isPositive()
                        ? Money.ZERO.toWorking()
                        : facts.findFundsInFund().orElse(request.getBalance()).times(share);
        };
        return maximum.toMoney(Precision.CENTS, RoundingMode.FLOOR);
    }

    /** The fund's kind: the request's, or the jurisdiction's one kind (a missing one is refused where it has more). */
    private String fund(WithdrawalLimitsRequest.Lif request) {
        return request.findFund()
                .orElseGet(() -> lockedInRules.funds(request.getJurisdiction()).getFirst());
    }

    /**
     * A transfer from another life income fund or a locked-in retirement income fund has no one-time unlock where the
     * jurisdiction denies it, unless it was made under family law and the jurisdiction then allows it.
     */
    private boolean deniedForAnotherLif(LockedInJurisdiction jurisdiction, WithdrawalLimitsRequest.Unlocking facts) {
        return facts.isTransferredInFromAnotherLif()
                && lockedInRules.deniesOneTimeUnlockForAnotherLif(jurisdiction)
                && !(facts.isFromAnotherLifUnderFamilyLaw()
                        && lockedInRules.allowsOneTimeUnlockForAnotherLifUnderFamilyLaw(jurisdiction));
    }

    private Year earliestLifYear(LockedInJurisdiction jurisdiction, WithdrawalLimitsRequest.Unlocking facts) {
        return facts.findEarliestPensionDate()
                .filter(date -> lockedInRules.lifEarliestFromPensionDate(jurisdiction))
                .map(Year::from)
                .orElseGet(() -> Year.from(facts.getBirthDate()).plusYears(lockedInRules.lifEarliestAge(jurisdiction)));
    }

    private SmallBalance smallBalance(
            LockedInJurisdiction jurisdiction,
            Year year,
            WithdrawalLimitsRequest.Unlocking facts,
            Money total,
            InflationIndex wages) {
        return SmallBalance.builder()
                .eligible(
                        lockedInRules.isSmallBalanceAge(jurisdiction, facts.getBirthDate(), facts.getApplicationDate())
                                && lockedInRules.isSmallBalance(jurisdiction, year, total, wages))
                .transferAllowed(lockedInRules.smallBalanceAllowsTransfer(jurisdiction))
                .threshold(lockedInRules.smallBalanceThreshold(jurisdiction, year, wages))
                .build();
    }

    /**
     * s. 146.3(1) "minimum amount", at the cent rounded up, so a payment of it meets the minimum.
     */
    private Minimum minimum(WithdrawalLimitsRequest request) {
        if (request.isFirstYear()) {
            return Minimum.NIL;
        }
        int age = request.minimumAge();
        return Minimum.builder()
                .rate(minimumRates.rate(age, request.isQualifyingFund()))
                .amount(minimumRates.minimum(request.getYear(), request.getBalance(), age, request.isQualifyingFund()))
                .build();
    }

    /** Worked exactly, then at the cent rounded down, so a payment of it stays within the limit. */
    private Maximum maximum(WithdrawalLimitsRequest.Lif request, Money minimum) {
        Factor annuity = annuity(request);
        WorkingMoney byFormula = byFormula(request, annuity);
        Money earnings = lastYearEarnings(request);
        WorkingMoney greater = earnings.toWorking().max(byFormula);
        Money allowed = proratedLessAnotherLif(request, greater, annuity).toMoney(Precision.CENTS, RoundingMode.FLOOR);
        return Maximum.builder()
                .rate(reciprocal(annuity))
                .amount(allowed)
                .fromEarnings(earnings.toWorking().isGreaterThan(byFormula))
                .minimumPaid(minimum.isGreaterThan(allowed))
                .valueShare(valueShare(request))
                .build();
    }

    /** F, the annuity factor of the jurisdiction's formula for the year. */
    private Factor annuity(WithdrawalLimitsRequest.Lif request) {
        return lifMaximumRules.annuity(request.getYear(), request.getJurisdiction(), request.getAgeAtYearEnd());
    }

    /**
     * As its jurisdiction counts them: none in the year it's set up, a transferring fund's only in the year after the
     * fund was established.
     */
    private Money lastYearEarnings(WithdrawalLimitsRequest.Lif request) {
        if (request.isFirstYear()) {
            return Money.ZERO;
        }
        Year year = request.getYear();
        Money transferring =
                request.isYearAfterEstablished(year) ? request.getLastYearTransferringFundEarnings() : Money.ZERO;
        return lifMaximumRules.lastYearEarnings(
                year, request.getJurisdiction(), request.getLastYearEarnings(), transferring);
    }

    /** C/F: the January 1 balance over the annuity factor, each jurisdiction's formula (its file's sources). */
    private WorkingMoney byFormula(WithdrawalLimitsRequest.Lif request, Factor annuity) {
        return request.getBalance().toWorking().dividedBy(annuity);
    }

    /** The first year's months and the money from another fund, by the jurisdiction's rules (its file's sources). */
    private WorkingMoney proratedLessAnotherLif(
            WithdrawalLimitsRequest.Lif request, WorkingMoney maximum, Factor annuity) {
        return lifMaximumRules.proratedLessAnotherLif(
                request, maximum, annuity, request.isFirstYear(), request.getFirstYearMonths());
    }

    /**
     * Where the jurisdiction caps each payment at what the fund holds just before it: the share the year's rules
     * allow.
     */
    private @Nullable Rate valueShare(WithdrawalLimitsRequest.Lif request) {
        if (!lifMaximumRules.isWholeFund(request.getYear(), request.getJurisdiction(), request.getAgeAtYearEnd())) {
            return null;
        }
        return request.isFirstYear() ? firstYearValueShare(request) : Rate.ONE;
    }

    /**
     * Prorated by the months left, less a part from another LIF, as the fund grows: worked exactly (PBSR s. 20.1(1)(e)
     * multiplies by the months and then divides by 12, rounding nothing), shown at a rate's scale once.
     */
    private Rate firstYearValueShare(WithdrawalLimitsRequest.Lif request) {
        Ratio months = Ratio.of(request.getFirstYearMonths(), WithdrawalLimitsRequest.MONTHS_IN_YEAR);
        if (!request.getBalance().isPositive()) {
            return Rate.of(months);
        }
        return Rate.of(setUpShareAfterRules(request).times(months));
    }

    /** Before proration, on the balance unrounded. */
    private Ratio setUpShareAfterRules(WithdrawalLimitsRequest.Lif request) {
        Money balance = request.getBalance();
        WorkingMoney whole = lifMaximumRules.proratedLessAnotherLif(
                request, balance.toWorking(), Factor.ONE, true, WithdrawalLimitsRequest.MONTHS_IN_YEAR);
        return Ratio.of(whole, balance);
    }

    private static Rate reciprocal(Factor annuity) {
        return Rate.of(BigDecimal.ONE.divide(annuity.value(), MC));
    }

    private TablesUsed minimumTablesUsed(WithdrawalLimitsRequest request) {
        return request.isFirstYear() ? TablesUsed.NONE : minimumRates.used();
    }

    private TablesUsed maximumTablesUsed(WithdrawalLimitsRequest.Lif request) {
        var maximum = lifMaximumRules.maximumTablesUsed(request.getYear(), request.getJurisdiction());
        return request.isPartYearOrFromAnotherLif()
                ? maximum.plus(lifMaximumRules.rulesTablesUsed(request.getJurisdiction()))
                : maximum;
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tablesUsed.get(
                year,
                y -> lifMaximumRules.jurisdictions().stream()
                        .map(j -> lifMaximumRules.maximumTablesUsed(y, j))
                        .reduce(minimumRates.used(), TablesUsed::plus));
    }
}
