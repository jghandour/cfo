package com.jagsits.financial.common.specification.corporate;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * A Canadian-controlled private corporation's T2 for a taxation year worked from the law, independently of the
 * engine, schedule by schedule ({@link T2}).
 *
 * <p>Sources (read 2026-11-07): the Income Tax Act's ss. 3, 18(1)(p), 38, 67.1, 104(19), 110.1, 111, 112, 123 to 126, 125(1)(a)(i)(C),
 * 129(4), 129(6), 181.2, 256 and 257, and the Income Tax Regulations' ss. 402 (all taxable income earned in the one
 * province) and 8601
 * (so the abatement's and Schedule 33's proportions are one), as stored in src/test/resources/law (current to
 * 2026-10-19); the T2 (10/2026), its Schedules 1, 2, 4, 7, 23 and 33 and Guide T4012 as stored in
 * src/test/resources/forms.
 *
 * <p>Facts the case can't express, so the model assumes them: a corporation that is a Canadian-controlled private
 * corporation throughout the year, resident in Canada, with one permanent establishment, in the province; one
 * taxation year ending in the calendar year; no partnership, trust interest, farming, resource, SR&amp;ED, foreign
 * affiliate or foreign business income; no allowable business investment loss, Part VI.1 tax or acquisition of
 * control; gifts of money only; the books' amounts the Act's but where Schedule 1 adjusts them; the year's capital
 * gains and losses netted (no listed personal property); all losses of years whose capital gains inclusion was one
 * half; foreign income from one country, no share of a foreign affiliate's; the investment expenses all the interest's; the
 * rents from a business with no more than five full-time employees; no exempt income; no business limit allocated by
 * the Minister (s. 125(4)) for associates that filed no agreement.
 *
 * <p>What the year leaves, beside the return: next year's opening ({@link OpeningModel}), the wind-up ({@link
 * WindUpModel}: ss. 84(2), 83(2), 89(14), 129(1)), and, read with the corporation's associates ({@link
 * CorporateTaxGroup}), the payments ({@link PaymentsModel}: ss. 157, 248(1) "balance-due day", Reg. 5301, Interpretation
 * Act ss. 26, 28, 35(1), Ontario's Taxation Act, 2007 s. 116). Facts the request can't express there: an associate's
 * outside the request, its taxable income this year and last, its business limit last year and its taxable capital this
 * year (s. 157(1.3)(b), (1.4)(b), s. 248(1) "balance-due day" (d)(i)(C)(II)); the year before's length (Reg. 5301(1))
 * and the year before that's figures (last year's own balance-due day); whether a short year is the corporation's
 * first; a province's non-juridical days (Interpretation Act s. 35(1) "holiday" (a)); a subsidiary winding up with it.
 */
public final class CorporateTaxModel {

    private CorporateTaxModel() {}

    private static final java.util.regex.Pattern FIGURES =
            java.util.regex.Pattern.compile("model (-?[0-9.]+).*engine (-?[0-9.]+)");

    /**
     * A survey's difference ({@code "...: model M ..., engine E"}) kept in {@code largest} by its field where its gap is
     * the field's largest yet, for the tally (docs/roadmap.md Next #1, the limit settled from each field's gaps).
     */
    public static void largestGap(Map<String, BigDecimal> largest, String field, String difference) {
        var figures = FIGURES.matcher(difference);
        if (figures.find()) {
            BigDecimal gap = new BigDecimal(figures.group(1))
                    .subtract(new BigDecimal(figures.group(2)))
                    .abs();
            largest.merge(field, gap, BigDecimal::max);
        }
    }

    public static T2 file(CorporateTaxCase c) {
        if (c.windUp() == null) {
            return withOpening(carryingOn(c));
        }
        var woundUp = WindUpModel.of(c, CorporateTaxModel::carryingOn);
        var t2 = withOpening(woundUp.t2().toBuilder().windUp(woundUp.lines()).build());
        var f = c.windUp();
        if (f.parent().isEmpty()) {
            return t2;
        }
        return t2.toBuilder()
                .windUp(t2.windUp().toBuilder()
                        .transferred(WindUpModel.Transferred.of(
                                t2,
                                f.intoParent() || !f.sharesDistributed().isEmpty(),
                                k -> k <= CorporateTaxLaw.nonCapitalLossYears(Vintages.nextYearsLossYear(c, k))))
                        .build())
                .build();
    }

