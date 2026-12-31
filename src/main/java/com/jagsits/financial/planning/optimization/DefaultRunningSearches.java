package com.jagsits.financial.planning.optimization;

import com.jagsits.financial.common.id.SearchId;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

class DefaultRunningSearches implements RunningSearches {

    private final Map<SearchId, SearchControl> running = new ConcurrentHashMap<>();

    @Override
    public boolean start(SearchId id, SearchControl control) {
        return running.putIfAbsent(id, control) == null;
    }

    @Override
    public void finish(SearchId id, SearchControl control) {
        running.remove(id, control);
    }

    @Override
    public boolean stop(SearchId id) {
        var control = Optional.ofNullable(running.get(id));
        control.ifPresent(SearchControl::stop);
        return control.isPresent();
    }

    @Override
    public Optional<Progress> findProgress(SearchId id) {
        return Optional.ofNullable(running.get(id)).map(SearchControl::progress);
    }
}
