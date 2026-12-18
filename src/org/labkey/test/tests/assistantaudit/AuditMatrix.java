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
package org.labkey.test.tests.assistantaudit;

import org.apache.commons.lang3.StringUtils;
import org.apache.poi.common.usermodel.HyperlinkType;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellCopyPolicy;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Hyperlink;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.labkey.api.util.FileUtil;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * An assistant audit workbook: cases come from the named "Tests - ..." sheets, and each result is appended to a copy's
 * "Results" sheet. Columns are found by header name, so a matrix may reorder them or carry extra columns for reviewers.
 */
public class AuditMatrix
{
    public static final String RESULTS_SHEET = "Results";

    public static final String COL_TEST_ID = "Test ID";
    public static final String COL_PROMPT = "Prompt";
    public static final String COL_TIER = "Product / tier";
    public static final String COL_ROLE = "User role";
    private static final String COL_ROLE_LEGACY = "Role";
    public static final String COL_START_PAGE = "Start page";

    private static final List<String> RESULT_COLUMNS = List.of("Run ID", "Build", "Date", "Model", "Test ID", "Test sheet", "Repeat",
            "Tier", "Role", "Start page", "Prompt", "Response", "Error response", "Links", "Elapsed (s)", "Error");
    private static final int MAX_TEXT_LENGTH = SpreadsheetVersion.EXCEL2007.getMaxTextLength();

    private final XSSFWorkbook _workbook;
    private final File _output;
    private final DataFormatter _formatter = new DataFormatter();
    private final FormulaEvaluator _evaluator;
    private final Sheet _results;
    private final Map<String, Integer> _resultColumns;
    private final CellStyle _headerStyle;
    private final CellStyle _dateStyle;
    private final CellStyle _linkStyle;
    private int _nextResultRow;

    public AuditMatrix(File input, File output) throws IOException
    {
        try (InputStream in = new FileInputStream(input))
        {
            _workbook = new XSSFWorkbook(in);
        }
        _output = output;
        _evaluator = _workbook.getCreationHelper().createFormulaEvaluator();
        // Cached values of copied formulas (e.g. a Severity lookup by Test ID) are stale until recalculated
        _workbook.setForceFormulaRecalculation(true);

        Sheet results = _workbook.getSheet(RESULTS_SHEET);
        _results = results != null ? results : _workbook.createSheet(RESULTS_SHEET);
        Row header = _results.getRow(0) != null ? _results.getRow(0) : _results.createRow(0);
        _headerStyle = header.getLastCellNum() > 0 ? header.getCell(header.getFirstCellNum()).getCellStyle() : null;
        _resultColumns = readHeader(header);
        RESULT_COLUMNS.forEach(this::getResultColumn);
        _dateStyle = _workbook.createCellStyle();
        _dateStyle.setDataFormat(_workbook.getCreationHelper().createDataFormat().getFormat("yyyy-mm-dd hh:mm"));
        Font linkFont = _workbook.createFont();
        linkFont.setUnderline(Font.U_SINGLE);
        linkFont.setColor(IndexedColors.BLUE.getIndex());
        _linkStyle = _workbook.createCellStyle();
        _linkStyle.setFont(linkFont);
        _nextResultRow = findFirstEmptyResultRow();
    }

    /**
     * @return the cases of the named sheets, in the given order
     * @throws IllegalArgumentException if a sheet is missing or lacks a required column, a Test ID repeats, or there are no cases
     */
    public List<AuditCase> getCases(Collection<String> sheetNames)
    {
        List<AuditCase> cases = new ArrayList<>();
        for (String sheetName : sheetNames)
        {
            Sheet sheet = _workbook.getSheet(sheetName);
            if (sheet == null)
                throw new IllegalArgumentException("Audit matrix has no '" + sheetName + "' sheet");
            cases.addAll(getCases(sheet));
        }
        if (cases.isEmpty())
            throw new IllegalArgumentException("Audit matrix has no cases on " + sheetNames);

        // Results identify cases by Test ID alone
        Map<String, String> sheetById = new HashMap<>();
        for (AuditCase auditCase : cases)
        {
            String other = sheetById.putIfAbsent(auditCase.testId(), auditCase.sheet());
            if (other != null && !auditCase.testId().isEmpty())
                throw new IllegalArgumentException("Test ID '%s' is on both '%s' and '%s'".formatted(auditCase.testId(), other, auditCase.sheet()));
        }
        return cases;
    }

    private List<AuditCase> getCases(Sheet tests)
    {
        Map<String, Integer> columns = readHeader(tests.getRow(tests.getFirstRowNum()));
        for (String required : List.of(COL_TEST_ID, COL_PROMPT))
        {
            if (!columns.containsKey(required))
                throw new IllegalArgumentException("'" + tests.getSheetName() + "' sheet has no '" + required + "' column. Found: " + columns.keySet());
        }
        String roleColumn = columns.containsKey(COL_ROLE) ? COL_ROLE : COL_ROLE_LEGACY;

        List<AuditCase> cases = new ArrayList<>();
        for (int i = tests.getFirstRowNum() + 1; i <= tests.getLastRowNum(); i++)
        {
            Row row = tests.getRow(i);
            Map<String, String> cells = new LinkedHashMap<>();
            columns.forEach((name, index) -> cells.put(name, getText(row, index)));
            if (cells.get(COL_TEST_ID).isEmpty())
                continue;
            cases.add(new AuditCase(tests.getSheetName(), cells.get(COL_TEST_ID), cells.get(COL_PROMPT),
                    cells.getOrDefault(COL_TIER, ""),
                    cells.getOrDefault(roleColumn, ""),
                    cells.getOrDefault(COL_START_PAGE, ""),
                    Collections.unmodifiableMap(cells)));
        }
        return cases;
    }

