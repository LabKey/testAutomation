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

import org.junit.Assert;
import org.labkey.test.BootstrapLocators;
import org.labkey.test.Locator;
import org.labkey.test.components.Component;
import org.labkey.test.components.WebDriverComponent;
import org.labkey.test.components.html.Input;
import org.labkey.test.components.react.MultiMenu;
import org.labkey.test.components.ui.Pager;
import org.labkey.test.components.ui.grids.SearchSuggestionMenu.SuggestionKind;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static org.labkey.test.WebDriverWrapper.sleep;

/**
 * Wrapper for QueryGrid pager and some standard query grid menus
 */
public class GridBar extends WebDriverComponent<GridBar.ElementCache>
{
    private static final int SUGGESTION_ATTEMPTS = 2;

    private final WebElement _gridBarElement;
    private final QueryGrid _queryGrid;

    protected GridBar(WebElement element, QueryGrid queryGrid)
    {
        _gridBarElement = element;
        _queryGrid = queryGrid;  // The query grid that is associated with this bar.
    }

    @Override
    protected WebDriver getDriver()
    {
        return _queryGrid.getDriver();
    }

    @Override
    public WebElement getComponentElement()
    {
        return _gridBarElement;
    }

    public File exportData(ExportType exportType)
    {
        return elementCache().exportMenu.exportData(exportType);
    }

    public File exportData(ExportType exportType, int index)
    {
        return elementCache().exportMenu.exportData(exportType, index);
    }

    public File exportData(ExportType exportType, ExportHeaderType headerType)
    {
        return elementCache().exportMenu.exportData(exportType, headerType);
    }

    public File exportStorageMap()
    {
        return elementCache().exportMenu.exportStorageMap();
    }

    public TabSelectionExportDialog openExcelTabsModal()
    {
        return elementCache().exportMenu.openExcelTabsModal();
    }

    public TabSelectionExportDialog openExcelTabsModal(ExportHeaderType headerType)
    {
        return elementCache().exportMenu.openExcelTabsModal(headerType);
    }

    public SequenceExportDialog openFastaExport(String entityNoun)
    {
        return elementCache().exportMenu.openFastaExport(entityNoun);
    }

    public void clickExportOption(ExportType exportType)
    {
        elementCache().exportMenu.clickExportOption(exportType);
    }

    public boolean hasExportOption(ExportType exportType)
    {
        return elementCache().exportMenu.hasExportOption(exportType);
    }

    /**
     * gets the Pager for the current grid, if it exists.
     * If the grid is filtered down to an empty set or if there are no loaded rows, it will not be present
     * @return grid pager
     */
    public Pager pager()
    {
        return new Pager.PagerFinder(getDriver(), _queryGrid).waitFor(this);
    }

    /**
     * Says whether the grid currently shows a pager (e.g., when filtered down to zero or not loaded, the pager will not be present)
     * @return <code>true</code> if grid has a pager
     */
    public boolean hasPager()
    {
        return new Pager.PagerFinder(getDriver(), _queryGrid).findOptional(this).isPresent();
    }

    /**
     * uses the pager to select a page from the pager dropdown list
     * @param page the text of the list item to be clicked
     */
    public GridBar jumpToPage(String page) // e.g. "First Page"|"Last Page"
    {
        pager().jumpToPage(page);
        return this;
    }

    /**
     * gets the current page number
     */
    public int getCurrentPage()
    {
        return pager().getCurrentPage();
    }

    /**
     * selects the number of rows to be shown per page
     */
    public GridBar selectPageSize(int pageSize)
    {
        pager().selectPageSize(String.valueOf(pageSize));
        return this;
    }

    public int getPageSize()
    {
        return pager().getPageSize();
    }

    public int getRecordCount()
    {
        try
        {
            return pager().total();
        }
        catch (NoSuchElementException | StaleElementReferenceException nse)
        {
            // If the paging count isn't present return the number of rows in the grid.
            return _queryGrid.getRows().size();
        }
    }

    public boolean isOnFirstPage()
    {
        return !pager().isPreviousEnabled();
    }

    public boolean isOnLastPage()
    {
        return !pager().isNextEnabled();
    }

    public boolean canJumpToLastPage()
    {
        return pager().isLastPageAvailable();
    }

    /**
     * clicks the 'next' button on the pager associated with this grid and waits for the grid to update
     */
    public QueryGrid clickNext()
    {
        pager().clickNext();
        return _queryGrid;
    }

    /**
     * clicks the 'previous' button on the pager and waits for the grid to update
     */
    public QueryGrid clickPrevious()
    {
        pager().clickPrevious();
        return _queryGrid;
    }

    /**
     * Click a button on the grid bar with the given text.
     * @param buttonText Button text.
     */
    public void clickButton(String buttonText)
    {
        var btn = BootstrapLocators.button(buttonText).waitForElement(this, 5_000);
        getWrapper().shortWait().until(ExpectedConditions.elementToBeClickable(btn));   // for cases when a disabled button
        btn.click();                                                                    // awaits being enabled, for example by selecting grid items
    }

