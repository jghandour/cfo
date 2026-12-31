package com.jagsits.financial.corporate.association;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.UnitPrice;
import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.id.TrustId;
import com.jagsits.financial.common.validation.ValidatorTestUtils;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.Year;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Wires the association calculator and normalizer without Spring, and builds the requests the association tests share
 * ({@link Req}): a calendar year 2026 unless a test names another, each corporation's one class 100 voting common
 * shares at $1 unless it names its own.
 */
public final class AssociationTestUtils {

    private static final AssociationBeanConfig CONFIG = new AssociationBeanConfig();
    static final Clock CLOCK = Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"), ZoneOffset.UTC);
    static final DefaultAssociationCalculator CALCULATOR =
            (DefaultAssociationCalculator) CONFIG.associationCalculator("test");
    static final AssociationNormalizer NORMALIZER =
            new DefaultAssociationNormalizer(ValidatorTestUtils.of(Map.of(), CALCULATOR), CLOCK);

    static final Year YEAR = Year.of(2026);
    static final LocalDate JAN_1 = LocalDate.parse("2026-01-01");

    private AssociationTestUtils() {}

    public static AssociationCalculator calculator() {
        return CALCULATOR;
    }

    /** The request normalized (completed and validated), then calculated, as the endpoint does. */
    static AssociationResponse calculate(AssociationRequest request) {
        return CALCULATOR.calculate(NORMALIZER.normalize(request));
    }

    static AssociationResponse calculateJson(String json) {
        return calculate(Json.mapper().readValue(json, AssociationRequest.class));
    }

    static PersonId p(String id) {
        return PersonId.of(id);
    }

    static CorporationId c(String id) {
        return CorporationId.of(id);
    }

    static TrustId t(String id) {
        return TrustId.of(id);
    }

    static ShareClassId sc(String id) {
        return ShareClassId.of(id);
    }

    static ShareClass commonClass(long issued) {
        return shareClass("common", true, true, false, issued, 1);
    }

    static ShareClass shareClass(String id, boolean voting, boolean common, boolean specified, long issued, long fmv) {
        return ShareClass.builder()
                .id(sc(id))
                .voting(voting)
                .common(common)
                .specifiedClass(specified)
                .issuedShares(BigDecimal.valueOf(issued))
                .fairMarketValuePerShare(UnitPrice.of(fmv))
                .build();
    }

    /** A beneficiary whose share depends on no discretion, their interest's value given or, null, left out. */
    static AssociationRequest.Trust.Beneficiary fixed(String id, @Nullable String interestValue) {
        return AssociationRequest.Trust.Beneficiary.builder()
                .id(PartyId.of(id))
                .discretionary(false)
                .interestValue(interestValue == null ? null : Rate.of(interestValue))
                .build();
    }

    /** The corporations on the filer's Schedule 9 with a code other than related but not associated. */
    static List<String> associated(AssociationResponse response, String corp) {
        return response.corporations().get(c(corp)).schedule9().stream()
                .filter(l -> l.relationship() != AssociationResponse.Relationship.RELATED)
                .map(l -> l.corporationId().value())
                .toList();
    }

    static List<String> relatedCorps(AssociationResponse response, String corp) {
        return response.corporations().get(c(corp)).relatedCorporations().stream()
                .map(CorporationId::value)
                .toList();
    }

    static List<Set<String>> groups(AssociationResponse response) {
        return response.associatedGroups().stream()
                .map(g -> Set.copyOf(
                        g.corporationIds().stream().map(CorporationId::value).toList()))
                .toList();
    }

    static List<String> businessLimitNil(AssociationResponse response) {
        return response.corporations().entrySet().stream()
                .filter(e -> e.getValue().businessLimitNil())
                .map(e -> e.getKey().value())
                .toList();
    }

    /** Fluent request builder for concise, readable association test cases. */
    static final class Req {
        private final Map<String, AssociationRequest.Individual> individuals = new LinkedHashMap<>();
        private final Map<String, AssociationRequest.Corporation> corporations = new LinkedHashMap<>();
        private final Map<String, List<ShareClass>> defaultClasses = new LinkedHashMap<>();
        private final Map<String, AssociationRequest.Trust> trusts = new LinkedHashMap<>();
        private final List<PeriodSpec> periods = new ArrayList<>();
        private @Nullable Year year = YEAR;
        private @Nullable LocalDate taxYearStart;
        private @Nullable LocalDate taxYearEnd;

        private static final class PeriodSpec {
            LocalDate start;
            final List<AssociationRequest.RelatedIndividuals> related = new ArrayList<>();
            final List<AssociationRequest.Spouses> spouses = new ArrayList<>();
            final Map<String, List<Shareholding>> holdings = new LinkedHashMap<>();
            final Map<String, List<PartyId>> trustees = new LinkedHashMap<>();
            final Map<String, List<ShareClass>> classes = new LinkedHashMap<>();

            PeriodSpec(LocalDate start) {
                this.start = start;
            }
        }

        private Req(String... people) {
            periods.add(new PeriodSpec(JAN_1));
            for (var name : people) {
                individuals.put(
                        name,
                        AssociationRequest.Individual.builder().id(p(name)).build());
            }
        }

        static Req of(String... people) {
            return new Req(people);
        }

        /** The calendar year given, in place of 2026; before any {@link #from}. */
        Req in(int calendarYear) {
            year = Year.of(calendarYear);
            periods.getFirst().start = LocalDate.of(calendarYear, 1, 1);
            return this;
        }

        /** A taxation year of the days given, its year left to its end's; before any {@link #from}. */
        Req taxYear(String start, String end) {
            year = null;
            taxYearStart = LocalDate.parse(start);
            taxYearEnd = LocalDate.parse(end);
            periods.getFirst().start = taxYearStart;
            return this;
        }

