// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.approaches;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class RAGResponse {
    private final String question;
    private final List<ContentSource> sources;
    private final String sourcesAsText;
    private final String answer;
    private final String prompt;
}
