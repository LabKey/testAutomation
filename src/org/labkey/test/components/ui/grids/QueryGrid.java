/*
 * Copyright (c) 2019-2026 LabKey Corporation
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
package org.labkey.test.components.ui.grids;

import org.jetbrains.annotations.Nullable;
import org.junit.Assert;
import org.labkey.test.Locator;
import org.labkey.test.WebDriverWrapper;
import org.labkey.test.components.bootstrap.Panel;
import org.labkey.test.components.html.BootstrapMenu;
import org.labkey.test.components.react.MultiMenu;
import org.labkey.test.components.react.QueryChartDialog;
import org.labkey.test.components.react.QueryChartPanel;
import org.labkey.test.components.react.ReactCheckBox;
import org.labkey.test.components.ui.FilterStatusValue;
import org.labkey.test.util.selenium.WebElementUtils;
import org.openqa.selenium.Keys;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.interactions.Actions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.labkey.test.WebDriverWrapper.WAIT_FOR_JAVASCRIPT;

/**
 * The 'grid' element that contains two components.
 * <p>The first component is a grid header bar which contains the search input, the paging
 * controls, 'Select All' controls, filter status display, etc...
 * </p>
 * <p>The second component is the responsive grid which is the grid data.</p>
 */
public class QueryGrid extends ResponsiveGrid<QueryGrid>
{
    private final WebDriver _driver;
    private final WebElement _queryGridPanel;

    private QueryGrid(WebElement element, WebDriver driver)
    {
        super(element, driver);
        _queryGridPanel = element;
        _driver = driver;
    }

    protected QueryGrid(QueryGrid wrappedGrid)
    {
        this(wrappedGrid.getComponentElement(), wrappedGrid.getDriver());
    }

    @Override
    public WebElement getComponentElement()
    {
        return _queryGridPanel;
    }

    @Override
    public WebDriver getDriver()
    {
        return _driver;
    }

    /**
     * Returns the first row with a column text equivalent to the supplied text
     * @param text column text to search for
     * @return row data
     */
    public Map<String, String> getRowMapByLabel(String text)
    {
        return getRow(text).getRowMapByLabel();
    }

    /**
     * Returns the first row with the supplied text in the specified column
     * @param columnIdentifier    The text in the column header cell
     * @param text text in the data cell
     * @return row data
     */
    public Map<String, String> getRowMapByLabel(CharSequence columnIdentifier, String text)
    {
        return getRow(columnIdentifier, text).getRowMapByLabel();
    }

    /**
     * returns the first row with matching text in the specified column(s)
     * @param partialMap Map where keys are columnText, values are full text
     * @return row data
     */
    public Map<String, String> getRowMapByLabel(Map<String, String> partialMap)
    {
        return getRow(partialMap).getRowMapByLabel();
    }

    /**
     * returns the first row with a descendant matching the supplied locator
     * @param containing Locator for an element in the row
     * @return row data
     */
    public Map<String, String> getRowMapByLabel(Locator.XPathLocator containing)
    {
        return getRow(containing).getRowMapByLabel();
    }

    /**
     * Selects or un-selects the first row with the specified text in the specified column
     * @param columnIdentifier The exact text of the column header
     * @param text The full text of the cell to match
     * @param checked Whether to check the box
     * @return this grid
     */
    @Override
    public QueryGrid selectRow(CharSequence columnIdentifier, String text, boolean checked)
    {
        getRow(columnIdentifier, text).select(checked);
        return this;
    }

    // subcomponent getters

    public GridBar getGridBar()
    {
        return elementCache().gridBar;
    }

    /**
     * Get every value in the filter status bar, including the applied search and a view's filters.
     */
    public List<FilterStatusValue> getFilterStatusValues()
    {
        return elementCache().getFilterStatusFilterValues();
    }

