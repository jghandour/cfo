package com.jagsits.financial.planning.corporation.projector;

import static java.util.Collections.unmodifiableList;
import static java.util.Collections.unmodifiableSortedMap;
import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Dividends;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.reference.TablesRead;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.corporate.tax.CdaDay;
import com.jagsits.financial.corporate.tax.CorporateLifeInsurance;
import com.jagsits.financial.corporate.tax.EarlierYearRemuneration;
import com.jagsits.financial.corporate.tax.UnpaidRemuneration;
import com.jagsits.financial.planning.business.BusinessAccruals;
import com.jagsits.financial.planning.common.Totals;
import com.jagsits.financial.planning.flow.TaxCharacter;
import com.jagsits.financial.planning.flow.TaxableAmounts;
import com.jagsits.financial.planning.investment.AccountEarnings;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

final class CorporateBookedFlows {

    private static final TablesRead EMPTY_TABLES = new TablesRead();
    private static final Totals<TaxCharacter> EMPTY_CHAR_TOTALS = Totals.byEnum(TaxCharacter.class);
    private static final Totals<AccountId> EMPTY_ACCOUNT_TOTALS = Totals.byKey();
    private static final AccountEarnings EMPTY_EARNINGS = new AccountEarnings();

    private final CorporationId id;
    private final boolean quoteOnly;
    private final List<CorporateFlow> flows;
    /** Its own flows' days in its capital dividend account (CapitalDividendAccountDays.addOwn), as they're booked. */
    private final SortedMap<LocalDate, CdaDay> cdaDays = new TreeMap<>();

    private final TablesRead flowTables;
    private final Totals<TaxCharacter> business;

    private Money payroll = Money.ZERO;
    private final Totals<TaxCharacter> expenses;
    private int conventions;
    private Money businessIncome = Money.ZERO;
    private Money hstKept = Money.ZERO;
    private Money payrollTax = Money.ZERO;
    private Money salariesOwing = Money.ZERO;
    private final List<UnpaidRemuneration> unpaidRemuneration;
    private final List<EarlierYearRemuneration> earlierYearsRemunerationPaid;
    private Money runningCosts = Money.ZERO;
    private Money insuranceProceeds = Money.ZERO;
    private final List<CorporateLifeInsurance> lifeInsurance = new ArrayList<>();
    private final Totals<TaxCharacter> paid;
    private final Totals<TaxCharacter> receivedTotal;
    /** What s. 112(3)(b) took off its losses on the shares of closing corporations it held. */
    private Money sharesLessDividendsReceived = Money.ZERO;

    private final AccountEarnings earnings;
    private Money sales = Money.ZERO;
    private Money giftedInKind = Money.ZERO;
    private Money giftedSecuritiesCapitalGains = Money.ZERO;
    private Money realEstateCapitalGains = Money.ZERO;
    private Money realEstateRentalIncome = Money.ZERO;
    private Money taxInstalments = Money.ZERO;
    private Money lastYearTaxInstalments = Money.ZERO;
    private Money partIIITax = Money.ZERO;
    private Money capitalReturned = Money.ZERO;
    private Money statedCapitalRemoved = Money.ZERO;
    private Money debtRepaid = Money.ZERO;
    private Money capitalIssued = Money.ZERO;
    private final Totals<TaxCharacter> paidToPeople;

    private final Totals<TaxCharacter> paidToCorporations;
    private final Map<CorporationId, Totals<TaxCharacter>> paidToEach;
    /** Each corporate holder's dividends on each class, of those declared on one. */
    private final Map<CorporationId, Totals<ShareClassId>> paidToEachClass;

    private final Totals<AccountId> loanCredits;
    private final Totals<AccountId> loanRepayments;
    private final Totals<AccountId> shareholderRepaid;
    private final Totals<AccountId> lentToShareholders;
    /** The interest shareholders owe it at the year end less what they owed at its start (s. 12(3)). */
    private final Totals<AccountId> interestReceivable;

