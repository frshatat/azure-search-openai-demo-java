package com.vequity.openai.rag.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.WebClient;

import com.azure.identity.ClientSecretCredential;
import com.azure.identity.ClientSecretCredentialBuilder;
import lombok.Data;

@Configuration
@ConfigurationProperties(prefix = "sharepoint")
@Data
public class SharePointConfiguration {

    private String tenantId;
    private String clientId;
    private String clientSecret;
    private String siteUrl;
    private String driveId;
    private String itemId;

    private Webhook webhook = new Webhook();

    @Bean("sharePointCredential")
    public ClientSecretCredential sharePointCredential() {
        return new ClientSecretCredentialBuilder()
                .clientId(clientId)
                .clientSecret(clientSecret)
                .tenantId(tenantId)
                .build();
    }

    @Bean("sharePointGraphWebClient")
    public WebClient sharePointGraphWebClient(@Qualifier("sharePointCredential") ClientSecretCredential credential) {
        return WebClient.builder()
                .baseUrl("https://graph.microsoft.com/v1.0")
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

    @Data
    public static class Webhook {
        private String validationToken;
    }
}
