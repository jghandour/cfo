package com.jagsits.financial.planning.household.projector;

import static com.jagsits.financial.common.Maps.getRequired;
import static java.util.Collections.unmodifiableMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.MedicalExpenseKind;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.BusinessId;
import com.jagsits.financial.common.id.IncomeId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.benefit.oas.GisRequest;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.T1Step6;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import com.jagsits.financial.planning.common.GiftCarryBack;
import com.jagsits.financial.planning.common.LossCarryBack;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.household.business.BusinessEnd;
import com.jagsits.financial.planning.person.Person;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Month;
import java.time.Year;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

@RequiredArgsConstructor
final class TaxAtYearEnd implements YearStep {

    private final YearEndTax tax;
    private final RrspRoomBook rrsp;
    private final IncomeFills fills;
    private final TaxSettlement settlement;
    private final OasRules oasRules;
    private final List<EmploymentEnd> employmentEnds;
    private final List<BusinessEnd> businessEnds;
    private final Map<Year, Map<PersonId, Map<BusinessId, Money>>> businessNetIncome;
    private final IncomeTies ties = new IncomeTies();

    /**
     * @param liability the household's, less what its losses carried back gave back
     * @param deemedInterest by person: interest deemed by the corporate attribution rule (in taxableIncome)
     * @param balances by person: the year's balance with CRA (negative: owed to them), a final return's at a death: tax
     *     less withheld and instalments, less what losses carried back gave back, plus what reworking earlier years
     *     added
     * @param step6 by person: the return's Step 6 (what was withheld, overpaid and paid by instalments)
     * @param workersBenefitAdvanceAfterPlan in the last year, the next January's workers benefit advances, on line 41500
     *     but paid after the plan: the balances net them
     * @param workersBenefitAdvances by person: the year's advances as their RC210 splits them, line 41500's base
     * @param reassessedPayOverpayments what reassessing last year's returns for their T4s amended this year refunds of
     *     their line 45000 (EI Act s. 96(4), (5)), with the year's balance as the year's own overpayments are
     */
    @Builder(toBuilder = true)
    record Result(
            Money liability,
            Money reassessed,
            Money reassessedPayOverpayments,
            Map<PersonId, ReturnAmounts> taxableIncome,
            Map<PersonId, Money> deemedInterest,
            Map<PersonId, LossCarryBack> lossCarryBacks,
            Map<PersonId, Money> balances,
            Map<PersonId, T1Step6> step6,
            Money workersBenefitAdvanceAfterPlan,
            Map<PersonId, WorkersBenefitAdvancesPaid> workersBenefitAdvances) {

        // Each record copies its maps the same way.
        @SuppressWarnings("DuplicatedCode")
        Result {
            requireNonNull(liability);
            requireNonNull(reassessed);
            requireNonNull(reassessedPayOverpayments);
            taxableIncome = unmodifiableMap(new LinkedHashMap<>(taxableIncome));
            deemedInterest = unmodifiableMap(new LinkedHashMap<>(deemedInterest));
            lossCarryBacks = unmodifiableMap(new LinkedHashMap<>(lossCarryBacks));
            balances = unmodifiableMap(new LinkedHashMap<>(balances));
            step6 = unmodifiableMap(new LinkedHashMap<>(step6));
            requireNonNull(workersBenefitAdvanceAfterPlan);
            workersBenefitAdvances = unmodifiableMap(new LinkedHashMap<>(workersBenefitAdvances));
        }
    }

    @Builder
    private record MedicalKey(PersonId patientId, PersonId payerId, MedicalExpenseKind kind) {}