    private final Totals<AccountId> deposited;

    private final Totals<AccountId> withdrawn;

    /** What its trusts paid it, as booked: its return's rows by trust and payer (CorporateTaxRequests). */
    private final List<CorporateFlow.FromTrust> fromTrusts;

    /** What its trusts paid it out of their investments' income, as booked: its return's rows by trust. */
    private final List<CorporateFlow.FromTrustInvestments> fromTrustInvestments;

    CorporateBookedFlows(CorporationId id) {
        this(id, false);
    }

    private CorporateBookedFlows(CorporationId id, boolean quoteOnly) {
        this.id = requireNonNull(id);
        this.quoteOnly = quoteOnly;
        if (quoteOnly) {
            flows = List.of();
            flowTables = EMPTY_TABLES;
            business = EMPTY_CHAR_TOTALS;
            expenses = EMPTY_CHAR_TOTALS;
            unpaidRemuneration = List.of();
            earlierYearsRemunerationPaid = List.of();
            paid = EMPTY_CHAR_TOTALS;
            receivedTotal = EMPTY_CHAR_TOTALS;
            earnings = EMPTY_EARNINGS;
            paidToPeople = EMPTY_CHAR_TOTALS;
            paidToCorporations = EMPTY_CHAR_TOTALS;
            paidToEach = Map.of();
            paidToEachClass = Map.of();
            loanCredits = EMPTY_ACCOUNT_TOTALS;
            loanRepayments = EMPTY_ACCOUNT_TOTALS;
            shareholderRepaid = EMPTY_ACCOUNT_TOTALS;
            lentToShareholders = EMPTY_ACCOUNT_TOTALS;
            interestReceivable = EMPTY_ACCOUNT_TOTALS;
            deposited = EMPTY_ACCOUNT_TOTALS;
            withdrawn = EMPTY_ACCOUNT_TOTALS;
            fromTrusts = List.of();
            fromTrustInvestments = List.of();
        } else {
            flows = new ArrayList<>();
            flowTables = new TablesRead();
            business = Totals.byEnum(TaxCharacter.class);
            expenses = Totals.byEnum(TaxCharacter.class);
            unpaidRemuneration = new ArrayList<>();
            earlierYearsRemunerationPaid = new ArrayList<>();
            paid = Totals.byEnum(TaxCharacter.class);
            receivedTotal = Totals.byEnum(TaxCharacter.class);
            earnings = new AccountEarnings();
            paidToPeople = Totals.byEnum(TaxCharacter.class);
            paidToCorporations = Totals.byEnum(TaxCharacter.class);
            paidToEach = new HashMap<>();
            paidToEachClass = new HashMap<>();
            loanCredits = Totals.byKey();
            loanRepayments = Totals.byKey();
            shareholderRepaid = Totals.byKey();
            lentToShareholders = Totals.byKey();
            interestReceivable = Totals.byKey();
            deposited = Totals.byKey();
            withdrawn = Totals.byKey();
            fromTrusts = new ArrayList<>();
            fromTrustInvestments = new ArrayList<>();
        }
    }

    /** What its trusts paid it, as booked, in their order. */
    List<CorporateFlow.FromTrust> fromTrusts() {
        return Collections.unmodifiableList(fromTrusts);
    }

    /** What its trusts paid it out of their investments' income, as booked, in their order. */
    List<CorporateFlow.FromTrustInvestments> fromTrustInvestments() {
        return Collections.unmodifiableList(fromTrustInvestments);
    }

    /** Its own flows' days in its capital dividend account, as booked so far. */
    SortedMap<LocalDate, CdaDay> cdaDays() {
        return unmodifiableSortedMap(cdaDays);
    }

    /** Lightweight copy for CDA quoting: keeps only {@link #cdaDays} and {@link #lifeInsurance}. */
    CorporateBookedFlows copyForQuote() {
        var copy = new CorporateBookedFlows(id, true);
        copy.cdaDays.putAll(cdaDays);
        copy.lifeInsurance.addAll(lifeInsurance);
        return copy;
    }

