package com.jagsits.financial.estate;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.CorporationsStatute;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.OptimizingCalculator;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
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
import com.jagsits.financial.corporate.tax.Opening;
import com.jagsits.financial.corporate.tax.WindUpYear;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Filed;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Filing;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.Held;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.HoldingKey;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineBasis;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineHeld;
import com.jagsits.financial.estate.DefaultSharesAtDeathCalculator.PipelineNoteSearcher;
import com.jagsits.financial.estate.SharesAtDeath.Way;
import com.jagsits.financial.estate.SharesAtDeathCalculator.AtDeath;
import com.jagsits.financial.estate.SharesAtDeathCalculator.Holding;
import com.jagsits.financial.estate.SharesAtDeathCalculator.WindUpElections;
import com.jagsits.financial.personal.tax.*;
import java.time.Year;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * One run's post-mortem pipelines (s. 84.1, 88(1)): each pipeline holding's note within its hard cost and its route
 * (NewCo's property received in kind or paid out), chosen or given, NewCo's group filed at them, and the holdings as
 * the pipeline pays them; corporate tax's request for a pipeline holding's purchaser group, for the wind-ups too.
 */
@RequiredArgsConstructor
final class Pipeline {

    /** What the pipeline asks of its run: a holding as the wind-ups pay it, and a holding's dividends as paid. */
    interface Work extends WayOutcomes {

        /** What the wind-ups {@code wound} pay the holding each way. */
        Held held(Holding holding, Map<CorporationId, CorporateTax> wound);

        /** The holding with {@code way}'s dividends as {@code paid}. */
        Held paidAs(Holding holding, Held held, Way way, SharesAtDeathCalculator.Distribution paid);
    }

    private final RunContext context;
    private final WindUpFiler windUps;
    private final ValueAtDeath values;
    private final EstateReturns estateReturns;
    private final LossCarriedBackChosen lossCarriedBack;
    private final SharesAtDeathRules rules;
    private final CorporateTaxCalculator corporateTaxCalculator;
    private final @Nullable PipelineNoteSearcher noteSearcher;
    private final Year windUpYear;

    /** Evaluations for one note search (the calculator's capitalDividendLimit). */
    private final int capitalDividendLimit;

    /** Whether each pipeline derived inside a tooth is also filed and checked (a test's check; the beans' never). */
    private final boolean derivedWindUpsChecked;

    /** Rounds for NewCo's refund kept to settle in (the calculator's). */
    private final int refundKeptRounds;

    private final Work work;

    /** Each holding's operating corporation as it stood immediately before the death, its policies at their values then. */
    private final Map<HoldingKey, CorporateTaxYear> opCoAtDeathsCache = new HashMap<>();

    /**
     * Each pipeline's note within the shares' hard cost (s. 84.1(1)(b)) and their value at death (a note past it,
     * NewCo's shares worth less than nil, is out of scope: docs/model/README.md, Scope), and its paid-up capital A
     * within what NewCo's corporations statute lets it add to stated capital, the consideration for its shares
     * (their value at death less the note, nil where the note is left out): every holding's together.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "84.1(1)", name = "Non-arm's length sale of shares")
    @StatuteByJurisdiction(by = CorporationsStatute.class)
    void refusePipelineNotes(Map<CorporationId, CorporateTax> wound) {
        var errors = new ArrayList<ValidationError>();
        var all = context.request().getHoldings();
        for (int h = 0; h < all.size(); h++) {
            var holding = all.get(h);
            var pipeline = holding.findPipeline().orElse(null);
            if (pipeline == null) {
                continue;
            }
            Money value = values.holdingValue(holding, wound);
            var basis = pipelineBasis(holding, value);
            var note = pipeline.findNote();
            if (note.isPresent() && note.get().isGreaterThan(basis.hardCost())) {
                errors.add(ValidationError.of(
                        "holdings[" + h + "].pipeline.note",
                        "must be at most the shares' hard cost (s. 84.1(1)(b)): $" + basis.hardCost()));
            } else if (note.isPresent() && note.get().isGreaterThan(value)) {
                errors.add(ValidationError.of(
                        "holdings[" + h + "].pipeline.note",
                        "must be at most the shares' value at death: a note past it isn't covered"
                                + " (docs/model/README.md, Scope): $" + value));
            } else {
                Money consideration = value.minus(note.orElse(Money.ZERO));
                if (pipeline.getPaidUpCapital().isGreaterThan(consideration)) {
                    var statute = CorporationsStatute.of(
                            corporateYear(holding.getCorporationId()).getProvince());
                    errors.add(ValidationError.of(
                            "holdings[" + h + "].pipeline.paidUpCapital",
                            "must be at most the consideration for NewCo's shares, their value at death less the"
                                    + " note (" + statute.getStatedCapitalLimit() + "): $" + consideration));
                }
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    private CorporateTaxYear corporateYear(CorporationId id) {
        return context.request().getCorporations().stream()
                .filter(c -> c.getId().equals(id))
                .findFirst()
                .orElseThrow();
    }

    /**
     * The paid-up capital of the deceased's shares immediately before the sale to NewCo, just after the death (s.
     * 84.1(1)(b) E(i)): the holding's, else the corporation's as it stood at the death where the request gives it
     * (atDeath), else its year's.
     */
    private Money opCoPaidUpCapital(Holding holding) {
        return holding.findSharesPaidUpCapital().orElseGet(() -> {
            var id = holding.getCorporationId();
            var w = context.request()
                    .atDeathOf(holding.getHolderId())
                    .flatMap(at -> at.getCorporations().stream()
                            .filter(c -> c.getId().equals(id))
                            .findFirst())
                    .flatMap(CorporateTaxYear::findWindUp)
                    .orElseGet(() -> corporateYear(id).getWindUp());
            return w.getShareClasses().stream()
                    .map(WindUpYear.ClassOfShares::getPaidUpCapital)
                    .reduce(w.getPaidUpCapital(), Money::plus);
        });
    }

    PipelineBasis pipelineBasis(Holding holding, Money value) {
        var pipeline = holding.findPipeline().orElseThrow();
        Money opCoPuc = opCoPaidUpCapital(holding);
        Money groundAcb = value.minus(pipeline.getValuationDayExcess())
                .minus(pipeline.getCapitalGainsDeductionClaimed())
                .atLeastZero();
        Money hardCost = opCoPuc.max(groundAcb);
        // Within the hard cost and the value at death, and leaving NewCo's shares a consideration of A at least.
        Money noteLimit = hardCost.min(value)
                .min(value.minus(pipeline.getPaidUpCapital()))
                .atLeastZero();
        return PipelineBasis.builder()
                .valueAtDeath(value)
                .paidUpCapital(opCoPuc)
                .groundAcb(groundAcb)
                .hardCost(hardCost)
                .noteLimit(noteLimit)
                .build();
    }

    private CorporateTaxYear opCoAtDeath(PersonId deceased, CorporationId opCoId) {
        return opCoAtDeathsCache.computeIfAbsent(HoldingKey.of(deceased, opCoId), _ -> {
            var at = context.request().atDeathOf(deceased);
            var source = at.map(AtDeath::getCorporations)
                    .flatMap(list ->
                            list.stream().filter(c -> c.getId().equals(opCoId)).findFirst())
                    .orElseGet(() -> corporateYear(opCoId));
            return values.policiesBefore(source, deceased);
        });
    }

    void ensurePipelineChosen(Map<CorporationId, CorporateTax> wound, PersonalTaxResponse withoutShares) {
        var byHolder = new LinkedHashMap<PersonId, List<Held>>();
        for (var holding : context.request().getHoldings()) {
            var person = holding.getHolderId();
            var cached = context.asking().heldCache.get(person);
            if (cached != null) {
                byHolder.putIfAbsent(person, cached);
                continue;
            }
            byHolder.computeIfAbsent(person, _ -> new ArrayList<>()).add(work.held(holding, wound));
        }
        choosePipelineFor(byHolder, withoutShares);
    }

    void choosePipelineFor(Map<PersonId, List<Held>> byHolder, PersonalTaxResponse withoutShares) {
        var propertyPolicy = context.request().getPolicy().getPropertyDistributed();
        for (var entry : byHolder.entrySet()) {
            PersonId person = entry.getKey();
            var personHoldings = getRequired(context.holdings(), person);
            if (personHoldings.stream().noneMatch(h -> h.findPipeline().isPresent())) {
                continue;
            }
            List<Held> current = entry.getValue();
            if (current.stream().allMatch(h -> h.pipeline() != null)) {
                continue;
            }
            var best = new ArrayList<Held>(current.size());
            for (int j = 0; j < current.size(); j++) {
                var h = current.get(j);
                var reqH = personHoldings.get(j);
                if (h.pipeline() != null) {
                    best.add(h);
                } else {
                    var pReq = reqH.findPipeline().orElseThrow();
                    boolean initRoute = pReq.findPropertyDistributed()
                            .or(() -> PipelineRules.findRouteFixed(context.request(), reqH))
                            .orElse(false);
                    var basis = pipelineBasis(reqH, h.value());
                    Money initNote = pReq.findNote().orElse(basis.noteLimit());
                    best.add(h.toBuilder()
                            .pipeline(pipelineHeld(reqH, h.value(), initRoute, initNote))
                            .build());
                }
            }
            Province province = context.province(person);
            for (int j = 0; j < best.size(); j++) {
                var reqH = personHoldings.get(j);
                var pReq = reqH.findPipeline().orElseThrow();
                var key = HoldingKey.of(person, reqH.getCorporationId());
                Money value = best.get(j).value();
                var givenRoute =
                        pReq.findPropertyDistributed().or(() -> PipelineRules.findRouteFixed(context.request(), reqH));
                var givenNote = pReq.findNote();
                boolean sameCachedRoute = context.asking().pipelineRoutes.containsKey(key)
                        && (givenRoute.isEmpty()
                                || givenRoute
                                        .get()
                                        .equals(context.asking().pipelineRoutes.get(key)));
                if (sameCachedRoute && context.asking().pipelineNotes.containsKey(key)) {
                    boolean r = getRequired(context.asking().pipelineRoutes, key);
                    Money n = givenNote.orElseGet(() -> getRequired(context.asking().pipelineNotes, key));
                    var pHeld = pipelineHeld(reqH, value, r, n);
                    best.set(j, best.get(j).toBuilder().pipeline(pHeld).build());
                    continue;
                }
                boolean chosenRoute;
                Money chosenNote;
                PipelineHeld chosenPipeline;
                if (givenRoute.isPresent()) {
                    chosenRoute = givenRoute.get();
                    chosenNote = givenNote.orElseGet(
                            () -> choosePipelineNote(reqH, value, chosenRoute, withoutShares, best));
                    chosenPipeline = pipelineHeld(reqH, value, chosenRoute, chosenNote);
                } else {
                    Money noteFalse =
                            givenNote.orElseGet(() -> choosePipelineNote(reqH, value, false, withoutShares, best));
                    var heldFalse = pipelineHeld(reqH, value, false, noteFalse);
                    if (routeInvariant(reqH, value)) {
                        chosenRoute = false;
                        chosenNote = noteFalse;
                        chosenPipeline = heldFalse;
                    } else {
                        var trialFalse = new ArrayList<>(best);
                        trialFalse.set(
                                j,
                                trialFalse.get(j).toBuilder()
                                        .pipeline(heldFalse)
                                        .build());
                        Money scoreFalse =
                                pipelineRouteScore(person, trialFalse, province, withoutShares, propertyPolicy);

                        Money noteTrue =
                                givenNote.orElseGet(() -> choosePipelineNote(reqH, value, true, withoutShares, best));
                        var heldTrue = pipelineHeld(reqH, value, true, noteTrue);
                        var trialTrue = new ArrayList<>(best);
                        trialTrue.set(
                                j,
                                trialTrue.get(j).toBuilder().pipeline(heldTrue).build());
                        Money scoreTrue =
                                pipelineRouteScore(person, trialTrue, province, withoutShares, propertyPolicy);

                        if (scoreTrue.isGreaterThan(scoreFalse)) {
                            chosenRoute = true;
                            chosenNote = noteTrue;
                            chosenPipeline = heldTrue;
                        } else {
                            chosenRoute = false;
                            chosenNote = noteFalse;
                            chosenPipeline = heldFalse;
                        }
                    }
                }
                context.asking().pipelineRoutes.put(key, chosenRoute);
                context.asking().pipelineNotes.put(key, chosenNote);
                best.set(j, best.get(j).toBuilder().pipeline(chosenPipeline).build());
            }
            var finalized = List.copyOf(best);
            entry.setValue(finalized);
            if (context.asking().capitalDividendLimits.containsKey(person)) {
                context.asking().heldCache.put(person, finalized);
            }
        }
    }

    /**
     * Whether {@code route = false} and {@code route = true} (s. 88(1)(a) in-kind vs taxable sale of OpCo) produce the
     * exact same corporate tax and NewCo wind-up for every note: true when OpCo holds only cash (no investments,
     * subsidiaries, in-kind shares, life insurance, or opening balances) and both routes give identical NewCo payouts,
     * taxes, CDA and GRIP with zero RDTOH at note nil. Ties go to {@code route = false}.
     */
    private boolean routeInvariant(Holding holding, Money value) {
        if (!context.request().getWindUpElections().isEmpty()
                || !context.request().getPrecedingYears().isEmpty()
                || !context.request().getOutsideAssociates().isEmpty()) {
            return false;
        }
        var opCo = corporateYear(holding.getCorporationId());
        var w = opCo.findWindUp().orElse(null);
        if (w == null
                || w.isDistributedOnWindingUp()
                || w.getInvestments().isPositive()
                || w.getInvestmentsCostBase().isPositive()
                || !w.getSubsidiaries().isEmpty()
                || !w.getSharesDistributed().isEmpty()
                || !w.getLifeInsurancePolicies().isEmpty()
                || !opCo.getLifeInsurance().isEmpty()
                || !opCo.getOpening().equals(Opening.NONE)) {
            return false;
        }
        var atFalse = pipelineHeld(holding, value, false, Money.ZERO);
        var atTrue = pipelineHeld(holding, value, true, Money.ZERO);
        if (atFalse.group().size() != 2 || atTrue.group().size() != 2) {
            return false;
        }
        var opCoFalse = getRequired(atFalse.group(), holding.getCorporationId());
        var opCoTrue = getRequired(atTrue.group(), holding.getCorporationId());
        return PipelineNoteEvaluations.noPurchaserRdtoh(atFalse.purchaserTax())
                && PipelineNoteEvaluations.noPurchaserRdtoh(atTrue.purchaserTax())
                && atFalse.purchaserWhole().equals(atTrue.purchaserWhole())
                && atFalse.purchaserTax().netTax().equals(atTrue.purchaserTax().netTax())
                && opCoFalse.netTax().equals(opCoTrue.netTax())
                && opCoFalse.dividendRefund().total().isZero()
                && opCoTrue.dividendRefund().total().isZero()
                && atFalse.purchaserTax().cda().equals(atTrue.purchaserTax().cda())
                && atFalse.purchaserTax().grip().equals(atTrue.purchaserTax().grip());
    }

    private Money pipelineRouteScore(
            PersonId person,
            List<Held> trial,
            Province province,
            PersonalTaxResponse withoutShares,
            SharesAtDeathPolicy.PropertyDistributed policy) {
        var out = work.outcome(Way.PIPELINE, person, trial, province, withoutShares);
        if (policy == SharesAtDeathPolicy.PropertyDistributed.LEAST_TAX) {
            Money corpTax = trial.stream()
                    .flatMap(h -> Objects.requireNonNull(h.pipeline()).group().values().stream())
                    .map(CorporateTax::netTax)
                    .collect(Money.summing());
            return corpTax.plus(out.taxOnShares()).negate();
        }
        return adjustedForPipelineKept(person, trial, province, withoutShares, out, false)
                .toHeirs();
    }

    private SharesAtDeath.Outcome adjustedForPipelineKept(
            PersonId person,
            List<Held> trial,
            Province province,
            PersonalTaxResponse withoutShares,
            SharesAtDeath.Outcome rawOutcome,
            boolean searchTrial) {
        boolean anyGiven = trial.stream()
                .anyMatch(h -> Objects.requireNonNull(h.pipeline()).given());
        if (!anyGiven) {
            return rawOutcome;
        }
        var payees = new ArrayList<RefundKept.Payee>();
        var own = new LinkedHashMap<CorporationId, SharesAtDeathCalculator.Distribution>();
        var taxes = new LinkedHashMap<CorporationId, CorporateTax>();
        var years = new LinkedHashMap<CorporationId, CorporateTaxYear>();
        var order = new ArrayList<CorporationId>();
        for (var h : trial) {
            var p = Objects.requireNonNull(h.pipeline());
            payees.add(h.payee(Way.PIPELINE));
            own.put(p.purchaserCorporationId(), RefundKeptSettling.distribution(p.purchaserWhole()));
            taxes.put(p.purchaserCorporationId(), p.purchaserTax());
            years.put(p.purchaserCorporationId(), p.purchaserYear());
            order.add(p.purchaserCorporationId());
        }
        var parts = new RefundKept(context.request().getYear(), taxes, years, refundKeptRounds)
                .settle(payees, own, order, Set.of())
                .paid();
        Money partIII1Tax = parts.stream().map(RefundKept.Paid::partIII1).collect(Money.summing());
        Money notPaid = parts.stream().map(RefundKept.Paid::pastMeans).collect(Money.summing());
        Money kept = parts.stream()
                .map(RefundKept.Paid::off)
                .collect(Money.summing())
                .minus(partIII1Tax)
                .minus(notPaid);
        boolean redesignated = false;
        for (int j = 0; j < trial.size(); j++) {
            redesignated |= !parts.get(j)
                    .dividends()
                    .equals(trial.get(j).payee(Way.PIPELINE).paid());
        }
        if (!redesignated && kept.isZero() && partIII1Tax.isZero() && notPaid.isZero()) {
            return rawOutcome;
        }
        var holdings = getRequired(context.holdings(), person);
        var paid = new ArrayList<Held>();
        for (int j = 0; j < trial.size(); j++) {
            paid.add(work.paidAs(
                    holdings.get(j), trial.get(j), Way.PIPELINE, parts.get(j).dividends()));
        }
        var after = !redesignated
                ? rawOutcome
                : searchTrial
                        ? work.trialOutcome(Way.PIPELINE, person, paid, province, withoutShares)
                        : work.outcome(Way.PIPELINE, person, paid, province, withoutShares);
        Money rawPayout = trial.stream()
                .map(h -> Objects.requireNonNull(h.pipeline()).payout())
                .collect(Money.summing());
        return after.toBuilder()
                .dividendRefundForgone(kept)
                .partIII1Tax(partIII1Tax)
                .toHeirs(rawPayout.minus(kept).minus(partIII1Tax).minus(notPaid).minus(after.taxOnShares()))
                .build();
    }

    private Money choosePipelineNote(
            Holding holding, Money value, boolean route, PersonalTaxResponse withoutShares, List<Held> best) {
        PersonId person = holding.getHolderId();
        Province province = context.province(person);
        var pipeline = holding.findPipeline().orElseThrow();
        var basis = pipelineBasis(holding, value);
        Money noteLimit = basis.noteLimit();
        if (context.request().getPolicy().getPipelineNote() == SharesAtDeathPolicy.PipelineNote.UP_TO_THE_HARD_COST
                || noteLimit.isZero()) {
            return noteLimit;
        }
        if (noteSearcher == null) {
            throw new IllegalStateException("Pipeline note not given on pure path");
        }
        int index = -1;
        for (int j = 0; j < best.size(); j++) {
            if (best.get(j).corporationId().equals(holding.getCorporationId())) {
                index = j;
                break;
            }
        }
        boolean distributed = Boolean.TRUE.equals(pipeline.getDistributedOnWindingUp());
        boolean anyGiven =
                best.stream().anyMatch(h -> Objects.requireNonNull(h.pipeline()).given());
        Money totalGain = best.stream().map(Held::gain).collect(Money.summing());
        Money maxLoss = pipeline.getOutlaysAndExpenses();
        for (var h : best) {
            var hp = Objects.requireNonNull(h.pipeline());
            maxLoss = maxLoss.plus(h.value()).plus(hp.costs());
        }
        boolean monotoneFinal =
                context.request().getPolicy().getLossCarriedBack() == SharesAtDeathPolicy.LossCarriedBack.MOST_TO_ESTATE
                        && context.givenLossCarriedBack(person) == null
                        && lossCarriedBack.isMonotone(Way.PIPELINE, person, totalGain, maxLoss, withoutShares);
        boolean noPreceding =
                context.request().getFinalReturns().getPrecedingYears().isEmpty()
                        && withoutShares.precedingYears().isEmpty();
        Money withoutTax = DefaultSharesAtDeathCalculator.householdTax(withoutShares)
                .plus(estateReturns.otherIncomeTax(person, province, withoutShares));
        Money maxPrecedingRefund = noPreceding ? Money.ZERO : lossCarriedBack.precedingTotalTax();
        var evaluations = new PipelineNoteEvaluations(
                holding.getCorporationId(),
                basis,
                pipeline,
                distributed,
                derivedWindUpsChecked,
                note -> pipelineHeld(holding, value, route, note));
        var evaluator = new PipelineNoteSearch.Evaluator() {
            @Override
            public SharesAtDeath.Outcome raw(List<Held> trial) {
                return work.trialOutcome(Way.PIPELINE, person, trial, province, withoutShares);
            }

            @Override
            public Money adjustedToHeirs(List<Held> trial, SharesAtDeath.Outcome raw) {
                return adjustedForPipelineKept(person, trial, province, withoutShares, raw, true)
                        .toHeirs();
            }
        };
        return new PipelineNoteSearch(
                        evaluations,
                        holding,
                        value,
                        basis,
                        pipeline,
                        distributed,
                        anyGiven,
                        monotoneFinal,
                        person,
                        withoutShares,
                        best,
                        index,
                        noteSearcher,
                        capitalDividendLimit,
                        noPreceding,
                        withoutTax,
                        maxPrecedingRefund,
                        work.baseReturnNoise(person, province),
                        work.filingNoise(),
                        rules,
                        lossCarriedBack,
                        evaluator)
                .choose(noteLimit);
    }

    @Nullable
    PipelineHeld pipelineHeldIfReady(Holding holding, Money value) {
        var p = holding.findPipeline().orElse(null);
        if (p == null) {
            return null;
        }
        var key = HoldingKey.of(holding.getHolderId(), holding.getCorporationId());
        Boolean route = p.findPropertyDistributed()
                .or(() -> Optional.ofNullable(context.asking().pipelineRoutes.get(key)))
                .orElse(null);
        Money note = p.findNote()
                .or(() -> Optional.ofNullable(context.asking().pipelineNotes.get(key)))
                .orElse(null);
        if (route == null || note == null) {
            return null;
        }
        return pipelineHeld(holding, value, route, note);
    }

    private PipelineHeld pipelineHeld(Holding holding, Money value, boolean route, Money note) {
        var person = holding.getHolderId();
        var pipeline = holding.findPipeline().orElseThrow();
        var basis = pipelineBasis(holding, value);
        Money paidUpCapital = pipeline.getPaidUpCapital();
        Money newCoPuc = paidUpCapital.min(basis.hardCost().minus(note).atLeastZero());
        Money paidUpCapitalDeducted = paidUpCapital.minus(newCoPuc);
        var purchaserId = pipeline.getPurchaserCorporationId();
        var filing = Filing.builder().corporationId(purchaserId).build();
        var response = filedPipeline(filing, holding, value, route, note, newCoPuc);
        var group = response.corporations();
        var purchaserTax = getRequired(group, purchaserId);
        var purchaserWhole = purchaserTax.getWindUp();
        var opCoWhole = getRequired(group, holding.getCorporationId()).getWindUp();
        var givenDist = holding.findDistributions().flatMap(SharesAtDeathCalculator.Distributions::findPipeline);
        var purchaserPaid = givenDist
                .map(paid -> RefundKeptSettling.paid(purchaserWhole, paid))
                .orElse(purchaserWhole);
        boolean distributed = Boolean.TRUE.equals(pipeline.getDistributedOnWindingUp());
        Money noteRepaid = distributed
                ? note.min(purchaserPaid.fundsDistributed()).atLeastZero()
                : purchaserWhole.fundsDistributed().isPositive()
                        ? note
                        : note.min(opCoWhole
                                .fundsDistributed()
                                .minus(purchaserTax.netTax())
                                .atLeastZero());
        var death = context.deathOf(person).orElseThrow();
        var purchaserYear = getRequired(
                PipelineRules.group(
                        context.request(),
                        holding,
                        windUpYear,
                        PipelineRules.GroupSpec.builder()
                                .death(death)
                                .opCoAtDeath(opCoAtDeath(person, holding.getCorporationId()))
                                .valueAtDeath(value)
                                .note(note)
                                .newCoPuc(newCoPuc)
                                .route(route)
                                .includeControlAndClosing(true)
                                .build()),
                purchaserId);
        return PipelineHeld.builder()
                .purchaserCorporationId(purchaserId)
                .distributedOnWindingUp(distributed)
                .propertyDistributed(route)
                .hardCost(basis.hardCost())
                .adjustedCostBase(basis.groundAcb())
                .note(note)
                .paidUpCapital(paidUpCapital)
                .paidUpCapitalDeducted(paidUpCapitalDeducted)
                .costs(pipeline.getOutlaysAndExpenses())
                .noteRepaid(noteRepaid)
                .group(group)
                .purchaserYear(purchaserYear)
                .purchaserPaid(purchaserPaid)
                .given(givenDist.isPresent())
                .build();
    }

    private CorporateTaxResponse filedPipeline(
            Filing filing, Holding holding, Money value, boolean route, Money note, Money newCoPuc) {
        var place = windUps.placeOf(filing);
        var entry = place != null ? context.request().getWindUpElections().get(place) : null;
        var asked = askedPipeline(holding, value, route, note, newCoPuc, entry);
        CorporateTaxResponse response;
        if (place != null) {
            var known = context.asking().filedCache.get(filing);
            if (known != null && known.request().equals(asked)) {
                response = known.response();
            } else {
                var cached = context.asking().pipelineFiledCache.get(asked);
                if (cached != null) {
                    response = cached.response();
                } else {
                    var notGiven = CorporateTaxCalculator.notGiven(asked);
                    if (!notGiven.isEmpty()) {
                        throw new InvalidRequestException(List.of(ValidationError.of(
                                "windUpElections[" + place + "]",
                                "must give every election the wind-up takes: " + String.join(", ", notGiven))));
                    }
                    try {
                        response = corporateTaxCalculator.calculate(CorporateTaxCalculator.elected(asked));
                    } catch (InvalidRequestException e) {
                        throw windUps.mapPipelineErrors(e, holding, asked, place);
                    }
                    context.asking()
                            .pipelineFiledCache
                            .put(
                                    asked,
                                    Filed.builder()
                                            .request(asked)
                                            .response(response)
                                            .build());
                }
            }
        } else {
            var cached = context.asking().pipelineFiledCache.get(asked);
            if (cached != null) {
                response = cached.response();
            } else {
                if (!context.choosing()) {
                    throw new InvalidRequestException(List.of(ValidationError.of(
                            "windUpElections",
                            "must give each wind-up the calculation files its elections: one is left out")));
                }
                var baseKey = List.<Object>of(
                        holding.getHolderId(),
                        holding.getCorporationId(),
                        route,
                        value,
                        Boolean.TRUE.equals(holding.findPipeline().orElseThrow().getDistributedOnWindingUp()));
                var baseElections = context.asking().pipelineBaseElections.get(baseKey);
                var toRun = baseElections == null ? asked : withPipelineBaseElections(asked, baseElections);
                OptimizingCalculator.Optimized<CorporateTaxRequest, CorporateTaxResponse> optimized;
                try {
                    optimized = corporateTaxCalculator.optimized(toRun);
                } catch (InvalidRequestException e) {
                    throw windUps.mapPipelineErrors(e, holding, asked, null);
                }
                response = optimized.result();
                if (baseElections == null) {
                    var cachedBase = pipelineBaseElections(
                            optimized.request().request().getCorporations(),
                            response.corporations(),
                            holding.getCorporationId(),
                            holding.findPipeline().orElseThrow().getPurchaserCorporationId());
                    if (cachedBase != null) {
                        context.asking().pipelineBaseElections.put(baseKey, cachedBase);
                    }
                }
                context.asking()
                        .pipelineFiledCache
                        .put(
                                asked,
                                Filed.builder()
                                        .request(optimized.request().request())
                                        .response(response)
                                        .build());
            }
        }
        response.corporations()
                .values()
                .forEach(c -> context.asking().tables = context.asking().tables.plus(c.tables()));
        return response;
    }

    CorporateTaxRequest askedPipeline(
            Holding holding, Money value, boolean route, Money note, Money newCoPuc, @Nullable WindUpElections entry) {
        var death = context.deathOf(holding.getHolderId()).orElseThrow();
        var group = new LinkedHashMap<>(PipelineRules.group(
                context.request(),
                holding,
                windUpYear,
                PipelineRules.GroupSpec.builder()
                        .death(death)
                        .opCoAtDeath(opCoAtDeath(holding.getHolderId(), holding.getCorporationId()))
                        .valueAtDeath(value)
                        .note(note)
                        .newCoPuc(newCoPuc)
                        .route(route)
                        .includeControlAndClosing(true)
                        .build()));
        if (entry != null) {
            entry.getCorporations()
                    .forEach(elections -> group.computeIfPresent(elections.getId(), (_, c) -> elections.applyTo(c)));
        }
        // The carry-back claims are the wind-up year's as the request gives them, made on the corporation's sale
        // of its property; in kind into NewCo it sells nothing and its own loss can be less: each claim cut to
        // what the loss leaves (s. 111(1)(b), "such portion as the corporation claims"), as the value's are.
        return CorporateTaxRequest.builder()
                .year(windUpYear)
                .corporations(values.claimsWithinTheLosses(
                        DefaultSharesAtDeathCalculator.withOutsideAssociates(context.request(), group.values()),
                        windUpYear,
                        context.request().getPrecedingYears()))
                .precedingYears(context.request().getPrecedingYears())
                .lawChanges(context.request().getLawChanges())
                .build();
    }

    private static @Nullable Map<CorporationId, CorporateTaxElections> pipelineBaseElections(
            List<CorporateTaxYear> corporations,
            Map<CorporationId, CorporateTax> taxes,
            CorporationId opCoId,
            CorporationId purchaserId) {
        if (!PipelineNoteEvaluations.noPurchaserRdtoh(getRequired(taxes, purchaserId))) {
            for (var c : corporations) {
                if (!c.getId().equals(purchaserId)) {
                    var windUp = c.findWindUp().orElse(null);
                    if (windUp != null && windUp.findFundsDistributed().isPresent()) {
                        var tax = getRequired(taxes, c.getId());
                        var taxWindUp = tax.findWindUp().orElse(null);
                        boolean opCoSingleMove = c.getId().equals(opCoId)
                                && taxWindUp != null
                                && (taxWindUp.eligibleDividend().isZero()
                                        || taxWindUp.nonEligibleDividend().isZero()
                                        || taxWindUp.nonEligibleDividend().isGreaterThan(Money.of(2)))
                                && c.getDividendsPaid().eligible().isZero()
                                && c.getDividendsPaid().nonEligible().isZero();
                        if ((tax.eligibleRdtohBeforeRefund().isPositive()
                                        || tax.nonEligibleRdtohBeforeRefund().isPositive())
                                && !opCoSingleMove) {
                            return null;
                        }
                    }
                }
            }
        }
        var result = new LinkedHashMap<CorporationId, CorporateTaxElections>();
        for (var c : corporations) {
            var elections = CorporateTaxElections.of(c);
            if (c.getId().equals(purchaserId)) {
                var windUp = elections
                        .findWindUp()
                        .map(w -> w.withFundsDistributed(null)
                                .withCapitalDividendElected(null)
                                .withEligibleDividendDesignated(null)
                                .withSeparateDividend(null))
                        .orElse(null);
                elections = elections.withWindUp(windUp).withInstalments(null);
            }
            result.put(c.getId(), elections);
        }
        return result;
    }

    private static CorporateTaxRequest withPipelineBaseElections(
            CorporateTaxRequest asked, Map<CorporationId, CorporateTaxElections> baseElections) {
        return asked.withCorporations(asked.getCorporations().stream()
                .map(c -> {
                    var elected = baseElections.get(c.getId());
                    return elected == null ? c : elected.applyTo(c);
                })
                .toList());
    }

    /** Corporate tax's request for {@code holding}'s pipeline group, at its route and note, {@code entry}'s elections. */
    CorporateTaxRequest pipelineAsked(Holding holding, @Nullable WindUpElections entry) {
        var h = holding;
        Money value = values.holdingValue(h, windUps.windUp());
        var basis = pipelineBasis(h, value);
        var p = h.findPipeline().orElseThrow();
        var key = HoldingKey.of(h.getHolderId(), h.getCorporationId());
        boolean route = p.findPropertyDistributed()
                .or(() -> Optional.ofNullable(context.asking().pipelineRoutes.get(key)))
                .or(() -> PipelineRules.findRouteFixed(context.request(), h))
                .orElse(false);
        Money note = p.findNote()
                .or(() -> Optional.ofNullable(context.asking().pipelineNotes.get(key)))
                .orElse(basis.noteLimit());
        Money newCoPuc = p.getPaidUpCapital().min(basis.hardCost().minus(note).atLeastZero());
        return askedPipeline(h, value, route, note, newCoPuc, entry);
    }
}
