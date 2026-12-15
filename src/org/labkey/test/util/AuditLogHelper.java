/*
 * Copyright (c) 2020-2026 LabKey Corporation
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
package org.labkey.test.util;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.json.JSONException;
import org.json.JSONObject;
import org.labkey.api.collections.CaseInsensitiveHashMap;
import org.labkey.remoteapi.CommandException;
import org.labkey.remoteapi.Connection;
import org.labkey.remoteapi.query.ContainerFilter;
import org.labkey.remoteapi.query.Filter;
import org.labkey.remoteapi.query.SelectRowsCommand;
import org.labkey.remoteapi.query.SelectRowsResponse;
import org.labkey.remoteapi.query.Sort;
import org.labkey.test.Locator;
import org.labkey.test.WebDriverWrapper;
import org.labkey.test.pages.core.admin.ShowAdminPage;
import org.labkey.test.pages.core.admin.ShowAuditLogPage;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import static java.lang.Integer.parseInt;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.labkey.test.WebDriverWrapper.WAIT_FOR_JAVASCRIPT;
import static org.labkey.test.WebDriverWrapper.waitFor;
import static org.labkey.test.util.TestLogger.log;

public class AuditLogHelper
{
    public static final String COL_FILE_AUDIT_FILE = "File";
    public static final String COL_FILE_AUDIT_PROVIDED_FILE = "ProvidedFileName";
    public static final String COL_FILE_AUDIT_FIELD_NAME = "FieldName";
    public static final String COL_FILE_AUDIT_DIRECTORY = "Directory";
    // commonly used fields for validating file audit events
    public static final List<String> FILE_AUDIT_COLUMNS = List.of(
            AuditLogHelper.COL_FILE_AUDIT_FILE,
            AuditLogHelper.COL_FILE_AUDIT_PROVIDED_FILE,
            AuditLogHelper.COL_FILE_AUDIT_FIELD_NAME,
            AuditLogHelper.COL_FILE_AUDIT_DIRECTORY,
            "Container",
            "Comment"
    );

    public static final String SCHEMA_XML_AUDIT = """
        <tables xmlns="http://labkey.org/data/xml">
          <table tableName="%s" tableDbType="NOT_IN_DB">
            <auditLogging>%s</auditLogging>
          </table>
        </tables>
        """;


    private final WebDriverWrapper _wrapper;
    private final ConnectionSupplier _connectionSupplier;

    public AuditLogHelper(WebDriverWrapper wrapper, ConnectionSupplier connectionSupplier)
    {
        _wrapper = wrapper;
        _connectionSupplier = connectionSupplier;
    }

    public AuditLogHelper(WebDriverWrapper wrapper)
    {
        this(wrapper, wrapper::createDefaultConnection);
    }

    public enum AuditBehaviorType
    {
        NONE,
        DETAILED,
        SUMMARY;
    }

    public enum AuditEvent
    {
        ASSAY_AUDIT_EVENT("AssayAuditEvent"), // available with SampleManagement module
        ASSAY_RESULT_AUDIT_EVENT("AssayResultAuditEvent"), // available with SampleManagement module
        ATTACHMENT_AUDIT_EVENT("AttachmentAuditEvent"),
        DOMAIN_AUDIT_EVENT("DomainAuditEvent"),
        DOMAIN_PROPERTY_AUDIT_EVENT("DomainPropertyAuditEvent"),
        EXPERIMENT_AUDIT_EVENT("ExperimentAuditEvent"),
        FILE_SYSTEM_EVENT("FileSystem"),
        GRID_VIEW_AUDIT_EVENT("GridViewAuditEvent"),
        INVENTORY_AUDIT_EVENT("InventoryAuditEvent"),
        LIST_AUDIT_EVENT("ListAuditEvent"),
        PLATE_AUDIT_EVENT("PlateEvent"), // available in Biologics module
        PLATE_DATA_AUDIT_EVENT("PlateDataAuditEvent"), // available in Biologics module
        PLATE_SET_AUDIT_EVENT("PlateSetEvent"), // available in Biologics module
        QUERY_UPDATE_AUDIT_EVENT("QueryUpdateAuditEvent"),
        REGISTRY_AUDIT_EVENT("RegistryEvent"), // available in Biologics module
        SAMPLE_SET_AUDIT_EVENT("SampleSetAuditEvent"),
        SAMPLE_TIMELINE_EVENT("SampleTimelineEvent"),
        SAMPLE_WORKFLOW_AUDIT_EVENT("SamplesWorkflowAuditEvent"),
        SOURCES_AUDIT_EVENT("SourcesAuditEvent"), // available with SampleManagement module
        TRANSACTION_AUDIT_EVENT("TransactionAuditEvent"),
        USER_AUDIT_EVENT("UserAuditEvent");

        private final String _name;

        AuditEvent(String name)
        {
            _name = name;
        }

        public String getName()
        {
            return _name;
        }
    }

    public enum TransactionDetail
    {
        AuditEvents,
        ImportFileName,
        ClientLibrary,
        Product,
        Action,
        QueryCommand,
        DataIteratorPartitions,
        DataIteratorUsed,
        ImportOptions,
        EditMethod,
        RequestSource,
        ETL,
        FileWatcher;
    }

    public Integer getLatestAuditRowId(String auditTable)
    {
        String rowId = "rowId";

        SelectRowsCommand selectRows = new SelectRowsCommand("auditLog", auditTable);
        selectRows.setColumns(List.of(rowId));
        selectRows.setSorts(List.of(new Sort(rowId, Sort.Direction.DESCENDING)));
        selectRows.setMaxRows(1);
        selectRows.setContainerFilter(ContainerFilter.AllFolders);

        List<Map<String, Object>> rows = executeSelectCommand(selectRows);
        if (rows.isEmpty())
        {
            return 0;
        }
        return (Integer) rows.getFirst().get(rowId);
    }

    public DataRegionTable beginAtAuditEventView(String auditTable, Integer rowIdCutoff)
    {
        return ShowAuditLogPage.beginAt(_wrapper, auditTable, rowIdCutoff).getLogTable();
    }

    public DataRegionTable goToAuditEventView(String eventType)
    {
        if (!StringUtils.trimToEmpty(_wrapper.getDriver().getCurrentUrl()).contains("audit-showAuditLog.view"))
        {
            ShowAdminPage.beginAt(_wrapper).clickAuditLog();
        }

        if (!_wrapper.getSelectedOptionText(Locator.name("view")).equals(eventType))
        {
            _wrapper.doAndWaitForPageToLoad(() -> _wrapper.selectOptionByText(Locator.name("view"), eventType));
        }
        return new DataRegionTable("query", _wrapper);
    }

    /**
     * Get the audit logs from the LabKey server filtered to the given project.
     *
     * @param containerPath Path of the LK container to use for the select command.
     * @param auditEvent Name of the audit event to filter on. Example 'SamplesWorkflowAuditEvent'.
     * @param columnNames The name of the columns to return.
     * @param filters The filters to be applied
     * @param maxRows The maximum number of rows to return. If null, all rows for the provided filters will be returned.
     * @param containerFilter The container filter to be applied. If null, the default is ContainerFilter.Current.
     * @return A rowResponse with the query logs.
     * @throws IOException Can be thrown by the SelectRowsCommand.
     * @throws CommandException Can be thrown by the SelectRowsCommand.
     */
    public SelectRowsResponse getAuditLogsFromLKS(String containerPath, AuditEvent auditEvent, List<String> columnNames,
                                                        @Nullable List<Filter> filters, @Nullable Integer maxRows, @Nullable ContainerFilter containerFilter) throws IOException, CommandException
    {
        return getAuditLogsFromLKS(containerPath, _wrapper.getCurrentProject(), auditEvent, columnNames, filters, maxRows, containerFilter);
    }

    /**
     * @param projectName Name of the project to filter to. If null or empty, no project filter is applied (e.g. for
     *                     events logged against the root container, which don't belong to any project).
     */
    public SelectRowsResponse getAuditLogsFromLKS(String containerPath, @Nullable String projectName, AuditEvent auditEvent, List<String> columnNames,
                                                  @Nullable List<Filter> filters, @Nullable Integer maxRows, @Nullable ContainerFilter containerFilter) throws IOException, CommandException
    {
        SelectRowsCommand cmd = new SelectRowsCommand("auditLog", auditEvent.getName());
        cmd.setColumns(columnNames);
        if (StringUtils.isNotEmpty(projectName))
            cmd.addFilter("ProjectId/Name", projectName, Filter.Operator.EQUAL);
        if (filters != null)
            filters.forEach(cmd::addFilter);
        if (maxRows != null)
            cmd.setMaxRows(maxRows);
        if (containerFilter != null)
            cmd.setContainerFilter(containerFilter);
        return cmd.execute(_connectionSupplier.get(), containerPath);
    }

    public List<Map<String, Object>> getAuditLogsForTransactionId(String containerPath, AuditEvent auditEventName, List<String> columnNames,
                                                                  Integer transactionId, @Nullable ContainerFilter containerFilter) throws IOException, CommandException
    {
        return getAuditLogsForTransactionId(containerPath, auditEventName, columnNames, transactionId, null, containerFilter);
    }

    public List<Map<String, Object>> getAuditLogsForTransactionId(String containerPath, AuditEvent auditEventName, List<String> columnNames,
                                                         Integer transactionId, @Nullable List<Filter> eventFilters, @Nullable ContainerFilter containerFilter) throws IOException, CommandException
    {
        List<Filter> transactionFilter = new ArrayList<>();
        if (transactionId != null)
            transactionFilter.add(new Filter("TransactionId", transactionId));
        if (eventFilters != null && !eventFilters.isEmpty())
            transactionFilter.addAll(eventFilters);
        return getAuditLogsFromLKS(containerPath, auditEventName, columnNames, transactionFilter, null, containerFilter).getRows();
    }

    public List<Map<String, Object>> getAuditLogsForTransactionId(String containerPath,
                                                                  AuditEvent auditEventName,
                                                                  List<String> columnNames,
                                                                  String projectName,
                                                                  Integer transactionId,
                                                                  List<Filter> eventFilters,
                                                                  @Nullable ContainerFilter containerFilter) throws IOException, CommandException
    {
        List<Filter> transactionFilter = new ArrayList<>();
        if (transactionId != null)
            transactionFilter.add(new Filter("TransactionId", transactionId));
        if (eventFilters != null && !eventFilters.isEmpty())
            transactionFilter.addAll(eventFilters);
        return getAuditLogsFromLKS(containerPath, projectName, auditEventName, columnNames, transactionFilter, null, containerFilter).getRows();
    }

    public void checkAuditEventValuesForTransactionId(String containerPath, AuditEvent auditEventName, Integer transactionId, int rowCount, Map<String, Object> expectedValues) throws IOException, CommandException
    {
        checkAuditEventValuesForTransactionId(containerPath, auditEventName, transactionId, null, rowCount, expectedValues);
    }

    public void checkAuditEventValuesForTransactionId(String containerPath, AuditEvent auditEventName, Integer transactionId, List<Filter> eventFilters, int rowCount, Map<String, Object> expectedValues) throws IOException, CommandException
    {
        List<String> columnNames = expectedValues.keySet().stream().map(Object::toString).toList();
        List<Map<String, Object>> events = getAuditLogsForTransactionId(containerPath, auditEventName, columnNames, transactionId, eventFilters, ContainerFilter.CurrentAndSubfolders);
        assertEquals("Unexpected number of events for transactionId " + transactionId, rowCount, events.size());
        for (int i = 0; i < rowCount; i++)
        {
            for (String key : columnNames)
                assertEquals("Event " + i + " value for " + key + " not as expected", expectedValues.get(key), events.get(i).get(key));
        }
    }

    public void checkAuditEventValuesForTransactionId(String containerPath, AuditEvent auditEventName, Integer transactionId, List<Map<String, Object>> expectedValues) throws IOException, CommandException
    {
        List<String> columnNames = expectedValues.getFirst().keySet().stream().map(Object::toString).toList();
        checkAuditEventValuesForTransactionId(containerPath, auditEventName, columnNames, transactionId, expectedValues);
    }

    public void checkAuditEventValuesForTransactionId(String containerPath, AuditEvent auditEventName, List<String> columnNames, Integer transactionId, List<Map<String, Object>> expectedValues) throws IOException, CommandException
    {
        List<Map<String, Object>> events = getAuditLogsForTransactionId(containerPath, auditEventName, columnNames, transactionId, ContainerFilter.CurrentAndSubfolders);

        List<Map<String, Object>> unmatched = expectedValues.stream()
                .filter(expectedRow -> {
                    Set<String> keysOfInterest = expectedRow.keySet();
                    return events.stream().noneMatch(actualRow -> {
                        Map<String, Object> actualFiltered = actualRow.entrySet().stream()
                                .filter(e -> keysOfInterest.contains(e.getKey()))
                                .collect(HashMap::new,
                                        (m, e) -> m.put(e.getKey(), e.getValue()),
                                        HashMap::putAll);
                        return actualFiltered.equals(expectedRow);
                    });
                })
                .toList();

        assertTrue("Expected rows with no match in actual: " + unmatched, unmatched.isEmpty());
    }

    public Map<String, Object> getTransactionAuditLogDetails(Integer transactionAuditId)
    {
        SelectRowsCommand cmd = new SelectRowsCommand("auditLog", AuditEvent.TRANSACTION_AUDIT_EVENT.getName());
        cmd.setRequiredVersion(9.1);
        cmd.setColumns(List.of("TransactionDetails"));
        cmd.addFilter("RowId", transactionAuditId, Filter.Operator.EQUAL);
        cmd.setContainerFilter(ContainerFilter.AllFolders);

        Map<String, Object> event = executeSelectCommand(cmd).getFirst();
        String detailJSON = getLogColumnValue(event, "TransactionDetails");
        log("TransactionAuditEvent Details: " + detailJSON);
        if (detailJSON == null || detailJSON.isEmpty())
            return Collections.emptyMap();

        return new JSONObject(detailJSON).toMap();
    }

    public static String getExpectedAuditDataChange(String field, Object oldValue, Object newValue)
    {
        String dataChangeString = field + ": ";
        if (oldValue != null)
            dataChangeString += oldValue;
        if (newValue != null)
            dataChangeString +=  " > " + newValue;
        return dataChangeString;
    }

    public @NotNull Integer checkLastTransactionAuditLogDetails(String containerPath, Map<TransactionDetail, Object> expectedDetails)
    {
        Integer transactionAuditId = getLastTransactionId(containerPath);
        if (transactionAuditId == null)
            fail("No TransactionAuditEvent found in container: " + containerPath);
        checkTransactionAuditLogDetails(transactionAuditId, expectedDetails);
        return transactionAuditId;
    }

    public void checkTransactionAuditLogDetails(Integer transactionAuditId, Map<TransactionDetail, Object> expectedDetails)
    {
        Map<String, Object> actualDetails = getTransactionAuditLogDetails(transactionAuditId);
        assertEquals("Unexpected number of events for transactionId " + transactionAuditId, expectedDetails.size(), actualDetails.size());
        for (TransactionDetail key : expectedDetails.keySet())
        {
            assertTrue("Expected detail key not found: " + key, actualDetails.containsKey(key.name()));
            if (TransactionDetail.RequestSource.name().equals(key.name()))
            {
                String expectedValue = expectedDetails.get(key).toString();
                String actualValue = actualDetails.get(key.name()) != null ? actualDetails.get(key.name()).toString() : null;
                assertTrue("Detail value for key " + key + " does not contain \"" + expectedValue + "\"", actualValue != null && actualValue.contains(expectedValue));
            }
            else
                assertEquals("Detail value for key " + key + " not as expected", expectedDetails.get(key), actualDetails.get(key.name()));
        }
    }
    /**
     * Check the number of diffs in the audit event. This is a helper function to check the number of diffs in the
     * newRecordMap for an audit entry. If a transactionId is provided, it will check all rows for that
     * transactionId. If no transactionId is provided, it will check just the latest row.
     */
    public void checkTimelineAuditEventDiffCount(String containerPath, List<Integer> expectedDiffCounts) throws IOException, CommandException
    {
        checkAuditEventDiffCount(containerPath, getAuditEventNameFromURL(), expectedDiffCounts);
    }

    public void checkAuditEventDiffCount(String containerPath, AuditEvent auditEventName, List<Integer> expectedDiffCounts) throws IOException, CommandException
    {
        checkAuditEventDiffCount(containerPath, auditEventName, Collections.emptyList(), expectedDiffCounts);
    }

    public void checkAuditEventDiffCount(String containerPath, AuditEvent auditEventName, List<Filter> filters, List<Integer> expectedDiffCounts) throws IOException, CommandException
    {
        checkAuditEventDiffCount(containerPath, auditEventName, "NewRecordMap", filters, expectedDiffCounts);
    }

    public void checkAuditEventDiffCount(String containerPath, AuditEvent auditEventName, String eventDiffFieldName, List<Filter> filters, List<Integer> expectedDiffCounts) throws IOException, CommandException
    {
        Integer maxRows = filters == null || filters.isEmpty() ? expectedDiffCounts.size() : null;
        List<Map<String, Object>> events = getAuditLogsFromLKS(containerPath, auditEventName, List.of("InventoryUpdateType", eventDiffFieldName), filters, maxRows, ContainerFilter.CurrentAndSubfolders).getRows();
        assertEquals("Unexpected number of events", expectedDiffCounts.size(), events.size());
        for (int i = 0; i < expectedDiffCounts.size(); i++)
        {
            Map<String, Object> event = events.get(i);
            boolean isInventoryUpdateType = event.get("InventoryUpdateType") != null;
            int expectedDiffCount = isInventoryUpdateType ? 0 : expectedDiffCounts.get(i);
            String dataChangesStr = (String) event.get(eventDiffFieldName);
            Map<String, String> dataChanges = decodeValues(dataChangesStr);

            // filter out SampleStateLabel as that is not a change, it is added for display purposes
            dataChanges.remove("SampleStateLabel");
            // filter out RowId as that is not a change, it is added for display purposes
            dataChanges.remove("RowId");

            log("Audit record data changes diff count check (" + eventDiffFieldName + "): " + dataChangesStr);
            assertEquals("Audit record data changes did not include the expected number of diffs in " + eventDiffFieldName + ", expected " + expectedDiffCount + " but was " + dataChanges.size() + ": " + dataChangesStr,
                    expectedDiffCount, dataChanges.size());
        }
    }

    public void checkAuditLogDataChanges(AuditEvent auditEventName, int transactionId, List<String> changes)
    {
        SelectRowsCommand cmd = new SelectRowsCommand("auditLog", auditEventName.getName());
        cmd.setRequiredVersion(9.1);
        cmd.setColumns(List.of("oldvalues", "newvalues", "datachanges"));
        cmd.addFilter("transactionauditid", transactionId, Filter.Operator.EQUAL);
        cmd.setContainerFilter(ContainerFilter.AllFolders);

        Map<String, Object> event = executeSelectCommand(cmd).getFirst();

        String datachanges = getLogColumnDisplayValue(event, "datachanges").toLowerCase();

        log(datachanges);
        for (String change : changes)
            assertTrue("Expected change not found in audit log data changes: " + change, datachanges.contains(change.toLowerCase()));
    }

    public Integer getLastTransactionId(String containerPath, AuditEvent auditEventName)
    {
        return getLastTransactionId(containerPath, _wrapper.getCurrentProject(), auditEventName);
    }

    public Integer getLastTransactionId(String containerPath, @Nullable String projectName, AuditEvent auditEventName)
    {
        try
        {
            List<Map<String, Object>> events = getAuditLogsFromLKS(containerPath, projectName, auditEventName, List.of("TransactionId"), Collections.emptyList(), 1, ContainerFilter.CurrentAndSubfolders).getRows();
            return events.size() == 1 ? (Integer) events.getFirst().get("TransactionId") : null;
        }
        catch (Exception e)
        {
            throw new RuntimeException(e);
        }
    }

    public Integer getLastTransactionId(String containerPath)
    {
        try
        {
            List<Map<String, Object>> events = getAuditLogsFromLKS(containerPath, AuditEvent.TRANSACTION_AUDIT_EVENT, List.of("RowId"), Collections.emptyList(), 1, ContainerFilter.CurrentAndSubfolders).getRows();
            return events.size() == 1 ? (Integer) events.getFirst().get("RowId") : null;
        }
        catch (Exception e)
        {
            throw new RuntimeException(e);
        }
    }

    public Integer getLastEventId(String containerPath, AuditEvent auditEventName)
    {
        try
        {
            List<Map<String, Object>> events = getAuditLogsFromLKS(containerPath, auditEventName, List.of("RowId"), Collections.emptyList(), 1, ContainerFilter.CurrentAndSubfolders).getRows();
            return events.size() == 1 ? (Integer) events.getFirst().get("RowId") : null;
        }
        catch (Exception e)
        {
            throw new RuntimeException(e);
        }
    }

    /**
     * Perform an action and wait for it to record a new transaction audit event.
     * @return RowId of the new transaction audit event
     */
    public Integer doAndWaitForTransaction(Runnable action, String containerPath)
    {
        int prevTransactionId = Objects.requireNonNullElse(getLastTransactionId(containerPath), -1);
        action.run();
        return waitFor(() -> {
            Integer transactionId = getLastTransactionId(containerPath);
            return transactionId != null && transactionId > prevTransactionId ? transactionId : null;
        }, "No new transaction audit event was recorded", WAIT_FOR_JAVASCRIPT);
    }

    public Integer doAndWaitForTransaction(Runnable action, String containerPath, AuditEvent auditEventName)
    {
        int prevTransactionId;
        if (action != null)
        {
            prevTransactionId = Objects.requireNonNullElse(getLastTransactionId(containerPath, auditEventName), -1);
            action.run();
        }
        else
        {
            prevTransactionId = -1;
        }

        return waitFor(() -> {
            Integer transactionId = getLastTransactionId(containerPath, auditEventName);
            if (transactionId != null && transactionId > prevTransactionId)
                return transactionId;
            else
                return null;
        }, "Error waiting for next transactionId in " + auditEventName, WAIT_FOR_JAVASCRIPT);
    }

    public Integer checkAuditEventDiffCountForLastTransaction(String containerPath, AuditEvent auditEventName, int expectedDiffCount,
                                                              @Nullable Integer expectedEventCount) throws IOException, CommandException
    {
        return checkAuditEventDiffCountForLastTransaction(containerPath, auditEventName, Collections.emptyList(), expectedDiffCount, expectedEventCount);
    }

    /**
     * Check for the expected number of diffs in the audit event for the last transactionId.
     * If an expectedEventCount is also provided, it will check that the number of events for that transactionId matches the expectedEventCount.
     * @return transactionId
     */
    public Integer checkAuditEventDiffCountForLastTransaction(String containerPath, AuditEvent auditEventName, @Nullable List<Filter> eventFilters, int expectedDiffCount,
                                                                      @Nullable Integer expectedEventCount) throws IOException, CommandException
    {
        Integer transactionId = getLastTransactionId(containerPath, auditEventName);
        List<Filter> transactionFilter = new ArrayList<>();
        if (transactionId != null)
            transactionFilter.add(new Filter("TransactionId", transactionId));
        if (eventFilters != null && !eventFilters.isEmpty())
            transactionFilter.addAll(eventFilters);
        List<Map<String, Object>> events = getAuditLogsFromLKS(containerPath, auditEventName, List.of("Comment", "UserComment", "NewRecordMap"), transactionFilter, null, ContainerFilter.CurrentAndSubfolders).getRows();
        if (expectedEventCount != null)
        {
            if (expectedEventCount != events.size())
                log("Last audit event info: " + events.getFirst());
            assertEquals("Unexpected number of events for transactionId " + transactionId, expectedEventCount.intValue(), events.size());
        }
        List<Integer> expectedChangeCounts = Collections.nCopies(events.size(), expectedDiffCount);
        checkAuditEventDiffCount(containerPath, auditEventName, transactionFilter, expectedChangeCounts);
        return transactionId;
    }

    public AuditEvent getAuditEventNameFromURL()
    {
        if (isSamplesRoute())
            return AuditEvent.SAMPLE_TIMELINE_EVENT;
        else if (isDataClassRoute())
            return AuditEvent.SOURCES_AUDIT_EVENT;
        return null;
    }

    public boolean isSamplesRoute()
    {
        URL url = _wrapper.getURL();
        if (url != null)
            return url.toString().toLowerCase().contains("#/samples")
                    || url.toString().toLowerCase().contains("#/media/mixturebatches")
                    || url.toString().toLowerCase().contains("#/media/rawmaterials");
        return false;
    }

    public boolean isSourcesRoute()
    {
        return Objects.requireNonNull(_wrapper.getURL().toString()).contains("#/sources");
    }

    public boolean isDataClassRoute()
    {
        if (isSourcesRoute()) return true;

        URL url = _wrapper.getURL();
        if (url != null)
            return url.toString().toLowerCase().contains("#/registry")
                    || url.toString().toLowerCase().contains("#/media/ingredients")
                    || url.toString().toLowerCase().contains("#/media/mixtures");
        return false;
    }

    public interface ConnectionSupplier
    {
        Connection get() throws IOException;
    }

    public boolean validateDetailAuditLog(DetailedAuditEventRow expectedAuditDetail, DetailedAuditEventRow actualAuditDetail)
    {
        boolean pass = true;
        for (String prop : propertyAuditColumns)
        {
            String expectedValue = expectedAuditDetail.getColumn(prop);
            if (expectedValue != null)
            {
                String actualValue = actualAuditDetail.getColumn(prop);

                if (StringUtils.isEmpty(expectedValue) && actualValue == null)
                    continue;

                if (!expectedValue.equalsIgnoreCase(actualValue))
                {
                    pass = false;
                    log(prop + " is not as expected. Expected: " + expectedValue + ", Actual: " + actualValue);
                }
            }
        }
        return pass;
    }

    public boolean validateDomainPropertiesAuditLog(String domainName, Integer domainEventId, Map<String, DetailedAuditEventRow> expectedAuditDetails)
    {
        if (expectedAuditDetails == null)
            return true;
        Map<String, DetailedAuditEventRow> actualAuditDetails = getDomainPropertyEvents(domainName, domainEventId);
        boolean pass = true;
        if (expectedAuditDetails.size() != actualAuditDetails.size())
        {
            pass = false;
            log(String.format("Number of %s events not as expected. Expected %d, Actual %d.", AuditEvent.DOMAIN_PROPERTY_AUDIT_EVENT.getName(), expectedAuditDetails.size(), actualAuditDetails.size()));
        }

        for (String key : expectedAuditDetails.keySet())
        {
            DetailedAuditEventRow expectedAuditDetail = expectedAuditDetails.get(key);
            DetailedAuditEventRow actualAuditDetail = actualAuditDetails.get(key);
            if (actualAuditDetail == null)
            {
                pass = false;
                log(String.format("Field %s is missing %s", key, AuditEvent.DOMAIN_PROPERTY_AUDIT_EVENT.getName()));
            }
            else
                pass = pass && validateDetailAuditLog(expectedAuditDetail, actualAuditDetail);
        }

        return pass;
    }

    public boolean validateLastDomainAuditEvents(String domainName, String projectName, DetailedAuditEventRow expectedDomainEvent, Map<String, DetailedAuditEventRow> expectedDomainPropertyEvents)
    {
        DetailedAuditEventRow latestDomainEvent = getLastDomainEvent(projectName, domainName);
        if (latestDomainEvent == null)
        {
            log(String.format("No DomainAuditEvent found for domain '%s' in project '%s'.", domainName, projectName));
            return false;
        }

        boolean pass = validateDetailAuditLog(expectedDomainEvent, latestDomainEvent);
        return pass && validateDomainPropertiesAuditLog(domainName, latestDomainEvent.rowId, expectedDomainPropertyEvents);
    }

    public List<Integer> getDomainEventIds(String projectName, String domainName, @Nullable Collection<Integer> ignoreIds)
    {
        List<DetailedAuditEventRow> domainAuditEventAllRows = getDomainAuditEventLog(projectName, domainName, ignoreIds, null);

        List<Integer> domainEventIds = new ArrayList<>();
        domainAuditEventAllRows.forEach((event)->domainEventIds.add(event.rowId));

        log("Number of 'Domain Event' log entries for '" + domainName + "': " + domainEventIds.size());

        return domainEventIds;
    }

    public @Nullable DetailedAuditEventRow getLastDomainEvent(String projectName, String domainName)
    {
        List<DetailedAuditEventRow> eventLog = getDomainAuditEventLog(projectName, domainName, null, 1);
        if (eventLog.isEmpty())
            return null;
        return eventLog.getFirst();
    }

    public @Nullable Integer getLastDomainEventId(String projectName, String domainName)
    {
        DetailedAuditEventRow event = getLastDomainEvent(projectName, domainName);
        if (event == null)
            return null;
        return event.rowId;
    }

    public static List<String> propertyAuditColumns = List.of("type", "comment", "usercomment", "oldvalues", "newvalues", "datachanges");
    public record DetailedAuditEventRow(Integer rowId, String keyValue, String type, String comment, String userComment, String oldValues, String newValues, String dataChanges)
    {
        public String getColumn(String columnName)
        {
            String columnname = columnName.toLowerCase();
            return switch (columnname)
            {
                case "keyvalue" -> keyValue;
                case "rowid" -> rowId + "";
                case "type" -> type;
                case "comment" -> comment;
                case "usercomment" -> userComment;
                case "oldvalues" -> oldValues;
                case "newvalues" -> newValues;
                case "datachanges" -> dataChanges;
                default -> null;
            };
        }

        public String getLogString()
        {
            return "Comment: " + comment + "\nOldValue:" + oldValues + "\nNewValue:" + newValues;
        }
    }

    public static Map<String, String> decodeValues(String recordMapString)
    {
        if (recordMapString == null || recordMapString.isEmpty())
            return Collections.emptyMap();

        Map<String, String> recordMap = new CaseInsensitiveHashMap<>();
        for (String part : recordMapString.split("&"))
        {
            String[] keyValue = part.split("=");
            String key = EscapeUtil.decode(keyValue[0]);
            assertFalse(String.format("Audit record map already contains key for %s", key), recordMap.containsKey(key));

            recordMap.put(key, keyValue.length > 1 ? EscapeUtil.decode(keyValue[1]) : null);
        }

        return recordMap;
    }

    /**
     * URL-encode fields and values for {@link DetailedAuditEventRow#newValues} or {@link DetailedAuditEventRow#oldValues}
     * @param pairs alternating field names and their associated values
     * @return URL-encoded String for use in DetailedAuditEventRow
     */
    public static String encodeValues(String... pairs)
    {
        if (pairs.length % 2 != 0)
        {
            throw new IllegalArgumentException("pairs length must be even");
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pairs.length; i = i + 2)
        {
            if (!sb.isEmpty())
                sb.append("&");
            sb.append(encodeValue(pairs[i])).append("=").append(encodeValue(pairs[i + 1]));
        }
        return sb.toString();
    }

    /**
     * Perform selective URL encoding for use {@link DetailedAuditEventRow#newValues} or
     * {@link DetailedAuditEventRow#oldValues}
     * @param value raw key or value
     * @return Partially URL-encoded value
     */
    private static String encodeValue(String value)
    {
        return EscapeUtil.encode(value)
            // Parentheses aren't encoded
            .replace("%28", "(")
            .replace("%29", ")");
    }

    public static String formatDataChange(String name, String oldValue, String newValue)
    {
        return name + ": " + oldValue + " > " + newValue;
    }

    public @NotNull Map<String, DetailedAuditEventRow> getDomainPropertyEvents(String domainName, Integer domainEventId)
    {
        if (domainEventId == null)
            return Collections.emptyMap();

        List<Map<String, Object>> allRows = getDomainPropertyEventLog(domainName, Collections.singletonList(domainEventId));
        Map<String, DetailedAuditEventRow> domainPropEventComments = new HashMap<>();
        allRows.forEach((event)->{
            Integer rowId = getLogColumnIntValue(event, "RowId");
            String propertyName = getLogColumnValue(event, "PropertyName");
            String action = getLogColumnValue(event, "Action");
            String comment = getLogColumnValue(event, "Comment");
            String userComment = getLogColumnValue(event, "UserComment");
            String oldValue = getLogColumnValue(event, "oldValues");
            String newValue = getLogColumnValue(event, "newValues");
            String dataChanges = getLogColumnDisplayValue(event, "dataChanges");
            domainPropEventComments.put(propertyName, new DetailedAuditEventRow(rowId, propertyName, action, comment, userComment, oldValue, newValue, dataChanges));
        });

        return domainPropEventComments;
    }

    public Map<String, DetailedAuditEventRow> getLastDomainPropertyEvents(String projectName, String domainName)
    {
        Integer lastDomainEventId = getLastDomainEventId(projectName, domainName);
        return getDomainPropertyEvents(domainName, lastDomainEventId);
    }

    public List<String> getLastDomainPropertyValues(String projectName, String domainName, String columnName)
    {
        return getLastDomainPropertyEvents(projectName, domainName).values().stream().map(values -> values.getColumn(columnName)).toList();
    }

    public List<String> getDomainEventComments(String projectName, String domainName, @Nullable Collection<Integer> ignoreIds)
    {
        return getDomainAuditEventLog(projectName, domainName, ignoreIds, null).stream().map(event -> event.comment).toList();
    }

    public Set<Integer> getDomainEventIdsFromPropertyEvents(List<Map<String, Object>> domainPropertyEventRows)
    {
        Set<Integer> domainEventIds = new HashSet<>();

        for (Map<String, Object> row : domainPropertyEventRows)
        {
            domainEventIds.add(getLogColumnIntValue(row, "domaineventid"));
        }

        return domainEventIds;
    }

    private List<DetailedAuditEventRow> getDomainAuditEventLog(String projectName, String domainName, @Nullable Collection<Integer> ignoreIds, @Nullable Integer maxRows)
    {
        log("Get a list of the Domain Events for project '" + projectName + "'. ");
        domainName = domainName.trim();

        SelectRowsCommand cmd = new SelectRowsCommand("auditLog", AuditEvent.DOMAIN_AUDIT_EVENT.getName());
        cmd.setRequiredVersion(9.1);
        cmd.setColumns(List.of("rowid", "domainuri", "domainname", "comment", "usercomment", "oldvalues", "newvalues", "datachanges"));
        cmd.addFilter("projectid/DisplayName", projectName, Filter.Operator.EQUAL);
        cmd.addFilter("domainname", domainName, Filter.Operator.EQUAL);
        if (null != ignoreIds)
        {
            String rowIds = StringUtils.join(ignoreIds, ";");
            cmd.addFilter("rowId", rowIds, Filter.Operator.NOT_IN);
        }
        cmd.setContainerFilter(ContainerFilter.AllFolders);
        cmd.setSorts(List.of(new Sort("RowId", Sort.Direction.DESCENDING)));

        if (maxRows != null)
            cmd.setMaxRows(maxRows);

        List<Map<String, Object>> domainAuditEventAllRows = executeSelectCommand(cmd);
        log(String.format("Number of Domain Event log entries for domain '%s' in '%s': %d", domainName, projectName, domainAuditEventAllRows.size()));

        List<DetailedAuditEventRow> domainAuditEventRows = new ArrayList<>();

        for (Map<String, Object> row : domainAuditEventAllRows)
        {
            String eventDomainName = getLogColumnValue(row, "domainname");
            Integer rowId = getLogColumnIntValue(row, "rowid");
            String comment = getLogColumnValue(row, "comment");
            String userComment = getLogColumnValue(row, "usercomment");
            String oldValue = getLogColumnValue(row, "oldvalues");
            String newValue = getLogColumnValue(row, "newvalues");
            String dataChanges = getLogColumnDisplayValue(row, "dataChanges");
            domainAuditEventRows.add(new DetailedAuditEventRow(rowId, eventDomainName, null, comment, userComment, oldValue, newValue, dataChanges));
        }

        return domainAuditEventRows;
    }

    private List<Map<String, Object>> getDomainPropertyEventLog(String domainName, @Nullable List<Integer> eventIds)
    {
        SelectRowsCommand cmd = new SelectRowsCommand("auditLog", AuditEvent.DOMAIN_PROPERTY_AUDIT_EVENT.getName());
        cmd.setRequiredVersion(9.1);
        cmd.setColumns(List.of("Created", "CreatedBy", "ImpersonatedBy", "propertyname", "action", "domainname", "domaineventid", "Comment", "UserComment", "oldvalues", "newvalues", "datachanges"));
        cmd.setContainerFilter(ContainerFilter.AllFolders);
        cmd.addFilter("domainname", domainName, Filter.Operator.EQUAL);

        if (null != eventIds)
        {
            String rowIds = StringUtils.join(eventIds, ";");
            cmd.addFilter("domaineventid/rowid", rowIds, Filter.Operator.IN);
        }

        return executeSelectCommand(cmd);
    }

    private List<Map<String, Object>> executeSelectCommand(SelectRowsCommand cmd)
    {
        try
        {
            SelectRowsResponse response = cmd.execute(_connectionSupplier.get(), "/");
            log("Number of rows: " + response.getRowCount());
            return response.getRows();
        }
        catch (IOException | CommandException ex)
        {
            // Just fail here, don't toss the exception up the stack.
            fail("There was a command exception when getting the log: " + ex);
        }

        return Collections.emptyList();
    }

    private String getLogColumnValue(Map<String, Object> rowEntry, String columnName, String valueType)
    {
        try
        {
            Map<String, Object> val = ((Map<String, Object>) rowEntry.get(columnName));
            if (val == null)
                return null;
            Object value = val.get(valueType);
            if (value == null)
                return null;
            return value.toString();
        }
        catch (JSONException je)
        {
            // Just fail here, don't toss the exception up the stack.
            throw new IllegalArgumentException(je);
        }
    }

    private String getLogColumnValue(Map<String, Object> rowEntry, String columnName)
    {
        return getLogColumnValue(rowEntry, columnName, "value");
    }

    private String getLogColumnDisplayValue(Map<String, Object> rowEntry, String columnName)
    {
        return getLogColumnValue(rowEntry, columnName, "displayValue");
    }

    private Integer getLogColumnIntValue(Map<String, Object> rowEntry, String columnName)
    {
        try
        {
            String strVal = getLogColumnValue(rowEntry, columnName);
            if (strVal == null)
                return null;
            return parseInt(strVal);
        }
        catch (JSONException je)
        {
            // Just fail here, don't toss the exception up the stack.
            throw new IllegalArgumentException(je);
        }
    }

    // returns the expected audit-log serialization format for multi-choice values
    public String joinMultiChoiceForAudit(String... sorted)
    {
        return Arrays.stream(sorted).map(CSVFormat.DEFAULT::format).collect(Collectors.joining(", "));
    }

}
