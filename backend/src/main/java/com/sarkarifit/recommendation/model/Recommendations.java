package com.sarkarifit.recommendation.model;

import com.sarkarifit.common.api.PageResponse;
import java.time.LocalDate;
import java.util.List;

public record Recommendations(PageResponse<RecommendedJob> jobs, List<String> missingProfileFields,
        Long profileVersion, LocalDate evaluatedOn, boolean shortlistTruncated) {}
