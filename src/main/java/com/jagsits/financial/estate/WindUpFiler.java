package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.tax.CorporateTax;
import com.jagsits.financial.corporate.tax.CorporateTaxCalculator;
import com.jagsits.financial.corporate.tax.CorporateTaxElections;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.corporate.tax.CorporateTaxResponse;
import com.jagsits.financial.corporate.tax.CorporateTaxYear;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Filed;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Filing;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.WindUpElections;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * One run's wind-ups filed: each group's whole wind-up and each 50% solution's at a holding's line 100, with the
 * elections windUpElections gives it on corporate tax's pure path, else, choosing (the rules), by corporate tax's
 * electing calculator; each filed once for the asking, and what corporate tax refuses put on the request's fields.
 */
final class WindUpFiler {

    /** What the wind-ups ask of the pipeline: corporate tax's request for a pipeline holding's purchaser's group. */
    interface Pipelines {

        /** The pipeline group's request for {@code holding}, at its route and note, with {@code entry}'s elections. */
        CorporateTaxRequest pipelineAsked(Holding holding, @Nullable WindUpElections entry);
    }

    private final RunContext context;
    private final CorporateTaxCalculator corporateTaxCalculator;
    private final Pipelines pipelines;
    private final Year windUpYear;

    /** The request's windUpElections, each place by the filing it names. */
    private final Map<Filing, Integer> given = new HashMap<>();

    WindUpFiler(
            RunContext context,
            List<WindUpElections> entries,
            Year windUpYear,
            CorporateTaxCalculator corporateTaxCalculator,
            Pipelines pipelines) {
        this.context = context;
        this.corporateTaxCalculator = corporateTaxCalculator;
        this.pipelines = pipelines;
        this.windUpYear = windUpYear;
        for (int f = 0; f < entries.size(); f++) {
            given.putIfAbsent(Filing.of(entries.get(f)), f);
        }
    }

    /** The filings the request's windUpElections name. */
    Set<Filing> given() {
        return given.keySet();
    }

    /** The place of the request's windUpElections entry naming {@code filing}, where one does. */
    @Nullable
    Integer placeOf(Filing filing) {
        return given.get(filing);
    }

    /**
     * Each holding's corporation wound up with its subsidiaries, and each corporation no other holds, a request a
     * group: a corporation's carry-backs are its own (docs/model/shares-at-death.md, Readings), so a subsidiary
     * winds up the same in its own group and its parent's.
     */
    Map<CorporationId, CorporateTax> windUp() {
        if (context.asking().wound == null) {
            context.asking().wound = woundUp();
        }
        refuseLine100OnNoDistribution(context.asking().wound);
        return context.asking().wound;
    }

