package com.jagsits.financial.app;

import com.jagsits.financial.common.Json;
import com.jagsits.financial.common.validation.InvalidRequestException;
import com.jagsits.financial.common.validation.ValidationError;
import com.jagsits.financial.hst.SalesTaxNames;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.assertj.core.api.WithAssertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.json.JsonMapper;

class LocalBooksControllerTest implements WithAssertions {

    @Test
    void listsReadsOverwritesAndDeletesBooks(@TempDir Path folder) throws IOException {
        var controller = new LocalBooksController(folder);
        assertThat(controller.books()).isEmpty();

        Files.writeString(folder.resolve("notes.txt"), "ignored");
        Files.writeString(folder.resolve("broken.json"), "{not-json");
        Files.writeString(folder.resolve("unnamed.json"), "{}");

        controller.save("holdco-2026.json", Json.mapper().readTree("{\"name\": \"HoldCo 2026\", \"year\": 2026}"));

        assertThat(controller.books())
                .containsExactly(
                        LocalBooksController.LocalBook.builder()
                                .file("broken.json")
                                .name(null)
                                .build(),
                        LocalBooksController.LocalBook.builder()
                                .file("holdco-2026.json")
                                .name("HoldCo 2026")
                                .build(),
                        LocalBooksController.LocalBook.builder()
                                .file("unnamed.json")
                                .name(null)
                                .build());

        controller.save("holdco-2026.json", Json.mapper().readTree("{\"name\": \"HoldCo 2026 Revised\"}"));
        var fetched = controller.book("holdco-2026.json");
        assertThat(fetched.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fetched.getBody()).isNotNull();
        assertThat(fetched.getBody().get("name").asString()).isEqualTo("HoldCo 2026 Revised");

        assertThat(controller.book("missing.json").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(controller.delete("holdco-2026.json").getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(controller.delete("holdco-2026.json").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void ignoresSymlinks(@TempDir Path dir) throws IOException {
        Path folder = Files.createDirectory(dir.resolve("books"));
        Path outside = Files.writeString(dir.resolve("secret.json"), "{\"name\": \"Secret\"}");
        Files.createSymbolicLink(folder.resolve("link.json"), outside);

        var controller = new LocalBooksController(folder);
        assertThat(controller.books()).isEmpty();
        assertThat(controller.book("link.json").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(controller.delete("link.json").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void rejectsInvalidNamesAndNonObjectBodies(@TempDir Path folder) {
        var controller = new LocalBooksController(folder);

        assertThatThrownBy(() -> controller.book("../escape.json"))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("file"));
        assertThatThrownBy(() -> controller.delete("../escape.json"))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("file"));
        assertThatThrownBy(() -> controller.save("../escape.json", Json.mapper().readTree("[]")))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactlyInAnyOrder("file", "books"));
        assertThatThrownBy(() -> controller.save("bad.txt", Json.mapper().readTree("{}")))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("file"));
        assertThatThrownBy(() -> controller.save("holdco.json", Json.mapper().readTree("[]")))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("books"));
    }

    @Test
    void booksAreExposedOnlyWhenEnabled(@TempDir Path customFolder) {
        var runner = new ApplicationContextRunner()
                .withUserConfiguration(WebBeanConfig.class)
                .withBean(SalesTaxNames.class, () -> Map::of)
                .withBean(JsonMapper.class, Json::mapper);

        runner.run(context -> assertThat(context).hasSingleBean(LocalBooksController.class));

        runner.withPropertyValues("financial.books.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(LocalBooksController.class));

        runner.withPropertyValues("financial.books.folder=" + customFolder).run(context -> {
            var controller = context.getBean(LocalBooksController.class);
            controller.save("corp.json", Json.mapper().readTree("{\"name\": \"Corp\"}"));
            assertThat(customFolder.resolve("corp.json")).isRegularFile();
        });
    }
}