    /**
     * Splits a payment from {@code ledger} on {@code day} equally among its holders (largest remainder at the cent in
     * {@code holderShares().keySet()} order, docs/model/conventions.md, Splitting an amount at the cent): a deceased co-holder's share goes to their surviving partner,
     * and for medical expenses from a sole account in the year of death (s. 118.2(1) B(d)), to the deceased holder.
     */
    private static Map<PersonId, Money> splitByPayer(
            Year year,
            HouseholdLedger ledger,
            LocalDate day,
            Money amount,
            boolean keepDeceasedInYear,
            LifeEvents events) {
        var holders = ledger.account().holderShares().keySet();
        var weights = new LinkedHashMap<PersonId, BigDecimal>();
        for (var h : holders) {
            PersonId payer;
            if (diedBefore(events, h, day)) {
                payer = events.findPartner(h)
                        .filter(s -> !diedBefore(events, s, day))
                        .orElse(keepDeceasedInYear && events.isAlive(h, year) ? h : null);
            } else {
                payer = events.isAlive(h, year) ? h : null;
            }
            if (payer != null) {
                weights.merge(payer, BigDecimal.ONE, BigDecimal::add);
            }
        }
        return weights.isEmpty() ? Map.of() : amount.sharedAmong(weights);
    }

    /**
     * Per-patient medical expenses (ITA s. 118.2), attributed by payer using {@link #splitByPayer}.
     */
    private static Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> medicalByPatient(
            Year year, List<BookedFlows.MedicalPayment> payments, YearBooks books, LifeEvents events) {
        if (payments.isEmpty()) {
            return Map.of();
        }
        var totals = new LinkedHashMap<MedicalKey, Money>();
        var careTotals = new LinkedHashMap<MedicalKey, Money>();
        for (var p : payments) {
            splitByPayer(year, books.ledger(p.fromAccountId()), p.date(), p.amount(), true, events)
                    .forEach((payer, share) -> {
                        if (!share.isPositive()) {
                            return;
                        }
                        var key = MedicalKey.builder()
                                .patientId(p.forPersonId())
                                .payerId(payer)
                                .kind(p.kind())
                                .build();
                        totals.merge(key, share, Money::plus);
                        if (p.kind() == MedicalExpenseKind.OTHER && p.careOrSupervision()) {
                            careTotals.merge(key, share, Money::plus);
                        }
                    });
        }
        var byPatient = new LinkedHashMap<PersonId, List<PersonalTaxRequest.MedicalExpense>>();
        totals.forEach((key, amount) -> byPatient
                .computeIfAbsent(key.patientId(), _ -> new ArrayList<>())
                .add(PersonalTaxRequest.MedicalExpense.builder()
                        .payerId(key.payerId())
                        .amount(amount)
                        .kind(key.kind())
                        .careOrSupervision(careTotals.getOrDefault(key, Money.ZERO))
                        .build()));
        var out = new LinkedHashMap<PersonId, List<PersonalTaxRequest.MedicalExpense>>();
        byPatient.forEach((patient, list) -> out.put(patient, List.copyOf(list)));
        return Map.copyOf(out);
    }

    /**
     * Per-payer child care payments by eligible child (T778 Part A, ITA s. 63(1)(b)), attributed by payer using
     * {@link #splitByPayer}.
     */
    private static Map<PersonId, List<PersonalTaxRequest.ChildCarePayment>> childCarePayments(
            Year year, List<BookedFlows.ChildCarePayment> payments, YearBooks books, LifeEvents events) {
        if (payments.isEmpty()) {
            return Map.of();
        }
        var totals = new LinkedHashMap<PersonId, Map<PersonId, Money>>();
        for (var p : payments) {
            splitByPayer(year, books.ledger(p.fromAccountId()), p.date(), p.amount(), false, events)
                    .forEach((payer, share) -> {
                        if (share.isPositive()) {
                            totals.computeIfAbsent(payer, _ -> new LinkedHashMap<>())
                                    .merge(p.dependantId(), share, Money::plus);
                        }
                    });
        }
        var out = new LinkedHashMap<PersonId, List<PersonalTaxRequest.ChildCarePayment>>();
        totals.forEach((payer, byChild) -> {
            var list = new ArrayList<PersonalTaxRequest.ChildCarePayment>(byChild.size());
            byChild.forEach((childId, amount) -> list.add(PersonalTaxRequest.ChildCarePayment.builder()
                    .dependantId(childId)
                    .amount(amount)
                    .build()));
            out.put(payer, List.copyOf(list));
        });
        return Map.copyOf(out);
    }

