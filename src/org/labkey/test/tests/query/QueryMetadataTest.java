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
package org.labkey.test.tests.query;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.labkey.test.BaseWebDriverTest;
import org.labkey.test.Locator;
import org.labkey.test.categories.Daily;
import org.labkey.test.components.domain.DomainFieldRow;
import org.labkey.test.pages.core.admin.BaseSettingsPage.DATE_FORMAT;
import org.labkey.test.pages.query.QueryMetadataEditorPage;
import org.labkey.test.pages.query.SourceQueryPage;
import org.labkey.test.params.FieldDefinition;
import org.labkey.test.params.experiment.SampleTypeDefinition;
import org.labkey.test.params.list.IntListDefinition;
import org.labkey.test.util.DataRegionTable;

import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;


@Category({Daily.class})
public class QueryMetadataTest extends BaseWebDriverTest
{
    static public String TEST_LIST = "queryMetadataTestList";
    static public String TEST_SAMPLES = "queryMetadataSamples";
    static public String TEST_ASSAY = "queryMetadataAssay";

    @Override
    protected void doCleanup(boolean afterTest)
    {
        _containerHelper.deleteProject(getProjectName(), afterTest);
    }

    @BeforeClass
    public static void setupProject() throws Exception
    {
        QueryMetadataTest init = getCurrentTest();

        init.doSetup();
    }

    private void doSetup() throws Exception
    {
        _containerHelper.createProject(getProjectName(), "Collaboration");

        // create a sampleType to look up to
        List<FieldDefinition> fields = List.of(
                new FieldDefinition("stringField", FieldDefinition.ColumnType.String),
        new FieldDefinition("boolField", FieldDefinition.ColumnType.Boolean),
        new FieldDefinition("decimalField", FieldDefinition.ColumnType.Decimal));
        var samplesDgen = new SampleTypeDefinition(TEST_SAMPLES)
                .setFields(fields)
                .create(createDefaultConnection(), getProjectName())
                .withGeneratedRows(10);
        samplesDgen.insertRows();

        // create a list
        List<FieldDefinition> listColumns = Arrays.asList(
                new FieldDefinition("name", FieldDefinition.ColumnType.String),
                new FieldDefinition("value", FieldDefinition.ColumnType.Integer),
                new FieldDefinition("users", FieldDefinition.ColumnType.User),
                new FieldDefinition("date", FieldDefinition.ColumnType.DateAndTime),
                new FieldDefinition("samples", new FieldDefinition.IntLookup(getProjectName(),"exp.materials", TEST_SAMPLES)),
                new FieldDefinition("selfLookup", new FieldDefinition.IntLookup(getProjectName(),"lists", TEST_LIST)));
        var dgen = new IntListDefinition(TEST_LIST, "Key").setFields(listColumns)
                .create(createDefaultConnection(), getProjectName());

        // create a standard assay design
        goToManageAssays();
        _assayHelper.createAssayDesignWithDefaults("General", TEST_ASSAY);
    }

    @Before
    public void resetToDefault()
    {
        // visit the metadata edit page for the test list, clear whatever open edits it might have
        QueryMetadataEditorPage.beginAt(this, getProjectName(), "lists", TEST_LIST).resetToDefault();
    }

