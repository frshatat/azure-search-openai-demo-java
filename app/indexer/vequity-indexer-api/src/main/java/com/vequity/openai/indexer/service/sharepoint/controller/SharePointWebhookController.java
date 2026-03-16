package com.vequity.openai.indexer.service.sharepoint.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.vequity.openai.indexer.service.sharepoint.model.PowerAutomateFileCreatedRequest;
import com.vequity.openai.indexer.service.sharepoint.service.SharePointService;

@RestController
@RequestMapping("/api/sharepoint/webhook")
public class SharePointWebhookController {
    
    private static final Logger LOGGER = LoggerFactory.getLogger(SharePointWebhookController.class);
    
    private final SharePointService sharePointService;
    
    @Autowired
    public SharePointWebhookController(SharePointService sharePointService) {
        this.sharePointService = sharePointService;
    }
    
       /**
     * Power Automate: When a file is created in a SharePoint library
     * Accepts either application/json or text/plain (JSON string) bodies
     */
    @PostMapping(value = "/power-automate/file-created", consumes = { MediaType.APPLICATION_JSON_VALUE, MediaType.TEXT_PLAIN_VALUE })
    public ResponseEntity<?> handlePowerAutomateFileCreated(@RequestBody PowerAutomateFileCreatedRequest body) {
        if (body == null) {
            return ResponseEntity.badRequest().body("Empty body");
        }
        try {

            String driveId = body.driveId();
            String itemId = body.itemId();

            if (driveId != null && itemId != null) {
                LOGGER.info("Power Automate file-created using drive item path: driveId={}, itemId={}", driveId, itemId);
                sharePointService.indexByDriveItem(driveId, itemId)
                    .subscribe(
                        unused -> {},
                        err -> LOGGER.error("Index-by-driveItem failed: {}", err.getMessage(), err)
                    );
                return ResponseEntity.accepted().body("Indexing started via drive item");
            }
            return ResponseEntity.badRequest().body("Missing identifiers: provide siteId+listId+listItemId or driveId+itemId");
        } catch (Exception e) {
            LOGGER.error("Failed to handle Power Automate file-created: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body("Failed to process payload");
        }
    }
    
    /**
     * Health check endpoint
     */
    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("SharePoint webhook endpoint is healthy");
    }

}