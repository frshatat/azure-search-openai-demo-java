// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.controller.auth;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.vequity.openai.rag.config.AppAuthConfigurationProperties;

/**
 *  This api is call on frontend startup to check if login custom openid javascript provider is enabled.
 *
 */
@RestController
public class AuthSetupController {
    private final AppAuthConfigurationProperties appConfig;

    public AuthSetupController(AppAuthConfigurationProperties appConfig) {
        this.appConfig = appConfig;
    }

    @GetMapping("/api/auth_setup")
    public AppAuthConfigurationProperties authSetup() {
        return appConfig;
    }
}
