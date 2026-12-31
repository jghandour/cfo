package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.Builder;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

/**
 * Shared local JSON file store for plain {@code .json} files in a git-ignored directory (plans or corporate books).
 * Symlinks are ignored on read and delete; writes go to a temp file in the same directory and move atomically into
 * place.
 */
final class LocalJsonFiles {

    private static final Pattern FILE = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*\\.json");

    private final Path folder;
    private final String bodyField;

    LocalJsonFiles(Path folder, String bodyField) {
        this.folder = requireNonNull(folder);
        this.bodyField = requireNonNull(bodyField);
    }

    @Builder(toBuilder = true)
    record Entry(String file, @Nullable String name) {
        Entry {
            requireNonNull(file);
        }
    }

    List<Entry> list() {
        if (!Files.isDirectory(folder)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .map(path -> path.getFileName().toString())
                    .filter(file -> FILE.matcher(file).matches())
                    .sorted()
                    .map(file -> Entry.builder()
                            .file(file)
                            .name(name(folder.resolve(file)))
                            .build())
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    ResponseEntity<JsonNode> get(String file) {
        validateFile(file);
        Path path = folder.resolve(file);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(Json.mapper().readTree(path.toFile()));
    }

    void save(String file, @Nullable JsonNode body) {
        var errors = new ArrayList<ValidationError>();
        if (!FILE.matcher(file).matches()) {
            errors.add(ValidationError.of("file", "must be a plain name ending in .json"));
        }
        if (body == null || !body.isObject()) {
            errors.add(ValidationError.of(bodyField, "must be a JSON object"));
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        try {
            Files.createDirectories(folder);
            Path written = Files.createTempFile(folder, file, ".tmp");
            try {
                Files.writeString(
                        written, Json.mapper().writerWithDefaultPrettyPrinter().writeValueAsString(body) + "\n");
                Files.move(
                        written,
                        folder.resolve(file),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } finally {
                Files.deleteIfExists(written);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    ResponseEntity<Void> delete(String file) {
        validateFile(file);
        Path path = folder.resolve(file);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            return ResponseEntity.notFound().build();
        }
        try {
            return Files.deleteIfExists(path)
                    ? ResponseEntity.noContent().build()
                    : ResponseEntity.notFound().build();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void validateFile(String file) {
        if (!FILE.matcher(file).matches()) {
            throw new InvalidRequestException(
                    List.of(ValidationError.of("file", "must be a plain name ending in .json")));
        }
    }

    private static @Nullable String name(Path path) {
        try {
            var name = Json.mapper().readTree(path.toFile()).get("name");
            return name != null && name.isString() ? name.asString() : null;
        } catch (RuntimeException _) {
            return null;
        }
    }
}
