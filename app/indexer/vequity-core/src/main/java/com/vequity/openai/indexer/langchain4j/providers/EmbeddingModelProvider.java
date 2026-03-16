package com.vequity.openai.indexer.langchain4j.providers;

import com.vequity.openai.indexer.langchain4j.PipelineContext;
import dev.langchain4j.model.embedding.EmbeddingModel;

public interface EmbeddingModelProvider {


    public EmbeddingModel getEmbeddingModel(PipelineContext ctx) ;
}