    private static boolean diedBefore(LifeEvents events, PersonId id, LocalDate day) {
        return events.findDeath(id).filter(d -> d.isBefore(day)).isPresent();
    }

    @Override
    public void run(YearContext context, YearBooks books, LocalDate yearEnd) {
        Year year = context.year();
        var booked = books.booked();
        var income = books.income();
        var room = books.room();
        // Last year's losses again with January's trades in, before this year's tax reads what they carry in.
        var reassessed = books.reworkSuperficialLosses(year.minusYears(1));
        var reassessedOwed = new LinkedHashMap<>(reassessed.owed());
        // Last year's T4s amended by this year's pays, recovering the EI premiums they didn't deduct: reassessed now.
        var amended = tax.reworkAmendedSlips(year.minusYears(1));
        amended.owed().forEach((id, owed) -> reassessedOwed.merge(id, owed, Money::plus));
        TaxSettlement.creditedOnTheDeathsReturn(context, books)
                .forEach((id, credit) -> reassessedOwed.merge(id, credit, Money::plus));
        tax.paid(
                year,
                medicalByPatient(year, booked.medicalPayments(), books, context.events()),
                booked.donations(),
                booked.donorGifts(),
                booked.unnamedGifts());
        tax.childCarePaid(year, childCarePayments(year, booked.childCarePayments(), books, context.events()));
        // The year's advances, set by the years before, on its returns from the start (s. 120.4(3)'s B) and line 41500.
        var advances = TaxSettlement.rawAdvances(context, books);
        tax.workersBenefitAdvancesPaid(year, advances);
        room.prepareRrsp();
        room.prepareFhsa();
        books.syncDependantIncome();
        income.chooseRrspDeductions(tax);
        fills.run(
                context,
                books,
                trial -> tax.taxableIncomes(year, income.of(trial).byPerson()),
                yearEnd);
        // Again with what a fill deposited into an RRSP: a contribution of the year like any other.
        room.prepareRrsp();
        room.prepareFhsa();
        room.settleRrspExcessTax(books, context.events(), yearEnd);
        room.settleFhsaExcessTax(books, yearEnd);
        books.syncDependantIncome();
        income.chooseRrspDeductions(tax);
        if (ties.run(context, books, tax, yearEnd)) {
            // A dollar more income can move the deduction that leaves the least tax.
            books.syncDependantIncome();
            income.chooseRrspDeductions(tax);
        }
        // The year's draws and fills in, what the trusts pay on of them is their T3s' to the cent before the tax reads
        // it.
        books.trustsPayOut(yearEnd);
        // In the last year what reworking an earlier year added is paid before the year's own balance is worked out:
        // the draws that pay it are the final return's income too.
        boolean lastYear = year.equals(context.timeline().getLastYear());
        if (lastYear) {
            books.settle(reassessedOwed, yearEnd, tax.tablesUsed(year));
        }
        var settledTax =
                settlement.run(context, books, tax, () -> income.filed().byPerson(), yearEnd);
        var liability = settledTax.liability();
        // The year's draws all in, what's booked of the trusts' payouts is their T3s'.
        books.checkTrustsPaid(yearEnd);
        books.recordDesignations(yearEnd);
        var incomes = income.filed();
        income.commit(incomes);
        var taxableIncome = incomes.byPerson();
        tax.fhsaToEstate(books.report().getDeaths().fhsaToEstate());
        var carryBacks = tax.commit(year, taxableIncome);
        var giftCarryBacks = tax.giftCarryBacks(year);
        var refiled = tax.refiled(year);
        var refunds = new LinkedHashMap<PersonId, Money>();
        carryBacks.forEach((id, carried) -> refunds.put(id, carried.refund().negate()));
        giftCarryBacks.forEach(
                (id, carried) -> refunds.merge(id, carried.refund().negate(), Money::plus));
        refiled.forEach((id, change) -> refunds.merge(id, change, Money::plus));
        // What the year's losses and a final return's gifts carried back give back comes with its balance, as does
        // what reworking an earlier year added.
        books.settle(refunds, yearEnd, tax.tablesUsed(year));
        if (!lastYear) {
            books.settle(reassessedOwed, yearEnd, tax.tablesUsed(year));
        }
        var netIncomes = tax.netIncomes(year, taxableIncome);
        var unusedCredits = tax.unusedDividendTaxCredits(year, taxableIncome);
        var received = booked.income();
        var people = context.timeline().people();
        boolean read = supplementsMayReadTheYear(year, people);
        var baseYearIncomes = books.baseYearIncomes();
        if (read) {
            baseYearIncomes.keepReturns(year, taxableIncome);
        }
        var gisIncomes = new LinkedHashMap<PersonId, GisRequest.BaseYearReturn>();
        people.forEach(p -> {
            var id = p.getId();
            var filed = AsFiled.builder()
                    .netIncome(getRequired(netIncomes, id))
                    .unusedDividendTaxCredit(getRequired(unusedCredits, id))
                    .build();
            gisIncomes.put(
                    id,
                    gisIncome(
                            year,
                            id,
                            received,
                            filed,
                            read ? withoutEmploymentBusinessOrPension(year, id, taxableIncome, filed) : filed));
            if (read && estimable(books).mayEstimate(id, year)) {
                books.person(id)
                        .recordWithoutPension(
                                year,
                                withoutPension(
                                        year,
                                        id,
                                        taxableIncome,
                                        filed,
                                        books.person(id)
                                                .findScheduledIncome(year)
                                                .orElse(null)));
            }
        });
        books.recordResidenceCosts();
        var adjustedIncomes = tax.adjustedIncomes(year, taxableIncome);
        var allReturnAmounts = new LinkedHashMap<>(taxableIncome);
        allReturnAmounts.putAll(income.dependantAccountIncome());
        rrsp.commit(room.trackedPeople(), allReturnAmounts);
        Money refunded = carryBacks.values().stream()
                .map(LossCarryBack::refund)
                .collect(Money.summing())
                .plus(giftCarryBacks.values().stream()
                        .map(GiftCarryBack::refund)
                        .collect(Money.summing()))
                .minus(Money.sum(refiled.values()));
        var benefits = tax.workersBenefits(year, taxableIncome);
        var deemed = tax.paymentsDeemed(year, taxableIncome);
        var supplements = tax.workersBenefitDisabilitySupplements(year, taxableIncome);
        people.forEach(p -> {
            var id = p.getId();
            baseYearIncomes.filed(
                    year,
                    id,
                    AssessedIncome.builder()
                            .netIncome(getRequired(netIncomes, id))
                            .adjustedIncome(getRequired(adjustedIncomes, id))
                            .workersBenefit(getRequired(benefits, id))
                            .workersBenefitDisabilitySupplement(getRequired(supplements, id))
                            .gisIncome(getRequired(gisIncomes, id))
                            .build());
        });
        var balances = new LinkedHashMap<PersonId, Money>();
        var step6 = new LinkedHashMap<PersonId, T1Step6>();
        var afterPlan = new LinkedHashMap<PersonId, Money>();
        people.forEach(p -> {
            var id = p.getId();
            Money carriedBack = Optional.ofNullable(carryBacks.get(id))
                    .map(LossCarryBack::refund)
                    .orElse(Money.ZERO)
                    .plus(Optional.ofNullable(giftCarryBacks.get(id))
                            .map(GiftCarryBack::refund)
                            .orElse(Money.ZERO))
                    .minus(refiled.getOrDefault(id, Money.ZERO));
            var returned = TaxSettlement.step6(context, books, id, getRequired(liability, id), getRequired(deemed, id));
            step6.put(id, returned);
            Money advanceAfterPlan = TaxSettlement.advanceAfterPlan(context, books, id);
            afterPlan.put(id, advanceAfterPlan);
            balances.put(
                    id,
                    returned.balance()
                            .minus(advanceAfterPlan)
                            .minus(carriedBack)
                            .plus(reassessedOwed.getOrDefault(id, Money.ZERO)));
        });
        books.report()
                .tax(Result.builder()
                        .liability(Money.sum(liability.values())
                                .plus(settledTax.dependantsLiability())
                                .minus(refunded))
                        .reassessed(reassessed.totalTax().plus(amended.totalTax()))
                        .reassessedPayOverpayments(
                                Money.sum(amended.eiOverpayment().values()))
                        .taxableIncome(taxableIncome)
                        .deemedInterest(incomes.deemedInterest())
                        .lossCarryBacks(carryBacks)
                        .balances(balances)
                        .step6(step6)
                        .workersBenefitAdvanceAfterPlan(Money.sum(afterPlan.values()))
                        .workersBenefitAdvances(advances)
                        .build());
    }

