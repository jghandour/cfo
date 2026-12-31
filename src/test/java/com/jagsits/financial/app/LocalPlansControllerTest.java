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

class LocalPlansControllerTest implements WithAssertions {

    @TempDir
    Path folder;

    @Test
    void savesReadsListsAndDeletesAPlan() throws IOException {
        var controller = new LocalPlansController(folder.resolve("plans"));
        assertThat(controller.plans()).isEmpty();
        assertThat(controller.plan("retire-early.json").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(controller.delete("retire-early.json").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        controller.save("retire-early.json", Json.mapper().readTree("{\"name\": \"Retire early\"}"));
        controller.save("no-name.json", Json.mapper().readTree("{}"));
        Files.writeString(folder.resolve("plans/notes.md"), "not a plan");

        assertThat(controller.plans())
                .containsExactly(
                        LocalPlansController.LocalPlan.builder()
                                .file("no-name.json")
                                .build(),
                        LocalPlansController.LocalPlan.builder()
                                .file("retire-early.json")
                                .name("Retire early")
                                .build());

        var loaded = controller.plan("retire-early.json");
        assertThat(loaded.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(loaded.getBody()).isNotNull();
        assertThat(loaded.getBody().get("name").asString()).isEqualTo("Retire early");

        assertThat(controller.delete("retire-early.json").getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(controller.plan("retire-early.json").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(controller.plans())
                .containsExactly(LocalPlansController.LocalPlan.builder()
                        .file("no-name.json")
                        .build());
    }

    @Test
    void refusesAFileOutsideTheFolderOrNotAPlan() {
        var controller = new LocalPlansController(folder);
        assertThatThrownBy(() -> controller.plan("../escape.json"))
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
        assertThatThrownBy(() -> controller.save("../escape.json", Json.mapper().readTree("{}")))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("file"));
        assertThatThrownBy(() -> controller.save("plan.txt", Json.mapper().readTree("{}")))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("file"));
        assertThatThrownBy(() -> controller.save("plan.json", Json.mapper().readTree("[]")))
                .isInstanceOfSatisfying(
                        InvalidRequestException.class,
                        e -> assertThat(e.getErrors())
                                .extracting(ValidationError::field)
                                .containsExactly("plan"));
    }

    @Test
    void plansAreExposedOnlyThroughTheController() {
        var runner = new ApplicationContextRunner()
                .withUserConfiguration(WebBeanConfig.class)
                .withBean(SalesTaxNames.class, () -> Map::of)
                .withBean(JsonMapper.class, Json::mapper);

        runner.run(context -> {
            assertThat(context).hasSingleBean(LocalPlansController.class);
            assertThat(context).doesNotHaveBean("localPlans");
        });
    }

    @Test
    void disabledWhenPlansPropertyIsFalse() {
        var runner = new ApplicationContextRunner()
                .withUserConfiguration(WebBeanConfig.class)
                .withBean(SalesTaxNames.class, () -> Map::of)
                .withBean(JsonMapper.class, Json::mapper)
                .withPropertyValues("financial.plans.enabled=false");

        runner.run(context -> assertThat(context).doesNotHaveBean(LocalPlansController.class));
    }

    @Test
    void usesConfiguredPlansFolder() {
        Path custom = folder.resolve("custom-plans");
        var runner = new ApplicationContextRunner()
                .withUserConfiguration(WebBeanConfig.class)
                .withBean(SalesTaxNames.class, () -> Map::of)
                .withBean(JsonMapper.class, Json::mapper)
                .withPropertyValues("financial.plans.folder=" + custom);

        runner.run(context -> {
            var controller = context.getBean(LocalPlansController.class);
            controller.save("mounted.json", Json.mapper().readTree("{\"name\": \"Mounted\"}"));
            assertThat(custom.resolve("mounted.json")).isRegularFile();
        });
    }
}
