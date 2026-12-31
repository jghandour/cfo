package com.jagsits.financial.common.specification;

import com.jagsits.financial.common.specification.property.PropertyHook;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.opentest4j.TestAbortedException;

/**
 * A model comparison's differences, collected over the whole run (docs/testing.md, Reference models: the comparison). A
 * comparison property ({@link CollectsDifferences}) gives each try's differences to {@link #of} (each
 * {@code "<field>: <detail>"}, as the suites write them) or runs an assertion-style part through {@link #check};
 * whatever the try throws besides is recorded too. A differing try passes; the property fails once, at its end, with
 * the tries grouped by cause: the first
 * difference's field (a refusal by the fields each side refused), or where the engine or the model failed. The report
 * gives each group's count and its smallest cases (by their text's length), each written to
 * {@code target/comparison/<Class>.<property>/} as a replay file ({@link RecordText} reads it back), and the run's
 * seed. Outside a collecting run (a {@code @Test}) a difference fails at once.
 */
public final class Differences {

    /** Where each property's findings, report and cases go, a directory each, emptied as its run starts. */
    static final Path ROOT = Path.of("target", "comparison");

    private static final int GROUPS_SHOWN = 12;
    private static final int CASES_SHOWN = 3;
    private static final int LINES_SHOWN = 4;
    private static final int LINE_LENGTH = 240;
    private static final int KEY_LENGTH = 160;
    /** Past this many causes, the rest are one group: a key that varies case by case still gives a report. */
    private static final int GROUPS_KEPT = 500;

    private static final String OTHERS = "(causes past the first " + GROUPS_KEPT + ")";
    private static final Pattern INDEX = Pattern.compile("\\[\\d+]");
    private static final Pattern NUMBER = Pattern.compile("-?\\d+");

    private static final ThreadLocal<@Nullable List<Found>> TRY = new ThreadLocal<>();

    private Differences() {}

    /** The comparison's differences for this try: recorded in a collecting run, else a failure if there are any. */
    public static void of(List<String> differences) {
        var found = TRY.get();
        if (found == null) {
            if (!differences.isEmpty()) {
                throw new AssertionError("differences from the model:\n  " + String.join("\n  ", differences));
            }
            return;
        }
        for (String difference : differences) {
            found.add(new Found(null, difference));
        }
    }

    /**
     * A part of the comparison that asserts ({@code label}: what it compares), run whatever the parts before it found:
     * its failure recorded as a difference at {@code label}. Outside a collecting run it simply runs.
     */
    public static void check(String label, Runnable comparison) {
        var found = TRY.get();
        if (found == null) {
            comparison.run();
            return;
        }
        try {
            comparison.run();
        } catch (TestAbortedException e) {
            throw e; // an Assume: the try is invalid, not a difference
        } catch (AssertionError e) {
            found.add(new Found("differs at " + label, label + ": " + lines(e.getMessage())));
        } catch (RuntimeException | StackOverflowError e) {
            found.add(failure(label + ": ", e));
        }
    }

    /** One difference and the cause it's grouped by; null where it's {@link #keyOf} its text, worked only if first. */
    record Found(@Nullable String key, String text) {
        String cause() {
            return key != null ? key : keyOf(text);
        }
    }

    /**
     * A differing try: where it came from (its try, or the replayed file), its case's text, its first
     * {@link #LINES_SHOWN} differences and how many it had.
     */
    record Case(String origin, String text, List<String> differences, int count) {}

    /**
     * A difference {@code "<field>: <detail>"} by its field, its indices dropped; a refusal by the whole line, its
     * indices dropped and its numbers masked, so it names the fields each side refused.
     */
    static String keyOf(String difference) {
        int colon = difference.indexOf(": ");
        String field = colon < 0 ? difference : difference.substring(0, colon);
        if (field.toLowerCase(Locale.ROOT).contains("refus")) {
            String masked =
                    NUMBER.matcher(INDEX.matcher(difference).replaceAll("[]")).replaceAll("#");
            return "refusals differ: " + shortened(masked, KEY_LENGTH);
        }
        return "differs at " + shortened(INDEX.matcher(field).replaceAll("[]"), KEY_LENGTH);
    }

    /** An exception, by its type and the deepest frame of ours it passed: the engine's, or the model's. */
    static Found failure(String prefix, Throwable thrown) {
        @Nullable
        StackTraceElement frame = Arrays.stream(thrown.getStackTrace())
                .filter(f -> f.getClassName().startsWith("com.jagsits.")
                        && !f.getClassName().startsWith(Differences.class.getName()))
                .findFirst()
                .orElse(null);
        String where = frame == null ? "" : " at " + simpleName(frame.getClassName()) + "." + frame.getMethodName();
        String side = frame == null || enginesSide(frame.getClassName()) ? "the engine failed" : "the model failed";
        return new Found(
                prefix + side + ": " + thrown.getClass().getSimpleName() + where, prefix + lines(thrown.toString()));
    }

