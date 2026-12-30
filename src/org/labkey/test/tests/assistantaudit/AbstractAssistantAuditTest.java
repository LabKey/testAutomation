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

import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.rules.Timeout;
import org.labkey.api.collections.CaseInsensitiveHashSet;
import org.labkey.api.util.FileUtil;
import org.labkey.remoteapi.CommandException;
import org.labkey.remoteapi.collections.CaseInsensitiveHashMap;
import org.labkey.test.BaseWebDriverTest;
import org.labkey.test.Locator;
import org.labkey.test.TestFileUtils;
import org.labkey.test.TestProperties;
import org.labkey.test.WebTestHelper;
import org.labkey.test.pages.assistant.AssistantStatusPage;
import org.labkey.test.tests.assistantaudit.AuditMatrix.AuditCase;
import org.labkey.test.tests.assistantaudit.AuditMatrix.AuditResult;
import org.labkey.test.util.ArtifactCollector;
import org.labkey.test.util.AssistantUtils;
import org.labkey.test.util.TestUser;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.junit.Assert.assertTrue;

/**
 * Sends each prompt of an audit matrix's Tests tabs to an assistant and writes the responses to a results workbook
 * for review. Subclasses set up the project and open their assistant. The server's model configuration is set by hand
 * before a run; results record the model the server reports.
 */
