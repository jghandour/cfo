package com.jagsits.financial.common.validation;

import static java.util.Objects.requireNonNull;

import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.ConstraintValidatorContext.ConstraintViolationBuilder.NodeBuilderCustomizableContext;
import jakarta.validation.ConstraintValidatorContext.ConstraintViolationBuilder.NodeBuilderDefinedContext;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.hibernate.validator.constraintvalidation.HibernateConstraintValidatorContext;
import org.jspecify.annotations.Nullable;

/**
 * A validator's violations, each on its field, its path given as it reads:
 * {@code at(message, "budget", "expenses", i, "fromAccountId")} for {@code budget.expenses[i].fromAccountId}.
 * User input named in a message (an id) goes in as a parameter, never in the template.
 */
public final class Violations {

    private final @Nullable ConstraintValidatorContext context;
    private final @Nullable List<ValidationError> errors;
    private final @Nullable Map<String, Object> parameters;
    private boolean found;

    public Violations(ConstraintValidatorContext context) {
        this.context = requireNonNull(context);
        context.disableDefaultConstraintViolation();
        this.errors = null;
        this.parameters = null;
    }

    private Violations(List<ValidationError> errors) {
        this.context = null;
        this.errors = requireNonNull(errors);
        this.parameters = new HashMap<>();
    }

    /** Collects violations into {@code errors} as {@link ValidationError}s instead of a validator context. */
    public static Violations collecting(List<ValidationError> errors) {
        return new Violations(errors);
    }

    public String defaultMessage() {
        return requireNonNull(context, "default message requires a validator context")
                .getDefaultConstraintMessageTemplate();
    }

    public Violations parameter(String name, Object value) {
        if (parameters != null) {
            parameters.put(name, value);
            return this;
        }
        requireNonNull(context, "message parameters require a validator context")
                .unwrap(HibernateConstraintValidatorContext.class)
                .addMessageParameter(name, value);
        return this;
    }

    /** Wraps a map key in a violation path ({@code "businessLimitAssignments", Violations.key(id), "amount"}). */
    public static final class Key {
        private final Object value;

        private Key(Object value) {
            this.value = requireNonNull(value);
        }

        public Object value() {
            return value;
        }
    }

    /** Marks {@code value} as a map key in {@link #at(String, Object...)}. */
    public static Key key(Object value) {
        return new Key(value);
    }

    /**
     * Reports the violation on the field the path names.
     *
     * @param path field names, each list's index after its name ({@code "periods", 0, "startDate"}) or map key
     *             ({@code "assignments", Violations.key(id), "amount"}); one last names an element of the list or map
     *             itself ({@code "parentIds", 1}: {@code parentIds[1]}); none, the constrained value itself (a
     *             constraint on a field)
     */
    public void at(String message, Object... path) {
        found = true;
        if (errors != null) {
            errors.add(ValidationError.of(format(path), interpolate(message)));
            if (parameters != null) {
                parameters.clear();
            }
            return;
        }
        var builder = requireNonNull(context).buildConstraintViolationWithTemplate(message);
        if (path.length == 0) {
            builder.addConstraintViolation();
            return;
        }
        @Nullable NodeBuilderCustomizableContext open = null;
        @Nullable NodeBuilderDefinedContext indexed = null;
        @Nullable Integer index = null;
        @Nullable Key key = null;
        for (Object part : path) {
            if (part instanceof Integer i) {
                index = i;
                continue;
            }
            if (part instanceof Key k) {
                key = k;
                continue;
            }
            String name = (String) part;
            var next = open != null
                    ? open.addPropertyNode(name)
                    : indexed != null ? indexed.addPropertyNode(name) : builder.addPropertyNode(name);
            if (index != null) {
                indexed = next.inIterable().atIndex(index);
                open = null;
                index = null;
            } else if (key != null) {
                indexed = next.inIterable().atKey(key.value());
                open = null;
                key = null;
            } else {
                open = next;
                indexed = null;
            }
        }
        if (index != null) {
            var element = open != null
                    ? open.addContainerElementNode("<list element>", List.class, 0)
                    : requireNonNull(indexed, "a path starts with a name")
                            .addContainerElementNode("<list element>", List.class, 0);
            element.inIterable().atIndex(index).addConstraintViolation();
            return;
        }
        if (key != null) {
            var element = open != null
                    ? open.addContainerElementNode("<map value>", Map.class, 1)
                    : requireNonNull(indexed, "a path starts with a name")
                            .addContainerElementNode("<map value>", Map.class, 1);
            element.inIterable().atKey(key.value()).addConstraintViolation();
            return;
        }
        if (open != null) {
            open.addConstraintViolation();
        } else {
            requireNonNull(indexed, "a path ends with a name").addConstraintViolation();
        }
    }

    private static String format(Object[] path) {
        var out = new StringBuilder();
        for (Object part : path) {
            if (part instanceof Integer i) {
                out.append('[').append(i).append(']');
            } else if (part instanceof Key k) {
                out.append('[').append(k.value()).append(']');
            } else {
                if (!out.isEmpty()) {
                    out.append('.');
                }
                out.append(part);
            }
        }
        return out.toString();
    }

    /** The error on its field, a path as JSON names it ({@code "corporations[2].windUp.fundsDistributed"}). */
    public void at(ValidationError error) {
        var path = new ArrayList<Object>();
        for (String segment : error.field().split("\\.", 0)) {
            int bracket = segment.indexOf('[');
            path.add(bracket < 0 ? segment : segment.substring(0, bracket));
            while (bracket >= 0) {
                int close = segment.indexOf(']', bracket);
                if (close <= bracket) {
                    break;
                }
                String token = segment.substring(bracket + 1, close);
                try {
                    path.add(Integer.parseInt(token));
                } catch (NumberFormatException e) {
                    path.add(key(token));
                }
                bracket = segment.indexOf('[', close);
            }
        }
        if (errors != null) {
            found = true;
            errors.add(ValidationError.of(format(path.toArray()), error.message()));
            if (parameters != null) {
                parameters.clear();
            }
            return;
        }
        parameter("message", error.message()).at("{message}", path.toArray());
    }

    private String interpolate(String message) {
        if (parameters == null || parameters.isEmpty() || message.indexOf('{') < 0) {
            return message;
        }
        // Single-pass scan so a parameter value containing "{other}" is never re-interpolated.
        var out = new StringBuilder(message.length());
        int i = 0;
        while (i < message.length()) {
            int open = message.indexOf('{', i);
            if (open < 0) {
                out.append(message, i, message.length());
                break;
            }
            int close = message.indexOf('}', open + 1);
            if (close < 0) {
                out.append(message, i, message.length());
                break;
            }
            out.append(message, i, open);
            String key = message.substring(open + 1, close);
            var value = parameters.get(key);
            if (value != null) {
                out.append(value);
                i = close + 1;
            } else {
                out.append('{');
                i = open + 1;
            }
        }
        return out.toString();
    }

    public boolean none() {
        return !found;
    }
}
