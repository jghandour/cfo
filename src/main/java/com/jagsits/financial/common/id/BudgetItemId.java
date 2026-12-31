package com.jagsits.financial.common.id;

/** A budget expense or transfer (their ids are unique only within their own list, so the kind tells them apart). */
public sealed interface BudgetItemId extends Id permits ExpenseId, TransferId {}
