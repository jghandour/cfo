package com.jagsits.financial.personal.registered;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest.Contribution;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest.TransferFromRrsp;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest.Withdrawal;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * T1 Schedule 15 (annual FHSA limit, deduction and unused contributions) and RC728 Schedule A (participation room,
 * monthly excess FHSA amount and 1% tax).
 */
@RequiredArgsConstructor
class DefaultFhsaCalculator implements FhsaCalculator {

    private final FhsaRules rules;
    private final LumpSumWithholding lumpSumWithholding;
    private final String engineVersion;

    @Override
    public TablesUsed tablesUsed(Year year) {
        return rules.tablesUsed(year).plus(lumpSumWithholding.tablesUsed());
    }

    @Override
    public List<ValidationError> refusals(FhsaRequest request) {
        try {
            calculate(request);
            return List.of();
        } catch (InvalidRequestException refused) {
            return List.copyOf(refused.getErrors());
        }
    }

    @Override
    public FhsaResponse calculate(FhsaRequest request) {
        Year year = request.getYear();
        Year firstOpened = request.findFirstOpenedYear().orElse(null);

        // T4FHSA slip totals
        Money box18 =
                request.getContributions().stream().map(Contribution::getAmount).reduce(Money.ZERO, Money::plus);
        Money box20 = sumWithdrawals(request, Withdrawal.Type.QUALIFYING);
        Money box22 = sumWithdrawals(request, Withdrawal.Type.TAXABLE);
        Money box26 = sumWithdrawals(request, Withdrawal.Type.CESSATION);
        var schedule = lumpSumWithholding.schedule(request.getProvince());
        Money box30 = request.getWithdrawals().stream()
                .filter(w -> w.getType() == Withdrawal.Type.TAXABLE)
                .map(w -> schedule.on(w.getAmount()))
                .reduce(Money.ZERO, Money::plus);
        Money box32 = request.getTransfersFromRrsp().stream()
                .filter(t -> !t.isSpousal())
                .map(TransferFromRrsp::getAmount)
                .reduce(Money.ZERO, Money::plus);
        Money box34 = request.getTransfersFromRrsp().stream()
                .filter(TransferFromRrsp::isSpousal)
                .map(TransferFromRrsp::getAmount)
                .reduce(Money.ZERO, Money::plus);
        Money box36 = sumWithdrawals(request, Withdrawal.Type.DESIGNATED_TRANSFER);
        Money box38 = sumWithdrawals(request, Withdrawal.Type.DESIGNATED_WITHDRAWAL);
        Money transfersOut = sumWithdrawals(request, Withdrawal.Type.TRANSFER_TO_RRSP_OR_RRIF);

        var t4Fhsa = T4Fhsa.builder()
                .contributions(box18)
                .qualifyingWithdrawals(box20)
                .taxableWithdrawals(box22)
                .cessationAmounts(box26)
                .incomeTaxDeducted(box30)
                .rrspTransfersIn(box32)
                .spousalRrspTransfersIn(box34)
                .designatedTransfersOut(box36)
                .designatedWithdrawals(box38)
                .build();

        // Maximum participation period (ITA s. 146.6(1)): ends at the end of the year following the earliest of:
        // (i) 14th anniversary of first opening (+15 years), (ii) turning 70 (end of year turning 71),
        // (iii) first qualifying withdrawal (+1 year).
        Year effectiveFirstQwYear =
                request.findFirstQualifyingWithdrawalYear().orElseGet(() -> box20.isPositive() ? year : null);
        Year mppEnd = mppEnd(firstOpened, request.getBirthDate(), effectiveFirstQwYear);
        boolean withinMpp =
                firstOpened != null && mppEnd != null && !year.isBefore(firstOpened) && !year.isAfter(mppEnd);
        boolean firstYear = firstOpened != null && year.equals(firstOpened);

        // Contributions after the first qualifying withdrawal (Schedule 15 line 2 / 68940)
        Money postQualifyingContributions = postQualifyingContributions(request, year);

        // Schedule 15 Step 2 & Step 3
        Schedule15 schedule15 = schedule15(request, withinMpp, firstYear, mppEnd, t4Fhsa, postQualifyingContributions);

        // RC728 Schedule A: participation room, monthly excess and 1% tax
        ExcessTax excessTax = excessTax(request, withinMpp, firstYear, mppEnd, t4Fhsa);

        var tables = rules.tablesUsed(year)
                .plus(box22.isPositive() ? lumpSumWithholding.tablesUsed(request.getProvince()) : TablesUsed.NONE);

        return FhsaResponse.builder()
                .engine(Engine.of(engineVersion, tables))
                .year(year)
                .maximumParticipationPeriodEnd(mppEnd)
                .withinMaximumParticipationPeriod(withinMpp)
                .schedule15(schedule15)
                .t4Fhsa(t4Fhsa)
                .taxFreeTransfersToRrspOrRrif(transfersOut)
                .excessTax(excessTax)
                .build();
    }