    public List<FilterStatusValue> getFilterStatusValues(FilterStatusValue.FilterStatusType type)
    {
        return new FilterStatusValue.FilterStatusValueFinder(getDriver()).withType(type)
                .findAll(elementCache().filterStatusPanel);
    }

    /**
     * Get the search applied from the search input. A saved view's search shows as a locked value, which the search
     * input never replaces, so it isn't included.
     */
    public Optional<FilterStatusValue> getSearchStatusValue()
    {
        return getFilterStatusValues(FilterStatusValue.FilterStatusType.search).stream()
                .filter(value -> !value.isLocked())
                .findFirst();
    }

    /**
     * @return the term of the applied search, or an empty string if there is none
     */
    public String getAppliedSearch()
    {
        return getSearchStatusValue().map(FilterStatusValue::getText).orElse("");
    }

    /**
     * Click the applied search, which puts its term back in the search input and reopens the suggestion menu.
     */
    public SearchSuggestionMenu editSearch()
    {
        getSearchStatusValue()
                .orElseThrow(() -> new IllegalStateException("No search is applied to the grid."))
                .open();
        return getGridBar().getSearchSuggestionMenu().waitForSuggestions();
    }

    /**
     * Get the text of the filter(s).
     *
     * @return List of text filters.
     */
    public List<String> getFilterStatusValuesText()
    {
        return getFilterStatusValues()
                .stream().map(FilterStatusValue::getText)
                .collect(Collectors.toList());
    }

    /**
     * Get a map of the filters. Use the filter text as the key, the filter element will be the value.
     * It is possible, but rare, to have two or more filters with the exact same text. For example columns labels could
     * be changed to be identical (and the same filter is applied). If that happens any filters after the first one will
     * have a sequential number attached to their key value.
     *
     * @return Map of filters. Filter text is key.
     */
    public Map<String, FilterStatusValue> getMapOfFilterStatusValues()
    {
        Map<String, FilterStatusValue> filterMap = new HashMap<>();
        Map<String, Integer> filterCount = new HashMap<>();

        List<FilterStatusValue> filters = getFilterStatusValues();

        for (FilterStatusValue fsv : filters)
        {
            String filterText = fsv.getText();

            // Check if this filter text has already been saved. If it has, avoid a duplicate key error by adding a
            // number to key value for the next entry.
            if (filterCount.containsKey(filterText))
            {
                int count = filterCount.get(filterText) + 1;
                filterText = String.format("%s_%d", filterText, count);
                filterCount.replace(filterText, count);
            }
            else
            {
                filterCount.put(filterText, 1);
            }

            filterMap.put(filterText, fsv);
        }

        return filterMap;
    }

    /**
     * Find a filter by the text displayed and remove it. Will wait for the grid to refresh before returning.
     *
     * @param filterText The text of the filter to remove.
     * @return This grid.
     */
    public QueryGrid removeFilter(String filterText)
    {
        doAndWaitForUpdate(()->getMapOfFilterStatusValues().get(filterText).remove());
        return this;
    }

    // record count

    public int getRecordCount()
    {
        return getGridBar().getRecordCount();
    }

    /**
     * The "Last Page" jump is hidden when the total row count is capped, because the true last page is unknown.
     * @return true if the grid can jump to its last page
     */
    public boolean canJumpToLastPage()
    {
        return getGridBar().canJumpToLastPage();
    }

    public QueryGrid waitForRecordCount(int expectedCount)
    {
        return waitForRecordCount(expectedCount, WAIT_FOR_JAVASCRIPT);
    }

    public QueryGrid waitForRecordCount(int expectedCount, int milliseconds)
    {
        WebDriverWrapper.waitFor(()-> getRecordCount() == expectedCount,
                "did not get to the expected record count ["+expectedCount+"] in time",  milliseconds);
        return this;
    }

    @Override
    public void doAndWaitForUpdate(Runnable func)
    {
        super.doAndWaitForUpdate(() ->
        {
            UpdateWatch watch = watchForUpdate();
            func.run();
            waitForUpdate(watch);
        });
    }

