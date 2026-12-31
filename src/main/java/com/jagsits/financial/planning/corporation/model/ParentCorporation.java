package com.jagsits.financial.planning.corporation.model;

import com.jagsits.financial.common.affiliation.WindingUpIntoParent;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import java.time.LocalDate;
import java.time.Year;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * The s. 88(1) parent, by the shared test ({@link WindingUpIntoParent}) on the plan's shares and
 * relationships: the persons the Act deems not to deal at arm's length with the parent don't
 * (Associations.notAtArmsLengthPersons: those related to it, s. 251(1)(a), (2), and each personal trust it or one of
 * them is beneficially interested in, s. 251(1)(b)); whether others do is a question of fact (s. 251(1)(c)) the plan
 * doesn't hold, so they're taken to. Relationships are as of immediately before the winding-up ({@link #atClosing}: the
 * day before a closing's), and a freeze in effect issues new shares the parent holds none of.
 */
public final class ParentCorporation {

    private ParentCorporation() {}

    /**
     * The parent the shared test finds among its shares ({@link WindingUpIntoParent}), none while a freeze
     * is in effect.
     */
    public static Optional<CorporationId> find(
            Corporation subsidiary, Function<CorporationId, Collection<PartyId>> notAtArmsLengthPersons, Year year) {
        var parent = WindingUpIntoParent.parent(
                IssuedShares.of(subsidiary.getId(), subsidiary.getShareholders()), notAtArmsLengthPersons);
        if (parent.isPresent()
                && subsidiary
                        .findFreeze()
                        .filter(f -> !f.getYear().isAfter(year))
                        .isPresent()) {
            return Optional.empty();
        }
        return parent;
    }

    /**
     * The parent a plan corporation closing on {@code day} winds up into: who doesn't deal at arm's length with the
     * parent (s. 251(1)(a), (b)) as immediately before the winding-up, which begins by its last day, so as the plan has
     * them at the end of the day before. Its shares are those the windings-up before its closing day passed on
     * (Shareholders.woundUpBy, s. 88(1)(a)), as entered otherwise: a closing corporation's shareholders are all plan
     * corporations (KnownCorporationReferences), whose holdings no trust's rollout or settlement changes.
     */
    public static Optional<CorporationId> atClosing(
            Corporation subsidiary, Shareholders shareholders, Associations associations, LocalDate day) {
        LocalDate before = day.minusDays(1);
        return find(
                shareholders.woundUpBy(List.of(subsidiary), day).getFirst(),
                parent -> associations.notAtArmsLengthPersonsOn(parent, before),
                Year.from(before));
    }
}
