package com.jagsits.financial.corporate.tax;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.form.Statute;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Optional;
import lombok.*;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * Investment income by kind, for what no T5 slip carries (trust income, direct interest, foreign income, rent,
 * capital gains and expenses; Canadian dividends are on {@link CorporateTaxYear#dividendsReceived} and T5 boxes 13 and 18 on
 * {@link CorporateTaxYear#t5Slips}). Not {@code planning.investment.Distributions}, a holding's, which the calculator can't read.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class CorporateInvestmentIncome {
    /** Canadian interest not reported on a T5 slip (summed with t5Slips' box 13). */
    @FormLine(form = Form.T5, line = "13", name = "Interest from Canadian sources", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money interest = Money.ZERO;
    /**
     * Its income from disposing of interests in life insurance policies (s. 148(1), s. 56(1)(j) Subdivision d): the
     * proceeds over their adjusted cost basis. Excluded from s. 129(4) aggregate investment income (Schedule 7 line
     * 032/092; taxed at the general rate with GRIP addition), included in s. 125(7) adjusted aggregate investment
     * income under paragraph (c)(ii) (Schedule 7 line 715) and Schedule 7 Part 6 line 520. A wind-up's policies add
     * theirs (PoliciesOnTheWindingUp).
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "148(1)", name = "Amounts included in computing policyholder's income")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money lifeInsurancePolicyIncome = Money.ZERO;
    /** Foreign income (dividends, interest), before foreign tax withheld: not in interest. */
    @FormLine(form = Form.T5, line = "15", name = "Foreign income", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money foreignNonBusinessIncome = Money.ZERO;
    /**
     * Foreign tax withheld on it: credited against federal tax, then the province's (non-business foreign tax
     * credit).
     */
    @FormLine(form = Form.T5, line = "16", name = "Foreign tax paid", precision = Precision.CENTS)
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money foreignNonBusinessTaxPaid = Money.ZERO;

    /** Rents less their expenses (negative: a loss from property). */
    @NotNull
    @Builder.Default
    @Given
    Money rentalIncome = Money.ZERO;
    /** Net capital gains realized (a net loss is negative: it reduces the CDA). */
    @Statute(act = Act.INCOME_TAX_ACT, section = "40(1)", name = "Capital gain")
    @NotNull
    @Builder.Default
    Money capitalGains = Money.ZERO;
    /**
     * Capital gains realized on the donation to a qualified donee of qualifying securities (listed shares, debt
     * obligations or rights, mutual fund corporation shares or trust units, related segregated fund trust
     * interests, prescribed debt obligations, ITA s. 38(a.1)(i) and (iii)), in addition to capitalGains and
     * schedule6: taxable capital gain nil (Schedule 6 line 895), excluded from aggregate investment income, and
     * added to the capital dividend account in full (s. 89(1) "capital dividend account" (a)); at the cent
     * (Schedule 6 writes line 895 in dollars). A capital loss on gifted securities remains in capitalGains (s.
     * 38(b)).
     */
    @FormLine(
            form = Form.T2_SCHEDULE_6,
            line = "895",
            name = "Gain on the donation to a qualified donee of a share, debt obligation, or right listed on a"
                    + " designated stock exchange and other securities under paragraphs 38(a.1)(i) and"
                    + " (iii)",
            precision = Precision.CENTS)
    @Statute(
            act = Act.INCOME_TAX_ACT,
            section = "38(a.1)",
            name = "Taxable capital gain on gift of qualifying securities")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money giftedSecuritiesCapitalGains = Money.ZERO;
    /**
     * Of capitalGains, the net gain from property that was an active asset when it was disposed of, left out
     * of adjusted aggregate investment income.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "125(7)", name = "Adjusted aggregate investment income")
    @NotNull
    @Builder.Default
    Money activeAssetCapitalGains = Money.ZERO;
    /**
     * The gains as Schedule 6 writes them, by part, in dollars: its line 890 and the taxable capital gain (R) follow
     * from them, capitalGains staying the exact gain the books and the capital dividend account take. Empty:
     * capitalGains is one row of Part 4.
     */
    @Valid
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    T2Schedule6Parts schedule6;

    public Optional<T2Schedule6Parts> findSchedule6() {
        return Optional.ofNullable(schedule6);
    }

    /** Expenses to earn the investment income: deducted from it (more than it: a loss from property). */
    @NotNull
    @PositiveOrZero
    @Builder.Default
    @Given
    Money expenses = Money.ZERO;
    /**
     * Food, beverages and entertainment paid to earn the investment income, not in its expenses: only part is
     * deductible from it.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "67.1(1)", name = "Expenses for food, beverages and entertainment")
    @NotNull
    @PositiveOrZero
    @Builder.Default
    Money mealsAndEntertainment = Money.ZERO;
}
