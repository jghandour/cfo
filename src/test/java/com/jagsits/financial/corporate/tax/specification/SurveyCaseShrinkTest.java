package com.jagsits.financial.corporate.tax.specification;

import com.jagsits.financial.common.specification.RecordShrink;
import com.jagsits.financial.common.specification.RecordText;
import com.jagsits.financial.common.specification.corporate.CorporateTaxEngine;
import com.jagsits.financial.common.specification.corporate.CorporateTaxGroup;
import com.jagsits.financial.common.specification.corporate.CorporateTaxModel;
import com.jagsits.financial.common.specification.corporate.CorporateTaxRequests;
import java.nio.file.Files;
import java.nio.file.Path;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * A group the comparison's survey printed ({@code SURVEY <field>: ... IN <group>}), read back ({@link RecordText}) and
 * worked by hand, off unless asked: {@code -Dshrink.in=<file> -Dshrink.out=<file>} shrinks it (each record to null,
 * each list element dropped, each number to nil or its whole dollars, kept where the group stays valid, fitted, and the
 * comparison still finds a difference {@code -Dshrink.match} matches, by default the engine refusing the payout the model
 * fits); {@code -Dshow.in=<file>} prints every figure on
 * both sides, the payout moved by {@code -Dshow.off}.
 */
class SurveyCaseShrinkTest {

    /** Whether the group shrunk has a member winding up with another. */
    private static boolean memberWindUp;

    @Test
    void shrink() throws Exception {
        String in = System.getProperty("shrink.in");
        if (in == null) {
            return;
        }
        String text = Files.readString(Path.of(in)).strip();
        memberWindUp = RecordText.read(text, CorporateTaxGroup.class).windUpWith() != null;
        System.out.println("SHRINK start " + check(text));
        text = RecordShrink.shrunk(text, SurveyCaseShrinkTest::check);
        System.out.println("SHRINK end " + check(text));
        Files.writeString(Path.of(System.getProperty("shrink.out")), text);
    }

    @Test
    void show() throws Exception {
        String in = System.getProperty("show.in");
        if (in == null) {
            return;
        }
        var g = CorporateTaxRequests.fitted(
                RecordText.read(Files.readString(Path.of(in)).strip(), CorporateTaxGroup.class));
        java.math.BigDecimal off = new java.math.BigDecimal(System.getProperty("show.off", "0"));
        var c = g.members().getFirst();
        var w = c.windUp();
        var moved = w == null || off.signum() == 0
                ? g
                : g.toBuilder()
                        .members(java.util.List.of(c.toBuilder()
                                .windUp(w.toBuilder()
                                        .fundsDistributed(w.fundsDistributed().add(off))
                                        .build())
                                .build()))
                        .build();
        if (w != null) {
            System.out.println("SHOW fitted cash " + w.cash() + " payout " + w.fundsDistributed()
                    + " model undistributed at it " + CorporateTaxModel.undistributed(g.member(0)));
        }
        var returns = moved.file();
        var payments = moved.payments(returns);
        int m0 = Integer.getInteger("show.member", 0);
        var model = CorporateTaxComparisonTest.model(moved.member(m0), returns.get(m0), payments.get(m0));
        var engine = CorporateTaxEngine.compare(moved).get(m0);
        var keys = new java.util.TreeSet<>(model.keySet());
        keys.addAll(engine.keySet());
        for (String k : keys) {
            String m = model.get(k);
            String e = engine.get(k);
            System.out.println("SHOW " + (java.util.Objects.equals(m, e) ? "  " : "<>") + " " + k + " model " + m
                    + " engine " + e);
        }
    }

    /** The difference sought in a valid group, fitted; none otherwise. */
    private static @Nullable String check(String text) {
        try {
            var g = CorporateTaxRequests.fitted(RecordText.read(text, CorporateTaxGroup.class));
            // A member wind-up is kept (its holders name the other member), into a parent under s. 88(1) with its
            // distribution's day (CorporateTaxRequests.windingUpWith).
            var with = g.windUpWith();
            if ((memberWindUp && with == null)
                    || (with != null && with.holding().parent() && g.distribution() == null)) {
                return null;
            }
            for (int i = 0; i < g.members().size(); i++) {
                if (!CorporateTaxModel.refusals(g.member(i)).isEmpty()) {
                    return null;
                }
            }
            // A difference the comparison finds that matches.
            String want = System.getProperty(
                    "shrink.match",
                    ".*REFUSED: model answers, engine corporations\\[\\d+\\]\\.windUp\\.fundsDistributed.*");
            return CorporateTaxComparisonTest.differences(g).stream()
                    .filter(d -> d.matches(want))
                    .findFirst()
                    .orElse(null);
        } catch (RuntimeException | Error e) {
            return null;
        }
    }
}