    /**
     * Snapshot the grid before an action that reloads its rows or selections, then pass the result to
     * {@link #waitForUpdate(UpdateWatch)} after the action.
     * @return the snapshot, or null when the grid can't be watched: an older build's grid without a selection column
     */
    public @Nullable UpdateWatch watchForUpdate()
    {
        String loadCount = getComponentElement().getDomAttribute(LOAD_COUNT_ATTRIBUTE);
        if (loadCount != null)
        {
            // A remounted grid restarts its load count at 0, so mark this one to tell a replacement apart
            String marker = UUID.randomUUID().toString();
            getWrapper().executeScript("arguments[0].setAttribute(arguments[1], arguments[2]);",
                    getComponentElement(), WATCH_MARKER_ATTRIBUTE, marker);
            return new UpdateWatch(loadCount, null, marker);
        }

        if (!hasSelectColumn())
            return null;

        // Older @labkey/components builds have no load count, but remount the selection status on every load
        return new UpdateWatch(null, Locators.selectionStatusContainerLoc.waitForElement(this, 5_000), null);
    }

    /**
     * Wait for the load that started after {@link #watchForUpdate()} to finish.
     */
    public void waitForUpdate(@Nullable UpdateWatch watch)
    {
        waitForUpdate(watch, getWrapper().shortWait());
    }

    /**
     * Wait, as long as the given wait allows, for the load that started after {@link #watchForUpdate()} to finish.
     */
    public void waitForUpdate(@Nullable UpdateWatch watch, WebDriverWait wait)
    {
        if (watch == null)
            return;

        String loadCount = watch.loadCount();
        WebElement status = watch.status();
        if (loadCount != null)
        {
            // A replaced grid, stale or lacking the marker, counts as updated
            wait.until(_ -> {
                try
                {
                    WebElement grid = getComponentElement();
                    return !Objects.equals(watch.marker(), grid.getDomAttribute(WATCH_MARKER_ATTRIBUTE))
                            || !loadCount.equals(grid.getDomAttribute(LOAD_COUNT_ATTRIBUTE));
                }
                catch (StaleElementReferenceException e)
                {
                    return true;
                }
            });
            if (ExpectedConditions.stalenessOf(getComponentElement()).apply(getDriver()))
                return; // The caller has to find the new grid to query it
        }
        else if (status != null)
            wait.until(ExpectedConditions.stalenessOf(status));

        if (hasSelectColumn())
            wait.until(_ -> Locators.selectionStatusContainerLoc.existsIn(this));
    }

    /**
     * The grid's state before an update: its load count, or, on builds without one, its selection status element.
     */
    public record UpdateWatch(@Nullable String loadCount, @Nullable WebElement status, @Nullable String marker) {}


    // search, sort and filter methods

    /**
     * Search all fields for the term (the Q filter) and wait for the grid to refresh, unless that search is already
     * applied. See {@link GridBar#searchFor(String)}.
     */
    public QueryGrid search(String searchTerm)
    {
        if (!searchTerm.equals(getAppliedSearch()))
            getGridBar().searchFor(searchTerm);

        return this;
    }

    /**
     * Remove the applied search, if any, and empty the search input.
     */
    public QueryGrid clearSearch()
    {
        getGridBar().clearSearch();
        return this;
    }

    /**
     * Remove every value in the filter status bar, including the applied search.
     */
    public QueryGrid clearFilters()
    {
        List<FilterStatusValue> valueItems = elementCache().getFilterStatusFilterValues();
        for (int i = valueItems.size() - 1 ; i >= 0; i--) // dismiss from the right first;
        {
            FilterStatusValue obValue = valueItems.get(i);
            doAndWaitForUpdate(obValue::remove);
        }

        Assert.assertEquals("Not all of the filter values were cleared.", 0, elementCache().getFilterStatusFilterValues().size());
        return this;
    }

