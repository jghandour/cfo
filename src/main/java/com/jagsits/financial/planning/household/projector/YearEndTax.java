package com.jagsits.financial.planning.household.projector;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.tax.InstalmentReminder;
import com.jagsits.financial.personal.tax.PaymentsDeemed;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.personal.tax.SplitDividends;
import com.jagsits.financial.personal.tax.WorkersBenefitAdvancesPaid;
import com.jagsits.financial.planning.common.GiftCarryBack;
import com.jagsits.financial.planning.common.LossCarryBack;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/** The household's tax at a year's end. Each answer by person holds everyone in the income it's given. */
public interface YearEndTax {

    Map<PersonId, Money> byPerson(Year year, Map<PersonId, ReturnAmounts> incomeByPerson);

    /**
     * Each person's next year's instalment reminder, from the year's return as the personal tax calculator has it.
     *
     * @param incomeTaxDeducted   each person's line 43700
     * @param netTaxOwingLastYear each person's net tax owing of the year before
     * @param deaths each person's death ({@code LocalDate.MAX}: none)
     */
    Map<PersonId, InstalmentReminder> instalmentReminders(
            Year year,
            Map<PersonId, ReturnAmounts> incomeByPerson,
            Map<PersonId, Money> incomeTaxDeducted,
            Map<PersonId, Money> netTaxOwingLastYear,
            Map<PersonId, LocalDate> deaths);

    Map<PersonId, Money> taxableIncomes(Year year, Map<PersonId, ReturnAmounts> incomeByPerson);

    /** T1 line 23600. */
    Map<PersonId, Money> netIncomes(Year year, Map<PersonId, ReturnAmounts> incomeByPerson);

    /**
     * Net income as if nothing were deductible under ITA s. 20(1)(ww), split income in it: each person's part of the
     * sales tax credits' adjusted income (s. 122.5(1)).
     */
    Map<PersonId, Money> adjustedIncomes(Year year, Map<PersonId, ReturnAmounts> incomeByPerson);

    /**
     * T1 line 45300: the Canada workers benefit each return deems paid at the end of the year (ITA s. 122.7(2), (3)), off
     * its balance.
     */
    Map<PersonId, Money> workersBenefits(Year year, Map<PersonId, ReturnAmounts> incomeByPerson);

    /** Of each return's Canada workers benefit, the disability supplement (ITA s. 122.7(3), Schedule 6 line 40). */
    Map<PersonId, Money> workersBenefitDisabilitySupplements(Year year, Map<PersonId, ReturnAmounts> incomeByPerson);

    /**
     * T1 lines 45300, 45200 and 47900: what each return deems paid on account of its tax at the end of the year (the
     * Canada workers benefit, the refundable medical expense supplement, the province's refundable credits), off its
     * balance.
     */
    Map<PersonId, PaymentsDeemed> paymentsDeemed(Year year, Map<PersonId, ReturnAmounts> incomeByPerson);

    /** The federal dividend tax credit (s. 121) beyond the tax otherwise payable: what the return couldn't use. */
    Map<PersonId, Money> unusedDividendTaxCredits(Year year, Map<PersonId, ReturnAmounts> incomeByPerson);

    /**
     * The person's net income (line 23600) and unused dividend tax credit on the household's returns worked again with
     * theirs {@code asThough}, from one run, the couple's pension split the one elected on {@code filed}'s returns.
     */
    NetIncomeAndCredit asThough(Year year, Map<PersonId, ReturnAmounts> filed, PersonId id, ReturnAmounts asThough);

    @Builder(toBuilder = true)
    record NetIncomeAndCredit(Money netIncome, Money unusedDividendTaxCredit) {
        public NetIncomeAndCredit {
            requireNonNull(netIncome);
            requireNonNull(unusedDividendTaxCredit);
        }
    }

    TablesUsed tablesUsed(Year year);

    /** Split income (TOSI) the year adds as it's drawn, in its tax from then on. */
    void addSplit(Year year, PersonId personId, SplitDividends split);

    /**
     * The year's Canada workers benefit advances, each one's RC210 boxes (s. 117(2.1)(b)), on their returns from then
     * on: s. 120.4(3)'s B in s. 126(7)'s base reads them.
     */
    void workersBenefitAdvancesPaid(Year year, Map<PersonId, WorkersBenefitAdvancesPaid> advances);

    /** Adds other income (such as an RESP EAP) to a dependant's return for {@code year}. */
    default void addDependantOtherIncome(Year year, PersonId dependantId, Money amount) {}

    /** Sets what the run booked for dependants in {@code year} (corporate dividends and closing capital gains). */
    default void setDependantBookedIncome(Year year, Map<PersonId, DependantBookedIncome> income) {}

    /** Each filing dependant's tax payable and deemed payments for {@code year}; empty when none filed. */
    default Map<PersonId, DependantTax> dependantTaxes(Year year) {
        return Map.of();
    }

    /** Net income (T1 line 23600) of {@code dependantId} in {@code year}, or zero when none was filed. */
    default Money dependantNetIncome(Year year, PersonId dependantId) {
        return Money.ZERO;
    }

