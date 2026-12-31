package com.jagsits.financial.planning.optimization;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.corporation.model.Shareholders;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/**
 * How many of a first-dying taxpayer's shares of a private corporation's class (or a freeze's new shares, when
 * {@code shareClassId} is empty) are elected out of the spousal rollover at death (ITA s. 70(6.2)), between nil and the
 * holder's shares of the class.
 */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class SharesRolloverElection implements SteppedVariable {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final List<BigDecimal> OFFERED_QUARTERS =
            List.of(BigDecimal.valueOf(25), BigDecimal.valueOf(50), BigDecimal.valueOf(75));

    @NotNull
    @NotBlank
    CorporationId corporationId;

    @NotNull
    @NotBlank
    PersonId personId;

    /** The share class held; empty for the corporation's estate freeze's new shares. */
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    ShareClassId shareClassId;

    @NotEmpty
    @Builder.Default
    @Statute(act = Act.INCOME_TAX_ACT, section = "70(6.2)", name = "Election")
    List<@NotNull @PositiveOrZero BigDecimal> electedShares = List.of();

    /**
     * The share counts between the listed ones a search also tries are its multiples (whole shares, s. 248(1)); none:
     * the listed ones alone.
     */
    @Min(1)
    @Given
    @Getter(AccessLevel.NONE)
    @JsonProperty
    @Nullable
    Long step;

    public Optional<ShareClassId> findShareClassId() {
        return Optional.ofNullable(shareClassId);
    }

    @Override
    public int size() {
        return electedShares.size();
    }

    @Override
    public Variant apply(Variant variant, int choice) {
        if (choice == 0) {
            return variant;
        }
        var elected = elected(choice);
        var plan = variant.plan();
        return variant.toBuilder()
                .plan(plan.withCorporations(plan.getCorporations().stream()
                        .map(c -> c.getId().equals(corporationId) ? withElected(c, elected) : c)
                        .toList()))
                .build();
    }

    @Override
    public DecisionVariable chosen(int choice) {
        return withElectedShares(choice == 0 ? List.of() : List.of(elected(choice)))
                .withStep(null);
    }

    @Override
    public Optional<BigDecimal> findStep() {
        return Optional.ofNullable(step).map(BigDecimal::valueOf);
    }

    @Override
    public Optional<BigDecimal> position(ProjectionRequest plan, int choice) {
        if (choice == 0) {
            return corporation(plan).map(this::ownElected);
        }
        return Optional.of(elected(choice));
    }

    @Override
    public List<ValidationError> closedChoices(Variant base, Function<Variant, PlanCalendar> calendar) {
        var dates = calendar.apply(base);
        var events = dates.events();
        var heir = events.findHeir(personId);
        if (heir.isEmpty()) {
            return List.of(ValidationError.of(
                    "personId",
                    "must name a taxpayer whose shares roll over to a surviving spouse at death (s. 70(6))"));
        }
        LocalDate death = events.getDeath(personId);
        var normalized = dates.normalized();
        boolean resident = normalized
                .findTaxpayer(personId)
                .map(p -> ResidenceInCanada.of(p).residentImmediatelyBefore(death))
                .orElse(false);
        boolean spouseResident = normalized
                .findTaxpayer(heir.get())
                .map(p -> ResidenceInCanada.of(p).residentImmediatelyBefore(death))
                .orElse(false);
        if (!resident || !spouseResident) {
            return List.of(ValidationError.of(
                    "personId",
                    "both spouses must be resident in Canada immediately before the death for s. 70(6) to apply"));
        }
        if (Shareholders.closedBefore(events.findClosing(corporationId).orElse(null), death)
                || events.dissolvedOn(corporationId, death)) {
            return List.of(
                    ValidationError.of("corporationId", "must name a corporation standing at the taxpayer's death"));
        }
        var corp = corporation(base.plan()).orElseThrow();
        if (shareClassId == null) {
            var freezeDay = corp.findFreeze().flatMap(f -> f.getFreezes().findDay(events));
            if (freezeDay.isEmpty()
                    || Corporation.Freeze.effectiveYear(freezeDay.get()).isAfter(Year.from(death))) {
                return List.of(ValidationError.of(
                        "shareClassId", "the freeze's new shares are not held at the taxpayer's death"));
            }
        }
        BigDecimal held = held(corp);
        var errors = new ArrayList<ValidationError>();
        for (int i = 0; i < electedShares.size(); i++) {
            var value = electedShares.get(i);
            String field = "electedShares[" + i + "]";
            if (value.compareTo(held) > 0) {
                errors.add(ValidationError.of(
                        field, "must be at most the holder's " + plain(held).toPlainString() + " shares of the class"));
            } else if (value.stripTrailingZeros().scale() > 0 && value.compareTo(held) != 0) {
                errors.add(ValidationError.of(
                        field, "must be a whole number of shares, or all the holder's of the class (s. 70(6.2))"));
            }
        }
        return errors;
    }

    /**
     * For each corporation standing at a first death whose shares roll over to a Canadian-resident surviving spouse,
     * one offer per share class the first-dying taxpayer holds (and one for a freeze's new shares in effect by then).
     */
    static List<Offer> offers(PlanCalendar calendar) {
        var plan = calendar.normalized();
        var events = calendar.events();
        var offers = new ArrayList<Offer>();
        for (var person : plan.getTaxpayers()) {
            PersonId deceased = person.getId();
            var heir = events.findHeir(deceased);
            if (heir.isEmpty()) {
                continue;
            }
            LocalDate death = events.getDeath(deceased);
            if (!ResidenceInCanada.of(person).residentImmediatelyBefore(death)
                    || !plan.findTaxpayer(heir.get())
                            .map(s -> ResidenceInCanada.of(s).residentImmediatelyBefore(death))
                            .orElse(false)) {
                continue;
            }
            for (var corporation : plan.getCorporations()) {
                if (Shareholders.closedBefore(
                                events.findClosing(corporation.getId()).orElse(null), death)
                        || events.dissolvedOn(corporation.getId(), death)) {
                    continue;
                }
                offerHoldings(corporation, deceased, offers);
                offerFreezeNewShares(corporation, deceased, death, events, offers);
            }
        }
        return offers;
    }

    private static void offerHoldings(Corporation corporation, PersonId deceased, List<Offer> offers) {
        var sharesByClass = new LinkedHashMap<ShareClassId, BigDecimal>();
        var electedByClass = new LinkedHashMap<ShareClassId, BigDecimal>();
        for (var holder : corporation.getShareholders()) {
            if (!holder.getHolderId().value().equals(deceased.value())) {
                continue;
            }
            for (var holding : holder.getHoldings()) {
                var classId = holding.getShareClassId();
                sharesByClass.merge(classId, holding.getShares(), BigDecimal::add);
                holding.findSharesElectedOutOfSpousalRollover()
                        .ifPresent(n -> electedByClass.merge(classId, n, BigDecimal::add));
            }
        }
        sharesByClass.forEach((classId, held) -> {
            if (held.signum() > 0) {
                BigDecimal own = electedByClass.getOrDefault(classId, BigDecimal.ZERO);
                offer(corporation.getId(), deceased, classId, held, own).ifPresent(offers::add);
            }
        });
    }

    private static void offerFreezeNewShares(
            Corporation corporation, PersonId deceased, LocalDate death, LifeEvents events, List<Offer> offers) {
        var freeze = corporation.findFreeze();
        if (freeze.isEmpty()) {
            return;
        }
        var freezeDay = freeze.get().getFreezes().findDay(events);
        if (freezeDay.isEmpty()
                || Corporation.Freeze.effectiveYear(freezeDay.get()).isAfter(Year.from(death))) {
            return;
        }
        BigDecimal held = BigDecimal.ZERO;
        BigDecimal own = BigDecimal.ZERO;
        for (var n : freeze.get().getShareholders()) {
            if (n.getHolderId().value().equals(deceased.value())) {
                held = held.add(n.getShares());
                own = own.add(n.findSharesElectedOutOfSpousalRollover().orElse(BigDecimal.ZERO));
            }
        }
        if (held.signum() > 0) {
            offer(corporation.getId(), deceased, null, held, own).ifPresent(offers::add);
        }
    }

    private static Optional<Offer> offer(
            CorporationId corporationId,
            PersonId personId,
            @Nullable ShareClassId shareClassId,
            BigDecimal held,
            BigDecimal own) {
        BigDecimal plainHeld = plain(held);
        BigDecimal plainOwn = plain(own);
        var points = new TreeSet<BigDecimal>(BigDecimal::compareTo);
        points.add(BigDecimal.ZERO);
        for (var quarter : OFFERED_QUARTERS) {
            BigDecimal candidate = plain(held.multiply(quarter).divide(HUNDRED, 0, RoundingMode.HALF_UP));
            if (candidate.compareTo(held) <= 0) {
                points.add(candidate);
            }
        }
        points.add(plainHeld);
        var listed = points.stream().filter(v -> v.compareTo(plainOwn) != 0).toList();
        if (listed.isEmpty()) {
            return Optional.empty();
        }
        Long offeredStep = offeredStep(held, points, plainOwn);
        return Optional.of(Offer.builder()
                .values(SharesRolloverElection.builder()
                        .corporationId(corporationId)
                        .personId(personId)
                        .shareClassId(shareClassId)
                        .electedShares(listed)
                        .step(offeredStep)
                        .build())
                .own(SharesRolloverElection.builder()
                        .corporationId(corporationId)
                        .personId(personId)
                        .shareClassId(shareClassId)
                        .electedShares(List.of(plainOwn))
                        .build())
                .ownAt(Offer.place(listed, plainOwn))
                .build());
    }

    /**
     * About 1% of the class's shares (at least 1 whole share), omitted when no multiple lies strictly between any two
     * adjacent points on the line.
     */
    private static @Nullable Long offeredStep(BigDecimal held, Set<BigDecimal> points, BigDecimal own) {
        long step = Math.max(1L, held.divideToIntegralValue(HUNDRED).longValue());
        BigDecimal stepValue = BigDecimal.valueOf(step);
        var all = new TreeSet<BigDecimal>(BigDecimal::compareTo);
        all.addAll(points);
        all.add(own);
        var ordered = new ArrayList<>(all);
        for (int i = 0; i < ordered.size() - 1; i++) {
            long firstAbove =
                    ordered.get(i).divide(stepValue, 0, RoundingMode.FLOOR).longValueExact() + 1;
            long lastBelow = ordered.get(i + 1)
                            .divide(stepValue, 0, RoundingMode.CEILING)
                            .longValueExact()
                    - 1;
            if (lastBelow >= firstAbove) {
                return step;
            }
        }
        return null;
    }

    private BigDecimal elected(int choice) {
        return isStepped(choice)
                ? BigDecimal.valueOf(Math.multiplyExact(requireNonNull(step), multiple(choice)))
                : plain(electedShares.get(choice - 1));
    }

    private Optional<Corporation> corporation(ProjectionRequest plan) {
        return plan.getCorporations().stream()
                .filter(c -> c.getId().equals(corporationId))
                .findFirst();
    }

    private BigDecimal held(Corporation corporation) {
        if (shareClassId == null) {
            return corporation.findFreeze().stream()
                    .flatMap(f -> f.getShareholders().stream())
                    .filter(n -> n.getHolderId().value().equals(personId.value()))
                    .map(Corporation.Freeze.NewShares::getShares)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }
        return corporation.getShareholders().stream()
                .filter(h -> h.getHolderId().value().equals(personId.value()))
                .flatMap(h -> h.getHoldings().stream())
                .filter(h -> h.getShareClassId().equals(shareClassId))
                .map(Corporation.Holding::getShares)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal ownElected(Corporation corporation) {
        if (shareClassId == null) {
            return plain(corporation.findFreeze().stream()
                    .flatMap(f -> f.getShareholders().stream())
                    .filter(n -> n.getHolderId().value().equals(personId.value()))
                    .flatMap(n -> n.findSharesElectedOutOfSpousalRollover().stream())
                    .reduce(BigDecimal.ZERO, BigDecimal::add));
        }
        return plain(corporation.getShareholders().stream()
                .filter(h -> h.getHolderId().value().equals(personId.value()))
                .flatMap(h -> h.getHoldings().stream())
                .filter(h -> h.getShareClassId().equals(shareClassId))
                .flatMap(h -> h.findSharesElectedOutOfSpousalRollover().stream())
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private Corporation withElected(Corporation corporation, BigDecimal elected) {
        if (shareClassId == null) {
            return corporation
                    .findFreeze()
                    .map(freeze -> {
                        BigDecimal remaining = elected;
                        var updated = new ArrayList<Corporation.Freeze.NewShares>(
                                freeze.getShareholders().size());
                        for (var n : freeze.getShareholders()) {
                            if (n.getHolderId().value().equals(personId.value())) {
                                BigDecimal take = remaining.min(n.getShares());
                                updated.add(n.withSharesElectedOutOfSpousalRollover(
                                        take.signum() > 0 ? plain(take) : null));
                                remaining = remaining.subtract(take);
                            } else {
                                updated.add(n);
                            }
                        }
                        return corporation.withFreeze(freeze.withShareholders(updated));
                    })
                    .orElse(corporation);
        }
        BigDecimal remaining = elected;
        var holders = new ArrayList<Corporation.Shareholder>(
                corporation.getShareholders().size());
        for (var holder : corporation.getShareholders()) {
            if (!holder.getHolderId().value().equals(personId.value())) {
                holders.add(holder);
                continue;
            }
            var holdings =
                    new ArrayList<Corporation.Holding>(holder.getHoldings().size());
            for (var holding : holder.getHoldings()) {
                if (holding.getShareClassId().equals(shareClassId)) {
                    BigDecimal take = remaining.min(holding.getShares());
                    holdings.add(holding.withSharesElectedOutOfSpousalRollover(take.signum() > 0 ? plain(take) : null));
                    remaining = remaining.subtract(take);
                } else {
                    holdings.add(holding);
                }
            }
            holders.add(holder.withHoldings(holdings));
        }
        return corporation.withShareholders(holders);
    }

    private static BigDecimal plain(BigDecimal value) {
        if (value.signum() == 0) {
            return BigDecimal.ZERO;
        }
        var stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }
}