    public boolean hasRemoveAllButton()
    {
        return elementCache().removeAllFilters.isDisplayed();
    }

    /**
     * Click 'Remove all', which also removes the applied search.
     */
    public QueryGrid clickRemoveAllButton()
    {
        doAndWaitForUpdate(()->elementCache().removeAllFilters.click());
        return this;
    }

    public boolean hasSelectAllButton()
    {
        return elementCache().selectAllBtnLoc.findWhenNeeded(this).isDisplayed();
    }

    public WebElement getSelectAllButton()
    {
        return elementCache().selectAllBtnLoc.findWhenNeeded(this);
    }

    /**
     *  Selects all rows in the target domain, including those on other pages, if there are any
     */
    public QueryGrid selectAllRows()
    {
        WebElement selectAllBtn = elementCache().selectAllBtnLoc.findWhenNeeded(elementCache());
        if (selectAllBtn.isDisplayed())
        {
            doAndWaitForUpdate(selectAllBtn::click);
        }
        else
        {
            ReactCheckBox selectAll = selectAllBox();
            // The select-all box waits for each update it starts
            if (selectAll.isIndeterminate() || !selectAll.isChecked())
            {
                selectAllOnPage(true, null);
            }
        }

        return this;
    }

    public boolean hasItemsSelected()
    {
        return Locator.byClass("selection-status__count").existsIn(elementCache());
    }

    public String getSelectionStatusCount()
    {
        // note: this element is only present when some number of rows in the set are selected
        Optional<WebElement> selectionStatus = Locator.tagWithClass("span", "selection-status__count")
                .findOptionalElement(this);
        return selectionStatus.map(WebElement::getText).orElse(null);
    }

    public QueryGrid clearAllSelections()
    {
        if (hasItemsSelected())
        {
            WebElement clearBtn = elementCache().clearBtnLoc.findWhenNeeded(elementCache());
            if (clearBtn.isDisplayed())
            {
                doAndWaitForUpdate(clearBtn::click);
            }
            else
            {
                // The select-all box waits for each update it starts, and starts none when already unchecked
                selectAllOnPage(false);
            }
        }

        Assert.assertFalse("Did not successfully clear all the selected items in the grid.", hasItemsSelected());

        return this;
    }

    /**
     * Selects a range of rows in the current view.
     * If the range is within a range of already-selected rows, will deselect the specified range
     * @param start the starting index (0-based), of non-header rows with checkboxes
     * @param end the ending index
     * @return  the current instance
     */
    public QueryGrid shiftSelectRange(int start, int end)
    {
        var checkBoxes = Locator.tagWithClass("input", "grid-panel__row-checkbox").findElements(this);
        getWrapper().scrollIntoView(checkBoxes.getFirst(), true); // scroll the top row to the top
        // Checkboxes are disabled while a selection saves, so the shift-click waits for the first click to finish
        doAndWaitForUpdate(() -> checkBoxes.get(start).click());
        doAndWaitForUpdate(() -> new Actions(getDriver())
                .keyDown(Keys.SHIFT)
                .click(checkBoxes.get(end))
                .keyUp(Keys.SHIFT)
                .perform());
        return this;
    }

    /**
     * Select a view from the 'Views' menu.
     *
     * @param viewName Name of the view to select.
     * @return This grid.
     */
    public QueryGrid selectView(String viewName)
    {
        String currentView = getViewName();

        // The menu option (viewName) would be "Default" but the text on the grid id "Default View". They are the same.
        if (currentView.equalsIgnoreCase("default view"))
            currentView = "Default";

        // Clicking the view already shown will not cause a refresh of the grid.
        if (!currentView.equalsIgnoreCase(viewName))
            doAndWaitForUpdate(() -> elementCache().viewMenu.clickSubMenu(false, viewName));

        return this;
    }

    public List<String> getViewMenuText()
    {
        BootstrapMenu menu = elementCache().viewMenu;
        menu.expand();
        return menu.findVisibleMenuItems().stream().map(WebElement::getText)
                .toList();
    }

