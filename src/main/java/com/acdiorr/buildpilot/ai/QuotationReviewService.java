package com.acdiorr.buildpilot.ai;

import com.acdiorr.buildpilot.ai.QuotationReviewAi.Outcome;
import com.acdiorr.buildpilot.ai.QuotationReviewInventory.Part;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
class QuotationReviewService {
    record Review(Outcome outcome, List<Part> matches, List<Part> exclusions, String question, List<String> projectPending) {}
    record ModelPart(long elementId, String name, String level, String space, String type, String recipe, List<String> work) {}
    record ModelInput(String request, List<ModelPart> inventory) {}

    private final QuotationReviewInventory inventory;
    private final QuotationReviewAi ai;
    private final ObjectMapper json;

    boolean available() { return ai.available(); }

    Review review(long projectId, String request) {
        if (!available()) throw QuotationReviewAi.unavailable();
        // Finish the read-only transaction before calling the model.
        var data = inventory.read(projectId);
        if (data.parts().isEmpty()) {
            return new Review(Outcome.REVIEW, List.of(), List.of(), "", data.pending());
        }
        var modelInput = new ModelInput(request.strip(), data.parts().stream().map(p ->
            new ModelPart(p.elementId(), p.name(), p.level(), p.space(), p.type(), p.recipe(), p.recipeWorks())).toList());
        if (modelInput.inventory().size() > 500) throw tooLarge();
        String prompt = json.writeValueAsString(modelInput);
        if (prompt.length() > 80_000) throw tooLarge();
        var answer = ai.classify(prompt);

        var lookup = new LinkedHashMap<Long, Part>();
        data.parts().forEach(part -> lookup.put(part.elementId(), part));
        if (answer == null || answer.outcome() == null || answer.matches() == null || answer.exclusions() == null)
            throw invalid();
        if (answer.outcome() == Outcome.CLARIFY) {
            String question = answer.question();
            if (question == null || question.isBlank() || question.length() > 500
                || !answer.matches().isEmpty() || !answer.exclusions().isEmpty()) throw invalid();
            return new Review(Outcome.CLARIFY, List.of(), List.of(), question.strip(), List.of());
        }
        if (answer.question() != null && !answer.question().isBlank()) throw invalid();
        var seen = new HashSet<Long>();
        return new Review(Outcome.REVIEW, resolve(answer.matches(), lookup, seen),
            resolve(answer.exclusions(), lookup, seen), "", data.pending());
    }

    private List<Part> resolve(List<Long> ids, Map<Long, Part> lookup, HashSet<Long> seen) {
        if (ids.size() > lookup.size()) throw invalid();
        for (Long id : ids) if (!lookup.containsKey(id) || !seen.add(id)) throw invalid();
        return ids.stream().map(lookup::get).toList();
    }

    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY,
            "La IA devolvió referencias inválidas. Intenta otra consulta o revisa la cotización directamente.");
    }

    private ResponseStatusException tooLarge() {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,
            "El inventario de este proyecto supera el tamaño admitido para la revisión con IA.");
    }
}