    /**
     * The year's return as the GIS reads it (OAS Act s. 2 "income"; s. 14(2)(c)'s pension income, OAS Regulations s.
     * 14): the GIS calculator works the income out.
     */
    private GisRequest.BaseYearReturn gisIncome(
            Year year, PersonId id, YearIncome received, AsFiled filed, AsFiled withoutEmploymentBusinessOrPension) {
        return GisRequest.BaseYearReturn.builder()
                .netIncome(filed.netIncome())
                .netIncomeWithoutEmploymentBusinessOrPension(withoutEmploymentBusinessOrPension.netIncome())
                .oasPension(received.oas(id))
                .netFederalSupplements(received.get(id, TaxCharacter.NET_FEDERAL_SUPPLEMENTS))
                .unusedDividendTaxCredit(filed.unusedDividendTaxCredit())
                .unusedDividendTaxCreditWithoutEmploymentBusinessOrPension(
                        withoutEmploymentBusinessOrPension.unusedDividendTaxCredit())
                .employmentIncome(received.employment(id))
                .eiPremiums(received.deducted(id, TaxCharacter.EI_PREMIUM))
                .cppContributions(received.deducted(id, TaxCharacter.CPP_CONTRIBUTION))
                .enhancedCppContributions(received.deducted(id, TaxCharacter.CPP_ENHANCED_CONTRIBUTION))
                .selfEmploymentIncome(tax.selfEmploymentIncome(year, id))
                .selfEmployedCppContributions(tax.selfEmployedCppPayable(year, id))
                .pensionIncome(EstimatedIncomes.PENSION_INCOME.stream()
                        .map(character -> received.get(id, character))
                        .collect(Money.summing()))
                .build();
    }

