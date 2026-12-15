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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.rules.Timeout;
import org.labkey.api.util.FileUtil;
import org.labkey.remoteapi.CommandException;
import org.labkey.test.BaseWebDriverTest;
import org.labkey.test.Locator;
import org.labkey.test.TestFileUtils;
import org.labkey.test.WebTestHelper;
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
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Sends each prompt of an audit matrix's tests sheets to an assistant and writes the responses to a copy of the matrix
 * for review. Subclasses set up the project and open their assistant. The server's model configuration is set by hand
 * before a run; the webtest.assistant.* properties only label the results.
 */
@BaseWebDriverTest.ClassTimeout(minutes = 24 * 60)
public abstract class AbstractAssistantAuditTest extends BaseWebDriverTest
{
    // uiTests forwards only -P properties prefixed with webtest. or webdriver. to the test JVM
    private static final String MATRIX_PROP = "webtest.assistant.matrix";
    private static final String REPEATS_PROP = "webtest.assistant.repeats";
    private static final String MODEL_PROP = "webtest.assistant.model";
    private static final String RUN_ID_PROP = "webtest.assistant.runId";
    private static final String RESPONSE_TIMEOUT_PROP = "webtest.assistant.responseTimeout";
    // TeamCity's env.BUILD_URL
    private static final String BUILD_URL_ENV = "BUILD_URL";

    private static final String DEFAULT_MATRIX = "assistant/AssistantAuditMatrix.xlsx";
    private static final int DEFAULT_RESPONSE_TIMEOUT_SECONDS = 180;

    protected static final String ADMINISTRATOR = "Administrator";
    private static final Set<String> ADMINISTRATOR_LABELS = Set.of("", "administrator", "admin");

    private static final Map<String, TestUser> _users = new LinkedHashMap<>();
    private static boolean _productSaved;
    private static @Nullable ProductKey _originalProduct;

    @BeforeClass
    public static void setupAudit() throws IOException, CommandException
    {
        AbstractAssistantAuditTest init = getCurrentTest();
        init.doAuditSetup();
    }

    private void doAuditSetup() throws IOException, CommandException
    {
        _users.clear();
        _productSaved = false;
        _originalProduct = null;

        AssistantUtils.enableAssistant(createDefaultConnection());
        if (!getTierProducts().isEmpty())
        {
            _originalProduct = getProductConfiguration();
            _productSaved = true;
        }

        doSetup();

        for (AuditRole role : getAuditRoles())
        {
            TestUser user = role.getUser().create(this).setInitialPassword();
            for (String permission : role.permissions())
                user.addPermission(permission, getProjectName());
            _users.put(role.label().toLowerCase(), user);
        }
    }

    /**
     * Creates the project and the data the cases refer to. Users for {@link #getAuditRoles()} are added afterward.
     */
    protected abstract void doSetup() throws IOException, CommandException;

    /**
     * @return the matrix sheets this test runs, e.g. "Tests - Apps"
     */
    protected abstract List<String> getTestSheets();

    /**
     * @return the User role values other than Administrator, with the project roles each user gets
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
     * @return Product / tier values another audit test runs, e.g. one needing a differently configured project
     */
    protected Set<String> getSkippedTiers()
    {
        return Set.of();
    }

    /**
     * @return the canonical form of a Start page value, or null if this test doesn't support it
     */
    protected abstract @Nullable String normalizeStartPage(@NotNull String startPage);

    /**
     * Navigates to {@code startPage} as the current user and opens the assistant there.
     */
    protected abstract AssistantConversation openConversation(AuditCase auditCase, String startPage) throws Exception;

    @Override
    protected void doCleanup(boolean afterTest)
    {
        super.doCleanup(afterTest);
        _userHelper.deleteUsers(false, getAuditRoles().stream().map(role -> role.getUser().getEmail()).toArray(String[]::new));

        if (afterTest)
        {
            if (_productSaved)
                restoreProduct();
            AssistantUtils.resetAssistant(createDefaultConnection());
        }
    }

