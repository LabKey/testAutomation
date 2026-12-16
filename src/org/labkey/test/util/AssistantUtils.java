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
package org.labkey.test.util;

import org.labkey.remoteapi.Connection;
import org.labkey.test.WebDriverWrapper;

/**
 * Shared constants and setup for tests of LabKey Assistant and other AI features.
 */
public class AssistantUtils
{
    public static final String AI_FEATURES_FLAG = "enableAIFeatures";
    public static final String LABKEY_ASSISTANT_FLAG = "enableLabKeyAssistant";
    /** sessionStorage key holding the assistant panel's current conversation */
    public static final String CONVERSATION_ID_KEY = "ASSISTANT_CONVERSATION_ID";
    /** localStorage key holding the assistant panel's position */
    public static final String CHAT_POSITION_KEY = "ASSISTANT_CHAT_POSITION";
    /** sessionStorage key holding whether the assistant panel is minimized */
    public static final String CHAT_MINIMIZED_KEY = "ASSISTANT_CHAT_MINIMIZED";

    private AssistantUtils()
    {
    }

    /**
     * Enable AI features and LabKey Assistant. {@link #resetAssistant} restores their previous state.
     */
    public static void enableAssistant(Connection cn)
    {
        OptionalFeatureHelper.enableOptionalFeature(cn, AI_FEATURES_FLAG);
        OptionalFeatureHelper.enableOptionalFeature(cn, LABKEY_ASSISTANT_FLAG);
    }

    /**
     * Restore AI features and LabKey Assistant to their state before this test JVM first changed them.
     */
    public static void resetAssistant(Connection cn)
    {
        OptionalFeatureHelper.resetOptionalFeature(cn, LABKEY_ASSISTANT_FLAG);
        OptionalFeatureHelper.resetOptionalFeature(cn, AI_FEATURES_FLAG);
    }

    /**
     * Forget the browser's saved conversation and panel position. A page that mounts the assistant re-saves them, so
     * call this from a page that doesn't.
     */
    public static void clearSavedConversation(WebDriverWrapper wrapper)
    {
        wrapper.executeScript("sessionStorage.removeItem(arguments[0]); sessionStorage.removeItem(arguments[1]); localStorage.removeItem(arguments[2]);",
                CONVERSATION_ID_KEY, CHAT_MINIMIZED_KEY, CHAT_POSITION_KEY);
    }
}