    /**
     * Customize the view. Use the 'Customize Grid View' menu option.
     *
     * @return A {@link FieldSelectionDialog}.
     */
    public FieldSelectionDialog customizeView()
    {
        elementCache().viewMenu.clickSubMenu(false, "Customize Grid View");
        return new FieldSelectionDialog(getDriver(), this);
    }

    public QueryGrid saveViewViaButton()
    {
        elementCache().saveViewButton.click();
        return this;
    }

    /**
     * Save the grid view. Use the 'Save Grid View' menu option which will always show the save dialog.
     *
     * @return A {@link SaveViewDialog}.
     */
    public SaveViewDialog saveView()
    {
        elementCache().viewMenu.clickSubMenu(false, "Save Grid View");
        return new SaveViewDialog(getDriver(), this);
    }

    /**
     * Use the grid menu to save a view with the given name. View will not be default or
     * shared with sub folders.
     *
     * @param viewName The name to save the view as.
     */
    public void saveView(String viewName)
    {
        saveView(viewName, false, false);
    }

    /**
     * Use the grid menu to save a view with the given name. View will not be default. It may be
     * shared with sub folders and may be shared with all users.
     *
     * @param viewName      The name to save the view as.
     * @param makeAvailable Make the view available to sub folders.
     * @param makeShared    Make the view shared with all users
     */
    public void saveView(String viewName, boolean makeAvailable, boolean makeShared)
    {
        elementCache().viewMenu.clickSubMenu(false, "Save Grid View");
        SaveViewDialog dialog = new SaveViewDialog(getDriver(), this);
        dialog.setMakeCustom()
                .setViewName(viewName);

        if (makeAvailable)
        {
            Assert.assertTrue("The option to make view available to sub folders is not present on the dialog.",
                    dialog.isMakeAvailableVisible());

            dialog.setMakeAvailable(true);
        }
        else
        {
            // If setting 'Make available' to false no need to assert control is present. If the option isn't present
            // the view will not be visible to sub folders by default.
            if (dialog.isMakeAvailableVisible())
                dialog.setMakeAvailable(false);
        }

        if (makeShared)
        {
            Assert.assertTrue("The option to make the view shared is not present on the dialog.", dialog.isMakeSharedVisible());
            dialog.setMakeShared(true);
        }
        else
        {
            if (dialog.isMakeSharedVisible())
                dialog.setMakeShared(false);
        }

        dialog.saveView();
    }

    /**
     * Save the view as the default view. Do not make default view available to sub-folders.
     */
    public void saveViewAsDefault()
    {
        saveViewAsDefault(false);
    }

    /**
     * Save the view as the default. Can be made available to sub folders.
     *
     * @param makeAvailable If true will be default view in sub folders, if false will not be.
     */
    public void saveViewAsDefault(boolean makeAvailable)
    {
        elementCache().viewMenu.clickSubMenu(false, "Save Grid View");
        SaveViewDialog dialog = new SaveViewDialog(getDriver(), this);
        dialog.setMakeDefault();

        if (makeAvailable)
        {
            Assert.assertTrue("The option to make view available to sub folders is not present on the dialog.",
                    dialog.isMakeAvailableVisible());

            dialog.setMakeAvailable(true);
        }
        else
        {
            // If setting 'Make available' to false no need to assert control is present. If the option isn't present
            // the view will not be visible to sub folders by default.
            if (dialog.isMakeAvailableVisible())
                dialog.setMakeAvailable(false);
        }

        dialog.saveView();
    }

    /**
     * Open a {@link ManageViewsDialog}. Use the 'Manage Saved Views' menu option.
     *
     * @return A {@link ManageViewsDialog}.
     */
    public ManageViewsDialog manageViews()
    {
        elementCache().viewMenu.clickSubMenu(false, "Manage Saved Views");
        return new ManageViewsDialog(getDriver());
    }

