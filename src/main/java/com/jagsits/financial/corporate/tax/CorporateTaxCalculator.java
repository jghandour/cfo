package com.jagsits.financial.corporate.tax;

import com.jagsits.financial.common.Elected;
import com.jagsits.financial.common.Election;
import com.jagsits.financial.common.OptimizingCalculator.Optimized;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.reference.Calculator;
import java.util.List;
import java.util.Set;

/**
 * One year of a group of corporations, each its T2 ({@link CorporateTax}) and the group's totals. The law's figures a
 * projection needs before or without the year's facts are {@link CorporateTaxRules}'.
 */
public interface CorporateTaxCalculator extends Calculator {

    /** Each election the request leaves out chosen by its policy, then the year filed with them. */
    default CorporateTaxResponse calculate(CorporateTaxRequest request) {
        return optimized(request).result();
    }

    /**
     * As {@link #calculate(CorporateTaxRequest)}, with the complete request it filed: what another calculator files
     * again on the pure path ({@link #calculate(Elected)}) reads its elections from (docs/architecture.md).
     */
    Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized(CorporateTaxRequest request);

    /**
     * As {@link #calculate(CorporateTaxRequest)}, for a winding-up's route tried rather than filed ({@link
     * WindUpGroups}' search where the request gives no route): the wind-up's split given of each corporation the ways
     * tried reach, its s. 83(2) election (T2054 line 100) and s. 89(14) designation, paid at most what the deemed
     * dividend of the route tried leaves, as the split pays it, rather than refused past it: the split is the request's
     * for the route it files, a planner's convention on another (docs/model/shares-at-death.md, Conventions). Every
     * other corporation's split, a route listed among them, is refused past its deemed dividend as filed. Why it's a
     * method beside the entry point, not a request's fact or the caller's cap: docs/architecture.md, One entry point.
     *
     * @param tried the corporations whose deemed dividend the ways tried reach: each subsidiary whose way is tried and
     *     every corporation it winds up into, up to the top parent
     */
    CorporateTaxResponse tried(CorporateTaxRequest request, Set<CorporationId> tried);

    /**
     * The year filed with every election given, choosing nothing.
     *
     * @throws com.jagsits.financial.common.validation.InvalidRequestException naming what it refuses of the elections
     *     and each the year worked shows missing
     */
    CorporateTaxResponse calculate(Elected<CorporateTaxRequest> request);

    /**
     * The request as the elections-checked input {@code calculate} takes.
     *
     * @throws IllegalArgumentException naming the elections the request leaves out
     */
    static Elected<CorporateTaxRequest> elected(CorporateTaxRequest request) {
        return Elected.of(request, ElectingCorporateTaxCalculator.ELECTIONS);
    }

    /** The form lines of the elections the request leaves out, in the order the electing calculator chooses them. */
    static List<String> notGiven(CorporateTaxRequest request) {
        return ElectingCorporateTaxCalculator.ELECTIONS.stream()
                .filter(e -> !e.given(request))
                .map(Election::formLine)
                .toList();
    }
}
