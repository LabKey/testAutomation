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
        waitForRecordCheck();
        radio(FileLayout.NAME, fileLayout.getValue()).check();
        return this;
    }

    public boolean isEnabled(SequenceType sequenceType)
    {
        return radio(SequenceType.NAME, sequenceType.getValue()).getComponentElement().isEnabled();
    }

    public boolean isEnabled(FileLayout fileLayout)
    {
        waitForRecordCheck();
        return radio(FileLayout.NAME, fileLayout.getValue()).getComponentElement().isEnabled();
    }

    public boolean isSelected(SequenceType sequenceType)
    {
        return radio(SequenceType.NAME, sequenceType.getValue()).isChecked();
    }

    public boolean isSelected(FileLayout fileLayout)
    {
        return radio(FileLayout.NAME, fileLayout.getValue()).isChecked();
    }

    public String getExportButtonText()
    {
        return elementCache().exportButton.getText();
    }

    public File export()
    {
        return getWrapper().doAndWaitForDownload(readyExportButton()::click);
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

    // Separate files stays disabled until the check shows more than one exportable record
    private void waitForRecordCheck()
    {
        WebDriverWrapper.waitFor(() -> Locator.tagWithAttribute("div", "role", "status").findElements(getComponentElement()).isEmpty(),
                "Record check did not finish", WebDriverWrapper.WAIT_FOR_JAVASCRIPT);
    }

    // The record check can outlast the wait ModalDialog allows for spinners
    @Override
    protected void waitForReady()
    {
        waitForRecordCheck();
        super.waitForReady();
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
