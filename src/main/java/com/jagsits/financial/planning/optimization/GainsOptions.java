package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.planning.account.Account;
import com.jagsits.financial.planning.common.PlanAmount;
import com.jagsits.financial.planning.event.PlanDate;
import com.jagsits.financial.planning.investment.RealizeGains;
import com.jagsits.financial.planning.optimization.OptimizationEngine.OptionsResponse.Offer;
import com.jagsits.financial.planning.person.Taxpayer;
import com.jagsits.financial.planning.projection.ProjectionEngine.PlanCalendar;
import com.jagsits.financial.planning.projection.ProjectionRequest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * When each non-registered account, a person's or a corporation's, may realize all its gain on purpose: from the plan
 * as sent, whose own gains to realize normalizing would change (a fixed amount's growth).
 */
final class GainsOptions {

    private GainsOptions() {}

    static List<Offer> offers(ProjectionRequest plan, PlanCalendar calendar, OptionAges ages) {
        var days = corporateDays(plan, calendar, ages);
        return Stream.concat(
                        plan.getAccounts().stream()
                                .filter(Account::realizesGains)
                                .map(a -> offer(
                                        a,
                                        personalRealizings(
                                                a
                                                        .findOwnerId()
                                                        .flatMap(plan::findTaxpayer)
                                                        .map(Taxpayer::getId)
                                                        .stream()
                                                        .toList(),
                                                ages))),
                        plan.getCorporations().stream()
                                .flatMap(c -> c.getAccounts().stream())
                                .filter(Account::realizesGains)
                                .map(a -> offer(a, corporateRealizings(days))))
                .toList();
    }

    /**
     * The days a plan corporation's active business starts or ends, or it closes, as the plan has them or on any day
     * the search may close it ({@link CorporationOptions#closingDays}), in the plan's order, each once: the group's
     * adjusted aggregate investment income grinds each associated corporation's business limit while that one earns
     * active business income (s. 125(5.1)(b)), so the gains realized on either side of such a day cost differently.
     */
    private static List<PlanDate> corporateDays(ProjectionRequest plan, PlanCalendar calendar, OptionAges ages) {
        var days = new LinkedHashSet<PlanDate>();
        for (var corporation : plan.getCorporations()) {
            var business = corporation.getBusinessIncome();
            if (business != null) {
                business.findStarts().ifPresent(days::add);
                business.findEnds().ifPresent(days::add);
            }
            corporation.findCloses().ifPresent(days::add);
        }
        days.addAll(CorporationOptions.closingDays(calendar, ages));
        return List.copyOf(days);
    }

    private static Offer offer(Account account, List<Realizing> offered) {
        Realizing own = account.findGainsToRealize()
                .<Realizing>map(gains -> Realizing.Each.builder().gains(gains).build())
                .orElseGet(() -> Realizing.Never.builder().build());
        return GainsRealized.open(
                account.getId(), offered.stream().filter(r -> !r.equals(own)).toList(), own);
    }

    /**
     * A person's account: for a taxpayer, from the owner's retirement until each of {@link OptionAges#beforeOasAndRrif},
     * the lower-income years before OAS and before a RRIF's withdrawals, when the owner's rates on the gain are lowest;
     * a dependant has no retirement, so only never and every year are offered.
     */
    private static List<Realizing> personalRealizings(List<PersonId> owners, OptionAges ages) {
        var offered = new ArrayList<>(List.of(Realizing.Never.builder().build(), each(null, null)));
        for (var owner : owners) {
            var retirement = PlanDate.Retirement.builder().personId(owner).build();
            ages.beforeOasAndRrif()
                    .forEach(age -> offered.add(each(
                            retirement,
                            PlanDate.Age.builder().personId(owner).age(age).build())));
        }
        return offered;
    }

    /**
     * A corporation's account: until each of {@link #corporateDays} and from it, when what its gains cost the group's
     * business limits changes; the ages that bound a person's windows have no part in it.
     */
    private static List<Realizing> corporateRealizings(List<PlanDate> days) {
        var offered = new ArrayList<>(List.of(Realizing.Never.builder().build(), each(null, null)));
        for (var day : days) {
            offered.add(each(null, day));
            offered.add(each(day, null));
        }
        return offered;
    }

    private static Realizing each(@Nullable PlanDate starts, @Nullable PlanDate ends) {
        return Realizing.Each.builder()
                .gains(RealizeGains.builder()
                        .amount(PlanAmount.UnrealizedGains.builder().build())
                        .starts(starts)
                        .ends(ends)
                        .build())
                .build();
    }
}
