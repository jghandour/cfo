package com.jagsits.financial.common.specification.corporate;

import static java.util.Objects.requireNonNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/** Group (5): a province's corporate income tax, each province's from its own statute and schedule. */
public interface ProvincialCorporateTaxModel {

    /** Every province the model has. */
    public List<ProvincialCorporateTaxModel> PROVINCES = List.of(new OntarioCorporateTaxModel());

    public static ProvincialCorporateTaxModel of(String province) {
        return PROVINCES.stream()
                .filter(p -> p.province().equals(province))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("no model for " + province));
    }

    public String province();

    /**
     * Whether the province's Act requires using the same instalment option as the federal Act when instalments are
     * required under both.
     */
    boolean requiresFederalInstalmentOption();

    /**
     * What a province's tax takes from the T2 (groups (1) and (2)): the taxation year, taxable income (line 360), the
     * part earned in the province and in all provinces (Schedule 5; Income Tax Regulations s. 402), s. 125(1)(a) and
     * (b)'s amounts (lines 400, 405), and the facts a province's own business limit reads: whether the corporation is
     * associated and its share in the s. 125(3) agreement (Schedule 23), the taxable capital employed in Canada its
     * year's reduction is measured on, and the business limit it assigned under s. 125(3.2) (line 515).
     *
     * @param agreementShare     the share assigned in the s. 125(3) agreement, 0 to 1; none when associated with no
     *                           agreement
     * @param agreementTotal     the shares the agreement assigns to all its corporations
     * @param firstYearShare     for a later year ending in the calendar year, associated in it and in its first one
     *                           ending in it with another corporation: the share the first year's agreement assigned
     *                           it; none otherwise
     * @param taxableCapitalLastYear the corporation's taxable capital employed in Canada for the year before;
     *                           associated, for its last year that ended in the calendar year before
     * @param taxableCapital     the corporation's for this year (Schedule 33 line 690)
     * @param associatesTaxableCapital the associates', each for its last year ended in the calendar year before
     * @param foreignTaxAvailable Schedule 21's 9C: the foreign non-business income tax paid less what s. 20(12)
     *                           deducted
     * @param federalForeignTaxCreditDeductible 9D: the most s. 126(1) allows (column 1I), whatever line 632 claims
     * @param netForeignIncome   9G: the net foreign non-business income (column 1B)
     */
    @Builder(toBuilder = true)
    public record Case(
            LocalDate yearStart,
            LocalDate yearEnd,
            BigDecimal taxableIncome,
            BigDecimal provincialTaxableIncome,
            BigDecimal taxableIncomeInProvinces,
            BigDecimal activeBusinessIncome,
            BigDecimal taxableIncomeForSmallBusiness,
            boolean associated,
            boolean associatedLastYear,
            @Nullable BigDecimal agreementShare,
            BigDecimal agreementTotal,
            @Nullable BigDecimal firstYearShare,
            BigDecimal taxableCapitalLastYear,
            BigDecimal taxableCapital,
            BigDecimal associatesTaxableCapital,
            BigDecimal businessLimitAssigned,
            BigDecimal foreignTaxAvailable,
            BigDecimal federalForeignTaxCreditDeductible,
            BigDecimal netForeignIncome) {
        public Case {
            requireNonNull(yearStart);
            requireNonNull(yearEnd);
            requireNonNull(taxableIncome);
            requireNonNull(provincialTaxableIncome);
            requireNonNull(taxableIncomeInProvinces);
            requireNonNull(activeBusinessIncome);
            requireNonNull(taxableIncomeForSmallBusiness);
            requireNonNull(agreementTotal);
            requireNonNull(taxableCapitalLastYear);
            requireNonNull(taxableCapital);
            requireNonNull(associatesTaxableCapital);
            requireNonNull(businessLimitAssigned);
            requireNonNull(foreignTaxAvailable);
            requireNonNull(federalForeignTaxCreditDeductible);
            requireNonNull(netForeignIncome);
        }

        public static CaseBuilder builder() {
            return new CaseBuilder()
                    .taxableIncome(BigDecimal.ZERO)
                    .provincialTaxableIncome(BigDecimal.ZERO)
                    .taxableIncomeInProvinces(BigDecimal.ZERO)
                    .activeBusinessIncome(BigDecimal.ZERO)
                    .taxableIncomeForSmallBusiness(BigDecimal.ZERO)
                    .agreementTotal(BigDecimal.ONE)
                    .taxableCapitalLastYear(BigDecimal.ZERO)
                    .taxableCapital(BigDecimal.ZERO)
                    .associatesTaxableCapital(BigDecimal.ZERO)
                    .businessLimitAssigned(BigDecimal.ZERO)
                    .foreignTaxAvailable(BigDecimal.ZERO)
                    .federalForeignTaxCreditDeductible(BigDecimal.ZERO)
                    .netForeignIncome(BigDecimal.ZERO);
        }

        /** The frame's case, with its permanent establishment in the one province (CorporateTaxCase). */
        static Case of(
                CorporateTaxCase c,
                TaxableIncome.Lines taxableIncome,
                SmallBusinessDeduction.Lines deduction,
                Schedule33.Lines schedule33,
                Schedule21.Lines schedule21) {
            CorporateTaxCase.Association a = c.association();
            return builder()
                    .yearStart(c.taxYearStart())
                    .yearEnd(c.taxYearEnd())
                    .taxableIncome(taxableIncome.taxableIncome())
                    .provincialTaxableIncome(taxableIncome.taxableIncome())
                    .taxableIncomeInProvinces(taxableIncome.taxableIncome())
                    .activeBusinessIncome(deduction.incomeEligible())
                    .taxableIncomeForSmallBusiness(deduction.taxableIncomeLimit())
                    .associated(a.associated())
                    .associatedLastYear(a.associatedLastYear())
                    .agreementShare(a.agreementShare())
                    .agreementTotal(a.agreementTotal())
                    // The federal limit the first year's agreement gave it is that share of $500,000 (exact: the
                    // divisor's only factors are 2 and 5).
                    .firstYearShare(
                            a.associated() && c.secondYearInTheCalendarYear() && a.firstYearBusinessLimit() != null
                                    ? a.firstYearBusinessLimit().divide(CorporateTaxLaw.BUSINESS_LIMIT)
                                    : null)
                    .taxableCapitalLastYear(
                            a.associated() ? c.taxableCapitalOfTheCalendarYearBefore() : a.taxableCapitalLastYear())
                    .taxableCapital(schedule33.taxableCapitalEmployedInCanada())
                    .associatesTaxableCapital(a.associatesTaxableCapital())
                    .businessLimitAssigned(deduction.businessLimitAssigned())
                    .foreignTaxAvailable(schedule21.taxAvailable())
                    .federalForeignTaxCreditDeductible(schedule21.deductible())
                    .netForeignIncome(schedule21.netForeignIncome())
                    .build();
        }

        /** The year's days, its first and last both counted. */
        public long days() {
            return ChronoUnit.DAYS.between(yearStart, yearEnd) + 1;
        }
    }

    /** The province's lines, unrounded; each province's own record names its schedule's lines. */
    public interface Lines {
        BigDecimal basicTax();

        BigDecimal smallBusinessDeduction();

        /** The province's foreign tax credit (Schedule 21's Part 9, 9J). */
        BigDecimal foreignTaxCredit();

        /** The lines of Schedule 5 the province's tax writes, a record of their own {@link Form}. */
        Record schedule5();

        /** Its tax after the deduction and the credit, nil at least (Schedule 5's 5G). */
        default BigDecimal tax() {
            return Amounts.excess(basicTax().subtract(smallBusinessDeduction()), foreignTaxCredit());
        }
    }

    public Lines of(Case c);
}
