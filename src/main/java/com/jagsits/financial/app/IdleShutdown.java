package com.jagsits.financial.app;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The app stopped once no request has come in for a while (financial.idle-shutdown), as the command line's own app is
 * (docs/architecture.md, app: the command line): each request noted as it starts and ends, a search still running holding it up.
 */
@Slf4j
final class IdleShutdown extends OncePerRequestFilter {

    private final long idleNanos;
    private final LongSupplier clock;
    private final Runnable stop;
    private final AtomicLong lastEnded;
    private final AtomicInteger running = new AtomicInteger();
    private final ScheduledExecutorService watch = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("idle-shutdown").factory());

    IdleShutdown(Duration idle, LongSupplier clock, Runnable stop) {
        this.idleNanos = idle.toNanos();
        this.clock = clock;
        this.stop = stop;
        this.lastEnded = new AtomicLong(clock.getAsLong());
    }

    @Override
    // The schedule is never cancelled singly; destroy() shuts the whole executor down.
    @SuppressWarnings("FutureReturnValueIgnored")
    protected void initFilterBean() {
        long every = Math.clamp(idleNanos / 10, TimeUnit.SECONDS.toNanos(1), TimeUnit.MINUTES.toNanos(1));
        watch.scheduleWithFixedDelay(this::stopIfIdle, every, every, TimeUnit.NANOSECONDS);
    }

    @Override
    public void destroy() {
        watch.shutdownNow();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        running.incrementAndGet();
        try {
            chain.doFilter(request, response);
        } finally {
            lastEnded.set(clock.getAsLong());
            running.decrementAndGet();
        }
    }

    boolean isIdle() {
        return running.get() == 0 && clock.getAsLong() - lastEnded.get() >= idleNanos;
    }

    private void stopIfIdle() {
        if (isIdle()) {
            log.info("No request in {}: stopping", Duration.ofNanos(idleNanos));
            watch.shutdown();
            stop.run();
        }
    }
}
