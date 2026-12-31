package com.jagsits.financial.personal.benefit.cpp;

import com.jagsits.financial.common.Money;
import com.jagsits.financial.common.validation.InvalidRequestException;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.time.Year;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
class DefaultCppInputs implements CppInputs {

    private static final Pattern LINE =
            Pattern.compile("^\\s*((?:19|20)\\d\\d)(?:\\s+to\\s+((?:19|20)\\d\\d))?\\b(.*)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern AMOUNT = Pattern.compile("-?\\$?\\s*\\d[\\d,]*(?:\\.\\d+)?");

    private final Validator validator;

    /**
     * Each line starts with a year (or "2018 to 2020" for each year of a range). In the My Service Canada Account
     * statement the contributions come first by portion (base, first additional from 2019, second additional from 2024),
     * then their total, then "Your pensionable earnings" by the same portions, so the earnings start after the last
     * amount that equals the sum of those before it: the base portion, plus the second additional portion (the earnings
     * above the YMPE) when there is one; the first additional portion is the base's earnings again. A line with one
     * amount ("1998  12,345"), or with no such total, gives its first amount. Its letters (B, CS, M, P, S, E) are
     * skipped. Lines without a year or an amount are skipped.
     */
    @Override
    public CppStatement statement(CppStatementRequest request) {
        InvalidRequestException.throwIfInvalid(validator, request);
        var earnings = new TreeMap<Year, Money>();
        for (String line : request.text().lines().toList()) {
            Matcher match = LINE.matcher(line);
            if (!match.matches()) {
                continue;
            }
            var amounts = new ArrayList<Money>();
            Matcher amount = AMOUNT.matcher(match.group(3));
            while (amount.find()) {
                amounts.add(Money.of(new BigDecimal(amount.group().replaceAll("[$,\\s]", ""))));
            }
            Optional<Money> found = earningsOf(amounts);
            if (found.isEmpty()) {
                continue;
            }
            Year first = Year.parse(match.group(1));
            Year last = match.group(2) == null ? first : Year.parse(match.group(2));
            for (Year year = first; !year.isAfter(last); year = year.plusYears(1)) {
                earnings.put(year, found.get());
            }
        }
        return CppStatement.of(earnings);
    }

    private static Optional<Money> earningsOf(List<Money> amounts) {
        if (amounts.isEmpty()) {
            return Optional.empty();
        }
        // The last such total: with no contributions (a year under the basic exemption), each zero equals the zeros
        // before it.
        int total = -1;
        Money sum = Money.ZERO;
        for (int k = 1; k < amounts.size() - 1; k++) {
            sum = sum.plus(amounts.get(k - 1));
            if (sum.equals(amounts.get(k))) {
                total = k;
            }
        }
        if (total < 0) {
            return Optional.of(amounts.getFirst());
        }
        // total contribution portions, then the earnings by the same portions: base, first additional, second.
        Money base = amounts.get(total + 1);
        return Optional.of(total >= 3 && amounts.size() > total + 3 ? base.plus(amounts.get(total + 3)) : base);
    }
}
