package dev.legacywhisperer;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.legacywhisperer.web.AnalyzeController;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class AiGuardTest {

    // The guard runs before the service or workspace are touched, so nulls are fine here.
    private final AnalyzeController controller = new AnalyzeController(null, null);

    @Test
    void aiModeIsRefusedWithoutTheConfirmationHeader() {
        assertThatThrownBy(() -> controller.report("sample-legacy", true, null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> org.assertj.core.api.Assertions.assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void aWrongHeaderValueIsRefusedToo() {
        assertThatThrownBy(() -> controller.report("sample-legacy", true, "true"))
                .isInstanceOf(ResponseStatusException.class);
    }
}
