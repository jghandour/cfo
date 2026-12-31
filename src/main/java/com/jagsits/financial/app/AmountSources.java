package com.jagsits.financial.app;

import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.common.form.FormLine;
import com.jagsits.financial.common.form.FormLineByJurisdiction;
import com.jagsits.financial.common.form.Given;
import com.jagsits.financial.common.form.NamedBy;
import com.jagsits.financial.common.form.Planner;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.form.StatuteByJurisdiction;
import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * What an amount is, from its annotations (AmountSource): the form and its code ("T1 23600", "T4 16A": FormLine doesn't
 * say whether it's a line or a slip's box), the statute, the component naming either, the planner's own figure, or a figure the request gives.
 */
public final class AmountSources {

    private AmountSources() {}

    public interface Annotations {
        <A extends Annotation> @Nullable A get(Class<A> type);
    }

    /** The amount's sources in the order its text has them; a line only its scope's form's where it's on one. */
    public static List<AmountSource> of(Annotations annotations, @Nullable Form scope) {
        var sources = new ArrayList<AmountSource>();
        repeated(annotations, FormLine.class, FormLine.List.class, FormLine.List::value)
                .filter(line -> scope == null || line.form() == scope)
                .forEach(line -> sources.add(AmountSource.Line.builder()
                        .form(line.form())
                        .line(line.line())
                        .name(line.name())
                        .build()));
        if (annotations.get(FormLineByJurisdiction.class) != null) {
            sources.add(AmountSource.EachJurisdictionsLine.builder().build());
        }
        repeated(annotations, Statute.class, Statute.List.class, Statute.List::value)
                .forEach(statute -> sources.add(AmountSource.InStatute.builder()
                        .act(statute.act())
                        .section(statute.section())
                        .name(statute.name())
                        .build()));
        if (annotations.get(StatuteByJurisdiction.class) != null) {
            sources.add(AmountSource.EachJurisdictionsStatute.builder().build());
        }
        var namedBy = annotations.get(NamedBy.class);
        if (namedBy != null) {
            var component = namedBy.form().isEmpty() ? namedBy.value() : namedBy.form() + "/" + namedBy.value();
            sources.add(
                    AmountSource.NamedByComponent.builder().component(component).build());
        }
        if (annotations.get(Planner.class) != null) {
            sources.add(AmountSource.PlannersFigure.builder().build());
        }
        if (annotations.get(Given.class) != null) {
            sources.add(AmountSource.GivenFigure.builder().build());
        }
        return sources;
    }

    /** As the spec's descriptions and the MCP server's resources write them: each source's text, a semicolon between. */
    public static Optional<String> text(List<AmountSource> sources) {
        return sources.isEmpty()
                ? Optional.empty()
                : Optional.of(String.join(
                        "; ", sources.stream().map(AmountSource::text).toList()));
    }

    private static <A extends Annotation, L extends Annotation> Stream<A> repeated(
            Annotations annotations, Class<A> type, Class<L> container, Function<L, A[]> values) {
        A single = annotations.get(type);
        L many = annotations.get(container);
        return Stream.concat(Stream.ofNullable(single), many == null ? Stream.empty() : Stream.of(values.apply(many)));
    }
}
