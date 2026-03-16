package com.vequity.openai.indexer.service.dataverse.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vequity.openai.indexer.service.dataverse.config.DataverseConfiguration;
import com.vequity.openai.indexer.service.dataverse.model.DataverseEntity;
import com.vequity.openai.indexer.service.dataverse.model.DataverseEntityCollection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

/**
 * Simple Dataverse client.
 */
@Component
public class DataverseClient {
    
    private static final Logger LOGGER = LoggerFactory.getLogger(DataverseClient.class);
    
    private final WebClient dataverseWebClient;
    private final DataverseConfiguration config;
    private final ObjectMapper objectMapper;
    
    @Autowired
    public DataverseClient(WebClient dataverseWebClient, 
                          DataverseConfiguration config,
                          ObjectMapper objectMapper) {
        this.dataverseWebClient = dataverseWebClient;
        this.config = config;
        this.objectMapper = objectMapper;
    }
    
    /**
     * Test connection to Dataverse.
     */
    public Mono<Boolean> testConnection() {
        return dataverseWebClient.get()
                .uri("/WhoAmI()")
                .exchangeToMono(response -> {
                    if (response.statusCode().is2xxSuccessful()) {
                        return response.bodyToMono(String.class).map(body -> true);
                    } else {
                        return response.bodyToMono(String.class)
                                .defaultIfEmpty("")
                                .flatMap(body -> {
                                    LOGGER.error("Dataverse testConnection failed: status={}, body={}",
                                            response.statusCode().value(), body);
                                    return Mono.just(false);
                                });
                    }
                })
                .onErrorResume(e -> {
                    LOGGER.error("Dataverse testConnection error: {}", e.getMessage(), e);
                    return Mono.just(false);
                });
    }
    
    /**
     * Get all entities from a table.
     */
    public Flux<DataverseEntity> getAllEntities(String tableName) {
        return getEntitiesRecursive("/" + tableName, tableName);
    }
    
    /**
     * Get entity by ID.
     */
    public Mono<DataverseEntity> getEntityById(String tableName, String entityId) {
        String url = "/" + tableName + "(" + entityId + ")";
        
        return dataverseWebClient.get()
            .uri(url)
            .retrieve()
            .bodyToMono(String.class)
            .map(response -> parseEntity(response, tableName))
            .onErrorReturn(new DataverseEntity(tableName));
    }
    
    // Private helper methods
    private Flux<DataverseEntity> getEntitiesRecursive(String url, String tableName) {
        return dataverseWebClient.get()
            .uri(url)
            .retrieve()
            .bodyToMono(String.class)
            .map(response -> parseEntityCollection(response, tableName))
            .flatMapMany(collection -> {
                Flux<DataverseEntity> currentPage = Flux.fromIterable(collection.getEntities());
                
                if (collection.hasNextPage()) {
                    String nextUrl = extractRelativeUrl(collection.getNextLink());
                    return currentPage.concatWith(getEntitiesRecursive(nextUrl, tableName));
                } else {
                    return currentPage;
                }
            });
    }
    
    private DataverseEntity parseEntity(String jsonResponse, String tableName) {
        try {
            JsonNode node = objectMapper.readTree(jsonResponse);
            DataverseEntity entity = new DataverseEntity(tableName);
            
            // Parse attributes
            Map<String, Object> attributes = new HashMap<>();
            node.fields().forEachRemaining(entry -> {
                String key = entry.getKey();
                if (!key.startsWith("@odata")) {
                    attributes.put(key, parseJsonNodeValue(entry.getValue()));
                }
            });
            entity.setAttributes(attributes);
            
            // Set ID from primary key field
            String primaryKeyField = findPrimaryKeyField(attributes);
            if (primaryKeyField != null) {
                entity.setId(attributes.get(primaryKeyField).toString());
            }
            
            return entity;
        } catch (Exception e) {
            LOGGER.error("Error parsing entity: {}", e.getMessage());
            return new DataverseEntity(tableName);
        }
    }
    
    private DataverseEntityCollection parseEntityCollection(String jsonResponse, String tableName) {
        try {
            JsonNode root = objectMapper.readTree(jsonResponse);
            DataverseEntityCollection collection = new DataverseEntityCollection();
            
            if (root.has("@odata.nextLink")) {
                collection.setNextLink(root.get("@odata.nextLink").asText());
            }
            
            if (root.has("value")) {
                JsonNode valueNode = root.get("value");
                java.util.List<DataverseEntity> entities = new ArrayList<>();
                
                valueNode.forEach(entityNode -> {
                    entities.add(parseEntity(entityNode.toString(), tableName));
                });
                
                collection.setEntities(entities);
            }
            
            return collection;
        } catch (Exception e) {
            LOGGER.error("Error parsing entity collection: {}", e.getMessage());
            return new DataverseEntityCollection();
        }
    }
    
    private Object parseJsonNodeValue(JsonNode node) {
        if (node.isNull()) return null;
        if (node.isTextual()) return node.asText();
        if (node.isNumber()) return node.numberValue();
        if (node.isBoolean()) return node.asBoolean();
        return node.toString();
    }
    
    private String findPrimaryKeyField(Map<String, Object> attributes) {
        return attributes.keySet().stream()
            .filter(key -> key.toLowerCase().endsWith("id"))
            .findFirst()
            .orElse(null);
    }
    
    private String extractRelativeUrl(String fullUrl) {
        String baseUrl = config.getEnvironmentUrl() + "/api/data/v9.2";
        if (fullUrl.startsWith(baseUrl)) {
            return fullUrl.substring(baseUrl.length());
        }
        return fullUrl;
    }
}