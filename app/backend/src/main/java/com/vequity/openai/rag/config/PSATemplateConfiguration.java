// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration for PSA Template handling and property-based document filtering
 */
@Configuration
@ConfigurationProperties(prefix = "app.psa")
@Data
public class PSATemplateConfiguration {
    
    /**
     * The default PSA template to use when PSA template is requested
     */
    private String defaultTemplateId = "PSA Template 2";
    
    /**
     * The index name for templates
     */
    private String templateIndex = "template";
    
    /**
     * Whether to enable strict property address matching
     */
    private boolean enableStrictPropertyMatching = true;
    
    /**
     * Metadata fields to check for property address information
     */
    private String[] propertyAddressFields = {"property_address", "address", "property_location"};
    
    /**
     * Filename patterns that should contain property address
     */
    private String[] propertyFilenamePatterns = {"*address*", "*property*", "*location*"};
    
    /**
     * Keywords that indicate a PSA template request
     */
    private String[] psaRequestKeywords = {
        "psa template", 
        "purchase and sale agreement", 
        "purchase agreement template",
        "psa document",
        "purchase sale agreement"
    };
}