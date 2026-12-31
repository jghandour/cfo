package com.jagsits.financial.personal.attribution;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/** reference/tax/attribution/federal.json: ITA s. 74.4(2), 74.5(5), 248(1), 120.4(1) statutory figures. */
@SuppressWarnings("ClassCanBeRecord")
@Value
@Builder
public class CorporateAttributionRules implements ReferenceFile {

    public static final String FILE = "tax/attribution/federal.json";

    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;

    /**
     * s. 248(1) "specified shareholder": the part of a class's issued shares owned, directly or indirectly, at any time
     * in the year that makes one a specified shareholder in it.
     */
    @Statute(act = Act.INCOME_TAX_ACT, section = "248(1) \"specified shareholder\"", name = "Specified shareholder")
    Rate specifiedShareholderThreshold;

    /** s. 120.4(1) "specified individual" (b): one who attained it before the year needs no parent resident in Canada. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1) \"specified individual\"", name = "Specified individual")
    int specifiedIndividualAge;

    /** s. 74.5(5)(b) "designated person": a person not dealing at arm's length, or a niece or nephew, under this age. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "74.5(5)(b)", name = "Designated person")
    int designatedPersonUnderAge;
}
