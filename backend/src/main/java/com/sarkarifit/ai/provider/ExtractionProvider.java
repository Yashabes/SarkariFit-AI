package com.sarkarifit.ai.provider;

import java.util.List;

public interface ExtractionProvider {

    String name();

    String model();

    String extract(String model, List<SourcePage> pages);

    record SourcePage(int page, String text) {}
}
