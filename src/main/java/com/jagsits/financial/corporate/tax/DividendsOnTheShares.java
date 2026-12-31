package com.jagsits.financial.corporate.tax;

import static java.lang.annotation.ElementType.TYPE;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import com.jagsits.financial.common.affiliation.Shareholdings;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.id.CorporationId;
import com.jagsits.financial.common.id.ShareClassId;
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
import java.time.Year;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The dividends received on a wind-up's shares before it (s. 112(3), (3.01)): each received on or before the winding-up
 * (the payer's tax year end) and not before its holding's ownedSince (a subsidiary's holdings' each); its payerShareholdings the payer's, holding at
 * least the holder's shares of each class it held then (those of its holdings acquired on or before the dividend).
 */
@Documented
@Constraint(validatedBy = DividendsOnTheShares.Validator.class)
@Target(TYPE)
@Retention(RUNTIME)
@interface DividendsOnTheShares {

    String message() default "must be received on the shares before the winding-up";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<DividendsOnTheShares, CorporateTaxRequest> {

        /** A holding's shares of a class, from when it was last acquired. */
        @Builder(toBuilder = true)
        private record Held(
                ShareClassId shareClass,
                BigDecimal shares,
                @Nullable LocalDate ownedSince) {}

        @Override
        @SuppressWarnings("ConstantValue")
        public boolean isValid(CorporateTaxRequest request, ConstraintValidatorContext context) {
            if (request == null
                    || request.getCorporations() == null
                    || request.findYear().isEmpty()) {
                return true;
            }
            context.disableDefaultConstraintViolation();
            var violations = new Violations(context);
            check(request, violations);
            return violations.none();
        }

        @SuppressWarnings("ConstantValue")
        static void check(CorporateTaxRequest request, Violations violations) {
            if (request.getCorporations() == null || request.findYear().isEmpty()) {
                return;
            }
            Year year = request.findYear().get();
            var corporations = request.getCorporations();
            Map<CorporationId, CorporateTaxYear> byId = new HashMap<>();
            corporations.stream()
                    .filter(c -> c != null && c.getId() != null)
                    .forEach(c -> byId.putIfAbsent(c.getId(), c));
            for (int i = 0; i < corporations.size(); i++) {
                var c = corporations.get(i);
                if (c == null || c.getId() == null || c.findWindUp().isEmpty()) {
                    continue;
                }
                var windUp = c.getWindUp();
                LocalDate windingUp = c.taxYearEndIn(year);
                var shareholders =
                        Objects.requireNonNullElse(windUp.getShareholders(), List.<WindUpYear.Shareholder>of());
                for (int j = 0; j < shareholders.size(); j++) {
                    var h = shareholders.get(j);
                    if (h == null || h.getCorporationId() == null || h.getHoldings() == null) {
                        continue;
                    }
                    var held = held(h.getHoldings());
                    var checker = new HoldingDividends(violations, c.getId(), h.getCorporationId(), held, windingUp);
                    for (int k = 0; k < h.getHoldings().size(); k++) {
                        var holding = h.getHoldings().get(k);
                        if (holding == null || holding.getDividends() == null) {
                            continue;
                        }
                        checker.check(
                                holding.getDividends(),
                                holding.findOwnedSince().orElse(null),
                                "corporations",
                                i,
                                "windUp",
                                "shareholders",
                                j,
                                "holdings",
                                k);
                    }
                }
                var subsidiaries = Objects.requireNonNullElse(windUp.getSubsidiaries(), List.<Subsidiary>of());
                for (int j = 0; j < subsidiaries.size(); j++) {
                    var s = subsidiaries.get(j);
                    if (s == null || s.getCorporationId() == null || s.getHoldings() == null) {
                        continue;
                    }
                    var payer = byId.get(s.getCorporationId());
                    if (payer == null || payer.findWindUp().isEmpty()) {
                        continue;
                    }
                    var held = subsidiaryHeld(c.getId(), s.getHoldings(), payer.getWindUp());
                    var checker = new HoldingDividends(
                            violations, s.getCorporationId(), c.getId(), held, payer.taxYearEndIn(year));
                    for (int k = 0; k < s.getHoldings().size(); k++) {
                        var holding = s.getHoldings().get(k);
                        if (holding == null || holding.getDividends() == null) {
                            continue;
                        }
                        checker.check(
                                holding.getDividends(),
                                holding.findOwnedSince().orElse(null),
                                "corporations",
                                i,
                                "windUp",
                                "subsidiaries",
                                j,
                                "holdings",
                                k);
                    }
                }
            }
        }

        /**
         * What a parent held of the subsidiary's shares, as the subsidiary's own wind-up gives its entry: held by then
         * once all its holdings of them were acquired (the latest ownedSince; one not given, none established).
         */
        @SuppressWarnings("ConstantValue")
        private static List<Held> subsidiaryHeld(
                CorporationId parent, List<Subsidiary.Holding> holdings, WindUpYear payer) {
            LocalDate latest = null;
            for (var holding : holdings) {
                var since = holding == null ? null : holding.findOwnedSince().orElse(null);
                if (since == null) {
                    return List.of();
                }
                latest = latest == null || since.isAfter(latest) ? since : latest;
            }
            var own = payer.getShareholders();
            if (latest == null || own == null) {
                return List.of();
            }
            LocalDate since = latest;
            return own.stream()
                    .filter(x -> x != null && parent.equals(x.getCorporationId()) && x.getHoldings() != null)
                    .flatMap(x -> held(x.getHoldings()).stream())
                    .map(x -> x.toBuilder().ownedSince(since).build())
                    .toList();
        }

        @SuppressWarnings("ConstantValue")
        private static List<Held> held(List<WindUpYear.Holding> holdings) {
            var held = new ArrayList<Held>();
            for (var holding : holdings) {
                if (holding != null && holding.getShareClassId() != null && holding.getShares() != null) {
                    held.add(Held.builder()
                            .shareClass(holding.getShareClassId())
                            .shares(holding.getShares())
                            .ownedSince(holding.findOwnedSince().orElse(null))
                            .build());
                }
            }
            return held;
        }

        @RequiredArgsConstructor
        private static final class HoldingDividends {
            private final Violations violations;
            private final CorporationId payer;
            private final CorporationId holder;
            private final List<Held> held;
            private final LocalDate windingUp;

            /**
             * Each dividend received after the winding-up, or before {@code ownedSince}, is refused; so is a
             * payerShareholdings of another corporation than {@code payer}, or one giving the holder fewer shares of a
             * class than it then held.
             */
            @Statute(act = Act.INCOME_TAX_ACT, section = "112(3)", name = "Loss on share that is capital property")
            @SuppressWarnings("ConstantValue")
            void check(List<DividendOnShares> dividends, @Nullable LocalDate ownedSince, Object... at) {
                for (int m = 0; m < dividends.size(); m++) {
                    var dividend = dividends.get(m);
                    if (dividend == null || dividend.getDate() == null) {
                        continue;
                    }
                    LocalDate date = dividend.getDate();
                    if (date.isAfter(windingUp)) {
                        violations
                                .parameter("windingUp", windingUp)
                                .at(
                                        "must be on or before the winding-up ({windingUp}): received on the shares"
                                                + " before their disposition (s. 112(3))",
                                        path(at, "dividends", m, "date"));
                    } else if (ownedSince != null && date.isBefore(ownedSince)) {
                        violations.at(
                                "must be on or after ownedSince: received on the shares owned since then (s."
                                        + " 112(3.01))",
                                path(at, "dividends", m, "date"));
                    }
                    var shares = dividend.findPayerShareholdings();
                    if (shares.isEmpty() || shares.get().getCorporationId() == null) {
                        continue;
                    }
                    if (!shares.get().getCorporationId().equals(payer)) {
                        violations
                                .parameter("payer", payer.value())
                                .at(
                                        "must be the shareholdings of the corporation paying it ({payer})",
                                        path(at, "dividends", m, "payerShareholdings", "corporationId"));
                    } else if (holdsFewer(shares.get(), holder, held, date)) {
                        violations.at(
                                "must give the holder at least the shares it held then: those of its holdings owned"
                                        + " since on or before the dividend",
                                path(at, "dividends", m, "payerShareholdings"));
                    }
                }
            }
        }

        @SuppressWarnings("ConstantValue")
        private static boolean holdsFewer(Shareholdings payer, CorporationId holder, List<Held> held, LocalDate date) {
            var then = new HashMap<ShareClassId, BigDecimal>();
            held.stream()
                    .filter(x -> x.ownedSince() != null && !x.ownedSince().isAfter(date))
                    .forEach(x -> then.merge(x.shareClass(), x.shares(), BigDecimal::add));
            if (then.isEmpty() || payer.getShareholders() == null) {
                return false;
            }
            var given = new HashMap<ShareClassId, BigDecimal>();
            payer.getShareholders().stream()
                    .filter(x -> x != null
                            && x.getHolderId() != null
                            && x.getShareClassId() != null
                            && x.getShares() != null
                            && x.getHolderId().value().equals(holder.value()))
                    .forEach(x -> given.merge(x.getShareClassId(), x.getShares(), BigDecimal::add));
            return then.entrySet().stream()
                    .anyMatch(
                            e -> given.getOrDefault(e.getKey(), BigDecimal.ZERO).compareTo(e.getValue()) < 0);
        }

        private static Object[] path(Object[] at, Object... rest) {
            var path = new Object[at.length + rest.length];
            System.arraycopy(at, 0, path, 0, at.length);
            System.arraycopy(rest, 0, path, at.length, rest.length);
            return path;
        }
    }
}