    /**
     * Refuses a holding's fiftyPercentSolutionCapitalDividend where the corporation's wind-up distributes nothing:
     * there is no distribution or dividend to elect on (s. 83(2), s. 88(2)(b)(i)).
     */
    private void refuseLine100OnNoDistribution(Map<CorporationId, CorporateTax> wound) {
        var errors = new ArrayList<ValidationError>();
        var all = context.request().getHoldings();
        for (int h = 0; h < all.size(); h++) {
            var holding = all.get(h);
            if (holding.findFiftyPercentSolutionCapitalDividend().isEmpty() || holding.isRedeemed()) {
                continue;
            }
            var whole = getRequired(wound, holding.getCorporationId()).getWindUp();
            if (!whole.fundsDistributed().isGreaterThan(Money.ZERO)) {
                errors.add(ValidationError.of(
                        "holdings[" + h + "].fiftyPercentSolutionCapitalDividend",
                        "must be left out where the wind-up distributes nothing"));
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    /**
     * Refuses two holdings of the same corporation both taking the 50% solution with different given line 100s
     * (s. 84(2), s. 88(2)(b)(iv): one dividend), where ways were chosen by policy rather than given.
     */
    void refuseConflictingLine100s(Map<PersonId, Way> ways) {
        var errors = new ArrayList<ValidationError>();
        var fiftyByCorp = new HashMap<CorporationId, Money>();
        var all = context.request().getHoldings();
        for (int h = 0; h < all.size(); h++) {
            var holding = all.get(h);
            if (holding.findFiftyPercentSolutionCapitalDividend().isEmpty()
                    || getRequired(ways, holding.getHolderId()) != Way.FIFTY_PERCENT_SOLUTION) {
                continue;
            }
            Money amount = holding.findFiftyPercentSolutionCapitalDividend().get();
            Money first = fiftyByCorp.putIfAbsent(holding.getCorporationId(), amount);
            if (first != null && !first.equals(amount)) {
                errors.add(ValidationError.of(
                        "holdings[" + h + "].fiftyPercentSolutionCapitalDividend",
                        CapitalDividendElectedOnce.Validator.DIFFERENT));
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    /**
     * Each holding's corporation and each corporation no other holds, in that order: each filed with its group. A
     * corporation redeeming the estate's shares (s. 84(3)) runs on: none.
     */
    private Set<CorporationId> tops() {
        var tops = new LinkedHashSet<CorporationId>();
        context.request().getHoldings().stream()
                .filter(holding -> !holding.isRedeemed())
                .forEach(holding -> tops.add(holding.getCorporationId()));
        var subsidiaries = new HashSet<CorporationId>();
        context.request()
                .getCorporations()
                .forEach(c -> c.getWindUp().getSubsidiaries().forEach(s -> subsidiaries.add(s.getCorporationId())));
        context.request().getCorporations().stream()
                .map(CorporateTaxYear::getId)
                .filter(id -> !subsidiaries.contains(id) && !context.request().redeems(id))
                .forEach(tops::add);
        return tops;
    }

    /**
     * Each wind-up the calculation files: each group's whole one, and each 50% solution's where the whole
     * distributes and a holding gives its own line 100.
     */
    Set<Filing> filings() {
        var wound = windUp();
        var filings = new LinkedHashSet<Filing>();
        tops().forEach(top -> filings.add(Filing.builder().corporationId(top).build()));
        for (var holding : context.request().getHoldings()) {
            if (holding.isRedeemed()) {
                continue;
            }
            holding.findPipeline()
                    .ifPresent(p -> filings.add(Filing.builder()
                            .corporationId(p.getPurchaserCorporationId())
                            .build()));
            var whole = getRequired(wound, holding.getCorporationId()).getWindUp();
            if (!whole.fundsDistributed().isGreaterThan(Money.ZERO)) {
                continue;
            }
            var elected = holding.findFiftyPercentSolutionCapitalDividend();
            if (elected.isPresent()) {
                filings.add(fiftyPercentSolution(holding.getCorporationId(), elected.get()));
            }
        }
        return filings;
    }

    /** Each entry of windUpElections naming no wind-up the calculation files, refused together. */
    void refuseUnmatched() {
        var filings = filings();
        var entries = context.request().getWindUpElections();
        var unmatched = new ArrayList<ValidationError>();
        for (int f = 0; f < entries.size(); f++) {
            if (!filings.contains(Filing.of(entries.get(f)))) {
                unmatched.add(ValidationError.of(
                        "windUpElections[" + f + "]",
                        "must name a wind-up the calculation files: a holding's corporation, or one no other holds,"
                                + " whole or at a holding's fiftyPercentSolutionCapitalDividend where it"
                                + " distributes"));
            }
        }
        if (!unmatched.isEmpty()) {
            throw new InvalidRequestException(unmatched);
        }
    }

    private static Filing fiftyPercentSolution(CorporationId corporation, Money capitalDividend) {
        return Filing.builder()
                .corporationId(corporation)
                .fiftyPercentSolutionCapitalDividend(capitalDividend)
                .build();
    }

    private Map<CorporationId, CorporateTax> woundUp() {
        var wound = new HashMap<CorporationId, CorporateTax>();
        var errors = new ArrayList<ValidationError>();
        for (var top : tops()) {
            try {
                var group = filed(Filing.builder().corporationId(top).build()).corporations();
                group.forEach(wound::putIfAbsent);
                wound.put(top, getRequired(group, top));
            } catch (InvalidRequestException e) {
                errors.addAll(e.getErrors());
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        var ordered = new LinkedHashMap<CorporationId, CorporateTax>();
        context.request().getCorporations().stream()
                .filter(c -> !context.request().redeems(c.getId()))
                .forEach(c -> ordered.put(c.getId(), getRequired(wound, c.getId())));
        return ordered;
    }

    /**
     * The holdings leaving out their 50% solution capital dividend where the wind-up can pay one: it distributes a
     * capital dividend (or a co-holder taking the 50% solution elects one on the same corporation), and the
     * corporation's own election isn't given.
     */
    List<Holding> capitalDividendsLeft(Map<CorporationId, CorporateTax> wound) {
        var redeeming = new HashSet<PersonId>();
        context.request().getHoldings().stream()
                .filter(Holding::isRedeemed)
                .forEach(h -> redeeming.add(h.getHolderId()));
        // A deceased with a holding redeemed takes no 50% solution (one way a deceased).
        return context.request().getHoldings().stream()
                .filter(h -> h.findFiftyPercentSolutionCapitalDividend().isEmpty())
                .filter(h -> !redeeming.contains(h.getHolderId()))
                .filter(h -> {
                    var whole = getRequired(wound, h.getCorporationId()).getWindUp();
                    if (!whole.fundsDistributed().isGreaterThan(Money.ZERO)
                            || electsCapitalDividend(h.getCorporationId())) {
                        return false;
                    }
                    return whole.capitalDividend().isGreaterThan(Money.ZERO)
                            || (h.findWay()
                                            .filter(w -> w == Way.FIFTY_PERCENT_SOLUTION)
                                            .isPresent()
                                    && hasGivenFiftyLine100(h.getCorporationId()));
                })
                .toList();
    }

    private boolean hasGivenFiftyLine100(CorporationId corporation) {
        return context.request().getHoldings().stream()
                .filter(h -> h.getCorporationId().equals(corporation))
                .anyMatch(h ->
                        h.findWay().filter(w -> w == Way.FIFTY_PERCENT_SOLUTION).isPresent()
                                && h.findFiftyPercentSolutionCapitalDividend().isPresent());
    }

    /** Whether the request gives the corporation's wind-up its s. 83(2) election (T2054 line 100). */
    boolean electsCapitalDividend(CorporationId corporation) {
        return context.request().getCorporations().stream()
                .filter(c -> c.getId().equals(corporation))
                .anyMatch(c -> c.getWindUp().findCapitalDividendElected().isPresent());
    }

    /** The corporation and its subsidiaries in the context.request(), each subsidiary before its parent. */
    private Map<CorporationId, CorporateTaxYear> group(CorporationId top) {
        var group = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        addWithSubsidiaries(top, group);
        return group;
    }

    private void addWithSubsidiaries(CorporationId id, Map<CorporationId, CorporateTaxYear> group) {
        if (group.containsKey(id)) {
            return;
        }
        var corporation = context.request().getCorporations().stream()
                .filter(c -> c.getId().equals(id))
                .findFirst()
                .orElseThrow();
        corporation.getWindUp().getSubsidiaries().forEach(s -> addWithSubsidiaries(s.getCorporationId(), group));
        group.put(id, corporation);
    }

    /**
     * The wind-up filed: with the elections windUpElections gives it on corporate tax's pure path; else, choosing
     * (the rules), by corporate tax's electing calculator, kept for the electing calculator's WIND_UPS to write
     * (docs/model/shares-at-death.md, Sources); else refused.
     */
    CorporateTaxResponse filed(Filing filing) {
        var place = given.get(filing);
        var response = place != null ? filedAsGiven(filing, place) : chosenWindUp(filing);
        response.corporations()
                .values()
                .forEach(c -> context.asking().tables = context.asking().tables.plus(c.tables()));
        return response;
    }

    private CorporateTaxResponse chosenWindUp(Filing filing) {
        var known = context.asking().filedCache.get(filing);
        if (known != null) {
            return known.response();
        }
        var pipelineHolding = PipelineRules.findHolding(context.request(), filing.corporationId());
        if (pipelineHolding.isPresent()) {
            var h = pipelineHolding.get();
            var asked = pipelines.pipelineAsked(h, null);
            var cached = context.asking().pipelineFiledCache.get(asked);
            if (cached != null) {
                context.asking().filedCache.put(filing, cached);
                return cached.response();
            }
            if (!context.choosing()) {
                throw new InvalidRequestException(List.of(ValidationError.of(
                        "windUpElections",
                        "must give each wind-up the calculation files its elections: one is left out")));
            }
            OptimizingCalculator.Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized;
            try {
                optimized = corporateTaxCalculator.optimized(asked);
            } catch (InvalidRequestException e) {
                throw mapPipelineErrors(e, h, asked, null);
            }
            var filed = Filed.builder()
                    .request(optimized.request().request())
                    .response(optimized.result())
                    .build();
            context.asking().pipelineFiledCache.put(asked, filed);
            context.asking().filedCache.put(filing, filed);
            return filed.response();
        }
        if (!context.choosing()) {
            throw new InvalidRequestException(List.of(ValidationError.of(
                    "windUpElections", "must give each wind-up the calculation files its elections: one is left out")));
        }
        var asked = asked(filing, null);
        var toRun = withWholeBaseElections(filing, asked);
        OptimizingCalculator.Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized;
        try {
            optimized = corporateTaxCalculator.optimized(toRun);
        } catch (InvalidRequestException e) {
            throw onTheRequest(onTheCorporations(e, asked), filing, asked, null);
        }
        context.asking()
                .filedCache
                .put(
                        filing,
                        Filed.builder()
                                .request(optimized.request().request())
                                .response(optimized.result())
                                .build());
        return optimized.result();
    }

    /**
     * When filing a 50% solution line 100 on a top-level corporation whose whole wind-up is already filed and whose
     * subsidiaries have no RDTOH (so their payouts, splits and bumps cannot move with the parent's line 100), pre-fills
     * the non-payout elections of the top corporation and all elections of its subsidiaries from the whole wind-up.
     */
    private CorporateTaxRequest withWholeBaseElections(Filing filing, CorporateTaxRequest asked) {
        if (filing.fiftyPercentSolutionCapitalDividend() == null) {
            return asked;
        }
        var wholeFiling = Filing.builder().corporationId(filing.corporationId()).build();
        var whole = context.asking().filedCache.get(wholeFiling);
        if (whole == null) {
            return asked;
        }
        var topId = filing.corporationId();
        var wholeCorps = whole.request().getCorporations();
        var wholeTaxes = whole.response().corporations();
        if (wholeCorps.size() != asked.getCorporations().size()) {
            return asked;
        }
        for (var c : wholeCorps) {
            var windUp = c.findWindUp().orElse(null);
            if (!c.getId().equals(topId)) {
                if (windUp != null && windUp.findFundsDistributed().isPresent()) {
                    var tax = getRequired(wholeTaxes, c.getId());
                    if (tax.eligibleRdtohBeforeRefund().isPositive()
                            || tax.nonEligibleRdtohBeforeRefund().isPositive()) {
                        return asked;
                    }
                }
            } else {
                if (windUp == null
                        || !c.getDividendsPaid().capital().isZero()
                        || !windUp.getSharesDistributed().isEmpty()) {
                    return asked;
                }
            }
        }
        var electionsByCorp = new HashMap<CorporationId, CorporateTaxElections>(wholeCorps.size());
        for (var c : wholeCorps) {
            var elections = CorporateTaxElections.of(c);
            if (c.getId().equals(topId)) {
                var windUp = elections
                        .findWindUp()
                        .map(w -> w.withFundsDistributed(null)
                                .withCapitalDividendElected(null)
                                .withEligibleDividendDesignated(null)
                                .withSeparateDividend(null))
                        .orElse(null);
                elections = elections.withWindUp(windUp).withInstalments(null);
            }
            electionsByCorp.put(c.getId(), elections);
        }
        var updated = new ArrayList<CorporateTaxYear>(asked.getCorporations().size());
        for (var c : asked.getCorporations()) {
            var elected = electionsByCorp.get(c.getId());
            updated.add(elected == null ? c : elected.applyTo(c));
        }
        return asked.withCorporations(updated);
    }

    /** Maps a group's corporate tax errors from {@code asked}'s corporation index to the request's. */
    private InvalidRequestException onTheCorporations(InvalidRequestException e, CorporateTaxRequest asked) {
        var ids = asked.getCorporations().stream().map(CorporateTaxYear::getId).toList();
        return new InvalidRequestException(e.getErrors().stream()
                .map(error -> WindUpElectionsOfTheRequest.Validator.onTheCorporation(error, ids, context.request()))
                .toList());
    }

    /**
     * For a 50% solution filing, maps errors on {@code filing.corporationId()}'s
     * {@code windUp.capitalDividendElected} (set from {@code filing.fiftyPercentSolutionCapitalDividend()}) back to
     * each matching holding's {@code fiftyPercentSolutionCapitalDividend}, leaving any subsidiary's own errors on
     * its path.
     */
    private InvalidRequestException onTheRequest(
            InvalidRequestException e, Filing filing, CorporateTaxRequest asked, @Nullable Integer place) {
        Money limit = filing.fiftyPercentSolutionCapitalDividend();
        if (limit == null) {
            return e;
        }
        int corpIndex = corporationIndexOf(filing.corporationId());
        if (corpIndex < 0) {
            return e;
        }
        String corpField = "corporations[" + corpIndex + "].windUp.capitalDividendElected";
        String entryField = null;
        if (place != null) {
            var groupCorps = asked.getCorporations();
            for (int i = 0; i < groupCorps.size(); i++) {
                if (groupCorps.get(i).getId().equals(filing.corporationId())) {
                    entryField = "windUpElections[" + place + "].corporations[" + i + "].windUp.capitalDividendElected";
                    break;
                }
            }
        }
        var holdingsIndices = new ArrayList<Integer>();
        var all = context.request().getHoldings();
        for (int h = 0; h < all.size(); h++) {
            var candidate = all.get(h);
            if (candidate.getCorporationId().equals(filing.corporationId())
                    && candidate
                            .findFiftyPercentSolutionCapitalDividend()
                            .filter(limit::equals)
                            .isPresent()) {
                holdingsIndices.add(h);
            }
        }
        if (holdingsIndices.isEmpty()) {
            return e;
        }
        var mapped = new ArrayList<ValidationError>();
        for (var err : e.getErrors()) {
            if (err.field().equals(corpField)
                    || (entryField != null && err.field().equals(entryField))) {
                for (int h : holdingsIndices) {
                    mapped.add(err.withField("holdings[" + h + "].fiftyPercentSolutionCapitalDividend"));
                }
            } else {
                mapped.add(err);
            }
        }
        return new InvalidRequestException(mapped);
    }

    /**
     * The wind-up with the entry's elections, on corporate tax's pure path: a hit where the rules filed it at the
     * same complete request. Refused where an election is left out, on the entry; what corporate tax refuses of a
     * corporation's elections on the entry's corporation, the rest on the request's corporation.
     */
    private CorporateTaxResponse filedAsGiven(Filing filing, int place) {
        var entry = context.request().getWindUpElections().get(place);
        var pipelineHolding = PipelineRules.findHolding(context.request(), filing.corporationId());
        if (pipelineHolding.isPresent()) {
            var h = pipelineHolding.get();
            var asked = pipelines.pipelineAsked(h, entry);
            var known = context.asking().filedCache.get(filing);
            if (known != null && known.request().equals(asked)) {
                return known.response();
            }
            var notGiven = CorporateTaxCalculator.notGiven(asked);
            if (!notGiven.isEmpty()) {
                throw new InvalidRequestException(List.of(ValidationError.of(
                        "windUpElections[" + place + "]",
                        "must give every election the wind-up takes: " + String.join(", ", notGiven))));
            }
            CorporateTaxResponse response;
            try {
                response = corporateTaxCalculator.calculate(CorporateTaxCalculator.elected(asked));
            } catch (InvalidRequestException e) {
                throw mapPipelineErrors(e, h, asked, place);
            }
            var filed = Filed.builder().request(asked).response(response).build();
            context.asking().filedCache.put(filing, filed);
            context.asking().pipelineFiledCache.put(asked, filed);
            return response;
        }
        var asked = asked(filing, entry);
        var known = context.asking().filedCache.get(filing);
        if (known != null && known.request().equals(asked)) {
            return known.response();
        }
        var notGiven = CorporateTaxCalculator.notGiven(asked);
        if (!notGiven.isEmpty()) {
            throw new InvalidRequestException(List.of(ValidationError.of(
                    "windUpElections[" + place + "]",
                    "must give every election the wind-up takes: " + String.join(", ", notGiven))));
        }
        CorporateTaxResponse response;
        try {
            response = corporateTaxCalculator.calculate(CorporateTaxCalculator.elected(asked));
        } catch (InvalidRequestException e) {
            throw onTheRequest(onTheEntry(e, place, asked), filing, asked, place);
        }
        context.asking()
                .filedCache
                .put(filing, Filed.builder().request(asked).response(response).build());
        return response;
    }

    /** Corporate tax's errors on {@code asked}'s corporations, each an election's on the entry's, else the request's. */
    private InvalidRequestException onTheEntry(InvalidRequestException e, int place, CorporateTaxRequest asked) {
        var ids = asked.getCorporations().stream().map(CorporateTaxYear::getId).toList();
        return new InvalidRequestException(e.getErrors().stream()
                .map(error -> WindUpElectionsOfTheRequest.Validator.onTheEntry(error, place, ids, context.request()))
                .toList());
    }

    /** Maps errors from a pipeline corporate tax filing back onto the entry, request corporation, or holding. */
    InvalidRequestException mapPipelineErrors(
            InvalidRequestException e, Holding holding, CorporateTaxRequest asked, @Nullable Integer place) {
        var ids = asked.getCorporations().stream().map(CorporateTaxYear::getId).toList();
        var purchaserId = holding.findPipeline().orElseThrow().getPurchaserCorporationId();
        int holdingIndex = context.request().getHoldings().indexOf(holding);
        var mapped = new ArrayList<ValidationError>();
        for (var error : e.getErrors()) {
            String field = error.field();
            boolean onPurchaser = false;
            boolean isElection = false;
            if (field.startsWith("corporations[")) {
                int open = "corporations[".length();
                int close = field.indexOf(']', open);
                if (close > open) {
                    int idx = Integer.parseInt(field.substring(open, close));
                    if (idx >= 0 && idx < ids.size() && ids.get(idx).equals(purchaserId)) {
                        onPurchaser = true;
                        String sub = field.substring(close + 2);
                        isElection = CorporateTaxElections.isElectionField(sub);
                    }
                }
            }
            if (onPurchaser && !(place != null && isElection)) {
                mapped.add(holdingIndex >= 0 ? error.withField("holdings[" + holdingIndex + "].pipeline") : error);
            } else {
                mapped.add(
                        place != null
                                ? WindUpElectionsOfTheRequest.Validator.onTheEntry(error, place, ids, context.request())
                                : WindUpElectionsOfTheRequest.Validator.onTheCorporation(
                                        error, ids, context.request()));
            }
        }
        return new InvalidRequestException(mapped);
    }

    /**
     * Corporate tax's request for the filing: the group as the request's corporations have it, the entry's
     * elections set, a 50% solution's corporation's capital dividend elected at its line 100 (s. 83(2)), and its
     * associates outside the group given on each named group's first member (s. 125(3), (5.1)), as the routes
     * were weighed.
     */
    private CorporateTaxRequest asked(Filing filing, @Nullable WindUpElections entry) {
        var group = group(filing.corporationId());
        if (entry != null) {
            entry.getCorporations()
                    .forEach(elections -> group.computeIfPresent(elections.getId(), (_, c) -> elections.applyTo(c)));
        }
        var limit = filing.fiftyPercentSolutionCapitalDividend();
        if (limit != null) {
            group.computeIfPresent(
                    filing.corporationId(), (_, c) -> c.withWindUp(c.getWindUp().withCapitalDividendElected(limit)));
        }
        return CorporateTaxRequest.builder()
                .year(windUpYear)
                .corporations(DefaultSharesAtDeathCalculator.withOutsideAssociates(context.request(), group.values()))
                .precedingYears(context.request().getPrecedingYears())
                .lawChanges(context.request().getLawChanges())
                .build();
    }

    Map<CorporationId, CorporateTax> limitedTo(Holding holding, Money limitOfWhole) {
        return filed(fiftyPercentSolution(holding.getCorporationId(), limitOfWhole))
                .corporations();
    }

    private int corporationIndexOf(CorporationId id) {
        var all = context.request().getCorporations();
        for (int k = 0; k < all.size(); k++) {
            if (all.get(k).getId().equals(id)) {
                return k;
            }
        }
        return -1;
    }
}