    /**
     * Reworks {@code year}'s dependants' returns when funding dividends are retyped after the year closed, returning
     * what the reassessment changes of their tax and deemed payments.
     */
    default Reassessment reworkDependantIncome(Year year, Map<PersonId, DependantBookedIncome> income) {
        return Reassessment.NONE;
    }

    /**
     * The year's medical expenses (by patient) and gifts, for the credits on them.
     *
     * @param medicalByPatient each patient's medical expenses (with payer, kind, and care/supervision amount)
     * @param donations        the year's gifts made, all of them
     * @param donorGifts       of them, those a person is named the donor of, by the day given
     * @param unnamedGifts     of them, those naming no donor, by the day given
     */
    void paid(
            Year year,
            Map<PersonId, List<PersonalTaxRequest.MedicalExpense>> medicalByPatient,
            Money donations,
            Map<PersonId, Map<LocalDate, Money>> donorGifts,
            Map<LocalDate, Money> unnamedGifts);

    /**
     * The year's child care expenses by payer and eligible child (T778 Part A, ITA s. 63(1)(b)).
     */
    void childCarePaid(Year year, Map<PersonId, List<PersonalTaxRequest.ChildCarePayment>> payments);

    /**
     * Records FHSA balances distributed to each deceased taxpayer's estate (ITA s. 146.6(14)) before the year's tax is
     * committed, so lost-will-gift sizing on the estate's first T3 includes that income.
     */
    default void fhsaToEstate(Map<PersonId, Money> amounts) {}

    /**
     * What its tax leaves for later years (donations not yet claimed). Years come in order. Returns each person's
     * losses of the year carried back to the three before and the tax they give back, for those who carried any.
     */
    Map<PersonId, LossCarryBack> commit(Year year, Map<PersonId, ReturnAmounts> incomeByPerson);

    /**
     * Once the year is committed, each one's final return's gifts of the year carried back to the year before and the
     * tax that gives back, for those who carried any.
     */
    default Map<PersonId, GiftCarryBack> giftCarryBacks(Year year) {
        return Map.of();
    }

    /**
     * Once the year is committed, each one's change of its own tax filed again once its losses or a final return's
     * gifts went back (what the reassessed years then carry into it: the minimum tax, s. 120.2(1), the gifts and tuition
     * they no longer claim): settled with the year's balance, the refunds being the earlier years' change.
     */
    default Map<PersonId, Money> refiled(Year year) {
        return Map.of();
    }

    /**
     * Reworks a committed year's returns with what each person's now adds to them ({@code changes}), and the years
     * after it: each person's tax and workers benefit taken away that much more, those years together.
     */
    Reassessment rework(Year year, Map<PersonId, ReturnAmounts> changes);

    /**
     * Reworks a committed year's returns with its Canada workers benefit advances redetermined ({@code advances}, the
     * RC210 boxes as a later assessment leaves them): s. 120.4(3)'s B reads them; each person's tax taken away that much
     * more, the years after it too. Nothing where they're as the year was filed with.
     */
    Reassessment reworkAdvances(Year year, Map<PersonId, WorkersBenefitAdvancesPaid> advances);

    /**
     * Reworks a committed year's returns for its T4s' box 18 as the next year's pays amended it, recovering EI
     * premiums the year's pays didn't deduct (EI Act s. 82(6), T4001): its line 31200 (ITA s. 118.7(a)) as the premiums
     * now deducted leave it and the refund of them (EI Act s. 96(4), (5), line 45000), reassessed in the year of the
     * recovery and settled with its balance. None where nothing was recovered.
     */
    Reassessment reworkAmendedSlips(Year year);

    /**
     * Told then, before the tax asked after it: what the other's spouse amount reads (ITA s. 118(1)(a) C.1, "income for
     * the year while married ... and not so separated").
     *
     * @param premiumsToSeparation each one's RRSP contributions available to deduct as booked to the separation
     *     (Schedule 7 line 10), the period's RRSP deduction up to the year's
     */
    void separated(
            Year year,
            Map<PersonId, ReturnAmounts> toSeparation,
            Map<PersonId, ReturnAmounts> toUnion,
            Map<PersonId, Money> premiumsToSeparation,
            Map<PersonId, Money> premiumsToUnion);

    default Money total(Year year, Map<PersonId, ReturnAmounts> incomeByPerson) {
        return Money.sum(byPerson(year, incomeByPerson).values());
    }

    /** Net self-employment income (T1 line 27) for {@code personId} in {@code year}; zero without a business. */
    default Money selfEmploymentIncome(Year year, PersonId personId) {
        return Money.ZERO;
    }

    /** CPP contributions payable on self-employment income (T1 line 42100) in {@code year}; zero without a business. */
    default Money selfEmployedCppPayable(Year year, PersonId personId) {
        return Money.ZERO;
    }

    /** Whether {@code personId} has any T2125 business statement in {@code year}. */
    default boolean hasBusinesses(Year year, PersonId personId) {
        return false;
    }
}