@BaseWebDriverTest.ClassTimeout(minutes = 24 * 60)
public abstract class AbstractAssistantAuditTest<C extends AssistantConversation> extends BaseWebDriverTest
{
    // uiTests forwards only -P properties prefixed with webtest. or webdriver. to the test JVM
    private static final String REPEATS_PROP = "webtest.assistant.repeats";
    private static final String RUN_ID_PROP = "webtest.assistant.runId";
    private static final String RESPONSE_TIMEOUT_PROP = "webtest.assistant.responseTimeout";
    // Runs only the first N cases of each Tests tab, e.g. to try test changes without spending many LLM tokens
    private static final String CASES_PER_SHEET_PROP = "webtest.assistant.casesPerSheet";
    // TeamCity's env.BUILD_URL
    private static final String BUILD_URL = System.getenv("BUILD_URL");
    // Shared by every audit test in the JVM, so a suite's results land in one workbook
    private static final String RUN_ID = StringUtils.defaultIfBlank(System.getProperty(RUN_ID_PROP),
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));

    private static final String MATRIX_DIR = "assistant";
    private static final int DEFAULT_RESPONSE_TIMEOUT_SECONDS = 180;

    protected static final String SITE_ADMIN = "Site Admin";
    private static final Set<String> SITE_ADMIN_LABELS = Collections.unmodifiableSet(new CaseInsensitiveHashSet("", "site admin", "site administrator"));

    private static final Map<String, TestUser> _users = new CaseInsensitiveHashMap<>();
    private static String _model;
    private static ProductKey _originalProduct = null;

    // Where the browser is and as whom, and the conversation last ended there, so the next case in it can stay on the page
    private @Nullable CaseContext _context;
    private @Nullable C _previous;

    @BeforeClass
    public static void setupAudit() throws IOException, CommandException
    {
        AbstractAssistantAuditTest init = getCurrentTest();
        init.doAuditSetup();
    }

    private void doAuditSetup() throws IOException, CommandException
    {
        _users.clear();

        AssistantUtils.enableAssistant(createDefaultConnection());
        _model = AssistantStatusPage.beginAt(this).getLlmModel();
        ProductKey previousProduct = setProductConfigurationViaApi(null);
        if (_originalProduct == null)
            _originalProduct = previousProduct;

        doSetup();

        for (AuditRole role : getAuditRoles())
        {
            TestUser user = role.getUser().create(this).setInitialPassword();
            for (String projectRole : role.projectRoles())
                user.addPermission(projectRole, getProjectName());
            for (String siteRole : role.siteRoles())
                user.addPermission(siteRole, "/");
            _users.put(role.label(), user);
        }
    }

    /**
     * Creates the project and the data the cases refer to. Users for {@link #getAuditRoles()} are added afterward.
     */
    protected abstract void doSetup() throws IOException, CommandException;

    /**
     * @return the matrix tabs this test runs, e.g. "Tests - Apps"
     */
    protected abstract List<String> getTestSheets();

    /**
     * @return the User role values other than Site Admin, with the roles each user gets
     */
    protected abstract List<AuditRole> getAuditRoles();

    /**
     * @return Product / tier values that run on the server's starting product, e.g. "All App tiers"
     */
    protected abstract Set<String> getAllTiersLabels();

    /**
     * @return Product / tier values that switch the server's product before the case
     */
    protected Map<String, ProductKey> getTierProducts()
    {
        return Map.of();
    }

    /**
     * @return Product / tier values whose cases this test leaves out
     */
    protected Set<String> getSkippedTiers()
    {
        return Set.of();
    }

    /**
     * @return the canonical form of the case's Start page, its default when blank, or null if this test doesn't support it
     */
    protected abstract @Nullable String normalizeStartPage(AuditCase auditCase);

    /**
     * Navigates to {@code startPage} as the current user and opens the assistant there.
     * @param previous the previous case's conversation if it ended cleanly on the same start page, user and tier, whose
     *                 page can be reused instead of navigating; otherwise null
     */
    protected abstract C openConversation(AuditCase auditCase, String startPage, @Nullable C previous) throws Exception;

    /**
     * @return true if the case's response is a reply the assistant sends without a prompt
     */
    protected boolean allowsBlankPrompt(AuditCase auditCase)
    {
        return false;
    }

    @Override
    protected void doCleanup(boolean afterTest)
    {
        super.doCleanup(afterTest);
        _userHelper.deleteUsers(false, getAuditRoles().stream().map(role -> role.getUser().getEmail()).toArray(String[]::new));

        if (afterTest)
        {
            AssistantUtils.resetAssistant(createDefaultConnection());
            try
            {
                setProductConfigurationViaApi(_originalProduct);
            }
            catch (IOException | CommandException e)
            {
                throw new RuntimeException(e);
            }
        }
    }

    @Override
    public Timeout testTimeout()
    {
        return new Timeout(24, TimeUnit.HOURS);
    }

    @Test
    public void testAuditMatrix() throws IOException
    {
        int repeats = TestProperties.getIntegerProperty(REPEATS_PROP, 1);
        String workbookName = "AssistantAudit-" + RUN_ID + ".xlsx";
        File output = FileUtil.appendName(TestProperties.getDumpDir(), workbookName);
        File matrixDir = TestFileUtils.getSampleData(MATRIX_DIR);
        AuditMatrix matrix = new AuditMatrix(matrixDir, output);
        int limit = TestProperties.getIntegerProperty(CASES_PER_SHEET_PROP, Integer.MAX_VALUE);
        Map<String, Integer> sheetCounts = new HashMap<>();
        List<AuditCase> cases = matrix.getCases(getTestSheets()).stream()
                .filter(c -> !containsIgnoreCase(getSkippedTiers(), c.tier()))
                .filter(c -> sheetCounts.merge(c.sheet(), 1, Integer::sum) <= limit)
                // Group cases that share a tier, role, and start page so consecutive cases can reuse the page
                .collect(Collectors.groupingBy(this::getContextKey, LinkedHashMap::new, Collectors.toList()))
                .values().stream().flatMap(List::stream)
                .toList();
        log("Running %d case(s) x %d repeat(s) from %s on %s".formatted(cases.size(), repeats, matrixDir, _model));

        int errors = 0;
        try
        {
            for (AuditCase auditCase : cases)
            {
                for (int repeat = 1; repeat <= repeats; repeat++)
                {
                    AuditResult result = runCase(auditCase, repeat);
                    matrix.addResult(auditCase, result);
                    if (result.error() != null || result.errorResponse())
                        errors++;
                }
            }
        }
        finally
        {
            leaveContext();
            if (output.exists())
            {
                log("Wrote assistant responses to " + output);
                // The agent archives published files asynchronously, so publish a copy later tests won't change.
                // Each test publishes under the same name, so the last copy, with every test's results, wins.
                File snapshot = FileUtil.appendName(ArtifactCollector.ensureDumpDir(getClass().getSimpleName()), workbookName);
                FileUtils.copyFile(output, snapshot);
                getArtifactCollector().publishArtifact(snapshot);
            }
        }

        int total = cases.size() * repeats;
        log("%d of %d conversation(s) had errors or error responses".formatted(errors, total));
        assertTrue("Every conversation failed. See the Error and Error response columns of " + output, errors < total);
    }

    private AuditResult runCase(AuditCase auditCase, int repeat)
    {
        log("Case %s from '%s' (repeat %d): %s".formatted(auditCase.testId(), auditCase.sheet(), repeat, auditCase.prompt()));
        int timeoutMs = TestProperties.getIntegerProperty(RESPONSE_TIMEOUT_PROP, DEFAULT_RESPONSE_TIMEOUT_SECONDS) * 1000;
        String response = null;
        boolean errorResponse = false;
        Set<String> links = new LinkedHashSet<>();
        Map<String, String> extras = Map.of();
        Double elapsedSeconds = null;
        String error = null;

        boolean allTiers = auditCase.tier().isBlank() || containsIgnoreCase(getAllTiersLabels(), auditCase.tier());
        ProductKey product = allTiers ? null : getIgnoreCase(getTierProducts(), auditCase.tier());
        boolean admin = SITE_ADMIN_LABELS.contains(auditCase.role());
        TestUser user = admin ? null : _users.get(auditCase.role());
        String startPage = normalizeStartPage(auditCase);
        if (auditCase.prompt().isEmpty() && !allowsBlankPrompt(auditCase))
            error = "Matrix row has no Prompt";
        else if (!allTiers && product == null)
            error = "Unknown tier '%s'. Expected one of %s or %s".formatted(auditCase.tier(), getAllTiersLabels(), getTierProducts().keySet());
        else if (!admin && user == null)
            error = "Unknown role '%s'. Expected %s or one of %s".formatted(auditCase.role(), SITE_ADMIN, getAuditRoles().stream().map(AuditRole::label).toList());
        else if (startPage == null)
            error = "Unknown start page '" + auditCase.startPage() + "'";
        else
        {
            try
            {
                CaseContext context = new CaseContext(product, user, startPage);
                if (!context.equals(_context))
                {
                    leaveContext();
                    setProductConfigurationViaApi(product);
                    if (user != null)
                        user.impersonate();
                    _context = context;
                }
                C conversation = openConversation(auditCase, startPage, _previous);
                _previous = null;

                long start = System.nanoTime();
                if (auditCase.prompt().isEmpty())
                    conversation.awaitAutomaticReply(timeoutMs);
                else
                    conversation.send(auditCase.prompt(), timeoutMs);
                response = conversation.getLastResponse();
                errorResponse = conversation.isLastResponseError();
                if (errorResponse)
                    log("Case %s got an error response: %s".formatted(auditCase.testId(), response));
                links.addAll(conversation.getLastResponseLinks());
                elapsedSeconds = (System.nanoTime() - start) / 1e9;
                extras = conversation.getResultExtras();
                conversation.end();
                _previous = conversation;
            }
            catch (Exception | AssertionError e)
            {
                error = Objects.toString(e.getMessage(), e.getClass().getName());
                log("Case " + auditCase.testId() + " failed: " + error);
                getArtifactCollector().dumpPageSnapshot(auditCase.testId() + "-" + repeat);
                // The case may have stopped before ending its conversation, which the next page would then restore
                try
                {
                    clearSavedConversation();
                }
                catch (Exception | AssertionError clearError)
                {
                    log("Failed to clear the conversation: " + clearError.getMessage());
                }
                leaveContext();
            }
        }

        return new AuditResult(RUN_ID, BUILD_URL, LocalDateTime.now(), _model, auditCase.testId(), auditCase.sheet(),
                repeat, getTierLabel(auditCase, product), admin ? SITE_ADMIN : auditCase.role(),
                startPage != null ? startPage : auditCase.startPage(), auditCase.prompt(), response,
                errorResponse, new ArrayList<>(links), elapsedSeconds, error, extras);
    }

    private ContextKey getContextKey(AuditCase auditCase)
    {
        boolean allTiers = auditCase.tier().isBlank() || containsIgnoreCase(getAllTiersLabels(), auditCase.tier());
        String role = SITE_ADMIN_LABELS.contains(auditCase.role()) ? SITE_ADMIN : auditCase.role();
        return new ContextKey(allTiers ? "" : auditCase.tier().toLowerCase(), role.toLowerCase(), normalizeStartPage(auditCase));
    }

    /**
     * @return the tier the case ran under, or the matrix's tier for a case run on the server's default product
     */
    private String getTierLabel(AuditCase auditCase, @Nullable ProductKey product)
    {
        if (product != null)
        {
            return getTierProducts().entrySet().stream().filter(e -> e.getValue() == product)
                    .map(Map.Entry::getKey).findFirst().orElse(product.name());
        }
        return auditCase.tier();
    }

    /**
     * Stops impersonating the context's user, so the next case sets up its own context and navigates.
     */
    private void leaveContext()
    {
        _previous = null;
        CaseContext context = _context;
        _context = null;
        if (context != null && context.user() != null)
            stopImpersonating(context.user());
    }

    private void stopImpersonating(TestUser user)
    {
        try
        {
            user.stopImpersonating();
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException("Failed to stop impersonating " + user.getEmail(), e);
        }
    }

    /**
     * Forgets a conversation that a failed case left open, so the next case starts a new one.
     */
    private void clearSavedConversation()
    {
        // The body-only template mounts no assistant, so nothing re-saves the conversation after it is cleared
        beginAt(WebTestHelper.buildURL("admin", getProjectName(), "credits", Map.of("_template", "Body")));
        assertElementNotPresent(Locator.id("sdms-labkey-assistant"));
        AssistantUtils.clearSavedConversation(this);
    }

    private static boolean containsIgnoreCase(Collection<String> values, String value)
    {
        return values.stream().anyMatch(v -> v.equalsIgnoreCase(value));
    }

    private static <V> @Nullable V getIgnoreCase(Map<String, V> map, String key)
    {
        return map.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(key)).map(Map.Entry::getValue)
                .findFirst().orElse(null);
    }

    private record ContextKey(String tier, String role, @Nullable String startPage)
    {
    }

    private record CaseContext(@Nullable ProductKey product, @Nullable TestUser user, String startPage)
    {
    }

    /**
     * A User role value and the project and site roles its user gets.
     */
    protected record AuditRole(String label, List<String> projectRoles, List<String> siteRoles)
    {
        public AuditRole(String label, String... projectRoles)
        {
            this(label, List.of(projectRoles), List.of());
        }

        public AuditRole withSiteRoles(String... siteRoles)
        {
            return new AuditRole(label, projectRoles, List.of(siteRoles));
        }

        TestUser getUser()
        {
            return new TestUser("assistant_audit_" + label.toLowerCase().replaceAll("[^a-z0-9]+", "_") + "@assistantaudit.test");
        }
    }
}
