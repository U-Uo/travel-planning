package com.looptrip;

import java.util.List;

public record BasicReviewResult(boolean passed, List<String> problems) {
    public BasicReviewResult {
        problems = List.copyOf(problems);
    }
}