    /**
     * The return had the person's year no employment and no pension income (OAS Act s. 14(2)(c)): the household's
     * returns again with theirs without its employment income, CPP benefits and U.S. social security benefits (OAS
     * Regulations s. 14's pension income in the plan, (e) and (f)) and the contributions and premiums on that employment, so its deductions (the OAS recovery's, line
     * 23500) and the dividend tax credit it leaves unused (s. 2 "income" (d)) are as they'd be then; the couple's pension
     * split the one they elected (T1032), which the provision doesn't undo. Without either income, the return as filed.
     */
    private AsFiled withoutEmploymentBusinessOrPension(
            Year year, PersonId id, Map<PersonId, ReturnAmounts> returns, AsFiled filed) {
        return withoutEmploymentBusinessOrPension(tax, year, id, returns, filed);
    }

    /** {@link #withoutEmploymentBusinessOrPension(Year, PersonId, Map, AsFiled)} on the returns given. */
    static AsFiled withoutEmploymentBusinessOrPension(
            YearEndTax tax, Year year, PersonId id, Map<PersonId, ReturnAmounts> returns, AsFiled filed) {
        var own = getRequired(returns, id);
        if (own.lines().employmentIncome().isZero()
                && own.lines().cppBenefits().isZero()
                && own.usSocialSecurityBenefits().isZero()
                && !tax.hasBusinesses(year, id)) {
            return filed;
        }
        var without = own.withoutUsSocialSecurity();
        var asThough = tax.asThough(
                year,
                returns,
                id,
                without.toBuilder()
                        .lines(without.lines().toBuilder()
                                .employmentIncome(Money.ZERO)
                                .cppBenefits(Money.ZERO)
                                .build())
                        .cppDisabilityBenefits(Money.ZERO)
                        .baseCppContributions(Money.ZERO)
                        .enhancedCppContributions(Money.ZERO)
                        .eiPremiums(Money.ZERO)
                        .withoutBusinesses(true)
                        .build());
        return AsFiled.builder()
                .netIncome(asThough.netIncome())
                .unusedDividendTaxCredit(asThough.unusedDividendTaxCredit())
                .build();
    }

