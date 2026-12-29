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
import org.apache.commons.lang3.Strings;
import org.apache.poi.common.usermodel.HyperlinkType;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Hyperlink;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.WorkbookUtil;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An assistant audit matrix: one TSV per tab, as Google Sheets exports them. Cases come from the "Tests - ..." tabs, and
 * each result is appended to an output workbook's "Results - ..." sheet for the case's tab, whose header comes from the
 * "Results" tab. The workbook also gets a copy of each Tests tab. Columns are found by header name, so a matrix may reorder them or carry extra columns for reviewers.
 */
public class AuditMatrix
{
    public static final String RESULTS_SHEET = "Results";
    private static final String TESTS_PREFIX = "Tests";
    // Google Sheets names an exported tab "<spreadsheet> - <tab>.tsv"
    private static final Pattern TAB_FILE = Pattern.compile("(?:.* - )?((?:" + TESTS_PREFIX + "|" + RESULTS_SHEET + ")(?: - .+)?)\\.tsv");

    public static final String COL_TEST_ID = "Test ID";
    public static final String COL_PROMPT = "Prompt";
    public static final String COL_TIER = "Product / tier";
    public static final String COL_ROLE = "User role";
    private static final String COL_ROLE_LEGACY = "Role";
    public static final String COL_START_PAGE = "Start page";

    private static final List<String> RESULT_COLUMNS = List.of("Run ID", "Build", "Date", "Model", "Test ID",
            "Test sheet", "Repeat", "Tier", "Role", "Start page", "Prompt", "Response", "Error response", "Links",
            "Elapsed (s)", "Error");
    private static final int MAX_TEXT_LENGTH = SpreadsheetVersion.EXCEL2007.getMaxTextLength();

    private final Map<String, List<List<String>>> _tabs = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final List<String> _resultsHeader;
    private final XSSFWorkbook _workbook;
    private final File _output;
    private final DataFormatter _formatter = new DataFormatter();
    private final Map<String, ResultsSheet> _results = new HashMap<>();
    private final CellStyle _headerStyle;
    private final CellStyle _dateStyle;
    private final CellStyle _linkStyle;

    /**
     * @param matrixDir the directory holding the matrix's TSVs
     * @param output the results workbook, which is added to if it exists, e.g. by an earlier test in the run
     */
    public AuditMatrix(File matrixDir, File output) throws IOException
    {
        File[] files = matrixDir.listFiles();
        if (files == null)
            throw new IllegalArgumentException("Audit matrix directory not found: " + matrixDir);
        for (File file : files)
        {
            Matcher matcher = TAB_FILE.matcher(file.getName());
            if (matcher.matches() && _tabs.put(matcher.group(1), readTsv(file)) != null)
                throw new IllegalArgumentException("Audit matrix has more than one '" + matcher.group(1) + "' tab in " + matrixDir);
        }
        List<List<String>> template = _tabs.remove(RESULTS_SHEET);
        _resultsHeader = template == null || template.isEmpty() ? List.of() : template.getFirst();

        _output = output;
        if (output.exists())
        {
            try (InputStream in = new FileInputStream(output))
            {
                _workbook = new XSSFWorkbook(in);
            }
        }
        else
        {
            _workbook = new XSSFWorkbook();
        }

        Font headerFont = _workbook.createFont();
        headerFont.setBold(true);
        _headerStyle = _workbook.createCellStyle();
        _headerStyle.setFont(headerFont);
        _dateStyle = _workbook.createCellStyle();
        _dateStyle.setDataFormat(_workbook.getCreationHelper().createDataFormat().getFormat("yyyy-mm-dd hh:mm"));
        Font linkFont = _workbook.createFont();
        linkFont.setUnderline(Font.U_SINGLE);
        linkFont.setColor(IndexedColors.BLUE.getIndex());
        _linkStyle = _workbook.createCellStyle();
        _linkStyle.setFont(linkFont);

        // Reviewers grade against the Tests tabs' expectations, so the results workbook carries a copy of them
        _tabs.forEach(this::addTestsSheet);
    }