    /**
     * If there are no saved views and the default view has not been changed the Manage Saved Views menu item will not be enabled.
     *
     * @return True if 'Manage Saved Views' menu item is enabled, false otherwise.
     */
    public boolean isManageViewsEnabled()
    {
        List<WebElement> menuItems = elementCache().viewMenu.findVisibleMenuItemsWithClass("disabled");
        for (WebElement menuItem : menuItems)
        {
            // Why does menuItem.getText() return an empty string here?
            if (menuItem.getDomProperty("text").contains("Manage Saved Views"))
                return false;
        }

        return true;
    }

    /**
     * Get the Edit Status text shown in the header. If no status is shown an empty string is returned.
     *
     * @return The edit status text.
     */
    public String getEditAlertText()
    {
        // Not sure how reliable this will be. It is possible that the automation can cause two statuses to show up, the
        // 'EDITED' status and the 'SAVED' status can be there at the same time. May need to add a check in the save button
        // and save menu code.
        // If two alerts are show, this will grab the first which may disappear after it's display status is checked but
        // before the text is gathered.
        // The 'SAVED' status will fade away slowly (by design). It is possible, but less likely, that it will disappear after
        // the call to isDisplayed but before the getText.
        WebElement editAlert = Locator.tagWithClass("span", "view-edit-alert").findWhenNeeded(elementCache().panelHeader());

        if (editAlert.isDisplayed())
            return editAlert.getText();
        return "";
    }

    /**
     * Get the name of the current view. The name is in the panel header. If there is no panel header then the view is
     * the default view and an empty string is returned.
     *
     * @return The name of the grid view from the header. Empty string if no header (default view).
     */
    public String getViewName()
    {
        // The header re-renders while the grid reloads, so find it again if it goes stale
        return getWrapper().shortWait().ignoring(StaleElementReferenceException.class).until(_ -> readViewName());
    }

    private String readViewName()
    {
        String viewName;

        // Unfortunately the view name in the header is not in a separate element. Getting the text from the panel header
        // will result in the edit alert text and button text being included.
        // There is a possible issue if the alert text is 'UPDATED'. This text will fade out and may return a -1 when
        // calling headerText.indexOf(alertText). Trying to minimize that by first getting the alert text then the header text.
        //
        // If this proves to be unreliable it might be easier/safer to return the panel header text and let the test do
        // a .contains() on it to see if it has the expected header.
        WebElement panelHeader = elementCache().panelHeader();

        // The view name in the header is not in a separate element.
        if (panelHeader.isDisplayed())
            viewName = WebElementUtils.getTextNodeWithin(panelHeader);
        else
            viewName = "";

        return viewName.trim();
    }

    /**
     * Click the Undo button in the header. Will wait for the grid to update.
     *
     * @return This grid.
     */
    public QueryGrid clickUndoButton()
    {
        WebElement undoButton = Locator.buttonContainingText("Undo").findElement(elementCache().panelHeader());

        // Wait for the grid to update.
        doAndWaitForUpdate(undoButton::click);

        return this;
    }

    /**
     * Is the 'Undo' button visible on the grid.
     *
     * @return True if visible, false otherwise.
     */
    public boolean isUndoButtonVisible()
    {
        return Locator.buttonContainingText("Undo").findWhenNeeded(elementCache().panelHeader()).isDisplayed();
    }

    /**
     * Click the Save (View) button in the grid header. If the grid is showing the default view clicking save will show
     * a {@link SaveViewDialog}, otherwise clicking save will save the changes to the view currently applied to the grid.
     *
     * @param expectSaveDialog Indicate if a 'Save View' dialog is expected. Should only happen if you are saving the default view.
     * @return A {@link SaveViewDialog} or null if a saved dialog is not expected.
     */
    public SaveViewDialog clickSaveButton(boolean expectSaveDialog)
    {
        WebElement saveButton = Locator.buttonContainingText("Save").findElement(elementCache().panelHeader());
        saveButton.click();

        if (expectSaveDialog)
            return new SaveViewDialog(getDriver(), this);

        getWrapper().shortWait().until(ExpectedConditions.stalenessOf(saveButton));
        return null;
    }

