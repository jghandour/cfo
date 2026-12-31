package com.jagsits.financial.app.guide;

import java.util.Set;
import org.commonmark.parser.beta.InlineContentParser;
import org.commonmark.parser.beta.InlineContentParserFactory;
import org.commonmark.parser.beta.InlineParserState;
import org.commonmark.parser.beta.ParsedInline;

/** Reads a {@link GuideTag} where a brace starts one, and leaves the brace as text where none does. */
final class TagInlineParser implements InlineContentParser {

    @Override
    public ParsedInline tryParse(InlineParserState state) {
        var scanner = state.scanner();
        var start = scanner.position();
        var text = new StringBuilder();
        int depth = 0;
        while (scanner.hasNext() && text.length() < GuideTag.LONGEST) {
            char c = scanner.peek();
            scanner.next();
            text.append(c);
            if (c == '\\' && scanner.hasNext()) {
                text.append(scanner.peek());
                scanner.next();
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                break;
            }
        }
        var match = GuideTag.parse(text, 0);
        if (match.isPresent() && match.get().end() == text.length()) {
            return ParsedInline.of(new TagNode(match.get().tag()), scanner.position());
        }
        scanner.setPosition(start);
        return ParsedInline.none();
    }

    static final class Factory implements InlineContentParserFactory {

        @Override
        public Set<Character> getTriggerCharacters() {
            return Set.of('{');
        }

        @Override
        public InlineContentParser create() {
            return new TagInlineParser();
        }
    }
}
