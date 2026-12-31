package com.jagsits.financial.common;

import java.util.ArrayList;
import java.util.List;

/**
 * The years before a loss goes back to (ITA s. 111(1)(a), (b)): one rule for every taxpayer, a person's and a
 * corporation's alike.
 */
public final class CarryBackWindow {

    public static final int YEARS = 3;

    /** The warning's code where a request asks to carry back more than the year's loss. */
    public static final String PAST_THE_LOSS = "LOSS_CARRYBACK_PAST_THE_LOSS";

    private CarryBackWindow() {}

    /**
     * What's granted of a request to carry a year's {@code loss} back, a line a year from the first previous year's:
     * the form and s. 111(1) cap only their total at the loss (T1A's "cannot be more than amount L", Schedule 4's
     * carry-back), and where the lines ask for more the cut falls on the last of them, each granted no more than what
     * those before it leave (a convention: which years is the taxpayer's choice, "in that order" the engine's).
     */
    public static List<Money> granted(List<Money> requests, Money loss) {
        var granted = new ArrayList<Money>();
        Money left = loss;
        for (Money request : requests) {
            Money amount = request.min(left).atLeastZero();
            granted.add(amount);
            left = left.minus(amount);
        }
        return granted;
    }

    /** The warning's text: {@code form} names what asks ("The T1A", "Schedule 4"), {@code kind} the loss it asks past. */
    public static String pastTheLossMessage(String form, String kind) {
        return "The " + form + " asks to carry back more than the year's " + kind
                + ": the lines are granted in order, the first previous year's first, up to the loss.";
    }
}
