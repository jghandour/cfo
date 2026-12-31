/**
 * The engine's solvers: each takes a step limit and reports how it ended ({@link Convergence}); a solver that runs out
 * of steps returns its last answer and how far from settled it was, never throws.
 */
@NullMarked
package com.jagsits.financial.common.solver;

import org.jspecify.annotations.NullMarked;
