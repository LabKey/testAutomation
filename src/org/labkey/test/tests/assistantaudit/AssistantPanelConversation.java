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

import org.labkey.test.components.ui.assistant.LabKeyAssistantPanel;

import java.util.List;

/**
 * A conversation in the header assistant's panel.
 */
public class AssistantPanelConversation implements AssistantConversation
{
    private final LabKeyAssistantPanel _panel;

    public AssistantPanelConversation(LabKeyAssistantPanel panel)
    {
        _panel = panel;
    }

    @Override
    public void send(String prompt, int timeoutMs)
    {
        try
        {
            _panel.sendPrompt(prompt, timeoutMs);
        }
        catch (LabKeyAssistantPanel.ErrorResponseException ignored)
        {
            // Recorded as the response; see isLastResponseError()
        }
    }

    @Override
    public String getLastResponse()
    {
        return _panel.getLastAssistantResponse();
    }

    @Override
    public List<String> getLastResponseLinks()
    {
        return _panel.getLastAssistantResponseLinks();
    }

    @Override
    public boolean isLastResponseError()
    {
        return _panel.isLastResponseError();
    }

    @Override
    public void end()
    {
        _panel.clickEndChat();
    }
}
