package com.jagsits.financial.common.specification.property;

import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.InvocationInterceptor;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.api.extension.ReflectiveInvocationContext;
import org.opentest4j.TestAbortedException;

/**
 * Runs a {@link Property}: JUnit's one call of the method becomes its tries, each on a case drawn from the parameters'
 * arbitraries.
 *
 * <p>The run has one seed, random unless given ({@link Property#seed}, or {@code -Dspecification.seed} for every
 * property run), and its {@code n}th try draws from the seed's {@code n}th split: a seed gives the same tries in the
 * same order whatever else ran before and however many tries are asked, so {@code -Dspecification.try=n} runs the
 * {@code n}th alone, the earlier splits taken without drawing. A try an {@link Assume} refuses is discarded.
 * The first try that throws anything else fails the property: its case is shrunk ({@link Source}: fewer and smaller
 * choices, while the property still fails) and reported with the seed. A property with a {@link PropertyHook} leaves
 * each try, and the run's outcome, to it.
 */
public final class PropertyRunner implements ParameterResolver, InvocationInterceptor {

    /** The tries of a property that sets none, without {@code -Dspecification.cases}. */
    private static final int DEFAULT_TRIES = 100;

    /** The most cases a shrink tries, and how long it may take. */
    private static final int SHRINK_TRIES = 2_000;

    private static final long SHRINK_NANOS = 10_000_000_000L;

    @Override
    public boolean supportsParameter(ParameterContext parameter, ExtensionContext context) {
        return parameter.isAnnotated(ForAll.class);
    }

    /** A stand-in JUnit's own call would get: that call is skipped, and each try is given its draws. */
    @Override
    public @Nullable Object resolveParameter(ParameterContext parameter, ExtensionContext context) {
        Class<?> type = parameter.getParameter().getType();
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        return type == long.class ? 0L : null;
    }

    @Override
    public void interceptTestMethod(
            Invocation<Void> invocation, ReflectiveInvocationContext<Method> invoked, ExtensionContext context)
            throws Throwable {
        invocation.skip();
        Method method = invoked.getExecutable();
        method.setAccessible(true);
        Object target = invoked.getTarget().orElseThrow();
        run(method, target);
    }

    /** {@code property}'s whole run on {@code target}: throws where it fails. */
    static void run(Method property, Object target) throws Throwable {
        new Run(property, target, arbitraries(property, target)).run();
    }

    private static List<Arbitrary<?>> arbitraries(Method property, Object target) throws ReflectiveOperationException {
        var arbitraries = new ArrayList<Arbitrary<?>>();
        for (Parameter parameter : property.getParameters()) {
            ForAll forAll = parameter.getAnnotation(ForAll.class);
            if (forAll == null) {
                throw new IllegalStateException(property + ": " + parameter + " isn't @ForAll");
            }
            arbitraries.add(forAll.value().isEmpty() ? any(parameter) : provided(forAll.value(), target));
        }
        return arbitraries;
    }

    private static Arbitrary<?> any(Parameter parameter) {
        Class<?> type = parameter.getType();
        if (type == boolean.class || type == Boolean.class) {
            return Arbitraries.of(false, true);
        }
        if (type.isEnum()) {
            return Arbitraries.of(type.getEnumConstants());
        }
        throw new IllegalStateException(parameter + " names no @Provide method, and is neither a boolean nor an enum");
    }

