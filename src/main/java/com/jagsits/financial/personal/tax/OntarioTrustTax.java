package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Ratio;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.common.reference.TablesUsed;
import java.math.RoundingMode;
import java.time.Year;
import lombok.RequiredArgsConstructor;

/**
 * T3ON: the surtax applies to a graduated rate estate (line 27), not to another trust (s. 16(5)); the health premium
 * and tax reduction to neither.
 */
@RequiredArgsConstructor
final class OntarioTrustTax implements ProvincialTrustTax {

    private final IndexedByYear<OntarioTaxTables> tables;

    /**
     * Ontario's T3ON rounding noise and step bounds for solver searches (each bound rounded up to the cent):
     *
     * <ul>
     *   <li>{@code gains}: Ontario top rate on Schedule 1 taxable capital gains (0.21), T3ON tax on taxable income
     *       before surtax (1.56), surtax two tiers (2) = 3.77 half-cents ($0.01885 → $0.02).
     *   <li>{@code dividends}: Ontario top rate on dividend gross-up (0.21), T3ON tax on taxable income before surtax
     *       (1.56), surtax two tiers (2), T3ON dividend tax credit after surtax (1) = 4.77 half-cents ($0.02385 →
     *       $0.03).
     *   <li>{@code gifts}: T3ON donation credit two tiers at 1.56 surtax = 3.12 half-cents ($0.0156 → $0.02).
     *   <li>{@code giftRoundingStep}: 1 cent at Ontario's 5.05% lowest donation credit rate ($0.198 → $0.25).
     * </ul>
     */
    private static final PersonalTaxEngine.ProvincialTrustSolverBounds SOLVER_BOUNDS =
            PersonalTaxEngine.ProvincialTrustSolverBounds.builder()
                    .gains(Money.of("0.02"))
                    .dividends(Money.of("0.03"))
                    .gifts(Money.of("0.02"))
                    .giftRoundingStep(Money.of("0.25"))
                    .build();

    @Override
    public Province province() {
        return Province.ON;
    }

    @Override
    public TablesUsed tablesUsed(Year year) {
        return tables.used(year);
    }

    @Override
    public PersonalTaxEngine.ProvincialTrustSolverBounds solverBounds() {
        return SOLVER_BOUNDS;
    }

