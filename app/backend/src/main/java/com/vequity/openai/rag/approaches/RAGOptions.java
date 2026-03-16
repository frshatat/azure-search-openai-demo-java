// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.approaches;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class RAGOptions {
    private RetrievalMode retrievalMode;
    private boolean semanticRanker;
    private boolean semanticCaptions;
    private boolean suggestFollowupQuestions;
    private String excludeCategory;
    private String promptTemplate;
    private Integer top;
    private String threadId;
    @Builder.Default
    private float minimumSearchScore = 0.5f;
    @Builder.Default
    private float minimumRerankerScore = 0.5f;
    @Builder.Default
    private double temperature = 0.3f;

    public static class RAGOptionsBuilder {
        public RAGOptionsBuilder retrievialMode(String retrievialMode) {
            this.retrievalMode = RetrievalMode.valueOf(retrievialMode);
            return this;
        }
    }
}