    private void addTestsSheet(String name, List<List<String>> rows)
    {
        if (_workbook.getSheet(WorkbookUtil.createSafeSheetName(name)) != null)
            return;
        Sheet sheet = _workbook.createSheet(WorkbookUtil.createSafeSheetName(name));
        for (int r = 0; r < rows.size(); r++)
        {
            Row row = sheet.createRow(r);
            List<String> cells = rows.get(r);
            for (int c = 0; c < cells.size(); c++)
            {
                if (r == 0)
                    setHeader(row, cells.get(c));
                else if (!cells.get(c).isEmpty())
                    row.createCell(c).setCellValue(cells.get(c));
            }
        }
        sheet.createFreezePane(0, 1);
    }

    /**
     * @return "Results - Apps" for "Tests - Apps"
     */
    static String getResultsSheetName(String testSheet)
    {
        String suffix = StringUtils.stripStart(testSheet.substring(TESTS_PREFIX.length()), " -");
        return WorkbookUtil.createSafeSheetName(suffix.isEmpty() ? RESULTS_SHEET : RESULTS_SHEET + " - " + suffix);
    }

    /**
     * Google Sheets exports a cell as is, without quoting, so a cell can't hold a tab or a line break.
     */
    private static List<List<String>> readTsv(File file) throws IOException
    {
        List<String> lines = Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
        List<List<String>> rows = new ArrayList<>();
        int width = -1;
        for (int i = 0; i < lines.size(); i++)
        {
            String line = i == 0 ? Strings.CS.removeStart(lines.get(i), "\uFEFF") : lines.get(i);
            if (line.isBlank())
                continue;
            List<String> cells = Arrays.stream(line.split("\t", -1)).map(String::trim).toList();
            if (width < 0)
                width = cells.size();
            else if (cells.size() > width)
                throw new IllegalArgumentException("%s line %d has %d cells but its header has %d. A cell may hold a tab."
                        .formatted(file.getName(), i + 1, cells.size(), width));
            rows.add(cells);
        }
        return rows;
    }

