/*
 * Copyright (c) 2026 LabKey Corporation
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
package org.labkey.test.tests.list;

import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.labkey.remoteapi.CommandException;
import org.labkey.remoteapi.Connection;
import org.labkey.remoteapi.SimpleGetCommand;
import org.labkey.remoteapi.domain.GetDomainDetailsCommand;
import org.labkey.remoteapi.query.Filter;
import org.labkey.remoteapi.query.InsertRowsCommand;
import org.labkey.remoteapi.query.SelectRowsCommand;
import org.labkey.test.BaseWebDriverTest;
import org.labkey.test.WebTestHelper;
import org.labkey.test.categories.Daily;
import org.labkey.test.categories.Data;
import org.labkey.test.params.FieldDefinition;
import org.labkey.test.params.experiment.SampleTypeDefinition;
import org.labkey.test.params.list.IntListDefinition;
import org.labkey.test.params.list.ListDefinition;
import org.labkey.test.params.list.PicklistDefinition;
import org.labkey.test.util.SimpleHttpResponse;
import org.labkey.test.util.TestDataGenerator;
import org.labkey.test.util.TestUser;
import org.labkey.test.util.exp.SampleTypeAPIHelper;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.labkey.test.util.PermissionsHelper.EDITOR_ROLE;

// GH Issue 1858: a private picklist's name, properties and rows must not reach anyone but its creator
@Category({Daily.class, Data.class})
@BaseWebDriverTest.ClassTimeout(minutes = 5)
public class ListVisibilityAuthorizationTest extends BaseWebDriverTest
{
    private static final String PROJECT_PATH = "/ListVisibilityAuthorizationTest";
    // AssayDesignerRole is what carries DesignListPermission, which creating the picklist's IntList domain requires
    private static final String ASSAY_DESIGNER_ROLE = "Assay Designer";

    private static final TestUser OWNER = new TestUser("owner@listvisibilityauthorization.test");
    private static final TestUser READER = new TestUser("reader@listvisibilityauthorization.test");

    private static final String LISTS_SCHEMA = "lists";
    private static final String SAMPLE_TYPE = "VisibilitySamples";
    private static final int SAMPLE_COUNT = 3;

    private static final String KEY_FIELD = "Key";
    private static final ListDefinition PLAIN_LIST = new IntListDefinition("PlainList", KEY_FIELD)
            .setFields(List.of(new FieldDefinition("Name")));
    private static final String PRIVATE_PICKLIST = "PrivatePicklistUnderTest";
    private static final String PUBLIC_PICKLIST = "PublicPicklistUnderTest";

    private static int _privatePicklistId;
    private static List<Integer> _sampleRowIds;

    @BeforeClass
    public static void setupProject() throws Exception
    {
        ListVisibilityAuthorizationTest init = getCurrentTest();
        init.doSetup();
    }

    private void doSetup() throws Exception
    {
        _containerHelper.createProject(getProjectName(), null);

        for (TestUser user : List.of(OWNER, READER))
            user.create(this).setInitialPassword()
                    .addPermission(EDITOR_ROLE, PROJECT_PATH)
                    .addPermission(ASSAY_DESIGNER_ROLE, PROJECT_PATH);

        Connection admin = createDefaultConnection();
        PLAIN_LIST.create(admin, PROJECT_PATH);

        TestDataGenerator generator = SampleTypeAPIHelper.createEmptySampleType(PROJECT_PATH,
                new SampleTypeDefinition(SAMPLE_TYPE).setFields(List.of(new FieldDefinition("Color"))));
        for (int i = 1; i <= SAMPLE_COUNT; i++)
            generator.addCustomRow(Map.of("Name", "VS-" + i, "Color", "Color-" + i));
        generator.insertRows(admin, PROJECT_PATH);
        SelectRowsCommand selectSamples = new SelectRowsCommand(SampleTypeAPIHelper.SAMPLES_SCHEMA_NAME, SAMPLE_TYPE);
        selectSamples.setColumns(List.of("RowId"));
        _sampleRowIds = selectSamples.execute(admin, PROJECT_PATH).getRows().stream()
                .map(row -> ((Number) row.get("RowId")).intValue())
                .collect(Collectors.toList());
        assertEquals("Precondition: the sample type should hold the samples the picklists reference",
                SAMPLE_COUNT, _sampleRowIds.size());

        Connection ownerConnection = OWNER.getUserConnection();
        _privatePicklistId = createPicklist(ownerConnection, PRIVATE_PICKLIST, false, _sampleRowIds);
        createPicklist(ownerConnection, PUBLIC_PICKLIST, true, _sampleRowIds.subList(0, 1));
    }

    private int createPicklist(Connection connection, String name, boolean shared, List<Integer> sampleRowIds) throws IOException, CommandException
    {
        new PicklistDefinition(name, shared).create(connection, PROJECT_PATH);

        InsertRowsCommand insert = new InsertRowsCommand("lists", name);
        for (Integer sampleRowId : sampleRowIds)
            insert.addRow(Map.of(PicklistDefinition.SAMPLE_ID_FIELD, sampleRowId));
        insert.execute(connection, PROJECT_PATH);

        return getListId(connection, name);
    }

    // The reported vector: selectRows against the lists schema
    @Test
    public void testPrivatePicklistNotReadableThroughListsSchema() throws Exception
    {
        checker().verifyEquals("A non-owner read another user's private picklist through the lists schema",
                "not found", selectRowsOutcome(READER.getUserConnection(), PRIVATE_PICKLIST));
        checker().verifyEquals("A shared picklist should stay readable by other users",
                "1 rows", selectRowsOutcome(READER.getUserConnection(), PUBLIC_PICKLIST));
        checker().verifyEquals("An ordinary list should stay readable by other users",
                "0 rows", selectRowsOutcome(READER.getUserConnection(), PLAIN_LIST.getName()));
        checker().verifyEquals("The owner lost access to their own private picklist",
                SAMPLE_COUNT + " rows", selectRowsOutcome(OWNER.getUserConnection(), PRIVATE_PICKLIST));
    }

    // The ListManager metadata table carries name, description, owner and item count
    @Test
    public void testPrivatePicklistAbsentFromListManager() throws Exception
    {
        List<String> readerSees = getListManagerNames(READER.getUserConnection());
        checker().verifyFalse("A non-owner saw another user's private picklist in the ListManager table: " + readerSees,
                readerSees.contains(PRIVATE_PICKLIST));
        checker().verifyTrue("A shared picklist went missing from the ListManager table: " + readerSees,
                readerSees.contains(PUBLIC_PICKLIST));
        checker().verifyTrue("An ordinary list went missing from the ListManager table: " + readerSees,
                readerSees.contains(PLAIN_LIST.getName()));

        List<String> ownerSees = getListManagerNames(OWNER.getUserConnection());
        checker().verifyTrue("The owner lost their own private picklist from the ListManager table: " + ownerSees,
                ownerSees.contains(PRIVATE_PICKLIST));
    }

    // AllPicklists is the root-admin-only cleanup surface: it names the owner so an orphaned picklist can be found and deleted
    @Test
    public void testAllPicklistsIsRootAdminOnly() throws Exception
    {
        SelectRowsCommand select = new SelectRowsCommand("ListManager", "AllPicklists");
        select.setColumns(List.of("Name", "CreatedBy"));
        select.addFilter(new Filter("Name", PRIVATE_PICKLIST));

        List<Map<String, Object>> adminRows = select.execute(createDefaultConnection(), PROJECT_PATH).getRows();
        checker().verifyEquals("A root admin should see another user's private picklist in AllPicklists", 1, adminRows.size());
        if (!adminRows.isEmpty())
            checker().verifyEquals("AllPicklists should name the picklist's owner",
                    OWNER.getUserId().intValue(), ((Number) adminRows.getFirst().get("CreatedBy")).intValue());

        try
        {
            select.execute(READER.getUserConnection(), PROJECT_PATH);
            checker().error("A user without root admin permission queried the AllPicklists table");
        }
        catch (CommandException e)
        {
            checker().verifyEquals("AllPicklists must not exist without root admin permission", 404, e.getStatusCode());
        }
    }

    // A 403 here would confirm the picklist exists; these must be indistinguishable from a list that isn't there
    @Test
    public void testPrivatePicklistViewsReportNotFound() throws Exception
    {
        verifyNotFoundForReader("list-grid.view by name",
                WebTestHelper.buildURL("list", PROJECT_PATH, "grid", Map.of("name", PRIVATE_PICKLIST)));
        verifyNotFoundForReader("list-grid.view by listId",
                WebTestHelper.buildURL("list", PROJECT_PATH, "grid", Map.of("listId", String.valueOf(_privatePicklistId))));
        verifyNotFoundForReader("list-details.view",
                WebTestHelper.buildURL("list", PROJECT_PATH, "details", Map.of("listId", String.valueOf(_privatePicklistId), "pk", "1")));
        checker().verifyEquals("list-getListProperties.api must be indistinguishable from a list that doesn't exist",
                404, statusOf(READER, listPropertiesCommand()));

        verifyOwnerSees("list-grid.view by name",
                WebTestHelper.buildURL("list", PROJECT_PATH, "grid", Map.of("name", PRIVATE_PICKLIST)));
        verifyOwnerSees("list-details.view",
                WebTestHelper.buildURL("list", PROJECT_PATH, "details", Map.of("listId", String.valueOf(_privatePicklistId), "pk", "1")));
        checker().verifyEquals("The owner lost list-getListProperties.api for their own private picklist",
                200, statusOf(OWNER, listPropertiesCommand()));
    }

    private SimpleGetCommand listPropertiesCommand()
    {
        SimpleGetCommand command = new SimpleGetCommand("list", "getListProperties");
        command.setParameters(Map.of("listId", _privatePicklistId));
        return command;
    }

    /** The response's status, or the status the server refused with */
    private int statusOf(TestUser user, SimpleGetCommand command) throws IOException
    {
        try
        {
            return command.execute(user.getUserConnection(), PROJECT_PATH).getStatusCode();
        }
        catch (CommandException e)
        {
            return e.getStatusCode();
        }
    }

    // The picklistsamples filter reports membership, and its empty-vs-populated result is itself a name oracle
    @Test
    public void testPrivatePicklistNotUsableAsSampleFilter() throws Exception
    {
        checker().verifyEquals("A non-owner read another user's private picklist membership through the picklistsamples filter",
                0, countSamplesMatchingPicklist(READER, PRIVATE_PICKLIST));
        checker().verifyEquals("A shared picklist should still work as a sample filter",
                1, countSamplesMatchingPicklist(READER, PUBLIC_PICKLIST));
        checker().verifyEquals("The owner lost the picklistsamples filter on their own private picklist",
                SAMPLE_COUNT, countSamplesMatchingPicklist(OWNER, PRIVATE_PICKLIST));
    }

    // getDomainDetails resolves a bare domainId without calling PropertyService.getDomainURI, so that branch skips the
    // ListQuerySchema gate that the same command's schemaName/queryName branch goes through.
    @Test
    public void testPrivatePicklistNotReadableThroughDomainDetails() throws Exception
    {
        // The owner's own gated call is a legitimate source for the id, so obtaining it is not itself the exploit
        Long domainId = new GetDomainDetailsCommand(LISTS_SCHEMA, PRIVATE_PICKLIST)
                .execute(OWNER.getUserConnection(), PROJECT_PATH).getDomain().getDomainId();

        checker().verifyEquals("A non-owner read another user's private picklist through getDomainDetails by domainId",
                "not found", domainDetailsOutcome(READER, new GetDomainDetailsCommand(domainId)));
        checker().verifyEquals("The same command's schemaName/queryName branch should already refuse a non-owner",
                "not found", domainDetailsOutcome(READER, new GetDomainDetailsCommand(LISTS_SCHEMA, PRIVATE_PICKLIST)));

        checker().verifyEquals("The owner lost getDomainDetails for their own private picklist by domainId",
                PRIVATE_PICKLIST, domainDetailsOutcome(OWNER, new GetDomainDetailsCommand(domainId)));
        checker().verifyEquals("The owner lost getDomainDetails for their own private picklist by name",
                PRIVATE_PICKLIST, domainDetailsOutcome(OWNER, new GetDomainDetailsCommand(LISTS_SCHEMA, PRIVATE_PICKLIST)));
    }

    /** "not found", or the domain name the server handed back, so a failure message names what leaked */
    private String domainDetailsOutcome(TestUser user, GetDomainDetailsCommand command) throws IOException
    {
        try
        {
            return command.execute(user.getUserConnection(), PROJECT_PATH).getDomain().getName();
        }
        catch (CommandException e)
        {
            return 404 == e.getStatusCode() ? "not found" : "status " + e.getStatusCode();
        }
    }

    /** "not found", or "<n> rows", so a failure message says what came back instead of just false */
    private String selectRowsOutcome(Connection connection, String listName) throws IOException
    {
        try
        {
            return new SelectRowsCommand("lists", listName).execute(connection, PROJECT_PATH).getRowCount().intValue() + " rows";
        }
        catch (CommandException e)
        {
            return 404 == e.getStatusCode() ? "not found" : "status " + e.getStatusCode();
        }
    }

    private List<String> getListManagerNames(Connection connection) throws IOException, CommandException
    {
        SelectRowsCommand select = new SelectRowsCommand("ListManager", "ListManager");
        select.setColumns(List.of("Name"));
        return select.execute(connection, PROJECT_PATH).getRows().stream()
                .map(row -> (String) row.get("Name"))
                .collect(Collectors.toList());
    }

    private void verifyNotFoundForReader(String description, String url)
    {
        checker().verifyEquals(description + " must be indistinguishable from a list that doesn't exist", 404, getStatus(READER, url));
    }

    private void verifyOwnerSees(String description, String url)
    {
        checker().verifyEquals("The owner lost " + description + " for their own private picklist", 200, getStatus(OWNER, url));
    }

    private int getStatus(TestUser user, String url)
    {
        SimpleHttpResponse response = WebTestHelper.getHttpResponse(url, "GET", user.getEmail(), user.getPassword());
        return response.getResponseCode();
    }

    /** Filter.Operator has no picklistsamples member, so the selectRows URL is built by hand */
    private int countSamplesMatchingPicklist(TestUser user, String picklistName) throws IOException
    {
        SimpleGetCommand selectRows = new SimpleGetCommand("query", "selectRows");
        selectRows.setParameters(Map.of(
                "schemaName", SampleTypeAPIHelper.SAMPLES_SCHEMA_NAME,
                "query.queryName", SAMPLE_TYPE,
                "query.RowId~picklistsamples", picklistName));

        try
        {
            Number rowCount = selectRows.execute(user.getUserConnection(), PROJECT_PATH).getProperty("rowCount");
            return rowCount.intValue();
        }
        catch (CommandException e)
        {
            // Recorded rather than thrown, so one bad response doesn't skip the remaining verifications in the caller
            checker().error("selectRows failed for " + picklistName + ": " + e.getStatusCode() + " " + e.getMessage());
            return -1;
        }
    }

    private static int getListId(Connection connection, String listName) throws IOException, CommandException
    {
        SelectRowsCommand select = new SelectRowsCommand("ListManager", "ListManager");
        select.setColumns(List.of("ListId"));
        select.addFilter(new Filter("Name", listName));
        List<Map<String, Object>> rows = select.execute(connection, PROJECT_PATH).getRows();
        assertEquals("Expected exactly one list named " + listName + " in " + PROJECT_PATH, 1, rows.size());
        return ((Number) rows.getFirst().get("ListId")).intValue();
    }

    @Override
    protected void doCleanup(boolean afterTest)
    {
        super.doCleanup(afterTest);
        _userHelper.deleteUsers(afterTest, OWNER, READER);
    }

    @Override
    protected String getProjectName()
    {
        return "ListVisibilityAuthorizationTest";
    }

    @Override
    public List<String> getAssociatedModules()
    {
        return List.of("list", "experiment");
    }
}