    /** A winding-up case's payouts that pay themselves out, smallest first (WindUpModel.payouts). */
    public static List<BigDecimal> payouts(CorporateTaxCase c) {
        return WindUpModel.payouts(c, CorporateTaxModel::carryingOn);
    }

    /**
     * {@code taken} tried a dollar more (WindUpModel.dollarMore): the payout kept, or none; the shares at death
     * calculator's search, where its request names no payout.
     */
    public static @Nullable BigDecimal dollarMore(CorporateTaxCase c, BigDecimal taken) {
        return WindUpModel.dollarMore(c, CorporateTaxModel::carryingOn, taken);
    }

    /** The payout a winding-up case settles on from {@code from} (WindUpModel.settledFrom), or none. */
    public static @Nullable BigDecimal settledFrom(CorporateTaxCase c, BigDecimal from) {
        return WindUpModel.settledFrom(c, CorporateTaxModel::carryingOn, from);
    }

    /** What a winding-up case has less the year's tax and the payout (WindUpModel.WoundUp.undistributed). */
    public static BigDecimal undistributed(CorporateTaxCase c) {
        return WindUpModel.of(c, CorporateTaxModel::carryingOn).undistributed();
    }

    /** The field refused for a s. 20(12) claim: past the tax paid, or with no foreign income. */
    public static final String FOREIGN_TAX_DEDUCTION = "claims.foreignNonBusinessIncomeTaxDeducted";

    /** Paying by the estimate (s. 157(1)(a)(i), (1.1)(a)(i)) with none given. */
    public static final String ESTIMATED_TAX = "estimatedTax";

    /** The province's the same (Ontario's s. 116(1), (1.1) para. 1 i). */
    public static final String PROVINCIAL_ESTIMATED_TAX = "provincialInstalments.estimatedTax";

    /** Paying by s. 157(1)(a)(iii) (or (1.1)(a)(iii)) with no second instalment base given. */
    public static final String SECOND_INSTALMENT_BASE = "opening.secondInstalmentBase";

    /** The province's the same (Ontario's s. 116(1), (1.1) para. 1 iii). */
    public static final String PROVINCIAL_SECOND_INSTALMENT_BASE = "opening.provincialSecondInstalmentBase";

    /** The province's instalment option differing from the federal one where its Act requires matching (Ontario s. 116(4)). */
    public static final String PROVINCIAL_INSTALMENT_OPTION = "provincialInstalments.instalmentOption";

    /**
     * A connected payer's dividends received past what it paid as taxable dividends in its taxation year (Schedule 3's
     * G past its I, s. 186(1)(b)): the payer's figures as the request gives them, at the dividend's number in the
     * request ({@link InvestmentIncomeModel#receivedPastPaid}).
     */
    public static String receivedPastPaid(int dividend) {
        return "dividendsReceived[" + dividend + "].payer.taxableDividendsPaid";
    }

    /** s. 185.1(2)'s election by original dividend, which a designation (c) describes can't take. */
    public static final String EXCESSIVE_DESIGNATION_CLAIMS = "excessiveDesignationClaims";

    /** s. 185.1(2)'s election as the year's line 180, the same. */
    public static final String EXCESSIVE_DESIGNATION_ELECTED = "excessiveDesignationElected";

    /** The wind-up's payout refused: on an s. 88(1) distribution, or not all it has. */
    public static final String FUNDS_DISTRIBUTED = "windUp.fundsDistributed";

    /** The wind-up's capital dividend elected refused: on an s. 88(1) distribution, or past the deemed dividend. */
    public static final String CAPITAL_DIVIDEND_ELECTED = "windUp.capitalDividendElected";

    /** The wind-up's designation refused: past the s. 84(2) dividend less its capital dividend. */
    public static final String ELIGIBLE_DESIGNATED = "windUp.eligibleDividendDesignated";

