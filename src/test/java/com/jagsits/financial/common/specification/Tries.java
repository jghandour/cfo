package com.jagsits.financial.common.specification;

/**
 * How many cases a specification property draws (docs/testing.md, A calculator, complete, (13)). A calculator's one
 * comparison takes the build's tries (the pom's {@code specification.cases}: 100, the long run's 20,000); every other
 * property, a metamorphic one or the model against itself, declares {@code @Property(tries = Tries.NORMAL)}, in the long
 * run too.
 */
public final class Tries {

    /** The build's cases: the pom's {@code specification.cases}. */
    public static final int NORMAL = 100;

    private Tries() {}
}
