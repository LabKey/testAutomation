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
package org.labkey.test.components.ui.assistant;

import org.labkey.test.Locator;
import org.labkey.test.WebDriverWrapper;
import org.labkey.test.components.Component;
import org.labkey.test.components.WebDriverComponent;
import org.openqa.selenium.Rectangle;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

import java.util.Arrays;
import java.util.List;

/**
 * The LabKey Assistant chat sidebar opened from the app's main navigation bar.
 */
public class LabKeyAssistantPanel extends WebDriverComponent<LabKeyAssistantPanel.ElementCache>
{
    public static final String TITLE = "LabKey Assistant";
    public static final String HIDDEN_MESSAGE = "This message was sent from a folder you no longer have permission to see.";

    private final WebElement _componentElement;
    private final WebDriver _driver;

    protected LabKeyAssistantPanel(WebElement element, WebDriver driver)
    {
        _componentElement = element;
        _driver = driver;
    }

    public static SimpleWebDriverComponentFinder<LabKeyAssistantPanel> finder(WebDriver driver)
    {
        return new SimpleWebDriverComponentFinder<>(driver, Locators.panel, LabKeyAssistantPanel::new);
    }

    /**
     * Opens the assistant from the LabKey Server page header.
     */
    public static LabKeyAssistantPanel openFromServerHeader(WebDriverWrapper wrapper)
    {
        wrapper.waitForElement(Locators.serverHeaderButton).click();
        return finder(wrapper.getDriver()).waitFor().waitForChatToLoad();
    }

    @Override
    protected WebDriver getDriver()
    {
        return _driver;
    }

    @Override
    public WebElement getComponentElement()
    {
        return _componentElement;
    }

    public String getTitle()
    {
        return elementCache().title.getText();
    }

    /**
     * Wait for any saved conversation to load and the chat to show at least the intro message.
     */
    public LabKeyAssistantPanel waitForChatToLoad()
    {
        WebDriverWrapper.waitFor(() -> !Locators.historyLoading.existsIn(this) && !getAssistantResponses().isEmpty(),
                "Chat did not finish loading.", WebDriverWrapper.WAIT_FOR_JAVASCRIPT);
        return this;
    }

