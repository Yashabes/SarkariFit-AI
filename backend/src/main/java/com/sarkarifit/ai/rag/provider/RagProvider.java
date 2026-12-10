package com.sarkarifit.ai.rag.provider;

import com.sarkarifit.ai.rag.model.Chat.EligibilitySummary;
import com.sarkarifit.ai.rag.model.Chat.Language;
import com.sarkarifit.ai.rag.model.Chat.Outcome;
import java.util.List;

public interface RagProvider {

    List<float[]> embed(List<String> texts);

    Output answer(Input input);

    record Input(Language language, String question, List<String> earlierQuestions,
            List<Evidence> evidence, EligibilitySummary eligibility) {}

    record Evidence(int id, String section, String excerpt) {}

    record Output(Outcome outcome, String text, List<Reference> references) {}

    record Reference(int evidenceId, String quote) {}
}