    private @Nullable Year mppEnd(
            @Nullable Year firstOpened, LocalDate birthDate, @Nullable Year firstQualifyingWithdrawalYear) {
        if (firstOpened == null) {
            return null;
        }
        Year byAnniversary = firstOpened.plusYears(rules.maxParticipationYears());
        Year byAge = Year.of(birthDate.getYear() + rules.maxAge());
        Year end = byAnniversary.isBefore(byAge) ? byAnniversary : byAge;
        if (firstQualifyingWithdrawalYear != null) {
            Year byQw = firstQualifyingWithdrawalYear.plusYears(1);
            if (byQw.isBefore(end)) {
                end = byQw;
            }
        }
        return end;
    }

    private static Money postQualifyingContributions(FhsaRequest request, Year year) {
        var priorQwYear = request.findFirstQualifyingWithdrawalYear();
        if (priorQwYear.isPresent() && priorQwYear.get().isBefore(year)) {
            return request.getContributions().stream()
                    .map(Contribution::getAmount)
                    .reduce(Money.ZERO, Money::plus);
        }
        LocalDate firstQwDate = request.getWithdrawals().stream()
                .filter(w -> w.getType() == Withdrawal.Type.QUALIFYING
                        && w.getAmount().isPositive())
                .map(Withdrawal::getDate)
                .min(Comparator.naturalOrder())
                .orElse(null);
        if (firstQwDate == null) {
            return Money.ZERO;
        }
        return request.getContributions().stream()
                .filter(c -> c.getDate().isAfter(firstQwDate))
                .map(Contribution::getAmount)
                .reduce(Money.ZERO, Money::plus);
    }

