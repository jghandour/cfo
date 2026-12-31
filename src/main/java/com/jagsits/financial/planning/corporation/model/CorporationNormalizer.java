package com.jagsits.financial.planning.corporation.model;

import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.id.AccountId;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.common.Normalized;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fills each share-class dividend's first payment (January 1 of the start year), its business income's and running
 * costs' first day (the start date), a chequing account when it has no cash account, and a freeze's new shares (a
 * nominal subscription for each dependant) when it names no one.
 */
public interface CorporationNormalizer {

    /**
     * `taken`: every account id in the plan.
     */
    Normalized<Corporation> normalize(
            Corporation corporation,
            Set<AccountId> taken,
            LocalDate startDate,
            Province province,
            List<PersonId> dependants);

    /**
     * Holders in more than one province, or none known while the plan lists another ({@code listed}), make it a guess,
     * reported.
     */
    Normalized<Map<CorporationId, Province>> provinces(
            List<Corporation> corporations, Map<PersonId, Province> people, Set<Province> listed, Year startYear);
}