    /**
     * What a request with the case's elections is refused for, each {@code <field>}, the payout's with the
     * amount undistributed ({@code <field> <amount>}, positive where it distributes less than it has), none for a case
     * the law answers. The request's own first: s. 20(12) deducts "any amount that the taxpayer claims that does not
     * exceed the non-business-income tax paid ... in respect of that income" (the claim as written, in dollars), so
     * none with no foreign income; s. 157(1)(a)(i) and the province's (i) pay by "the amounts estimated", so an estimate
     * is given with them, and (iii) "its second instalment base", so that is given with it; s. 185.1(2) elects on a
     * designation "not described in paragraph (1)(b)", so none under s. 89(1) (c); s. 88(1)(d.1): a subsidiary distributing on its winding-up into its parent pays no
     * s. 84(2) dividend, so names no funds distributed. Then, the year worked, those its figures make: a winding-up
     * distributes all it has (s. 84(2)), and s. 89(14) designates "a portion of a dividend", the taxable part.
     */
    public static List<String> refusals(CorporateTaxCase c) {
        var given = refusedAsGiven(c);
        if (!given.isEmpty()) {
            return given;
        }
        var before = refusedBeforeTheYear(c);
        return before.isEmpty() ? refusedOnTheYear(c) : before;
    }

    /**
     * {@link #refusals}' read from the request alone once none as given is made, before the year is worked: the wind-up's
     * reading its parent ({@link WindUpModel#refusalsReadingTheParent}); where there are any, none of {@link
     * #refusedOnTheYear}'s is made beside them.
     */
    public static List<String> refusedBeforeTheYear(CorporateTaxCase c) {
        var w = c.windUp();
        return w == null ? List.of() : WindUpModel.refusalsReadingTheParent(w);
    }

    /**
     * {@link #refusals}' of the request as given, before the year is worked: where there are any, the calculator works
     * no year, so none of {@link #refusedOnTheYear}'s is made beside them.
     */
    public static List<String> refusedAsGiven(CorporateTaxCase c) {
        var refused = new java.util.ArrayList<String>();
        BigDecimal deduction = Schedule1.foreignTaxDeduction(c);
        var s = c.statements();
        if (deduction.signum() > 0
                && (s.foreignNonBusinessIncome().signum() == 0
                        || deduction.compareTo(s.foreignNonBusinessTaxPaid()) > 0)) {
            refused.add(FOREIGN_TAX_DEDUCTION);
        }
        var p = c.payments();
        if (p.option() == PaymentsModel.Option.ESTIMATED_TAX && p.estimatedTax() == null) {
            refused.add(ESTIMATED_TAX);
        }
        if (p.option() == PaymentsModel.Option.SECOND_AND_FIRST_INSTALMENT_BASES && p.secondInstalmentBase() == null) {
            refused.add(SECOND_INSTALMENT_BASE);
        }
        if (p.provincialOption() == PaymentsModel.Option.ESTIMATED_TAX && p.provincialEstimatedTax() == null) {
            refused.add(PROVINCIAL_ESTIMATED_TAX);
        }
        if (p.provincialOption() == PaymentsModel.Option.SECOND_AND_FIRST_INSTALMENT_BASES
                && p.provincialSecondInstalmentBase() == null) {
            refused.add(PROVINCIAL_SECOND_INSTALMENT_BASE);
        }
        refused.addAll(TaxationYears.refusals(c));
        InvestmentIncomeModel.receivedPastPaid(c).forEach(d -> refused.add(receivedPastPaid(d)));
        int row = 0;
        for (var d : c.dividendsReceived()) {
            if (d.otherPart()) {
                continue;
            }
            // s. 104(19) designates "a portion of a taxable dividend"; s. 104(20)'s designation of other dividends is
            // for other purposes (not s. 83(2) or the account), so a capital dividend paid out is no dividend received.
            if (d.designated() && !d.taxable()) {
                refused.add("dividendsReceived[" + row + "].dividends.capital");
            }
            row++;
        }
        var associatedRows = c.fromAssociatedCorporations();
        if (!associatedRows.isEmpty()) {
            if (!c.association().associated()) {
                for (int j = 0; j < associatedRows.size(); j++) {
                    refused.add("fromAssociatedCorporations[" + j + "].payerId");
                }
            }
            BigDecimal portions = Amounts.sum(associatedRows.stream()
                    .map(CorporateTaxCase.FromAssociatedCorporation::deductiblePortion)
                    .toList());
            BigDecimal expenses = Amounts.sum(associatedRows.stream()
                    .map(CorporateTaxCase.FromAssociatedCorporation::expenses)
                    .toList());
            if (portions.compareTo(s.interest().add(c.slipInterest())) > 0
                    || expenses.compareTo(s.investmentExpenses()) > 0) {
                refused.add("fromAssociatedCorporations");
            }
        }
        var grip = c.generalRateIncomePool();
        if (grip.artificial()) {
            // s. 185.1(2): "an excessive eligible dividend designation that is not described in paragraph (1)(b)".
            if (!grip.claims().isEmpty()) {
                refused.add(EXCESSIVE_DESIGNATION_CLAIMS);
            }
            if (grip.electedOrdinary().signum() > 0) {
                refused.add(EXCESSIVE_DESIGNATION_ELECTED);
            }
        }
        var w = c.windUp();
        if (w != null) {
            refused.addAll(WindUpModel.refusals(w, c.taxYearEnd()));
        }
        if (w != null && w.intoParent()) {
            if (w.fundsDistributed() != null) {
                refused.add(FUNDS_DISTRIBUTED);
            }
            if (w.capitalDividendLimit() != null) {
                refused.add(CAPITAL_DIVIDEND_ELECTED);
            }
            if (w.eligibleDividendDesignated() != null) {
                refused.add(ELIGIBLE_DESIGNATED);
            }
        }
        return refused;
    }

