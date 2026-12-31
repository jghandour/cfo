package com.jagsits.financial.planning.projection;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.planning.event.LifeEvent;
import com.jagsits.financial.planning.event.LifeEvents;
import java.time.LocalDate;
import java.time.Year;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;

/**
 * Each earlier death's estate with no heir to the shares winds up what it holds whole the day after the year of its
 * death and has what it holds part of redeem its shares that day (EarlierEstates): a case the plan can't reach, three
 * taxpayers dying in turn (a request has one or two), and the refusal narrowed to what isn't modelled, each a unit's;
 * what a request reaches is in {@code EarlierEstateAndClosingValidationTest} and
 * projections/estates (shares-at-death-no-spouse*, earlier-estate-*).
 */
class EarlierEstatesTest implements WithAssertions {

    @Test
    void twoEarlierEstatesEachWindUpTheirOwnTheDayAfterTheirYear() {
        var alex = PersonId.of("p1");
        var sam = PersonId.of("p2");
        var plan = IdResolution.resolve(Json.mapper()
                .readValue(
                        """
                        {"startDate": "2026-01-01",
                         "people": [%s, %s, %s],
                         "corporations": [{"id": "holdco", "name": "HoldCo", "shareholders": [{"holderId": "p1"}]},
                                          {"id": "opco", "name": "OpCo", "shareholders": [{"holderId": "p2"}]}]}""".formatted(person("p1", "Alex", 60), person("p2", "Sam", 61), person("p3", "Jordan", 62)),
                        ProjectionRequest.class));
        var events = LifeEvents.of(
                List.of(death(alex, "2026-12-31"), death(sam, "2027-12-31"), death(PersonId.of("p3"), "2028-12-31")));

        var dissolutions = EarlierEstates.dissolutions(plan, events, Year.of(2028));

        assertThat(dissolutions)
                .isEqualTo(Map.of(
                        CorporationId.of("holdco"),
                        LifeEvents.Dissolution.builder()
                                .day(LocalDate.parse("2027-01-01"))
                                .deceased(alex)
                                .build(),
                        CorporationId.of("opco"),
                        LifeEvents.Dissolution.builder()
                                .day(LocalDate.parse("2028-01-01"))
                                .deceased(sam)
                                .build()));
    }

    @Test
    void anEstateHoldingPartOfACorporationDirectlyHasItRedeemTheDayAfterTheYear() {
        var plan = plan(corporation("opco", "OpCo", holding("p2", 70), holding("p1", 30)));
        var events = aliveThenSam();

        assertThatNoException().isThrownBy(() -> EarlierEstates.refuseHoldingsInPart(plan, events, Year.of(2027)));
        assertThat(EarlierEstates.redemptions(plan, events, Year.of(2027)))
                .isEqualTo(Map.of(
                        CorporationId.of("opco"),
                        LifeEvents.Dissolution.builder()
                                .day(LocalDate.parse("2027-01-01"))
                                .deceased(PersonId.of("p1"))
                                .build()));
    }

    @Test
    void partHeldThroughACorporationTheEstateWindsUpStaysRefused() {
        var plan = plan(
                corporation("holdco", "HoldCo", holding("p1", 100)),
                corporation("opco", "OpCo", holding("holdco", 50), holding("p2", 50)));

        assertThatThrownBy(() -> EarlierEstates.refuseHoldingsInPart(plan, aliveThenSam(), Year.of(2027)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("corporations[1].shareholders[0].holderId"));
    }

    @Test
    void aRedeemingCorporationHoldingAnotherStaysRefused() {
        var plan = plan(
                corporation("opco", "OpCo", holding("p2", 70), holding("p1", 30)),
                corporation("subco", "SubCo", holding("opco", 100)));

        assertThatThrownBy(() -> EarlierEstates.refuseHoldingsInPart(plan, aliveThenSam(), Year.of(2027)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("corporations[1].shareholders[0].holderId"));
    }

    @Test
    void oneCorporationRedeemingTwoEarlierEstatesIsRefused() {
        var plan = IdResolution.resolve(Json.mapper()
                .readValue(
                        """
                        {"startDate": "2026-01-01", "people": [%s, %s, %s], "corporations": [%s]}""".formatted(
                                person("p1", "Alex", 60),
                                person("p2", "Sam", 61),
                                person("p3", "Jordan", 62),
                                corporation("opco", "OpCo", holding("p1", 30), holding("p2", 30), holding("p3", 40))),
                        ProjectionRequest.class));
        var events = LifeEvents.of(List.of(
                death(PersonId.of("p1"), "2026-12-31"),
                death(PersonId.of("p2"), "2027-12-31"),
                death(PersonId.of("p3"), "2028-12-31")));

        assertThatThrownBy(() -> EarlierEstates.refuseHoldingsInPart(plan, events, Year.of(2028)))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("corporations[0]"));
    }

    /** Alex dies at the end of 2026 with no spouse to inherit his shares, Sam at the end of 2027. */
    private static LifeEvents aliveThenSam() {
        return LifeEvents.of(List.of(death(PersonId.of("p1"), "2026-12-31"), death(PersonId.of("p2"), "2027-12-31")));
    }

    private static ProjectionRequest plan(String... corporations) {
        return IdResolution.resolve(Json.mapper()
                .readValue(
                        """
                        {"startDate": "2026-01-01", "people": [%s, %s], "corporations": [%s]}""".formatted(
                                person("p1", "Alex", 60), person("p2", "Sam", 61), String.join(", ", corporations)),
                        ProjectionRequest.class));
    }

    private static String corporation(String id, String name, String... holdings) {
        return """
                {"id": "%s", "name": "%s", "shareClasses": [{"id": "common", "_type": "COMMON"}],
                 "shareholders": [%s]}""".formatted(id, name, String.join(", ", holdings));
    }

    private static String holding(String holderId, int shares) {
        return """
                {"holderId": "%s", "holdings": [{"shareClassId": "common", "shares": %d}]}""".formatted(holderId, shares);
    }

    private static String person(String id, String name, int lifeExpectancy) {
        return """
                {"_type": "TAXPAYER", "id": "%s", "name": "%s", "birthDate": "1966-01-01",
                 "retirementDate": "2020-01-01", "lifeExpectancy": %d}""".formatted(id, name, lifeExpectancy);
    }

    private static LifeEvent death(PersonId person, String date) {
        return LifeEvent.Death.builder()
                .personId(person)
                .date(LocalDate.parse(date))
                .build();
    }
}
