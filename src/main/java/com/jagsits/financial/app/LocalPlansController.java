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
 * Saved plans in the plans folder (not committed): listed, read, saved and deleted through the API. A file is a plain
 * name ending in .json.
 */
@RestController
// Built by WebBeanConfig with the folder (nothing is scanned), not autowired.
@SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
class LocalPlansController {

    private final LocalJsonFiles files;

    LocalPlansController(Path folder) {
        this.files = new LocalJsonFiles(folder, "plan");
    }

    /**
     * @param name the plan's own name; empty when it has none, or the file isn't a plan the page can read
     */
    @Builder(toBuilder = true)
    record LocalPlan(String file, @Nullable String name) {

        LocalPlan {
            requireNonNull(file);
        }
    }

    @Operation(
            summary = "Local plans",
            description = "The owner's plans saved in the plans folder (not committed): each file and the"
                    + " plan's own name.")
    @GetMapping("/api/v1/plans")
    public List<LocalPlan> plans() {
        return files.list().stream()
                .map(entry -> LocalPlan.builder()
                        .file(entry.file())
                        .name(entry.name())
                        .build())
                .toList();
    }

    @ApiResponse(responseCode = "404", description = "No such plan", content = @Content)
    @Operation(
            summary = "Get a local plan",
            description = "Returns the saved plan with the given file name from the plans folder. The file is a plain"
                    + " name ending in .json. 404 when no such plan exists.")
    @GetMapping("/api/v1/plans/{file}")
    public ResponseEntity<JsonNode> plan(@PathVariable String file) {
        return files.get(file);
    }

    /** Written beside the file first and moved over it, so a failed write leaves the old plan whole. */
    @Operation(
            summary = "Save a local plan",
            description = "Saves a plan as a file in the plans folder, written beside the file first and"
                    + " moved over it, so a failed write leaves the old plan whole. The file is a plain"
                    + " name ending in .json.")
    @PutMapping("/api/v1/plans/{file}")
    public void save(@PathVariable String file, @RequestBody JsonNode plan) {
        files.save(file, plan);
    }

    @ApiResponse(responseCode = "204", description = "The plan is deleted")
    @ApiResponse(responseCode = "404", description = "No such plan", content = @Content)
    @Operation(
            summary = "Delete a local plan",
            description = "Deletes the saved plan with the given file name from the plans folder. The file is a plain"
                    + " name ending in .json. 404 when no such plan exists.")
    @DeleteMapping("/api/v1/plans/{file}")
    public ResponseEntity<Void> delete(@PathVariable String file) {
        return files.delete(file);
    }
}
