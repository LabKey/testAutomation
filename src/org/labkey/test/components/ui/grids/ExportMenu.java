/*
 * Copyright (c) 2023-2026 LabKey Corporation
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

import org.labkey.test.Locator;
import org.labkey.test.components.Component;
import org.labkey.test.components.WebDriverComponent;
import org.labkey.test.components.html.BootstrapMenu;
import org.labkey.test.components.react.MultiMenu;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import java.io.File;

/**
 * Wraps `packages/components/src/public/QueryModel/ExportMenu.tsx`
 */
public class ExportMenu extends WebDriverComponent<Component.ElementCache>
{
    private final BootstrapMenu _menu;
    private final WebDriver _driver;

    protected ExportMenu(BootstrapMenu menu, WebDriver driver)
    {
        _menu = menu;
        _driver = driver;
    }

    @Override
    public WebElement getComponentElement()
    {
        return _menu.getComponentElement();
    }

    @Override
    protected WebDriver getDriver()
    {
        return _driver;
    }

    public static SimpleWebDriverComponentFinder<ExportMenu> finder(WebDriver driver)
    {
        return new MultiMenu.MultiMenuFinder(driver).withButtonIcon("fa-download")
                .wrap((el, wd) -> new ExportMenu(new BootstrapMenu(wd, el), driver));
    }

    public File exportData(GridBar.ExportType exportType)
    {
        requireDirectDownload(exportType);
        WebElement exportButton = getExportMenuItem(exportType);
        return getWrapper().doAndWaitForDownload(exportButton::click);
    }


    public File exportData(GridBar.ExportType exportType, int index)
    {
        requireDirectDownload(exportType);
        WebElement exportButton = getExportMenuItem(exportType, index);
        return getWrapper().doAndWaitForDownload(exportButton::click);
    }

    public File exportData(GridBar.ExportType exportType, GridBar.ExportHeaderType headerType)
    {
        requireDirectDownload(exportType);
        WebElement exportButton = getExportMenuItem(exportType, headerType);
        return getWrapper().doAndWaitForDownload(exportButton::click);
    }

    public File exportStorageMap()
    {
        _menu.expand();
        WebElement exportButton = getExportButton("Storage Map (Excel)");
        return getWrapper().doAndWaitForDownload(exportButton::click);
    }

    public TabSelectionExportDialog openExcelTabsModal(GridBar.ExportHeaderType headerType)
    {
        getExportMenuItem(GridBar.ExportType.EXCEL, headerType).click();

        return new TabSelectionExportDialog(this.getDriver());
    }

    public TabSelectionExportDialog openExcelTabsModal()
    {
        WebElement exportButton = getExportMenuItem(GridBar.ExportType.EXCEL);
        exportButton.click();

        return new TabSelectionExportDialog(this.getDriver());
    }

    public SequenceExportDialog openFastaExport(String entityNoun)
    {
        getExportMenuItem(GridBar.ExportType.FASTA).click();
        return new SequenceExportDialog(getDriver(), entityNoun);
    }

    // Clicks without waiting for a download, for exports the server rejects
    public void clickExportOption(GridBar.ExportType exportType)
    {
        getExportMenuItem(exportType).click();
    }

    public boolean hasExportOption(GridBar.ExportType exportType)
    {
        _menu.expand();
        boolean present = !Locator.css("span.export-menu-icon").withClass(exportType.buttonCssClass()).findElements(this).isEmpty();
        _menu.collapse();
        return present;
    }

    public WebElement getExportButton(String label)
    {
        _menu.expand();
        return Locator.tag("li")
                .withDescendant(Locator.tagWithClass("span", "export-menu-icon"))
                .containing(label)
                .findElement(this);
    }

    private static void requireDirectDownload(GridBar.ExportType exportType)
    {
        if (exportType == GridBar.ExportType.FASTA)
            throw new IllegalArgumentException("FASTA opens an options dialog instead of downloading; use openFastaExport");
    }

    private WebElement getExportMenuItem(GridBar.ExportType exportType)
    {
        _menu.expand();
        return Locator.css("span.export-menu-icon").withClass(exportType.buttonCssClass()).findElement(this);
    }

    private WebElement getExportMenuItem(GridBar.ExportType exportType, int index)
    {
        _menu.expand();
        return Locator.css("span.export-menu-icon").withClass(exportType.buttonCssClass()).findElements(this).get(index);
    }

    // Header type sections are only labeled when the menu offers more than one header type
    private WebElement getExportMenuItem(GridBar.ExportType exportType, GridBar.ExportHeaderType headerType)
    {
        _menu.expand();
        return Locator.tagWithAttribute("li", "role", "heading").containing(headerType.getSectionText())
                .followingSibling("li")
                .withDescendant(Locator.tagWithClass("span", "export-menu-icon").withClass(exportType.buttonCssClass()))
                .findElement(this);
    }
}
