/**
 * General Index of Financial Information (GIFI) Schedules 100 (Balance Sheet) and 125 (Income Statement): maps
 * cent-exact corporate book lines to whole-dollar GIFI schedules, balancing Schedule 100 (line 2599 = line 3640) by
 * absorbing rounding differences into Retained Earnings (line 3600) by default or an optional caller-chosen line, and
 * reconciling Schedule 125 net income (line 9999) against T2 Schedule 1 line A.
 */
@NullMarked
package com.jagsits.financial.accounting.gifi;

import org.jspecify.annotations.NullMarked;
