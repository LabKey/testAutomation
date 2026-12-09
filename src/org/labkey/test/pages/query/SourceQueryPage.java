/*
 * Copyright (c) 2021-2026 LabKey Corporation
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
package org.labkey.test.pages.query;

import org.labkey.test.Locator;
import org.labkey.test.WebDriverWrapper;
import org.labkey.test.WebTestHelper;
import org.labkey.test.pages.LabKeyPage;
import org.labkey.test.util.DataRegion;
import org.labkey.test.util.DataRegionTable;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class SourceQueryPage extends LabKeyPage<SourceQueryPage.ElementCache>
{
    private static final String SQL_EDITOR_ID = "queryText";
    private static final String METADATA_EDITOR_ID = "metadataText";

    /** Tracks what the editor's own re-run condition tracks: whether the source changed since the last preview. */
    private boolean previewStale = true;

    public SourceQueryPage(WebDriver driver)
    {
        super(driver);
    }

    @Override
    protected void waitForPage()
    {
        // The React app mounts after the page load completes and renders a spinner until the query definition
        // arrives, so without this every accessor races the mount rather than just the ones that wait themselves.
        waitForElement(Locators.editor, WAIT_FOR_JAVASCRIPT);
    }

    public static SourceQueryPage beginAt(WebDriverWrapper webDriverWrapper, String schemaName, String queryName)
    {
        return beginAt(webDriverWrapper, webDriverWrapper.getCurrentContainerPath(), schemaName, queryName);
    }

    public static SourceQueryPage beginAt(WebDriverWrapper webDriverWrapper, String containerPath, String schemaName, String queryName)
    {
        webDriverWrapper.beginAt(WebTestHelper.buildURL("query", containerPath, "sourceQuery", Map.of("schemaName", schemaName, "query.queryName", queryName)));
        return new SourceQueryPage(webDriverWrapper.getDriver());
    }

    /** Opens the editor on a given tab, as the metadata editor's Edit Source button does with #metadata. */
    public static SourceQueryPage beginAtHash(WebDriverWrapper webDriverWrapper, String containerPath, String schemaName, String queryName, String hash)
    {
        webDriverWrapper.beginAt(WebTestHelper.buildURL("query", containerPath, "sourceQuery",
                Map.of("schemaName", schemaName, "query.queryName", queryName)) + "#" + hash);
        return new SourceQueryPage(webDriverWrapper.getDriver());
    }

    /** The event key of the tab currently showing, for asserting where a link landed. */
    public String getActiveTab()
    {
        // Scoped to the editor: anything else on the page with tabs would otherwise match first and yield a null
        // data-event-key, which the assertions would silently compare against.
        Locator.XPathLocator selected = Locators.editor.append(Locator.tagWithAttribute("a", "aria-selected", "true"));
        // The React app mounts after the page load completes, so there is no selected tab for a moment.
        return waitForElement(selected, WAIT_FOR_JAVASCRIPT).getAttribute("data-event-key");
    }

    private void selectTab(String eventKey)
    {
        // The React app mounts after the page load completes, so callers arriving straight from a navigation can
        // reach this before the tabs exist.
        waitForElement(Locators.tab(eventKey), WAIT_FOR_JAVASCRIPT);
        Locators.tab(eventKey).findElement(getDriver()).click();
        shortWait().until(d -> "true".equals(Locators.tab(eventKey).findElement(d).getAttribute("aria-selected")));
    }

    public SourceQueryPage viewSource()
    {
        selectTab("sqlSource");
        return this;
    }

    public SourceQueryPage setSource(String sql)
    {
        viewSource();
        setCodeEditorValue(SQL_EDITOR_ID, sql);
        previewStale = true;
        return this;
    }

    public String getSource()
    {
        viewSource();
        return getCodeEditorValue(SQL_EDITOR_ID);
    }

    /**
     * Select "Preview Data". Assumes that data region will refresh.
     * @return the previewed grid
     */
    public DataRegionTable viewData()
    {
        return viewData(Duration.ofSeconds(10));
    }

    public DataRegionTable viewData(Duration timeout)
    {
        // The editor re-runs the preview only when the source changed since the last run, so waiting for a fresh
        // update signal on a tab switch that reuses the rendered grid would hang until the timeout.
        if (previewStale)
        {
            doAndWaitForPageSignal(this::clickDataTab, DataRegion.UPDATE_SIGNAL, new WebDriverWait(getDriver(), timeout));
            previewStale = false;
        }
        else
        {
            clickDataTab();
        }
        return DataRegionTable.DataRegion(getDriver()).waitFor();
    }

    private void clickDataTab()
    {
        selectTab("previewData");
    }

    /** Run the current source and switch to "Preview Data". */
    public DataRegionTable clickExecute()
    {
        // Execute always re-runs, whether or not the source changed, so the signal is always coming.
        doAndWaitForPageSignal(() -> elementCache().executeButton().click(), DataRegion.UPDATE_SIGNAL,
                new WebDriverWait(getDriver(), Duration.ofSeconds(30)));
        previewStale = false;
        return DataRegionTable.DataRegion(getDriver()).waitFor();
    }

    public SourceQueryPage viewMetadata()
    {
        selectTab("xmlMetadata");
        return this;
    }

    public SourceQueryPage setMetadataXml(String xml)
    {
        viewMetadata();
        setCodeEditorValue(METADATA_EDITOR_ID, xml);
        previewStale = true;
        return this;
    }

    public String getMetadataXml()
    {
        viewMetadata();
        return getCodeEditorValue(METADATA_EDITOR_ID);
    }

    public String getName()
    {
        return elementCache().nameInput.getAttribute("value");
    }

    public SourceQueryPage setName(String name)
    {
        setFormElement(elementCache().nameInput, name);
        return this;
    }

    public String getDescription()
    {
        return elementCache().descriptionInput.getAttribute("value");
    }

    public SourceQueryPage setDescription(String description)
    {
        setFormElement(elementCache().descriptionInput, description);
        return this;
    }

    public boolean isInheritable()
    {
        return elementCache().inheritableCheckbox.isSelected();
    }

    public SourceQueryPage setInheritable(boolean inheritable)
    {
        setCheckbox(elementCache().inheritableCheckbox, inheritable);
        return this;
    }

    public boolean isHidden()
    {
        return elementCache().hiddenCheckbox.isSelected();
    }

    public SourceQueryPage setHidden(boolean hidden)
    {
        setCheckbox(elementCache().hiddenCheckbox, hidden);
        return this;
    }

    public SourceQueryPage clickSave()
    {
        // A save reports as "Saved", "Saved with warnings" or "Saved with parse errors" depending on what the query
        // validates to, so wait for any of them rather than for the success styling alone.
        // A previous banner clears itself after five seconds, so waiting for one to appear could be satisfied by
        // one that is already there. Wait for the banner element this save produced, not just for any banner.
        Optional<WebElement> previousBanner = Locators.savedAlert.findOptionalElement(getDriver());
        elementCache().saveButton.click();
        previousBanner.ifPresent(banner -> shortWait().until(ExpectedConditions.stalenessOf(banner)));
        // A failed save never produces a banner at all; report its message rather than timing out on one.
        waitFor(() -> Locators.savedAlert.existsIn(getDriver()) || Locators.saveErrorAlert.existsIn(getDriver()),
                "The save neither reported an outcome nor an error", WAIT_FOR_JAVASCRIPT);
        if (!Locators.savedAlert.existsIn(getDriver()))
            throw new AssertionError("Save failed: " + Locators.saveErrorAlert.findElement(getDriver()).getText());
        return this;
    }

    public ExecuteQueryPage clickSaveAndFinish()
    {
        clickAndWait(elementCache().saveAndFinishButton);
        assertNoLabKeyErrors();
        return new ExecuteQueryPage(getDriver());
    }

    /** @return the text of the error banner the save produced */
    public String clickSaveExpectingError()
    {
        elementCache().saveButton.click();
        // Not Locators.dangerAlert: the parse-error list and the "Saved with parse errors" banner are danger-styled
        // too, and on a query that already has errors one of those matches first, before the save has even returned.
        return waitForElement(Locators.saveErrorAlert, WAIT_FOR_JAVASCRIPT).getText();
    }

    /**
     * Save &amp; Finish navigates even when the query has parse errors, exactly as the ExtJS editor did, so the
     * error is reported by the page it lands on rather than by the editor.
     */
    public String clickSaveAndFinishExpectingError()
    {
        clickAndWait(elementCache().saveAndFinishButton);
        clearCache();
        return waitForElement(org.labkey.test.Locators.labkeyError, WAIT_FOR_JAVASCRIPT).getText();
    }

    /** Open the delete confirmation and confirm it. */
    public void deleteQuery()
    {
        elementCache().deleteButton.click();
        Locator.tagWithClass("div", "modal-content").waitForElement(getDriver(), WAIT_FOR_JAVASCRIPT);
        clickAndWait(Locator.button("Yes, Delete").findElement(
                Locator.tagWithClass("div", "modal-content").findElement(getDriver())));
    }

    public boolean isDeletable()
    {
        return Locators.deleteButton.findOptionalElement(getDriver()).isPresent();
    }

    /** Cancels an editor with no unsaved changes. Use {@link #cancelDiscardingChanges} when there are any. */
    public void clickCancel()
    {
        clickAndWait(elementCache().cancelButton);
    }

    /** Cancels, accepting the unsaved-changes confirmation the LKS host raises while the editor is dirty. */
    public void cancelDiscardingChanges()
    {
        doAndAcceptUnloadAlert(() -> elementCache().cancelButton.click());
    }

    /** The parse errors listed under the code on the tab that is showing. */
    public List<String> getParseErrors()
    {
        // Scoped to the active pane: every tab's pane stays mounted and is only hidden with CSS, and getText()
        // returns "" for an element that is not displayed, so an unscoped search can yield a list of blanks.
        return Locator.tagWithClass("div", "tab-pane").withClass("active")
                .append(Locator.tagWithClass("ul", "query-editor__errors")).append(Locator.tag("li"))
                .findElements(getDriver()).stream().map(WebElement::getText).toList();
    }

    /** False when the SQL pane is read-only, which the editor explains in the pane as the ExtJS editor did. */
    public boolean isSourceEditable()
    {
        viewSource();
        // The in-pane message is only rendered for a user who can save; one who cannot gets a top-level banner and
        // no Save button instead, so checking the pane alone would call a read-only editor editable.
        if (!isEditable())
            return false;
        return !Locators.pane("sqlSource")
                .append(Locator.tagWithClass("div", "query-editor__pane-message"))
                .existsIn(getDriver());
    }

    public boolean isEditable()
    {
        return Locators.saveButton.findOptionalElement(getDriver()).isPresent();
    }

    @Override
    protected ElementCache newElementCache()
    {
        return new ElementCache();
    }

    public static class Locators
    {
        public static Locator.XPathLocator editor = Locator.tagWithClass("div", "query-editor");
        public static Locator.XPathLocator successAlert = Locator.tagWithClass("div", "alert-success");
        /** Any of the save-outcome banners, whatever the query validated to. */
        public static Locator.XPathLocator savedAlert = Locator.tagWithClass("div", "alert").startsWith("Saved");
        public static Locator.XPathLocator dangerAlert = Locator.tagWithClass("div", "alert-danger");
        /** The banner for a save that failed outright, as opposed to one that saved with parse errors. */
        public static Locator.XPathLocator saveErrorAlert = Locator.tagWithClass("div", "query-editor__save-error");
        public static Locator.XPathLocator warningAlert = Locator.tagWithClass("div", "alert-warning");
        public static Locator.XPathLocator saveButton = Locator.button("Save");
        public static Locator.XPathLocator deleteButton = Locator.button("Delete Query");

        public static Locator.XPathLocator tab(String eventKey)
        {
            return Locator.tagWithAttribute("a", "data-event-key", eventKey);
        }

        /** The pane for a tab, used to scope a control that appears on more than one tab. */
        public static Locator.XPathLocator pane(String eventKey)
        {
            // The id carries a per-mount prefix, so match its suffix rather than the whole thing.
            return Locator.tagWithClass("div", "tab-pane").withAttributeContaining("id", "-pane-" + eventKey);
        }
    }

    protected class ElementCache extends LabKeyPage<?>.ElementCache
    {
        private final WebElement nameInput = Locator.id("query-properties-name").findWhenNeeded(this);
        private final WebElement descriptionInput = Locator.id("query-properties-description").findWhenNeeded(this);
        private final WebElement inheritableCheckbox = Locator.id("query-properties-inheritable").findWhenNeeded(this);
        private final WebElement hiddenCheckbox = Locator.id("query-properties-hidden").findWhenNeeded(this);
        private final WebElement saveButton = Locators.saveButton.findWhenNeeded(this);
        private final WebElement saveAndFinishButton = Locator.button("Save & Finish").findWhenNeeded(this);
        private final WebElement cancelButton = Locator.button("Cancel").findWhenNeeded(this);
        private final WebElement deleteButton = Locators.deleteButton.findWhenNeeded(this);

        /** Execute appears on both editor tabs, so take the one on the tab that is showing. */
        private WebElement executeButton()
        {
            return Locator.tagWithClass("button", "query-editor__execute").findElement(
                    Locator.tagWithClass("div", "tab-pane").withClass("active").findElement(getDriver()));
        }
    }
}