    /**
     * s. 161(9)(a) of the Federal Act read for this Act's tax (T3ON line 13460), less what s. 84 deems paid on it: of
     * its credits, none is one a trust's request gives ("individual" in s. 1(1) includes a trust).
     */
    @Override
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "115(3)", name = "Instalment base")
    public Money instalmentBase(PersonalTaxEngine.ProvincialEstateTax tax) {
        return tax.tax();
    }

    @Override
    public ProvincialTrustTax.Tax tax(
            Year year,
            InflationIndex inflation,
            ProvincialTrustTax.TrustIncome income,
            Money donations,
            ProvincialTrustTax.ForeignTax foreignTax,
            ProvincialTrustTax.FederalMinimumTax minimumTax) {
        var ontario = tables.forYear(year, inflation);
        var rates = income.rates();
        Money taxable = taxableIncome(income.taxableIncome());
        Money netIncome = income.netIncome();
        Money dividendTaxCredit = income.dividendTaxCredit();
        Money claimedDonations = totalDonations(donations);
        // T3ON line 8 or 9 (s. 6(1), or s. 7.1(1)(a)'s top marginal tax rate).
        Money taxOnTaxableIncome =
                rates.taxOnTaxableIncome(ontario, taxable).toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        // T3ON lines 13 to 18: the donation credit as s. 9(21) gives it (line 13414) comes off the tax before the
        // surtax, which stays at least 0 (line 18).
        Money donationCredit = rates.donationCredit(ontario, claimedDonations, taxable, netIncome)
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
        Money afterDonationCredit = taxOnTaxableIncome.minus(donationCredit).atLeastZero();
        Money carryover = minimumTax.excess().isPositive()
                ? Money.ZERO
                : carryover(ontario, afterDonationCredit, dividendTaxCredit, minimumTax);
        Money basic = afterDonationCredit.minus(carryover);
        Money surtax = switch (rates) {
            case GRADUATED -> OntarioSurtax.onTheReturn(ontario, basic);
            case TOP -> Money.ZERO;
        };
        Money afterDividendCredit = basic.plus(surtax).minus(dividendTaxCredit).atLeastZero();
        // T3ON line 31 (s. 19.2(3.1), (6)): the lowest rate over the federal minimum tax rate of what the minimum tax
        // adds federally, and for a trust s. 7.1(1) applies to the surtax on it, a share of it.
        Money additionalTax = switch (rates) {
            case GRADUATED -> Money.ZERO;
            case TOP -> {
                Money basicAdditional = minimumTax
                        .excess()
                        .toWorking()
                        .times(ontario.getCreditRate())
                        .dividedBy(minimumTax.rate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
                yield basicAdditional.plus(basicAdditional
                        .times(ontario.getTrustAdditionalTaxSurtaxRate())
                        .toMoney(Precision.CENTS, RoundingMode.HALF_UP));
            }
        };
        // s. 21(4) para. 2's tax otherwise payable reads the Division without s. 19.1, so s. 15(1)(a)'s room takes no
        // dividend tax credit off there, and the surtax follows that carryover (s. 16(2) para. 4).
        Money otherwiseCarryover = minimumTax.excess().isPositive()
                ? Money.ZERO
                : federalShare(ontario, minimumTax).min(afterDonationCredit);
        Money otherwiseBasic = afterDonationCredit.minus(otherwiseCarryover);
        Money otherwiseSurtax = switch (rates) {
            case GRADUATED -> OntarioSurtax.onTheReturn(ontario, otherwiseBasic);
            case TOP -> Money.ZERO;
        };
        Money foreignTaxCredit = foreignTaxCredit(
                otherwiseBasic.plus(otherwiseSurtax), foreignShare(netIncome, foreignTax), foreignTax, minimumTax);
        Money beforeForeignTaxCredit = afterDividendCredit.plus(additionalTax);
        var amounts = OntarioEstateTaxAmounts.builder()
                .taxOnTaxableIncome(taxOnTaxableIncome)
                .donationCredit(donationCredit)
                .minimumTaxCarryover(carryover)
                .surtax(surtax)
                .dividendTaxCredit(dividendTaxCredit)
                .foreignTaxCredit(foreignTaxCredit)
                .additionalTax(additionalTax)
                .tax(beforeForeignTaxCredit.minus(foreignTaxCredit).atLeastZero())
                .build();
        return ProvincialTrustTax.Tax.builder()
                .amounts(amounts)
                .foreignTaxCreditTaken(foreignTaxCredit.min(beforeForeignTaxCredit))
                .donationsLevel(donationsLevel(afterDividendCredit, foreignTaxCredit))
                .build();
    }

    /**
     * What the tax reads the donations claimed through: the federal figures held still, the tax is the tax after the
     * dividend tax credit (line 23's) plus the additional tax (none of the donations) less the foreign tax credit (line
     * 33), not below 0. More donations never raise either: the credit (s. 9(21)) only grows, so the tax after it (line
     * 18) only falls, the carryover (s. 15(1), the lesser of it less the dividend credit and a federal figure) falling by
     * no more than it, and the surtax and line 23 with it; line 33's tax otherwise payable falls with line 18 too, the
     * credit the lesser of that times the share and a federal figure. So their sum, negated, never falls as the
     * donations grow, and held still holds each still, and the tax.
     */
    private static Money donationsLevel(Money afterDividendCredit, Money foreignTaxCredit) {
        return afterDividendCredit.plus(foreignTaxCredit).negate();
    }

    @FormLine(form = Form.T3ON, line = "1", name = "Taxable income", precision = Precision.CENTS)
    private static Money taxableIncome(Money t) {
        return t;
    }

    @FormLine(form = Form.T3ON, line = "13412", name = "Total donations and gifts", precision = Precision.CENTS)
    private static Money totalDonations(Money donations) {
        return donations;
    }

    /**
     * T3ON line 33 (Form T3 PFT): the lesser of A (non-business-income tax less D, {@link
     * OntarioForeignTaxCredit#federalCredit}) and B (tax otherwise payable, worked without the dividend tax credit and
     * additional tax, times the foreign income share).
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "21(2)", name = "Foreign tax credit")
    private static Money foreignTaxCredit(
            Money taxOtherwisePayable,
            Ratio foreignShare,
            ProvincialTrustTax.ForeignTax foreignTax,
            ProvincialTrustTax.FederalMinimumTax minimumTax) {
        Money federalDeductible = OntarioForeignTaxCredit.federalCredit(
                foreignTax.federalAllowed(),
                foreignTax.specialCredit(),
                minimumTax.excess(),
                foreignTax.nonBusinessIncomeTax(),
                foreignTax.nonBusinessIncomeTax());
        Money foreignTaxLeft =
                foreignTax.nonBusinessIncomeTax().minus(federalDeductible).atLeastZero();
        return foreignTaxLeft.min(taxOtherwisePayable.times(foreignShare));
    }

    /**
     * s. 21(2)'s ratio of E, ITA s. 126(1)(b)(i)'s income, to F, G less H: G the income earned in Ontario for the year
     * (the trust's income for the year, all of it under ITR s. 2601(1): resident in the province on the last day of the year, with no income for the year from a business with a permanent establishment outside it) and its split income, which a trust
     * has none of (ITA s. 120.4(1) "specified individual"), H ITA s. 126(1)(b)(ii)(A)(III)'s deductions. The ratio
     * itself, uncapped ("the ratio of E to F").
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "21(2)", name = "Foreign tax credit")
    private static Ratio foreignShare(Money netIncome, ProvincialTrustTax.ForeignTax foreignTax) {
        Money f = netIncome.atLeastZero().minus(foreignTax.foreignShareDeductions());
        return f.isPositive() ? Ratio.of(foreignTax.foreignIncome(), f) : Ratio.ZERO;
    }

    /**
     * T3ON lines 19 to 23: the lesser of (a) the tax after the donation credit less the dividend tax credit and (b) s.
     * 15(4)'s F × G × H, the federal carryover deducted times the lowest tax rate over s. 127.51's A, H 1 for a trust
     * resident in Ontario all year (T3ON's 24.63% is G rounded). A subdivision d credit: off before the surtax (s.
     * 16(2) 4) and in the foreign tax credit's tax otherwise payable (s. 21(4) 2 doesn't name s. 15), there on its room
     * with s. 19.1 read out. None in a year of s. 19.2's additional tax (s. 15(2)), when the federal carryover is nil
     * anyway.
     */
    @Statute(act = Act.ONTARIO_TAXATION_ACT, section = "15(1)", name = "Tax credit for minimum tax")
    @Statute(
            act = Act.ONTARIO_TAXATION_ACT,
            section = "15(4)",
            name = "Carryforward amount, 2025 and subsequent taxation years")
    private static Money carryover(
            OntarioTaxTables ontario,
            Money afterDonationCredit,
            Money dividendTaxCredit,
            ProvincialTrustTax.FederalMinimumTax minimumTax) {
        return afterDonationCredit.minus(dividendTaxCredit).atLeastZero().min(federalShare(ontario, minimumTax));
    }

    /** s. 15(4)'s F × G × H: the federal carryover deducted times the lowest tax rate over s. 127.51's A, H 1. */
    private static Money federalShare(OntarioTaxTables ontario, ProvincialTrustTax.FederalMinimumTax minimumTax) {
        return minimumTax
                .carryoverApplied()
                .toWorking()
                .times(ontario.getCreditRate())
                .dividedBy(minimumTax.rate())
                .toMoney(Precision.CENTS, RoundingMode.HALF_UP);
    }
}
