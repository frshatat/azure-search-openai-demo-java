package com.vequity.openai.indexer.service.dataverse.config;

import com.azure.core.credential.TokenCredential;
import com.azure.identity.ClientSecretCredentialBuilder;
import com.azure.identity.ManagedIdentityCredentialBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Simple Dataverse configuration.
 */
@Configuration
public class DataverseConfiguration {
    
    @Value("${dataverse.environment.url}")
    private String environmentUrl;
    
    @Value("${dataverse.tenant.id:#{null}}")
    private String tenantId;
    
    @Value("${dataverse.client.id:#{null}}")
    private String clientId;
    
    @Value("${dataverse.client.secret:#{null}}")
    private String clientSecret;
    
    @Bean
    public WebClient dataverseWebClient() {
        return WebClient.builder()
            .baseUrl(environmentUrl + "/api/data/v9.2")
            .defaultHeader("Authorization", "Bearer " + getAccessToken())
            .defaultHeader("Accept", "application/json")
            .defaultHeader("Content-Type", "application/json")
            .build();
    }
    
    private String getAccessToken() {
        TokenCredential credential;
        
        if (clientId != null && clientSecret != null && tenantId != null) {
            credential = new ClientSecretCredentialBuilder()
                .clientId(clientId)
                .clientSecret(clientSecret)
                .tenantId(tenantId)
                .build();
        } else {
            credential = new ManagedIdentityCredentialBuilder().build();
        }
        
        return credential.getToken(
            new com.azure.core.credential.TokenRequestContext()
                .addScopes(environmentUrl + "/.default")
        ).block().getToken();
    }
    
    // Getters
    public String getEnvironmentUrl() { return environmentUrl; }
}