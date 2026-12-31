package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidatingNormalizer;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.registered.FhsaCalculator.FhsaRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.lang.annotation.Annotation;
import java.time.Clock;
import java.time.Year;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * The year filled in, then validated, the refusals gathered (docs/testing.md, Reference models): where the request's
 * constraints refuse only what the law refuses of its figures (line 20 or F past line 17, the prior designated
 * withdrawals past the prior contributions), the calculator's own refusals join them (a designation past either of s.
 * 207.01(1)'s caps or the excess on its day), so the response names every one. The set is R0, the refusals of the
 * request as given, and R1, those of the request with every field R0 names read as not given (an earlier year's figure
 * at its absent default, nil; a designation nil); a shape error is validation's alone, the calculator not asked.
 */
class DefaultFhsaNormalizer extends ValidatingNormalizer<FhsaRequest> implements FhsaNormalizer {

    /** The request's constraints on what the law refuses of its figures, which the calculator's gather with. */
    private static final Set<Class<? extends Annotation>> LAW_REFUSALS = Set.of(PriorDesignationsWithinCaps.class);

    /** A path to one of the year's withdrawals' amount: a designation the calculator refuses. */
    private static final Pattern WITHDRAWAL = Pattern.compile("^withdrawals\\[(\\d+)]\\.amount$");

    private final Clock clock;
    private final FhsaCalculator calculator;

    DefaultFhsaNormalizer(Validator validator, Clock clock, FhsaCalculator calculator) {
        super(validator);
        this.clock = clock;
        this.calculator = calculator;
    }

    @Override
    protected FhsaRequest complete(FhsaRequest request) {
        return request.findYear().isPresent() ? request : request.withYear(Year.now(clock));
    }

    @Override
    protected void validate(FhsaRequest completed) {
        var violations = getValidator().validate(completed);
        if (violations.isEmpty()) {
            return;
        }
        var refused = violations.stream().map(ValidationError::of).toList();
        if (!violations.stream().allMatch(DefaultFhsaNormalizer::lawRefusal)) {
            throw new InvalidRequestException(refused);
        }
        var given = new ArrayList<>(refused);
        given.addAll(calculator.refusals(completed));
        throw new InvalidRequestException(gathered(completed, given));
    }

    private static boolean lawRefusal(ConstraintViolation<FhsaRequest> violation) {
        return LAW_REFUSALS.contains(
                violation.getConstraintDescriptor().getAnnotation().annotationType());
    }

    /** R0 ∪ R1, a field R0 names kept as R0 gives it. */
    private List<ValidationError> gathered(FhsaRequest request, List<ValidationError> given) {
        var notGiven = request;
        for (var error : given) {
            notGiven = notGiven(notGiven, error.field());
        }
        var again = new ArrayList<ValidationError>();
        getValidator().validate(notGiven).stream().map(ValidationError::of).forEach(again::add);
        again.addAll(calculator.refusals(notGiven));
        var byField = new LinkedHashMap<String, ValidationError>();
        given.forEach(error -> byField.putIfAbsent(error.field(), error));
        again.forEach(error -> byField.putIfAbsent(error.field(), error));
        return List.copyOf(byField.values());
    }

    /**
     * The request with the field read as not given: an earlier year's figure the constraints refuse at its absent
     * default (nil), a designation the calculator refuses nil (none made, as the walk already counts it).
     */
    private static FhsaRequest notGiven(FhsaRequest request, String field) {
        var withdrawal = WITHDRAWAL.matcher(field);
        if (withdrawal.matches()) {
            int index = Integer.parseInt(withdrawal.group(1));
            var withdrawals = request.getWithdrawals();
            return request.withWithdrawals(IntStream.range(0, withdrawals.size())
                    .mapToObj(i -> i == index
                            ? withdrawals.get(i).toBuilder().amount(Money.ZERO).build()
                            : withdrawals.get(i))
                    .toList());
        }
        return switch (field) {
            case "priorDesignatedTransfersOut" -> request.withPriorDesignatedTransfersOut(Money.ZERO);
            case "priorRrspTransferOffsetF" -> request.withPriorRrspTransferOffsetF(Money.ZERO);
            case "priorDesignatedWithdrawals" -> request.withPriorDesignatedWithdrawals(Money.ZERO);
            default -> throw new IllegalStateException("No absent default for the refused field " + field);
        };
    }
}
