package com.jagsits.financial.app;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What the shards of one run found, put together: the plans are dealt to classes that run in separate JVMs, so what a
 * check must find over every plan (a kind of plan reached, a least count) is written by each shard as lines to the
 * run's own directory, and read by the one that finds every shard's there.
 */
final class ShardLines {

    private ShardLines() {}

    /**
     * Writes this shard's lines to {@code dir} and gives every shard's, once each of the {@code shards} has written its
     * own; none until then, so a run of some of the shards asserts nothing.
     */
    static Optional<List<String>> ofEveryShard(Path dir, int shard, int shards, List<String> mine) throws IOException {
        Files.createDirectories(dir);
        var written = dir.resolve("shard-" + shard + ".tmp");
        Files.write(written, mine);
        Files.move(written, dir.resolve("shard-" + shard), StandardCopyOption.ATOMIC_MOVE);
        var all = new ArrayList<String>();
        for (int i = 0; i < shards; i++) {
            var file = dir.resolve("shard-" + i);
            if (!Files.exists(file)) {
                return Optional.empty();
            }
            all.addAll(Files.readAllLines(file));
        }
        return Optional.of(all);
    }
}
