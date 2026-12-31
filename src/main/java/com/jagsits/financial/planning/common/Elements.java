package com.jagsits.financial.planning.common;

/**
 * The plan's first validation group: a list's null entries, reported before any other constraint, so a validator
 * reading a list finds no null in it. {@code PlanNormalizer.validate} validates it over the whole plan first, nested
 * lists included (a group sequence reaches only the request's own constraints, not those of the beans it cascades
 * into); {@code ProjectionRequest}'s group sequence has it first for a plain validation. Here, where the model's lists
 * can name it.
 */
public interface Elements {}
