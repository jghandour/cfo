package com.jagsits.financial.common.testing;

import com.jagsits.financial.common.form.Precision;
import java.math.BigDecimal;
import tools.jackson.databind.JsonNode;

/**
 * What every calculator's published examples test shares (docs/testing.md, A calculator, complete, 4). Each file is a
 * source's example, or a table's rows as cases: the source's words ({@code quote}), the request they're typed into and
 * the figures expected at paths of the response. Each figure's {@code quoted} text (or {@code as}) must be in the
 * quote, so a figure is the source's; {@code reads} says how it stands for the words where the two aren't written
 * alike. A response leaves out an amount that rounds to nothing, so a missing figure is nil. Where the source rounds
 * where the law doesn't, the case keeps the source's figure with {@code sourceRounds} beside it (the engine's figure,
 * how the source rounds and the provision quoted), held so the test fails when either moves or they differ by more than
 * {@link #roundingLimit}; {@code sourceMethod} is the same for a method the law doesn't prescribe, with no
 * bound on the gap, and {@code sourceDeparts} for a figure the source gives against the Act's words beyond rounding.
 * A case marked {@code pending} (what the request can't express yet, or a defect on docs/roadmap.md)
 * is skipped with its reason and fails once it passes, so the mark goes with the fix; {@code otherYear} holds another
 * year's figures, so only its quote is checked. The files are the government's and no update switch rewrites them.
 */
public final class PublishedExamples {

    /**
     * The most a source's figure may differ from the engine's where the example documents that the source rounds where
     * the law doesn't (the owner, 2026-11-01: "It should presumably never be more than a few cents"): more is a real
     * disagreement, not rounding.
     */
    public static final BigDecimal SOURCE_ROUNDING_LIMIT = new BigDecimal("0.05");

    /**
     * The mark of a figure the source works by a method the law doesn't prescribe (T4127's formulas for the federal
     * withholding, which Income Tax Regulations s. 102 sets): the source's figure kept, the law's (the engine's) beside
     * it with the method and the provision quoted, the gap not bounded, since it isn't rounding.
     */
    public static final String SOURCE_METHOD = "sourceMethod";

    /**
     * The mark of a figure the source gives against the Act's words, beyond rounding (T7B-CORP's short year paying two
     * quarterly instalments where s. 157(1.1)(a) adds one for the shorter period left): the source's figure kept as
     * published, the law's (the engine's) beside it with how the source departs and the provision quoted, asserted
     * exactly, no tolerance.
     */
    public static final String SOURCE_DEPARTS = "sourceDeparts";

    /**
     * How far a {@code sourceRounds} figure may be from the source's: {@link #SOURCE_ROUNDING_LIMIT}, or, where the form
     * has the line written in whole dollars and the source works it to the cent ({@code "precision": "DOLLARS"}), five
     * of the line's least amounts: the source rounds, not the model, so it may differ by that much.
     */
    public static BigDecimal roundingLimit(JsonNode rounds) {
        if (!rounds.has("precision")) {
            return SOURCE_ROUNDING_LIMIT;
        }
        var increment = Precision.valueOf(rounds.get("precision").asString()).getIncrement();
        return increment == null ? SOURCE_ROUNDING_LIMIT : increment.amount().multiply(BigDecimal.valueOf(5));
    }

    private PublishedExamples() {}
}