        Req child(String id, LocalDate birthDate, String... parents) {
            individuals.put(
                    id,
                    AssociationRequest.Individual.builder()
                            .id(p(id))
                            .birthDate(birthDate)
                            .parentIds(Arrays.stream(parents)
                                    .map(AssociationTestUtils::p)
                                    .toList())
                            .build());
            return this;
        }

        Req manages(String personId, String... corpIds) {
            var existing = individuals.get(personId);
            individuals.put(
                    personId,
                    existing.toBuilder()
                            .independentlyManagedCorporationIds(Arrays.stream(corpIds)
                                    .map(AssociationTestUtils::c)
                                    .toList())
                            .build());
            return this;
        }

        Req related(String a, String b) {
            var pair = AssociationRequest.RelatedIndividuals.builder()
                    .personIds(List.of(p(a), p(b)))
                    .build();
            periods.forEach(ps -> ps.related.add(pair));
            return this;
        }

        Req spouses(String a, String b) {
            var pair = AssociationRequest.Spouses.builder()
                    .personIds(List.of(p(a), p(b)))
                    .build();
            periods.forEach(ps -> ps.spouses.add(pair));
            return this;
        }

        Req corporation(String id, ShareClass... classes) {
            corporations.put(
                    id, AssociationRequest.Corporation.builder().id(c(id)).build());
            var list = classes.length == 0 ? List.of(commonClass(100)) : List.of(classes);
            defaultClasses.put(id, list);
            periods.getLast().classes.put(id, list);
            periods.getLast().holdings.computeIfAbsent(id, _ -> new ArrayList<>());
            return this;
        }

        Req elects(String id) {
            corporations.put(id, corporations.get(id).withSchedule28Election(true));
            return this;
        }

        Req trust(String id, List<String> trusteeIds, @Nullable String aroseOnDeathOf, String... beneficiaries) {
            return trustWithBeneficiaries(
                    id,
                    trusteeIds,
                    aroseOnDeathOf,
                    List.of(),
                    Arrays.stream(beneficiaries)
                            .map(b -> AssociationRequest.Trust.Beneficiary.builder()
                                    .id(PartyId.of(b))
                                    .build())
                            .toList());
        }

        Req trustWithBeneficiaries(
                String id,
                List<String> trusteeIds,
                @Nullable String aroseOnDeathOf,
                List<String> contributors,
                List<AssociationRequest.Trust.Beneficiary> beneficiaries) {
            trusts.put(
                    id,
                    AssociationRequest.Trust.builder()
                            .id(t(id))
                            .beneficiaries(beneficiaries)
                            .contributorIds(contributors.stream()
                                    .map(AssociationTestUtils::p)
                                    .toList())
                            .aroseOnDeathOf(aroseOnDeathOf == null ? null : p(aroseOnDeathOf))
                            .build());
            if (!trusteeIds.isEmpty()) {
                periods.getLast()
                        .trustees
                        .put(id, trusteeIds.stream().map(s -> (PartyId) p(s)).toList());
            }
            return this;
        }

        Req holds(String holder, String corp, long shares) {
            return holds(holder, corp, "common", shares);
        }

        Req holds(String holder, String corp, String classId, long shares) {
            var cur = periods.getLast();
            cur.classes.putIfAbsent(corp, defaultClasses.get(corp));
            cur.holdings
                    .computeIfAbsent(corp, _ -> new ArrayList<>())
                    .add(Shareholding.builder()
                            .holderId(PartyId.of(holder))
                            .shareClassId(sc(classId))
                            .shares(BigDecimal.valueOf(shares))
                            .build());
            return this;
        }

        Req from(LocalDate date) {
            var prev = periods.getLast();
            var next = new PeriodSpec(date);
            next.related.addAll(prev.related);
            next.spouses.addAll(prev.spouses);
            prev.trustees.forEach((tid, list) -> next.trustees.put(tid, new ArrayList<>(list)));
            periods.add(next);
            return this;
        }

        Req trusteeDies(String trusteeId) {
            var cur = periods.getLast();
            cur.trustees.values().forEach(list -> list.removeIf(id -> id.value().equals(trusteeId)));
            return this;
        }

        AssociationRequest build() {
            var builtPeriods = new ArrayList<AssociationRequest.Period>();
            for (var ps : periods) {
                var corporationsList = ps.classes.entrySet().stream()
                        .map(e -> Shareholdings.builder()
                                .corporationId(c(e.getKey()))
                                .shareClasses(e.getValue())
                                .shareholders(ps.holdings.getOrDefault(e.getKey(), List.of()))
                                .build())
                        .toList();
                var trusteesList = ps.trustees.entrySet().stream()
                        .filter(e -> !e.getValue().isEmpty())
                        .map(e -> AssociationRequest.Trustees.builder()
                                .trustId(t(e.getKey()))
                                .trusteeIds(e.getValue())
                                .build())
                        .toList();
                builtPeriods.add(AssociationRequest.Period.builder()
                        .startDate(ps.start)
                        .relatedIndividuals(ps.related)
                        .spouses(ps.spouses)
                        .corporations(corporationsList)
                        .trustees(trusteesList)
                        .build());
            }
            return AssociationRequest.builder()
                    .year(year)
                    .taxYearStart(taxYearStart)
                    .taxYearEnd(taxYearEnd)
                    .individuals(List.copyOf(individuals.values()))
                    .corporations(List.copyOf(corporations.values()))
                    .trusts(List.copyOf(trusts.values()))
                    .periods(builtPeriods)
                    .build();
        }

        AssociationResponse run() {
            return calculate(build());
        }
    }
}
