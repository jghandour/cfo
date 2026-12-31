package com.jagsits.financial.planning.shareholder;

import com.jagsits.financial.common.affiliation.ShareClass;
import com.jagsits.financial.common.affiliation.Shareholding;
import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.corporation.model.Associations;
import com.jagsits.financial.planning.household.income.IncomeProjector;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;

/**
 * EI Act s. 5(2) on the plan's holdings and relationships. (i): a person's employment by a plan corporation is excluded
 * on a day where they don't deal with each other at arm's length, which s. 5(3)(a) has "determined in accordance with
 * the Income Tax Act": related persons are deemed not to (ITA s. 251(1)(a)), and a corporation is related to the person
 * who controls it, a member of a related group that does, and anyone related to either (s. 251(2)(b)), the association
 * calculator's {@link Associations#relatedIndividualsOn}; unless the Minister is satisfied they'd have made a
 * substantially similar contract at arm's length, which deems them to deal so (s. 5(3)(b)): a stated fact, as no plan's
 * figures can show it. (b): it is excluded on a day where the voting shares they control are more than 40% of its
 * voting shares, read from who holds what on the day (the association request's {@link Associations#shareholdingsOn}).
 * The Act defines no "controls" and attributes nothing for (b) (s. 5(3)(a) brings the Income Tax Act in for (i) alone),
 * so a spouse's or a relative's shares aren't the person's; the shares the person controls are their own, those of a
 * trust of which they're the only trustee (who votes them; a beneficiary doesn't, nor does one of several co-trustees,
 * who act together), and all those held by a plan corporation they control (more than half its votes, counted the same
 * way, through a chain); a holder outside the plan counts for no one. The share is of the corporation's issued voting
 * shares, by number.
 */
@RequiredArgsConstructor(staticName = "of")
public final class ExcludedEmployments implements IncomeProjector.ExcludedEmployment {

    /** The part of the corporation's voting shares a person must control more than. */
    @Statute(act = Act.EMPLOYMENT_INSURANCE_ACT, section = "5(2)", name = "Excluded employment")
    private static final BigDecimal EXCLUDED_PAST = new BigDecimal("0.4");

    private final Associations associations;

    @Override
    public boolean excluded(PersonId person, CorporationId corporation, LocalDate day, boolean deemedAtArmsLength) {
        return controlsMoreThanFortyPercent(person, corporation, day)
                || (!deemedAtArmsLength
                        && associations.relatedIndividualsOn(corporation, day).contains(person));
    }

    /** s. 5(2)(b), which no determination of the Minister's changes. */
    private boolean controlsMoreThanFortyPercent(PersonId person, CorporationId corporation, LocalDate day) {
        return associations
                .shareholdingsOn(corporation, day)
                .filter(held -> {
                    BigDecimal voting = votingShares(held);
                    return voting.signum() > 0
                            && controlled(person, held, day, Set.of(corporation))
                                            .compareTo(voting.multiply(EXCLUDED_PAST))
                                    > 0;
                })
                .isPresent();
    }

    /**
     * The corporation's voting shares the person controls on the day: their own, a trust's they're the only trustee of,
     * and a plan corporation's they control (none already on the path, {@code through}).
     */
    private BigDecimal controlled(PersonId person, Shareholdings held, LocalDate day, Set<CorporationId> through) {
        var voting = held.getShareClasses().stream()
                .filter(ShareClass::isVoting)
                .map(ShareClass::getId)
                .collect(Collectors.toSet());
        return held.getShareholders().stream()
                .filter(h -> voting.contains(h.getShareClassId()))
                .filter(h -> controls(person, h.getHolderId(), day, through))
                .map(Shareholding::getShares)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private boolean controls(PersonId person, PartyId holder, LocalDate day, Set<CorporationId> through) {
        return holder.findPerson().filter(person::equals).isPresent()
                || holder.findTrust()
                        .map(trust -> associations.trusteesOn(trust, day))
                        .filter(trustees ->
                                trustees.size() == 1 && trustees.getFirst().equals(person))
                        .isPresent()
                || holder.findCorporation()
                        .filter(c -> !through.contains(c))
                        .flatMap(c -> associations.shareholdingsOn(c, day))
                        .filter(held -> {
                            var path = new HashSet<>(through);
                            path.add(held.getCorporationId());
                            return controlled(person, held, day, path)
                                            .multiply(BigDecimal.TWO)
                                            .compareTo(votingShares(held))
                                    > 0;
                        })
                        .isPresent();
    }

    private static BigDecimal votingShares(Shareholdings held) {
        return held.getShareClasses().stream()
                .filter(ShareClass::isVoting)
                .map(ShareClass::getIssuedShares)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
