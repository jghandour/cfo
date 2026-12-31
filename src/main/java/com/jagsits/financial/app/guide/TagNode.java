package com.jagsits.financial.app.guide;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.commonmark.node.CustomNode;

/** A tag in the text. */
@Getter
@RequiredArgsConstructor
final class TagNode extends CustomNode {

    private final GuideTag tag;
}
