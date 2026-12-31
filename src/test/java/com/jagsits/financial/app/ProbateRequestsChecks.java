package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.PassesBy;
import com.jagsits.financial.common.Subdivision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.estate.ProbateCalculator;
import com.jagsits.financial.estate.ProbateCalculator.Probate;
import com.jagsits.financial.estate.ProbateCalculator.ProbateRequest;
import com.jagsits.financial.planning.projection.ProjectionEngine.FromPlanRequest;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Optional;
import org.assertj.core.api.WithAssertions;
import org.jspecify.annotations.NullMarked;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The projection's own probate requests (Estates.probate, what it asks the calculator at each death) are the plan's
 * estate, as the Estate Information Return lists it: each account the deceased held, by its name, as its kind (a
 * chequing or savings account a bank account, a loan to or from a corporation other property, any other an
 * investment), each property real estate where the plan has it situated, and only private-company shares and what is owed to the estate as other
 * assets without a name; and the death's estate is one of them: what the plan's accounts and properties in it come to
 * under each will and outside the estate (with shares, outside it only), and its probate the tax.
 */
final class ProbateRequestsChecks implements WithAssertions {

    record Asked(ProbateRequest request, Probate probate) {}

    @Autowired
    ProbateCalculator calculator;

    final JsonMapper json = Json.mapper();

    @NullMarked
    @TestConfiguration(proxyBeanMethods = false)
    static class Recording {

        @Bean
        static BeanPostProcessor recordingProbate() {
            return new BeanPostProcessor() {
                @Override
                public Object postProcessAfterInitialization(Object bean, String name) {
                    if (!(bean instanceof ProbateCalculator)) {
                        return bean;
                    }
                    return Proxy.newProxyInstance(
                            bean.getClass().getClassLoader(),
                            new Class<?>[] {ProbateCalculator.class},
                            (_, m, args) -> {
                                try {
                                    var result = m.invoke(bean, args);
                                    if (m.getName().equals("calculate")) {
                                        RecordedCalls.add(new Asked((ProbateRequest) args[0], (Probate) result));
                                    }
                                    return result;
                                } catch (InvocationTargetException e) {
                                    throw e.getCause();
                                }
                            });
                }
            };
        }
    }

    void theProjectionAsksThePlansEstateByKind(PlanCase plan) {
        var request = plan.request();
        var accounts = new HashMap<String, ProbateRequest.Asset.Type>();
        request.getAccounts()
                .forEach(a -> accounts.put(
                        a.displayName(),
                        switch (a.getType()) {
                            case SAVINGS, CHEQUING -> ProbateRequest.Asset.Type.BANK_ACCOUNT;
                            case SHAREHOLDER_LOAN, DUE_FROM_SHAREHOLDER -> ProbateRequest.Asset.Type.OTHER;
                            default -> ProbateRequest.Asset.Type.INVESTMENT;
                        }));
        var properties = new HashMap<String, Optional<Subdivision>>();
        request.getProperties()
                .forEach(p -> properties.put(p.displayName(), Optional.ofNullable(p.getProvinceOrState())));
        var projected = plan.projectionTree();
        var differences = new ArrayList<String>();
        var recorded = plan.recorded(Asked.class);
        for (var asked : recorded) {
            for (var asset : asked.request().getAssets()) {
                var name = asset.getName();
                var kind = asset.getType();
                if (name == null) {
                    if (kind != ProbateRequest.Asset.Type.OTHER) {
                        differences.add("an unnamed " + kind);
                    }
                } else if (kind == ProbateRequest.Asset.Type.REAL_ESTATE) {
                    var place = ((ProbateRequest.RealEstate) asset).findProvinceOrState();
                    if (!properties.containsKey(name)) {
                        differences.add("real estate " + name + " isn't a property of the plan");
                    } else if (!properties.get(name).equals(place)) {
                        differences.add(name + " situated in " + place + ", the plan's " + properties.get(name));
                    }
                } else if (accounts.get(name) != kind) {
                    differences.add(name + " a " + kind + ", the plan's " + accounts.get(name));
                }
            }
        }
        for (JsonNode estate : projected.path("summary").path("estates")) {
            var e = estate.path("nominal");
            // The shares are probated at their value, under either will, the estate's figures with what reaches the
            // heirs: with shares, only what passes outside the estate is compared.
            Money shares = money(e, "shares");
            boolean found = recorded.stream()
                    .anyMatch(asked -> (shares.isPositive()
                                    || (near(named(asked, PassesBy.PRIMARY_WILL), money(e, "primaryWill"))
                                            && near(named(asked, PassesBy.SECONDARY_WILL), money(e, "secondaryWill"))))
                            && near(named(asked, PassesBy.OUTSIDE_ESTATE), money(e, "outsideEstate"))
                            && near(asked.probate().tax(), money(e.path("probate"), "tax")));
            if (!found) {
                differences.add(e.path("personId").asString() + "'s estate isn't among the requests: " + e);
            }
        }
        assertThat(differences).isEmpty();
    }

    /**
     * The pages' request from a plan (ProbateRequests.pageRequest) dates the grant as the projection does at
     * the person's death: its tax paid and its return due on the projection's estate's days.
     */
    void thePagesRequestDatesTheGrantAsTheProjection(PlanCase plan) {
        var projected = plan.projectionTree();
        var differences = new ArrayList<String>();
        for (JsonNode estate : projected.path("summary").path("estates")) {
            var e = estate.path("nominal");
            var personId = e.path("personId").asString();
            var asked = requireNonNull(plan.calculatorRequests(FromPlanRequest.Subject.OfPerson.builder()
                            .personId(PersonId.of(personId))
                            .build())
                    .probate());
            var probate = calculator.calculate(asked);
            String paid = String.valueOf(probate.deposited());
            String returnDue = probate.provincial()
                    .findReturnDue()
                    .map(d -> d.dueDate() + " " + d.paymentDate())
                    .orElse("");
            var projectedReturn = e.path("probate").path("provincial").path("returnDue");
            String projectedDue = projectedReturn.isMissingNode() || projectedReturn.isNull()
                    ? ""
                    : projectedReturn.path("dueDate").asString() + " "
                            + projectedReturn.path("paymentDate").asString();
            if (!paid.equals(e.path("probate").path("deposited").asString()) || !returnDue.equals(projectedDue)) {
                differences.add(personId + ": the pages' request paid " + paid + ", return due " + returnDue
                        + "; the projection's " + e.path("probate").path("deposited") + ", " + projectedReturn);
            }
        }
        assertThat(differences).isEmpty();
    }

    /** What the plan's accounts and properties asked add up to, passing that way. */
    private static Money named(Asked asked, PassesBy by) {
        return asked.request().getAssets().stream()
                .filter(a -> a.getName() != null && a.getPassesBy() == by)
                .map(ProbateRequest.Asset::valueOwned)
                .reduce(Money.ZERO, Money::plus);
    }

    /** The response writes amounts to the cent; each of the three parts is rounded on its own. */
    private static boolean near(Money asked, Money projected) {
        return asked.minus(projected).abs().compareTo(Money.of("0.02")) < 0;
    }

    private static Money money(JsonNode node, String field) {
        return Money.of(node.path(field).decimalValue());
    }
}