    /** An assertion the property made outside {@link #of} and {@link #check}: by its first line, numbers masked. */
    static Found asserted(AssertionError e) {
        String first = lines(e.getMessage()).lines().findFirst().orElse("");
        String key = NUMBER.matcher(shortened(first, KEY_LENGTH)).replaceAll("#");
        return new Found("asserts: " + key, lines(e.getMessage()));
    }

    /** The engine's code, or a specification's {@code *Engine} adapter to it; else the model's. */
    private static boolean enginesSide(String className) {
        return !className.contains(".specification.")
                || simpleName(className).split("\\$", -1)[0].endsWith("Engine");
    }

    /** The class's name without its package, a nested class's with its outer's ({@code Outer$Inner}). */
    private static String simpleName(String className) {
        return className.substring(className.lastIndexOf('.') + 1);
    }

    /** A message's non-blank lines, each shortened, at most {@link #LINES_SHOWN} but in a replay (every one). */
    private static String lines(@Nullable String message) {
        if (message == null) {
            return "(no message)";
        }
        var lines = message.strip().lines().filter(l -> !l.isBlank()).toList();
        int limit = System.getProperty("specification.replay") == null ? LINES_SHOWN : lines.size();
        var shown = lines.stream()
                .limit(limit)
                .map(l -> shortened(l.strip(), lineLength()))
                .toList();
        return String.join(" | ", shown) + (lines.size() > limit ? " | ..." : "");
    }

    private static String shortened(String text, long length) {
        return text.length() <= length ? text : text.substring(0, (int) length) + "...";
    }

    /** A line's length in a report; a replay of saved cases shows each difference whole, to be read. */
    private static int lineLength() {
        return System.getProperty("specification.replay") == null ? LINE_LENGTH : Integer.MAX_VALUE / 4;
    }

    /** The hook {@link CollectsDifferences} adds: one {@link Run} a property, each try's differences into it. */
    public static final class Collecting implements PropertyHook {

        private @Nullable Run run;
        private List<Replayed> replay = List.of();

        @Override
        public void begin(Class<?> container, Method property) {
            String name = container.getSimpleName() + "." + property.getName();
            replay = replayed(name, property);
            run = new Run(name, !replay.isEmpty());
        }

        @Override
        public List<Replayed> replayed() {
            return replay;
        }

        @Override
        public void attempt(int attempt, List<Object> arguments, Runnable body) {
            var found = new ArrayList<Found>();
            TRY.set(found);
            @Nullable TestAbortedException discarded = null;
            try {
                body.run();
            } catch (TestAbortedException e) {
                discarded = e;
            } catch (AssertionError e) {
                found.add(asserted(e));
            } catch (RuntimeException | StackOverflowError e) {
                found.add(failure("", e));
            } finally {
                TRY.remove();
            }
            // Differences found before an Assume made the try invalid are still differences.
            if (!found.isEmpty()) {
                String origin = replay.isEmpty()
                        ? "try " + attempt
                        : replay.get(attempt - 1).origin();
                running().record(origin, arguments, found);
            } else if (discarded != null) {
                throw discarded;
            }
        }

        @Override
        public void end(String seed, int tries, @Nullable Throwable stopped) {
            var ended = running();
            ended.close();
            if (ended.differing > 0) {
                var failure = new AssertionError(ended.report(
                        stopped == null ? seed : seed + "; the run stopped, see the suppressed error", tries));
                if (stopped != null) {
                    failure.addSuppressed(stopped);
                }
                throw failure;
            }
            if (stopped instanceof RuntimeException e) {
                throw e;
            }
            if (stopped instanceof Error e) {
                throw e;
            }
        }

        private Run running() {
            if (run == null) {
                throw new IllegalStateException("the run hasn't begun");
            }
            return run;
        }

        /** {@code -Dspecification.replay=<file>[,<file>...]}: the cases among them written for this property. */
        private static List<Replayed> replayed(String name, Method property) {
            String given = System.getProperty("specification.replay");
            if (given == null) {
                return List.of();
            }
            var all = Arrays.stream(given.split(","))
                    .map(String::strip)
                    .map(Path::of)
                    .toList();
            for (Path file : all) {
                String directory =
                        String.valueOf(file.toAbsolutePath().getParent().getFileName());
                if (!directory.contains(".")) {
                    throw new IllegalStateException(file + " is replayed only from a directory named for its property,"
                            + " <Class>.<property> (as target/comparison/ has it), not " + directory);
                }
            }
            var files = all.stream()
                    .filter(f -> name.equals(
                            String.valueOf(f.toAbsolutePath().getParent().getFileName())))
                    .toList();
            if (files.isEmpty()) {
                return List.of();
            }
            if (property.getParameterCount() != 1) {
                throw new IllegalStateException(name + " draws " + property.getParameterCount()
                        + " parameters: replay its tries by the run's seed");
            }
            Class<?> type = MethodType.methodType(property.getParameterTypes()[0])
                    .wrap()
                    .returnType();
            var cases = new ArrayList<Replayed>();
            for (Path file : files) {
                try {
                    cases.add(new Replayed(
                            file.getFileName().toString(),
                            List.of(RecordText.read(Files.readString(file, StandardCharsets.UTF_8), type))));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                } catch (RuntimeException e) {
                    throw new IllegalStateException(
                            file + " doesn't read back as a " + type.getSimpleName()
                                    + " (RecordText): replay its try by the run's seed",
                            e);
                }
            }
            return cases;
        }
    }

