package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * A corporation's taxation year, its facts as the T2 and its schedules ask them: a Canadian-controlled private
 * corporation resident in Canada throughout the year, with its permanent establishment in {@code province} alone.
 * Amounts are dollars to the cent; one left out of a builder is nil.
 *
 * <p>Each schedule group's facts are a component of their own, so the groups' writers edit only theirs: groups (1) and
 * (2) (the spine and federal Part I) are {@code statements} to {@code personalServices}; the later groups (investment
 * income, the dividend accounts, Ontario) add theirs after them.
 *
 * @param statements       Schedule 1's starting point and the sources of income
 * @param dividendsReceived Schedule 3's Part 1, the dividends received in the year
 * @param losses           Schedule 4's opening balances and the corporation's claims
 * @param gifts            Schedule 2's opening balances and the corporation's claim
 * @param association      Schedule 23 and the business limit's reductions (T2 lines 410 to 428)
 * @param balanceSheet     Schedule 33 at the year's end
 * @param investmentIncome group (3)'s: the refundable dividend tax accounts' openings, the connected payers, the
 *                         taxable dividends paid
 * @param generalRateIncomePool group (4)'s, Schedules 53 and 55
 * @param capitalDividendAccount group (4)'s, Schedule 89
 * @param asAssessed       the year's return as last assessed, where it's reassessed; none: as filed
 * @param payments         last year's figures the instalments and the balance-due day read, and how it pays
 * @param windUp           it winds up at the year's end; none: it carries on
 * @param foreignTaxDeduction Schedule 1 line 407, the s. 20(12) claim as typed (the line is in dollars, so taken to
 *                         the dollar, half up)
 * @param foreignTaxCredit T2 line 632's claim, s. 126(1)(a)'s "such part ... as the taxpayer may claim", in dollars;
 *                         none: the most s. 126(1) allows (a hand-worked case's; the comparisons give it)
 * @param t5Slips          T5 slips received by the corporation: box 13 (Canadian interest) and box 18 (capital gains
 *                         dividends, Schedule 6 line 875)
 * @param fromAssociatedCorporations interest paid or payable by associated corporations that they deduct from active
 *                         business income carried on in Canada (ITA s. 129(6))
 * @param openingSafeIncome its safe income on hand at the year's start (s. 55(2.1)(c)), below nil where losses took it
 *                         there: given, it keeps the account, and s. 55(2) is taken to apply to every taxable dividend
 *                         it pays another corporation of the case's group ({@link SafeIncomeModel.Account}); none:
 *                         it keeps none
 */
@Builder(toBuilder = true)
public record CorporateTaxCase(
        LocalDate taxYearStart,
        LocalDate taxYearEnd,
        String province,
        Statements statements,
        List<DividendReceived> dividendsReceived,
        Losses losses,
        Gifts gifts,
        Association association,
        BalanceSheet balanceSheet,
        PersonalServices personalServices,
        InvestmentIncomeModel.Facts investmentIncome,
        GripModel.Facts generalRateIncomePool,
        CapitalDividendAccountModel.Case capitalDividendAccount,
        ReassessmentModel.@Nullable AsAssessed asAssessed,
        PaymentsModel.Facts payments,
        WindUpModel.@Nullable Facts windUp,
        BigDecimal foreignTaxDeduction,
        @Nullable BigDecimal foreignTaxCredit,
        List<T5Slip> t5Slips,
        List<FromAssociatedCorporation> fromAssociatedCorporations,
        @Nullable BigDecimal openingSafeIncome,
        @Nullable InclusionChange inclusionChange) {

    /** A stress case's capital gains inclusion rate override from January 1 of {@code from} (LawChanges). */
    @Builder(toBuilder = true)
    public record InclusionChange(java.time.Year from, BigDecimal rate) {
        public InclusionChange {
            requireNonNull(from);
            requireNonNull(rate);
        }

        public BigDecimal rateOn(LocalDate date) {
            return date.isBefore(from.atDay(1)) ? CorporateTaxLaw.INCLUSION_RATE : rate;
        }
    }

    /** The capital gains inclusion rate in force on {@code date}. */
    public BigDecimal inclusionRateOn(LocalDate date) {
        return inclusionChange == null ? CorporateTaxLaw.INCLUSION_RATE : inclusionChange.rateOn(date);
    }

    /**
     * s. 249(1.1): its year before ended in the calendar year this one ends in (this one starts in it, after January
     * 1, and isn't its first): a second or later taxation year ending in the calendar year.
     */
    public boolean secondYearInTheCalendarYear() {
        return payments.precedingYear()
                && taxYearStart.getYear() == taxYearEnd.getYear()
                && taxYearStart.getDayOfYear() > 1;
    }

    /**
     * s. 125(5.1)(b) E, its own: line 745 "for each taxation year ... that ended in the preceding calendar year": the
     * year before's and those before it that ended in the same calendar year; for a second year in the calendar year,
     * whose year before didn't end in the preceding one, those that did.
     */
    public BigDecimal adjustedAggregateInvestmentIncomeOfTheCalendarYearBefore() {
        return secondYearInTheCalendarYear()
                ? association.adjustedAggregateInvestmentIncomeCalendarYearBefore()
                : association
                        .adjustedAggregateInvestmentIncomeLastYear()
                        .add(association.earlierYearsAdjustedAggregateInvestmentIncome());
    }

    /** s. 125(5.1)(a)(iii), its own: "for its last taxation year that ended in the preceding calendar year". */
    public BigDecimal taxableCapitalOfTheCalendarYearBefore() {
        return secondYearInTheCalendarYear()
                ? association.taxableCapitalCalendarYearBefore()
                : association.taxableCapitalLastYear();
    }

    public CorporateTaxCase {
        requireNonNull(taxYearStart);
        requireNonNull(taxYearEnd);
        requireNonNull(province);
        requireNonNull(statements);
        dividendsReceived = List.copyOf(dividendsReceived);
        requireNonNull(losses);
        requireNonNull(gifts);
        requireNonNull(association);
        requireNonNull(balanceSheet);
        requireNonNull(personalServices);
        requireNonNull(investmentIncome);
        requireNonNull(generalRateIncomePool);
        requireNonNull(capitalDividendAccount);
        requireNonNull(payments);
        requireNonNull(foreignTaxDeduction);
        t5Slips = t5Slips == null ? List.of() : List.copyOf(t5Slips);
        fromAssociatedCorporations =
                fromAssociatedCorporations == null ? List.of() : List.copyOf(fromAssociatedCorporations);
    }

    /** Total Canadian interest across all T5 slips (box 13). */
    public BigDecimal slipInterest() {
        return Amounts.sum(t5Slips.stream().map(T5Slip::interest).toList());
    }

    /** Total capital gains dividends across all T5 slips (box 18, Schedule 6 line 875). */
    public BigDecimal slipCapitalGainsDividends() {
        return Amounts.sum(t5Slips.stream().map(T5Slip::capitalGainsDividends).toList());
    }

    /** A T5 slip received by the corporation: box 13 (interest) and box 18 (capital gains dividends). */
    @Builder(toBuilder = true)
    public record T5Slip(String payerId, BigDecimal interest, BigDecimal capitalGainsDividends) {
        public T5Slip {
            requireNonNull(payerId);
            requireNonNull(interest);
            requireNonNull(capitalGainsDividends);
        }

        public static T5SlipBuilder builder() {
            return new T5SlipBuilder().interest(BigDecimal.ZERO).capitalGainsDividends(BigDecimal.ZERO);
        }
    }

    /** Interest from an associated corporation deemed active business income under ITA s. 129(6). */
    @Builder(toBuilder = true)
    public record FromAssociatedCorporation(
            String payerId, BigDecimal deductiblePortion, BigDecimal expenses, boolean payerNotACcpcOrElected) {
        public FromAssociatedCorporation {
            requireNonNull(payerId);
            requireNonNull(deductiblePortion);
            requireNonNull(expenses);
        }

        public static FromAssociatedCorporationBuilder builder() {
            return new FromAssociatedCorporationBuilder()
                    .deductiblePortion(BigDecimal.ZERO)
                    .expenses(BigDecimal.ZERO);
        }
    }

    /** A calendar year in Ontario with nothing in it. */
    public static CorporateTaxCaseBuilder builder() {
        return new CorporateTaxCaseBuilder()
                .taxYearStart(LocalDate.parse("2026-01-01"))
                .taxYearEnd(LocalDate.parse("2026-12-31"))
                .province("ON")
                .statements(Statements.builder().build())
                .dividendsReceived(List.of())
                .t5Slips(List.of())
                .fromAssociatedCorporations(List.of())
                .losses(Losses.builder().build())
                .gifts(Gifts.builder().build())
                .association(Association.builder().build())
                .balanceSheet(BalanceSheet.builder().build())
                .personalServices(PersonalServices.builder().build())
                .investmentIncome(InvestmentIncomeModel.Facts.builder().build())
                .generalRateIncomePool(GripModel.Facts.builder().build())
                .capitalDividendAccount(
                        CapitalDividendAccountModel.Case.builder().build())
                .payments(PaymentsModel.Facts.builder().build())
                .foreignTaxDeduction(BigDecimal.ZERO);
    }

    /**
     * The financial statements' amounts for the year, before income taxes, each source's as booked. The book amounts
     * are taken to be the Act's but where Schedule 1 adjusts them.
     *
     * @param businessIncome          the business's income (a loss negative) after every expense it booked, those
     *                                below included
     * @param amortization            booked in the business's expenses (Schedule 1 line 104)
     * @param capitalCostAllowance    claimed for the year (Schedule 1 line 403, from Schedule 8)
     * @param mealsAndEntertainment   food, beverages and entertainment the business expensed (ITA s. 67.1(1))
     * @param longHaulTruckDriverMeals a long-haul truck driver's meals in an eligible travel period (s. 67.1(1.1))
     * @param donations               gifts to qualified donees the business expensed (Schedule 1 line 112)
     * @param deniedPersonalServicesExpenses the business's expenses s. 18(1)(p) doesn't allow if it is a personal
     *                                services business
     * @param interest                interest from Canadian sources
     * @param investmentExpenses      expenses of earning the interest (carrying charges, fees)
     * @param foreignNonBusinessIncome income from property in one other country, before its tax
     * @param foreignNonBusinessTaxPaid that country's tax on it, a non-business-income tax (s. 126(7))
     * @param rentalIncome            rents less their expenses (a loss negative), from property: no more than five
     *                                full-time employees (s. 125(7) "specified investment business")
     * @param capitalGains            the year's capital gains less capital losses (negative when they exceed),
     *                                the books' gain on disposal equal to the Act's
     * @param activeAssetCapitalGains of {@code capitalGains}, the part from property that was an active asset when
     *                                sold (s. 125(7))
     * @param schedule6               the gains as Schedule 6's parts A, C and D total their rows, in dollars; none:
     *                                {@code capitalGains} one row of Part 4
     * @param ownDispositions         of {@code capitalGains}, the year's own dispositions on a winding-up (its
     *                                investments sold, its subsidiaries' shares disposed of), each a row of its own,
     *                                exact; a request gives none (the calculator works them)
     * @param incomeTaxes             the provision for the year's income taxes (Schedule 1 line 101)
     * @param policyIncomes           the year's s. 148(1) income on each interest in a life insurance policy disposed
     *                                of (WindUpModel.disposed), income from property, each its own source; a request
     *                                gives none (the calculator works them)
     * @param giftedSecuritiesCapitalGains capital gains realized on the donation to a qualified donee of qualifying
     *                                securities (ITA s. 38(a.1)), in addition to {@code capitalGains}
     * @param gainOnDisposalOfAssets  Schedule 1 line 401, the gain on disposing of its assets as the financial
     *                                statements have it, before what the Act does to it (a loss s. 40(3.4) suspends,
     *                                one s. 112(3)(b) reduces); none (with no loss given): the year's gains and gifted
     *                                securities' gains
     * @param lossOnDisposalOfAssets  line 111, the loss on disposing of them as the statements have it; given, the gain
     *                                is nil
     * @param dividendsDeemedGains    of the dividends received, what s. 55(2)(a) deems not a dividend received and (c)
     *                                a gain, which the statements book as the dividend it was (amount A); a request
     *                                gives none (the calculator works it)
     */
    @Builder(toBuilder = true)
    public record Statements(
            BigDecimal businessIncome,
            BigDecimal amortization,
            BigDecimal capitalCostAllowance,
            BigDecimal mealsAndEntertainment,
            BigDecimal longHaulTruckDriverMeals,
            BigDecimal donations,
            BigDecimal deniedPersonalServicesExpenses,
            BigDecimal interest,
            BigDecimal investmentExpenses,
            BigDecimal foreignNonBusinessIncome,
            BigDecimal foreignNonBusinessTaxPaid,
            BigDecimal rentalIncome,
            BigDecimal capitalGains,
            BigDecimal activeAssetCapitalGains,
            Schedule6.@Nullable Parts schedule6,
            List<BigDecimal> ownDispositions,
            BigDecimal incomeTaxes,
            List<UnpaidRemuneration> unpaidRemuneration,
            List<EarlierYearRemuneration> earlierYearsRemunerationPaid,
            List<BigDecimal> policyIncomes,
            BigDecimal giftedSecuritiesCapitalGains,
            @Nullable BigDecimal gainOnDisposalOfAssets,
            @Nullable BigDecimal lossOnDisposalOfAssets,
            BigDecimal dividendsDeemedGains) {

        public Statements {
            dividendsDeemedGains = dividendsDeemedGains == null ? BigDecimal.ZERO : dividendsDeemedGains;
            policyIncomes = List.copyOf(policyIncomes);
            unpaidRemuneration = List.copyOf(unpaidRemuneration);
            ownDispositions = List.copyOf(ownDispositions);
            earlierYearsRemunerationPaid = List.copyOf(earlierYearsRemunerationPaid);
            requireNonNull(businessIncome);
            requireNonNull(amortization);
            requireNonNull(capitalCostAllowance);
            requireNonNull(mealsAndEntertainment);
            requireNonNull(longHaulTruckDriverMeals);
            requireNonNull(donations);
            requireNonNull(deniedPersonalServicesExpenses);
            requireNonNull(interest);
            requireNonNull(investmentExpenses);
            requireNonNull(foreignNonBusinessIncome);
            requireNonNull(foreignNonBusinessTaxPaid);
            requireNonNull(rentalIncome);
            requireNonNull(capitalGains);
            giftedSecuritiesCapitalGains =
                    giftedSecuritiesCapitalGains == null ? BigDecimal.ZERO : giftedSecuritiesCapitalGains;
            requireNonNull(activeAssetCapitalGains);
            requireNonNull(incomeTaxes);
        }

        /**
         * The gain on disposing of its assets as the statements have it (a loss negative): line 401 less line 111 as
         * given, or neither given, its gains and its gifted securities' gains.
         */
        public BigDecimal disposalsOnTheStatements() {
            if (gainOnDisposalOfAssets == null && lossOnDisposalOfAssets == null) {
                return capitalGains.add(giftedSecuritiesCapitalGains);
            }
            return (gainOnDisposalOfAssets == null ? BigDecimal.ZERO : gainOnDisposalOfAssets)
                    .subtract(lossOnDisposalOfAssets == null ? BigDecimal.ZERO : lossOnDisposalOfAssets);
        }

        /**
         * The statements with {@code gain} more of the year's gains (the Act's, Schedule 6's) and {@code books} more of
         * the gain on disposal they book (Schedule 1 lines 401 and 111: a loss before s. 112(3)(b) reduces it): its
         * figure given, moved by it; not, left to the gains where the two are the same, else written as given.
         */
        public Statements withGain(BigDecimal gain, BigDecimal books) {
            var moved = toBuilder().capitalGains(capitalGains.add(gain));
            if (gainOnDisposalOfAssets == null && lossOnDisposalOfAssets == null && books.compareTo(gain) == 0) {
                return moved.build();
            }
            BigDecimal onTheStatements = disposalsOnTheStatements().add(books);
            return moved.gainOnDisposalOfAssets(onTheStatements.signum() >= 0 ? onTheStatements : null)
                    .lossOnDisposalOfAssets(onTheStatements.signum() < 0 ? onTheStatements.negate() : null)
                    .build();
        }

        public static StatementsBuilder builder() {
            return new StatementsBuilder()
                    .businessIncome(BigDecimal.ZERO)
                    .amortization(BigDecimal.ZERO)
                    .capitalCostAllowance(BigDecimal.ZERO)
                    .mealsAndEntertainment(BigDecimal.ZERO)
                    .longHaulTruckDriverMeals(BigDecimal.ZERO)
                    .donations(BigDecimal.ZERO)
                    .deniedPersonalServicesExpenses(BigDecimal.ZERO)
                    .interest(BigDecimal.ZERO)
                    .investmentExpenses(BigDecimal.ZERO)
                    .foreignNonBusinessIncome(BigDecimal.ZERO)
                    .foreignNonBusinessTaxPaid(BigDecimal.ZERO)
                    .rentalIncome(BigDecimal.ZERO)
                    .capitalGains(BigDecimal.ZERO)
                    .giftedSecuritiesCapitalGains(BigDecimal.ZERO)
                    .activeAssetCapitalGains(BigDecimal.ZERO)
                    .ownDispositions(List.of())
                    .incomeTaxes(BigDecimal.ZERO)
                    .unpaidRemuneration(List.of())
                    .earlierYearsRemunerationPaid(List.of())
                    .policyIncomes(List.of());
        }
    }

    /**
     * Salary, wages or other remuneration (not vacation or holiday pay, not deferred under a salary deferral
     * arrangement) the statements expense in the year, unpaid at its end (ITA s. 78(4)).
     *
     * @param paid the day it's paid; empty: not paid
     */
    @Builder(toBuilder = true)
    public record UnpaidRemuneration(
            BigDecimal amount, @Nullable LocalDate paid) {
        public UnpaidRemuneration {
            requireNonNull(amount);
        }
    }

    /**
     * Remuneration the statements of the year ended {@code yearEnd} expensed, unpaid then, paid on
     * {@code paid} (ITA s. 78(4)).
     */
    @Builder(toBuilder = true)
    public record EarlierYearRemuneration(LocalDate yearEnd, BigDecimal amount, LocalDate paid) {
        public EarlierYearRemuneration {
            requireNonNull(amount);
            requireNonNull(paid);
        }
    }

    public enum DividendType {
        ELIGIBLE,
        NON_ELIGIBLE,
        /** ITA s. 83(2): not taxable (Schedule 1 line 402). */
        CAPITAL
    }

    /**
     * A dividend from a taxable Canadian corporation.
     *
     * @param payer     the payer's shares when it was paid; none, the corporation held none of them
     * @param otherPart the rest of the dividend received just before it from the same payer, one dividend of which
     *                  part is designated eligible (s. 89(14)), as a wind-up's s. 84(2) dividend is
     * @param designated a portion of a taxable dividend the payer's trust (the one holding {@code
     *                  payer.votingOwnedByTrust}) received on the payer's share and designated to the corporation under
     *                  s. 104(19): "deemed to be a taxable dividend on the share received by" it, so from the payer, of
     *                  the kind the trust received (s. 89(1) "eligible dividend" (a): the payer's designation), its
     *                  amount what the trust designated
     * @param safeIncome the income s. 55(2.1)(c) and (5)(f)(i)(B) read, "earned or realized by any corporation ... that
     *                  could reasonably be considered to contribute to the capital gain that could be realized on a
     *                  disposition at fair market value, immediately before the dividend, of the share on which the
     *                  dividend is received", given where the dividend is received as part of a series s. 55(2.1)(b)
     *                  describes (the request's {@code safeIncome}: given, s. 55(2) is taken to apply); none: it doesn't.
     *                  The whole row's, its other part's with it
     * @param partIVRefunded of the Part IV in respect of the dividend, what is refunded "as a consequence of the payment
     *                  of a dividend by a corporation where the payment is part of the series" (s. 55(2)); none: nil
     * @param receivedOn the day it was received, a row given its safe income: what s. 55(2)(c) deems a gain is
     *                  "realized on a disposition of a capital property at the time of the payment of the dividend for
     *                  purposes of calculation of the CDA" (Folio S3-F2-C1 ¶1.31.1); none: the year's end
     */
    @Builder(toBuilder = true)
    public record DividendReceived(
            BigDecimal amount,
            DividendType type,
            @Nullable PayerShares payer,
            boolean otherPart,
            boolean designated,
            @Nullable BigDecimal safeIncome,
            @Nullable BigDecimal partIVRefunded,
            @Nullable LocalDate receivedOn) {
        public DividendReceived {
            requireNonNull(amount);
            requireNonNull(type);
        }

        public DividendReceived(BigDecimal amount, DividendType type, @Nullable PayerShares payer, boolean otherPart) {
            this(amount, type, payer, otherPart, false, null, null, null);
        }

        public boolean taxable() {
            return type != DividendType.CAPITAL;
        }

        /**
         * The payer connected with the corporation when it was paid (ITA s. 186(4)). A designated one's too: s.
         * 104(19) deems it a dividend "on the share", so from the payer, and (a) reads s. 186(2)'s control, the trust's
         * voting shares among those of the persons the corporation doesn't deal with at arm's length where it's
         * beneficially interested in the trust (s. 251(1)(b)); (b) asks what "the particular corporation owned", never
         * the trust's shares.
         */
        public boolean connected() {
            return payer != null && payer.connected();
        }

        public static class DividendReceivedBuilder {
            /** The payer's every share held by the corporation, or none of them. */
            public DividendReceivedBuilder connected(boolean connected) {
                return payer(connected ? PayerShares.WHOLLY_HELD : null);
            }
        }
    }

    /**
     * The payer's issued shares, in two classes: those with full voting rights under all circumstances and the rest,
     * each at a fair market value per share (voting rights and all, s. 186(4)(b)(ii)), and what of each the corporation
     * owns; of the voting ones, those of persons related to it, and those of a personal trust, with whether the
     * corporation or a person related to it is beneficially interested in it.
     */
    @Builder(toBuilder = true)
    public record PayerShares(
            BigDecimal votingIssued,
            BigDecimal votingValue,
            BigDecimal otherIssued,
            BigDecimal otherValue,
            BigDecimal votingOwned,
            BigDecimal otherOwned,
            BigDecimal votingOwnedByRelated,
            BigDecimal votingOwnedByTrust,
            boolean trustBeneficiallyInterested) {

        public static final PayerShares WHOLLY_HELD = new PayerShares(
                BigDecimal.ONE,
                BigDecimal.ONE,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ONE,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                false);

        private static final BigDecimal TEN_PERCENT = new BigDecimal("0.1");

        public PayerShares {
            requireNonNull(votingIssued);
            requireNonNull(votingValue);
            requireNonNull(otherIssued);
            requireNonNull(otherValue);
            requireNonNull(votingOwned);
            requireNonNull(otherOwned);
            requireNonNull(votingOwnedByRelated);
            requireNonNull(votingOwnedByTrust);
        }

        /**
         * s. 186(4): (a) controlled by the corporation, which s. 186(2) has as more than 50% of the voting shares
         * belonging to it and the persons it doesn't deal with at arm's length (the related, s. 251(1)(a), and a
         * personal trust it or one of them is beneficially interested in, (b)); or (b) it owns more than 10% of the
         * voting shares (i) and shares worth more than 10% of all the issued shares (ii).
         */
        boolean connected() {
            boolean controlled = votingOwned
                            .add(votingOwnedByRelated)
                            .add(trustBeneficiallyInterested ? votingOwnedByTrust : BigDecimal.ZERO)
                            .multiply(BigDecimal.TWO)
                            .compareTo(votingIssued)
                    > 0;
            BigDecimal value = votingIssued.multiply(votingValue).add(otherIssued.multiply(otherValue));
            BigDecimal owned = votingOwned.multiply(votingValue).add(otherOwned.multiply(otherValue));
            return controlled
                    || (votingOwned.compareTo(votingIssued.multiply(TEN_PERCENT)) > 0
                            && owned.compareTo(value.multiply(TEN_PERCENT)) > 0);
        }
    }

    /**
     * An amount by the taxation year it arose in, counted back from this one (1 is the year just before).
     */
    @With
    @Builder(toBuilder = true)
    public record ByYear(int yearsBefore, BigDecimal amount) {
        public ByYear {
            requireNonNull(amount);
        }
    }

    /**
     * Schedule 4's facts. A claim left out (null) is the most the year can use (the model's convention, the
     * corporation's choice under ITA s. 111(1)).
     *
     * @param nonCapitalLosses          the non-capital losses not yet deducted, by the year each arose in
     * @param capitalLosses             line 200: capital losses carried forward, in full (the net capital loss is
     *                                  half, ITA s. 38(b) and 111(8) "net capital loss"), all of years after 2000
     * @param nonCapitalLossClaim       line 130 (T2 line 331)
     * @param capitalLossClaim          line 225, in full (T2 line 332 is half)
     * @param nonCapitalLossesForPartIV line 135, those claimed against the year's Part IV tax (s. 186(1)(c), (d))
     * @param nonCapitalCarryBack       lines 901 to 903, to the first, second and third previous years
     * @param nonCapitalCarryBackForPartIV lines 911 to 913
     * @param capitalCarryBack          lines 951 to 953, in full
     * @param netCapitalCarryBack       a year's net capital loss carried back to each of them (s. 111(1)(b)), given in
     *                                  place of its line: the line is it in full, at the inclusion rate it is deducted
     *                                  at there (s. 38(a), 111(8) "net capital loss"), in dollars
     * @param nonCapitalLossesCarriedBack of {@code nonCapitalLosses}, a later year's non-capital loss carried back to
     *                                  this one (s. 111(1)(a): "for the 3 preceding taxation years"), the newest of
     *                                  them: a specified future tax consequence for the year (s. 248(1) (a), s.
     *                                  161(7)(a))
     * @param capitalLossesCarriedBack  of {@code capitalLosses}, a later year's capital loss carried back to this one
     *                                  (s. 111(1)(b)), in full: the same
     * @param claimsBefore              with a carry-back, the year's claims as determined before it (s. 89(1)
     *                                  "general rate income pool" A); none given, its claims as given
     * @param nonCapitalTransferred     a subsidiary's non-capital losses deemed its own (s. 88(1.1)(c), (d)) by its
     *                                  year in which each loss year ended, deductible from this year (Schedule 4 line
     *                                  105): a subsidiary outside the request wound up into it last year; one of
     *                                  this year (k = 0, the row keyed by its end) a loss of this year's, on line 105
     *                                  but deducted under Part I only in later years, against Part IV this year (s.
     *                                  186(1)(c)), carried forward with the year's own
     * @param earlierNetCapitalLosses   net capital losses of loss years before last year, each as assessed at its loss
     *                                  year's own inclusion rate (s. 111(1.1)(a) C), beside {@code capitalLosses}
     *                                  (last year's, at one half)
     * @param netCapitalLossesTransferred a subsidiary's net capital losses deemed its own by s. 88(1.2), deductible
     *                                  from this year: each for its taxation year in which the subsidiary's loss year
     *                                  ended ({@code yearsBefore} k ≥ 1, TaxationYears), with the subsidiary's rate
     *                                  for its loss year, beside its own of the same years (line 205 in full). The
     *                                  model reads the corporation's fraction for that year, not the subsidiary's
     *                                  (NetCapitalLosses#rateOfTheYear). Drawn, a subsidiary outside the request wound
     *                                  up into it last year (the request's {@code woundUpSubsidiary.netCapitalLosses},
     *                                  by those years' last days), at one half; a group's subsidiary's
     *                                  (CorporateTaxGroup) at its own rates
     * @param netCapitalLossesReceived  a group's subsidiary's net capital losses deemed its own by s. 88(1.2) that this
     *                                  year can't deduct: all of them where the winding-up commenced in it (deductible
     *                                  only "for any taxation year commencing after the commencement"), else those
     *                                  deemed of this year ({@code yearsBefore} 0); carried to next year's opening row
     *                                  ({@code woundUpSubsidiaries[].netCapitalLosses}) by the year each is deemed of;
     *                                  one deemed of the corporation's next year ({@code yearsBefore} −1) too, its
     *                                  subsidiary's loss year ending after this year's end
     * @param nonCapitalReceived        the same for a group's subsidiary's non-capital losses (s. 88(1.1)(c), (d)):
     *                                  those this year can't deduct, carried to next year's row
     *                                  ({@code woundUpSubsidiaries[].nonCapitalLosses}) by the year each is deemed of
     *                                  (k ≥ 1, 0 or −1)
     * @param windingUpCommenced        when the winding-up of the subsidiary outside the request whose loss is deemed
     *                                  of this year commenced: the loss is carried back only to a year that commenced
     *                                  after it (s. 88(1.1)(c), (d), (1.2)); none, to none
     * @param receivedOfTheYear         of the losses deemed of this year, the part a group's subsidiary passed, with the
     *                                  day its own winding-up commenced, which alone sets the years it reaches (each
     *                                  subsidiary's "commencement of the winding-up"); none where it passed none
     */
    @Builder(toBuilder = true)
    public record Losses(
            List<ByYear> nonCapitalLosses,
            BigDecimal capitalLosses,
            BigDecimal nonCapitalLossesCarriedBack,
            BigDecimal capitalLossesCarriedBack,
            @Nullable BigDecimal nonCapitalLossClaim,
            @Nullable BigDecimal capitalLossClaim,
            BigDecimal nonCapitalLossesForPartIV,
            List<BigDecimal> nonCapitalCarryBack,
            List<BigDecimal> nonCapitalCarryBackForPartIV,
            List<BigDecimal> capitalCarryBack,
            List<BigDecimal> netCapitalCarryBack,
            @Nullable ClaimsBefore claimsBefore,
            List<ByYear> nonCapitalTransferred,
            BigDecimal nonCapitalLossesCarriedBackForPartIV,
            List<NetCapitalLoss> earlierNetCapitalLosses,
            List<NetCapitalLoss> netCapitalLossesTransferred,
            List<NetCapitalLoss> netCapitalLossesReceived,
            List<ByYear> nonCapitalReceived,
            @Nullable LocalDate windingUpCommenced,
            @Nullable ReceivedOfTheYear receivedOfTheYear) {

        public Losses {
            nonCapitalReceived = nonCapitalReceived == null ? List.of() : List.copyOf(nonCapitalReceived);
            earlierNetCapitalLosses = List.copyOf(earlierNetCapitalLosses);
            netCapitalLossesTransferred = List.copyOf(netCapitalLossesTransferred);
            netCapitalLossesReceived = List.copyOf(netCapitalLossesReceived);
            nonCapitalTransferred = List.copyOf(nonCapitalTransferred);
            nonCapitalLosses = List.copyOf(nonCapitalLosses);
            requireNonNull(capitalLosses);
            requireNonNull(nonCapitalLossesCarriedBack);
            nonCapitalLossesCarriedBackForPartIV = nonCapitalLossesCarriedBackForPartIV == null
                    ? BigDecimal.ZERO
                    : nonCapitalLossesCarriedBackForPartIV;
            requireNonNull(capitalLossesCarriedBack);
            requireNonNull(nonCapitalLossesForPartIV);
            nonCapitalCarryBack = List.copyOf(nonCapitalCarryBack);
            nonCapitalCarryBackForPartIV = List.copyOf(nonCapitalCarryBackForPartIV);
            capitalCarryBack = List.copyOf(capitalCarryBack);
            netCapitalCarryBack = List.copyOf(netCapitalCarryBack);
        }

        public static LossesBuilder builder() {
            List<BigDecimal> none = List.of(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
            return new LossesBuilder()
                    .nonCapitalLosses(List.of())
                    .capitalLosses(BigDecimal.ZERO)
                    .nonCapitalLossesCarriedBack(BigDecimal.ZERO)
                    .nonCapitalLossesCarriedBackForPartIV(BigDecimal.ZERO)
                    .capitalLossesCarriedBack(BigDecimal.ZERO)
                    .nonCapitalLossesForPartIV(BigDecimal.ZERO)
                    .nonCapitalCarryBack(none)
                    .nonCapitalCarryBackForPartIV(none)
                    .capitalCarryBack(none)
                    .netCapitalCarryBack(none)
                    .nonCapitalTransferred(List.of())
                    .earlierNetCapitalLosses(List.of())
                    .netCapitalLossesTransferred(List.of())
                    .netCapitalLossesReceived(List.of())
                    .nonCapitalReceived(List.of());
        }
    }

    /**
     * A group's subsidiary's losses deemed of the parent's year (s. 88(1.1)(c), (d), (1.2)), already among its {@code
     * nonCapitalTransferred} and {@code netCapitalLossesTransferred} at {@code yearsBefore} 0: the non-capital in
     * dollars and the net capital loss itself, and the day the subsidiary's winding-up commenced; plus any non-capital
     * loss whose subsidiary loss year ended in this year but was elected to {@code yearsBefore} 1 under s. 88(1.1)(f)
     * (still a loss of this year for Part IV lines 912 and 913).
     */
    public record ReceivedOfTheYear(
            LocalDate commenced,
            BigDecimal nonCapital,
            BigDecimal netCapital,
            BigDecimal nonCapitalElectedFromTheYear) {
        public ReceivedOfTheYear(LocalDate commenced, BigDecimal nonCapital, BigDecimal netCapital) {
            this(commenced, nonCapital, netCapital, BigDecimal.ZERO);
        }

        @SuppressWarnings("ConstantValue")
        public ReceivedOfTheYear {
            requireNonNull(commenced);
            requireNonNull(nonCapital);
            requireNonNull(netCapital);
            nonCapitalElectedFromTheYear =
                    nonCapitalElectedFromTheYear == null ? BigDecimal.ZERO : nonCapitalElectedFromTheYear;
        }
    }

    /**
     * A loss year's net capital loss carried in (s. 111(8) "net capital loss"), as assessed: its allowable part at the
     * loss year's inclusion rate, {@code yearsBefore} k ≥ 2 (TaxationYears; last year's is {@code capitalLosses}), k ≥ 0
     * for one a subsidiary's winding-up passes (s. 88(1.2)).
     */
    @Builder(toBuilder = true)
    public record NetCapitalLoss(int yearsBefore, BigDecimal amount, BigDecimal inclusionRate) {
        public NetCapitalLoss {
            requireNonNull(amount);
            requireNonNull(inclusionRate);
        }
    }

    /**
     * A year's claims before the later years' losses carried back to it: Schedule 2 line 260, Schedule 4 line 130 and
     * line 225 (in full).
     */
    @Builder(toBuilder = true)
    public record ClaimsBefore(BigDecimal donations, BigDecimal nonCapitalLosses, BigDecimal capitalLosses) {
        public ClaimsBefore {
            requireNonNull(donations);
            requireNonNull(nonCapitalLosses);
            requireNonNull(capitalLosses);
        }
    }

    /**
     * Schedule 2's facts: gifts of money to qualified donees (ITA s. 110.1(1)(a)), none of property.
     *
     * @param carriedForward gifts of earlier years not yet deducted, by the year each was made
     * @param claim          line 260; left out, the most the year can use (the model's convention)
     */
    @Builder(toBuilder = true)
    public record Gifts(
            List<ByYear> carriedForward, @Nullable BigDecimal claim) {
        public Gifts {
            carriedForward = List.copyOf(carriedForward);
        }

        public static GiftsBuilder builder() {
            return new GiftsBuilder().carriedForward(List.of());
        }
    }

    /**
     * The business limit's facts (ITA s. 125(2) to (5.1), Schedule 23, T2 lines 410 to 428 and 490 to 515, Schedule
     * 7's Part 7). The year before is the one that ended in the calendar year before, but for a second year ending in
     * the calendar year ({@link CorporateTaxCase#secondYearInTheCalendarYear}), whose year before ended in this one:
     * s. 125(5.1)(a)(iii) and (b) then read the years that ended in the calendar year before, the
     * {@code ...CalendarYearBefore} facts, and s. 125(5)(a) the first year's limit.
     *
     * @param associated            associated this year with another Canadian-controlled private corporation
     * @param associatedLastYear    associated with any corporation in the year before
     * @param agreementShare        Schedule 23's column 5 for this corporation; null, no agreement filed
     * @param agreementTotal        the agreement's column 5 for all its corporations
     * @param taxableCapitalLastYear the corporation's taxable capital employed in Canada for the year before
     *                              (Schedule 33 line 690 of that year)
     * @param associatesTaxableCapital the associates' taxable capital employed in Canada, each for its last year
     *                              ended in the calendar year before (s. 125(5.1)(a) C(iii))
     * @param adjustedAggregateInvestmentIncomeLastYear Schedule 7 line 745 of the corporation's year before
     * @param associatesAdjustedAggregateInvestmentIncome the associates' line 745, each for its years ended in the
     *                              calendar year before (s. 125(5.1)(b) E)
     * @param businessLimitAssignments T2 page 5's rows, by the recipient's id (s. 125(3.2)): line 515 their total
     * @param incomeFromPrivateCorporations Schedule 7 Part 7's rows, by the payer's id: line 610 each, its business's
     *                              income from services or property to a private corporation described in s. 125(7)
     *                              "specified corporate income" (a)(i), included in {@code Statements.businessIncome};
     *                              from a payer outside the request, what it assigns (line 620) with its facts; from
     *                              one in the request, none given (CorporateTaxGroup#member fills line 620 from the
     *                              payer's row)
     * @param firstYearBusinessLimit s. 125(5)(a)(i): its business limit under s. 125(3) for its first taxation year
     *                              ending in the calendar year in which it was associated with a corporation it is
     *                              associated with in this one (that year's Schedule 23 column 6, in dollars); null,
     *                              no such year. Read only for an associated second year in the calendar year
     * @param earlierYearsAdjustedAggregateInvestmentIncome line 745 of its years before the year before that ended in
     *                              the same calendar year as the year before (s. 125(5.1)(b) E: "each taxation year")
     * @param taxableCapitalCalendarYearBefore a second year in the calendar year's: its taxable capital employed in
     *                              Canada for its last year that ended in the calendar year before (s.
     *                              125(5.1)(a)(iii))
     * @param adjustedAggregateInvestmentIncomeCalendarYearBefore a second year in the calendar year's: the total of
     *                              line 745 of its years that ended in the calendar year before (s. 125(5.1)(b) E)
     */
    @Builder(toBuilder = true)
    public record Association(
            boolean associated,
            boolean associatedLastYear,
            @Nullable BigDecimal agreementShare,
            BigDecimal agreementTotal,
            BigDecimal taxableCapitalLastYear,
            BigDecimal associatesTaxableCapital,
            BigDecimal adjustedAggregateInvestmentIncomeLastYear,
            BigDecimal associatesAdjustedAggregateInvestmentIncome,
            Map<String, BusinessLimitAssignments.Assignment> businessLimitAssignments,
            Map<String, BusinessLimitAssignments.Received> incomeFromPrivateCorporations,
            @Nullable BigDecimal firstYearBusinessLimit,
            BigDecimal earlierYearsAdjustedAggregateInvestmentIncome,
            BigDecimal taxableCapitalCalendarYearBefore,
            BigDecimal adjustedAggregateInvestmentIncomeCalendarYearBefore) {

        public Association {
            earlierYearsAdjustedAggregateInvestmentIncome = earlierYearsAdjustedAggregateInvestmentIncome == null
                    ? BigDecimal.ZERO
                    : earlierYearsAdjustedAggregateInvestmentIncome;
            taxableCapitalCalendarYearBefore =
                    taxableCapitalCalendarYearBefore == null ? BigDecimal.ZERO : taxableCapitalCalendarYearBefore;
            adjustedAggregateInvestmentIncomeCalendarYearBefore =
                    adjustedAggregateInvestmentIncomeCalendarYearBefore == null
                            ? BigDecimal.ZERO
                            : adjustedAggregateInvestmentIncomeCalendarYearBefore;
            requireNonNull(agreementTotal);
            requireNonNull(taxableCapitalLastYear);
            requireNonNull(associatesTaxableCapital);
            requireNonNull(adjustedAggregateInvestmentIncomeLastYear);
            requireNonNull(associatesAdjustedAggregateInvestmentIncome);
            businessLimitAssignments = businessLimitAssignments == null
                    ? Map.of()
                    : java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(businessLimitAssignments));
            incomeFromPrivateCorporations = incomeFromPrivateCorporations == null
                    ? Map.of()
                    : java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(incomeFromPrivateCorporations));
        }

        /** Schedule 7 line 615: its rows' line 610, in total. */
        public BigDecimal incomeFromHeldPrivateCorporations() {
            return Amounts.sum(incomeFromPrivateCorporations.values().stream()
                    .map(BusinessLimitAssignments.Received::income)
                    .toList());
        }

        /** Schedule 7 line 625: what its rows' payers assign it (line 620 each), in total. */
        public BigDecimal businessLimitAssignedToIt() {
            return Amounts.sum(Amounts.lines(incomeFromPrivateCorporations.values().stream()
                    .map(r -> r.businessLimitAssigned() == null ? BigDecimal.ZERO : r.businessLimitAssigned())
                    .toList()));
        }

        /** T2 line 515: line 505 of its rows, each as the form files it, in dollars (half up), in total. */
        public BigDecimal businessLimitItAssigns() {
            return Amounts.sum(Amounts.lines(businessLimitAssignments.values().stream()
                    .map(BusinessLimitAssignments.Assignment::amount)
                    .toList()));
        }

        public static AssociationBuilder builder() {
            return new AssociationBuilder()
                    .agreementTotal(BigDecimal.ZERO)
                    .taxableCapitalLastYear(BigDecimal.ZERO)
                    .associatesTaxableCapital(BigDecimal.ZERO)
                    .adjustedAggregateInvestmentIncomeLastYear(BigDecimal.ZERO)
                    .associatesAdjustedAggregateInvestmentIncome(BigDecimal.ZERO)
                    .businessLimitAssignments(Map.of())
                    .incomeFromPrivateCorporations(Map.of())
                    .earlierYearsAdjustedAggregateInvestmentIncome(BigDecimal.ZERO)
                    .taxableCapitalCalendarYearBefore(BigDecimal.ZERO)
                    .adjustedAggregateInvestmentIncomeCalendarYearBefore(BigDecimal.ZERO);
        }
    }

    /**
     * Schedule 33's lines at the year's end (ITA s. 181.2(3), (4)), with no partnership interest and no corporation
     * exempt from Part I.3 among those it holds.
     */
    @Form("SCHEDULE_33")
    @Builder(toBuilder = true)
    public record BalanceSheet(
            @Line("101") BigDecimal reserves,
            @Line("103") BigDecimal capitalStock,
            @Line("104") BigDecimal retainedEarnings,
            @Line("105") BigDecimal contributedSurplus,
            @Line("106") BigDecimal otherSurpluses,
            @Line("107") BigDecimal deferredForeignExchangeGains,
            @Line("108") BigDecimal loansAndAdvances,
            @Line("109") BigDecimal bondsAndMortgages,
            @Line("110") BigDecimal dividendsDeclaredUnpaid,
            @Line("111") BigDecimal otherIndebtedness,
            @Line("121") BigDecimal deferredTaxDebit,
            @Line("122") BigDecimal deficit,
            @Line("124") BigDecimal deferredForeignExchangeLosses,
            @Line("401") BigDecimal sharesOfOtherCorporations,
            @Line("402") BigDecimal loansToOtherCorporations,
            @Line("403") BigDecimal bondsOfOtherCorporations,
            @Line("404") BigDecimal financialInstitutionLongTermDebt,
            @Line("405") BigDecimal dividendsReceivable) {

        public BalanceSheet {
            requireNonNull(reserves);
            requireNonNull(capitalStock);
            requireNonNull(retainedEarnings);
            requireNonNull(contributedSurplus);
            requireNonNull(otherSurpluses);
            requireNonNull(deferredForeignExchangeGains);
            requireNonNull(loansAndAdvances);
            requireNonNull(bondsAndMortgages);
            requireNonNull(dividendsDeclaredUnpaid);
            requireNonNull(otherIndebtedness);
            requireNonNull(deferredTaxDebit);
            requireNonNull(deficit);
            requireNonNull(deferredForeignExchangeLosses);
            requireNonNull(sharesOfOtherCorporations);
            requireNonNull(loansToOtherCorporations);
            requireNonNull(bondsOfOtherCorporations);
            requireNonNull(financialInstitutionLongTermDebt);
            requireNonNull(dividendsReceivable);
        }

        public static BalanceSheetBuilder builder() {
            BigDecimal z = BigDecimal.ZERO;
            return new BalanceSheetBuilder()
                    .reserves(z)
                    .capitalStock(z)
                    .retainedEarnings(z)
                    .contributedSurplus(z)
                    .otherSurpluses(z)
                    .deferredForeignExchangeGains(z)
                    .loansAndAdvances(z)
                    .bondsAndMortgages(z)
                    .dividendsDeclaredUnpaid(z)
                    .otherIndebtedness(z)
                    .deferredTaxDebit(z)
                    .deficit(z)
                    .deferredForeignExchangeLosses(z)
                    .sharesOfOtherCorporations(z)
                    .loansToOtherCorporations(z)
                    .bondsOfOtherCorporations(z)
                    .financialInstitutionLongTermDebt(z)
                    .dividendsReceivable(z);
        }
    }

    /**
     * ITA s. 125(7) "personal services business": the law's questions about the corporation's business.
     *
     * @param incorporatedEmployee an individual performing its services, or a person related to them, is a specified
     *                             shareholder, and the individual would reasonably be regarded as an officer or
     *                             employee of those served but for the corporation
     * @param moreThanFiveFullTimeEmployees employed in the business throughout the year (para. (c))
     * @param paidByAssociatedCorporation   for the services, by a corporation associated with it in the year (para.
     *                             (d))
     */
    @Builder(toBuilder = true)
    public record PersonalServices(
            boolean incorporatedEmployee, boolean moreThanFiveFullTimeEmployees, boolean paidByAssociatedCorporation) {

        public boolean personalServicesBusiness() {
            return incorporatedEmployee && !moreThanFiveFullTimeEmployees && !paidByAssociatedCorporation;
        }
    }
}
