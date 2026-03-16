package com.vequity.openai.indexer.langchain4j.providers;

import com.vequity.openai.indexer.langchain4j.PipelineContext;
import dev.langchain4j.data.document.DocumentSplitter;

public interface DocumentSplitterProvider {



    public DocumentSplitter getSplitter(PipelineContext ctx) ;
}