    /*
        Coverage for Issue 47487, Issue 47495
     */
    @Test
    public void testUpdateLookupFields()
    {
        var editPage = QueryMetadataEditorPage.beginAt(this, getProjectName(), "lists", TEST_LIST);
        editPage.fieldsPanel()
                .getField("selfLookup")
                .setLabel("SelfLookup")
                .setLookupValidatorEnabled(true)     // is a change, but does not appear in metadata view
                .setLookup(new FieldDefinition.IntLookup(null, "lists", TEST_LIST)) // non-change
                .setDescription("has new description");
        editPage.fieldsPanel()
                .getField("samples")
                .setLabel("SamplesLookup")
                .setLookup(new FieldDefinition.IntLookup(getProjectName(), "samples", TEST_SAMPLES))
                .setLookupValidatorEnabled(true);   // is a change but does not appear in metadata view
        editPage.clickSave();

        String expectedXml = "<tables xmlns=\"http://labkey.org/data/xml\">\n" +
                "  <table tableName=\"queryMetadataTestList\" tableDbType=\"NOT_IN_DB\">\n" +
                "    <columns>\n" +
                "      <column columnName=\"samples\">\n" +
                "        <columnTitle>SamplesLookup</columnTitle>\n" +
                "        <fk>\n" +
                "          <fkDbSchema>samples</fkDbSchema>\n" +
                "          <fkTable>queryMetadataSamples</fkTable>\n" +
                "          <fkColumnName>RowId</fkColumnName>\n" +
                "          <fkFolderPath>/QueryMetadataTest Project</fkFolderPath>\n" +
                "        </fk>\n" +
                "      </column>\n" +
                "      <column columnName=\"selfLookup\">\n" +
                "        <description>has new description</description>\n" +
                "        <columnTitle>SelfLookup</columnTitle>\n" +
                "      </column>\n" +
                "    </columns>\n" +
                "  </table>\n" +
                "</tables>";
        var queryPage = editPage.clickEditSource();
        checker().withScreenshot("xml_mismatch")
                .verifyEquals("expect xml to show only the delta for value description",
                expectedXml, queryPage.getMetadataXml());

        verifyMetadataXMLAfterResave("lists", TEST_LIST, expectedXml);
    }

    @Test
    public void testSaveDescriptionUpdate()
    {
        var editPage = QueryMetadataEditorPage.beginAt(this, getProjectName(), "lists", TEST_LIST);
        editPage.fieldsPanel()
                .getField("value")
                .setDescription("has new description");
        editPage.clickSave();

        String expectedXml = "<tables xmlns=\"http://labkey.org/data/xml\">\n" +
                "  <table tableName=\"queryMetadataTestList\" tableDbType=\"NOT_IN_DB\">\n" +
                "    <columns>\n" +
                "      <column columnName=\"value\">\n" +
                "        <description>has new description</description>\n" +
                "      </column>\n" +
                "    </columns>\n" +
                "  </table>\n" +
                "</tables>";

        var queryPage = editPage.clickEditSource();
        checker().withScreenshot("xml_mismatch")
                .verifyEquals("expect xml to show only the delta for value description",
                expectedXml, queryPage.getMetadataXml());

        verifyMetadataXMLAfterResave("lists", TEST_LIST, expectedXml);
    }

    /*
        EditMetadataPage allows you to edit multiple field properties
        ensure that 'reset to default' from the editMetadataPage
     */
    @Test
    public void testResetToDefault()
    {
        var editPage = QueryMetadataEditorPage.beginAt(this, getProjectName(), "lists", TEST_LIST);
        editPage.fieldsPanel()
                .getField("date")
                .setDescription("has new description");
        editPage.fieldsPanel()
                .getField("value")
                .setLabel("ValueLabel");
        editPage.clickSave();
        var queryPage = editPage.clickEditSource();
        String expectedXml = "<tables xmlns=\"http://labkey.org/data/xml\">\n" +
                "  <table tableName=\"queryMetadataTestList\" tableDbType=\"NOT_IN_DB\">\n" +
                "    <columns>\n" +
                "      <column columnName=\"value\">\n" +
                "        <columnTitle>ValueLabel</columnTitle>\n" +
                "      </column>\n" +
                "      <column columnName=\"date\">\n" +
                "        <description>has new description</description>\n" +
                "      </column>\n" +
                "    </columns>\n" +
                "  </table>\n" +
                "</tables>";
        var actualXml = queryPage.getMetadataXml();
        checker().withScreenshot("initial_edits")
            .wrapAssertion(()-> assertThat(actualXml)
            .as("expect xml to show only the delta for value description")
            .isEqualTo(expectedXml));
        queryPage.clickSave();
        queryPage.goBack();

        editPage = new QueryMetadataEditorPage(getDriver());

        // now ensure that 'reset to default' clears the xml delta
        editPage.resetToDefault();
        queryPage = editPage.clickEditSource();

        String expectedAfterXml =
                "<tables xmlns=\"http://labkey.org/data/xml\">\n" +
                        "  <table tableName=\"queryMetadataTestList\" tableDbType=\"NOT_IN_DB\">\n" +
                        "    <columns>\n" +
                        "    </columns>\n" +
                        "  </table>\n" +
                        "</tables>\n";
        var actualAfterXml = queryPage.getMetadataXml();
        checker().withScreenshot("after_edits")
            .wrapAssertion(()-> assertThat(actualAfterXml)
            .as("expect xml to show only the delta for value description")
            .isEqualTo(expectedAfterXml));
    }

