package com.jagsits.financial.app;

import static java.util.Collections.unmodifiableMap;
import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;

import com.jagsits.financial.common.Jurisdiction;
import com.jagsits.financial.common.LockedInJurisdiction;
import com.jagsits.financial.common.Province;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Form;
import com.jagsits.financial.hst.SalesTaxNames;
import io.swagger.v3.oas.annotations.Operation;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class NamesController {

    private final SalesTaxNames salesTaxNames;

    @Builder(toBuilder = true)
    record Names(
            Map<Province, String> provinces,
            Map<Jurisdiction, String> jurisdictions,
            Map<LockedInJurisdiction, String> lockedInJurisdictions,
            Map<Province, String> salesTaxes,
            Map<Form, String> forms,
            Map<Act, String> acts) {
        Names {
            provinces = unmodifiableMap(new LinkedHashMap<>(provinces));
            jurisdictions = unmodifiableMap(new LinkedHashMap<>(jurisdictions));
            lockedInJurisdictions = unmodifiableMap(new LinkedHashMap<>(lockedInJurisdictions));
            salesTaxes = unmodifiableMap(new LinkedHashMap<>(salesTaxes));
            forms = unmodifiableMap(new LinkedHashMap<>(forms));
            acts = unmodifiableMap(new LinkedHashMap<>(acts));
        }
    }

    @Operation(
            summary = "Names of codes",
            description = "What the pages call the codes the API writes: the provinces, jurisdictions,"
                    + " locked-in jurisdictions, sales taxes, forms and acts, each a map from the code"
                    + " to its name.")
    @GetMapping("/api/v1/names")
    public Names names() {
        return Names.builder()
                .provinces(titles(List.of(Province.values()), Province::getTitle))
                .jurisdictions(titles(Jurisdiction.all(), Jurisdiction::getTitle))
                .lockedInJurisdictions(titles(List.of(LockedInJurisdiction.values()), LockedInJurisdiction::getTitle))
                .salesTaxes(salesTaxNames.byProvince())
                .forms(titles(List.of(Form.values()), Form::getTitle))
                .acts(titles(List.of(Act.values()), Act::getTitle))
                .build();
    }

    private static <E> Map<E, String> titles(List<E> values, Function<E, String> title) {
        return values.stream().collect(toMap(identity(), title, (a, _) -> a, LinkedHashMap::new));
    }
}
