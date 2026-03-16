// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Profile;

import com.azure.core.credential.TokenCredential;
import com.azure.identity.AzureCliCredentialBuilder;
import com.azure.identity.EnvironmentCredentialBuilder;
import com.azure.identity.ManagedIdentityCredentialBuilder;

/**
 *  The following Azure authentication providers are used in the application:
 *  - Local development: Azure CLI
 *  - Local Docker: AZURE_TENANT_ID, AZURE_CLIENT_ID, AZURE_CLIENT SECRET env variables are used with Environment credential builder.
 *  - Azure: Managed Identity
 */
@Configuration
public class AzureAuthenticationConfiguration {

    @Value("${azure.identity.client-id}")
    String clientId;

    @Profile("dev")
    @Bean
    @Primary
    public TokenCredential localTokenCredential() {
        return new AzureCliCredentialBuilder().build();
    }

    @Profile("docker")
    @Bean
    @Primary
    public TokenCredential servicePrincipalTokenCredential() {
        return new EnvironmentCredentialBuilder().build();
    }

    @Bean
    @Profile("default")
    @Primary
    public TokenCredential managedIdentityTokenCredential() {
        System.out.println("[DEBUG] managedIdentityTokenCredential() called: attempting to create Managed Identity credential, clientId=" + this.clientId);
        if (this.clientId.equals("system-managed-identity"))
            return new ManagedIdentityCredentialBuilder().build();
        else
            return new ManagedIdentityCredentialBuilder().clientId(this.clientId).build();

    }
}
