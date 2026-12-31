package com.jagsits.financial.personal.tosi;

import com.jagsits.financial.common.Rate;
import com.jagsits.financial.common.form.Act;
import com.jagsits.financial.common.form.Statute;
import com.jagsits.financial.common.reference.ReferenceFile;
import com.jagsits.financial.common.reference.ReferenceTable;
import com.jagsits.financial.common.reference.Source;
import java.math.BigDecimal;
import java.util.List;
import lombok.Builder;
import lombok.Value;
import tools.jackson.databind.JsonNode;

/** reference/tax/tosi/federal.json: s. 120.4's figures. */
@SuppressWarnings("ClassCanBeRecord")
@Value
@Builder
public class TosiRules implements ReferenceFile {

    public static final String FILE = "tax/tosi/federal.json";

    ReferenceTable.Status status;
    List<Source> sources;
    JsonNode notes;

    /** "excluded amount" (e), "specified individual" (b): attained 17 before the year. */
    int adultAge;

    /** "excluded amount" (a), (g): attained 24 before the year. */
    int excludedSharesAge;

    /** (1.1)(c): a spouse who attained 64 before the year. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(c)", name = "Spouse's excluded amounts")
    int spouseAge;

    /** (1.1)(a): the average hours a week worked in the business that deem one actively engaged in the year. */
    @Statute(act = Act.INCOME_TAX_ACT, section = "120.4(1.1)(a)", name = "Actively engaged by hours")
    BigDecimal activelyEngagedHours;

    /** "excluded business" (b): the prior taxation years actively engaged. */
    int activelyEngagedYears;

    /** "excluded shares" (b): the share of the votes and of the value the shares give at least. */
    Rate excludedSharesShare;

    /** "excluded shares" (a)(i): the business income's share from services it is less than. */
    Rate servicesIncomeShare;

    /** "related business" (c)(ii): 0.1A ≤ B + C, the share of the shares' value a source individual owns at least. */
    Rate relatedBusinessShare;
}