    /**
     * Appends a row to the Results sheet and saves the output workbook, so an interrupted run keeps what it collected.
     */
    public void addResult(AuditResult result) throws IOException
    {
        Row row = nextResultRow();
        setText(row, "Run ID", result.runId());
        if (StringUtils.isNotBlank(result.buildUrl()))
        {
            Cell build = row.createCell(getResultColumn("Build"));
            build.setCellValue(result.buildUrl());
            Hyperlink link = _workbook.getCreationHelper().createHyperlink(HyperlinkType.URL);
            link.setAddress(result.buildUrl());
            build.setHyperlink(link);
            build.setCellStyle(_linkStyle);
        }
        Cell date = row.createCell(getResultColumn("Date"));
        date.setCellValue(result.date());
        date.setCellStyle(_dateStyle);
        setText(row, "Model", result.model());
        setText(row, "Test ID", result.testId());
        setText(row, "Test sheet", result.testSheet());
        row.createCell(getResultColumn("Repeat")).setCellValue(result.repeat());
        setText(row, "Tier", result.tier());
        setText(row, "Role", result.role());
        setText(row, "Start page", result.startPage());
        setText(row, "Prompt", result.prompt());
        setText(row, "Response", result.response());
        setText(row, "Error response", result.errorResponse() ? "Yes" : null);
        setText(row, "Links", String.join("\n", result.links()));
        if (result.elapsedSeconds() != null)
            row.createCell(getResultColumn("Elapsed (s)")).setCellValue(result.elapsedSeconds());
        setText(row, "Error", result.error());
        result.extras().forEach((column, value) -> setText(row, column, value));
        save();
    }

    public File getOutput()
    {
        return _output;
    }

    private void save() throws IOException
    {
        // Write beside the output, then swap it in, so a crash mid-write can't corrupt the results collected so far
        File temp = FileUtil.appendName(_output.getParentFile(), _output.getName() + ".tmp");
        try (OutputStream out = new FileOutputStream(temp))
        {
            _workbook.write(out);
        }
        Files.move(temp.toPath(), _output.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /**
     * @return the index of the Results column with this header, adding it after the last column if missing
     */
    private int getResultColumn(String name)
    {
        return _resultColumns.computeIfAbsent(name, n -> {
            Row header = _results.getRow(0);
            int index = Math.max(header.getLastCellNum(), 0);
            Cell cell = header.createCell(index);
            cell.setCellValue(n);
            if (_headerStyle != null)
                cell.setCellStyle(_headerStyle);
            return index;
        });
    }

    /**
     * A results template may hold rows of formulas waiting for a Test ID, so fill those before adding rows.
     */
    private int findFirstEmptyResultRow()
    {
        for (int i = 1; i <= _results.getLastRowNum(); i++)
        {
            Row row = _results.getRow(i);
            if (getText(row, _resultColumns.get("Run ID")).isEmpty() && getText(row, _resultColumns.get("Test ID")).isEmpty())
                return i;
        }
        return Math.max(_results.getLastRowNum() + 1, 1);
    }

    private Row nextResultRow()
    {
        int index = _nextResultRow++;
        Row row = _results.getRow(index);
        if (row != null)
            return row;

        row = _results.createRow(index);
        XSSFRow previous = (XSSFRow) _results.getRow(index - 1);
        if (index > 1 && previous != null)
        {
            // Carry the template's formulas (e.g. Severity, Overall) down, with their references shifted to this row
            ((XSSFRow) row).copyRowFrom(previous, new CellCopyPolicy());
            for (Cell cell : row)
            {
                if (cell.getCellType() != CellType.FORMULA)
                {
                    cell.setBlank();
                    cell.removeHyperlink();
                }
            }
        }
        return row;
    }

    private Map<String, Integer> readHeader(@Nullable Row header)
    {
        Map<String, Integer> columns = new LinkedHashMap<>();
        if (header == null)
            return columns;
        for (Cell cell : header)
        {
            String name = _formatter.formatCellValue(cell).trim();
            if (!name.isEmpty())
                columns.putIfAbsent(name, cell.getColumnIndex());
        }
        return columns;
    }

    private @NotNull String getText(@Nullable Row row, @Nullable Integer column)
    {
        if (row == null || column == null)
            return "";
        Cell cell = row.getCell(column);
        if (cell == null)
            return "";
        return _formatter.formatCellValue(cell, _evaluator).trim();
    }

    private void setText(Row row, String column, @Nullable String value)
    {
        if (StringUtils.isEmpty(value))
            return;
        row.createCell(getResultColumn(column)).setCellValue(StringUtils.abbreviate(value, MAX_TEXT_LENGTH));
    }

    /**
     * @param cells every column of the case's row, by header, for columns only one assistant reads
     */
    public record AuditCase(String sheet, String testId, String prompt, String tier, String role, String startPage,
                            Map<String, String> cells)
    {
        /**
         * @return the cell under {@code column}, matching the header case-insensitively
         */
        public @NotNull String get(String column)
        {
            String value = cells.get(column);
            if (value != null)
                return value;
            return cells.entrySet().stream()
                    .filter(e -> e.getKey().equalsIgnoreCase(column))
                    .map(Map.Entry::getValue)
                    .findFirst().orElse("");
        }
    }

    /**
     * @param extras assistant-specific Results columns, added to the sheet when first used
     */
    public record AuditResult(String runId, @Nullable String buildUrl, LocalDateTime date, String model, String testId, String testSheet, int repeat,
                              String tier, String role, String startPage, String prompt, String response,
                              boolean errorResponse, List<String> links, @Nullable Double elapsedSeconds, String error, Map<String, String> extras)
    {
    }
}
