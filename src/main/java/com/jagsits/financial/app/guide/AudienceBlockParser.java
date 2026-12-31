package com.jagsits.financial.app.guide;

import lombok.RequiredArgsConstructor;
import org.commonmark.node.Block;
import org.commonmark.parser.block.AbstractBlockParser;
import org.commonmark.parser.block.AbstractBlockParserFactory;
import org.commonmark.parser.block.BlockContinue;
import org.commonmark.parser.block.BlockStart;
import org.commonmark.parser.block.MatchedBlockParser;
import org.commonmark.parser.block.ParserState;

@RequiredArgsConstructor
final class AudienceBlockParser extends AbstractBlockParser {

    private static final String FENCE = ":::";

    private final AudienceBlock block;

    @Override
    public Block getBlock() {
        return block;
    }

    @Override
    public boolean isContainer() {
        return true;
    }

    @Override
    public boolean canContain(Block childBlock) {
        return true;
    }

    @Override
    public BlockContinue tryContinue(ParserState state) {
        if (state.getIndent() < 4 && rest(state).equals(FENCE)) {
            return BlockContinue.finished();
        }
        return BlockContinue.atIndex(state.getIndex());
    }

    private static String rest(ParserState state) {
        var line = state.getLine().getContent();
        return line.subSequence(state.getNextNonSpaceIndex(), line.length())
                .toString()
                .strip();
    }

    static final class Factory extends AbstractBlockParserFactory {

        @Override
        public BlockStart tryStart(ParserState state, MatchedBlockParser matchedBlockParser) {
            if (state.getIndent() >= 4 || !rest(state).startsWith(FENCE + " ")) {
                return BlockStart.none();
            }
            var name = rest(state).substring(FENCE.length()).strip();
            return switch (name) {
                case "page" -> start(AudienceBlock.Audience.PAGE, state);
                case "api" -> start(AudienceBlock.Audience.API, state);
                default -> BlockStart.none();
            };
        }

        private static BlockStart start(AudienceBlock.Audience audience, ParserState state) {
            return BlockStart.of(new AudienceBlockParser(new AudienceBlock(audience)))
                    .atIndex(state.getLine().getContent().length());
        }
    }
}