    /** What it has booked so far, to book on apart from it: every field's. */
    CorporateBookedFlows copy() {
        var copy = new CorporateBookedFlows(id);
        copy.flows.addAll(flows);
        copy.cdaDays.putAll(cdaDays);
        flowTables.read().forEach(copy.flowTables::add);
        copy.business.addAll(business);
        copy.payroll = payroll;
        copy.expenses.addAll(expenses);
        copy.conventions = conventions;
        copy.businessIncome = businessIncome;
        copy.hstKept = hstKept;
        copy.payrollTax = payrollTax;
        copy.salariesOwing = salariesOwing;
        copy.unpaidRemuneration.addAll(unpaidRemuneration);
        copy.earlierYearsRemunerationPaid.addAll(earlierYearsRemunerationPaid);
        copy.runningCosts = runningCosts;
        copy.insuranceProceeds = insuranceProceeds;
        copy.lifeInsurance.addAll(lifeInsurance);
        copy.paid.addAll(paid);
        copy.receivedTotal.addAll(receivedTotal);
        copy.sharesLessDividendsReceived = sharesLessDividendsReceived;
        copy.earnings.addAll(earnings);
        copy.sales = sales;
        copy.giftedInKind = giftedInKind;
        copy.giftedSecuritiesCapitalGains = giftedSecuritiesCapitalGains;
        copy.realEstateCapitalGains = realEstateCapitalGains;
        copy.realEstateRentalIncome = realEstateRentalIncome;
        copy.taxInstalments = taxInstalments;
        copy.lastYearTaxInstalments = lastYearTaxInstalments;
        copy.partIIITax = partIIITax;
        copy.capitalReturned = capitalReturned;
        copy.statedCapitalRemoved = statedCapitalRemoved;
        copy.debtRepaid = debtRepaid;
        copy.capitalIssued = capitalIssued;
        copy.paidToPeople.addAll(paidToPeople);
        copy.paidToCorporations.addAll(paidToCorporations);
        paidToEach.forEach((key, totals) -> copy.paidToEach.put(key, totals.copy()));
        paidToEachClass.forEach((key, totals) -> copy.paidToEachClass.put(key, totals.copy()));
        copy.loanCredits.addAll(loanCredits);
        copy.loanRepayments.addAll(loanRepayments);
        copy.shareholderRepaid.addAll(shareholderRepaid);
        copy.lentToShareholders.addAll(lentToShareholders);
        copy.interestReceivable.addAll(interestReceivable);
        copy.deposited.addAll(deposited);
        copy.withdrawn.addAll(withdrawn);
        copy.fromTrusts.addAll(fromTrusts);
        copy.fromTrustInvestments.addAll(fromTrustInvestments);
        return copy;
    }

