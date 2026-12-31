package com.jagsits.financial.personal.tax;

import static java.util.Objects.requireNonNull;

import java.io.Serial;

/**
 * An election the pure path found the request leaves out as it filed: a return's own (its losses, gifts, foreign tax
 * credit or provincial claim), or a claim of the household's that more than one way leaves open. Which it needs is only
 * known filing (a pool, a gift or a second option there), so {@link PersonalTaxCalculator#notGiven} can't name it up
 * front; a calculator filing a request it was given on the pure path refuses it, naming {@link #formLine}.
 */
public final class ElectionNotGiven extends IllegalArgumentException {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String formLine;

    ElectionNotGiven(String formLine) {
        super("Elections not given: " + formLine);
        this.formLine = requireNonNull(formLine);
    }

    /** The election's form line, as {@link PersonalTaxCalculator#notGiven} names the household's. */
    public String formLine() {
        return formLine;
    }
}
