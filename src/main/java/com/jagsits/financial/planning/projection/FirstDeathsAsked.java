package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.id.PartyId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.event.LifeEvents;
import com.jagsits.financial.planning.person.ResidenceInCanada;
import com.jagsits.financial.planning.person.Timeline;
import com.jagsits.financial.planning.shareholder.InheritedShares;
import com.jagsits.financial.planning.shareholder.SharesAtFirstDeath;
import java.util.ArrayList;
import java.util.List;

/**
 * The first deaths whose shares the spouse takes (InheritedShares) that the shares at death calculator is asked about
 * (SharesAtFirstDeath): where a holding of the deceased elects some of its shares out of the spousal rollover (s.
 * 70(6.2)), or the deceased or the spouse isn't resident in Canada immediately before the death (s. 70(6) opening
 * words and (a)), so some shares are deemed sold at their value (s. 70(5)). Else the spouse takes them at the
 * deceased's cost (s. 70(6)(d)(ii)), which the plan carries as entered. A plan with no corporations has no shares to
 * ask about.
 */
final class FirstDeathsAsked {

    private FirstDeathsAsked() {}

    static List<SharesAtFirstDeath.Death> of(ProjectionRequest plan, Timeline timeline, LifeEvents events) {
        var asked = new ArrayList<SharesAtFirstDeath.Death>();
        if (plan.getCorporations().isEmpty()) {
            return asked;
        }
        for (var person : plan.getTaxpayers()) {
            PersonId deceased = person.getId();
            var heir = InheritedShares.heir(events, deceased);
            if (heir.isEmpty()) {
                continue;
            }
            var death = events.getDeath(deceased);
            boolean resident = ResidenceInCanada.of(person).residentImmediatelyBefore(death);
            boolean spouseResident =
                    ResidenceInCanada.of(timeline.getPerson(heir.get())).residentImmediatelyBefore(death);
            if (resident && spouseResident && !elects(plan, deceased) && !electsNewShares(plan, deceased)) {
                continue;
            }
            asked.add(SharesAtFirstDeath.Death.builder()
                    .deceased(deceased)
                    .spouse(heir.get())
                    .residentInCanada(resident)
                    .spouseResidentInCanada(spouseResident)
                    .build());
        }
        return asked;
    }

    /** Whether a holding of the deceased elects some of its shares out of the rollover. */
    private static boolean elects(ProjectionRequest plan, PartyId deceased) {
        return plan.getCorporations().stream()
                .flatMap(c -> c.getShareholders().stream())
                .filter(h -> h.getHolderId().equals(deceased))
                .flatMap(h -> h.getHoldings().stream())
                .anyMatch(h -> h.findSharesElectedOutOfSpousalRollover()
                        .filter(n -> n.signum() > 0)
                        .isPresent());
    }

    private static boolean electsNewShares(ProjectionRequest plan, PartyId deceased) {
        return plan.getCorporations().stream()
                .flatMap(c -> c.findFreeze().stream())
                .flatMap(f -> f.getShareholders().stream())
                .filter(n -> n.getHolderId().equals(deceased))
                .anyMatch(n -> n.findSharesElectedOutOfSpousalRollover()
                        .filter(e -> e.signum() > 0)
                        .isPresent());
    }
}