    void book(CorporateFlow flow) {
        if (quoteOnly) {
            if (!id.equals(flow.corporationId())) {
                return;
            }
            CapitalDividendAccountDays.addOwn(cdaDays, flow);
            if (flow instanceof CorporateFlow.DeathBenefit i) {
                lifeInsurance.add(CorporateLifeInsurance.builder()
                        .id(i.policyId())
                        .date(i.date())
                        .proceeds(i.amount())
                        .adjustedCostBasis(i.adjustedCostBasis())
                        .build());
            }
            return;
        }
        flows.add(flow);
        flowTables.add(flow.tables());
        flow.moveAccounts(withdrawn, deposited);
        if (!id.equals(flow.corporationId())) {
            if (flow.findRecipient().filter(id::equals).isPresent()) {
                receivedTotal.add(flow.character(), flow.amount());
                if (flow instanceof CorporateFlow.SharesDisposed s) {
                    sharesLessDividendsReceived = sharesLessDividendsReceived.plus(s.lessDividendsReceived());
                }
            }
            return;
        }
        CapitalDividendAccountDays.addOwn(cdaDays, flow);
        switch (flow) {
            case CorporateFlow.Payroll p -> {
                payroll = payroll.plus(p.amount());
                business.add(p.character(), p.amount());
            }
            case CorporateFlow.Dividend d -> {
                paid.add(d.character(), d.amount());
                (d.findRecipient().isEmpty() ? paidToPeople : paidToCorporations).add(d.character(), d.amount());
                d.findRecipient()
                        .ifPresent(recipient -> paidToEach
                                .computeIfAbsent(recipient, _ -> Totals.byEnum(TaxCharacter.class))
                                .add(d.character(), d.amount()));
                d.findRecipient()
                        .ifPresent(recipient -> d.findShareClassId()
                                .ifPresent(shareClass -> paidToEachClass
                                        .computeIfAbsent(recipient, _ -> Totals.byKey())
                                        .add(shareClass, d.amount())));
            }
            case CorporateFlow.CapitalReturned r -> {
                capitalReturned = capitalReturned.plus(r.amount());
                statedCapitalRemoved = statedCapitalRemoved.plus(r.statedCapitalDeducted());
            }
            case CorporateFlow.SharesDisposed _, CorporateFlow.WindingUpDistribution _ -> {}
            // Its parts are booked (EstateRedemption.parts), not it.
            case CorporateFlow.EstateRedemption _ -> {}
            case CorporateFlow.InvestmentIncome i ->
                earnings.earn(i.accountId(), i.character(), i.gross(), i.withheld(), i.amount());
            case CorporateFlow.RealizedGain g -> earnings.realize(g.accountId(), g.amount(), g.source());
            case CorporateFlow.GiftedSecuritiesGain g ->
                giftedSecuritiesCapitalGains = giftedSecuritiesCapitalGains.plus(g.amount());
            case CorporateFlow.Withdrawal w
            when w.reason() == CorporateFlow.Reason.SALE -> sales = sales.plus(w.amount());
            case CorporateFlow.Withdrawal w
            when w.reason() == CorporateFlow.Reason.GIFT_IN_KIND -> giftedInKind = giftedInKind.plus(w.amount());
            case CorporateFlow.TaxInstalment t
            when t.lastYear() -> lastYearTaxInstalments = lastYearTaxInstalments.plus(t.amount());
            case CorporateFlow.TaxInstalment t -> taxInstalments = taxInstalments.plus(t.amount());
            case CorporateFlow.PartIIITax t -> partIIITax = partIIITax.plus(t.amount());
            case CorporateFlow.Expense e -> {
                var effective = characterFor(e.character(), e.convention(), e.amount());
                expenses.add(effective, e.amount());
                business.add(effective, e.amount());
                if (e.loanAccountId() != null) {
                    loanCredits.add(e.loanAccountId(), e.amount());
                }
            }
            case CorporateFlow.Premium p -> {
                expenses.add(p.character(), p.amount());
                business.add(p.character(), p.amount());
            }
            case CorporateFlow.DebtPayment d -> {
                debtRepaid = debtRepaid.plus(d.principalPaid());
                if (d.interestPaid().isPositive() && d.character() != TaxCharacter.NON_TAXABLE) {
                    business.add(d.character(), d.interestPaid());
                }
            }
            case CorporateFlow.DebtDraw d -> debtRepaid = debtRepaid.minus(d.amount());
            case CorporateFlow.DynamicDebtEvent _ -> {}
            case CorporateFlow.LoanRepayment r -> loanRepayments.add(r.loanAccountId(), r.amount());
            case CorporateFlow.ShareholderRepaid r -> shareholderRepaid.add(r.debtAccountId(), r.amount());
            case CorporateFlow.SharesIssued s -> capitalIssued = capitalIssued.plus(s.amount());
            case CorporateFlow.InterestFromShareholder i -> {
                if (i.income().isPositive()) {
                    earnings.earn(i.debtAccountId(), TaxCharacter.INTEREST, i.income(), Money.ZERO, i.income());
                }
                interestReceivable.add(i.debtAccountId(), i.income().minus(i.amount()));
            }
            case CorporateFlow.LentToShareholder l -> lentToShareholders.add(l.debtAccountId(), l.amount());
            case CorporateFlow.FromTrust f -> {
                fromTrusts.add(f);
                // A taxable dividend received on the payer's share (s. 104(19)), on Schedule 3 as a holder's is.
                if (f.character() != TaxCharacter.NON_TAXABLE && f.income().isPositive()) {
                    receivedTotal.add(TaxCharacter.of(f.type()), f.income());
                }
            }
            case CorporateFlow.FromTrustInvestments f -> {
                // Its income of its character as a slip's to its own accounts (the trust's investments the payer).
                fromTrustInvestments.add(f);
                earnings.earn(f.accountId(), f.character(), f.amount(), Money.ZERO, f.amount());
                // Its taxable dividends designated to it (s. 104(19)), on Schedule 3 as FromTrust's are.
                if (f.character() == TaxCharacter.ELIGIBLE_DIVIDEND
                        || f.character() == TaxCharacter.NON_ELIGIBLE_DIVIDEND) {
                    receivedTotal.add(f.character(), f.amount());
                }
            }
            case CorporateFlow.DeathBenefit i -> {
                insuranceProceeds = insuranceProceeds.plus(i.amount());
                lifeInsurance.add(CorporateLifeInsurance.builder()
                        .id(i.policyId())
                        .date(i.date())
                        .proceeds(i.amount())
                        .adjustedCostBasis(i.adjustedCostBasis())
                        .build());
            }
            case CorporateFlow.BusinessIncome b -> {
                businessIncome = businessIncome.plus(b.amount());
                business.add(b.character(), b.amount());
            }
            case CorporateFlow.HstKept h -> {
                hstKept = hstKept.plus(h.amount());
                business.add(h.character(), h.amount());
            }
            case CorporateFlow.RunningCost c -> {
                var effective = characterFor(c.character(), c.convention(), c.amount());
                runningCosts = runningCosts.plus(c.amount());
                business.add(effective, c.amount());
            }
            case CorporateFlow.PayrollTax t -> {
                payrollTax = payrollTax.plus(t.amount());
                business.add(t.character(), t.amount());
            }
            case CorporateFlow.UnpaidSalaries u -> {
                business.add(u.character(), u.amount());
                salariesOwing = u.owing();
                unpaidRemuneration.addAll(u.unpaid());
                earlierYearsRemunerationPaid.addAll(u.earlierYearsPaid());
            }
            case CorporateFlow.RealEstateSaleGain g -> realEstateCapitalGains = realEstateCapitalGains.plus(g.amount());
            case CorporateFlow.RealEstateRentalIncome r ->
                realEstateRentalIncome = realEstateRentalIncome.plus(r.amount());
            case CorporateFlow.RealEstateFlippedBusinessIncome f -> {
                businessIncome = businessIncome.plus(f.amount());
                business.add(f.character(), f.amount());
            }
            case CorporateFlow.RealEstateSaleProceeds _,
                    CorporateFlow.RealEstateRentalCash _,
                    CorporateFlow.PayrollRemittance _,
                    CorporateFlow.TaxBalance _,
                    CorporateFlow.Transfer _,
                    CorporateFlow.Withdrawal _,
                    CorporateFlow.Deposit _,
                    CorporateFlow.InterCorporateLoanAdvance _,
                    CorporateFlow.InterCorporateLoanRepayment _,
                    CorporateFlow.InterCorporateLoanInterest _ -> {}
        }
    }

