package com.vequity.openai.indexer.service.sharepoint.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

@Component
public class SharePointUtil {
    
    private static final Logger LOGGER = LoggerFactory.getLogger(SharePointUtil.class);
    
    private final WebClient sharePointWebClient;
    private final ObjectMapper objectMapper;
    
    @Autowired
    public SharePointUtil(WebClient sharePointWebClient, ObjectMapper objectMapper) {
        this.sharePointWebClient = sharePointWebClient;
        this.objectMapper = objectMapper;
    }
    
    public Mono<List<SharePointDrive>> getDocumentLibraries(String siteUrl) {
        String siteId = extractSiteIdFromUrl(siteUrl);
        String url = String.format("/sites/%s/drives", siteId);
        
        return sharePointWebClient.get()
            .uri(url)
            .retrieve()
            .bodyToMono(String.class)
            .timeout(Duration.ofSeconds(30))
            .map(response -> {
                try {
                    JsonNode drivesResponse = objectMapper.readTree(response);
                    List<SharePointDrive> drives = new ArrayList<>();
                    
                    if (drivesResponse.has("value")) {
                        JsonNode drivesArray = drivesResponse.get("value");
                        for (JsonNode drive : drivesArray) {
                            String driveId = drive.has("id") ? drive.get("id").asText() : "";
                            String driveName = drive.has("name") ? drive.get("name").asText() : "";
                            String driveType = drive.has("driveType") ? drive.get("driveType").asText() : "";
                            
                            drives.add(new SharePointDrive(driveId, driveName, driveType));
                        }
                    }
                    
                    return drives;
                } catch (Exception e) {
                    LOGGER.error("Error parsing drives response: {}", e.getMessage(), e);
                    return new ArrayList<>();
                }
            });
    }
    
    public Mono<List<SharePointList>> getAllLists(String siteUrl) {
        String siteId = extractSiteIdFromUrl(siteUrl);
        String url = String.format("/sites/%s/lists", siteId);
        
        return sharePointWebClient.get()
            .uri(url)
            .retrieve()
            .bodyToMono(String.class)
            .timeout(Duration.ofSeconds(30))
            .map(response -> {
                try {
                    JsonNode listsResponse = objectMapper.readTree(response);
                    List<SharePointList> lists = new ArrayList<>();
                    
                    if (listsResponse.has("value")) {
                        JsonNode listsArray = listsResponse.get("value");
                        for (JsonNode list : listsArray) {
                            String listId = list.has("id") ? list.get("id").asText() : "";
                            String listName = list.has("displayName") ? list.get("displayName").asText() : "";
                            String listTemplate = list.has("baseTemplate") ? list.get("baseTemplate").asText() : "";
                            
                            lists.add(new SharePointList(listId, listName, listTemplate));
                        }
                    }
                    
                    return lists;
                } catch (Exception e) {
                    LOGGER.error("Error parsing lists response: {}", e.getMessage(), e);
                    return new ArrayList<>();
                }
            });
    }
    
    private String extractSiteIdFromUrl(String siteUrl) {
        // Extract site ID from SharePoint URL - simplified implementation
        return "root"; // This should be properly implemented based on your site structure
    }
    
    public static class SharePointDrive {
        private final String id;
        private final String name;
        private final String driveType;
        
        public SharePointDrive(String id, String name, String driveType) {
            this.id = id;
            this.name = name;
            this.driveType = driveType;
        }
        
        public String getId() { return id; }
        public String getName() { return name; }
        public String getDriveType() { return driveType; }
    }
    
    public static class SharePointList {
        private final String id;
        private final String name;
        private final String template;
        
        public SharePointList(String id, String name, String template) {
            this.id = id;
            this.name = name;
            this.template = template;
        }
        
        public String getId() { return id; }
        public String getName() { return name; }
        public String getTemplate() { return template; }
    }
}
