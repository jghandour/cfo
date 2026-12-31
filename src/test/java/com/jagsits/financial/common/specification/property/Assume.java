package com.jagsits.financial.common.specification.property;

import org.opentest4j.TestAbortedException;

/** What a property takes for granted of its draws: a try that doesn't hold it is discarded, neither passed nor failed. */
public final class Assume {

    private Assume() {}

    public static void that(boolean holds) {
        if (!holds) {
            throw new TestAbortedException("the try's draws aren't what the property assumes");
        }
    }
}