    /**
     * {@link #refusals}' the year worked makes, all together: the Part IV refunded in the series past the Part IV or
     * with no safe income, the bump's designations past their limits, and the payout's elections and amount (the preceding years' carry-backs are {@link PrecedingYearsModel}'s, made with them).
     */
    public static List<String> refusedOnTheYear(CorporateTaxCase c) {
        var refused = new java.util.ArrayList<String>(SafeIncomeModel.refusals(c));
        var w = c.windUp();
        if (w != null) {
            refused.addAll(WindUpModel.bumpRefusals(c));
        }
        if (refused.stream().anyMatch(f -> f.startsWith("windUp.")) || w == null || w.intoParent()) {
            return refused;
        }
        BigDecimal payout = w.fundsDistributed();
        if (payout == null) {
            return refused;
        }
        var dividends = WindUpModel.dividends(c, payout);
        BigDecimal capitalElected = w.capitalDividendLimit();
        if (capitalElected != null && capitalElected.compareTo(dividends.deemed()) > 0) {
            refused.add(CAPITAL_DIVIDEND_ELECTED);
        }
        BigDecimal designated = w.eligibleDividendDesignated();
        if (designated != null && designated.compareTo(dividends.deemed().subtract(dividends.capital())) > 0) {
            refused.add(ELIGIBLE_DESIGNATED);
        }
        String undistributed = Amounts.cents(undistributed(c));
        if (new BigDecimal(undistributed).signum() != 0) {
            refused.add(FUNDS_DISTRIBUTED + " " + undistributed);
        }
        return refused;
    }