    /**
     * @return the position the panel's CSS class assigns it.
     */
    public ChatPosition getPosition()
    {
        List<String> classes = Arrays.asList(getComponentElement().getAttribute("class").split("\\s+"));
        return Arrays.stream(ChatPosition.values())
                .filter(p -> classes.contains(p.getCssClass()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Assistant panel has no position class: " + classes));
    }

    /**
     * @return the viewport corner the panel is rendered nearest to.
     */
    public ChatPosition getRenderedPosition()
    {
        Rectangle rect = getComponentElement().getRect();
        long viewportWidth = (Long) getWrapper().executeScript("return document.documentElement.clientWidth;");
        long viewportHeight = (Long) getWrapper().executeScript("return document.documentElement.clientHeight;");
        // A panel spanning most of the viewport sits about equally near both edges, so its anchor can't be measured
        if (rect.getWidth() > viewportWidth / 2 || rect.getHeight() > viewportHeight / 2)
            throw new IllegalStateException(String.format("Assistant panel (%dx%d) is too large for its %dx%d viewport to measure its position",
                    rect.getWidth(), rect.getHeight(), viewportWidth, viewportHeight));
        boolean left = rect.getX() < viewportWidth - (rect.getX() + rect.getWidth());
        boolean top = rect.getY() < viewportHeight - (rect.getY() + rect.getHeight());
        return Arrays.stream(ChatPosition.values())
                .filter(p -> p.isLeft() == left && p.isTop() == top)
                .findFirst()
                .orElseThrow();
    }

    public LabKeyAssistantPanel setPosition(ChatPosition position)
    {
        elementCache().positionMenuToggle.click();
        WebElement item = Locators.positionMenuItem.withText(position.getLabel()).waitForElement(this, 2_000);
        getWrapper().shortWait().until(ExpectedConditions.elementToBeClickable(item));
        item.click();
        WebDriverWrapper.waitFor(() -> getPosition() == position,
                "Assistant panel did not move to " + position.getLabel(), 2_000);
        return this;
    }

    public LabKeyAssistantPanel setPrompt(String prompt)
    {
        getWrapper().setFormElement(elementCache().promptInput, prompt);
        WebDriverWrapper.waitFor(() -> elementCache().submitButton.isEnabled(),
                "Prompt submit button did not become enabled.", 2_000);
        return this;
    }

    public String getPrompt()
    {
        return getWrapper().getFormElement(elementCache().promptInput);
    }

    public boolean isPromptInputDisplayed()
    {
        return Locators.promptInput.existsIn(this);
    }

    /**
     * Type keys into the prompt, e.g. to submit with Enter.
     */
    public LabKeyAssistantPanel typeInPrompt(CharSequence... keys)
    {
        elementCache().promptInput.sendKeys(keys);
        return this;
    }

    /**
     * Submit the prompt and wait for the assistant to respond. Throws {@link ErrorResponseException} if the response is an error.
     */
    public LabKeyAssistantPanel submitPrompt()
    {
        return submitPrompt(60_000);
    }

    /**
     * Submit the prompt and wait up to {@code timeoutMs} for the assistant to respond. Throws {@link ErrorResponseException} if the response is an error.
     */
    public LabKeyAssistantPanel submitPrompt(int timeoutMs)
    {
        int responseCount = getAssistantResponses().size();
        clickSubmitWithoutWaiting();
        WebDriverWrapper.waitFor(() -> !isPending(), "Assistant did not respond in time.", timeoutMs);
        WebDriverWrapper.waitFor(() -> getAssistantResponses().size() > responseCount,
                "No new assistant response appeared in chat history.", 10_000);
        if (isLastResponseError())
            throw new ErrorResponseException(getLastAssistantResponse());
        return this;
    }

    public boolean isLastResponseError()
    {
        List<WebElement> responses = Locators.assistantResponse.findElements(this);
        return !responses.isEmpty() && responses.getLast().getAttribute("class").contains("error-response");
    }

    public LabKeyAssistantPanel sendPrompt(String prompt)
    {
        return setPrompt(prompt).submitPrompt();
    }

    public LabKeyAssistantPanel sendPrompt(String prompt, int timeoutMs)
    {
        return setPrompt(prompt).submitPrompt(timeoutMs);
    }

    /**
     * Send the /clear command, whose reply replaces the whole chat history.
     */
    public LabKeyAssistantPanel sendClearCommand()
    {
        setPrompt("/clear");
        elementCache().submitButton.click();
        WebDriverWrapper.waitFor(() -> !isPending() && getUserPrompts().isEmpty(),
                "Chat history was not cleared by /clear.", 60_000);
        return this;
    }

    /**
     * Submit the prompt without waiting for the response, e.g. to stop it while pending.
     */
    public LabKeyAssistantPanel clickSubmitWithoutWaiting()
    {
        int promptCount = getUserPrompts().size();
        elementCache().submitButton.click();
        WebDriverWrapper.waitFor(() -> getUserPrompts().size() > promptCount,
                "New prompt didn't appear.", 2_000);
        return this;
    }

    public boolean isPending()
    {
        return Locators.pendingResponse.existsIn(this);
    }

    public LabKeyAssistantPanel clickStop()
    {
        if (!isPending())
            throw new IllegalStateException("No pending prompt to stop. The assistant may have answered before Stop could be clicked.");
        elementCache().stopButton.click();
        WebDriverWrapper.waitFor(() -> !isPending(), "Assistant still pending after clicking Stop.", 2_000);
        return this;
    }

    public LabKeyAssistantPanel clickStartNewChat()
    {
        elementCache().startNewChatButton.click();
        WebDriverWrapper.waitFor(() -> getUserPrompts().isEmpty(), "Chat history was not cleared.", 2_000);
        return this;
    }

    public boolean isMinimized()
    {
        return getComponentElement().getAttribute("class").contains("chat-sidebar--minimized");
    }

    public LabKeyAssistantPanel minimize()
    {
        if (!isMinimized())
            elementCache().minimizeButton.click();
        WebDriverWrapper.waitFor(this::isMinimized, "Assistant panel did not minimize.", 2_000);
        return this;
    }

    public LabKeyAssistantPanel expand()
    {
        if (isMinimized())
            elementCache().minimizeButton.click();
        WebDriverWrapper.waitFor(() -> !isMinimized(), "Assistant panel did not expand.", 2_000);
        return this;
    }

    public List<String> getUserPrompts()
    {
        return getWrapper().getTexts(Locators.userPrompt.findElements(this));
    }

    /**
     * @return the text of each assistant message, including the intro message, in chat order.
     */
    public List<String> getAssistantResponses()
    {
        return getWrapper().getTexts(Locators.assistantResponse.findElements(this));
    }

    public String getLastAssistantResponse()
    {
        List<String> responses = getAssistantResponses();
        return responses.isEmpty() ? "" : responses.getLast();
    }

    /**
     * @return the href of each link in the most recent assistant response, in display order.
     */
    public List<String> getLastAssistantResponseLinks()
    {
        List<WebElement> responses = Locators.assistantResponse.findElements(this);
        if (responses.isEmpty())
            return List.of();
        return Locator.tag("a").findElements(responses.getLast()).stream()
                .map(link -> link.getDomAttribute("href"))
                .toList();
    }

    public void clickEndChat()
    {
        elementCache().endChatButton.click();
        getWrapper().shortWait().until(ExpectedConditions.stalenessOf(getComponentElement()));
    }

    @Override
    protected ElementCache newElementCache()
    {
        return new ElementCache();
    }

    public enum ChatPosition
    {
        BOTTOM_RIGHT("Bottom Right", "chat-sidebar--br", false, false),
        BOTTOM_LEFT("Bottom Left", "chat-sidebar--bl", false, true),
        TOP_RIGHT("Top Right", "chat-sidebar--tr", true, false),
        TOP_LEFT("Top Left", "chat-sidebar--tl", true, true);

        private final String _label;
        private final String _cssClass;
        private final boolean _top;
        private final boolean _left;

        ChatPosition(String label, String cssClass, boolean top, boolean left)
        {
            _label = label;
            _cssClass = cssClass;
            _top = top;
            _left = left;
        }

        public String getLabel()
        {
            return _label;
        }

        public String getCssClass()
        {
            return _cssClass;
        }

        public boolean isTop()
        {
            return _top;
        }

        public boolean isLeft()
        {
            return _left;
        }
    }

    /**
     * The assistant answered with an error response.
     */
    public static class ErrorResponseException extends AssertionError
    {
        private final String _response;

        public ErrorResponseException(String response)
        {
            super("Assistant responded with an error: " + response);
            _response = response;
        }

        public String getResponse()
        {
            return _response;
        }
    }

    public static class Locators
    {
        public static final Locator.XPathLocator panel = Locator.tagWithClass("aside", "chat-sidebar");
        public static final Locator.XPathLocator chatItem = Locator.byClass("chat-item");
        public static final Locator.XPathLocator userPrompt = chatItem.withClass("user-prompt");
        public static final Locator.XPathLocator assistantResponse = chatItem.withClass("assistant-response").withoutClass("pending");
        public static final Locator.XPathLocator pendingResponse = chatItem.withClass("pending");
        public static final Locator.XPathLocator historyLoading = Locator.byClass("chat-history").containing("Loading chat history");
        public static final Locator.XPathLocator positionMenuItem = Locator.tagWithAttribute("a", "role", "menuitemradio");
        public static final Locator.XPathLocator serverHeaderButton = Locator.id("sdms-navbar-assistant-button").child(Locator.tag("button"));
        public static final Locator.XPathLocator promptInput = Locator.tagWithClass("textarea", "prompt-input");
    }

    protected class ElementCache extends Component<ElementCache>.ElementCache
    {
        final WebElement title = Locator.byClass("chat-sidebar__title").findWhenNeeded(this);
        final WebElement positionMenuToggle = Locator.tagWithAttribute("button", "aria-label", "LabKey Assistant Chat Window Position Menu").findWhenNeeded(this);
        final WebElement endChatButton = Locator.tagWithClass("button", "btn").withText("End Chat").findWhenNeeded(this);
        final WebElement startNewChatButton = Locator.tag("button").withDescendant(Locator.tagWithClass("span", "sr-only").withText("Start new chat")).findWhenNeeded(this);
        final WebElement minimizeButton = Locator.tagWithAttribute("button", "aria-controls", "chat-sidebar").findWhenNeeded(this);
        final WebElement promptInput = Locators.promptInput.refindWhenNeeded(this);
        final WebElement submitButton = Locator.tagWithAttribute("button", "aria-label", "Submit").refindWhenNeeded(this);
        final WebElement stopButton = Locator.tagWithAttribute("button", "aria-label", "Stop").refindWhenNeeded(this);
    }
}
