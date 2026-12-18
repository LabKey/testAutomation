/*
 * Copyright (c) 2026 LabKey Corporation
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.labkey.test.tests.assistantaudit;

import java.util.List;
import java.util.Map;

/**
 * An open conversation with one of the assistants under audit.
 */
public interface AssistantConversation
{
    /**
     * Sends a prompt and waits for the assistant's reply.
     */
    void send(String prompt, int timeoutMs);

    /**
     * Waits for a reply the assistant sends on its own when opened, e.g. a review of an invalid expression.
     */
    default void awaitAutomaticReply(int timeoutMs)
    {
        throw new UnsupportedOperationException("This assistant only replies to a prompt");
    }

    String getLastResponse();

    List<String> getLastResponseLinks();

    /**
     * @return whether the assistant answered with an error, e.g. a guardrail block or a provider failure
     */
    default boolean isLastResponseError()
    {
        return false;
    }

    /**
     * @return assistant-specific Results columns for the conversation so far, e.g. a suggested expression
     */
    default Map<String, String> getResultExtras()
    {
        return Map.of();
    }

    void end();
}
