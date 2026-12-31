package com.jagsits.financial.personal.benefit.credit;

import com.jagsits.financial.common.InflationIndex;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.WorkingMoney;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsRequest;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.PaidTo;
import com.jagsits.financial.personal.benefit.credit.SalesTaxCreditCalculator.SalesTaxCreditsResponse.ProvincialBenefit;
import java.time.LocalDate;
import java.time.Year;
import java.time.YearMonth;
import java.util.Map;
import java.util.SortedMap;
import org.jspecify.annotations.Nullable;

/**
 * One province's sales tax credit for a benefit year (from July), on the base year's net incomes, and how its year is
 * paid. Another province is another implementation, a bean of the province's own config; the calculator picks by the
 * recipient's province.
 */
interface ProvincialSalesTaxCredit {

    Province province();

    TablesUsed tablesUsed(Year benefitYear);

    TablesUsed tablesUsed(Year benefitYear, Family family);

    WorkingMoney annual(Year benefitYear, Family family, InflationIndex inflation);

    /**
     * Whether, of a couple whose federal credit goes to the one born on {@code birthDate}, the Minister designates the
     * spouse for this credit (ITA s. 122.5(5) as the province's act applies it), by the administration's stated
     * practice.
     */
    boolean designatesSpouse(Year benefitYear, LocalDate birthDate, LocalDate spouseBirthDate);

    LocalDate paymentDate(YearMonth month);

    /**
     * Of what was paid of the province's benefit for a benefit year's months in excess of what is now determined
     * ({@code excess}; negative where less was paid), what the recipient repays: the province's own rule.
     */
    Money repayable(Year benefitYear, Money excess);

    /**
     * The credit for {@code month} of a year whose amount on the month's family is {@code annual}, if the recipient is
     * eligible for it by the province's own test, as twelve times itself: a month's credit a year's ÷ 12, divided
     * only for a payment, so twelve months total the year exactly.
     */
    WorkingMoney forMonth(YearMonth month, WorkingMoney annual, Recipient recipient);

    /**
     * What is paid in each of a benefit year's months for the credits the recipient has for them, each as twelve times
     * itself as the credits are: the months' own, or the year's at once as the province pays a small year or one the
     * recipient asked to have so.
     */
    SortedMap<YearMonth, WorkingMoney> paid(SortedMap<YearMonth, WorkingMoney> credits, Recipient recipient);

    /**
     * The other credits of the benefit the province pays this one in, for the request's benefit year: none where it
     * pays this one alone.
     */
    BenefitCredits benefitCredits(SalesTaxCreditsRequest request, InflationIndex inflation);

    /** Rent paid for a principal residence read for the province's residence credit, where the province has one. */
    // Named by the request's @FormLineByJurisdiction, which reads it reflectively.
    @SuppressWarnings("unused")
    default Money rentPaid(SalesTaxCreditsRequest.Residence residence) {
        return residence.getRent();
    }

    /** Property tax paid for a principal residence read for the province's residence credit, where the province has one. */
    // Named by the request's @FormLineByJurisdiction, which reads it reflectively.
    @SuppressWarnings("unused")
    default Money propertyTaxPaid(SalesTaxCreditsRequest.Residence residence) {
        return residence.getPropertyTax();
    }

    /**
     * A benefit year's other credits of the province's benefit, month by month, and the benefit as the province
     * reports it.
     */
    interface BenefitCredits {

        Map<PaidTo, WorkingMoney> forMonth(YearMonth month);

        ProvincialBenefit benefit(
                YearMonth month, Money paid, Money paidToSpouse, @Nullable LocalDate paymentDate, TablesUsed tables);
    }
}
