package com.jagsits.financial.planning.stress;

import com.jagsits.financial.common.LawChanges;
import com.jagsits.financial.common.id.PersonId;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Optional;
import lombok.Builder;
import lombok.Value;
import lombok.With;
import lombok.extern.jackson.Jacksonized;
import org.jspecify.annotations.Nullable;

/** Its market and lives are the plan's. */
@Value
@With
@Builder(toBuilder = true)
@Jacksonized
public class TaxRulesCase implements StressCase {

    @Size(max = 100)
    @Nullable
    String name;

    /** A later change of the same rule takes the place of an earlier one. */
    @NotEmpty
    @Builder.Default
    List<@NotNull @Valid TaxRuleChange> changes = List.of();

    @Override
    public Optional<PersonId> findPersonId() {
        return Optional.empty();
    }

    @Override
    public List<Run> runs(Context context) {
        var law = LawChanges.builder();
        changes.forEach(change -> change.addTo(law, context.startYear()));
        return List.of(Run.builder().lawChanges(law.build()).build());
    }
}
