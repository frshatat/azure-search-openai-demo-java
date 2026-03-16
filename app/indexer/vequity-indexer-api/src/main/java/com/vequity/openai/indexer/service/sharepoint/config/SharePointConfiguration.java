package com.vequity.openai.indexer.service.sharepoint.config;

import com.azure.identity.ClientSecretCredential;
import com.azure.identity.ClientSecretCredentialBuilder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import lombok.Getter;
import lombok.Setter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
@ConfigurationProperties(prefix = "sharepoint")
@Getter
@Setter
public class SharePointConfiguration {

    private String tenantId;
    private String clientId;
    private String clientSecret;
    private String siteUrl;
    private Webhook webhook = new Webhook();
    
    @Bean
    public ClientSecretCredential sharePointCredential() {
        return new ClientSecretCredentialBuilder()
            .clientId(clientId)
            .clientSecret(clientSecret)
            .tenantId(tenantId)
            .build();
    }
    
    @Bean
    public WebClient sharePointWebClient(ClientSecretCredential credential) {
        return WebClient.builder()
            .baseUrl("https://graph.microsoft.com/v1.0")
            .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
            .filter((request, next) -> {
                return credential.getToken(new com.azure.core.credential.TokenRequestContext()
                    .addScopes("https://graph.microsoft.com/.default"))
                    .flatMap(token -> {
                        ClientRequest authenticatedRequest = ClientRequest.from(request)
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.getToken())
                            .build();
                        return next.exchange(authenticatedRequest);
                    });
            })
            .build();
    }
    
    @Getter
    @Setter
    public static class Webhook {
        private String validationToken;
    }
}