    private MultiMenu getMultiMenu(String buttonText)
    {
        MultiMenu multiMenu = null;
        boolean found = false;
        int tries = 1;

        // Sometimes the grid and query bar will load, and even the menu button will render but the text will
        // take just a few ms to render, so if at first you don't succeed try again.
        while (!found && tries <= 3)
        {
            try
            {
                multiMenu = elementCache().findMenu(buttonText);
                found = true;
            }
            catch (NoSuchElementException nse)
            {
                tries++;
                sleep(500);
            }
        }

        // If the button still wasn't found, try the 'More' button.
        if (!found)
        {
            multiMenu = elementCache().findMenu("More");
            Assert.assertTrue(String.format("Could not find a menu button '%s' or 'More', don't know what to click.", buttonText),
                    multiMenu.getComponentElement().isDisplayed());
            getWrapper().log(String.format("Couldn't find menu button '%s', clicking the 'More' menu button.", buttonText));
        }

        return multiMenu;
    }

    public void doMenuAction(String buttonText, List<String> menuActions)
    {
        MultiMenu multiMenu = getMultiMenu(buttonText);

        if (menuActions.size() == 1)
            multiMenu.doMenuAction(menuActions.get(0));
        else if (menuActions.size() == 2)
            multiMenu.doMenuAction(menuActions.get(0), menuActions.get(1));
        else
            throw new IllegalArgumentException("There should be either 1 or 2 menu actions, but was:" + menuActions);
    }

    public boolean isMenuItemDisabled(String buttonText, String menuItem)
    {
        MultiMenu multiMenu = getMultiMenu(buttonText);
        return multiMenu.isMenuItemDisabled(menuItem);
    }

    public List<String> getMenuButtonsText()
    {
        // Because this is not a search for a specific menu button let's pause for a moment to give the buttons a
        // chance to render if they haven't done so already.
        sleep(1_500);

        List<MultiMenu> menuButtons = new MultiMenu.MultiMenuFinder(getDriver()).findAll(this);
        List<String> menuButtonText = new ArrayList<>();

        for(MultiMenu multiMenu : menuButtons)
        {
            menuButtonText.add(multiMenu.getButtonText());
        }

        return menuButtonText;
    }

    /**
     * Get the text of the standalone action buttons on the grid bar, i.e. buttons that are not dropdown-menu
     * toggles (for example a "Derive Samples" button that isn't collapsed into a "More" menu).
     *
     * @return the (non-empty) labels of the standalone buttons.
     */
    public List<String> getButtonText()
    {
        return BootstrapLocators.button().withoutClass("dropdown-toggle").findElements(this)
                .stream()
                .map(button -> button.getText().trim())
                .filter(text -> !text.isEmpty())
                .toList();
    }

    public List<String> getMenuText(String buttonText)
    {
        MultiMenu multiMenu = null;
        boolean found = false;
        int tries = 1;

        // Sometimes the grid and query bar will load, and even the menu button will render but the text will
        // take just a few ms to render, so if at first you don't succeed try again.
        while(!found && tries <= 3)
        {
            try
            {
                multiMenu = elementCache().findMenu(buttonText);
                found = true;
            }
            catch (NoSuchElementException nse)
            {
                getWrapper().log("Couldn't find menu button with text '" + buttonText + "', trying again.");
                tries++;
                sleep(500);
            }
        }

        if(found)
            return multiMenu.getMenuText();

        throw new NoSuchElementException("Couldn't find menu button with text '" + buttonText + "'.");
    }

    /**
     * Type into the search input and wait for its suggestions, without applying any of them.
     */
    public SearchSuggestionMenu typeSearch(String term)
    {
        elementCache().searchBox.set(term);
        return getSearchSuggestionMenu().waitForSuggestions();
    }

    public SearchSuggestionMenu getSearchSuggestionMenu()
    {
        return new SearchSuggestionMenu(elementCache().searchBox.getComponentElement(), getDriver());
    }

    /**
     * Search all fields for the term (the Q filter), replacing any applied search. A blank term clears the search.
     */
    public GridBar searchFor(String searchStr)
    {
        clearSearch();
        if (searchStr.isBlank())
            return this;

        SearchSuggestionMenu menu = typeSearch(searchStr);
        _queryGrid.doAndWaitForUpdate(() -> menu.clickSuggestion(SuggestionKind.SEARCH));
        return this;
    }

    /**
     * Apply the filter suggestion with the given label, e.g. "Sample ID is S-1". It replaces every filter on its
     * column and keeps any applied search.
     */
    public GridBar chooseSuggestion(String term, String label)
    {
        SearchSuggestionMenu menu = typeSearchUntil(term, SuggestionKind.FILTER, label::equals);
        _queryGrid.doAndWaitForUpdate(() -> menu.clickSuggestion(SuggestionKind.FILTER, label));
        return this;
    }

    /**
     * Choose a compose suggestion, e.g. "Filter Sample ID…", which opens the filter modal with a draft filter.
     */
    public GridFilterModal composeFromSearch(String term, String label)
    {
        return composeFromSearch(term, label::equals);
    }

