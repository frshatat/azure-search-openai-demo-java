// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.proxy;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vequity.openai.rag.config.SharePointConfiguration;

/**
 * SharePoint Web Client for document operations
 */
@Component
public class SharePointClient {
    
    private static final Logger logger = LoggerFactory.getLogger(SharePointClient.class);

    private final WebClient sharePointGraphWebClient;
    private final ObjectMapper objectMapper;
    private final SharePointConfiguration sharePointConfig;

    @Autowired
    public SharePointClient(@Qualifier("sharePointGraphWebClient") WebClient sharePointGraphWebClient,
                            ObjectMapper objectMapper,
                            SharePointConfiguration sharePointConfig) {
        this.sharePointGraphWebClient = sharePointGraphWebClient;
        this.objectMapper = objectMapper;
        this.sharePointConfig = sharePointConfig;
    }
    
    /**
     * Downloads document content from SharePoint
     * @param documentName the name of the document to retrieve
     * @return InputStream of the document content
     */
    public InputStream downloadContent(String documentName) {
        try {
            logger.info("Downloading document content: {}", documentName);
            
            // Use configured drive and item IDs, or search by document name
            String driveId = sharePointConfig.getDriveId();
            String itemId = sharePointConfig.getItemId();
            
            if (driveId != null && itemId != null) {
                return downloadByDriveAndItemId(driveId, itemId);
            } else {
                return downloadByFileName(documentName);
            }
            
        } catch (Exception e) {
            logger.error("Error downloading document content: {}", documentName, e);
            throw new RuntimeException("Failed to download document: " + documentName, e);
        }
    }
    
    /**
     * Downloads document content using drive ID and item ID
     */
    private InputStream downloadByDriveAndItemId(String driveId, String itemId) {
        String url = String.format("/drives/%s/items/%s/content", driveId, itemId);
        logger.info("Fetching document content for driveId={}, itemId={}", driveId, itemId);
        
        return sharePointGraphWebClient.get()
                .uri(url)
                .exchangeToMono(response -> {
                    logger.info("Status: {}", response.statusCode());
                    logger.info("Headers: {}", response.headers().asHttpHeaders());

                    if (response.statusCode().is2xxSuccessful()) {
                        return response.bodyToMono(byte[].class)
                                .map(ByteArrayInputStream::new);
                    } else {
                        if (response.statusCode().value() == 302) {
                            String redirectUrl = response.headers().asHttpHeaders().getLocation().toString();
                            logger.info("Redirecting to {}", redirectUrl);
                            return sharePointGraphWebClient.get()
                                    .uri(redirectUrl)
                                    .retrieve()
                                    .bodyToMono(byte[].class)
                                    .map(ByteArrayInputStream::new);
                        }
                        return response.bodyToMono(byte[].class).map(ByteArrayInputStream::new);
                    }
                })
                .timeout(Duration.ofSeconds(30))
                .doOnError(Exception.class, ex ->
                    logger.error("Error downloading document content: {} - {}", ex.getMessage(), ex.getCause().toString()))
                .block();
    }
    
    /**
     * Downloads document content by searching for file name
     */
    private InputStream downloadByFileName(String fileName) {
        // First search for the file
        String searchUrl = String.format("/me/drive/search(q='%s')", fileName);
        
        return sharePointGraphWebClient.get()
                .uri(searchUrl)
                .retrieve()
                .bodyToMono(String.class)
                .timeout(Duration.ofSeconds(30))
                .map(response -> {
                    try {
                        JsonNode rootNode = objectMapper.readTree(response);
                        JsonNode items = rootNode.path("value");
                        
                        if (items.isArray() && items.size() > 0) {
                            JsonNode firstItem = items.get(0);
                            String downloadUrl = firstItem.path("@microsoft.graph.downloadUrl").asText();
                            
                            if (!downloadUrl.isEmpty()) {
                                // Download the file using the download URL
                                return WebClient.create()
                                        .get()
                                        .uri(downloadUrl)
                                        .retrieve()
                                        .bodyToMono(byte[].class)
                                        .map(ByteArrayInputStream::new)
                                        .block();
                            }
                        }
                        
                        throw new RuntimeException("Document not found: " + fileName);
                        
                    } catch (Exception e) {
                        throw new RuntimeException("Failed to parse search response", e);
                    }
                })
                .doOnError(WebClientResponseException.class, ex -> 
                    logger.error("Error searching for document: {} - {}", ex.getStatusCode(), ex.getResponseBodyAsString()))
                .block();
    }
    

    
    /**
     * Tests connectivity to SharePoint by making a simple API call
     * @return true if connection is successful
     */
    public boolean testConnectivity() {
        try {
            logger.debug("Testing SharePoint connectivity");
            
            // Simple test call to get current user profile
            String response = sharePointGraphWebClient.get()
                    .uri("/me")
                    .retrieve()
                    .bodyToMono(String.class)
                    .timeout(Duration.ofSeconds(10))
                    .block();
                    
            boolean isConnected = response != null && !response.isEmpty();
            logger.info("SharePoint connectivity test result: {}", isConnected);
            return isConnected;
            
        } catch (Exception e) {
            logger.error("SharePoint connectivity test failed", e);
            return false;
        }
    }
}
