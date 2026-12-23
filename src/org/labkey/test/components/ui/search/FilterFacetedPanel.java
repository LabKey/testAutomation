/*
 * Copyright (c) 2022-2026 LabKey Corporation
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
package org.labkey.test.components.ui.search;

import org.apache.commons.lang3.StringUtils;
import org.labkey.remoteapi.query.Filter;
import org.labkey.test.Locator;
import org.labkey.test.components.Component;
import org.labkey.test.components.WebDriverComponent;
import org.labkey.test.components.html.Checkbox;
import org.labkey.test.components.html.Input;
import org.labkey.test.components.react.ReactSelect;
import org.labkey.test.components.ui.FilterStatusValue;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

import java.util.List;
import java.util.stream.Collectors;

import static org.labkey.test.components.html.Input.Input;

public class FilterFacetedPanel extends WebDriverComponent<FilterFacetedPanel.ElementCache>
{
    private final WebElement _el;
    private final WebDriver _driver;

    protected FilterFacetedPanel(WebElement element, WebDriver driver)
    {
        _el = element;
        _driver = driver;
    }

    @Override
    public WebElement getComponentElement()
    {
        return _el;
    }

    @Override
    public WebDriver getDriver()
    {
        return _driver;
    }

    /**
     * Select a single facet value by clicking its label. Should replace all existing selections.
     * @param value desired value
     */
    public void selectValue(String value)
    {
        elementCache().findCheckboxLabel(value).click();
    }

    /**
     * Select a filer by clicking its label. Right now this method relevant only for multi-value text choice.
     * @param operator desired filter value
     */
    public void selectArrayFilterOperator(Filter.Operator operator)
    {
        elementCache().arrayFilterOperatorSelect.select(operator.getDisplayValue());
    }

    /**
     * Check single facet value by label to see if it is checked or not.
     * @param value desired value
     */
    public boolean isChecked(String value)
    {
        return elementCache().findCheckbox(value).isChecked();
    }

    /**
     * Check all the specified options. Should retain any existing selections.
     * @param values values to select
     */
    public void checkValues(String... values)
    {
        for (String value : values)
        {
            elementCache().findCheckbox(value).check();
        }
    }

    /**
     * Uncheck all the specified options. Other existing selections should be unchanged.
     * @param values values to deselect
     */
    public void uncheckValues(String... values)
    {
        for (String value : values)
        {
            elementCache().findCheckbox(value).uncheck();
        }
    }

    public List<String> getAvailableValues()
    {
        return elementCache().getAvailableValues();
    }

    public List<String> getSelectedValues()
    {
        return elementCache().getSelectedValues();
    }

    public FilterFacetedPanel filterValues(String filterStr)
    {

        List<WebElement> checkBoxes = elementCache().checkboxLabelLoc.findElements(this);

        if (StringUtils.isEmpty(filterStr))
            getWrapper().actionClear(elementCache().filterInput.getComponentElement());
        else
            elementCache().filterInput.setWithPaste(filterStr);

        // If there were options before, wait until they are removed.
        if (!checkBoxes.isEmpty())
        {
            getWrapper().shortWait().until(ExpectedConditions.stalenessOf(checkBoxes.getFirst()));
        }

        getWrapper().shortWait().until(ExpectedConditions.elementToBeClickable(elementCache()
                .checkboxLabelLoc.waitForElement(this, 5_000)));

        return this;
    }

    @Override
    protected ElementCache newElementCache()
    {
        return new ElementCache();
    }

    protected class ElementCache extends Component<?>.ElementCache
    {
        protected final Input filterInput =
                Input(Locator.id("filter-faceted__typeahead-input"), getDriver()).findWhenNeeded(this);
        protected final ReactSelect arrayFilterOperatorSelect =
                new ReactSelect.ReactSelectFinder(getDriver()).index(0).findWhenNeeded(this);
        protected final WebElement checkboxSection =
                Locator.byClass("labkey-wizard-pills").index(0).refindWhenNeeded(this);
        protected final Locator.XPathLocator checkboxLabelLoc
                = Locator.byClass("filter-faceted__value");

        protected List<String> getAvailableValues()
        {
            return getWrapper().getTexts(checkboxLabelLoc.findElements(checkboxSection));
        }

        protected Checkbox findCheckbox(String value)
        {
            return Checkbox.Checkbox(checkboxLabelLoc.withText(value)
                    .precedingSibling("input")).find(checkboxSection);
        }

        protected WebElement findCheckboxLabel(String value)
        {
            return checkboxLabelLoc.withText(value).findElement(checkboxSection);
        }

        protected final WebElement selectedItemsSection =
                Locator.byClass("filter-faceted__tags-div").findWhenNeeded(this);

        protected List<String> getSelectedValues()
        {
            return new FilterStatusValue.FilterStatusValueFinder(getDriver()).findAll(selectedItemsSection)
                    .stream().map(FilterStatusValue::getText).collect(Collectors.toList());
        }
    }

    public static class FilterFacetedPanelFinder extends WebDriverComponentFinder<FilterFacetedPanel, FilterFacetedPanelFinder>
    {
        private final Locator.XPathLocator _baseLocator = Locator.byClass("filter-faceted__panel").parent();

        public FilterFacetedPanelFinder(WebDriver driver)
        {
            super(driver);
        }

        @Override
        protected FilterFacetedPanel construct(WebElement el, WebDriver driver)
        {
            return new FilterFacetedPanel(el, driver);
        }

        @Override
        protected Locator locator()
        {
            return _baseLocator;
        }
    }
}