    /**
     * Whether a GIS or an Allowance may read the year as its base calendar year: only for the payment period from the
     * next July (OAS Act s. 2 "base calendar year"), and only for someone of the plan's household of the Allowances'
     * age by that period's end, the earliest any of them is paid (s. 19(1)(b), 21(1)(a): from 60; the GIS needs the
     * pension, later). A statement of estimated income (s. 14(2) to (6)) reads its base year's return only in that
     * period, for its filer or the filer's spouse, both in the household, so no year this skips is read.
     */
    private boolean supplementsMayReadTheYear(Year year, List<? extends Person> people) {
        YearMonth periodEnd = year.plusYears(2).atMonth(Month.JUNE);
        return people.stream()
                .anyMatch(p -> !oasRules.allowanceFrom(p.getBirthDate()).isAfter(periodEnd));
    }

    /** The events a statement of estimated income may be filed for, as the year's scheduled incomes show them. */
    private EstimatedIncomes estimable(YearBooks books) {
        return new EstimatedIncomes(
                employmentEnds,
                businessEnds,
                businessNetIncome,
                tax::selfEmployedCppPayable,
                (person, year) -> books.person(person).findScheduledIncome(year),
                (_, _) -> Optional.empty(),
                (_, _) -> Optional.empty(),
                (_, _, _) -> Optional.empty());
    }

    /**
     * The person's return of a year that has run worked again by the personal tax calculator with the household's, as
     * though the year had no employment income but {@code pay} (the employee's EI premiums and CPP contributions on it
     * with it) and none of the benefits a province's statement of estimated income counts as received (the OAS pension,
     * the net federal supplements, CPP benefits, U.S. social security benefits): its net income, line 23500's recovery and the enhanced CPP's
     * deduction (ITA s. 60(e.1)) among its deductions as they'd be then, a loss set against that pay (s. 3(d)), and the
     * dividend tax credit it leaves unused.
     */
    static AsFiled withPay(
            YearEndTax tax, Year year, Map<PersonId, ReturnAmounts> returns, PersonId id, EstimatedIncomes.Pay pay) {
        var own = getRequired(returns, id).withoutUsSocialSecurity();
        var asThough = tax.asThough(
                year,
                returns,
                id,
                own.toBuilder()
                        .lines(own.lines().toBuilder()
                                .employmentIncome(pay.gross())
                                .cppBenefits(Money.ZERO)
                                .oasPension(Money.ZERO)
                                .netFederalSupplements(Money.ZERO)
                                .build())
                        .cppDisabilityBenefits(Money.ZERO)
                        .baseCppContributions(pay.cppContributions())
                        .enhancedCppContributions(pay.enhancedCppContributions())
                        .eiPremiums(pay.eiPremiums())
                        .build());
        return AsFiled.builder()
                .netIncome(asThough.netIncome())
                .unusedDividendTaxCredit(asThough.unusedDividendTaxCredit())
                .build();
    }