    /*
        Regression coverage for Issue 47659
     */
    @Test
    public void testEnsureOnlyModifiedColumnAppearsInMetadataXML()
    {
        var editPage = QueryMetadataEditorPage.beginAt(this, getProjectName(), "lists", TEST_LIST);
        DomainFieldRow fieldRow = editPage.fieldsPanel().getField("Created");
        fieldRow.setDateTimeInherited(false);
        fieldRow.setDateTimeFormat(DATE_FORMAT.ddMMMyy);
        editPage.clickSave();

        var queryXmlPage = editPage.clickEditSource();
        String expectedColumnPart = "<table tableName=\"queryMetadataTestList\" tableDbType=\"NOT_IN_DB\">\n" +
                "    <columns>\n" +
                "      <column columnName=\"Created\">\n" +
                "        <formatString>ddMMMyy HH:mm</formatString>\n" +
                "      </column>\n" +
                "    </columns>\n" +
                "  </table>";
        assertThat(queryXmlPage.getMetadataXml())
                .as("expect only the field edited in this test to appear in the query xml")
                .contains(expectedColumnPart);

        verifyMetadataXMLAfterResave("lists", TEST_LIST, expectedColumnPart);
    }

    /*
        Regression coverage for Issue 48598
     */
    @Test
    public void testAssayQueryMetadata()
    {
        var editPage = QueryMetadataEditorPage.beginAt(this, getProjectName(), "assay.General." + TEST_ASSAY, "Data");
        DomainFieldRow fieldRow = editPage.fieldsPanel().getField("Created");
        fieldRow.setDateTimeInherited(false);
        fieldRow.setDateTimeFormat(DATE_FORMAT.ddMMMyy);
        editPage.aliasField("Row Id");
        editPage.clickSave();

        var queryXmlPage = editPage.clickEditSource();
        String expectedXml = "<tables xmlns=\"http://labkey.org/data/xml\">\n" +
                "  <table tableName=\"Data\" tableDbType=\"NOT_IN_DB\">\n" +
                "    <columns>\n" +
                "      <column columnName=\"Created\">\n" +
                "        <formatString>ddMMMyy HH:mm</formatString>\n" +
                "      </column>\n" +
                "      <column columnName=\"WrappedRowId\" wrappedColumnName=\"RowId\">\n" +
                "        <isHidden>true</isHidden>\n" +
                "        <shownInInsertView>false</shownInInsertView>\n" +
                "        <shownInUpdateView>false</shownInUpdateView>\n" +
                "        <measure>false</measure>\n" +
                "        <columnTitle>WrappedRowId</columnTitle>\n" +
                "        <fk>\n" +
                "          <fkDbSchema>assay.General.queryMetadataAssay</fkDbSchema>\n" +
                "          <fkTable>Data</fkTable>\n" +
                "          <fkColumnName>RowId</fkColumnName>\n" +
                "        </fk>\n" +
                "      </column>\n" +
                "    </columns>\n" +
                "  </table>\n" +
                "</tables>";
        assertThat(queryXmlPage.getMetadataXml())
                .as("expect field edited and wrapped aliasto appear in the query xml")
                .contains(expectedXml);

        verifyMetadataXMLAfterResave("assay.General." + TEST_ASSAY, "Data", expectedXml);
    }

