package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.personal.registered.RrspRules;
import com.jagsits.financial.personal.tax.PersonalTaxRules;
import com.jagsits.financial.planning.person.PensionRules;
import java.time.Year;
import java.util.List;
import java.util.stream.Stream;
import lombok.Builder;

/**
 * The ages the optimizer offers a choice at, read from the rules that set them in the plan's first year.
 *
 * @param pensionIncome   the pension income amount's (ITA s. 118(3), (7)): a RRIF's payments are pension income from it
 * @param oasStart        OAS's earliest (OAS Act s. 3(1)): the recovery tax and the pension's income begin
 * @param latestRrifStart the latest an RRSP converts by (ITA s. 146(1) "maturity")
 */
@Builder(toBuilder = true)
record OptionAges(int pensionIncome, int oasStart, int latestRrifStart) {

    static OptionAges of(Year year, PersonalTaxRules tax, PensionRules pensions, RrspRules rrsp) {
        return OptionAges.builder()
                .pensionIncome(tax.pensionIncomeFromAge(year))
                .oasStart(pensions.oasEarliestAge())
                .latestRrifStart(rrsp.latestConversionAge())
                .build();
    }

    /** An RRSP's conversion: at the pension income amount's age, and the latest. */
    List<Integer> rrifConversions() {
        return Stream.of(pensionIncome, latestRrifStart).distinct().toList();
    }

    /** Before OAS and before a RRIF's withdrawals: a realizing window's or a closing's end. */
    List<Integer> beforeOasAndRrif() {
        return Stream.of(oasStart, latestRrifStart).distinct().toList();
    }
}
