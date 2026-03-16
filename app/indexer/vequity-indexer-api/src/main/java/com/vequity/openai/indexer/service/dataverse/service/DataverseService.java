package com.vequity.openai.indexer.service.dataverse.service;

import com.vequity.openai.indexer.service.dataverse.client.DataverseClient;
import com.vequity.openai.indexer.service.dataverse.model.DataverseEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Simple Dataverse service.
 */
@Service
public class DataverseService {
    
    private static final Logger LOGGER = LoggerFactory.getLogger(DataverseService.class);
    
    private final DataverseClient dataverseClient;
    
    @Autowired
    public DataverseService(DataverseClient dataverseClient) {
        this.dataverseClient = dataverseClient;
    }
    
    /**
     * Test connection to Dataverse.
     */
    public Mono<Boolean> testConnection() {
        LOGGER.info("Testing Dataverse connection");
        return dataverseClient.testConnection();
    }
    
    /**
     * Get all entities from a table.
     */
    public Flux<DataverseEntity> getAllEntities(String tableName) {
        LOGGER.info("Getting all entities from table: {}", tableName);
        return dataverseClient.getAllEntities(tableName);
    }
    
    /**
     * Get entity by ID.
     */
    public Mono<DataverseEntity> getEntityById(String tableName, String entityId) {
        LOGGER.info("Getting entity {} from table: {}", entityId, tableName);
        return dataverseClient.getEntityById(tableName, entityId);
    }
}