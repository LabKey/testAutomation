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
package org.labkey.test.components.ui.grids;

import org.jetbrains.annotations.Nullable;
import org.labkey.test.Locator;
import org.labkey.test.WebDriverWrapper;
import org.labkey.test.components.bootstrap.ModalDialog;
import org.labkey.test.components.html.Checkbox;
import org.openqa.selenium.NotFoundException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import java.io.File;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class TabSelectionExportDialog extends ModalDialog
{
    private static final String TITLE = "Select the Tabs to Export";
    public TabSelectionExportDialog(WebDriver driver)
    {
        super(new ModalDialogFinder(driver).withTitle(TITLE).waitFor().getComponentElement(), driver);
    }

    public void clickCancel()
    {
        elementCache().cancelButton.click();
    }

    /**
     * The tabs offered by the dialog, in display order.
     */
    public List<String> getTabs()
    {
        return elementCache().checkboxes().stream().map(WebElement::getText).toList();
    }

    /**
     * The tabs that are checked, in display order. With no explicit selection this is the dialog's default: the tab
     * being viewed, plus any tab holding row selections.
     */
    public List<String> getSelectedTabs()
    {
        return elementCache().checkboxes().stream()
                .filter(checkbox -> elementCache().getCheckBox(checkbox).isChecked())
                .map(WebElement::getText)
                .toList();
    }

    public boolean isSelected(String tab)
    {
        return elementCache().getCheckBox(getTabRow(tab)).isChecked();
    }

    /**
     * Check or uncheck a single tab, leaving the rest of the selection alone.
     */
    public TabSelectionExportDialog setSelected(String tab, boolean selected)
    {
        elementCache().getCheckBox(getTabRow(tab)).set(selected);
        return this;
    }

    public String getCount(String tab)
    {
        return Locator.tagWithClass("td", "pull-right").findElement(getTabRow(tab)).getText().trim();
    }

    public int getCountValue(String tab)
    {
        String count = getCount(tab).replaceAll("[^0-9]", "");
        if (count.isEmpty())
            throw new NotFoundException("No count shown for tab: " + tab);
        return Integer.parseInt(count);
    }

    /**
     * True when the count shown for a tab counts only its selected rows.
     */
    public boolean isCountOfSelection(String tab)
    {
        return getCount(tab).contains("(selected)");
    }

    public boolean isExportEnabled()
    {
        return elementCache().exportButton.isEnabled();
    }

    private WebElement getTabRow(String tab)
    {
        for (WebElement checkbox : elementCache().checkboxes())
        {
            if (checkbox.getText().equals(tab))
                return Locator.xpath("./ancestor::tr").findElement(checkbox);
        }
        throw new NotFoundException("Tab not found: " + tab + ". Tabs present: " + getTabs());
    }

    public File export(@Nullable Collection<String> tabs)
    {
        //If tabs is null use default tab selections
        if (tabs != null)
        {
            Set<String> missingTabs = new HashSet<>(tabs);
            for (WebElement checkbox : elementCache().checkboxes())
            {
                String text = checkbox.getText();
                if (tabs.contains(text))
                {
                    elementCache().getCheckBox(checkbox).check();
                    missingTabs.remove(text);
                }
                else
                    elementCache().getCheckBox(checkbox).uncheck();
            }

            if (!missingTabs.isEmpty())
            {
                throw new NotFoundException("Tab(s) not found: " + missingTabs);
            }
        }
        WebDriverWrapper.waitFor(this::isExportEnabled,
                "Export button never became enabled; a selected tab may still be loading.",
                WebDriverWrapper.WAIT_FOR_JAVASCRIPT);
        return getWrapper().doAndWaitForDownload(elementCache().exportButton::click);
    }

    public File exportData()
    {
        return export(null);
    }

    @Override
    protected ElementCache elementCache()
    {
        return (ElementCache) super.elementCache();
    }

    @Override
    protected ElementCache newElementCache()
    {
        return new ElementCache();
    }

    protected class ElementCache extends ModalDialog.ElementCache
    {
        WebElement cancelButton = Locator.tagWithClass("button", "pull-left")
                .findWhenNeeded(getComponentElement());
        WebElement exportButton = Locator.tagWithClass("button", "btn-success")
                .findWhenNeeded(getComponentElement());

        List<WebElement> checkboxes()
        {
            return Locator.tagWithClass("div", "checkbox").findElements(getComponentElement());
        }

        Checkbox getCheckBox(WebElement checkboxDiv)
        {
            return new Checkbox(Locator.tagWithAttribute("input", "type", "checkbox").findWhenNeeded(checkboxDiv));
        }
    }


}