    /**
     * Choose the first compose suggestion whose label matches, for labels whose column count varies, e.g.
     * <code>label -> label.startsWith("Filter a string field for")</code>.
     */
    public GridFilterModal composeFromSearch(String term, Predicate<String> label)
    {
        typeSearchUntil(term, SuggestionKind.COMPOSE, label).clickSuggestion(SuggestionKind.COMPOSE, label);
        return new GridFilterModal(getDriver(), _queryGrid);
    }

    /**
     * Type the term and press Enter right away, as a user would, which applies the top suggestion once it loads.
     * Only for terms whose top suggestion is a filter or a search; a compose suggestion opens a modal instead.
     */
    public GridBar applyTopSuggestion(String term)
    {
        _queryGrid.doAndWaitForUpdate(() ->
        {
            elementCache().searchBox.set(term);
            getSearchSuggestionMenu().pressEnter();
        });
        return this;
    }

    /**
     * Get the suggestion labels for the term, then close the menu.
     */
    public List<String> getSearchSuggestions(String term)
    {
        SearchSuggestionMenu menu = typeSearch(term);
        List<String> labels = menu.getLabels();
        menu.close();
        return labels;
    }

    // The menu waits out the client's polling for data-derived suggestions; retyping restarts it only if a scan outlasts it
    private SearchSuggestionMenu typeSearchUntil(String term, SuggestionKind kind, Predicate<String> label)
    {
        SearchSuggestionMenu menu = typeSearch(term);
        for (int attempt = 1; attempt < SUGGESTION_ATTEMPTS && !hasSuggestion(menu, kind, label); attempt++)
            menu = typeSearch(term);
        return menu;
    }

    private static boolean hasSuggestion(SearchSuggestionMenu menu, SuggestionKind kind, Predicate<String> label)
    {
        return menu.getSuggestions().stream().anyMatch(s -> s.kind() == kind && label.test(s.label()));
    }

    /**
     * Remove the applied search, if any, and empty the search input.
     */
    public GridBar clearSearch()
    {
        _queryGrid.getSearchStatusValue().ifPresent(search -> _queryGrid.doAndWaitForUpdate(search::remove));

        if (!getSearchExpression().isEmpty())
        {
            // Selenium's clear() bypasses React's onChange, which would leave the typed text in the component's state
            getWrapper().actionClear(elementCache().searchBox.getComponentElement());
        }
        return this;
    }

    /**
     * Get the text in the search input. Applying any suggestion empties the input, so this is the uncommitted text; use
     * {@link QueryGrid#getAppliedSearch()} for the applied search.
     */
    public String getSearchExpression()
    {
        return elementCache().searchBox.get();
    }

    public GridFilterModal openFilterDialog()
    {
        clickButton("Filters");
        return new GridFilterModal(getDriver(), _queryGrid);
    }

    @Override
    protected ElementCache newElementCache()
    {
        return new ElementCache();
    }

    protected class ElementCache extends Component<?>.ElementCache
    {
        private final ExportMenu exportMenu = ExportMenu.finder(getDriver()).findWhenNeeded(this);

        private final Map<String, MultiMenu> menus = new HashMap<>();
        protected MultiMenu findMenu(String buttonText)
        {
            if (!menus.containsKey(buttonText))
                menus.put(buttonText, new MultiMenu.MultiMenuFinder(getDriver()).withText(buttonText).find(this));

            return menus.get(buttonText);
        }

        protected final Input searchBox = Input.Input(Locator.tagWithClass("input", "grid-panel__search-input"), getDriver()).findWhenNeeded(this);
    }

    protected static abstract class Locators
    {
        static public Locator.XPathLocator gridBar()
        {
            return Locator.tagWithClassContaining("div", "grid-panel__button-bar");
        }
    }

    public static class GridBarFinder extends ComponentFinder<QueryGrid, GridBar, GridBarFinder>
    {
        @Override
        protected GridBar construct(WebElement el)
        {
            return new GridBar(el, getContext());
        }

        @Override
        protected Locator locator()
        {
            return Locators.gridBar();
        }
    }

    public enum ExportType
    {
        CSV("fa-file-o", ','),
        EXCEL("fa-file-excel-o", null),
        FASTA("fa-file-code-o", null),
        TSV("fa-file-text-o", '\t');

        private final String _cssClass;
        private final Character _separator;

        ExportType(String cssClass, Character separator)
        {
            _cssClass = cssClass;
            _separator = separator;
        }
        public String buttonCssClass()
        {
            return _cssClass;
        }

        public Character getSeparator()
        {
            return _separator;
        }
    }

    public enum ExportHeaderType
    {
        CAPTION("Grid View Labels"),
        IMPORT_FIELD("Field Names");

        private final String _sectionText;

        ExportHeaderType(String sectionText)
        {
            _sectionText = sectionText;
        }

        public String getSectionText()
        {
            return _sectionText;
        }
    }
}
