// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.model;

public record ResponseChoice(
        int index, ResponseMessage message, ResponseContext context, ResponseMessage delta) {}
