package com.sarkarifit.ai.summary.provider;

import com.sarkarifit.ai.summary.model.Summary.ChangeKind;
import com.sarkarifit.ai.summary.model.Summary.Kind;
import com.sarkarifit.ai.summary.model.Summary.Language;
import com.sarkarifit.ai.summary.model.Summary.Mode;
import com.sarkarifit.ai.summary.model.Summary.Side;
import java.util.List;

public interface SummaryProvider {

    Mapping map(String model, Chunk input);
    Reduction reduce(String model, Group input);
    Comparison compare(String model, Group input);

    record Chunk(Mode mode, Language language, Side side, int page, String section, String text) {}
    record Mapping(List<Draft> findings) {}
    record Draft(Kind kind, String text, String quote) {}
    record Group(Mode mode, Language language, int limit, List<Item> findings) {}
    record Item(int id, Side side, Kind kind, String section, String text, String quote) {}
    record Reduction(List<Integer> selected) {}
    record Comparison(List<DraftChange> changes) {}
    record DraftChange(ChangeKind kind, String text, List<Integer> references) {}
}