    private static Arbitrary<?> provided(String name, Object target) throws ReflectiveOperationException {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            for (Method method : c.getDeclaredMethods()) {
                if (method.getName().equals(name)
                        && method.isAnnotationPresent(Provide.class)
                        && method.getParameterCount() == 0) {
                    method.setAccessible(true);
                    return (Arbitrary<?>) method.invoke(Modifier.isStatic(method.getModifiers()) ? null : target);
                }
            }
        }
        throw new IllegalStateException(target.getClass().getName() + " has no @Provide method " + name + "()");
    }

    /** One property's run. */
    private static final class Run {

        private final Method method;
        private final Object target;
        private final List<Arbitrary<?>> arbitraries;
        private final Property property;
        private final int tries;
        private final long seed;

        /** The one try to run ({@code -Dspecification.try}), the earlier ones split off undrawn; 0 runs them all. */
        private final int only = Integer.getInteger("specification.try", 0);

        Run(Method method, Object target, List<Arbitrary<?>> arbitraries) {
            this.method = method;
            this.target = target;
            this.arbitraries = arbitraries;
            this.property = method.getAnnotation(Property.class);
            this.tries = property.tries() != Property.TRIES_NOT_SET
                    ? property.tries()
                    : Integer.getInteger("specification.cases", DEFAULT_TRIES);
            String given = property.seed().isBlank() ? System.getProperty("specification.seed") : property.seed();
            this.seed = given == null ? new SplittableRandom().nextLong() : Long.parseLong(given.strip());
        }

        void run() throws Throwable {
            @Nullable PropertyHook hook = hook();
            if (hook == null) {
                failingAtTheFirst();
            } else {
                through(hook);
            }
            if (Boolean.getBoolean("specification.seeds")) {
                System.out.printf("%s: %d tries, seed %d%n", name(), tries, seed);
            }
        }

        private void failingAtTheFirst() throws Throwable {
            var random = new SplittableRandom(seed);
            int checked = 0;
            for (int attempt = 1; attempt <= Math.max(tries, only); attempt++) {
                if (only > 0 && attempt != only) {
                    random.split();
                    continue;
                }
                Source source = Source.random(random.split(), property.edgeCases());
                Object[] arguments = drawn(source, attempt);
                try {
                    invoke(arguments);
                    checked++;
                } catch (TestAbortedException discarded) {
                    // An Assume: the try is neither passed nor failed.
                } catch (OutOfMemoryError e) {
                    throw e;
                } catch (Throwable failure) {
                    throw falsified(attempt, new Failing(source.choices(), arguments, failure));
                }
            }
            if (only > 0 && checked == 0) {
                throw discardedAlone();
            }
            if (only == 0 && (long) tries > (long) property.maxDiscardRatio() * checked) {
                throw new AssertionError(String.format(
                        "%s checked only %d of %d tries, the rest discarded: past maxDiscardRatio = %d (seed %d)",
                        name(), checked, tries, property.maxDiscardRatio(), seed));
            }
        }

        private void through(PropertyHook hook) {
            hook.begin(target.getClass(), method);
            var replayed = hook.replayed();
            var random = new SplittableRandom(seed);
            int attempts = replayed.isEmpty() ? Math.max(tries, only) : replayed.size();
            int run = 0;
            boolean discardedAlone = false;
            @Nullable Throwable stopped = null;
            try {
                for (int attempt = 1; attempt <= attempts; attempt++) {
                    if (only > 0 && replayed.isEmpty() && attempt != only) {
                        random.split();
                        continue;
                    }
                    List<Object> arguments = replayed.isEmpty()
                            ? Arrays.asList(drawn(Source.random(random.split(), property.edgeCases()), attempt))
                            : replayed.get(attempt - 1).arguments();
                    run = attempt;
                    try {
                        hook.attempt(attempt, arguments, () -> invokeUnchecked(arguments.toArray()));
                    } catch (TestAbortedException discarded) {
                        // An Assume: the try is neither passed nor failed.
                        discardedAlone = only > 0 && replayed.isEmpty();
                    }
                }
            } catch (RuntimeException | StackOverflowError e) {
                stopped = e;
            }
            hook.end(Long.toString(seed), run, stopped);
            if (discardedAlone) {
                throw discardedAlone();
            }
        }

        /** A single try an {@link Assume} discarded: neither passed nor failed, so not read as passing. */
        private AssertionError discardedAlone() {
            return new AssertionError(String.format(
                    "%s: try %d (seed %d) was discarded by an Assume, so it neither passed nor failed",
                    name(), only, seed));
        }

        private @Nullable PropertyHook hook() throws ReflectiveOperationException {
            for (Annotation annotation : method.getAnnotations()) {
                AroundProperty around = annotation.annotationType().getAnnotation(AroundProperty.class);
                if (around != null) {
                    var constructor = around.value().getDeclaredConstructor();
                    constructor.setAccessible(true);
                    return constructor.newInstance();
                }
            }
            return null;
        }

        private Object[] drawn(Source source, int attempt) {
            try {
                return draw(source);
            } catch (RuntimeException | StackOverflowError e) {
                throw new IllegalStateException(
                        String.format("%s: the draw of try %d failed (seed %d)", name(), attempt, seed), e);
            }
        }

        private Object[] draw(Source source) {
            var arguments = new Object[arbitraries.size()];
            for (int i = 0; i < arguments.length; i++) {
                arguments[i] = arbitraries.get(i).draw(source);
            }
            return arguments;
        }

        private void invoke(Object[] arguments) throws Throwable {
            try {
                method.invoke(target, arguments);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }

        private void invokeUnchecked(Object[] arguments) {
            try {
                invoke(arguments);
            } catch (RuntimeException | Error e) {
                throw e;
            } catch (Throwable e) {
                throw new IllegalStateException(e);
            }
        }

        private AssertionError falsified(int attempt, Failing original) {
            Failing shrunk = shrunk(original);
            var message = new StringBuilder(String.format(
                    "%s failed at try %d of %d (seed %d: @Property(seed = \"%d\") or -Dspecification.seed=%d draws the"
                            + " run again, with -Dspecification.try=%d this try alone)%n",
                    name(), attempt, tries, seed, seed, seed, attempt));
            if (!Arrays.equals(shrunk.choices, original.choices)) {
                message.append(String.format("  shrunk to: %s%n", Arrays.toString(shrunk.arguments)));
            }
            message.append(String.format("  drawn: %s%n", Arrays.toString(original.arguments)));
            message.append(shrunk.failure);
            return new AssertionError(message.toString(), shrunk.failure);
        }

        /** {@code failing} made of fewer and smaller choices, as far as the property still fails within the shrink's limits. */
        private Failing shrunk(Failing failing) {
            var shrink = new Shrink(failing);
            boolean moved = true;
            while (moved && shrink.goesOn()) {
                moved = false;
                // Runs of choices dropped: a list's elements, a branch's draws.
                for (int length = 8; length >= 1; length /= 2) {
                    for (int from = shrink.best.choices.length - length; from >= 0; from--) {
                        if (from + length <= shrink.best.choices.length) {
                            moved |= shrink.tries(without(shrink.best.choices, from, length));
                        }
                    }
                }
                // Each choice as small as it still fails: nil, else by halves.
                for (int at = 0; at < shrink.best.choices.length; at++) {
                    long low = 0;
                    while (at < shrink.best.choices.length && low < shrink.best.choices[at] && shrink.goesOn()) {
                        long high = shrink.best.choices[at];
                        long middle = low + (high - low) / 2;
                        long[] candidate = shrink.best.choices.clone();
                        candidate[at] = middle;
                        if (shrink.tries(candidate)) {
                            moved = true;
                        } else {
                            low = middle + 1;
                        }
                    }
                    // One less with the choice after it at its most: a number a size down, next to this one.
                    if (at + 1 < shrink.best.choices.length && shrink.best.choices[at] > 0) {
                        long[] candidate = shrink.best.choices.clone();
                        candidate[at]--;
                        candidate[at + 1] = Long.MAX_VALUE;
                        moved |= shrink.tries(candidate);
                    }
                }
            }
            return shrink.best;
        }

        private static long[] without(long[] choices, int from, int length) {
            long[] fewer = new long[choices.length - length];
            System.arraycopy(choices, 0, fewer, 0, from);
            System.arraycopy(choices, from + length, fewer, from, fewer.length - from);
            return fewer;
        }

        private String name() {
            return target.getClass().getSimpleName() + "." + method.getName();
        }

        /** A failing case: the choices it was drawn from, its arguments and what the property threw on them. */
        private static final class Failing {

            final long[] choices;
            final Object[] arguments;
            final Throwable failure;

            Failing(long[] choices, Object[] arguments, Throwable failure) {
                this.choices = choices;
                this.arguments = arguments;
                this.failure = failure;
            }
        }

        /** A shrink under way: the simplest failing case so far, and what it has left to spend. */
        private final class Shrink {

            Failing best;
            private int triesLeft = SHRINK_TRIES;
            private final long deadline = System.nanoTime() + SHRINK_NANOS;

            Shrink(Failing best) {
                this.best = best;
            }

            boolean goesOn() {
                return triesLeft > 0 && System.nanoTime() < deadline;
            }

            /** Whether the case of {@code choices} fails too and is simpler than the best: it's then the best. */
            boolean tries(long[] choices) {
                if (!goesOn()) {
                    return false;
                }
                triesLeft--;
                Source source = Source.replaying(choices, property.edgeCases());
                Object[] arguments;
                try {
                    arguments = draw(source);
                } catch (RuntimeException | StackOverflowError e) {
                    return false;
                }
                // The choices as the draw read them: none past its last, each within its bound.
                long[] read = source.choices();
                if (!simpler(read, best.choices)) {
                    return false;
                }
                try {
                    invoke(arguments);
                    return false;
                } catch (TestAbortedException discarded) {
                    return false;
                } catch (OutOfMemoryError e) {
                    throw e;
                } catch (Throwable failure) {
                    best = new Failing(read, arguments, failure);
                    return true;
                }
            }

            private static boolean simpler(long[] choices, long[] than) {
                if (choices.length != than.length) {
                    return choices.length < than.length;
                }
                for (int i = 0; i < choices.length; i++) {
                    if (choices[i] != than[i]) {
                        return choices[i] < than[i];
                    }
                }
                return false;
            }
        }
    }
}