    /**
     * Click the 'Save as...' drop down button menu option to change the view name. The 'Save as...' option will not be
     * visible if the default view is being changed.
     *
     * @return A {@link SaveViewDialog}
     */
    public SaveViewDialog clickSaveAsButton()
    {
        BootstrapMenu bootstrapMenu = new BootstrapMenu(getDriver(), elementCache().panelHeader());
        bootstrapMenu.clickSubMenu(false, "Save as...");

        return new SaveViewDialog(getDriver(), this);
    }

    /**
     * Is the 'Save' button visible on the grid.
     *
     * @return True if visible, false otherwise.
     */
    public boolean isSaveButtonVisible()
    {
        return Locator.buttonContainingText("Save").isDisplayed(elementCache().panelHeader());
    }

    /**
     * This will clear any selections, filters and search terms currently applied to the grid, and then apply the default
     * view. If revertDefaultView is true it will revert the default view before applying it.
     *
     * @param revertDefaultView If true will revert the default view, if false will apply the default view with any
     *                          modifications it might have.
     * @return This grid.
     */
    public QueryGrid resetToDefaultState(boolean revertDefaultView)
    {

        // Unfortunately cannot just apply the 'Default' view to reset. For example if filters have been applied to the
        // grid, and it is the default view, selecting the 'Default' view from the menu is a no-op and will not clear
        // any filters.
        clearFilters();
        clearSearch();

        // Apply the default view. This should restore any columns that have been hidden.
        if (revertDefaultView && isManageViewsEnabled())
        {
            // If there are views to be managed it is possible the default view was changed.
            manageViews().revertDefaultView().dismiss();
        }

        // If the panelHeader is visible then we probably have a non-default view
        if (elementCache().panelHeader().isDisplayed())
            selectView("Default");

        // If after selecting the 'Default' view there is still a 'Undo' button visible it means the current view is the
        // default view that has been modified but not saved.
        if (isUndoButtonVisible())
            clickUndoButton();

        // Save clearing the selection for the last.
        clearAllSelections();

        return this;
    }

    public QueryChartPanel showChart(String chartName)
    {
        elementCache().chartsMenu.clickSubMenu(false, chartName);
        return getChartPanel(chartName);
    }

    public QueryChartDialog createChart()
    {
        elementCache().chartsMenu.clickSubMenu(false, "Create Chart");
        return new QueryChartDialog("Create Chart", getDriver(), this);
    }

    public boolean createChartIsDisabled()
    {
        return chartIsDisabled("Create Chart");
    }

    public boolean chartIsDisabled(String name)
    {
        elementCache().chartsMenu.expand();
        return elementCache().chartsMenu.menuItemIsDisabled(name);
    }

    public boolean chartIsSelected(String name)
    {
        elementCache().chartsMenu.expand();
        List<WebElement> menuItems = elementCache().chartsMenu.findVisibleMenuItems();

        Optional<WebElement> menuItem = menuItems.stream().filter(item -> item.getText().contains(name)).findFirst();

        if (menuItem.isEmpty()) {
            throw new NoSuchElementException(String.format("Could not find chart menu item %s", name));
        }

        WebElement checkbox = menuItem.get().findElement(Locator.byClass("chart-menu-checkbox"));

        return checkbox.getAttribute("class").contains("fa-check-square");
    }

    /*
        gets a chart panel that is already being shown for a given chart name
     */
    public QueryChartPanel getChartPanel(String name)
    {
        return new QueryChartPanel.QueryChartPanelFinder(getDriver(), this, name).waitFor(this);
    }

    public WebElement showRReport(String reportName)
    {
        elementCache().chartsMenu.clickSubMenu(false, reportName);
        return elementCache().rReport();
    }