    private Schedule15 schedule15(
            FhsaRequest request,
            boolean withinMpp,
            boolean firstYear,
            @Nullable Year mppEnd,
            T4Fhsa t4Fhsa,
            Money postQualifyingContributions) {
        Year year = request.getYear();
        Money box18 = t4Fhsa.contributions();
        Money box20 = t4Fhsa.qualifyingWithdrawals();
        Money yearRrspTransfersIn = t4Fhsa.rrspTransfersIn().plus(t4Fhsa.spousalRrspTransfersIn());
        Money yearDesignatedTransfersOut = t4Fhsa.designatedTransfersOut();
        Money yearDesignatedWithdrawals = t4Fhsa.designatedWithdrawals();
        Money priorRrspIn = firstYear ? Money.ZERO : request.getPriorRrspTransfersIn();
        Money priorDesOut = firstYear ? Money.ZERO : request.getPriorDesignatedTransfersOut();
        Money netRrspTransfer = priorRrspIn
                .plus(yearRrspTransfersIn)
                .minus(priorDesOut.plus(yearDesignatedTransfersOut))
                .atLeastZero();

        Money line3 = box18.minus(postQualifyingContributions).atLeastZero();
        Money line9 = firstYear ? Money.ZERO : request.getPriorPostQualifyingContributions();
        Money line12 = yearDesignatedWithdrawals
                .minus(line9.plus(postQualifyingContributions))
                .atLeastZero();

        Money partA;
        Money partB;
        Money annualLimit;
        Money rrspOffsetF;
        Money nextB;
        Money nextCarryforward;

        if (!withinMpp) {
            partA = Money.ZERO;
            partB = Money.ZERO;
            annualLimit = Money.ZERO;
            rrspOffsetF = firstYear ? Money.ZERO : request.getPriorRrspTransferOffsetF();
            nextB = Money.ZERO;
            nextCarryforward = Money.ZERO;
        } else {
            Money line4 = firstYear ? Money.ZERO : request.getPriorAnnualLimitCarryoverB();
            partA = line3.plus(line4).minus(line12).atLeastZero();

            Money baseLimit = rules.annualLimit(year);
            Money carryIn = firstYear ? Money.ZERO : request.getFhsaCarryforward();
            Money line16 = baseLimit.plus(carryIn);

            if (firstYear) {
                rrspOffsetF = Money.ZERO;
            } else {
                Money priorNetRrsp = priorRrspIn.minus(priorDesOut).atLeastZero();
                Money priorF = request.getPriorRrspTransferOffsetF();
                Money priorExcessRrsp = priorNetRrsp.minus(priorF).atLeastZero();
                Money priorCap = rules.annualLimit(year.minusYears(1)).plus(request.getPriorYearCarryforward());
                rrspOffsetF = priorF.plus(priorExcessRrsp.min(priorCap));
            }
            // (b) $8,000 + D − (E − F): s. 257 floors (b)'s result, not the bracket, a term inside it (Schedule 15's
            // line 36 has no floor either), so net transfers below F add to the limit.
            Money line36 = netRrspTransfer.minus(rrspOffsetF);
            partB = line16.minus(line36).atLeastZero();
            annualLimit = partA.min(partB);

            nextB = partA.minus(annualLimit).atLeastZero();
            boolean endsThisYear = mppEnd != null && !year.isBefore(mppEnd);
            nextCarryforward = endsThisYear
                    ? Money.ZERO
                    : partB.minus(partA.plus(postQualifyingContributions))
                            .atLeastZero()
                            .min(rules.maxCarryforward());
        }

        Money priorLimits = firstYear ? Money.ZERO : request.getPriorTotalAnnualLimits();
        Money priorDeductions = firstYear ? Money.ZERO : request.getPriorTotalDeductions();
        Money line45 = annualLimit.plus(priorLimits).minus(priorDeductions).atLeastZero();
        Money line50 = rules.lifetimeLimit()
                .minus(priorDeductions)
                .minus(netRrspTransfer)
                .atLeastZero();
        Money maxDeduction = line45.min(line50);

        Money priorUnused = firstYear ? Money.ZERO : request.getUnusedContributions();
        Money availableContributions = priorUnused.plus(line3).minus(line12).atLeastZero();
        Money maxClaimable = maxDeduction.min(availableContributions);
        Money deductionClaimed = request.findDeductionClaimed()
                .map(claimed -> claimed.min(maxClaimable))
                .orElse(maxClaimable);
        Money unusedCarriedForward =
                availableContributions.minus(deductionClaimed).atLeastZero();

        return Schedule15.builder()
                .openedFirstFhsa(firstYear)
                .contributions(box18)
                .postQualifyingContributions(postQualifyingContributions)
                .partA(partA)
                .netRrspToFhsaTransferAmount(netRrspTransfer)
                .rrspTransferOffsetF(rrspOffsetF)
                .partB(partB)
                .annualFhsaLimit(annualLimit)
                .maxDeduction(maxDeduction)
                .availableContributions(availableContributions)
                .deductionClaimed(deductionClaimed)
                .unusedContributionsCarriedForward(unusedCarriedForward)
                .qualifyingWithdrawals(box20)
                .designatedWithdrawals(yearDesignatedWithdrawals)
                .priorDesignatedTransfersOut(priorDesOut)
                .designatedTransfersOut(yearDesignatedTransfersOut)
                .nextAnnualLimitCarryoverB(nextB)
                .nextFhsaCarryforward(nextCarryforward)
                .build();
    }