    /**
     * The warning the case's claims bring, as {@code WARNING.<code>} and the amount: line 632's claim past the most s.
     * 126(1) allows, by how much. A s. 20(12) claim typed in cents is compared at Schedule 1 line 407, the dollar taken:
     * its AMOUNT_TAKEN_AT_FORM_PRECISION is the endpoint's, which the comparison's call past the normalizer doesn't see.
     */
    public static Map<String, String> warnings(CorporateTaxCase c, T2 t2) {
        var warnings = new LinkedHashMap<String, String>();
        BigDecimal past = t2.schedule21().pastTheLimit();
        if (past.signum() > 0) {
            warnings.put(PAST_THE_LIMIT, Amounts.cents(past));
        }
        var s4 = t2.schedule4();
        if (s4.nonCapitalCarryBackCut().signum() > 0) {
            warnings.put(CARRY_BACK_PAST_THE_NON_CAPITAL_LOSS, Amounts.cents(s4.nonCapitalCarryBackCut()));
        }
        if (s4.partIVCarryBackCut().signum() > 0) {
            warnings.put(CARRY_BACK_PAST_THE_LOSS_FOR_PART_IV, Amounts.cents(s4.partIVCarryBackCut()));
        }
        if (s4.capitalCarryBackCut().signum() > 0) {
            warnings.put(CARRY_BACK_PAST_THE_CAPITAL_LOSS, Amounts.cents(s4.capitalCarryBackCut()));
        }
        return warnings;
    }

    public static final String PAST_THE_LIMIT = "WARNING.FOREIGN_TAX_CREDIT_PAST_THE_LIMIT";

    /**
     * Design A9: a carry-back asked past the year's loss (s. 111(1)(a), (b): "to the extent" of the loss) is granted
     * in the lines' order up to it, and the response warns, per kind (lines 901 to 903, 911 to 913, 951 to 953), with
     * the amount cut.
     */
    public static final String CARRY_BACK_PAST_THE_NON_CAPITAL_LOSS =
            "WARNING.LOSS_CARRYBACK_PAST_THE_LOSS.NON_CAPITAL";

    public static final String CARRY_BACK_PAST_THE_LOSS_FOR_PART_IV =
            "WARNING.LOSS_CARRYBACK_PAST_THE_LOSS.NON_CAPITAL_FOR_PART_IV";

    public static final String CARRY_BACK_PAST_THE_CAPITAL_LOSS = "WARNING.LOSS_CARRYBACK_PAST_THE_LOSS.CAPITAL";

    private static T2 withOpening(T2 t2) {
        return t2.toBuilder().opening(OpeningModel.of(t2)).build();
    }

    static T2 carryingOn(CorporateTaxCase given) {
        // s. 55(2) first: what it deems no dividend is a gain of the year, which every schedule reads.
        var c = SafeIncomeModel.applied(given);
        var t2 = beforeReassessment(c).toBuilder()
                .safeIncome(new SafeIncomeModel.Lines(SafeIncomeModel.gain(given)))
                .build();
        var assessed = c.asAssessed();
        return assessed == null
                ? t2
                : t2.toBuilder()
                        .reassessment(ReassessmentModel.of(assessed, t2))
                        .build();
    }

    /**
     * What it pays for the year: Part I (T2 line 700), III.1 (Schedule 55 line 190), IV (Schedule 3 line 360) and the
     * province's (its tax less its small business deduction and its foreign tax credit), less the dividend refund (784),
     * and Part III, paid apart from the T2 (s. 184(2)).
     */
    public static BigDecimal netTax(T2 t2) {
        return t2.partI()
                .partITax()
                .add(t2.schedule55().partIII1TaxPayable())
                .add(t2.schedule3().payable())
                .add(t2.provincial().tax())
                .subtract(t2.refundableDividendTax().dividendRefund())
                .add(t2.schedule89().partIIITax());
    }

    /**
     * T2 line 770 (A), "Total tax payable": Part I (700), Part III.1 (710), Part IV (712) and the province's (760); Part
     * III, paid at the election (s. 184(2)), is on no line of it.
     */
    public static BigDecimal totalTaxPayable(T2 t2) {
        return Amounts.sum(
                t2.partI().partITax(),
                t2.schedule55().partIII1TaxPayable(),
                t2.schedule3().payable(),
                t2.provincial().tax());
    }

    /**
     * The schedules no dividend the year pays reaches: nothing in them reads the dividends paid or the capital dividend
     * account's events (only the GRIP's case reads the eligible dividends paid, put in where it's used), so a wind-up's
     * search, which files the same year again with other dividends paid, works them once.
     */
    private record Undivided(
            Schedule6.Lines schedule6,
            Schedule1.Lines schedule1,
            TaxableIncome.Lines taxableIncome,
            Schedule7.Lines schedule7,
            Schedule23.Lines schedule23,
            Schedule33.Lines schedule33,
            SmallBusinessDeduction.Lines deduction,
            Schedule21.Lines schedule21,
            Schedule4.Lines schedule4,
            PartITax.Lines partI,
            Schedule2.Lines schedule2,
            ProvincialCorporateTaxModel.Lines provincial,
            GripModel.Case gripCase) {}

