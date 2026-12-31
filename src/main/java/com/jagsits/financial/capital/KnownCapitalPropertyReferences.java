package com.jagsits.financial.capital;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.ShareClassId;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.common.validation.Violations;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * Every account, owner, corporation, trust and person a request names is one of its own: reported on the field naming it
 * ("accounts[1].ownerId", "trades[0].accountId"); and each state asked is known by the trades given ("statesOn[0]").
 */
@Documented
@Constraint(validatedBy = KnownCapitalPropertyReferences.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface KnownCapitalPropertyReferences {

    String message() default "must name one of the request's own";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    @RequiredArgsConstructor
    class Validator implements ConstraintValidator<KnownCapitalPropertyReferences, CapitalPropertyRequest> {

        private final CapitalPropertyRules rules;

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CapitalPropertyRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getPeople() == null
                    || request.getCorporations() == null
                    || request.getAccounts() == null) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var people = ids(request.getPeople(), CapitalPropertyRequest.Person::getId);
            var corporations = ids(request.getCorporations(), CapitalPropertyRequest.Corporation::getId);
            var trustList = request.getTrusts() == null ? List.<CapitalPropertyRequest.Trust>of() : request.getTrusts();
            var trusts = ids(trustList, CapitalPropertyRequest.Trust::getId);
            var graduatedRateEstates = ids(
                    trustList.stream()
                            .filter(t -> t != null && t.isGraduatedRateEstate())
                            .toList(),
                    CapitalPropertyRequest.Trust::getId);
            var violations = new Violations(context);
            var report = new Report(violations, context.getDefaultConstraintMessageTemplate());
            var accounts = ids(request.getAccounts(), CapitalPropertyRequest.Account::getId);
            var sameDay = request.sameDayDeathsAsGiven();
            var laterDeaths = new LaterDeaths(request, report, people, trusts, sameDay);
            each(request.getAccounts(), "accounts", (a, path) -> {
                PartyId owner = a.getOwnerId();
                report.unless(
                        owner == null
                                || people.contains(owner)
                                || corporations.contains(owner)
                                || trusts.contains(owner),
                        path,
                        "ownerId");
                report.unless(
                        !a.isRegistered() || owner == null || !trusts.contains(owner),
                        path,
                        "registered",
                        "a trust holds no registered plan");
                a.findAcquiredAtDeathById().ifPresent(heir -> {
                    report.unless(people.contains(heir) || trusts.contains(heir), path, "acquiredAtDeathById");
                    report.unless(
                            !a.isRegistered(),
                            path,
                            "acquiredAtDeathById",
                            "a registered plan's property is its trust's, not its owner's (s. 70(5)(a))");
                    report.unless(
                            owner == null
                                    || request.getPeople().stream()
                                            .anyMatch(p -> p != null
                                                    && owner.equals(p.getId())
                                                    && p.findDateOfDeath().isPresent()),
                            path,
                            "acquiredAtDeathById",
                            "its owner must be a person of the request with a date of death");
                });
                laterDeaths.check(a, path);
            });
            each(
                    request.getHoldings(),
                    "holdings",
                    (h, path) -> report.unless(known(accounts, h.getAccountId()), path, "accountId"));
            var notShares = new HashSet<String>();
            if (request.getProperties() != null) {
                request.getProperties().stream()
                        .filter(p -> p != null && p.getType() != CapitalPropertyRequest.Property.Type.SHARE)
                        .forEach(p -> notShares.add(p.getSecurity()));
            }
            each(request.getTrades(), "trades", (t, path) -> {
                report.unless(known(accounts, t.getAccountId()), path, "accountId");
                if (!(t instanceof CapitalPropertyRequest.Disposition d)) {
                    return;
                }
                PartyId effectiveOwner = request.getAccounts().stream()
                        .filter(a -> a != null
                                && a.getId() != null
                                && a.getId().equals(d.getAccountId())
                                && !a.isRegistered())
                        .findFirst()
                        .map(a -> ownerOn(request, a, d.getDate()))
                        .orElse(null);
                boolean ownedByATrust = effectiveOwner != null && trusts.contains(effectiveOwner);
                if (d.getDividendsReceived() != null
                        && !d.getDividendsReceived().isEmpty()) {
                    report.unless(
                            !notShares.contains(d.getSecurity()),
                            path,
                            "dividendsReceived",
                            "dividends reduce a loss on a share alone (s. 112(3))");
                    report.unless(
                            request.getAccounts().stream()
                                    .noneMatch(a -> a != null
                                            && a.getId() != null
                                            && a.getId().equals(d.getAccountId())
                                            && a.isRegistered()),
                            path,
                            "dividendsReceived",
                            "a registered plan's loss is no taxpayer's (s. 112(3))");
                    if (!ownedByATrust) {
                        each(
                                d.getDividendsReceived(),
                                path + ".dividendsReceived",
                                (r, at) -> report.unless(
                                        !r.isDesignatedToACorporationPartnershipOrTrust()
                                                && !r.isReceivedByAnIndividual()
                                                && !r.isLessThanFivePercentOfEachClassOwned()
                                                && !r
                                                        .isDesignatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation()
                                                && !r.isDesignatedToATrustThatDoesNotDesignateIt()
                                                && !r.isDesignatedToAPartnershipWhoseMembersQualify(),
                                        at,
                                        "designatedToACorporationPartnershipOrTrust",
                                        "a trust's designation alone (s. 112(3.2))"));
                    } else {
                        each(
                                d.getDividendsReceived(),
                                path + ".dividendsReceived",
                                (r, at) -> report.unless(
                                        !r.isPaidByAPrivateCorporation(),
                                        at,
                                        "paidByAPrivateCorporation",
                                        "a corporation's s. 84(3) dividend alone (s. 112(6.1)(b)(ii)): a trust's"
                                                + " designated one gives"
                                                + " designatedToAPrivateCorporationAndPaidByAnotherPrivateCorporation"
                                                + " ((b)(iii)(B)(II))"));
                    }
                }
                report.unless(
                        ownedByATrust || d.findDeemedDispositionGain().isEmpty(),
                        path,
                        "deemedDispositionGain",
                        "a trust's shares acquired because of s. 104(4) alone (s. 112(3.3))");
                boolean ownedByAGraduatedRateEstate =
                        effectiveOwner != null && graduatedRateEstates.contains(effectiveOwner);
                report.unless(
                        ownedByAGraduatedRateEstate
                                || d.findCapitalGainAtDeath().isEmpty(),
                        path,
                        "capitalGainAtDeath",
                        "a graduated rate estate's shares acquired as a consequence of the death alone (s."
                                + " 112(3.2)(a)(iii))");
                report.unless(
                        d.findCapitalGainAtDeath().isEmpty()
                                || d.findDeemedDispositionGain().isEmpty(),
                        path,
                        "capitalGainAtDeath",
                        "never with deemedDispositionGain: s. 112(3.3) applies notwithstanding (3.2)");
            });
            each(request.getAffiliations(), "affiliations", (y, path) -> {
                each(y.getSpouses(), path + ".spouses", (s, at) -> {
                    report.unless(known(people, s.getFirst()), at, "first");
                    report.unless(known(people, s.getSecond()), at, "second");
                });
                var once = new HashSet<Object>();
                each(y.getCorporations(), path + ".corporations", (held, at) -> {
                    report.unless(
                            known(corporations, held.getCorporationId()) && once.add(held.getCorporationId()),
                            at,
                            "corporationId");
                    each(held.getShareholders(), at + ".shareholders", (h, here) -> {
                        PartyId holder = h.getHolderId();
                        report.unless(
                                holder == null
                                        || people.contains(holder)
                                        || corporations.contains(holder)
                                        || trusts.contains(holder),
                                here,
                                "holderId");
                    });
                });
                var trustOnce = new HashSet<Object>();
                each(y.getTrusts(), path + ".trusts", (t, at) -> {
                    report.unless(known(trusts, t.getTrustId()) && trustOnce.add(t.getTrustId()), at, "trustId");
                    var beneficiaries = t.getMajorityInterestBeneficiaryIds();
                    if (beneficiaries != null) {
                        for (int i = 0; i < beneficiaries.size(); i++) {
                            PartyId beneficiary = beneficiaries.get(i);
                            String field = "majorityInterestBeneficiaryIds[" + i + "]";
                            if (beneficiary != null && trusts.contains(beneficiary)) {
                                report.unless(false, at, field, "a trust as another's beneficiary isn't modelled");
                                continue;
                            }
                            report.unless(
                                    beneficiary == null
                                            || people.contains(beneficiary)
                                            || corporations.contains(beneficiary),
                                    at,
                                    field);
                        }
                    }
                    each(t.getMajorityInterestGroups(), at + ".majorityInterestGroups", (g, here) -> {
                        var members = g.getBeneficiaryIds();
                        if (members == null) {
                            return;
                        }
                        for (int i = 0; i < members.size(); i++) {
                            PartyId member = members.get(i);
                            String field = "beneficiaryIds[" + i + "]";
                            if (member != null && trusts.contains(member)) {
                                report.unless(false, here, field, "a trust as another's beneficiary isn't modelled");
                                continue;
                            }
                            report.unless(
                                    member == null || people.contains(member) || corporations.contains(member),
                                    here,
                                    field);
                        }
                    });
                    var contributors = t.getContributorIds();
                    if (contributors != null) {
                        for (int i = 0; i < contributors.size(); i++) {
                            PartyId contributor = contributors.get(i);
                            report.unless(
                                    contributor == null
                                            || people.contains(contributor)
                                            || corporations.contains(contributor)
                                            || trusts.contains(contributor),
                                    at,
                                    "contributorIds[" + i + "]");
                        }
                    }
                });
                each(y.getConnectedIndividuals(), path + ".connectedIndividuals", (c, at) -> {
                    report.unless(known(people, c.getFirst()), at, "first");
                    report.unless(known(people, c.getSecond()), at, "second");
                });
            });
            each(request.getWindingUps(), "windingUps", (w, path) -> {
                report.unless(known(corporations, w.getCorporationId()), path, "corporationId");
                var classes = new HashSet<ShareClassId>();
                each(w.getShareClasses(), path + ".shareClasses", (k, at) -> {
                    if (k.getId() != null) {
                        classes.add(k.getId());
                    }
                });
                var holdings = new HashMap<ShareClassId, BigDecimal>();
                each(w.getShareholders(), path + ".shareholders", (h, here) -> {
                    PartyId holder = h.getHolderId();
                    report.unless(
                            holder == null
                                    || people.contains(holder)
                                    || corporations.contains(holder)
                                    || trusts.contains(holder),
                            here,
                            "holderId");
                    report.unless(
                            holder == null
                                    || holder.findCorporation()
                                            .filter(c -> c.equals(w.getCorporationId()))
                                            .isEmpty(),
                            here,
                            "holderId",
                            "must not be the corporation itself");
                    ShareClassId shareClass = h.getShareClassId();
                    if (shareClass != null && !classes.contains(shareClass)) {
                        report.unless(false, here, "shareClassId", "must be one of the corporation's share classes");
                    } else if (shareClass != null && h.getShares() != null) {
                        holdings.merge(shareClass, h.getShares(), BigDecimal::add);
                    }
                });
                each(w.getShareClasses(), path + ".shareClasses", (k, at) -> {
                    if (k.getId() != null && k.getIssuedShares() != null) {
                        report.unless(
                                holdings.getOrDefault(k.getId(), BigDecimal.ZERO)
                                                .compareTo(k.getIssuedShares())
                                        <= 0,
                                at,
                                "issuedShares",
                                "must be at least the shares its shareholders hold");
                    }
                });
                var notAtArmsLengthOnce = new HashSet<Object>();
                each(w.getNotAtArmsLength(), path + ".notAtArmsLength", (entry, here) -> {
                    report.unless(
                            entry.getCorporationId() == null
                                    || (known(corporations, entry.getCorporationId())
                                            && notAtArmsLengthOnce.add(entry.getCorporationId())),
                            here,
                            "corporationId");
                    var ids = entry.getPersonIds();
                    if (ids != null) {
                        for (int i = 0; i < ids.size(); i++) {
                            PartyId party = ids.get(i);
                            report.unless(
                                    party == null
                                            || people.contains(party)
                                            || corporations.contains(party)
                                            || trusts.contains(party),
                                    here,
                                    "personIds[" + i + "]");
                        }
                    }
                });
            });
            each(request.getSuspendedLosses(), "suspendedLosses", (s, path) -> {
                PartyId transferor = s.getTransferorId();
                report.unless(
                        transferor == null || corporations.contains(transferor) || trusts.contains(transferor),
                        path,
                        "transferorId",
                        "must name a corporation or a trust of the request (s. 40(3.3)(a))");
                s.findUnrealized()
                        .ifPresent(u -> each(
                                u.getOwnedProperties(),
                                path + ".unrealized.ownedProperties",
                                (o, at) -> report.unless(known(accounts, o.getAccountId()), at, "accountId")));
            });
            statesKnown(request, report, rules.getSuperficialLossPeriodDays());
            return violations.none();
        }

        /**
         * A state is known once the trades reach 30 days past its day: a period begun on or before then and ending past
         * {@code thirtyDayPeriodsEndingBy} isn't tested, so a later request opened from a state past that would never
         * test it.
         */
        @SuppressWarnings("ConstantValue")
        private static void statesKnown(CapitalPropertyRequest request, Report report, int periodDays) {
            var known = request.findThirtyDayPeriodsEndingBy();
            var days = request.getStatesOn();
            if (known.isEmpty() || days == null) {
                return;
            }
            LocalDate last = known.get().minusDays(periodDays);
            for (int i = 0; i < days.size(); i++) {
                LocalDate day = days.get(i);
                report.unlessAt(
                        day == null || !day.isAfter(last),
                        "statesOn[" + i + "]",
                        "must be no later than " + last
                                + ", " + periodDays + " days before thirtyDayPeriodsEndingBy: a later state isn't"
                                + " known yet");
            }
        }

        /**
         * Each later death an account passes at: the one who took it at the death before, a person of the request dying
         * no earlier than that death (later the same day: it acquired the property "at the time of the death", s.
         * 70(5)(b)), and its taker a person or a trust of the request. Two deaths of a day the chains put each before
         * the other are facts at odds: who died first.
         */
        @RequiredArgsConstructor
        private static final class LaterDeaths {
            private final CapitalPropertyRequest request;
            private final Report report;
            private final Set<Object> people;
            private final Set<Object> trusts;
            private final SameDayDeaths sameDay;

            @SuppressWarnings("ConstantValue")
            void check(CapitalPropertyRequest.Account a, String path) {
                var later = a.getAcquiredAtLaterDeaths();
                if (later == null || later.isEmpty()) {
                    return;
                }
                report.unless(
                        a.findAcquiredAtDeathById().isPresent(),
                        path,
                        "acquiredAtLaterDeaths",
                        "an account passes again only after it passes at its owner's death");
                PartyId before = a.getOwnerId();
                PartyId taker = a.findAcquiredAtDeathById().orElse(null);
                for (int i = 0; i < later.size(); i++) {
                    var death = later.get(i);
                    if (death == null) {
                        continue;
                    }
                    String at = path + ".acquiredAtLaterDeaths[" + i + "]";
                    PartyId deceased = death.getDeceasedId();
                    LocalDate previous = request.dateOfDeathOf(before);
                    LocalDate dies = request.dateOfDeathOf(deceased);
                    report.unless(
                            deceased == null || deceased.equals(taker),
                            at,
                            "deceasedId",
                            "must be the one who took it at the death before");
                    report.unless(
                            deceased == null || (dies != null && (previous == null || !dies.isBefore(previous))),
                            at,
                            "deceasedId",
                            "must be a person of the request dying no earlier than the death before");
                    report.unless(
                            dies == null
                                    || !dies.equals(previous)
                                    || deceased == null
                                    || before == null
                                    || !sameDay.follows(before, deceased),
                            at,
                            "deceasedId",
                            "dies the same day as the death before, after it here and before it in another account's"
                                    + " takers");
                    PartyId acquirer = death.getAcquiredById();
                    report.unless(
                            acquirer == null || people.contains(acquirer) || trusts.contains(acquirer),
                            at,
                            "acquiredById");
                    before = deceased;
                    taker = acquirer;
                }
            }
        }

        @SuppressWarnings("ConstantValue")
        private static @Nullable PartyId ownerOn(
                CapitalPropertyRequest request, CapitalPropertyRequest.Account account, @Nullable LocalDate date) {
            PartyId owner = account.getOwnerId();
            if (date == null || owner == null) {
                return owner;
            }
            PartyId firstHeir = account.findAcquiredAtDeathById().orElse(null);
            if (firstHeir == null) {
                return owner;
            }
            LocalDate ownerDeath = request.dateOfDeathOf(owner);
            if (ownerDeath == null || !date.isAfter(ownerDeath)) {
                return owner;
            }
            owner = firstHeir;
            var later = account.getAcquiredAtLaterDeaths();
            if (later != null) {
                for (var passing : later) {
                    if (passing == null) {
                        continue;
                    }
                    LocalDate death = request.dateOfDeathOf(passing.getDeceasedId());
                    if (death != null && date.isAfter(death) && passing.getAcquiredById() != null) {
                        owner = passing.getAcquiredById();
                    }
                }
            }
            return owner;
        }

        @SuppressWarnings("ConstantValue")
        private static <T, I> Set<Object> ids(List<T> items, Function<T, I> id) {
            Set<Object> ids = new HashSet<>();
            items.stream()
                    .filter(Objects::nonNull)
                    .map(id)
                    .filter(Objects::nonNull)
                    .forEach(ids::add);
            return ids;
        }

        @SuppressWarnings("ConstantValue")
        private static boolean known(Set<Object> ids, Object id) {
            return id == null || ids.contains(id);
        }

        @FunctionalInterface
        private interface Check<T> {
            void check(T item, String path);
        }

        @SuppressWarnings("ConstantValue")
        private static <T> void each(List<T> items, String name, Check<T> check) {
            if (items == null) {
                return;
            }
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i) != null) {
                    check.check(items.get(i), name + "[" + i + "]");
                }
            }
        }

        /** Each violation on its field, the path as JSON names it ("accounts[1].ownerId", "statesOn[0]"). */
        @RequiredArgsConstructor
        private static final class Report {
            private final Violations violations;
            private final String defaultMessage;

            void unless(boolean known, String path, String field) {
                unless(known, path, field, defaultMessage);
            }

            void unless(boolean holds, String path, String field, String message) {
                unlessAt(holds, path + "." + field, message);
            }

            void unlessAt(boolean holds, String node, String message) {
                if (!holds) {
                    violations.at(ValidationError.of(node, message));
                }
            }
        }
    }
}
