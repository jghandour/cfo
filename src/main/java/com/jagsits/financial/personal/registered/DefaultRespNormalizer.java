package com.jagsits.financial.personal.registered;

import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidatingNormalizer;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.personal.registered.RespCalculator.RespRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.lang.annotation.Annotation;
import java.time.Clock;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/**
 * The year filled in, then validated, the refusals gathered (docs/testing.md, Reference models): where the request's
 * constraints refuse only what the law refuses of its transactions, each on its own facts alone (an accumulated income
 * payment not permitted, a contribution after the contribution period), the calculator is asked what it refuses of the
 * request with those transactions not made (an EAP past its limit or the total available, which turn on the payments
 * accepted before it), and the response names every one. A refused transaction is none made for those after it, so the
 * request read again without every refused one refuses nothing more (docs/model/resp.md, Refusals gathered); a shape
 * error is validation's alone, the calculator not asked.
 */
final class DefaultRespNormalizer extends ValidatingNormalizer<RespRequest> implements RespNormalizer {

    /** The request's constraints on what the law refuses of its transactions, which the calculator's gather with. */
    private static final Set<Class<? extends Annotation>> LAW_REFUSALS =
            Set.of(AipsPermitted.class, ContributionsInPeriod.class, WithdrawalsBeforeTermination.class);

    /** A path into one of the year's transactions: its list, its index and the rest. */
    private static final Pattern TRANSACTION = Pattern.compile("^(contributions|withdrawals)\\[(\\d+)](.*)$");

    private final Clock clock;
    private final RespCalculator calculator;

    DefaultRespNormalizer(Validator validator, Clock clock, RespCalculator calculator) {
        super(validator);
        this.clock = clock;
        this.calculator = calculator;
    }

    @Override
    protected RespRequest complete(RespRequest request) {
        return request.findYear().isPresent() ? request : request.withYear(Year.now(clock));
    }

    @Override
    protected void validate(RespRequest completed) {
        var violations = getValidator().validate(completed);
        if (violations.isEmpty()) {
            return;
        }
        var refused = violations.stream().map(ValidationError::of).toList();
        if (!violations.stream().allMatch(DefaultRespNormalizer::lawRefusal)) {
            throw new InvalidRequestException(refused);
        }
        throw new InvalidRequestException(gathered(completed, refused));
    }

    private static boolean lawRefusal(ConstraintViolation<RespRequest> violation) {
        return LAW_REFUSALS.contains(
                violation.getConstraintDescriptor().getAnnotation().annotationType());
    }

    /** The constraints' refusals and the calculator's of the request without the transactions they refuse. */
    private List<ValidationError> gathered(RespRequest request, List<ValidationError> refused) {
        var contributionsRefused = new TreeSet<Integer>();
        var withdrawalsRefused = new TreeSet<Integer>();
        for (var error : refused) {
            var transaction = TRANSACTION.matcher(error.field());
            if (transaction.matches()) {
                (transaction.group(1).equals("contributions") ? contributionsRefused : withdrawalsRefused)
                        .add(Integer.parseInt(transaction.group(2)));
            }
        }
        var contributionsKept = kept(request.getContributions().size(), contributionsRefused);
        var withdrawalsKept = kept(request.getWithdrawals().size(), withdrawalsRefused);
        var notMade = request.withContributions(contributionsKept.stream()
                        .map(request.getContributions()::get)
                        .toList())
                .withWithdrawals(withdrawalsKept.stream()
                        .map(request.getWithdrawals()::get)
                        .toList());
        var all = new ArrayList<>(refused);
        calculator.refusals(notMade).stream()
                .map(error -> error.withField(original(error.field(), contributionsKept, withdrawalsKept)))
                .forEach(all::add);
        return List.copyOf(all);
    }

    private static List<Integer> kept(int size, Set<Integer> refused) {
        return IntStream.range(0, size)
                .filter(i -> !refused.contains(i))
                .boxed()
                .toList();
    }

    private static String original(String field, List<Integer> contributionsKept, List<Integer> withdrawalsKept) {
        var transaction = TRANSACTION.matcher(field);
        if (!transaction.matches()) {
            return field;
        }
        var kept = transaction.group(1).equals("contributions") ? contributionsKept : withdrawalsKept;
        int index = Integer.parseInt(transaction.group(2));
        return transaction.group(1) + "[" + kept.get(index) + "]" + transaction.group(3);
    }
}
