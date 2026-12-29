/*
 * Copyright (c) 2008-2026 LabKey Corporation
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

package org.labkey.test.tests;

import org.apache.commons.lang3.tuple.Pair;
import org.assertj.core.api.Assertions;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.labkey.remoteapi.CommandException;
import org.labkey.remoteapi.issues.IssueModel;
import org.labkey.remoteapi.issues.IssuesCommand;
import org.labkey.remoteapi.query.ContainerFilter;
import org.labkey.remoteapi.query.Filter;
import org.labkey.remoteapi.query.InsertRowsCommand;
import org.labkey.remoteapi.query.SaveQueryViewsCommand;
import org.labkey.remoteapi.query.SelectRowsCommand;
import org.labkey.test.BaseWebDriverTest;
import org.labkey.test.Locator;
import org.labkey.test.WebTestHelper;
import org.labkey.test.categories.Daily;
import org.labkey.test.categories.Data;
import org.labkey.test.components.ChartTypeDialog;
import org.labkey.test.params.FieldDefinition;
import org.labkey.test.params.FieldDefinition.ColumnType;
import org.labkey.test.params.experiment.DataClassDefinition;
import org.labkey.test.params.experiment.SampleTypeDefinition;
import org.labkey.test.util.DataRegionExportHelper;
import org.labkey.test.util.DataRegionTable;
import org.labkey.test.util.EscapeUtil;
import org.labkey.test.util.TestDataGenerator;
import org.labkey.test.util.exp.SampleTypeAPIHelper;
import org.labkey.test.util.selenium.WebDriverUtils;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.interactions.Actions;

import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.labkey.test.params.FieldDefinition.DOMAIN_TRICKY_CHARACTERS;

@Category({Daily.class, Data.class})
@BaseWebDriverTest.ClassTimeout(minutes = 6)
public class DataRegionTest extends AbstractQWPTest
{
    private static final String LIST_NAME = "WebColors" + DOMAIN_TRICKY_CHARACTERS;
    private static final FieldDefinition.ColumnType LIST_KEY_TYPE = FieldDefinition.ColumnType.Integer;
    private static final String LIST_KEY_NAME = "Key";

    private static final FieldDefinition NAME_COLUMN =
            new FieldDefinition("Name", ColumnType.String).setDescription("Color Name");
    private static final FieldDefinition HEX_COLUMN =
            new FieldDefinition("Hex", ColumnType.String).setDescription("Hexadecimal");

    private static final String SAMPLE_TYPE_NAME = "AsyncCountSamples";
    private static final String DATA_CLASS_NAME = "AsyncCountData";
    private static final String ISSUE_LIST_NAME = "asynccountissues";
    private static final int ASYNC_ROW_COUNT = 5;
    private static final String ASYNC_VIEW_NAME = "AsyncFilteredView";

    private static final String LIST_DATA;
    private static final int TOTAL_ROWS;

    private static final List<Pair<String, String>> QWP_TAB_SIGNALS =
            Arrays.asList(Pair.of("Show default view for query", "testQueryOnly"),
                    Pair.of("Filter by Tag equals blue", "testFilterArray"),
                    Pair.of("Sort by Tag", "testSort"),
                    Pair.of("Hide buttons", "testHideButtons"),
                    Pair.of("Hide Edit and Details columns", "testHideColumns"),
                    Pair.of("Set Paging to 3 with config", "testPagingConfig"),
                    Pair.of("Set Paging to 2 with API", "testSetPaging"),
                    Pair.of("Parameterized Queries", "testParameterizedQueries"),
                    Pair.of("Issue #47735: Date filter format", "testDateFilterFormat"),
                    Pair.of("Regression #25337", "test25337"),
                    Pair.of("Change Page Offset", "testPageOffset"),
                    Pair.of("Keep Removable Filters", "testRemovableFilters"),
                    Pair.of("Collapse filter clauses", "testMultiClausesFilter"),
                    Pair.of("Filter field case insensitive", "testCaseInsensitiveFilterField"),
                    Pair.of("Hide Paging Count", "testHidePagingCount"),
                    Pair.of("Async Total Rows Count", "testAsyncTotalRowsCount"),
                    Pair.of("Show All Rows", "testShowAllTotalRows"),
                    Pair.of("Use getBaseFilters", "testGetBaseFilters"),
                    Pair.of("Filter on \"Sort\" column", "testFilterOnSortColumn"),
                    Pair.of("Use onRender via ButtonBarOptions", "testButtonBarConfig"),
                    Pair.of("Exclude \"skipPrefixes\"", "testRespectExcludingPrefixes"),
                    Pair.of("Show All Rows Limit (Regression #48715)", "testAllRowsLimit"),
                    Pair.of("Get Selected (Regression #41705)", "testGetSelected")
                    );

    static
    {
        Map<String, String> map = new LinkedHashMap<>();
        map.put("aqua", "#00FFFF");
        map.put("black", "#000000");
        map.put("blue", "#0000FF");
        map.put("fuchsia", "#FF00FF");
        map.put("green", "#008000");
        map.put("grey", "#808080");
        map.put("lime", "#00FF00");
        map.put("maroon", "#800000");
        map.put("navy", "#000080");
        map.put("olive", "#808000");
        map.put("purple", "#800080");
        map.put("red", "#FF0000");
        map.put("silver", "#C0C0C0");
        map.put("teal", "#008080");
        map.put("white", "#FFFFFF");
        map.put("yellow", "#FFFF00");

        StringBuilder sb = new StringBuilder();
        sb.append("Key\tName\tHex\n");
        int i = 0;
        for (Map.Entry<String, String> entry : map.entrySet())
        {
            sb.append(i).append("\t");
            sb.append(entry.getKey()).append("\t");
            sb.append(entry.getValue()).append("\n");
            i++;
        }

        LIST_DATA = sb.toString();
        TOTAL_ROWS = map.size();
    }

    @Override
    public List<String> getAssociatedModules()
    {
        return null;
    }

    @Override
    protected String getProjectName()
    {
        return "DataRegionProject";
    }

    @Test
    public void testSteps() throws Exception
    {
        createList();

        enableComplianceIfInstalled();
        clickAndWait(Locator.linkWithText(LIST_NAME));
        URL url = getURL();
        dataRegionTest(url, INJECT_CHARS_1);
        DataRegionTable dataRegionTable = dataRegionTest(url, INJECT_CHARS_2);
        testOpenMenuItemInNewTab(dataRegionTable);
        exportLoggingTest();
        testAsyncTotalRowCount();

        testQWPDemoPage();
    }

    /**
     * Regression coverage for Issue 53629: NavMenu doesn't open in new tab correctly
     */
    private void testOpenMenuItemInNewTab(DataRegionTable dataRegionTable)
    {
        WebElement createChartMenuItem = dataRegionTable
                .getReportMenu()
                .openMenuTo("Create Chart");
        doAndWaitForNewWindow(() ->
                new Actions(getDriver())
                        .keyDown(WebDriverUtils.MODIFIER_KEY)
                        .click(createChartMenuItem)
                        .keyUp(WebDriverUtils.MODIFIER_KEY)
                        .perform());
        ChartTypeDialog chartTypeDialog = new ChartTypeDialog(getDriver());
        Assertions.assertThat(chartTypeDialog.getColumnList())
                .as("List should be pre-selected for chart")
                .containsExactlyInAnyOrder(LIST_KEY_NAME, NAME_COLUMN.getName(), HEX_COLUMN.getName());
        getDriver().close();
        switchToMainWindow();
    }

    @Override
    protected List<Pair<String, String>> getTabSignalsPairs()
    {
        return QWP_TAB_SIGNALS;
    }

    private void exportLoggingTest()
    {
        DataRegionTable list = new DataRegionTable(INJECT_CHARS_2, getDriver());
        DataRegionExportHelper exportHelper = new DataRegionExportHelper(list);
        exportHelper.exportText();
        goToAdminConsole().clickAuditLog();
        doAndWaitForPageToLoad(() -> selectOptionByText(Locator.name("view"), "Query export events"));

        DataRegionTable auditTable =  new DataRegionTable("query", getDriver());
        String[][] columnAndValues = new String[][] {{"Created By", getDisplayName()},
                {"Project", getProjectName()}, {"Container", getProjectName()}, {"SchemaName", "lists"},
                {"QueryName", LIST_NAME}, {"Comment", "Exported to TSV"}};
        for (String[] columnAndValue : columnAndValues)
        {
            log("Checking column: "+ columnAndValue[0]);
            assertEquals(columnAndValue[1], auditTable.getDataAsText(0, columnAndValue[0]));
        }

        list = new DataRegionTable("query", getDriver());
        list.clickRowDetails(list.getRowIndex("Project", getProjectName()));
        assertTextPresent(LIST_NAME);
    }

    /**
     * Issue 51036: pages that opt in to loading the total row count with a separate query API request
     */
    private void testAsyncTotalRowCount() throws IOException, CommandException
    {
        String project = getProjectName();
        List<String> filterNames = new ArrayList<>();
        for (int i = 1; i <= 3; i++)
            filterNames.add("Async-" + i);
        String filterValue = String.join(";", filterNames);

        log("Async total row count: executeQuery of a QueryView subclass keeps the synchronous count");
        beginAt(WebTestHelper.buildURL("query", project, "executeQuery", Map.of("schemaName", "lists", "query.queryName", LIST_NAME, "query.maxRows", 2)));
        DataRegionTable listTable = new DataRegionTable("query", getDriver());
        assertNotEquals("Total row count should not load async for a ListQueryView",
                Boolean.TRUE, listTable.api().executeScript("showPaginationCountAsync", Boolean.class));
        listTable.assertPaginationText(1, 2, TOTAL_ROWS);

        log("Async total row count: sample type");
        TestDataGenerator samples = new SampleTypeDefinition(SAMPLE_TYPE_NAME).create(createDefaultConnection(), project);
        for (int i = 1; i <= ASYNC_ROW_COUNT; i++)
            samples.addCustomRow(Map.of("Name", "Async-" + i));
        samples.insertRows();
        int sampleTypeRowId = SampleTypeAPIHelper.getSampleTypeRowIds(project, SAMPLE_TYPE_NAME).getFirst();
        verifyAsyncTotalRowCount("experiment", "showSampleType", Map.of("rowId", sampleTypeRowId),
                "Material", "Name", filterValue, ASYNC_ROW_COUNT, filterNames.size());

        log("Async total row count: executeQuery");
        verifyAsyncTotalRowCount("query", "executeQuery", Map.of("schemaName", "samples", "query.queryName", SAMPLE_TYPE_NAME),
                "query", "Name", filterValue, ASYNC_ROW_COUNT, filterNames.size());

        log("Async total row count: custom view filter, applied and ignored");
        new SaveQueryViewsCommand("samples", SAMPLE_TYPE_NAME)
                .addView(ASYNC_VIEW_NAME, List.of("Name"), List.of(new Filter("Name", filterValue, Filter.Operator.IN)), true, false)
                .execute(createDefaultConnection(), project);
        Map<String, Object> viewParams = Map.of("schemaName", "samples", "query.queryName", SAMPLE_TYPE_NAME, "query.viewName", ASYNC_VIEW_NAME);
        verifyAsyncTotalRowCount("query", "executeQuery", viewParams, "query", filterNames.size());
        Map<String, Object> ignoreFilterParams = new HashMap<>(viewParams);
        ignoreFilterParams.put("query.ignoreFilter", 1);
        verifyAsyncTotalRowCount("query", "executeQuery", ignoreFilterParams, "query", ASYNC_ROW_COUNT);

        log("Async total row count: data class");
        TestDataGenerator data = new DataClassDefinition(DATA_CLASS_NAME).create(createDefaultConnection(), project);
        for (int i = 1; i <= ASYNC_ROW_COUNT; i++)
            data.addCustomRow(Map.of("Name", "Async-" + i));
        data.insertRows();
        verifyAsyncTotalRowCount("experiment", "showDataClass", Map.of("name", DATA_CLASS_NAME),
                "query", "Name", filterValue, ASYNC_ROW_COUNT, filterNames.size());

        log("Async total row count: issues list");
        _containerHelper.enableModule(project, "Issues");
        InsertRowsCommand insertIssueList = new InsertRowsCommand("issues", "IssueListDef");
        insertIssueList.addRow(Map.of("Label", ISSUE_LIST_NAME, "Kind", "IssueDefinition"));
        insertIssueList.execute(createDefaultConnection(), project);
        List<IssueModel> issues = new ArrayList<>();
        for (int i = 1; i <= ASYNC_ROW_COUNT; i++)
        {
            issues.add(new IssueModel().setTitle("Async-" + i).setIssueDefName(ISSUE_LIST_NAME).setPriority(3)
                    .setAssignedTo(_userHelper.getUserId(getCurrentUser())).setAction(IssueModel.IssueAction.insert));
        }
        IssuesCommand issuesCommand = new IssuesCommand();
        issuesCommand.setIssues(issues);
        issuesCommand.execute(createDefaultConnection(), project);
        verifyAsyncTotalRowCount("issues", "list", Map.of("issueDefName", ISSUE_LIST_NAME),
                "issues-" + ISSUE_LIST_NAME, "Title", filterValue, ASYNC_ROW_COUNT, filterNames.size());

        log("Async total row count: audit log");
        SelectRowsCommand auditCount = new SelectRowsCommand("auditLog", "ListAuditEvent");
        auditCount.setContainerFilter(ContainerFilter.AllFolders);
        auditCount.addFilter("Container/Name", project, Filter.Operator.EQUAL);
        int listEventCount = auditCount.execute(createDefaultConnection(), "/").getRowCount().intValue();
        assertTrue("Expected more than one list audit event for the project", listEventCount > 1);
        beginAt(WebTestHelper.buildURL("audit", "showAuditLog",
                Map.of("view", "ListAuditEvent", "query.Container/Name~eq", project, "query.maxRows", 1)));
        DataRegionTable auditTable = new DataRegionTable("query", getDriver());
        assertTotalRowCountAsync(auditTable);
        auditTable.assertPaginationText(1, 1, listEventCount);
    }

    private void verifyAsyncTotalRowCount(String controller, String action, Map<String, Object> params, String regionName,
                                          String filterColumn, String filterValue, int totalRows, int filteredRows)
    {
        verifyAsyncTotalRowCount(controller, action, params, regionName, totalRows);
        Map<String, Object> filteredParams = new HashMap<>(params);
        filteredParams.put(regionName + "." + filterColumn + "~in", filterValue);
        verifyAsyncTotalRowCount(controller, action, filteredParams, regionName, filteredRows);
    }

    private void verifyAsyncTotalRowCount(String controller, String action, Map<String, Object> params, String regionName, int totalRows)
    {
        Map<String, Object> urlParams = new HashMap<>(params);
        urlParams.put(regionName + ".maxRows", 2);
        beginAt(WebTestHelper.buildURL(controller, getProjectName(), action, urlParams));
        DataRegionTable table = new DataRegionTable(regionName, getDriver());
        assertTotalRowCountAsync(table);
        table.assertPaginationText(1, 2, totalRows);
    }

    private void assertTotalRowCountAsync(DataRegionTable table)
    {
        assertEquals("Total row count should load async for data region '" + table.getDataRegionName() + "'",
                Boolean.TRUE, table.api().executeScript("showPaginationCountAsync", Boolean.class));
    }

    private void createList()
    {
        _containerHelper.createProject(getProjectName(), null);

        log("Define list");
        _listHelper.createList(getProjectName(), LIST_NAME, new FieldDefinition(LIST_KEY_NAME, LIST_KEY_TYPE), NAME_COLUMN, HEX_COLUMN);

        log("Upload data");
        _listHelper.goToList(LIST_NAME);
        _listHelper.uploadData(LIST_DATA);
    }

    private DataRegionTable dataRegionTest(URL url, String dataRegionName) throws MalformedURLException
    {
        log("** Beginning test for dataRegionName: " + dataRegionName);

        // Issue 11392: DataRegion name escaping in button menus.  Append evil dataRegionName parameter.
        String encodedName = EscapeUtil.encode(dataRegionName);
        url = new URL(url.getProtocol(), url.getHost(), url.getPort(), url.getFile() + "&dataRegionName=" + encodedName);
        beginAt(url.getFile());

        DataRegionTable table = new DataRegionTable(dataRegionName, getDriver());
        assertTotalRowCountAsync(table);
        assertEquals(TOTAL_ROWS, table.getDataRowCount());
        assertEquals("aqua", table.getDataAsText(0, "Name"));
        assertEquals("#FFFF00", table.getDataAsText(15, "Hex"));
        assertFalse(table.getPagingWidget().hasPagingButton(true));
        assertFalse(table.getPagingWidget().hasPagingButton(false));

        log("Test 3 per page");
        table.setMaxRows(3);
        assertTrue(table.getPagingWidget().hasPagingButton(true));
        assertTrue(table.getPagingWidget().hasPagingButton(false));
        table.getPagingWidget().viewPagingOptions();
        assertElementPresent(Locator.linkWithText("3 per page").notHidden().append(Locator.tagWithClass("i", "fa-check-square-o")));
        assertElementPresent(Locator.linkWithText("20 per page").notHidden());
        assertElementPresent(Locator.linkWithText("40 per page").notHidden());
        assertElementPresent(Locator.linkWithText("100 per page").notHidden());
        assertElementPresent(Locator.linkWithText("250 per page").notHidden());
        assertElementNotPresent(Locator.linkWithText("1000 per page"));
        table.assertPaginationText(1, 3, 16);
        assertEquals(3, table.getDataRowCount());

        log("Test 5 per page");
        table.setMaxRows(5);
        table.assertPaginationText(1, 5, 16);
        assertEquals(5, table.getDataRowCount());
        assertEquals("aqua", table.getDataAsText(0, "Name"));
        assertFalse(table.getPagingWidget().menuOptionEnabled("Show first", "Show first"));
        assertTrue(table.getPagingWidget().menuOptionEnabled("Show last", "Show last"));
        assertFalse(table.getPagingWidget().pagingButtonEnabled(true));
        assertTrue(table.getPagingWidget().pagingButtonEnabled(false));

        log("Next Page");
        table.pageNext();
        table.assertPaginationText(6, 10, 16);
        assertEquals(5, table.getDataRowCount());
        assertEquals("grey", table.getDataAsText(0, "Name"));
        assertTrue(table.getPagingWidget().menuOptionEnabled("Show first", "Show first"));
        assertTrue(table.getPagingWidget().menuOptionEnabled("Show last", "Show last"));
        assertTrue(table.getPagingWidget().pagingButtonEnabled(true));
        assertTrue(table.getPagingWidget().pagingButtonEnabled(false));

        log("Last Page");
        table.pageLast();
        table.assertPaginationText(16, 16, 16);
        assertEquals(1, table.getDataRowCount());
        assertEquals("yellow", table.getDataAsText(0, "Name"));
        assertTrue(table.getPagingWidget().menuOptionEnabled("Show first", "Show first"));
        assertFalse(table.getPagingWidget().menuOptionEnabled("Show last", "Show last"));
        assertTrue(table.getPagingWidget().pagingButtonEnabled(true));
        assertFalse(table.getPagingWidget().pagingButtonEnabled(false));

        log("Previous Page");
        table.pagePrev();
        table.assertPaginationText(11, 15, 16);
        assertEquals(5, table.getDataRowCount());
        assertEquals("purple", table.getDataAsText(0, "Name"));
        assertTrue(table.getPagingWidget().menuOptionEnabled("Show first", "Show first"));
        assertTrue(table.getPagingWidget().menuOptionEnabled("Show last", "Show last"));
        assertTrue(table.getPagingWidget().pagingButtonEnabled(true));
        assertTrue(table.getPagingWidget().pagingButtonEnabled(false));

        log("Setting a filter should go back to first page");
        table.setFilter(NAME_COLUMN.getName(), "Does Not Equal", "aqua");
        table.assertPaginationText(1, 5, 15);
        assertEquals("black", table.getDataAsText(0, "Name"));

        log("Show Selected");
        table.checkAllOnPage();
        Locator.XPathLocator selectionPart = Locator.tagWithAttribute("div", "data-msgpart", "selection");
        waitForElement(selectionPart);
        WebElement msgDiv = selectionPart.findElement(getDriver());
        assertTrue(msgDiv.getText().contains("Selected 5 of 15 rows."));

        assertElementPresent(selectionPart.append(Locator.tagWithClass("span", "select-all")));
        assertElementPresent(selectionPart.append(Locator.tagWithClass("span", "select-none")));
        assertElementPresent(selectionPart.append(Locator.tagWithClass("span", "show-all")));
        assertElementPresent(selectionPart.append(Locator.tagWithClass("span", "show-selected")));
        assertElementPresent(selectionPart.append(Locator.tagWithClass("span", "show-unselected")));

        clickAndWait(selectionPart.append(Locator.tagWithClass("span", "show-selected")));
        assertEquals(5, table.getDataRowCount());

        table.rowSelector().showAll();
        assertEquals(15, table.getDataRowCount());

        return table;
    }

    private void enableComplianceIfInstalled()
    {
        // Make sure it works with Compliance on (which enables Elec Sign control)
        // Have to do what enableModule does to check if it's installed
        goToFolderManagement();
        clickAndWait(Locator.linkWithText("Folder Type"));

        try
        {
            scrollIntoView(Locator.checkboxByTitle("Compliance"));
            checkCheckbox(Locator.checkboxByTitle("Compliance"));
            clickButton("Update Folder");
        }
        catch (NoSuchElementException missingModule)
        {
            log("Compliance module not found; ignoring");
        }
        goToProjectHome();
    }

    @Override
    public BrowserType bestBrowser()
    {
        return BrowserType.CHROME;
    }
}
