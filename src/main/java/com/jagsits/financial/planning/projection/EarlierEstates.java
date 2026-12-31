package com.jagsits.financial.planning.projection;

import static java.util.Collections.emptySet;
import static java.util.Collections.unmodifiableSet;
import static java.util.stream.Collectors.toCollection;

import com.jagsits.financial.common.Warning;
import com.jagsits.financial.common.Years;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.account.DueFromShareholderAccount;
import com.jagsits.financial.planning.corporation.model.Corporation;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.insurance.LifeInsurancePolicy;
import com.jagsits.financial.planning.insurance.LifeInsuranceProjector;
import com.jagsits.financial.planning.shareholder.InheritedShares;
import java.time.LocalDate;
import java.time.Year;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * An earlier death's estate with no heir to the deceased's shares (s. 70(5)) winds their corporations up the day after
 * the year of the death where it holds every share (docs/model/shares-at-death.md); where it holds part (another holder
 * beside it, the shares of a freeze made by the death), the corporation redeems the estate's shares that day (s.
 * 84(3)) and runs on. What stays refused (docs/model/README.md, Scope): part held through a corporation the estate
 * winds up, and a redeeming corporation holding another of the plan's.
 */
final class EarlierEstates {

    private EarlierEstates() {}

    static void refuseHoldingsInPart(ProjectionRequest plan, LifeEvents events, Year lastYear) {
        var errors = new ArrayList<ValidationError>();
        var corporations = plan.getCorporations();
        var redeemedBy = new LinkedHashMap<CorporationId, PersonId>();
        for (var person : plan.getTaxpayers()) {
            PersonId deceased = person.getId();
            Year died = Year.from(events.getDeath(deceased));
            if (!died.isBefore(lastYear)
                    || InheritedShares.heir(events, deceased).isPresent()) {
                continue;
            }
            Year after = died.plusYears(1);
            var whole = wholeIn(corporations, events, deceased, after);
            var redeemed = redeemedIn(corporations, events, deceased, after, whole);
            String name = plan.getPerson(deceased).displayName();
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                if (whole.contains(c.getId())) {
                    continue;
                }
                var first = redeemed.contains(c.getId()) ? redeemedBy.putIfAbsent(c.getId(), deceased) : null;
                if (first != null) {
                    errors.add(ValidationError.of(
                            "corporations[" + i + "]",
                            "can't redeem the shares of two earlier deaths' estates ("
                                    + plan.getPerson(first).displayName() + "'s and " + name
                                    + "'s): one earlier estate's redemption a corporation is modelled"));
                }
                var holders = c.getShareholders();
                for (int j = 0; j < holders.size(); j++) {
                    var holder = holders.get(j).getHolderId();
                    String at = "corporations[" + i + "].shareholders[" + j + "].holderId";
                    if (holder.findCorporation().filter(whole::contains).isPresent()) {
                        errors.add(ValidationError.of(
                                at,
                                "can't be held in part by a corporation an earlier death's estate with no heir to the"
                                        + " shares (" + name + "'s) winds up: its shares of this one would pass to the"
                                        + " estate on its winding-up beside other holders, which isn't modelled"));
                    } else if (holder.findCorporation()
                            .filter(redeemed::contains)
                            .isPresent()) {
                        errors.add(ValidationError.of(
                                at,
                                "can't be a corporation that redeems an earlier death's estate's shares (" + name
                                        + "'s): a holding corporation's redemption pays from its subsidiaries'"
                                        + " dividends first, which isn't modelled"));
                    }
                }
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    /**
     * The corporations that redeem an earlier death's estate's shares the day after the year of the death (s. 84(3)),
     * each with its day and the deceased: those the estate holds part of directly (LifeEvents.withRedemptions).
     */
    static Map<CorporationId, LifeEvents.Dissolution> redemptions(
            ProjectionRequest plan, LifeEvents events, Year lastYear) {
        var redemptions = new LinkedHashMap<CorporationId, LifeEvents.Dissolution>();
        redeeming(plan, events, lastYear)
                .forEach((id, r) -> redemptions.put(
                        id,
                        LifeEvents.Dissolution.builder()
                                .day(r.day())
                                .deceased(r.deceased())
                                .build()));
        return redemptions;
    }

    /**
     * By corporation, the holders as the plan lists them (its shareholders and a freeze's new shares' holders) whose
     * shares an earlier death's estate with no heir to them holds in part of it, each with the day the corporation
     * redeems them: the day after the year of the death (Shareholders.redeemed).
     */
    static Map<CorporationId, Map<PartyId, LocalDate>> redeemedHolders(
            ProjectionRequest plan, LifeEvents events, Year lastYear) {
        var redeemed = new LinkedHashMap<CorporationId, Map<PartyId, LocalDate>>();
        redeeming(plan, events, lastYear).forEach((id, r) -> {
            var holders = new LinkedHashMap<PartyId, LocalDate>();
            r.holders().forEach(h -> holders.put(h, r.day()));
            redeemed.put(id, holders);
        });
        return redeemed;
    }

    /**
     * An earlier estate's shares a corporation redeems: whose estate, the day, and the holders as the plan lists them
     * whose shares it held.
     */
    @Builder
    record Redeeming(PersonId deceased, LocalDate day, Set<PartyId> holders) {
        Redeeming {
            holders = holders.isEmpty() ? emptySet() : unmodifiableSet(new LinkedHashSet<>(holders));
        }
    }

    /** By corporation, each earlier estate's redemption of its part of it. */
    static Map<CorporationId, Redeeming> redeeming(ProjectionRequest plan, LifeEvents events, Year lastYear) {
        var redeeming = new LinkedHashMap<CorporationId, Redeeming>();
        var corporations = plan.getCorporations();
        for (var person : plan.getTaxpayers()) {
            PersonId deceased = person.getId();
            Year died = Year.from(events.getDeath(deceased));
            if (!died.isBefore(lastYear)
                    || InheritedShares.heir(events, deceased).isPresent()) {
                continue;
            }
            Year after = died.plusYears(1);
            var whole = wholeIn(corporations, events, deceased, after);
            LocalDate day = windUp(events, deceased);
            for (var c : corporations) {
                if (whole.contains(c.getId())
                        || events.findClosing(c.getId())
                                .filter(closing -> closing.isBefore(day))
                                .isPresent()) {
                    continue;
                }
                var holders = holders(c)
                        .filter(h -> h.findPerson().isPresent() && theEstates(h, events, deceased, after, whole))
                        .collect(toCollection(LinkedHashSet::new));
                if (!holders.isEmpty()) {
                    // The first earlier estate's: refuseHoldingsInPart, run on these events, refuses a second.
                    redeeming.putIfAbsent(
                            c.getId(),
                            Redeeming.builder()
                                    .deceased(deceased)
                                    .day(day)
                                    .holders(holders)
                                    .build());
                }
            }
        }
        return redeeming;
    }

    /** The corporations the estate holds part of directly: those it redeems the shares of. */
    private static Set<CorporationId> redeemedIn(
            List<Corporation> corporations,
            LifeEvents events,
            PersonId deceased,
            Year after,
            Set<CorporationId> whole) {
        var redeemed = new HashSet<CorporationId>();
        for (var c : corporations) {
            if (!whole.contains(c.getId())
                    && holders(c)
                            .anyMatch(
                                    h -> h.findPerson().isPresent() && theEstates(h, events, deceased, after, whole))) {
                redeemed.add(c.getId());
            }
        }
        return redeemed;
    }

    /** Its holders as the plan lists them: its shareholders, and its freeze's new shares'. */
    private static Stream<PartyId> holders(Corporation c) {
        return Stream.concat(
                        c.getShareholders().stream().map(Corporation.Shareholder::getHolderId),
                        c.findFreeze().stream()
                                .flatMap(f -> f.getShareholders().stream())
                                .map(Corporation.Freeze.NewShares::getHolderId))
                .distinct();
    }

    /**
     * What the plan has a dissolved corporation do on or after its wind-up day (the day after the year of its estate's
     * death) is refused, the corporation being gone: a policy it owns starting, its closing, a freeze, a transfer to
     * it, a loan it advances, a salary or dividend it pays (a dissolution ends neither, any more than a closing does).
     * On the dated plan, an income's end a date.
     */
    static void refuseAfterTheWindUp(ProjectionRequest plan, LifeEvents events, Year lastYear) {
        var dissolved = dissolved(plan, events, lastYear);
        if (dissolved.isEmpty()) {
            return;
        }
        var errors = new ArrayList<ValidationError>();
        var policies = plan.getLifeInsurance();
        for (int i = 0; i < policies.size(); i++) {
            var policy = policies.get(i);
            var gone = policy.getOwnerId().findCorporation().map(dissolved::get);
            if (gone.isPresent() && !policy.getStartDate().isBefore(windUp(events, gone.get()))) {
                errors.add(after(plan, "lifeInsurance[" + i + "].startDate", events, gone.get()));
            } else if (gone.isPresent() && payableToAnotherFromASubsidiary(plan, policy, events, gone.get())) {
                errors.add(ValidationError.of(
                        "lifeInsurance[" + i + "].beneficiaryId",
                        "must be its owner: the owner is a subsidiary that "
                                + plan.getPerson(gone.get()).displayName() + "'s estate winds up on "
                                + windUp(events, gone.get()) + ", which then passes the policy to its parent in kind or"
                                + " surrenders it, a route chosen only once the plan's years are run, so whether the"
                                + " policy still pays anyone else after that day can't be known"));
            }
        }
        var incomes = plan.getIncomes();
        for (int i = 0; i < incomes.size(); i++) {
            var income = incomes.get(i);
            var gone = income.employment(incomes).findPayerId().map(dissolved::get);
            if (gone.isEmpty()) {
                continue;
            }
            boolean recurring = income.getFrequency().isRecurring();
            LocalDate last = recurring ? income.getEndDate() : income.getStartDate();
            LocalDate death = events.getDeath(income.getPersonId());
            if (!(death.isBefore(last) ? death : last).isBefore(windUp(events, gone.get()))) {
                errors.add(after(plan, "incomes[" + i + "]." + (recurring ? "ends" : "starts"), events, gone.get()));
            }
        }
        var corporations = plan.getCorporations();
        for (int i = 0; i < corporations.size(); i++) {
            var c = corporations.get(i);
            var deceased = dissolved.get(c.getId());
            if (deceased == null) {
                continue;
            }
            LocalDate day = windUp(events, deceased);
            String at = "corporations[" + i + "]";
            if (events.findClosing(c.getId())
                    .filter(closing -> !closing.isBefore(day))
                    .isPresent()) {
                errors.add(after(plan, at + ".closes", events, deceased));
            }
            if (c.findFreeze()
                    .flatMap(f -> f.getFreezes().findDay(events))
                    .filter(freezes -> !freezes.isBefore(day))
                    .isPresent()) {
                errors.add(after(plan, at + ".freeze.freezes", events, deceased));
            }
            var transfers = c.getTransfers();
            for (int j = 0; j < transfers.size(); j++) {
                if (!transfers.get(j).getDate().isBefore(day)) {
                    errors.add(after(plan, at + ".transfers[" + j + "].date", events, deceased));
                }
            }
            var accounts = c.getAccounts();
            for (int k = 0; k < accounts.size(); k++) {
                if (accounts.get(k) instanceof DueFromShareholderAccount loans) {
                    var advances = loans.getAdvances();
                    // One owed at the start has no date, lent by the start's year (ShareholderDebtsRepaid), long
                    // before.
                    for (int m = 0; m < advances.size(); m++) {
                        if (advances.get(m)
                                .findDate()
                                .filter(date -> !date.isBefore(day))
                                .isPresent()) {
                            errors.add(after(
                                    plan, at + ".accounts[" + k + "].advances[" + m + "].date", events, deceased));
                        }
                    }
                }
            }
        }
        var loans = plan.getInterCorporateLoans();
        for (int i = 0; i < loans.size(); i++) {
            var loan = loans.get(i);
            var lenderDeceased = dissolved.get(loan.getLenderId());
            var borrowerDeceased = dissolved.get(loan.getBorrowerId());
            PersonId deceased = earliestDeceased(events, lenderDeceased, borrowerDeceased);
            if (deceased == null) {
                continue;
            }
            LocalDate day = windUp(events, deceased);
            String at = "interCorporateLoans[" + i + "]";
            var advances = loan.getAdvances();
            for (int j = 0; j < advances.size(); j++) {
                if (advances.get(j)
                        .findDate()
                        .filter(date -> !date.isBefore(day))
                        .isPresent()) {
                    errors.add(after(plan, at + ".advances[" + j + "].date", events, deceased));
                }
            }
            var repayments = loan.getRepayments();
            for (int j = 0; j < repayments.size(); j++) {
                if (!repayments.get(j).getDate().isBefore(day)) {
                    errors.add(after(plan, at + ".repayments[" + j + "].date", events, deceased));
                }
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
    }

    /**
     * A claim the province's insurance law pays elsewhere because the corporation its policy names was dissolved by an
     * earlier death's estate before the insured's death (LifeInsuranceProjector), the policy's owner not itself wound
     * up: likely a re-designation forgotten.
     */
    static List<Warning> beneficiaryWoundUp(
            List<LifeInsuranceProjector.PolicyEvent> policyEvents, ProjectionRequest plan, LifeEvents events) {
        var warnings = new ArrayList<Warning>();
        for (var event : policyEvents) {
            if (!(event instanceof LifeInsuranceProjector.PolicyEvent.DeathBenefit b) || b.beneficiaryGone() == null) {
                continue;
            }
            var policy = plan.getLifeInsurance().stream()
                    .filter(p -> p.getId().equals(b.policyId()))
                    .findFirst()
                    .orElseThrow();
            if (policy.getOwnerId()
                    .findCorporation()
                    .filter(c -> events.dissolvedOn(c, b.death()))
                    .isPresent()) {
                continue;
            }
            var beneficiary = plan.getCorporation(b.beneficiaryGone());
            var dissolution = events.findDissolution(beneficiary.getId()).orElseThrow();
            var owner = policy.getOwnerId();
            String ownerName = owner.findCorporation()
                    .map(c -> plan.getCorporation(c).displayName())
                    .orElseGet(() ->
                            plan.getPerson(owner.findPerson().orElseThrow()).displayName());
            String payee = b.beneficiaryId().findTrust().isPresent() ? ownerName + "'s estate" : ownerName;
            warnings.add(Warning.of(
                    Year.from(b.death()),
                    "BENEFICIARY_WOUND_UP",
                    List.of(policy.getId(), beneficiary.getId()),
                    String.format(
                            "%s names %s its beneficiary, which %s's estate wound up on %s, before the insured's death:"
                                    + " with no beneficiary left, the province's insurance law pays its claim to the"
                                    + " policy's owner, %s. Name a new beneficiary if that isn't meant.",
                            policy.displayName(),
                            beneficiary.displayName(),
                            plan.getPerson(dissolution.deceased()).displayName(),
                            dissolution.day(),
                            payee)));
        }
        return warnings;
    }

    /** {@link #dissolved}, each with its wind-up day: the events' dissolutions (LifeEvents.withDissolutions). */
    static Map<CorporationId, LifeEvents.Dissolution> dissolutions(
            ProjectionRequest plan, LifeEvents events, Year lastYear) {
        var dissolutions = new LinkedHashMap<CorporationId, LifeEvents.Dissolution>();
        dissolved(plan, events, lastYear)
                .forEach((id, deceased) -> dissolutions.put(
                        id,
                        LifeEvents.Dissolution.builder()
                                .day(windUp(events, deceased))
                                .deceased(deceased)
                                .build()));
        return dissolutions;
    }

    /**
     * A policy still in force on the wind-up day, owned by a corporation another corporation holds (a subsidiary, whose
     * winding-up into its parent passes it in kind or surrenders it, s. 88(1)), and payable to someone else.
     */
    private static boolean payableToAnotherFromASubsidiary(
            ProjectionRequest plan, LifeInsurancePolicy policy, LifeEvents events, PersonId deceased) {
        var owner = policy.getOwnerId().findCorporation().orElseThrow();
        boolean subsidiary = plan.getCorporations().stream()
                .filter(c -> owner.equals(c.getId()))
                .flatMap(c -> c.getShareholders().stream())
                .anyMatch(h -> h.getHolderId().findCorporation().isPresent());
        return subsidiary
                && !policy.getBeneficiaryId().equals(policy.getOwnerId())
                && policy.inForceOn(windUp(events, deceased), events.getDeath(policy.getInsuredId()));
    }

    /** The day the deceased's estate winds their corporations up: the day after the year of the death. */
    static LocalDate windUp(LifeEvents events, PersonId deceased) {
        return Years.lastDay(Year.from(events.getDeath(deceased))).plusDays(1);
    }

    private static @Nullable PersonId earliestDeceased(LifeEvents events, @Nullable PersonId a, @Nullable PersonId b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return windUp(events, a).isAfter(windUp(events, b)) ? b : a;
    }

    private static ValidationError after(ProjectionRequest plan, String field, LifeEvents events, PersonId deceased) {
        return ValidationError.of(
                field,
                "must be before " + windUp(events, deceased) + ", when "
                        + plan.getPerson(deceased).displayName()
                        + "'s estate, with no heir to the shares, winds the corporation up (the day after the year of"
                        + " the death)");
    }

    /**
     * The corporations each earlier death's estate with no heir to the shares winds up the day after the year of the
     * death, by the deceased: those it holds every share of, through others too (the rest refused,
     * refuseHoldingsInPart).
     */
    static Map<CorporationId, PersonId> dissolved(ProjectionRequest plan, LifeEvents events, Year lastYear) {
        var dissolved = new LinkedHashMap<CorporationId, PersonId>();
        for (var person : plan.getTaxpayers()) {
            PersonId deceased = person.getId();
            Year died = Year.from(events.getDeath(deceased));
            if (died.isBefore(lastYear)
                    && InheritedShares.heir(events, deceased).isEmpty()) {
                wholeIn(plan.getCorporations(), events, deceased, died.plusYears(1))
                        .forEach(id -> dissolved.put(id, deceased));
            }
        }
        return dissolved;
    }

    /**
     * The corporations the estate holds every share of, directly or through others it holds every share of: a freeze in
     * effect by the death (its January 1 on or before it, as the run dates it, EventDates) has issued its new shares to
     * others; one after it is refused (refuseAfterTheWindUp).
     */
    private static Set<CorporationId> wholeIn(
            List<Corporation> corporations, LifeEvents events, PersonId deceased, Year after) {
        LocalDate death = events.getDeath(deceased);
        var whole = new HashSet<CorporationId>();
        boolean added = true;
        while (added) {
            added = false;
            for (var c : corporations) {
                if (!whole.contains(c.getId())
                        && c.findFreeze()
                                .flatMap(f -> f.getFreezes().findDay(events))
                                .map(freezes -> Corporation.Freeze.effectiveYear(freezes)
                                        .atDay(1))
                                .filter(freezes -> !freezes.isAfter(death))
                                .isEmpty()
                        && !c.getShareholders().isEmpty()
                        && c.getShareholders().stream()
                                .allMatch(h -> theEstates(h.getHolderId(), events, deceased, after, whole))) {
                    whole.add(c.getId());
                    added = true;
                }
            }
        }
        return whole;
    }

    /** A holder whose shares are the estate's: the deceased (or one whose shares passed to them), or one of its own. */
    private static boolean theEstates(
            PartyId holder, LifeEvents events, PersonId deceased, Year after, Set<CorporationId> whole) {
        return holder.findPerson()
                .filter(p -> events.findDeath(p).isPresent())
                .map(p -> InheritedShares.holderIn(events, p, after).equals(deceased))
                .orElseGet(
                        () -> holder.findCorporation().filter(whole::contains).isPresent());
    }
}