    /** Its business income and expenses before the plan's start: its return's alone, no flow of the run. */
    void beforeStart(BusinessAccruals.BeforeStart before) {
        before.amounts().forEach(business::add);
        conventions += before.conventions();
    }

    /** ITA s. 20(10): at most two business conventions are deductible in a taxation year; additional ones are not. */
    private TaxCharacter characterFor(TaxCharacter character, boolean convention, Money amount) {
        if (convention && character == TaxCharacter.DEDUCTIBLE_EXPENSE && amount.isPositive()) {
            conventions++;
            if (conventions > BusinessAccruals.MAX_CONVENTIONS_PER_YEAR) {
                return TaxCharacter.NON_TAXABLE;
            }
        }
        return character;
    }

    List<CorporateFlow> flows() {
        return unmodifiableList(flows);
    }

    List<TablesUsed> tables() {
        return flowTables.read();
    }

    TaxableAmounts business() {
        return TaxableAmounts.of(business);
    }

    Money payroll() {
        return payroll;
    }

    Money deductibleExpenses() {
        return expenses.get(TaxCharacter.DEDUCTIBLE_EXPENSE).plus(expenses.get(TaxCharacter.INVESTMENT_EXPENSE));
    }

    Money mealsAndEntertainment() {
        return expenses.get(TaxCharacter.MEALS_AND_ENTERTAINMENT)
                .plus(expenses.get(TaxCharacter.INVESTMENT_MEALS_AND_ENTERTAINMENT))
                .plus(expenses.get(TaxCharacter.LONG_HAUL_TRUCK_DRIVER_MEALS));
    }