    private static final Map<CorporateTaxCase, Undivided> UNDIVIDED = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CorporateTaxCase, Undivided> eldest) {
            return size() > 64;
        }
    };

    private static Undivided undivided(CorporateTaxCase c) {
        var key = c.toBuilder()
                .investmentIncome(c.investmentIncome().toBuilder()
                        .taxableDividendsPaid(BigDecimal.ZERO)
                        .eligibleDividendsPaid(BigDecimal.ZERO)
                        .build())
                .capitalDividendAccount(new CapitalDividendAccountModel.Case(
                        c.capitalDividendAccount().opening(),
                        c.inclusionChange() == null
                                ? List.of()
                                : c.capitalDividendAccount().events().stream()
                                        .filter(CapitalDividendAccountModel.Disposition.class::isInstance)
                                        .toList()))
                .windUp(null)
                .build();
        synchronized (UNDIVIDED) {
            var known = UNDIVIDED.get(key);
            if (known != null) {
                return known;
            }
        }
        var worked = workedUndivided(key);
        synchronized (UNDIVIDED) {
            UNDIVIDED.put(key, worked);
        }
        return worked;
    }

    private static Undivided workedUndivided(CorporateTaxCase c) {
        var schedule6 = Schedule6.of(c);
        var schedule1 = Schedule1.of(c, schedule6);
        var taxableIncome = TaxableIncome.of(c, schedule1);
        var schedule7 = Schedule7.of(c, schedule1, taxableIncome);
        var schedule23 = Schedule23.of(c);
        var schedule33 = Schedule33.of(c);
        var deduction = SmallBusinessDeduction.of(
                c,
                taxableIncome,
                schedule7,
                schedule23,
                schedule33,
                Schedule21.of(c, schedule1, taxableIncome, BigDecimal.ZERO));
        var schedule21 =
                Schedule21.of(c, schedule1, taxableIncome, PartITax.refundableTax(taxableIncome, schedule7, deduction));
        var schedule4 = Schedule4.of(c, schedule1, taxableIncome);
        var partI = PartITax.of(c, schedule1, taxableIncome, schedule7, deduction, schedule21);
        return new Undivided(
                schedule6,
                schedule1,
                taxableIncome,
                schedule7,
                schedule23,
                schedule33,
                deduction,
                schedule21,
                schedule4,
                partI,
                Schedule2.of(c, schedule1, taxableIncome),
                ProvincialCorporateTaxModel.of(c.province())
                        .of(ProvincialCorporateTaxModel.Case.of(c, taxableIncome, deduction, schedule33, schedule21)),
                gripCase(c, schedule1, schedule23, schedule33));
    }

    private static T2 beforeReassessment(CorporateTaxCase c) {
        var u = undivided(c);
        var schedule1 = u.schedule1();
        var taxableIncome = u.taxableIncome();
        var schedule7 = u.schedule7();
        var schedule33 = u.schedule33();
        var deduction = u.deduction();
        var schedule21 = u.schedule21();
        var schedule4 = u.schedule4();
        var partI = u.partI();
        var grip = u.gripCase().toBuilder()
                .eligibleDividendsPaid(c.investmentIncome().eligibleDividendsPaid())
                .build();
        var schedule53 = GripModel.schedule53(grip);
        var schedule55 = GripModel.schedule55(grip, schedule53);
        var schedule89 = CapitalDividendAccountModel.of(c.capitalDividendAccount());
        var refunds = InvestmentIncomeModel.of(InvestmentIncomeModel.Case.of(
                c,
                taxableIncome,
                schedule4,
                schedule7,
                deduction,
                schedule21,
                partI,
                schedule55.eligibleDividendsPaidAfterElection(),
                schedule89.separateTaxableDividends()));
        return T2.builder()
                .schedule6(u.schedule6())
                .safeIncome(SafeIncomeModel.Lines.NONE)
                .schedule1(schedule1)
                .taxableIncome(taxableIncome)
                .schedule2(u.schedule2())
                .schedule4(schedule4)
                .schedule7(schedule7)
                .schedule33(schedule33)
                .schedule23(u.schedule23())
                .smallBusinessDeduction(deduction)
                .schedule21(schedule21)
                .partI(partI)
                .schedule53(schedule53)
                .schedule55(schedule55)
                .schedule89(schedule89)
                .schedule3(refunds.schedule3())
                .refundableDividendTax(refunds)
                .provincial(u.provincial())
                .reassessment(ReassessmentModel.Lines.NONE)
                .windUp(WindUpModel.Lines.NONE)
                .opening(OpeningModel.NONE)
                .build();
    }

    /**
     * Schedule 53's case on the year as it would be without the later years' losses carried back to it: the pool's A is
     * "before taking into consideration the specified future tax consequences for the particular taxation year" (s.
     * 89(1) "general rate income pool"), and a deduction for a loss carried back from a later year is one (s. 248(1)
     * "specified future tax consequence" (a), s. 161(7)(a)). The excessive designation and Part III.1 read that pool at
     * the year's end, so they are before them too.
     */
    private static GripModel.Case gripCase(
            CorporateTaxCase c, Schedule1.Lines schedule1, Schedule23.Lines schedule23, Schedule33.Lines schedule33) {
        var before = withoutLossesCarriedBack(c);
        var taxableIncome = TaxableIncome.of(before, schedule1);
        var schedule7 = Schedule7.of(before, schedule1, taxableIncome);
        var deduction = SmallBusinessDeduction.of(
                before,
                taxableIncome,
                schedule7,
                schedule23,
                schedule33,
                Schedule21.of(before, schedule1, taxableIncome, BigDecimal.ZERO));
        return GripModel.Case.of(before, taxableIncome, schedule7, deduction);
    }

    /**
     * The year without the later years' losses, its claims as they were before them where the case gives them. None
     * carried back, there is no specified future tax consequence to be before (s. 248(1) (a)): the year as it is.
     */
    static CorporateTaxCase withoutLossesCarriedBack(CorporateTaxCase c) {
        var losses = c.losses();
        if (losses.nonCapitalLossesCarriedBack().signum() == 0
                && losses.capitalLossesCarriedBack().signum() == 0) {
            return c;
        }
        var before = losses.toBuilder()
                .nonCapitalLosses(Vintages.takeNewest(losses.nonCapitalLosses(), losses.nonCapitalLossesCarriedBack()))
                .capitalLosses(losses.capitalLosses().subtract(losses.capitalLossesCarriedBack()))
                .nonCapitalLossesCarriedBack(BigDecimal.ZERO)
                .capitalLossesCarriedBack(BigDecimal.ZERO)
                .claimsBefore(null);
        var gifts = c.gifts();
        var claims = losses.claimsBefore();
        if (claims != null) {
            before.nonCapitalLossClaim(claims.nonCapitalLosses()).capitalLossClaim(claims.capitalLosses());
            gifts = gifts.toBuilder().claim(claims.donations()).build();
        }
        return c.toBuilder().losses(before.build()).gifts(gifts).build();
    }

    /** Every line of the return by {@code <form>.<line>}, to the cent. */
    public static Map<String, String> compare(CorporateTaxCase c) {
        return lines(file(c));
    }

    /**
     * Whether the engine's figure agrees with the model's: exactly, every amount to its last digit (no
     * tolerance); what isn't an amount (a date, a frequency) as text, and a list of
     * them item by item.
     */
    public static boolean agrees(String model, String engine) {
        if (model.equals(engine)) {
            return true;
        }
        String[] m = model.split("[\\[\\], ]+", -1);
        String[] e = engine.split("[\\[\\], ]+", -1);
        if (m.length != e.length) {
            return false;
        }
        for (int i = 0; i < m.length; i++) {
            if (!m[i].equals(e[i]) && !amountsAgree(m[i], e[i])) {
                return false;
            }
        }
        return true;
    }

    private static boolean amountsAgree(String model, String engine) {
        try {
            return new BigDecimal(model).compareTo(new BigDecimal(engine)) == 0;
        } catch (NumberFormatException notAnAmount) {
            return false;
        }
    }

    public static Map<String, String> lines(T2 t2) {
        return lines(schedules(t2));
    }

    /** Some schedules' lines, as {@link #lines(T2)} names them. */
    public static Map<String, String> lines(List<Record> schedules) {
        var lines = new LinkedHashMap<String, String>();
        exactLines(schedules).forEach((line, amount) -> lines.put(line, Amounts.cents(amount)));
        return lines;
    }

    /** The return's lines as {@link #lines(T2)} names them, each exact, before it's written to the cent. */
    public static Map<String, BigDecimal> exactLines(T2 t2) {
        return exactLines(schedules(t2));
    }

    /** Each component of the return, the province's Schedule 5 lines after its own. */
    private static List<Record> schedules(T2 t2) {
        var transferred = t2.windUp().transferred();
        var received = t2.windUp().received();
        return Stream.of(
                        Stream.of(T2.class.getRecordComponents()).map(schedule -> (Record) read(schedule, t2)),
                        Stream.<Record>of(
                                t2.provincial().schedule5(),
                                summary(t2),
                                t2054(t2),
                                GripModel.ArtificialDesignation.of(t2.schedule55())),
                        transferred == null ? Stream.<Record>of() : transferred.schedules().stream(),
                        received == null ? Stream.<Record>of() : received.schedules().stream())
                .flatMap(Function.identity())
                .toList();
    }

    /**
     * The T2's page 6 line 440 (Schedule 7 line 092) and page 9's summary: 710 Part III.1 (Schedule 55 line 190 and
     * the tax on a designation (c) describes), 712
     * Part IV (Schedule 3 line 360), 760 the province's net tax (Schedule 5 line 290), and 770 the total tax payable,
     * the federal taxes and the province's.
     */
    @Form("T2")
    record Summary(
            @Line("440") BigDecimal aggregateInvestmentIncome,
            @Line("710") BigDecimal partIII1Tax,
            @Line("712") BigDecimal partIVTax,
            @Line("760") BigDecimal provincialTax,
            @Line("770") BigDecimal totalTax) {}

    /**
     * T2054's lines over the year's elections, one for each capital dividend paid (s. 83(2)): 100 the dividend, 110 the
     * account immediately before it, 2A its excess over the account, the part s. 184(2) taxes or (3) elects on.
     */
    @Form("T2054")
    record T2054(
            @Line("100") BigDecimal dividends,
            @Line("110") BigDecimal accountsBefore,
            @Line("2A") BigDecimal excess) {}

    private static T2054 t2054(T2 t2) {
        var account = t2.schedule89();
        return new T2054(account.declared(), account.accountsBefore(), Amounts.sum(account.excess()));
    }

    private static Summary summary(T2 t2) {
        BigDecimal partIII1 = t2.schedule55().partIII1TaxPayable();
        BigDecimal partIV = t2.schedule3().payable();
        BigDecimal provincial = t2.provincial().tax();
        return new Summary(
                t2.schedule7().aggregateInvestmentIncome(), partIII1, partIV, provincial, totalTaxPayable(t2));
    }

    private static Map<String, BigDecimal> exactLines(List<Record> schedules) {
        var lines = new LinkedHashMap<String, BigDecimal>();
        for (Record values : schedules) {
            String form = values.getClass().getAnnotation(Form.class).value();
            for (RecordComponent component : values.getClass().getRecordComponents()) {
                Line line = component.getAnnotation(Line.class);
                if (line != null) {
                    lines.put(form + "." + line.value(), (BigDecimal) read(component, values));
                }
            }
        }
        return lines;
    }

    private static Object read(RecordComponent component, Record from) {
        try {
            return component.getAccessor().invoke(from);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException(e);
        }
    }
}
