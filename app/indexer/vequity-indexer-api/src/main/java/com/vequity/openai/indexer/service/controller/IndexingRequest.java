package com.vequity.openai.indexer.service.controller;

import com.vequity.openai.indexer.langchain4j.IndexingMetadata;

import java.util.List;

public record IndexingRequest(String fileOrUrlpath, List<IndexingMetadata> metadata) {
}
