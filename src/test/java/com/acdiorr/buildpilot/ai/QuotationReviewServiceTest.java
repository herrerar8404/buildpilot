package com.acdiorr.buildpilot.ai;

import com.acdiorr.buildpilot.dto.QuotationCoverage.Disposition;
import com.acdiorr.buildpilot.dto.QuotationCoverage.Entry;
import com.acdiorr.buildpilot.dto.QuotationCoverage.Scope;
import com.acdiorr.buildpilot.dto.QuotationCoverage.Status;
import com.acdiorr.buildpilot.dto.QuotationRoomDto;
import com.acdiorr.buildpilot.dto.QuotationRoomDto.Element;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class QuotationReviewServiceTest {
    private final QuotationReviewInventory inventory = mock(QuotationReviewInventory.class);
    private final ChatModel model = mock(ChatModel.class);
    private final QuotationReviewService service =
        new QuotationReviewService(inventory, new QuotationReviewAi(ChatClient.create(model)), JsonMapper.builder().build());

    @BeforeEach
    void setModelOptions() {
        when(model.getOptions()).thenReturn(OpenAiChatOptions.builder().model("test-model").build());
    }

    @Test
    void reviewsLowerLevelWallsWithoutFinishesAndUsesBackendData() {
        loadInventory();
        respond("""
            {"outcome":"REVIEW", "matches":[41], "exclusions":[42], "question":""}
            """);

        var result = service.review(7, "Quiero cotizar los muros de planta baja sin acabados. ¿Qué me falta?");

        assertThat(result.matches()).singleElement().satisfies(part -> {
            assertThat(part.elementId()).isEqualTo(41);
            assertThat(part.level()).isEqualTo("Planta baja");
            assertThat(part.space()).isEqualTo("Sala");
            assertThat(part.quantity()).isEqualByComparingTo("12.75");
            assertThat(part.unit()).isEqualTo("M2");
            assertThat(part.materialCost()).isEqualByComparingTo("1420.50");
            assertThat(part.status()).isEqualTo(Status.PENDING);
            assertThat(part.pending()).contains("Define si requiere mano de obra.", "Define si requiere equipo.");
        });
        assertThat(result.exclusions()).singleElement().satisfies(part -> {
            assertThat(part.elementId()).isEqualTo(42);
            assertThat(part.status()).isEqualTo(Status.EXCLUDED);
        });
        var prompt = ArgumentCaptor.forClass(Prompt.class);
        verify(model).call(prompt.capture());
        assertThat(prompt.getValue().getUserMessage().getText())
            .contains("Planta baja", "Planta alta", "Acabado de muro")
            .doesNotContain("1420.50", "12.75");
        verify(inventory).read(7L);
    }

    @Test
    void asksAQuestionWhenTheModelReportsAnAmbiguousScope() {
        loadInventory();
        respond("""
            {"outcome":"CLARIFY", "matches":[], "exclusions":[], "question":"¿De qué planta quieres cotizar los muros?"}
            """);

        var result = service.review(7, "Cotiza los muros de la planta.");

        assertThat(result.outcome()).isEqualTo(QuotationReviewAi.Outcome.CLARIFY);
        assertThat(result.question()).isEqualTo("¿De qué planta quieres cotizar los muros?");
        assertThat(result.matches()).isEmpty();
        assertThat(result.exclusions()).isEmpty();
    }

    @Test
    void rejectsUnknownIdsAndConflictingClassifications() {
        loadInventory();
        for (String answer : List.of(
            """
            {"outcome":"REVIEW", "matches":[41,999], "exclusions":[], "question":""}
            """,
            """
            {"outcome":"REVIEW", "matches":[41], "exclusions":[41], "question":""}
            """
        )) {
            respond(answer);
            assertThatThrownBy(() -> service.review(7, "Revisa los muros."))
                .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                    assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(error.getReason()).contains("referencias inválidas").doesNotContain("999");
                });
        }
    }

    @Test
    void refusesToLoadTheInventoryWhenTheProviderIsDisabled() {
        var disabled = new QuotationReviewService(inventory, new QuotationReviewAi(null), JsonMapper.builder().build());

        assertThat(disabled.available()).isFalse();
        assertThatThrownBy(() -> disabled.review(7, "Muros"))
            .isInstanceOfSatisfying(ResponseStatusException.class,
                error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        verifyNoInteractions(inventory, model);
    }

    private void respond(String answer) {
        when(model.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage(answer)))));
    }

    private void loadInventory() {
        var lower = new QuotationRoomDto(1L, "Sala", 1L, "Planta baja", new BigDecimal("1420.50"), List.of(
            new Element(41L, "Cuerpo de muro", "WALL", new BigDecimal("12.75"), "M2", new BigDecimal("1420.50"), List.of()),
            new Element(42L, "Acabado de muro", "WALL_FINISH", new BigDecimal("12.75"), "M2", BigDecimal.ZERO, List.of())
        ));
        var upper = new QuotationRoomDto(2L, "Recámara", 2L, "Planta alta", BigDecimal.ZERO, List.of(
            new Element(43L, "Cuerpo de muro", "WALL", BigDecimal.TEN, "M2", BigDecimal.ZERO, List.of())
        ));
        var scope = new Scope("Obra gris", List.of(
            new Entry(41L, Disposition.INCLUDED, null, new BigDecimal("12.75"), true, null, null),
            new Entry(42L, Disposition.EXCLUDED, "Sin acabados", null, null, null, null)
        ));
        when(inventory.read(7L)).thenReturn(QuotationReviewInventory.collect(List.of(lower, upper), scope));
    }
}
