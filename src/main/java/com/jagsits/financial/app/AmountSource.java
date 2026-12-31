package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import lombok.Builder;

/**
 * What an amount is, from its annotations (AmountSources): a form's line or a slip's box, a statute, either as each
 * jurisdiction's own has it or as a component names it, the planner's own figure, or a figure the request gives. Its {@link #text()} is how the
 * spec's descriptions and the MCP server's resources write it.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
@JsonSubTypes({
    @JsonSubTypes.Type(value = AmountSource.Line.class, name = "FORM_LINE"),
    @JsonSubTypes.Type(value = AmountSource.EachJurisdictionsLine.class, name = "EACH_JURISDICTIONS_FORM_LINE"),
    @JsonSubTypes.Type(value = AmountSource.InStatute.class, name = "STATUTE"),
    @JsonSubTypes.Type(value = AmountSource.EachJurisdictionsStatute.class, name = "EACH_JURISDICTIONS_STATUTE"),
    @JsonSubTypes.Type(value = AmountSource.NamedByComponent.class, name = "NAMED_BY"),
    @JsonSubTypes.Type(value = AmountSource.PlannersFigure.class, name = "PLANNER"),
    @JsonSubTypes.Type(value = AmountSource.GivenFigure.class, name = "GIVEN")
})
public sealed interface AmountSource {

    String text();

    /**
     * An amount's line on a form.
     *
     * @param line as the form numbers it: CRA's code where it has one ("23600"), else its line or box
     */
    @Builder(toBuilder = true)
    record Line(Form form, String line, String name) implements AmountSource {

        public Line {
            requireNonNull(form);
            requireNonNull(line);
            requireNonNull(name);
        }

        @Override
        public String text() {
            return form + " " + line + ", " + name;
        }
    }

    /** A line each jurisdiction's own form gives: a province's is on its own type, found by its path. */
    @Builder(toBuilder = true)
    record EachJurisdictionsLine() implements AmountSource {

        @Override
        public String text() {
            return "the line of each jurisdiction's own form";
        }
    }

    /**
     * An amount's provision of an act.
     *
     * @param section empty where the act is cited whole
     */
    @Builder(toBuilder = true)
    record InStatute(Act act, String section, String name) implements AmountSource {

        public InStatute {
            requireNonNull(act);
            requireNonNull(section);
            requireNonNull(name);
        }

        @Override
        public String text() {
            return act + (section.isEmpty() ? "" : " s. " + section) + ", " + name;
        }
    }

    @Builder(toBuilder = true)
    record EachJurisdictionsStatute() implements AmountSource {

        @Override
        public String text() {
            return "as each jurisdiction's own statute defines it";
        }
    }

    /**
     * An amount whose source another component names.
     *
     * @param component the component whose value names the form line or statute
     */
    @Builder(toBuilder = true)
    record NamedByComponent(String component) implements AmountSource {

        public NamedByComponent {
            requireNonNull(component);
        }

        @Override
        public String text() {
            return "the form line or statute its " + component + " names";
        }
    }

    @Builder(toBuilder = true)
    record PlannersFigure() implements AmountSource {

        @Override
        public String text() {
            return "the planner's own figure, which no form or statute defines";
        }
    }

    @Builder(toBuilder = true)
    record GivenFigure() implements AmountSource {

        @Override
        public String text() {
            return "a figure the request gives, which no form or statute defines";
        }
    }
}