    /**
     * @return the cases of the named tabs, in the given order
     * @throws IllegalArgumentException if a tab is missing or lacks a required column, a Test ID repeats, or there are no cases
     */
    public List<AuditCase> getCases(Collection<String> sheetNames)
    {
        List<AuditCase> cases = new ArrayList<>();
        for (String sheetName : sheetNames)
        {
            List<List<String>> rows = _tabs.get(sheetName);
            if (rows == null)
                throw new IllegalArgumentException("Audit matrix has no '" + sheetName + "' tab. Found: " + _tabs.keySet());
            cases.addAll(getCases(sheetName, rows));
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

    private static List<AuditCase> getCases(String sheetName, List<List<String>> rows)
    {
        Map<String, Integer> columns = new LinkedHashMap<>();
        if (!rows.isEmpty())
        {
            List<String> header = rows.getFirst();
            for (int i = 0; i < header.size(); i++)
            {
                if (!header.get(i).isEmpty())
                    columns.putIfAbsent(header.get(i), i);
            }
        }
        for (String required : List.of(COL_TEST_ID, COL_PROMPT))
        {
            if (!columns.containsKey(required))
                throw new IllegalArgumentException("'" + sheetName + "' tab has no '" + required + "' column. Found: " + columns.keySet());
        }
        String roleColumn = columns.containsKey(COL_ROLE) ? COL_ROLE : COL_ROLE_LEGACY;

        List<AuditCase> cases = new ArrayList<>();
        for (List<String> row : rows.subList(1, rows.size()))
        {
            Map<String, String> cells = new LinkedHashMap<>();
            columns.forEach((name, index) -> cells.put(name, index < row.size() ? row.get(index) : ""));
            if (cells.get(COL_TEST_ID).isEmpty())
                continue;
            cases.add(new AuditCase(sheetName, cells.get(COL_TEST_ID), cells.get(COL_PROMPT),
                    cells.getOrDefault(COL_TIER, ""),
                    cells.getOrDefault(roleColumn, ""),
                    cells.getOrDefault(COL_START_PAGE, ""),
                    Collections.unmodifiableMap(cells)));
        }
        return cases;
    }

    /**
     * Appends a row to the case's Results sheet and saves the output workbook, so an interrupted run keeps what it
     * collected. A Results column named like one of the case's columns (e.g. Severity) gets the case's value.
     */
    public void addResult(AuditCase auditCase, AuditResult result) throws IOException
    {
        ResultsSheet results = _results.computeIfAbsent(auditCase.sheet(), this::getOrCreateResultsSheet);
        Row row = results.nextRow();
        results.setText(row, "Run ID", result.runId());
        if (StringUtils.isNotBlank(result.buildUrl()))
        {
            Cell build = row.createCell(results.getColumn("Build"));
            build.setCellValue(result.buildUrl());
            Hyperlink link = _workbook.getCreationHelper().createHyperlink(HyperlinkType.URL);
            link.setAddress(result.buildUrl());
            build.setHyperlink(link);
            build.setCellStyle(_linkStyle);
        }
        Cell date = row.createCell(results.getColumn("Date"));
        date.setCellValue(result.date());
        date.setCellStyle(_dateStyle);
        results.setText(row, "Model", result.model());
        results.setText(row, "Test ID", result.testId());
        results.setText(row, "Test sheet", result.testSheet());
        row.createCell(results.getColumn("Repeat")).setCellValue(result.repeat());
        results.setText(row, "Tier", result.tier());
        results.setText(row, "Role", result.role());
        results.setText(row, "Start page", result.startPage());
        results.setText(row, "Prompt", result.prompt());
        results.setText(row, "Response", result.response());
        results.setText(row, "Error response", result.errorResponse() ? "Yes" : null);
        results.setText(row, "Links", String.join("\n", result.links()));
        if (result.elapsedSeconds() != null)
            row.createCell(results.getColumn("Elapsed (s)")).setCellValue(result.elapsedSeconds());
        results.setText(row, "Error", result.error());
        result.extras().forEach((column, value) -> results.setText(row, column, value));
        results.copyCaseColumns(row, auditCase, result.extras().keySet());
        save();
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

    private ResultsSheet getOrCreateResultsSheet(String testSheet)
    {
        String name = getResultsSheetName(testSheet);
        Sheet sheet = _workbook.getSheet(name);
        if (sheet == null)
        {
            sheet = _workbook.createSheet(name);
            Row header = sheet.createRow(0);
            for (String column : _resultsHeader)
            {
                if (!column.isEmpty())
                    setHeader(header, column);
            }
            sheet.createFreezePane(0, 1);
            _workbook.setSheetOrder(name, _workbook.getSheetIndex(WorkbookUtil.createSafeSheetName(testSheet)) + 1);
        }
        return new ResultsSheet(sheet);
    }

    private void setHeader(Row header, String name)
    {
        Cell cell = header.createCell(Math.max(header.getLastCellNum(), 0));
        cell.setCellValue(name);
        cell.setCellStyle(_headerStyle);
    }

    /**
     * A Results sheet and where its next row goes.
     */
    private class ResultsSheet
    {
        private final Sheet _sheet;
        private final Map<String, Integer> _columns = new LinkedHashMap<>();
        private int _nextRow;

        private ResultsSheet(Sheet sheet)
        {
            _sheet = sheet;
            for (Cell cell : sheet.getRow(0))
            {
                String name = _formatter.formatCellValue(cell).trim();
                if (!name.isEmpty())
                    _columns.putIfAbsent(name, cell.getColumnIndex());
            }
            RESULT_COLUMNS.forEach(this::getColumn);
            _nextRow = sheet.getLastRowNum() + 1;
        }

        /**
         * @return the index of the column with this header, adding it after the last column if missing
         */
        private int getColumn(String name)
        {
            return _columns.computeIfAbsent(name, n -> {
                Row header = _sheet.getRow(0);
                setHeader(header, n);
                return header.getLastCellNum() - 1;
            });
        }

        private Row nextRow()
        {
            return _sheet.createRow(_nextRow++);
        }

        private void setText(Row row, String column, @Nullable String value)
        {
            if (StringUtils.isEmpty(value))
                return;
            row.createCell(getColumn(column)).setCellValue(StringUtils.abbreviate(value, MAX_TEXT_LENGTH));
        }

        private void copyCaseColumns(Row row, AuditCase auditCase, Collection<String> extras)
        {
            _columns.forEach((name, index) -> {
                if (RESULT_COLUMNS.contains(name) || extras.contains(name) || !auditCase.cells().containsKey(name))
                    return;
                if (row.getCell(index) == null)
                    setText(row, name, auditCase.cells().get(name));
            });
        }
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
