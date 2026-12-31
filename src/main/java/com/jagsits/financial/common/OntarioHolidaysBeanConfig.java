package com.jagsits.financial.common;

import static com.jagsits.financial.common.Province.ON;
import static com.jagsits.financial.common.reference.ReferenceTable.Type.HOLIDAYS;

import com.jagsits.financial.common.TimeLimits.ProvincialHolidays;
import com.jagsits.financial.common.reference.ReferenceData;
import com.jagsits.financial.common.reference.ReferenceTable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Ontario's holidays (the Legislation Act, 2006 s. 88, 89(1)), for the time limits Ontario's Acts set. */
@Configuration(proxyBeanMethods = false)
public class OntarioHolidaysBeanConfig {

    @Bean
    ProvincialHolidays ontarioHolidays(ReferenceData reference) {
        return ProvincialHolidays.builder()
                .province(ON)
                .holidays(reference.read(ReferenceTable.of(HOLIDAYS, ON), "holidays/on.json", Holidays.class))
                .build();
    }
}