    Money nonDeductibleExpenses() {
        return expenses.get(TaxCharacter.NON_TAXABLE);
    }

    Money donations() {
        return expenses.get(TaxCharacter.DONATION);
    }

    Money businessIncome() {
        return businessIncome;
    }

    Money hstKept() {
        return hstKept;
    }

    Money payrollTax() {
        return payrollTax;
    }

    /** s. 78(4)'s facts: the year's salaries unpaid at its end, each part with the day it's paid. */
    List<UnpaidRemuneration> unpaidRemuneration() {
        return List.copyOf(unpaidRemuneration);
    }

    /** s. 78(4)'s facts: earlier years' unpaid salaries paid this year, each with its year and the day. */
    List<EarlierYearRemuneration> earlierYearsRemunerationPaid() {
        return List.copyOf(earlierYearsRemunerationPaid);
    }

    Money salariesOwing() {
        return salariesOwing;
    }

    Money runningCosts() {
        return runningCosts;
    }

    Money activeBusinessIncome() {
        return business.get(TaxCharacter.BUSINESS_INCOME)
                .minus(business.get(TaxCharacter.EMPLOYMENT))
                .minus(business.get(TaxCharacter.DEDUCTIBLE_EXPENSE));
    }

    Money insuranceProceeds() {
        return insuranceProceeds;
    }

    /** Each policy's proceeds received, with its adjusted cost basis. */
    List<CorporateLifeInsurance> lifeInsurance() {
        return List.copyOf(lifeInsurance);
    }

    Dividends paid() {
        return byType(paid);
    }

    AccountEarnings earnings() {
        return earnings;
    }

    Money sales() {
        return sales;
    }

    Money giftedInKind() {
        return giftedInKind;
    }

    Money giftedSecuritiesCapitalGains() {
        return giftedSecuritiesCapitalGains;
    }

    Money taxInstalments() {
        return taxInstalments;
    }

    Money lastYearTaxInstalments() {
        return lastYearTaxInstalments;
    }

    Money partIIITax() {
        return partIIITax;
    }

    Money capitalReturned() {
        return capitalReturned;
    }

    Money statedCapitalRemoved() {
        return statedCapitalRemoved;
    }

    /** The principal it repaid on its bank debts. */
    Money debtRepaid() {
        return debtRepaid;
    }

    /** What its subscribers paid for the shares it issued: stated capital added. */
    Money capitalIssued() {
        return capitalIssued;
    }

    CorporateYear.DividendsPaid paidByRecipient() {
        return CorporateYear.DividendsPaid.builder()
                .toPeople(byType(paidToPeople))
                .toCorporations(byType(paidToCorporations))
                .build();
    }

