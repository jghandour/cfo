package com.jagsits.financial.app;

import static java.util.Objects.requireNonNull;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import java.nio.file.Path;
import java.util.List;
import lombok.Builder;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/**
 * Saved corporate books in the books folder (not committed): listed, read, saved and deleted through the API. A file
 * is a plain name ending in .json.
 */
@RestController
// Built by WebBeanConfig with the folder (nothing is scanned), not autowired.
@SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
class LocalBooksController {

    private final LocalJsonFiles files;

    LocalBooksController(Path folder) {
        this.files = new LocalJsonFiles(folder, "books");
    }

    /**
     * @param name the books file's own name; empty when it has none, or the file isn't readable JSON
     */
    @Builder(toBuilder = true)
    record LocalBook(String file, @Nullable String name) {

        LocalBook {
            requireNonNull(file);
        }
    }

    @Operation(
            summary = "Local corporate books",
            description = "The owner's corporate books saved in the books folder (not committed): each file and its"
                    + " own name.")
    @GetMapping("/api/v1/books")
    public List<LocalBook> books() {
        return files.list().stream()
                .map(entry -> LocalBook.builder()
                        .file(entry.file())
                        .name(entry.name())
                        .build())
                .toList();
    }

    @ApiResponse(responseCode = "404", description = "No such books file", content = @Content)
    @Operation(
            summary = "Get local corporate books",
            description = "Returns the saved corporate books with the given file name from the books folder. The file"
                    + " is a plain name ending in .json. 404 when no such file exists.")
    @GetMapping("/api/v1/books/{file}")
    public ResponseEntity<JsonNode> book(@PathVariable String file) {
        return files.get(file);
    }

    /** Written beside the file first and moved over it, so a failed write leaves the old file whole. */
    @Operation(
            summary = "Save local corporate books",
            description = "Saves corporate books as a file in the books folder, written beside the file first and"
                    + " moved over it, so a failed write leaves the old file whole. The file is a plain name ending"
                    + " in .json.")
    @PutMapping("/api/v1/books/{file}")
    public void save(@PathVariable String file, @RequestBody JsonNode books) {
        files.save(file, books);
    }

    @ApiResponse(responseCode = "204", description = "The books file is deleted")
    @ApiResponse(responseCode = "404", description = "No such books file", content = @Content)
    @Operation(
            summary = "Delete local corporate books",
            description = "Deletes the saved corporate books with the given file name from the books folder. The file"
                    + " is a plain name ending in .json. 404 when no such file exists.")
    @DeleteMapping("/api/v1/books/{file}")
    public ResponseEntity<Void> delete(@PathVariable String file) {
        return files.delete(file);
    }
}
