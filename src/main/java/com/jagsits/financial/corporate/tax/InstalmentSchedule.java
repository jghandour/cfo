package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jagsits.financial.common.Deflatable;
import com.jagsits.financial.common.DueDay;
import com.jagsits.financial.common.Factor;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.form.*;
import java.util.List;
import lombok.Builder;
import lombok.With;
import org.jspecify.annotations.Nullable;

/**
 * Instalments (perfect compliance assumed; option 2: last year's tax spread evenly) and the balance-due day, for a
 * tax year. Part IV tax isn't paid by instalments: it's due with the balance.
 *
 * @param frequency             the corporation's choice, or when it has none, MONTHLY, or QUARTERLY for a small
 *                              CCPC
 * @param qualifiesForQuarterly a small CCPC that may pay quarterly (perfect compliance assumed)
 * @param federalBase           last year's federal Part I tax (the first instalment base); each instalment is
 *                              its 1/12 (1/4) less as much of the year's dividend refund (s. 157(3)); none when
 *                              it or the year's tax is at or under the threshold (s. 157(2.1))
 * @param provincialBase        last year's provincial tax; no provincial instalments when at or under the threshold
 * @param instalments           each instalment's day and amount: the bases that need instalments ÷ 12 or 4, a
 *                              subsidiary's distributed in the year added from the first day after its distribution
 *                              (Income Tax Regulations s. 5301(6)(a), (7)); none when neither base needs any
 * @param balanceDue            two months after year end; three for a CCPC claiming the small business deduction
 *                              within its business limit (s. 157(1)(b), 248(1) "balance-due day" (d)); and the day
 *                              it may be paid, past a holiday (Interpretation Act s. 26), the projection's
 * @param dividendRefund        the year's dividend refund, a credit against its total tax payable
 * @param instalmentsPaid       the year's instalments together, as paid; a line of its own, so its real figure is
 *                              the line deflated, not its instalments deflated one by one and added
 * @param totalCredits          the credits against the year's total tax payable: its dividend refund and
 *                              instalments, the others nil; a line of its own as line 840 is
 * @param balance               what's left for the balance-due day, the T2's balance: its total tax payable (line 770)
 *                              less its credits (line 890); negative, a refund. The Part III tax is on none of its
 *                              lines (s. 184(2): payable "at the time of the election"), so it isn't in it
 * @param lastYearBalance       last year's tax still owing (the opening's balance and its Part III tax), paid this
 *                              year on last year's balance-due day
 * @param lastYearBalanceDue    when last year's balance is due: the opening's day, else by the year before's figures
 *                              (s. 248(1) "balance-due day" (d)(i)), two months after its end without them; and the
 *                              day it may be paid
 * @param federalInstalmentsRequired    the year's tax and its first instalment base each over $3,000 (s. 157(2.1)),
 *                              so the federal instalment option is the corporation's to elect
 * @param provincialInstalmentsRequired the same under the province's Act, at its own threshold
 */
@With
@Builder(toBuilder = true)
public record InstalmentSchedule(
        InstalmentFrequency frequency,
        boolean qualifiesForQuarterly,

        @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(1)", name = "First instalment base")
        Money federalBase,

        @StatuteByJurisdiction(by = ProvincialCorporateTax.class, method = "firstInstalmentBase")
        Money provincialBase,

        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1.1)", name = "Small-CCPC quarterly instalments")
        List<Instalment> instalments,

        DueDay balanceDue,

        @FormLine(form = Form.T2, line = "784", name = "Dividend refund", precision = Precision.DOLLARS)
        Money dividendRefund,

        @FormLine(form = Form.T2, line = "840", name = "Tax instalments paid", precision = Precision.CENTS)
        Money instalmentsPaid,

        @FormLine(form = Form.T2, line = "890", name = "Total credits", precision = Precision.CENTS)
        Money totalCredits,

        @FormLine(
                form = Form.T2,
                line = "Balance",
                name = "Balance (amount A minus amount B)",
                precision = Precision.CENTS)
        Money balance,

        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)(b)", name = "Balance of tax payable")
        @Statute(
                act = Act.INCOME_TAX_ACT,
                section = "184(2)",
                name = "Capital dividends in excess of the capital dividend account")
        Money lastYearBalance,

        @Statute(act = Act.INCOME_TAX_ACT, section = "248(1) \"balance-due day\"", name = "Balance-due day")
        DueDay lastYearBalanceDue,

        @JsonIgnore
        @Statute(act = Act.INCOME_TAX_ACT, section = "157(1)", name = "Instalments")
        @Statute(act = Act.INCOME_TAX_ACT, section = "157(2.1)", name = "Instalment threshold")
        boolean federalInstalmentsRequired,

        @JsonIgnore @StatuteByJurisdiction(by = ProvincialCorporateTax.class, method = "instalmentThreshold")
        boolean provincialInstalmentsRequired,

        @JsonIgnore @Statute(act = Act.INCOME_TAX_REGULATIONS, section = "5301(2)", name = "Second instalment base")
        Money secondFederalBase,

        @JsonIgnore @StatuteByJurisdiction(by = ProvincialCorporateTax.class, method = "secondInstalmentBase")
        Money secondProvincialBase,

        @Nullable InstalmentCharges charges)
        implements Deflatable<InstalmentSchedule> {

    public InstalmentSchedule {
        requireNonNull(frequency);
        requireNonNull(federalBase);
        requireNonNull(provincialBase);
        secondFederalBase = secondFederalBase == null ? Money.ZERO : secondFederalBase;
        secondProvincialBase = secondProvincialBase == null ? Money.ZERO : secondProvincialBase;
        instalments = List.copyOf(instalments);
        requireNonNull(balanceDue);
        requireNonNull(dividendRefund);
        requireNonNull(instalmentsPaid);
        requireNonNull(totalCredits);
        requireNonNull(balance);
        requireNonNull(lastYearBalance);
        requireNonNull(lastYearBalanceDue);
    }

    public boolean isInstalmentsDue() {
        return !instalments.isEmpty();
    }

    @Override
    public InstalmentSchedule deflate(Factor inflationFactor) {
        return toBuilder()
                .federalBase(federalBase.deflate(inflationFactor))
                .provincialBase(provincialBase.deflate(inflationFactor))
                .secondFederalBase(secondFederalBase.deflate(inflationFactor))
                .secondProvincialBase(secondProvincialBase.deflate(inflationFactor))
                .instalments(instalments.stream()
                        .map(i -> i.toBuilder()
                                .amount(i.amount().deflate(inflationFactor))
                                .build())
                        .toList())
                .dividendRefund(dividendRefund.deflate(inflationFactor))
                .instalmentsPaid(instalmentsPaid.deflate(inflationFactor))
                .totalCredits(totalCredits.deflate(inflationFactor))
                .balance(balance.deflate(inflationFactor))
                .lastYearBalance(lastYearBalance.deflate(inflationFactor))
                .charges(charges == null ? null : charges.deflate(inflationFactor))
                .build();
    }
}
