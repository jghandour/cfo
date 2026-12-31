package com.jagsits.financial.app;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** Idle once no request has run for the time given, a request still running holding it up. */
class IdleShutdownTest implements WithAssertions {

    private static final long MINUTE = Duration.ofMinutes(1).toNanos();

    private final AtomicLong now = new AtomicLong();
    private final IdleShutdown idle = new IdleShutdown(Duration.ofMinutes(30), now::get, () -> {});

    @Test
    void isIdleOnlyOnceTheTimeHasPassedSinceTheLastRequest() throws Exception {
        now.set(29 * MINUTE);
        assertThat(idle.isIdle()).isFalse();
        idle.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), new MockFilterChain());
        now.set(30 * MINUTE);
        assertThat(idle.isIdle()).isFalse();
        now.set(59 * MINUTE);
        assertThat(idle.isIdle()).isTrue();
    }

    @Test
    void aRequestStillRunningHoldsItUp() throws Exception {
        var chain = new MockFilterChain(new jakarta.servlet.http.HttpServlet() {
            @Override
            protected void service(
                    jakarta.servlet.http.HttpServletRequest request,
                    jakarta.servlet.http.HttpServletResponse response) {
                now.set(90 * MINUTE);
                assertThat(idle.isIdle()).isFalse();
            }
        });
        idle.doFilter(new MockHttpServletRequest(), new MockHttpServletResponse(), chain);
        assertThat(idle.isIdle()).isFalse();
        now.set(120 * MINUTE);
        assertThat(idle.isIdle()).isTrue();
    }
}
