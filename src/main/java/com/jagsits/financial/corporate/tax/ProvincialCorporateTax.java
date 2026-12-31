package com.jagsits.financial.corporate.tax;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.TaxYear;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.reference.TablesUsed;
import java.time.Year;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

interface ProvincialCorporateTax {

    Province province();

    TablesUsed tablesUsed(Year year);

    /** The province's business limit for a corporation associated with none, before a short year prorates it. */
    Money businessLimit(Year year);

    /**
     * The province's business limit, under its Act, for a corporation's first taxation year ending in the calendar
     * year, as the agreement that allocated it {@code federal} of the federal limit for that year allocates the
     * province's (before the year's days and the province's reductions): a later taxation year of it ending in the
     * same calendar year has the lesser of it and what its own agreement allocates.
     *
     * @param federal the federal business limit that year's agreement allocated it (ITA s. 125(3))
     */
    Money firstYearBusinessLimit(Year year, CorporateTaxTables tables, Money federal);

    /**
     * A member's business limit under the province's Act from the T2's page 4 as written: {@code allocated}, the
     * province's limit as its group's agreement allocates it and by its days, in dollars as line 410 is; less the
     * grinds the province applies, each from the written lines; less what it assigns (line 515). A contract every
     * province's strategy keeps: before what it assigns, the limit is linear in the agreement's percentage (its grinds
     * shares of the limit allocated), so {@link BusinessLimits#perShare} reads a percentage's worth of it as that share
     * of the limit on 100% ({@link LeastTaxAgreement}).
     */
    BusinessLimit businessLimit(Year year, CorporateTaxTables federal, Money allocated, BusinessLimits.Lines lines);

    /**
     * A member's business limit under the province's Act, as its form works it out.
     *
     * @param allocated the limit its agreement allocates it, by the year's days: what the province's Act reduces
     * @param reduction what the province's Act takes off it for taxable capital (and passive income, where it applies)
     * @param limit     what's left after the reduction and what the corporation assigns (ITA s. 125(3.2))
     */
    @Builder(toBuilder = true)
    record BusinessLimit(Money allocated, Money reduction, Money limit) {

        public BusinessLimit {
            requireNonNull(allocated);
            requireNonNull(reduction);
            requireNonNull(limit);
        }
    }

    /**
     * What each dollar of small business income takes off the province's tax for {@code taxYear}: its small business
     * deduction's rate, by the days each of its rates applies in the year (before any line is written).
     */
    Rate smallBusinessWorth(Year year, TaxYear taxYear);

    /**
     * A corporation's first instalment base under the province's Act: from its tax under the Act last year, as the Act
     * reads it, nil for a corporation of another province (all its income earned there, Reg. 402(1)), with what
     * subsidiaries wound up into it add, as the Act reads Reg. 5301(6)'s (a) and (c).
     *
     * @param corporationsProvince the corporation's own province, whose provincial tax {@code lastYearsTax} is
     */
    WorkingMoney firstInstalmentBase(
            Province corporationsProvince, LastYearsTax lastYearsTax, Subsidiaries subsidiaries);

    /**
     * A corporation's second instalment base under the province's Act: last year's first instalment base under it,
     * nil for a corporation of another province, with what subsidiaries wound up into it add, as the Act reads Reg.
     * 5301(6)'s (b) and (d): {@code distributedLastYear}'s first bases in full, {@code distributedThisYear}'s their
     * second bases.
     *
     * @param lastYearsBase the corporation's first instalment base last year under its own province's Act
     */
    WorkingMoney secondInstalmentBase(Province corporationsProvince, Money lastYearsBase, Subsidiaries subsidiaries);

    /**
     * The amount at or under which neither the year's tax under the province's Act nor its first instalment base needs
     * instalments: the province's own, tested apart from the federal one.
     */
    Money instalmentThreshold();

    /** Its instalments paid by {@code option} under the Act, the rest of {@code given} kept (none given: no estimate). */
    ProvincialInstalments instalments(@Nullable ProvincialInstalments given, InstalmentOption option);

    /** The provision its instalment option is elected under, as a response names the election. */
    String instalmentOptionElection();

    /**
     * Whether the province's Act requires using the same instalment option as the federal Act when instalments are
     * required under both.
     */
    default boolean requiresFederalInstalmentOption() {
        return false;
    }

    /**
     * Instalment interest under the province's Act (using the federal offset method and daily compounding where
     * incorporated).
     */
    Money instalmentInterest(WorkingMoney debitInterest, WorkingMoney creditInterest);

    /** Penalty for late or deficient instalments under the province's Act. */
    Money instalmentPenalty(Money interest, Money noInstalmentInterest);

    /**
     * Last year's provincial tax, as its return has it and as Income Tax Regulations s. 5301(1) and (3) would make a
     * base of it (prorated to 365 days; a year under 183 days, the greater of that and its last longer year's): which
     * the province's base is, its Act says.
     */
    @Builder(toBuilder = true)
    record LastYearsTax(Money tax, WorkingMoney prorated) {

        public LastYearsTax {
            requireNonNull(tax);
            requireNonNull(prorated);
        }
    }

    /**
     * The subsidiaries wound up into the corporation whose bases Reg. 5301(6) would add to its own.
     *
     * @param distributedLastYear those whose property was distributed to it last year ((c))
     * @param distributedThisYear the instalment bases (the first or the second, as the base asked for), each already
     *     under this province's Act, of those whose property is distributed to it this year ((a), (b))
     */
    @Builder(toBuilder = true)
    record Subsidiaries(List<DistributedLastYear> distributedLastYear, List<WorkingMoney> distributedThisYear) {

        public Subsidiaries {
            distributedLastYear = List.copyOf(distributedLastYear);
            distributedThisYear = List.copyOf(distributedThisYear);
        }
    }

    /**
     * A subsidiary whose property was distributed to the corporation last year (Reg. 5301(6)(c)).
     *
     * @param province       the subsidiary's, whose Act {@code base} is under
     * @param base           its provincial first instalment base for its year that included the distribution
     * @param completeMonths the complete months of the corporation's last year that ended by the distribution
     */
    @Builder(toBuilder = true)
    record DistributedLastYear(Province province, Money base, int completeMonths) {

        public DistributedLastYear {
            requireNonNull(province);
            requireNonNull(base);
        }
    }

    ProvincialPartI tax(Year year, Basis basis);

    /**
     * What the province's tax reads from the federal return.
     *
     * @param taxYear              the corporation's, whose days a rate changed within it is weighted by
     * @param businessLimit        the province's, the corporation's share of its group's, up to its business income
     * @param businessLimitShare   the same before its business income caps it, with the limit allocated and its
     *                             reduction it's worked from
     * @param investmentIncome     the aggregate investment income
     * @param smallBusinessTaxable the federal limit on small business income from taxable income (s. 125(1)(b))
     * @param foreignTaxLeft       the foreign tax the federal credit left
     */
    @Builder(toBuilder = true)
    record Basis(
            TaxYear taxYear,
            Money businessLimit,
            BusinessLimit businessLimitShare,
            Money activeBusinessIncome,
            Money investmentIncome,
            Money taxableIncome,
            Money smallBusinessTaxable,
            Money foreignIncome,
            Money foreignTaxLeft) {

        public Basis {
            requireNonNull(taxYear);
            requireNonNull(businessLimit);
            requireNonNull(businessLimitShare);
            requireNonNull(activeBusinessIncome);
            requireNonNull(investmentIncome);
            requireNonNull(taxableIncome);
            requireNonNull(smallBusinessTaxable);
            requireNonNull(foreignIncome);
            requireNonNull(foreignTaxLeft);
        }
    }
}
