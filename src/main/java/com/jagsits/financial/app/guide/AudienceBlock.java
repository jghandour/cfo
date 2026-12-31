package com.jagsits.financial.app.guide;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.commonmark.node.CustomBlock;

/** {@code ::: page} or {@code ::: api} to {@code :::}: text for the pages or for the API's readers only. */
@Getter
@RequiredArgsConstructor
final class AudienceBlock extends CustomBlock {

    enum Audience {
        PAGE,
        API
    }

    private final Audience audience;
}