    private ExcessTax excessTax(
            FhsaRequest request, boolean withinMpp, boolean firstYear, @Nullable Year mppEnd, T4Fhsa t4Fhsa) {
        Year year = request.getYear();
        Money yearInflows =
                t4Fhsa.contributions().plus(t4Fhsa.rrspTransfersIn()).plus(t4Fhsa.spousalRrspTransfersIn());
        Money yearTaxableAndCessation = t4Fhsa.taxableWithdrawals().plus(t4Fhsa.cessationAmounts());
        Money yearDesignatedAmounts = t4Fhsa.designatedTransfersOut().plus(t4Fhsa.designatedWithdrawals());
        Money priorExcess = firstYear ? Money.ZERO : request.getPriorYearEndExcess();
        Money priorReParticipation = firstYear ? Money.ZERO : request.getUnusedReParticipationRoom();
        Money priorLifetimeUsed = firstYear
                ? Money.ZERO
                : request.findPriorLifetimeUsed().orElseGet(() -> {
                    Money priorNetRrsp = request.getPriorRrspTransfersIn()
                            .minus(request.getPriorDesignatedTransfersOut())
                            .atLeastZero();
                    Money priorRrspExcess = priorExcess
                            .minus(request.getPriorAnnualLimitCarryoverB())
                            .atLeastZero();
                    return request.getPriorTotalAnnualLimits()
                            .plus(priorNetRrsp.minus(priorRrspExcess).atLeastZero());
                });
        Money partRoomCarryIn = firstYear
                ? Money.ZERO
                : request.findParticipationRoomCarryforward().orElse(request.getFhsaCarryforward());

        Money d;
        if (!withinMpp) {
            d = Money.ZERO;
        } else {
            Money annualPlusCarry = rules.annualLimit(year).plus(partRoomCarryIn);
            Money lifetimeRemaining =
                    rules.lifetimeLimit().minus(priorLifetimeUsed).atLeastZero();
            d = annualPlusCarry.min(lifetimeRemaining);
        }
        Money grossRoom = d.plus(priorReParticipation);
        Money participationRoom = grossRoom.minus(priorExcess).atLeastZero();

        // Chronological transactions: inflows (contributions, RRSP transfers in) before outflows on the same day.
        var transactions = new ArrayList<Transaction>();
        request.getContributions()
                .forEach(c -> transactions.add(Transaction.builder()
                        .date(c.getDate())
                        .order(0)
                        .kind(Transaction.Kind.CONTRIBUTION)
                        .amount(c.getAmount())
                        .withdrawal(-1)
                        .build()));
        request.getTransfersFromRrsp()
                .forEach(t -> transactions.add(Transaction.builder()
                        .date(t.getDate())
                        .order(0)
                        .kind(Transaction.Kind.RRSP_TRANSFER_IN)
                        .amount(t.getAmount())
                        .withdrawal(-1)
                        .build()));
        var withdrawals = request.getWithdrawals();
        for (int i = 0; i < withdrawals.size(); i++) {
            var w = withdrawals.get(i);
            switch (w.getType()) {
                case TAXABLE, CESSATION ->
                    transactions.add(Transaction.builder()
                            .date(w.getDate())
                            .order(1)
                            .kind(Transaction.Kind.TAXABLE_OR_CESSATION)
                            .amount(w.getAmount())
                            .withdrawal(-1)
                            .build());
                case DESIGNATED_WITHDRAWAL, DESIGNATED_TRANSFER ->
                    transactions.add(Transaction.builder()
                            .date(w.getDate())
                            .order(1)
                            .kind(
                                    w.getType() == Withdrawal.Type.DESIGNATED_TRANSFER
                                            ? Transaction.Kind.DESIGNATED_TRANSFER
                                            : Transaction.Kind.DESIGNATED_WITHDRAWAL)
                            .amount(w.getAmount())
                            .withdrawal(i)
                            .build());
                case QUALIFYING, TRANSFER_TO_RRSP_OR_RRIF -> {
                    // Qualifying withdrawals and ordinary FHSA-to-RRSP/RRIF transfers do not reduce an excess.
                }
            }
        }
        transactions.sort(Comparator.comparing(Transaction::date).thenComparingInt(Transaction::order));

        var death = request.findDateOfDeath();
        var highestExcesses = new ArrayList<Money>(12);
        Money inflowsSoFar = Money.ZERO;
        Money reductionsSoFar = Money.ZERO;
        // s. 207.01(1) "designated amount" (a): the transfers in on or before a designation's day, less what was
        // designated under (a) before it: line 20 as given, then the year's accepted.
        Money transferredIn = request.getPriorRrspTransfersIn();
        Money designatedUnderA = request.getPriorDesignatedTransfersOut();
        // (b): the contributions on or before its day, less what was designated under (b) before it; the earlier
        // years' contributions not given, not bounded, but in the first year opened there were none.
        @Nullable
        Money contributed =
                firstYear ? Money.ZERO : request.findPriorContributions().orElse(null);
        Money designatedUnderB = request.getPriorDesignatedWithdrawals();
        int next = 0;
        var refused = new ArrayList<ValidationError>();

        for (Month month : Month.values()) {
            Money highest = excess(priorExcess, inflowsSoFar, grossRoom, reductionsSoFar);
            while (next < transactions.size() && transactions.get(next).date().getMonth() == month) {
                Transaction tx = transactions.get(next++);
                switch (tx.kind()) {
                    case CONTRIBUTION -> {
                        inflowsSoFar = inflowsSoFar.plus(tx.amount());
                        if (contributed != null) {
                            contributed = contributed.plus(tx.amount());
                        }
                    }
                    case RRSP_TRANSFER_IN -> {
                        inflowsSoFar = inflowsSoFar.plus(tx.amount());
                        transferredIn = transferredIn.plus(tx.amount());
                    }
                    case TAXABLE_OR_CESSATION -> reductionsSoFar = reductionsSoFar.plus(tx.amount());
                    case DESIGNATED_TRANSFER, DESIGNATED_WITHDRAWAL -> {
                        // s. 207.01(1) "designated amount": "an amount, not exceeding the excess FHSA amount of the
                        // individual", and a transfer under (a) within the transfers in, a withdrawal under (b)
                        // within the contributions, each less those designated under it before. The request's own
                        // figures bound first; where they don't refuse it, the excess worked here does. A refused one
                        // is none made: it counts in no cap.
                        Money roomUnderA = transferredIn.minus(designatedUnderA).atLeastZero();
                        Money currentExcess = excess(priorExcess, inflowsSoFar, grossRoom, reductionsSoFar);
                        String field = "withdrawals[" + tx.withdrawal() + "].amount";
                        boolean underA = tx.kind() == Transaction.Kind.DESIGNATED_TRANSFER;
                        if (underA && tx.amount().isGreaterThan(roomUnderA)) {
                            refused.add(ValidationError.of(
                                    field,
                                    "must be at most the RRSP transfers in to its day less those designated before"
                                            + " it"));
                        } else if (!underA
                                && contributed != null
                                && tx.amount()
                                        .isGreaterThan(contributed
                                                .minus(designatedUnderB)
                                                .atLeastZero())) {
                            refused.add(ValidationError.of(
                                    field,
                                    "must be at most the contributions to its day less those designated before it"));
                        } else if (tx.amount().isGreaterThan(currentExcess)) {
                            refused.add(ValidationError.of(
                                    field,
                                    "must be at most the excess FHSA amount on its day, $"
                                            + currentExcess.asWritten()));
                        } else {
                            reductionsSoFar = reductionsSoFar.plus(tx.amount());
                            if (underA) {
                                designatedUnderA = designatedUnderA.plus(tx.amount());
                            } else {
                                designatedUnderB = designatedUnderB.plus(tx.amount());
                            }
                        }
                    }
                }
                highest = highest.max(excess(priorExcess, inflowsSoFar, grossRoom, reductionsSoFar));
            }
            boolean alive =
                    death.map(dt -> month.getValue() <= dt.getMonthValue()).orElse(true);
            highestExcesses.add(alive ? highest : Money.ZERO);
        }

        if (!refused.isEmpty()) {
            throw new InvalidRequestException(refused);
        }

        // RC728 Part A line 1 / Schedule A Section 3 line 13: sum of the 12 monthly taxes.
        var excessTax = MonthlyExcessTax.of(
                highestExcesses, rules.overContributionTaxPerMonthRate(), MonthlyExcessTax.YearTax.MONTHS_ADDED);
        var months = new ArrayList<MonthExcess>(12);
        for (int i = 0; i < excessTax.excess().size(); i++) {
            months.add(MonthExcess.builder()
                    .month(Month.of(i + 1))
                    .highestExcess(excessTax.excess().get(i))
                    .tax(excessTax.tax().get(i))
                    .build());
        }
        Money totalTax = excessTax.yearTax();
        Money yearEndExcess = excess(priorExcess, inflowsSoFar, grossRoom, reductionsSoFar);

        // Unused participation room at year end (RC728 Schedule A Section 2 Column G, floored at 0)
        Money unusedRoom = grossRoom
                .plus(reductionsSoFar)
                .minus(priorExcess.plus(inflowsSoFar))
                .atLeastZero();

        // Next year's participation room carryforward (RC728 Schedule A Step 3b lines 27-41; s. 207.01(1) "excess FHSA
        // amount" A + B + C − D − E − F includes priorExcess A)
        Money amountABeforeDesignations =
                priorExcess.plus(yearInflows).minus(grossRoom).atLeastZero();
        Money excessAfterDesignations =
                amountABeforeDesignations.minus(yearDesignatedAmounts).atLeastZero();
        Money excessReducingTaxable = excessAfterDesignations.min(yearTaxableAndCessation);
        boolean endsThisYear = mppEnd != null && !year.isBefore(mppEnd);
        Money nextPartRoomCarryforward = !withinMpp || endsThisYear
                ? Money.ZERO
                : rules.annualLimit(year)
                        .plus(partRoomCarryIn)
                        .plus(yearDesignatedAmounts)
                        .plus(excessReducingTaxable)
                        .minus(priorExcess)
                        .minus(yearInflows)
                        .atLeastZero()
                        .min(rules.maxCarryforward());

        // Next year's unused re-participation room (RC728 Schedule A Step 2)
        Money newReParticipation =
                yearTaxableAndCessation.minus(excessReducingTaxable).atLeastZero();
        Money reParticipationUsedThisYear =
                priorExcess.plus(yearInflows).minus(d).atLeastZero().min(priorReParticipation);
        Money nextUnusedReParticipation = priorReParticipation
                .minus(reParticipationUsedThisYear)
                .plus(newReParticipation)
                .atLeastZero();

        // Next year's G (s. 207.01(1) "excess FHSA amount" D(ii); RC728 Schedule A Step 4b lines 45-53): prior G plus
        // the portion of prior excess and this year's inflows absorbed by deductible room d, capped at d so
        // over-contributions, RRSP over-transfers, designated amounts, excess-reducing taxable withdrawals and
        // re-participation room do not exhaust the $40,000 lifetime limit.
        Money nextLifetimeUsed =
                priorLifetimeUsed.plus(priorExcess.plus(yearInflows).min(d)).min(rules.lifetimeLimit());

        return ExcessTax.builder()
                .participationRoom(participationRoom)
                .months(months)
                .tax(totalTax)
                .yearEndExcess(yearEndExcess)
                .unusedParticipationRoom(unusedRoom)
                .nextParticipationRoomCarryforward(nextPartRoomCarryforward)
                .nextUnusedReParticipationRoom(nextUnusedReParticipation)
                .nextLifetimeUsed(nextLifetimeUsed)
                .build();
    }

    private static Money excess(Money priorExcess, Money inflows, Money participationRoom, Money reductions) {
        return priorExcess
                .plus(inflows)
                .minus(participationRoom)
                .minus(reductions)
                .atLeastZero();
    }

    private static Money sumWithdrawals(FhsaRequest request, Withdrawal.Type type) {
        return request.getWithdrawals().stream()
                .filter(w -> w.getType() == type)
                .map(Withdrawal::getAmount)
                .reduce(Money.ZERO, Money::plus);
    }

    /** withdrawal: a designation's index in the request's withdrawals, for its refusal; -1 for anything else. */
    @Builder
    private record Transaction(LocalDate date, int order, Kind kind, Money amount, int withdrawal) {

        Transaction {
            requireNonNull(date);
            requireNonNull(kind);
            requireNonNull(amount);
        }

        enum Kind {
            CONTRIBUTION,
            RRSP_TRANSFER_IN,
            TAXABLE_OR_CESSATION,
            DESIGNATED_TRANSFER,
            DESIGNATED_WITHDRAWAL
        }
    }
}
