// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.approaches;

import lombok.Data;

@Data
public class ContentSource {

    private String sourceName;
    private String sourceContent;
    private final boolean noNewLine;

    public ContentSource(String sourceName, String sourceContent, Boolean noNewLine) {
        this.noNewLine = noNewLine;
        this.sourceName = sourceName;
        buildContent(sourceContent);
    }

    public ContentSource(String sourceName, String sourceContent) {
        this(sourceName, sourceContent, true);
    }

    private void buildContent(String sourceContent) {
        if (this.noNewLine) {
            this.sourceContent = sourceContent.replace("\n", "");
        }
    }
}