    /** One property's run: its tries, the differing ones by cause, and each differing try's line in its log. */
    private static final class Run {

        final String name;
        final Path directory;
        final boolean replay;
        final Map<String, Group> groups = new LinkedHashMap<>();
        int differing;

        @Nullable
        BufferedWriter log;

        Run(String name, boolean replay) {
            this.name = name;
            this.directory = ROOT.resolve(name);
            this.replay = replay;
            if (!replay) {
                emptyDirectory();
            }
        }

        void record(String origin, List<Object> given, List<Found> found) {
            differing++;
            String key = found.getFirst().cause();
            if (!groups.containsKey(key) && groups.size() >= GROUPS_KEPT) {
                key = OTHERS;
            }
            String text = given.size() == 1 ? String.valueOf(given.getFirst()) : given.toString();
            int limit = System.getProperty("specification.replay") == null ? LINES_SHOWN : found.size();
            var shown = found.stream()
                    .limit(limit)
                    .map(f -> shortened(f.text(), lineLength()))
                    .toList();
            groups.computeIfAbsent(key, Group::new).add(new Case(origin, text, shown, found.size()));
            log(origin + "\t" + key + "\t" + found.getFirst().text());
        }

        /** The report: each cause's count, largest first, with its smallest cases, the files they're written to. */
        String report(String seed, int triesRun) {
            var ranked = groups.values().stream()
                    .sorted(Comparator.comparingInt((Group g) -> -g.count).thenComparing(g -> g.key))
                    .toList();
            var report = new StringBuilder();
            report.append(String.format(
                    "%s: %d of %d tries differ from the model, %d %s by cause (%s)%n",
                    name,
                    differing,
                    triesRun,
                    ranked.size(),
                    ranked.size() == 1 ? "group" : "groups",
                    !replay
                            ? "seed " + seed + "; every differing try in " + directory.resolve("findings.txt")
                            : "replayed from their files"));
            for (int i = 0; i < Math.min(GROUPS_SHOWN, ranked.size()); i++) {
                var group = ranked.get(i);
                report.append(String.format("%n#%d  %d %s  %s%n", i + 1, group.count, tries(group.count), group.key));
                for (Case c : group.smallest) {
                    String file = replay ? c.origin() : write(i + 1, c);
                    report.append(String.format(
                            "  %s, size %d: %s%n", c.origin(), c.text().length(), file));
                    c.differences().forEach(d -> report.append("    ").append(d).append(System.lineSeparator()));
                    if (c.count() > c.differences().size()) {
                        report.append(String.format(
                                "    (and %d more)%n",
                                c.count() - c.differences().size()));
                    }
                }
            }
            if (ranked.size() > GROUPS_SHOWN) {
                int rest = ranked.subList(GROUPS_SHOWN, ranked.size()).stream()
                        .mapToInt(g -> g.count)
                        .sum();
                report.append(String.format(
                        "%n(and %d more groups, %d %s: findings.txt)%n",
                        ranked.size() - GROUPS_SHOWN, rest, tries(rest)));
            }
            report.append(String.format(
                    "%nReplay a group: -Dspecification.replay=<its files, comma-separated> -Dtest=%s; or the whole run,"
                            + " @Property(seed = \"%s\") or -Dspecification.seed=%s, and with -Dspecification.try=<n> its nth"
                            + " try alone.%n",
                    name.replace('.', '#'), seed, seed));
            writeReport(report.toString());
            return report.toString();
        }

        private static String tries(int count) {
            return count == 1 ? "try" : "tries";
        }

        private String write(int rank, Case c) {
            Path file = directory.resolve("group-" + rank + "-" + c.origin().replace(' ', '-') + ".txt");
            try {
                Files.writeString(file, c.text() + System.lineSeparator(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return file.toString();
        }

        private void writeReport(String report) {
            if (replay) {
                return;
            }
            try {
                Files.writeString(directory.resolve("report.txt"), report, StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private void log(String line) {
            if (replay) {
                return;
            }
            try {
                if (log == null) {
                    log = Files.newBufferedWriter(directory.resolve("findings.txt"), StandardCharsets.UTF_8);
                }
                log.write(shortened(line, 4L * lineLength()));
                log.newLine();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        void close() {
            if (log == null) {
                return;
            }
            try {
                log.close();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        private void emptyDirectory() {
            try {
                Files.createDirectories(directory);
                try (var files = Files.list(directory)) {
                    for (Path file : files.filter(Files::isRegularFile).toList()) {
                        Files.delete(file);
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    /** The tries of one cause: how many, and the smallest few cases. */
    private static final class Group {

        final String key;
        final List<Case> smallest = new ArrayList<>();
        int count;

        Group(String key) {
            this.key = key;
        }

        void add(Case c) {
            count++;
            smallest.add(c);
            smallest.sort(Comparator.comparingInt((Case s) -> s.text().length()));
            if (smallest.size() > CASES_SHOWN) {
                smallest.removeLast();
            }
        }
    }
}
