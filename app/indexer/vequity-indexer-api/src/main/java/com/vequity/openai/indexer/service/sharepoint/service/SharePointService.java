package com.vequity.openai.indexer.service.sharepoint.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vequity.openai.indexer.service.langchain4j.Langchain4JIndexerService;
import com.vequity.openai.indexer.service.sharepoint.config.SharePointConfiguration;
import dev.langchain4j.data.document.Metadata;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;

@Service
public class SharePointService {
    
    private static final Logger LOGGER = LoggerFactory.getLogger(SharePointService.class);
    
    private final WebClient sharePointWebClient;
    private final SharePointConfiguration config;
    private final Langchain4JIndexerService indexerService;
    private final ObjectMapper objectMapper;
    private final SharePointPermissionService permissionService;
    
    @Autowired
    public SharePointService(WebClient sharePointWebClient, 
                           SharePointConfiguration config,
                           Langchain4JIndexerService indexerService,
                           ObjectMapper objectMapper,
                           SharePointPermissionService permissionService) {
        this.sharePointWebClient = sharePointWebClient;
        this.config = config;
        this.indexerService = indexerService;
        this.objectMapper = objectMapper;
        this.permissionService = permissionService;
    }
    
  /**
     * Index a file referenced by a DriveItem (Power Automate helper)
     */
    public Mono<Void> indexByDriveItem(String driveId, String itemId) {
        return indexByDriveItem(driveId, itemId, null);
    }

    public Mono<Void> indexByDriveItem(String driveId, String itemId, String webUrlOptional) {
        String url = String.format("/drives/%s/items/%s", driveId, itemId);
        LOGGER.info("Fetching driveItem for driveId={}, itemId={}", driveId, itemId);
        return sharePointWebClient.get()
            .uri(url)
            .retrieve()
            .bodyToMono(String.class)
            .timeout(Duration.ofSeconds(30))
            .map(response -> {
                try {
                    return objectMapper.readTree(response);
                } catch (Exception e) {
                    throw new RuntimeException("Failed to parse driveItem response", e);
                }
            })
            .publishOn(Schedulers.boundedElastic())
            .doOnNext(itemDetails -> indexDocument(itemDetails, driveId))
            .then()
            .onErrorResume(WebClientResponseException.class, ex -> {
                LOGGER.error("Error fetching driveItem by drive/item: {} - {}", ex.getStatusCode(), ex.getResponseBodyAsString());
                return Mono.error(ex);
            });
    }
    
    /**
     * Index a document in the search service
     */
    private void indexDocument(JsonNode itemDetails, String driveId) {
        try {
            // Check if this is a folder - folders don't have download URLs and can't be indexed
            if (itemDetails.has("folder")) {
                String folderName = itemDetails.has("name") ? itemDetails.get("name").asText() : "unknown";
                LOGGER.info("Skipping folder indexing: {} (folders cannot be indexed, only files)", folderName);
                return;
            }
            
            if (itemDetails.has("@microsoft.graph.downloadUrl")) {
                String downloadUrl = itemDetails.get("@microsoft.graph.downloadUrl").asText();
                String fileName = itemDetails.has("name") ? itemDetails.get("name").asText() : "unknown";
                String fileSize = itemDetails.has("size") ? itemDetails.get("size").asText() : "0";
                String itemId = itemDetails.has("id") ? itemDetails.get("id").asText() : "";
                
                // Create metadata for the document
                Metadata metadata = new Metadata();
                metadata.put("source", "sharepoint");
                metadata.put("filename", fileName);
                metadata.put("file_size", fileSize);
                metadata.put("site_url", config.getSiteUrl());
                metadata.put("sharepoint_item_id", itemId);
                
                // Add folder name to metadata if available
                if (itemDetails.has("parentReference")) {
                    JsonNode parentRef = itemDetails.get("parentReference");
                    // Add full folder path to metadata if available
                    if (parentRef.has("path")) {
                        String fullPath = parentRef.get("path").asText();
                        // Remove the '/drives/{drive-id}/root:' prefix if present
                        int rootIdx = fullPath.indexOf("root:");
                        String folderPath = rootIdx >= 0 ? fullPath.substring(rootIdx + 5) : fullPath;
                        metadata.put("folder_path", folderPath);
                    }
                }

                if (itemDetails.has("lastModifiedDateTime")) {
                    metadata.put("last_modified", itemDetails.get("lastModifiedDateTime").asText());
                }
                
                if (itemDetails.has("webUrl")) {
                    metadata.put("sharepoint_url", itemDetails.get("webUrl").asText());
                }
                
                if (itemDetails.has("createdBy") && itemDetails.get("createdBy").has("user")) {
                    JsonNode user = itemDetails.get("createdBy").get("user");
                    if (user.has("displayName")) {
                        metadata.put("created_by", user.get("displayName").asText());
                    }
                }
                
                // Get SharePoint permissions for this item and add to metadata
                permissionService.getItemPermissions(driveId, itemId)
                    .publishOn(Schedulers.boundedElastic())
                    .doOnNext(permissions -> {
                        // Add permission information to metadata for access control
                        metadata.put("sharepoint_permissions", permissions.getPermissionsString());
                        
                        LOGGER.info("Indexing SharePoint document: {} from URL: {} with permissions: {}", 
                            fileName, downloadUrl, permissions.getPermissionsString());
                        
                        // Use the indexer service to process the document
                        indexerService.index(downloadUrl, metadata);
                        
                        LOGGER.info("Successfully queued SharePoint document for indexing: {}", fileName);
                    })
                    .doOnError(throwable -> {
                        LOGGER.warn("Could not get permissions for item {}, indexing without permission metadata: {}", 
                            itemId, throwable.getMessage());
                        // Index without permissions as fallback
                        indexerService.index(downloadUrl, metadata);
                        LOGGER.info("Successfully queued SharePoint document for indexing (no permissions): {}", fileName);
                    })
                    .subscribe();
                
            } else {
                LOGGER.warn("No download URL found for SharePoint item: {}", itemDetails.toString());
            }
        } catch (Exception e) {
            LOGGER.error("Error indexing SharePoint document: {}", e.getMessage(), e);
        }
    }
    

}