    private void verifyMetadataXMLAfterResave(String schemaName, String queryName, String expectedColumnXml)
    {
        // Issue 48598: verify that previous updates aren't removed on re-save
        var queryXmlPage = QueryMetadataEditorPage.beginAt(this, getProjectName(), schemaName, queryName)
                .clickSave()
                .clickEditSource();
        assertThat(queryXmlPage.getMetadataXml())
                .as("metadata overrides should not be cleared on second save")
                .contains(expectedColumnXml);
    }

    /**
     * Validation for issue : 51695
     */
    @Test
    public void testMultiValueJunctionType()
    {
        QueryMetadataEditorPage page = QueryMetadataEditorPage.beginAt(this, getProjectName(), "assay.General." + TEST_ASSAY, "Data");
        page.resetToDefault();

        SourceQueryPage sourcePage = page.clickEditSource();
        // introduce a MVFK with an unsupported multi-value type, this should fail to save
        String xml = "<tables xmlns=\"http://labkey.org/data/xml\">\n" +
                "  <table tableName=\"Data\" tableDbType=\"NOT_IN_DB\">\n" +
                "    <columns>\n" +
                "      <column columnName=\"fakeMVFK\" wrappedColumnName=\"LSID\">\n" +
                "        <fk>\n" +
                "          <fkDbSchema>lists</fkDbSchema>\n" +
                "          <fkTable>queryMetadataTestList</fkTable>\n" +
                "          <fkColumnName>key</fkColumnName>\n" +
                "          <fkMultiValued>unsupported</fkMultiValued>\n" +
                "          <fkJunctionLookup>entityId</fkJunctionLookup>\n" +
                "        </fk>\n" +
                "      </column>\n" +
                "    </columns>\n" +
                "  </table>\n" +
                "</tables>";

        sourcePage.setMetadataXml(xml);
        checker().withScreenshot("validation-error")
                .verifyEquals("expecting a validation error for the unsupported multi value type",
                        "Column : \"fakeMVFK\" has an invalid fkMultiValued value : \"unsupported\" is not supported.", sourcePage.clickSaveExpectingError());
    }

    @Test
    public void testEditSourceFromMetadataEditorOpensXmlTab()
    {
        SourceQueryPage sourcePage = QueryMetadataEditorPage
                .beginAt(this, getProjectName(), "assay.General." + TEST_ASSAY, "Data")
                .clickEditSource();

        checker().withScreenshot("edit-source-landing-tab")
                .verifyEquals("Edit Source from the metadata editor should open on the XML Metadata tab",
                        "xmlMetadata", sourcePage.getActiveTab());
    }

    @Test
    public void testUrlFragmentSelectsTab()
    {
        checker().verifyEquals("#metadata should open the XML Metadata tab", "xmlMetadata",
                openWithFragment("metadata").getActiveTab());

        checker().verifyEquals("#source should open the SQL Source tab", "sqlSource",
                openWithFragment("source").getActiveTab());

        checker().verifyEquals("an unknown fragment should fall back to SQL Source", "sqlSource",
                openWithFragment("bogus").getActiveTab());

        checker().verifyEquals("#constructor should fall back to SQL Source", "sqlSource",
                openWithFragment("constructor").getActiveTab());
    }

    private SourceQueryPage openWithFragment(String fragment)
    {
        goToProjectHome();
        return SourceQueryPage.beginAtHash(this, getProjectName(), "lists", TEST_LIST, fragment);
    }

