package com.vequity.openai.indexer.service.controller;

import com.vequity.openai.indexer.service.langchain4j.Langchain4JIndexerService;

import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.store.embedding.azure.search.AzureAiSearchEmbeddingStore;
import dev.langchain4j.store.embedding.filter.comparison.IsEqualTo;

import org.slf4j.Logger;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.vequity.openai.indexer.service.dataverse.service.DataverseService;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/index")
public class IndexController {
    private static final Logger LOGGER = org.slf4j.LoggerFactory.getLogger(IndexController.class);
    private final Langchain4JIndexerService indexerService;
    private final AzureAiSearchEmbeddingStore azureAiSearchEmbeddingStore;
    private final DataverseService dataverseService;

    public IndexController(Langchain4JIndexerService indexerService, 
    AzureAiSearchEmbeddingStore azureAiSearchEmbeddingStore,
    DataverseService dataverseService) {
        this.indexerService = indexerService;
        this.azureAiSearchEmbeddingStore = azureAiSearchEmbeddingStore;
        this.dataverseService = dataverseService;
    }

    @PostMapping("/add")
    public ResponseEntity<?> addFile(@RequestBody IndexingRequest request) {

        LOGGER.info("Received request to index file or URL: {}", request.fileOrUrlpath());

        Metadata indexingMetadata = new Metadata();
        if (request.metadata() != null) {
            request.metadata().forEach(m -> indexingMetadata.put(m.key(), m.value()));
        }

        // Use Langchain4JIndexerService to index the file or URL
        indexerService.index(request.fileOrUrlpath(), indexingMetadata);


        return ResponseEntity.ok().build();
    }

    @PostMapping("/delete")
    public ResponseEntity<?> deletefile(@RequestBody IndexingRequest request) {
        LOGGER.info("Received request to delete index for: {}", request.fileOrUrlpath());


        IsEqualTo filter = new IsEqualTo("file_path", request.fileOrUrlpath());
        azureAiSearchEmbeddingStore.removeAll(filter);
        LOGGER.info("Index successfully removed for {}", request.fileOrUrlpath());
        return ResponseEntity.ok().build();
    }

    @GetMapping("/health")
    public ResponseEntity<String> healthCheck() {
        return this.dataverseService.testConnection()
            .map(isConnected -> {
                if (isConnected) {
                    return ResponseEntity.ok("Dataverse connection is healthy");
                } else {
                    return ResponseEntity.status(503).body("Dataverse connection is unhealthy");
                }
            })
            .onErrorResume(error -> {
                LOGGER.error("Error during health check: {}", error.getMessage());
                return Mono.just(ResponseEntity.status(500).body("Error during health check: " + error.getMessage()));
            })
            .block();
    }

    @GetMapping("/getAllEntitiesForAccount")
    public ResponseEntity<String> getAllEntities() {
        return this.dataverseService.getAllEntities("account")
                .collectList()
                .map(entities -> {
                    if (entities.isEmpty()) {
                        return ResponseEntity.ok("No entities found in Dataverse");
                    } else {
                        return ResponseEntity.ok("Retrieved " + entities.size() + " entities from Dataverse");
                    }
                })
                .onErrorResume(error -> {
                    LOGGER.error("Error during health check: {}", error.getMessage());
                    return Mono.just(ResponseEntity.status(500).body("Error during health check: " + error.getMessage()));
                })
                .block();
    }

}