    /**
     * The return had the person's year none of the benefits a province's statement of estimated income may count as
     * received in its part (the OAS pension, the GIS and the Allowances, line 23500's recovery of them with them, CPP
     * benefits and U.S. social security benefits) and, for each salary of theirs that ended in it, none from that salary (a province's statement may
     * ask the year "as though ... no income from that office or employment ... and no" such income): the household's
     * returns again with theirs so, each salary that goes on in it, so a year's loss from property or business is set
     * against that salary, and against nothing it leaves out, before income stops at nil (ITA s. 3(c), (d), (f)). OAS
     * Act s. 14(2)(c) asks the year "as though ... no income from any office or employment ... and no pension income"
     * ({@link #withoutEmploymentBusinessOrPension}). Worked only for a year such a statement may estimate.
     */
    private WithoutPension withoutPension(
            Year year,
            PersonId id,
            Map<PersonId, ReturnAmounts> returns,
            AsFiled filed,
            EstimatedIncomes.@Nullable ScheduledIncome scheduled) {
        var own = getRequired(returns, id);
        var lines = own.lines();
        var kept = lines.cppBenefits().isZero()
                        && own.usSocialSecurityBenefits().isZero()
                        && lines.oasPension().isZero()
                        && lines.netFederalSupplements().isZero()
                ? filed
                : asThough(year, returns, id, own, EstimatedIncomes.Pay.NONE);
        var withoutSalary = new LinkedHashMap<IncomeId, AsFiled>();
        for (var end : employmentEnds) {
            if (!end.personId().equals(id) || !Year.from(end.lastDay()).equals(year)) {
                continue;
            }
            Optional.ofNullable(scheduled)
                    .flatMap(s -> s.findPay(end.incomeId()))
                    .ifPresent(pay -> withoutSalary.put(end.incomeId(), asThough(year, returns, id, own, pay)));
        }
        return WithoutPension.builder()
                .keepingEmployment(kept)
                .withoutSalary(withoutSalary)
                .build();
    }

    /**
     * The return again without CPP benefits, U.S. social security benefits, the OAS pension and the net federal
     * supplements, and without the pay
     * given, its contributions and premiums.
     */
    private AsFiled asThough(
            Year year,
            Map<PersonId, ReturnAmounts> returns,
            PersonId id,
            ReturnAmounts filed,
            EstimatedIncomes.Pay pay) {
        var own = filed.withoutUsSocialSecurity();
        var asThough = tax.asThough(
                year,
                returns,
                id,
                own.toBuilder()
                        .lines(own.lines().toBuilder()
                                .employmentIncome(own.lines().employmentIncome().minus(pay.gross()))
                                .cppBenefits(Money.ZERO)
                                .oasPension(Money.ZERO)
                                .netFederalSupplements(Money.ZERO)
                                .build())
                        .cppDisabilityBenefits(Money.ZERO)
                        .baseCppContributions(own.baseCppContributions().minus(pay.cppContributions()))
                        .enhancedCppContributions(own.enhancedCppContributions().minus(pay.enhancedCppContributions()))
                        .eiPremiums(own.eiPremiums().minus(pay.eiPremiums()))
                        .build());
        return AsFiled.builder()
                .netIncome(asThough.netIncome())
                .unusedDividendTaxCredit(asThough.unusedDividendTaxCredit())
                .build();
    }

    /**
     * A year's returns as though without the OAS pension, the supplements, CPP benefits and U.S. social security
     * benefits: keeping every salary, and
     * without each salary that ended in the year.
     */
    @Builder(toBuilder = true)
    record WithoutPension(AsFiled keepingEmployment, Map<IncomeId, AsFiled> withoutSalary) {
        WithoutPension {
            requireNonNull(keepingEmployment);
            withoutSalary = Map.copyOf(withoutSalary);
        }

        /** Without the salary where it ended in the year; else every salary kept. */
        AsFiled without(@Nullable IncomeId salary) {
            var ended = salary == null ? null : withoutSalary.get(salary);
            return ended == null ? keepingEmployment : ended;
        }
    }

    /** A return's net income (line 23600) and the federal dividend tax credit it leaves unused. */
    @Builder(toBuilder = true)
    record AsFiled(Money netIncome, Money unusedDividendTaxCredit) {
        AsFiled {
            requireNonNull(netIncome);
            requireNonNull(unusedDividendTaxCredit);
        }
    }
}
