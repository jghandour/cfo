package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.ByProvince;
import com.jagsits.financial.common.InflationIndexRequest;
import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.reference.Engine;
import com.jagsits.financial.common.reference.TablesUsed;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.corporate.tax.CorporateTaxRequest;
import com.jagsits.financial.hst.HstCalculator;
import com.jagsits.financial.personal.benefit.cpp.CppRules;
import com.jagsits.financial.personal.benefit.oas.OasRules;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRates;
import com.jagsits.financial.personal.tax.PersonalTaxCalculator.MarginalRates.FillTarget;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;
import com.jagsits.financial.planning.corporation.projector.CorporateTaxRequests;
import com.jagsits.financial.planning.corporation.projector.HstRequests;
import com.jagsits.financial.planning.household.projector.ChildBenefitRequests;
import com.jagsits.financial.planning.household.projector.GisRequests;
import com.jagsits.financial.planning.household.projector.ProvincialResidenceMapping;
import com.jagsits.financial.planning.household.projector.RrspRequests;
import com.jagsits.financial.planning.household.projector.SalesTaxCreditRequests;
import com.jagsits.financial.planning.projection.ProjectionEngine.BandChoices;
import com.jagsits.financial.planning.projection.ProjectionEngine.BandChoicesRequest;
import com.jagsits.financial.planning.projection.ProjectionEngine.CalculatorRequests;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import com.jagsits.financial.planning.projection.trust.TrustYear;
import com.jagsits.financial.planning.shareholder.ExcludedEmployments;
import jakarta.validation.Validator;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultFromPlan implements FromPlan {

    private final PlanNormalizer normalizer;
    private final PlanProjection projection;
    private final Validator validator;
    private final PersonalTaxCalculator personalTaxCalculator;
    private final CppRules cppRules;
    private final OasRules oasRules;
    private final ByProvince<ProvincialResidenceMapping> residenceMappings;
    private final HstCalculator hstCalculator;
    private final Money separateClassCost;
    private final String engineVersion;

    @Override
    public CalculatorRequests calculatorRequests(FromPlanRequest request, RunInputs inputs) {
        underTheLawAsItStands(inputs);
        InvalidRequestException.throwIfInvalid(validator, request);
        var plan = request.getPlan();
        underPlan(() -> {
            normalizer.validate(plan);
            return plan;
        });
        var subject = request.findSubject().orElse(null);
        if (subject == null) {
            var dated = underPlan(() -> projection.dated(plan, RunInputs.PLAN));
            return CalculatorRequests.builder()
                    .personalTax(PersonalTaxRequests.pageRequest(dated))
                    .childBenefits(ChildBenefitRequests.pageRequest(
                            dated.request().getTaxpayers(),
                            dated.request().getDependants(),
                            dated.request().getStartDate(),
                            dated.request().getAssumptions().getInflationRate(),
                            dated.events()))
                    .salesTaxCredits(SalesTaxCreditRequests.pageRequest(
                                    dated.request().getTaxpayers(),
                                    dated.request().getDependants(),
                                    dated.request().getStartDate(),
                                    dated.request().getAssumptions().getInflationRate(),
                                    dated.events(),
                                    residenceMappings)
                            .orElse(null))
                    .build();
        }
        return switch (subject) {
            case FromPlanRequest.Subject.OfPerson s -> {
                var dated = underPlan(() -> projection.dated(plan, RunInputs.PLAN));
                var person = dated.request()
                        .findTaxpayer(s.getPersonId())
                        .orElseThrow(() -> new InvalidRequestException(
                                List.of(ValidationError.of("subject.personId", "is not a taxpayer in the plan"))));
                var askedCpp = person.findCpp().isEmpty()
                        ? null
                        : underPlan(() -> projection.projected(plan, inputs))
                                .incomeYears()
                                .getFirst()
                                .cppRequests()
                                .get(person.getId());
                yield CalculatorRequests.builder()
                        .cpp(CppRequests.pageRequest(person, dated, askedCpp))
                        .oas(OasRequests.pageRequest(person, dated))
                        .gis(GisRequests.pageRequest(
                                person,
                                dated.request().getStartDate(),
                                dated.request().getAssumptions().getInflationRate(),
                                dated.events(),
                                dated.request()::findTaxpayer,
                                oasRules))
                        .payroll(PayrollRequests.pageRequest(
                                person, dated, cppRules, ExcludedEmployments.of(projection.associations(dated))))
                        .probate(ProbateRequests.pageRequest(person, dated))
                        .propertyAtDeath(PropertyAtDeathRequests.pageRequest(person, dated, separateClassCost))
                        .rrsp(RrspRequests.pageRequest(
                                person,
                                dated.timeline().getStartYear(),
                                InflationIndexRequest.of(dated.market().wages())))
                        .build();
            }
            case FromPlanRequest.Subject.OfAccount s -> {
                var dated = underPlan(() -> projection.dated(plan, RunInputs.PLAN));
                var account = dated.request().getAccounts().stream()
                        .filter(a -> a.getId().equals(s.getAccountId()))
                        .findFirst()
                        .orElseThrow(() -> new InvalidRequestException(List.of(
                                ValidationError.of("subject.accountId", "is not a household account in the plan"))));
                yield CalculatorRequests.builder()
                        .withdrawalLimits(WithdrawalLimitsRequests.pageRequest(account, dated)
                                .orElse(null))
                        .build();
            }
            case FromPlanRequest.Subject.OfCorporation s -> {
                var dated = underPlan(() -> projection.dated(plan, RunInputs.PLAN));
                var corporation = dated.request().getCorporations().stream()
                        .filter(c -> c.getId().equals(s.getCorporationId()))
                        .findFirst()
                        .orElseThrow(() -> new InvalidRequestException(List.of(
                                ValidationError.of("subject.corporationId", "is not a corporation in the plan"))));
                var projected = underPlan(() -> projection.projected(plan, inputs));
                var associations = projection.associations(dated);
                var hstAssociates = HstAssociates.of(dated, associations, hstCalculator);
                var startYear = Year.from(dated.request().getStartDate());
                yield CalculatorRequests.builder()
                        .corporateTax(CorporateTaxRequests.pageRequest(
                                corporation, dated.request().getStartDate()))
                        .hst(HstRequests.pageRequest(HstRequests.PageInputs.builder()
                                .corporation(corporation)
                                .startDate(dated.request().getStartDate())
                                .market(dated.market())
                                .corporations(dated.request().getCorporations())
                                .associations(associations)
                                .calculator(hstCalculator)
                                .extraAssociates(hstAssociates.forCorporationPage(corporation, startYear))
                                .extraCalendarQuarters(calYear ->
                                        hstAssociates.forCorporationPageQuarters(corporation, startYear, calYear))
                                .build()))
                        .sharesAtDeath(projected
                                .plan()
                                .timeline()
                                .years()
                                .flatMap(year -> projected.sharesAtDeathRequest(year).stream())
                                .filter(asked -> asked.getHoldings().stream()
                                        .anyMatch(h -> h.getCorporationId().equals(corporation.getId())))
                                .findFirst()
                                .orElse(null))
                        .build();
            }
            case FromPlanRequest.Subject.OfTrust s -> {
                if (plan.getTrusts().stream().noneMatch(t -> t.getId().equals(s.getTrustId()))) {
                    throw new InvalidRequestException(
                            List.of(ValidationError.of("subject.trustId", "is not a trust in the plan")));
                }
                var projected = underPlan(() -> projection.projected(plan, inputs));
                yield CalculatorRequests.builder()
                        .estateIncomeTax(projected.trusts().stream()
                                .filter(t -> t.trustId().equals(s.getTrustId())
                                        && s.findYear().map(t.year()::equals).orElse(true))
                                .map(TrustYear::request)
                                .findFirst()
                                .orElse(null))
                        .build();
            }
            case FromPlanRequest.Subject.OfYear s -> {
                var projected = underPlan(() -> projection.projected(plan, inputs));
                Year year = s.getYear();
                var timeline = projected.plan().timeline();
                if (year.isBefore(timeline.getStartYear()) || year.isAfter(timeline.getLastYear())) {
                    throw new InvalidRequestException(
                            List.of(ValidationError.of("subject.year", "is not one of the plan's years")));
                }
                yield ofYear(projected, year);
            }
        };
    }

    @Override
    public Map<Year, CalculatorRequests> calculatorRequestsOfEachYear(ProjectionRequest plan, RunInputs inputs) {
        underTheLawAsItStands(inputs);
        underPlan(() -> {
            normalizer.validate(plan);
            return plan;
        });
        var projected = underPlan(() -> projection.projected(plan, inputs));
        var timeline = projected.plan().timeline();
        var requests = new LinkedHashMap<Year, CalculatorRequests>();
        for (var year = timeline.getStartYear(); !year.isAfter(timeline.getLastYear()); year = year.plusYears(1)) {
            requests.put(year, ofYear(projected, year));
        }
        return requests;
    }

    @Override
    public Map<Year, List<CorporateTaxRequest>> corporateTaxRequestsAsFiled(ProjectionRequest plan) {
        underPlan(() -> {
            normalizer.validate(plan);
            return plan;
        });
        var projected = underPlan(() -> projection.projected(plan, RunInputs.PLAN));
        var timeline = projected.plan().timeline();
        var requests = new LinkedHashMap<Year, List<CorporateTaxRequest>>();
        for (var year = timeline.getStartYear(); !year.isAfter(timeline.getLastYear()); year = year.plusYears(1)) {
            var cy = projected.run().corporationsIn(year);
            var filed = cy.taxRequest();
            if (filed != null) {
                var second = cy.secondYearTaxRequests();
                if (second.isEmpty()) {
                    requests.put(year, List.of(filed));
                } else {
                    var all = new ArrayList<CorporateTaxRequest>(1 + second.size());
                    all.add(filed);
                    all.addAll(second);
                    requests.put(year, List.copyOf(all));
                }
            }
        }
        return requests;
    }

    private static void underTheLawAsItStands(RunInputs inputs) {
        if (!inputs.lawChanges().equals(LawChanges.NONE)) {
            throw new IllegalArgumentException("A run under changes to the law has no calculator requests: a request"
                    + " never reads them from JSON");
        }
    }

    private CalculatorRequests ofYear(ProjectedPlan projected, Year year) {
        var cy = projected.run().corporationsIn(year);
        var secondAsked = cy.secondYearAskedRequests();
        return CalculatorRequests.builder()
                .personalTax(personalTaxRequest(projected, year))
                .corporateTax(cy.askedRequest())
                .secondYearCorporateTax(secondAsked.isEmpty() ? null : secondAsked)
                .sharesAtDeath(projected.sharesAtDeathRequest(year).orElse(null))
                .build();
    }

    /**
     * {@code projected.personalTaxRequest(year)}, attaching any lost will-gift claim that {@code SharesAtDeath} raised
     * past the federal tax (the standalone personal tax request has no shares T3 to show those gifts are lost).
     */
    private PersonalTaxRequest personalTaxRequest(ProjectedPlan projected, Year year) {
        var request = projected.personalTaxRequest(year);
        var sharesFinal = projected.sharesFinalReturns(year);
        if (sharesFinal.isEmpty()) {
            return request;
        }
        boolean anyOpenEstateGifts = request.getPeople().stream()
                .anyMatch(p ->
                        p.getEstateGifts().isPositive() && p.findGiftsClaimed().isEmpty());
        if (!anyOpenEstateGifts) {
            return request;
        }
        var unraised = personalTaxCalculator.calculate(request);
        var finalReturns = sharesFinal.get();
        var answer = projected.sharesAnswer(year).orElse(null);
        return request.withPeople(request.getPeople().stream()
                .map(p -> {
                    if (!p.getEstateGifts().isPositive() || p.findGiftsClaimed().isPresent()) {
                        return p;
                    }
                    var id = p.getId();
                    var raisedPerson = finalReturns.people().get(id);
                    var unraisedPerson = unraised.people().get(id);
                    if (raisedPerson == null || unraisedPerson == null) {
                        return p;
                    }
                    var raisedTax = raisedPerson.tax();
                    var unraisedTax = unraisedPerson.tax();
                    Money raisedFinal = raisedTax.findAllowableDonations().orElse(Money.ZERO);
                    Money unraisedFinal = unraisedTax.findAllowableDonations().orElse(Money.ZERO);
                    Money raisedSeparate =
                            raisedTax.findRightsOrThingsDonations().orElse(Money.ZERO);
                    Money unraisedSeparate =
                            unraisedTax.findRightsOrThingsDonations().orElse(Money.ZERO);
                    if (!raisedFinal.isGreaterThan(unraisedFinal) && !raisedSeparate.isGreaterThan(unraisedSeparate)) {
                        return p;
                    }
                    var set = p.withGiftsClaimed(raisedFinal);
                    if (answer != null) {
                        var deceasedAnswer = answer.deceased().get(id);
                        if (deceasedAnswer != null) {
                            var personElections =
                                    deceasedAnswer
                                            .outcome(deceasedAnswer.way())
                                            .finalReturnElections()
                                            .getPeople()
                                            .stream()
                                            .filter(e -> e.getId().equals(id))
                                            .findFirst();
                            if (personElections.isPresent()) {
                                var rot = personElections
                                        .get()
                                        .findRightsOrThingsReturn()
                                        .orElse(null);
                                var finalClaims = personElections
                                        .get()
                                        .findFinalReturnClaims()
                                        .orElse(null);
                                if (rot != null) {
                                    if (raisedTax.rightsOrThingsTax() != null) {
                                        var separateClaims = rot.findClaims()
                                                .orElseGet(() -> PersonalTaxRequest.SeparateReturnClaims.builder()
                                                        .build());
                                        set = set.withRightsOrThingsReturn(rot.toBuilder()
                                                .elected(true)
                                                .claims(separateClaims.toBuilder()
                                                        .giftsClaimed(raisedSeparate)
                                                        .build())
                                                .build());
                                        if (finalClaims != null) {
                                            set = set.withFinalReturnClaims(finalClaims);
                                        }
                                    } else {
                                        set = set.withRightsOrThingsReturn(rot.toBuilder()
                                                .elected(false)
                                                .claims(null)
                                                .build());
                                    }
                                }
                            }
                        }
                    }
                    return set;
                })
                .toList());
    }

    @Override
    @SuppressWarnings("ConstantValue")
    public BandChoices bandChoices(BandChoicesRequest request) {
        // The plan first, its null entries reported before the bands' validator reads it; a missing one, the request's.
        if (request.getPlan() != null) {
            underPlan(() -> {
                normalizer.validate(request.getPlan());
                return request;
            });
        }
        InvalidRequestException.throwIfInvalid(validator, request);
        var dated = underPlan(() -> projection.dated(request.getPlan(), RunInputs.PLAN));
        var plan = dated.normalized().value();
        var start = dated.timeline().startDate();
        var read = new ArrayList<TablesUsed>();
        var bands = new ArrayList<BandChoices.Choices>();
        for (var band : request.getBands()) {
            var day = band.findStarts()
                    .flatMap(starts -> starts.findDay(dated.events()))
                    .filter(start::isBefore)
                    .orElse(start);
            var people =
                    band.findPersonId().map(id -> List.of(plan.getTaxpayer(id))).orElseGet(plan::getTaxpayers);
            var choices = new LinkedHashSet<List<FillTarget>>();
            for (var person : people) {
                MarginalRates rates = personalTaxCalculator.marginalRates(
                        Year.from(start), person.provinceIn(Year.from(day)), person.ageOn(day));
                read.add(rates.engine().tablesUsed());
                choices.add(rates.getFillTargets());
            }
            bands.add(BandChoices.Choices.builder()
                    .fillTargets(choices.size() == 1 ? choices.getFirst() : List.of())
                    .build());
        }
        return BandChoices.builder()
                .engine(Engine.of(engineVersion, read.stream().collect(TablesUsed.summing())))
                .bands(bands)
                .build();
    }

    private static <T> T underPlan(Supplier<T> work) {
        try {
            return work.get();
        } catch (InvalidRequestException e) {
            throw new InvalidRequestException(e.getErrors().stream()
                    .map(error -> error.withField("plan." + error.field()))
                    .toList());
        }
    }
}
