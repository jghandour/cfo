package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.corporation.projector.YearEndValues;
import java.time.Year;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * What the corporations are worth at a year's end, with what they paid the household as the run gives it. Public as {@link FreezeTerms}' answer, which a proxy of the bean (the counts' test) must reach.
 */
@FunctionalInterface
public interface YearEnds {
    YearEndValues paying(Supplier<Function<Year, Map<PersonId, Map<CorporationId, Money>>>> paid);
}
