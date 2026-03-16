// Copyright (c) Microsoft. All rights reserved.
package com.vequity.openai.rag.model;

import java.util.List;

public record ChatAppRequest(
        List<ResponseMessage> messages,
        ChatAppRequestContext context,
        boolean stream,
        String approach) {}