    @Test
    public void testDataFragmentRunsThePreview()
    {
        SourceQueryPage sourcePage = openWithFragment("data");

        checker().verifyEquals("#data should open the Preview Data tab", "previewData", sourcePage.getActiveTab());
        assertThat(DataRegionTable.DataRegion(getDriver()).waitFor())
                .as("the preview should have run on load rather than leaving the pane empty")
                .isNotNull();
    }

    @Test
    public void testSchemaBrowserEditQueryLink()
    {
        String queryName = "editQueryLinkTest";
        createDisposableQuery(queryName);

        goToSchemaBrowser();
        selectQuery("lists", queryName);
        waitForText("edit query");

        checker().verifyFalse("'edit properties' should be gone; query properties are edited in the query editor",
                isElementPresent(Locator.linkWithText("edit properties")));

        clickAndWait(Locator.linkWithText("edit query"));
        SourceQueryPage sourceQueryPage = new SourceQueryPage(getDriver());
        checker().withScreenshot("edit-query-link")
                .verifyEquals("'edit query' should open the editor on SQL Source", "sqlSource",
                        sourceQueryPage.getActiveTab());
        checker().verifyEquals("'edit query' opened the wrong query", queryName, sourceQueryPage.getName());
    }

    @Test
    public void testDeleteQueryThroughTheModal()
    {
        String queryName = "deleteModalTest";
        createDisposableQuery(queryName);

        SourceQueryPage sourcePage = SourceQueryPage.beginAt(this, getProjectName(), "lists", queryName);
        checker().verifyTrue("a query the test just created should offer Delete Query", sourcePage.isDeletable());
        sourcePage.deleteQuery();

        goToSchemaBrowser();
        selectSchema("lists");
        waitForElement(Locator.tagWithClass("table", "lk-qd-coltable"));
        assertElementNotPresent("the deleted query should be gone from the Schema Browser",
                queryListEntry(queryName));
    }

    @Test
    public void testCancelLeavesTheEditor()
    {
        SourceQueryPage.beginAt(this, getProjectName(), "lists", TEST_LIST).clickCancel();

        assertThat(getCurrentRelativeURL())
                .as("Cancel should return to the Schema Browser")
                .contains("query-begin.view");
    }

    @Test
    public void testUnsavedChangesWarnOnlyWhenLeavingWithoutSaving()
    {
        String queryName = "unsavedChangesTest";
        createDisposableQuery(queryName);
        String editedSource = "SELECT " + TEST_LIST + ".Key, " + TEST_LIST + ".name FROM " + TEST_LIST;

        SourceQueryPage sourcePage = SourceQueryPage.beginAt(this, getProjectName(), "lists", queryName);
        sourcePage.setSource(editedSource);
        sourcePage.cancelDiscardingChanges();
        checker().verifyTrue("Cancel should leave the editor once its warning is accepted",
                getCurrentRelativeURL().contains("query-begin.view"));

        sourcePage = SourceQueryPage.beginAt(this, getProjectName(), "lists", queryName);
        checker().verifyEquals("Cancel should have discarded the edit rather than saving it",
                disposableSource(), sourcePage.getSource());

        sourcePage.setSource(editedSource);
        sourcePage.clickSaveAndFinish();
        assertThat(getCurrentRelativeURL())
                .as("Save & Finish should execute the saved query")
                .contains("executeQuery");
    }

    private void createDisposableQuery(String queryName)
    {
        createQuery(getProjectName(), queryName, "lists", disposableSource(), null, false);
    }

    private String disposableSource()
    {
        return "SELECT " + TEST_LIST + ".Key FROM " + TEST_LIST;
    }

    private Locator queryListEntry(String queryName)
    {
        return Locator.tagWithClass("table", "lk-qd-coltable")
                .append(Locator.tagWithClass("span", "labkey-link")).withText(queryName).notHidden();
    }

    @Override
    protected String getProjectName()
    {
        return "QueryMetadataTest Project";
    }

    @Override
    public List<String> getAssociatedModules()
    {
        return Arrays.asList();
    }
}
