package com.jagsits.financial.planning.optimization;

final class SearchStopped extends RuntimeException {

    SearchStopped() {
        super("The search was stopped", null, false, false);
    }
}
