package org.labkey.test.components.ui.grids;

import org.labkey.test.Locator;
import org.labkey.test.WebDriverWrapper;
import org.labkey.test.components.bootstrap.ModalDialog;
import org.labkey.test.components.html.RadioButton;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import java.io.File;

public class SequenceExportDialog extends ModalDialog
{
    // The title varies with selection and source, but always contains the singular entity noun (e.g. "Protein Sequence")
    public SequenceExportDialog(WebDriver driver, String entityNoun)
    {
        super(new ModalDialogFinder(driver).withTitle(entityNoun).waitFor().getComponentElement(), driver);
    }

    public SequenceExportDialog setSequenceType(SequenceType sequenceType)
    {
        radio(SequenceType.NAME, sequenceType.getValue()).check();
        return this;
    }

    public SequenceExportDialog setFileLayout(FileLayout fileLayout)
    {
        radio(FileLayout.NAME, fileLayout.getValue()).check();
        return this;
    }

    public boolean isSequenceTypeVisible()
    {
        return hasRadioGroup(SequenceType.NAME);
    }

    public boolean isFileLayoutVisible()
    {
        return hasRadioGroup(FileLayout.NAME);
    }

    public boolean isSelected(SequenceType sequenceType)
    {
        return radio(SequenceType.NAME, sequenceType.getValue()).isChecked();
    }

    public boolean isSelected(FileLayout fileLayout)
    {
        return radio(FileLayout.NAME, fileLayout.getValue()).isChecked();
    }

    public String getInfoText()
    {
        return elementCache().infoAlert.getText();
    }

    public String getExportButtonText()
    {
        return elementCache().exportButton.getText();
    }

    public File export()
    {
        return getWrapper().doAndWaitForDownload(readyExportButton()::click);
    }

    // For exports the server rejects, where no download arrives
    public void clickExport()
    {
        readyExportButton().click();
    }

    // Export stays disabled until the preview of exportable records returns, and again after each option change
    private WebElement readyExportButton()
    {
        WebElement button = elementCache().exportButton;
        WebDriverWrapper.waitFor(button::isEnabled, "Export FASTA was not enabled", WebDriverWrapper.WAIT_FOR_JAVASCRIPT);
        return button;
    }

    public void clickCancel()
    {
        dismiss("Cancel");
    }

    private RadioButton radio(String name, String value)
    {
        return RadioButton.finder().withNameAndValue(name, value).find(getComponentElement());
    }

    private boolean hasRadioGroup(String name)
    {
        return !Locator.tagWithAttribute("input", "name", name).findElements(getComponentElement()).isEmpty();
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
        final WebElement exportButton = Locator.tagWithClass("button", "btn-success").findWhenNeeded(getComponentElement());
        final WebElement infoAlert = Locator.tagWithClass("div", "alert-info").findWhenNeeded(getComponentElement());
    }

    public enum SequenceType
    {
        PROTEIN("AminoAcid"),
        NUCLEOTIDE("Nucleotide");

        static final String NAME = "sequenceType";
        private final String _value;

        SequenceType(String value)
        {
            _value = value;
        }

        public String getValue()
        {
            return _value;
        }
    }

    public enum FileLayout
    {
        ONE_FILE("OneFile"),
        SEPARATE_FILES("FilePerSequence");

        static final String NAME = "layout";
        private final String _value;

        FileLayout(String value)
        {
            _value = value;
        }

        public String getValue()
        {
            return _value;
        }
    }
}