    public void closeChart(String name)
    {
        getChartPanel(name).clickClose();
    }

    @Override
    protected ElementCache newElementCache()
    {
        return new ElementCache();
    }

    @Override
    protected ElementCache elementCache()
    {
        return (ElementCache) super.elementCache();
    }

    // Set by GridPanel each time its rows or selections finish loading
    private static final String LOAD_COUNT_ATTRIBUTE = "data-load-count";
    private static final String WATCH_MARKER_ATTRIBUTE = "data-test-update-watch";

    protected static class Locators
    {
        static final Locator.XPathLocator selectionStatusContainerLoc = Locator.byClass("selection-status");
    }

    protected class ElementCache extends ResponsiveGrid<QueryGrid>.ElementCache
    {

        final GridBar gridBar = new GridBar.GridBarFinder().findWhenNeeded(QueryGrid.this);

        final WebElement saveViewButton = Locator.button("Save").findWhenNeeded(getDriver());

        final BootstrapMenu viewMenu = new MultiMenu.MultiMenuFinder(getDriver()).withText("Views").findWhenNeeded(this);

        final Locator selectAllBtnLoc = Locators.selectionStatusContainerLoc.append(Locator.byClass("selection-status__select-all")
            .childTag("button"));
        final Locator clearBtnLoc = Locators.selectionStatusContainerLoc.append(Locator.byClass("selection-status__clear-all")
            .childTag("button"));

        final WebElement filterStatusPanel = Locator.css("div.grid-panel__filter-status").findWhenNeeded(this);

        public List<FilterStatusValue> getFilterStatusFilterValues()
        {
            return new FilterStatusValue.FilterStatusValueFinder(getDriver()).findAll(filterStatusPanel);
        }

        final WebElement removeAllFilters = Locator.byClass("remove-all-filters").refindWhenNeeded(this);

        // The panel header element which will contain the edit status text, the view name and the Save & Undo buttons.
        // If this is the default view this will not be present.
        public WebElement panelHeader()
        {
            return Locator.xpath("preceding-sibling::*[contains(@class,'panel-heading')]").findWhenNeeded(this);
        }

        final BootstrapMenu chartsMenu = new MultiMenu.MultiMenuFinder(getDriver()).withText("Charts").findWhenNeeded(this);

        final WebElement chartPanel = Locator.byClass("chart-panel").refindWhenNeeded(this);

        public WebElement svgChart()
        {
            return Locator.byClass("svg-chart").waitForElement(elementCache().chartPanel, WAIT_FOR_JAVASCRIPT);
        }

        public WebElement rReport()
        {
            return Locator.byClass("r-report").waitForElement(elementCache().chartPanel, WAIT_FOR_JAVASCRIPT);
        }

        final WebElement closeButton = Locator.tagContainingText("button", "Close").refindWhenNeeded(chartPanel);

    }

    public static class QueryGridFinder extends WebDriverComponentFinder<QueryGrid, QueryGridFinder>
    {
        private final Locator.XPathLocator _baseLocator = Locator.tagWithClass("div", "grid-panel__body")
                .withDescendant(ResponsiveGrid.Locators.responsiveGrid());
        private Locator _locator;

        /**
         * Find the first div with a class of grid-panel and assume the grid panel is in there.
         *
         * @param driver Reference to a WebDriver.
         */
        public QueryGridFinder(WebDriver driver)
        {
            super(driver);
            _locator = _baseLocator;
        }

        public QueryGridFinder inPanelWithHeaderText(String panelHeading)
        {
            _locator = new Panel.PanelFinder(getDriver()).withTitle(panelHeading).buildLocator()
                    .append(_baseLocator);
            return this;
        }

        @Override
        protected QueryGrid construct(WebElement el, WebDriver driver)
        {
            return new QueryGrid(el, driver);
        }

        @Override
        protected Locator locator()
        {
            return _locator;
        }
    }
}