    Dividends paidTo(CorporationId holder) {
        var amounts = paidToEach.get(holder);
        return amounts == null ? Dividends.NONE : byType(amounts);
    }

    /** Its dividends to the corporate holder, each on its day. */
    List<CorporateFlow.Dividend> dividendsTo(CorporationId holder) {
        return flows.stream()
                .filter(f -> f instanceof CorporateFlow.Dividend d
                        && id.equals(d.corporationId())
                        && d.findRecipient().filter(holder::equals).isPresent())
                .map(CorporateFlow.Dividend.class::cast)
                .toList();
    }

    /** Its dividends to the holder on each class, of those declared on one. */
    Map<ShareClassId, Money> paidToByClass(CorporationId holder) {
        var amounts = paidToEachClass.get(holder);
        return amounts == null ? Map.of() : amounts.asMap();
    }

    /** Its gains (negative: losses) on the shares of closing corporations it held. */
    Money sharesGains() {
        return receivedTotal.get(TaxCharacter.CAPITAL_GAIN);
    }

    /** Its gains (negative: losses) on the shares of closing corporations in {@code payers}. */
    Money sharesGainsFrom(Set<CorporationId> payers) {
        if (payers.isEmpty()) {
            return Money.ZERO;
        }
        Money total = Money.ZERO;
        for (var flow : flows) {
            if (flow instanceof CorporateFlow.SharesDisposed s
                    && id.equals(s.recipientId())
                    && payers.contains(s.corporationId())) {
                total = total.plus(s.amount());
            }
        }
        return total;
    }

    /** What s. 112(3)(b) took off its losses on the shares of closing corporations it held, which sharesGains is after. */
    Money sharesLessDividendsReceived() {
        return sharesLessDividendsReceived;
    }

    /** What s. 112(3)(b) took off its losses on the shares of closing corporations in {@code payers}. */
    Money sharesLessDividendsReceivedFrom(Set<CorporationId> payers) {
        if (payers.isEmpty()) {
            return Money.ZERO;
        }
        Money total = Money.ZERO;
        for (var flow : flows) {
            if (flow instanceof CorporateFlow.SharesDisposed s
                    && id.equals(s.recipientId())
                    && payers.contains(s.corporationId())) {
                total = total.plus(s.lessDividendsReceived());
            }
        }
        return total;
    }

    Dividends receivedByType() {
        return byType(receivedTotal);
    }

    Money loanCredits(AccountId loanAccountId) {
        return loanCredits.get(loanAccountId);
    }

    Money loanRepayments(AccountId loanAccountId) {
        return loanRepayments.get(loanAccountId);
    }

    /** The change in the interest that shareholders owe it on the account: accrued for the year, unpaid at its end. */
    Money interestReceivable(AccountId debtAccountId) {
        return interestReceivable.get(debtAccountId);
    }

    Money lentToShareholders(AccountId debtAccountId) {
        return lentToShareholders.get(debtAccountId);
    }

    Money shareholderRepaid(AccountId debtAccountId) {
        return shareholderRepaid.get(debtAccountId);
    }

    Money deposited(AccountId accountId) {
        return deposited.get(accountId);
    }

    Money withdrawn(AccountId accountId) {
        return withdrawn.get(accountId);
    }

    Money realEstateCapitalGains() {
        return realEstateCapitalGains;
    }

    Money realEstateRentalIncome() {
        return realEstateRentalIncome;
    }

    private static Dividends byType(Totals<TaxCharacter> amounts) {
        return Dividends.builder()
                .capital(amounts.get(TaxCharacter.CAPITAL_DIVIDEND))
                .eligible(amounts.get(TaxCharacter.ELIGIBLE_DIVIDEND))
                .nonEligible(amounts.get(TaxCharacter.NON_ELIGIBLE_DIVIDEND))
                .build();
    }
}
