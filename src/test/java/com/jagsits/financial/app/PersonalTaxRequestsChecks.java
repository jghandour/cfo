package com.jagsits.financial.app;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.id.PersonId;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

/**
 * The personal tax requests the projection makes of a plan's years against what the plan says: a person dying in a
 * year has made, of the household's gifts (s. 118.1(1) "total charitable gifts" (c)(i)(B)), on or before the day of
 * death, those naming them the donor and, where they had no spouse on a gift's day, those naming no one; with what
 * their final return carried back to the year before (the year's giftCarryBacks), the year's giftsMadeByThem is that.
 * Checked on plans whose gifts are each a fixed single amount on a day, with no inflation and no relationships (the
 * other taxpayer, where there is one, the spouse while alive); others by their own scenarios.
 */
final class PersonalTaxRequestsChecks implements WithAssertions {

    void eachDyingPersonsGiftsAreThePlans(PlanCase plan) {
        JsonNode file = plan.raw();
        var gifts = singleGifts(file);
        if (gifts == null
                || file.path("relationships").size() > 0
                || file.path("assumptions").path("inflationRate").asDouble(0) != 0) {
            return;
        }
        var requests = plan.calculatorRequestsOfEachYear();
        var deaths = new HashMap<PersonId, LocalDate>();
        requests.values().forEach(r -> {
            var request = r.personalTax();
            if (request != null) {
                request.getPeople().forEach(p -> p.findDateOfDeath().ifPresent(d -> deaths.put(p.getId(), d)));
            }
        });
        var differences = new ArrayList<String>();
        var response = plan.projectionTree();
        requests.forEach((year, r) -> {
            var request = r.personalTax();
            if (request == null) {
                return;
            }
            for (var person : request.getPeople()) {
                var death = person.findDateOfDeath().orElse(null);
                if (death == null) {
                    continue;
                }
                var id = person.getId();
                Money expected = Money.ZERO;
                for (var gift : gifts) {
                    if (gift.date().isAfter(death) || gift.date().getYear() != year.getValue()) {
                        continue;
                    }
                    boolean noSpouse = deaths.entrySet().stream()
                                    .filter(e -> !e.getKey().equals(id))
                                    .allMatch(e -> e.getValue().isBefore(gift.date()))
                            || file.path("people").size() == 1;
                    if (id.value().equals(gift.donor()) || (gift.donor() == null && noSpouse)) {
                        expected = expected.plus(gift.amount());
                    }
                }
                Money carriedBack = Money.ZERO;
                for (var y : response.path("years")) {
                    if (y.path("year").asInt() == year.getValue()) {
                        var back = y.path("household")
                                .path("giftCarryBacks")
                                .path(id.value())
                                .path("nominal")
                                .path("gifts");
                        if (back.isNumber()) {
                            carriedBack = Money.of(back.decimalValue());
                        }
                    }
                }
                Money given = person.getGiftsMadeByThem().plus(carriedBack);
                if (!given.equals(expected)) {
                    differences.add("%s %s: gifts made by them %s (%s carried back), the plan's %s"
                            .formatted(year, id.value(), person.getGiftsMadeByThem(), carriedBack, expected));
                }
            }
        });
        assertThat(differences).isEmpty();
    }

    private record Gift(
            LocalDate date, Money amount, @Nullable String donor) {}

    /** The plan's gifts, each a fixed single amount on a day; null where one isn't. */
    private static @Nullable List<Gift> singleGifts(JsonNode file) {
        var gifts = new ArrayList<Gift>();
        for (var expense : file.path("budget").path("expenses")) {
            if (!expense.path("credit").asString("").equals("DONATION")) {
                continue;
            }
            if (!expense.path("frequency").asString("").equals("SINGLE")
                    || !expense.path("amount").path("_type").asString("").equals("FIXED")
                    || !expense.path("starts").path("_type").asString("").equals("DATE")) {
                return null;
            }
            String donor = expense.hasNonNull("donor") ? expense.path("donor").asString() : null;
            gifts.add(new Gift(
                    LocalDate.parse(expense.path("starts").path("date").asString()),
                    Money.of(new BigDecimal(expense.path("amount").path("value").asString())),
                    donor));
        }
        return gifts;
    }

    static boolean hasGifts(PlanCase plan) {
        for (var expense : plan.raw().path("budget").path("expenses")) {
            if (expense.path("credit").asString("").equals("DONATION")) {
                return true;
            }
        }
        return false;
    }
}
