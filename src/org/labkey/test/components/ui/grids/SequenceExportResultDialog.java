package org.labkey.test.components.ui.grids;

import org.labkey.test.Locator;
import org.labkey.test.components.bootstrap.ModalDialog;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

public class SequenceExportResultDialog extends ModalDialog
{
    public static final String ERROR_TITLE = "Export Failed";
    public static final String WARNING_TITLE = "Export Warning";

    private SequenceExportResultDialog(String title, WebDriver driver)
    {
        super(new ModalDialogFinder(driver).withTitle(title).waitFor().getComponentElement(), driver);
    }

    public static SequenceExportResultDialog waitForError(WebDriver driver)
    {
        return new SequenceExportResultDialog(ERROR_TITLE, driver);
    }

    public static SequenceExportResultDialog waitForWarning(WebDriver driver)
    {
        return new SequenceExportResultDialog(WARNING_TITLE, driver);
    }

    public String getAlertText()
    {
        return elementCache().alert.getText();
    }

    public void clickClose()
    {
        dismiss("Close");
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
        final WebElement alert = Locator.tagWithClass("div", "alert").findWhenNeeded(getComponentElement());
    }
}
