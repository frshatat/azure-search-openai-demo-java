package com.vequity.openai.indexer.service.sharepoint.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import reactor.core.publisher.Mono;

@Service
public class SharePointPermissionService {
    
    private static final Logger LOGGER = LoggerFactory.getLogger(SharePointPermissionService.class);
    
    private final WebClient sharePointWebClient;
    private final ObjectMapper objectMapper;
    
    @Autowired
    public SharePointPermissionService(WebClient sharePointWebClient, ObjectMapper objectMapper) {
        this.sharePointWebClient = sharePointWebClient;
        this.objectMapper = objectMapper;
    }
    
    /**
     * Get permissions for a SharePoint item (backward compatibility)
     */
    public Mono<SharePointPermissions> getItemPermissions(String itemId) {
        return getItemPermissions("root", itemId);
    }
    
    /**
     * Get permissions for a SharePoint item
     */
    public Mono<SharePointPermissions> getItemPermissions(String driveId, String itemId) {
        String url = String.format("/drives/%s/items/%s/permissions", driveId, itemId);
        
        LOGGER.info("Fetching permissions for driveId={}, itemId={}", driveId, itemId);
        
        return sharePointWebClient.get()
            .uri(url)
            .retrieve()
            .bodyToMono(String.class)
            .timeout(Duration.ofSeconds(30))
            .map(response -> {
                try {
                    LOGGER.debug("Permissions API response: {}", response);
                    JsonNode permissionsResponse = objectMapper.readTree(response);
                    SharePointPermissions permissions = parsePermissions(permissionsResponse);
                    LOGGER.info("Parsed permissions - Users: {}, Groups: {}", 
                        permissions.getUsers().size(), permissions.getGroups().size());
                    return permissions;
                } catch (Exception e) {
                    LOGGER.error("Error parsing permissions response: {}", e.getMessage(), e);
                    return new SharePointPermissions(new ArrayList<>(), new ArrayList<>());
                }
            })
            .doOnError(WebClientResponseException.class, ex -> {
                LOGGER.error("Error getting item permissions: {} - {}", ex.getStatusCode(), ex.getResponseBodyAsString());
            })
            .onErrorReturn(new SharePointPermissions(new ArrayList<>(), new ArrayList<>()));
    }
    
    /**
     * Parse SharePoint permissions response
     */
    private SharePointPermissions parsePermissions(JsonNode permissionsResponse) {
        List<String> users = new ArrayList<>();
        List<String> groups = new ArrayList<>();
        
        LOGGER.debug("Parsing permissions response: {}", permissionsResponse.toString());
        
        if (permissionsResponse.has("value")) {
            JsonNode permissions = permissionsResponse.get("value");
            LOGGER.info("Found {} permission entries", permissions.size());
            
            for (JsonNode permission : permissions) {
                LOGGER.debug("Processing permission entry: {}", permission.toString());
                if (permission.has("grantedToV2")) {
                    JsonNode grantedTo = permission.get("grantedToV2");
                    
                    // Handle user permissions
                    if (grantedTo.has("user")) {
                        JsonNode user = grantedTo.get("user");
                        if (user.has("email")) {
                            users.add(user.get("email").asText());
                        }
                    }
                    
                    // Handle group permissions
                    if (grantedTo.has("group")) {
                        JsonNode group = grantedTo.get("group");
                        if (group.has("displayName")) {
                            groups.add(group.get("displayName").asText());
                        }
                    }
                }
                
                // Handle legacy format
                if (permission.has("grantedTo")) {
                    JsonNode grantedTo = permission.get("grantedTo");
                    
                    if (grantedTo.has("user")) {
                        JsonNode user = grantedTo.get("user");
                        if (user.has("email")) {
                            users.add(user.get("email").asText());
                        }
                    }
                }
            }
        }
        
        return new SharePointPermissions(users, groups);
    }
    
    /**
     * Data class to hold SharePoint permissions
     */
    public static class SharePointPermissions {
        private final List<String> users;
        private final List<String> groups;
        
        public SharePointPermissions(List<String> users, List<String> groups) {
            this.users = users != null ? users : new ArrayList<>();
            this.groups = groups != null ? groups : new ArrayList<>();
        }
        
        public List<String> getUsers() {
            return users;
        }
        
        public List<String> getGroups() {
            return groups;
        }
        
        public String getPermissionsString() {
            List<String> allPermissions = new ArrayList<>();
            
            // Add user permissions with prefix
            for (String user : users) {
                allPermissions.add("user:" + user);
            }
            
            // Add group permissions with prefix
            for (String group : groups) {
                allPermissions.add("group:" + group);
            }
            
            return String.join(",", allPermissions);
        }
        
        public boolean isEmpty() {
            return users.isEmpty() && groups.isEmpty();
        }
    }
}