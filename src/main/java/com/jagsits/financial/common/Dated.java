package com.jagsits.financial.common;

import java.time.LocalDate;

public interface Dated {

    LocalDate getFrom();

    LocalDate getTo();
}
