// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.proxy;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.vequity.openai.rag.config.PSATemplateConfiguration;

/**
 * Proxy class for SharePoint document operations using SharePointWebClient
 */
@Component
public class SharePointService {
    
    private static final Logger logger = LoggerFactory.getLogger(SharePointService.class);
    
    private final SharePointClient sharePointClient;
    private final PSATemplateConfiguration psaTemplateConfig;

    @Autowired
    public SharePointService(SharePointClient sharePointClient,
                             PSATemplateConfiguration psaTemplateConfig) {
        this.sharePointClient = sharePointClient;
        this.psaTemplateConfig = psaTemplateConfig;
    }

    /**
     * Retrieves a template document from SharePoint document library
     * @param documentName the name or ID of the document to retrieve
     * @return InputStream of the document content
     */
    public InputStream getTemplateDocument(String documentName) {
        try {
            logger.info("Retrieving template document: {}", documentName);
            return sharePointClient.downloadContent(documentName);
        } catch (Exception e) {
            logger.error("Error retrieving template document: {}", documentName, e);
            throw new RuntimeException("Failed to retrieve template document: " + documentName, e);
        }
    }

    /**
     * Tests SharePoint connectivity
     * @return true if connection is successful
     */
    public boolean testConnection() {
        try {
            return sharePointClient.testConnectivity();
        } catch (Exception e) {
            logger.error("SharePoint connectivity test failed", e);
            return false;
        }
    }
}