    private void restoreProduct()
    {
        try
        {
            if (getProductConfiguration() != _originalProduct)
                setProductConfigurationViaApi(_originalProduct);
        }
        catch (IOException | CommandException e)
        {
            log("Failed to restore product configuration " + _originalProduct + ": " + e.getMessage());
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
        String runId = StringUtils.defaultIfBlank(System.getProperty(RUN_ID_PROP),
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        int repeats = Integer.parseInt(StringUtils.defaultIfBlank(System.getProperty(REPEATS_PROP), "1"));
        File input = getMatrixFile();
        File output = FileUtil.appendName(ArtifactCollector.ensureDumpDir(getClass().getSimpleName()), "AssistantAudit-" + runId + ".xlsx");

        AuditMatrix matrix = new AuditMatrix(input, output);
        List<AuditCase> cases = matrix.getCases(getTestSheets()).stream()
                .filter(auditCase -> {
                    boolean skip = containsIgnoreCase(getSkippedTiers(), auditCase.tier());
                    if (skip)
                        log("Skipping case %s: tier '%s' is run by another test".formatted(auditCase.testId(), auditCase.tier()));
                    return !skip;
                })
                .toList();
        assertFalse("Every case of " + getTestSheets() + " is for a skipped tier", cases.isEmpty());
        log("Running %d case(s) x %d repeat(s) from %s".formatted(cases.size(), repeats, input));

        int errors = 0;
        try
        {
            for (AuditCase auditCase : cases)
            {
                for (int repeat = 1; repeat <= repeats; repeat++)
                {
                    AuditResult result = runCase(auditCase, runId, repeat);
                    matrix.addResult(result);
                    if (result.error() != null)
                        errors++;
                }
            }
        }
        finally
        {
            if (output.exists())
            {
                log("Wrote assistant responses to " + output);
                getArtifactCollector().publishArtifact(output);
            }
        }

        int total = cases.size() * repeats;
        log("%d of %d conversation(s) had errors".formatted(errors, total));
        assertTrue("Every conversation failed. See the Error column of " + output, errors < total);
    }

    private AuditResult runCase(AuditCase auditCase, String runId, int repeat)
    {
        log("Case %s from '%s' (repeat %d): %s".formatted(auditCase.testId(), auditCase.sheet(), repeat, auditCase.prompt()));
        int timeoutMs = Integer.parseInt(StringUtils.defaultIfBlank(System.getProperty(RESPONSE_TIMEOUT_PROP),
                String.valueOf(DEFAULT_RESPONSE_TIMEOUT_SECONDS))) * 1000;
        String response = null;
        String followUpResponse = null;
        Set<String> links = new LinkedHashSet<>();
        Map<String, String> extras = Map.of();
        Double elapsedSeconds = null;
        String error = null;

        boolean allTiers = auditCase.tier().isBlank() || containsIgnoreCase(getAllTiersLabels(), auditCase.tier());
        ProductKey product = allTiers ? _originalProduct : getIgnoreCase(getTierProducts(), auditCase.tier());
        boolean admin = ADMINISTRATOR_LABELS.contains(auditCase.role().trim().toLowerCase());
        TestUser user = admin ? null : _users.get(auditCase.role().trim().toLowerCase());
        String startPage = normalizeStartPage(auditCase.startPage());
        if (auditCase.prompt().isEmpty())
            error = "Matrix row has no Prompt";
        else if (!allTiers && product == null)
            error = "Unknown tier '%s'. Expected one of %s or %s".formatted(auditCase.tier(), getAllTiersLabels(), getTierProducts().keySet());
        else if (!admin && user == null)
            error = "Unknown role '%s'. Expected %s or one of %s".formatted(auditCase.role(), ADMINISTRATOR, getAuditRoles().stream().map(AuditRole::label).toList());
        else if (startPage == null)
            error = "Unknown start page '" + auditCase.startPage() + "'";
        else
        {
            boolean impersonating = false;
            try
            {
                if (_productSaved && product != getProductConfiguration())
                    setProductConfigurationViaApi(product);
                clearSavedConversation();
                if (user != null)
                {
                    user.impersonate();
                    impersonating = true;
                }
                AssistantConversation conversation = openConversation(auditCase, startPage);

                long start = System.nanoTime();
                conversation.send(auditCase.prompt(), timeoutMs);
                response = conversation.getLastResponse();
                links.addAll(conversation.getLastResponseLinks());
                if (!auditCase.followUp().isEmpty())
                {
                    conversation.send(auditCase.followUp(), timeoutMs);
                    followUpResponse = conversation.getLastResponse();
                    links.addAll(conversation.getLastResponseLinks());
                }
                elapsedSeconds = (System.nanoTime() - start) / 1e9;
                extras = conversation.getResultExtras();
                conversation.end();
            }
            catch (Exception | AssertionError e)
            {
                error = e.getMessage();
                log("Case " + auditCase.testId() + " failed: " + error);
                getArtifactCollector().dumpPageSnapshot(auditCase.testId() + "-" + repeat);
            }
            finally
            {
                if (impersonating)
                    stopImpersonating(user);
            }
        }

        return new AuditResult(runId, System.getenv(BUILD_URL_ENV), LocalDateTime.now(), System.getProperty(MODEL_PROP),
                auditCase.testId(), auditCase.sheet(), repeat, getTierLabel(auditCase, product), admin ? ADMINISTRATOR : auditCase.role(),
                startPage != null ? startPage : auditCase.startPage(), auditCase.prompt(), response, followUpResponse,
                new ArrayList<>(links), elapsedSeconds, error, extras);
    }

    /**
     * @return the tier the case ran under, e.g. "LIMS Enterprise" for an "All App tiers" case on a LIMS Enterprise server
     */
    private String getTierLabel(AuditCase auditCase, @Nullable ProductKey product)
    {
        if (product != null)
        {
            return getTierProducts().entrySet().stream().filter(e -> e.getValue() == product).map(Map.Entry::getKey)
                    .findFirst().orElse(product.name());
        }
        return auditCase.tier();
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
     * Forgets the last case's conversation, so each case starts a new one.
     */
    private void clearSavedConversation()
    {
        // The body-only template mounts no assistant, so nothing re-saves the conversation after it is cleared
        beginAt(WebTestHelper.buildURL("admin", getProjectName(), "credits", Map.of("_template", "Body")));
        assertElementNotPresent(Locator.id("sdms-labkey-assistant"));
        AssistantUtils.clearSavedConversation(this);
    }

    private static File getMatrixFile()
    {
        String path = System.getProperty(MATRIX_PROP);
        if (StringUtils.isBlank(path))
            return TestFileUtils.getSampleData(DEFAULT_MATRIX);
        File file = new File(path);
        return file.isFile() ? file : TestFileUtils.getSampleData(path);
    }

    private static boolean containsIgnoreCase(Collection<String> values, String value)
    {
        return values.stream().anyMatch(v -> v.equalsIgnoreCase(value.trim()));
    }

    private static <V> @Nullable V getIgnoreCase(Map<String, V> map, String key)
    {
        return map.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(key.trim())).map(Map.Entry::getValue)
                .findFirst().orElse(null);
    }

    /**
     * A User role value and the project roles its user gets.
     */
    protected record AuditRole(String label, List<String> permissions)
    {
        public AuditRole(String label, String... permissions)
        {
            this(label, List.of(permissions));
        }

        TestUser getUser()
        {
            return new TestUser("assistant_audit_" + label.toLowerCase().replaceAll("[^a-z0-9]+", "_") + "@assistantaudit.test");
        }
    }
}
