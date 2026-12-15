/*
 * Copyright (c) 2015-2026 LabKey Corporation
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
package org.labkey.test;

import org.apache.commons.lang3.StringUtils;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.classic.methods.HttpUriRequest;
import org.apache.hc.client5.http.cookie.Cookie;
import org.apache.hc.client5.http.entity.UrlEncodedFormEntity;
import org.apache.hc.client5.http.impl.DefaultRedirectStrategy;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.core5.http.HttpRequest;
import org.apache.hc.core5.http.HttpResponse;
import org.apache.hc.core5.http.HttpStatus;
import org.apache.hc.core5.http.NameValuePair;
import org.apache.hc.core5.http.ProtocolException;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.message.BasicNameValuePair;
import org.apache.hc.core5.http.protocol.HttpContext;
import org.jetbrains.annotations.Nullable;
import org.junit.Assume;
import org.labkey.api.data.dialect.DatabaseNotSupportedException;
import org.labkey.remoteapi.CommandException;
import org.labkey.remoteapi.Connection;
import org.labkey.remoteapi.SimpleGetCommand;
import org.labkey.remoteapi.SimplePostCommand;
import org.labkey.remoteapi.query.ContainerFilter;
import org.labkey.remoteapi.query.Filter;
import org.labkey.remoteapi.query.SelectRowsCommand;
import org.labkey.remoteapi.query.SelectRowsResponse;
import org.labkey.test.components.core.ProjectMenu;
import org.labkey.test.components.core.login.SetPasswordForm;
import org.labkey.test.components.dumbster.EmailRecordTable;
import org.labkey.test.components.html.RadioButton;
import org.labkey.test.components.html.SiteNavBar;
import org.labkey.test.pages.core.admin.CustomizeSitePage;
import org.labkey.test.pages.core.admin.ShowAdminPage;
import org.labkey.test.pages.core.login.SignInPage;
import org.labkey.test.pages.user.UserDetailsPage;
import org.labkey.test.util.APIUserHelper;
import org.labkey.test.util.ApiPermissionsHelper;
import org.labkey.test.util.DataRegionTable;
import org.labkey.test.util.LabKeyExpectedConditions;
import org.labkey.test.util.LogMethod;
import org.labkey.test.util.LoggedParam;
import org.labkey.test.util.Maps;
import org.labkey.test.util.OptionalFeatureHelper;
import org.labkey.test.util.PasswordUtil;
import org.labkey.test.util.PermissionsHelper;
import org.labkey.test.util.PipelineStatusTable;
import org.labkey.test.util.PortalHelper;
import org.labkey.test.util.SimpleHttpRequest;
import org.labkey.test.util.SimpleHttpResponse;
import org.labkey.test.util.TestLogger;
import org.labkey.test.util.login.AuthenticationAPIUtils;
import org.labkey.test.util.TextSearcher;
import org.labkey.test.util.Timer;
import org.labkey.test.util.core.login.DbLoginUtils;
import org.labkey.test.util.search.SearchAdminAPIHelper;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.labkey.test.TestProperties.isDevModeEnabled;
import static org.labkey.test.WebTestHelper.buildURL;
import static org.labkey.test.WebTestHelper.getHttpClientBuilder;
import static org.labkey.test.WebTestHelper.getHttpResponse;
import static org.labkey.test.WebTestHelper.getRemoteApiConnection;
import static org.labkey.test.WebTestHelper.logToServer;

/**
 * TODO: Move non-JUnit related methods from BWDT.
 * Many existing helpers, components, and page classes will need refactor as well
 */
public abstract class LabKeySiteWrapper extends WebDriverWrapper
{
    private static final int MAX_SERVER_STARTUP_WAIT_SECONDS = TestProperties.getServerStartupTimeout();
    private static final String CLIENT_SIDE_ERROR = "Client exception detected";
    public final APIUserHelper _userHelper = new APIUserHelper(this);

    public enum ProductKey
    {
        sampleManagerStarter,
        sampleManagerProfessional,
        limsStarter,
        limsEnterprise,
        biologics,
    }

    public boolean isGuestModeTest()
    {
        return false;
    }

    protected void assumeTestModules()
    {
        Assume.assumeFalse("Test modules are needed but not installed. Skipping test.",
            TestProperties.isWithoutTestModules());
    }

    // Just sign in & verify -- don't check for startup, upgrade, admin mode, etc.
    public void simpleSignIn()
    {
        if ( isGuestModeTest() )
        {
            goToHome();
            return;
        }

        if (!Locator.tagWithName("form", "login").existsIn(getDriver()) || !Locator.name("email").existsIn(getDriver()))
        {
            beginAtAcceptingAlerts(buildURL("login", "login"));
            waitForAnyElement("Should be on login or Home portal", Locator.id("email"), SiteNavBar.Locators.userMenu,
                    BootstrapLocators.appUserMenu);
        }

        if (PasswordUtil.getUsername().equals(getCurrentUser()))
        {
            log("Already logged in as " +  PasswordUtil.getUsername());
            goToHome();
        }
        else
        {
            fillSignInFormAndSubmit("Sign In");

            // verify we're signed in now
            if (!waitFor(() ->
            {
                if (isElementPresent(BootstrapLocators.appUserMenu))
                {
                    goToHome();
                }

                if (isElementPresent(SiteNavBar.Locators.userMenu))
                    return true;

                bypassSecondaryAuthentication();
                return false;
            }, defaultWaitForPage))
            {
                bypassSecondaryAuthentication();
                String errors = StringUtils.join(getTexts(Locator.css(".labkey-error").findElements(getDriver())), "\n");

                // If we get redirected here the message is not indicated as an error
                if (errors.isEmpty() && null != getUrlParam("message", true))
                    errors = getUrlParam("message", true);

                if (errors.contains("The email address and password you entered did not match any accounts on file."))
                    throw new IllegalStateException("Could not log in with the saved credentials.  Please verify that the test user exists on this installation or reset the credentials using 'gradlew :server:test:setPassword'");
                else if (errors.contains("Your password does not meet the complexity requirements; please choose a new password."))
                    throw new IllegalStateException("Password complexity requirement was left on by a previous test");
                else if (errors.contains("log in and approve the terms of use."))
                    throw new IllegalStateException("Terms of use not accepted at login");
                else
                    throw new IllegalStateException("Unexpected error(s) during login." + errors);
            }
        }

        assertSignedInNotImpersonating();

        _userHelper.saveCurrentDisplayName();
        WebTestHelper.saveSession(PasswordUtil.getUsername(), getDriver());
    }

    public void fillSignInFormAndSubmit(String buttonText)
    {
        fillSignInFormAndSubmit(buttonText, PasswordUtil.getUsername(), PasswordUtil.getPassword());
    }

    public void fillSignInFormAndSubmit(String buttonText, String username, String password)
    {
        log(buttonText + " as " + username);
        assertElementPresent(Locator.tagWithName("form", "login"));
        setFormElement(Locator.name("email"), username);
        setFormElement(Locator.name("password"), password);
        acceptTermsOfUse(null, false);
        WebElement signInButton = Locator.byClass("signin-btn").findElement(getDriver());
        if (buttonText != null)
            assertEquals("Wrong sign-in button text", buttonText, signInButton.getText());
        signInButton.click();
    }

    /**
     * Call the LogoutApi to sign out
     */
    public void simpleSignOut()
    {
        signOutHTTP();
        goToHome();
    }

    @LogMethod
    public void signOut(@Nullable String termsText)
    {
        log("Signing out");
        simpleSignOut();
        acceptTermsOfUse(termsText, true);
        waitForElement(Locators.signInLink);
    }

    @LogMethod
    public void signOut()
    {
        signOut(null);
    }

    public void signOutHTTP()
    {
        String logOutUrl = buildURL("login", "logout");
        SimpleHttpRequest logOutRequest = new SimpleHttpRequest(logOutUrl, "POST");
        logOutRequest.copySession(getDriver());

        try
        {
            SimpleHttpResponse response = logOutRequest.getResponse();
            assertEquals(HttpStatus.SC_OK, response.getResponseCode());
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    public void stopImpersonatingHTTP()
    {
        String stopImpersonatingUrl = buildURL("login", "stopImpersonating.api");
        SimpleHttpRequest logOutRequest = new SimpleHttpRequest(stopImpersonatingUrl, "POST");
        logOutRequest.copySession(getDriver());

        try
        {
            SimpleHttpResponse response = logOutRequest.getResponse();
            if (HttpStatus.SC_OK != response.getResponseCode() && HttpStatus.SC_UNAUTHORIZED != response.getResponseCode())
            {
                fail("Failed to stop impersonating. " + response.getResponseCode());
            }
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    @LogMethod
    public void ensureSignedInAsPrimaryTestUser()
    {
        boolean wasImpersonating = isImpersonating(); // To make sure browser isn't in an apparent impersonation state
        stopImpersonatingHTTP();
        if (!isSignedInAsPrimaryTestUser())
        {
            if (isSignedIn())
                signOutHTTP();
            simpleSignIn();
        }
        else if (wasImpersonating || !onLabKeyPage() || isOnServerErrorPage())
        {
            goToHome();
        }
        WebTestHelper.saveSession(getCurrentUser(), getDriver()); // In case a test signed in without using a helper
    }

    @LogMethod
    public void deleteSiteWideTermsOfUsePage()
    {
        getHttpResponse(buildURL("wiki", "delete", Maps.of("name", "_termsOfUse")), "POST").getResponseCode();
    }

    protected void bypassSecondaryAuthentication()
    {
        try
        {
            String configId = getUrlParameters().get("configuration");

            //Select radio Yes
            checkRadioButton(Locator.radioButtonByNameAndValue("valid", "1"));

            //Click on button 'TestSecondary'
            clickAndWait(Locator.input("TestSecondary"));

            // delete the current secondaryAuth configuration
            deleteAuthenticationConfiguration(configId);
        }
        catch (NoSuchElementException ignored)
        {

        }
    }

    protected boolean acceptTermsOfUse(String termsText, boolean clickAgree)
    {
        boolean signed = false;
        Optional<WebElement> optionalCheckbox = Locators.termsOfUseCheckbox().findOptionalElement(getDriver());

        if (optionalCheckbox.isPresent())
        {

            if (optionalCheckbox.get().isDisplayed())
            {
                checkCheckbox(optionalCheckbox.get());
                if (null != termsText)
                {
                    assertTextPresent(termsText);
                }
                if (clickAgree)
                {
                    clickButton("Agree");
                    signed = true;
                }
            }
        }

        return signed;

    }

    @LogMethod
    public void signIn()
    {
        if (isGuestModeTest())
        {
            waitForStartup();
            log("Skipping sign in.  Test runs as guest.");
            simpleSignOut();
            return;
        }

        try
        {
            PasswordUtil.ensureCredentials();
        }
        catch (IOException e)
        {
            throw new RuntimeException("Unable to ensure credentials", e);
        }
        waitForStartup();
        log("Signing in");
        Number userId = whoAmI().getUserId();
        if (userId != null && userId.longValue() > 0)
        {
            simpleSignOut();
        }
        checkForUpgrade();
        simpleSignIn();
        assertEquals("Signed in as wrong user.", PasswordUtil.getUsername(), getCurrentUser());
    }

    // Use default password
    public void signIn(String email)
    {
        signIn(email, PasswordUtil.getPassword());
    }

    // Just sign in & verify -- don't check for startup, upgrade, admin mode, etc.
    public void signIn(String email, String password)
    {
        attemptSignIn(email, password);
        assertEquals("Logged in as wrong user", email, getCurrentUser());
        WebTestHelper.saveSession(email, getDriver());
    }

    public void attemptSignIn()
    {
        attemptSignIn(PasswordUtil.getUsername());
    }

    public void attemptSignIn(String email)
    {
        attemptSignIn(email, PasswordUtil.getPassword());
    }

    public void attemptSignIn(String email, String password)
    {
        if (isSignedIn())
            throw new IllegalStateException("You need to be logged out to log in. Please log out to log in.");

        if (!getDriver().getTitle().contains("Sign In"))
        {
            try
            {
                // attempt to navigate to login page
                clickAndWait(Locator.linkWithText("Sign In"));
            }
            catch (NoSuchElementException error)
            {
                throw new IllegalStateException("Unable to find \"Sign In\" link on current page.", error);
            }
        }

        new SignInPage(getDriver()).signIn(email, password);
    }

    public void signInShouldFail(String email, String password, String... expectedMessages)
    {
        attemptSignIn(email, password);

        WebElement element = waitForElement(Locator.tagWithClass("div", "auth-header"));
        final String errorText;

        // Could be on the "Sign In" page or the "Change Password" page
        if (element.getText().equals("Sign In"))
        {
            errorText = getText(Locator.id("errors"));
        }
        else
        {
            assertEquals("Change Password", element.getText());
            errorText = getText(Locator.tagWithClass("div", "auth-form-body").childTag("p"));
        }

        List<String> missingErrors = new TextSearcher(errorText).getMissingTexts(expectedMessages);
        assertTrue(String.format("Wrong errors.\nExpected: ['%s']\nActual: '%s'", String.join("',\n'", expectedMessages), errorText), missingErrors.isEmpty());
    }

    protected String setInitialPassword(String email)
    {
        return setInitialPassword(_userHelper.getUserId(email));
    }

    protected String setInitialPassword(int userId)
    {
        String password = PasswordUtil.getPassword();
        SetPasswordForm.goToInitialPasswordForUser(this, userId)
            .setNewPassword(password)
            .clickSubmit();

        return password;
    }

    protected String getPasswordResetUrl(int userId)
    {
        beginAt(buildURL("security", "showResetEmail", Map.of("userId", userId)));
        clickButton("Generate New Link");

        WebElement resetLink = Locator.xpath("//a[contains(@href, 'setPassword.view')]").findElement(getDriver());
        shortWait().until(ExpectedConditions.elementToBeClickable(resetLink));
        return resetLink.getText();
    }

    protected void resetPassword(String resetUrl, String username, String newPassword)
    {
        if (PasswordUtil.getUsername().equals(username))
            throw new IllegalArgumentException("Don't change the primary site admin user's password");

        if (resetUrl != null)
            beginAt(resetUrl);

        assertTextPresent(username,
                "has been verified! Create an account password below.",
                DbLoginUtils.PasswordStrength.Good.getGuidance()
        );

        new SetPasswordForm(getDriver())
                .setNewPassword(newPassword);

        clickButton("Set Password");
    }

    /**
     * change user's email from userEmail to newUserEmail from admin console
     */
    protected void changeUserEmail(String userEmail, String newUserEmail)
    {
        log("Attempting to change user email from " + userEmail + " to " + newUserEmail);

        goToSiteUsers();
        clickAndWait(Locator.linkContainingText(_userHelper.getDisplayNameForEmail(userEmail)));

        clickButton("Change Email");

        setFormElement(Locator.name("requestedEmail"), newUserEmail);
        setFormElement(Locator.name("requestedEmailConfirmation"), newUserEmail);
        clickButton("Submit");
    }

    protected void setSystemMaintenance(boolean enable)
    {
        // Not available in production mode
        if (isDevModeEnabled())
        {
            goToAdminConsole().clickSystemMaintenance();

            setCheckbox(waitForElement(Locator.name("enableSystemMaintenance")), enable);

            clickButton("Save");
        }
    }

    /**
     * @deprecated This method is mostly unnecessary and the end state is
     * inconsistent. It may or may not navigate and may or may not stop
     * impersonating.
     */
    @Deprecated
    public void ensureAdminMode()
    {
        boolean didSomething = false;
        if (!onLabKeyPage())
        {
            goToHome();
            didSomething = true;
        }
        if (!isSignedIn())
        {
            simpleSignIn();
            didSomething = true;
        }
        else if (!isUserSystemAdmin() && isImpersonating())
        {
            stopImpersonating(false);
            didSomething = true;
        }
        Locator projectMenu = ProjectMenu.Locators.menuProjectNav;
        if (!isElementPresent(projectMenu))
        {
            goToHome();
            waitForElement(projectMenu, WAIT_FOR_PAGE);
            didSomething = true;
        }
        assertTrue("Test user '" + getCurrentUser() + "' is not an admin", isUserAdmin());

        StackTraceElement[] stackTrace = Thread.currentThread().getStackTrace();
        StringBuilder relevantCalls = new StringBuilder();
        for (int i = 1; i < stackTrace.length; i++)
        {
            if (stackTrace[i].getClassName().contains("labkey"))
            {
                relevantCalls.append("\n");
                relevantCalls.append(stackTrace[i].toString());
            }
            else
            {
                break;
            }
        }
        if (didSomething)
        {
            TestLogger.warn("Necessary call to 'ensureAdminMode'. Consider refactoring to make it unnecessary." + relevantCalls);
        }
        else
        {
            TestLogger.warn("Unnecessary call to 'ensureAdminMode'. Consider removing it." + relevantCalls);
        }
    }

    public ShowAdminPage goToAdminConsole()
    {
        return ShowAdminPage.beginAt(this);
    }

    protected void createDefaultStudy()
    {
        clickButton("Create Study");
        clickButton("Create Study");
    }

    private void waitForStartup()
    {
        Boolean hitFirstPage = null;
        log("Verifying that server has started...");
        Timer startupTimer = new Timer(Duration.ofSeconds(MAX_SERVER_STARTUP_WAIT_SECONDS));
        Throwable lastError = null;
        do
        {
            if (hitFirstPage == null)
            {
                hitFirstPage = false;
            }
            else
            {
                // retrying
                log("Server is not ready.  Waiting " + startupTimer.timeRemaining().getSeconds() + " more seconds...");
                sleep(1000);
            }
            try
            {
                String startPage = buildURL("project", "home", "start");
                SimpleHttpResponse httpResponse = WebTestHelper.getHttpResponse(startPage, null, null);
                if (httpResponse.getResponseCode() >= 400)
                {
                    log("Waiting for server: " + httpResponse.getResponseCode());
                    // Don't try to interact with the WebDriver while the site is unresponsive. It can cause tests to hang
                    continue;
                }
                else
                {
                    log("Response: " + httpResponse.getResponseCode());
                }
                getDriver().manage().timeouts().pageLoadTimeout(Duration.ofMillis(WAIT_FOR_PAGE));
                getDriver().get(startPage);

                try
                {
                    waitForElement(Locator.CssLocator.union(Locator.css("table.labkey-main"), Locator.css("#permalink"), Locator.css("#headerpanel")));
                    hitFirstPage = true;
                }
                catch (NoSuchElementException e)
                {
                    lastError = e;
                }
            }
            catch (WebDriverException e)
            {
                // ignore timeouts that occur during startup; a poorly timed request
                // as the webapp is loading may hang forever, causing a timeout.
                log("Waiting for server: " + e.getMessage());
                lastError = e;
            }
            catch (RuntimeException e)
            {
                if (e.getCause() != null && e.getCause() instanceof IOException)
                {
                    log("Waiting for server: " + e.getCause().getMessage());
                    lastError = e;
                }
                else
                    throw e;
            }
        } while (!hitFirstPage && !startupTimer.isTimedOut());
        if (!hitFirstPage)
        {
            throw new RuntimeException("Webapp failed to start up after " + MAX_SERVER_STARTUP_WAIT_SECONDS + " seconds.", lastError);
        }
        log("Server is running.");
    }

    @LogMethod
    private void checkForUpgrade()
    {
        final String upgradeText = "Please wait, this page will automatically update with progress information.";
        boolean bootstrapped = false;
        boolean performingUpgrade = false;

        // check to see if we're the first user:
        if (isTextPresent("Welcome! We see that this is your first time logging in."))
        {
            String email = PasswordUtil.getUsername();
            bootstrapped = true;
            assertTitleEquals("Account Setup");
            log("Need to bootstrap");
            verifyInitialUserRedirects();

            log("Verify strength gauge for 'ChangePasswordAction'");
            SetPasswordForm setPasswordForm = new SetPasswordForm(getDriver());
            setPasswordForm.setEmail(email);
            setPasswordForm.verifyPasswordStrengthGauge(email);
            refresh(); // Clear form

            log("Testing bad email addresses");
            verifyInitialUserError(null, null, null, "email: '' is not a valid email address. Please enter an email address in this form: user@domain.tld");
            verifyInitialUserError("bogus@bogus@bogus", null, null, "email: 'bogus@bogus@bogus' is not a valid email address. Please enter an email address in this form: user@domain.tld");
            // In the past, email address was getting double encoded
            verifyInitialUserError("<>\"&%", null, null, "email: '<>\"&%' is not a valid email address. Please enter an email address in this form: user@domain.tld");

            log("Testing bad passwords");
            verifyInitialUserError(email, null, null, "You must enter a password.");
            verifyInitialUserError(email, PasswordUtil.getPassword(), null, "You must confirm your password.");
            verifyInitialUserError(email, null, PasswordUtil.getPassword(), "You must enter a password.");
            verifyInitialUserError(email, "short", "short", "Your password is not complex enough."); // less than weak
            verifyInitialUserError(email, "LongEnough", "LongEnough", "Your password is not complex enough."); // Weak
            verifyInitialUserError(email, "Yekbal1!", "Yekbal1!", "Your password is not complex enough."); // Good
            verifyInitialUserError(email, email, email, "Your password is not complex enough.");
            verifyInitialUserError(email, PasswordUtil.getPassword(), PasswordUtil.getPassword() + "ButDontMatch", "Your password entries didn't match.");

            log("Register the first user");
            pushLocation();
            assertTextPresent("Confirm Password");
            verifyInitialUserError(email, PasswordUtil.getPassword(), PasswordUtil.getPassword(), null);

            // Runner was unable to log the test start prior to initial user creation
            logToServer("=== Starting " + getClass().getSimpleName() + " ===");

            log("Attempting to register another initial user");
            popLocation();
            // Make sure we got redirected to the module status page, since we already have a user
            assertTextNotPresent("Confirm Password");
            assertTextPresent("Please wait, this page will automatically update with progress information");

            WebTestHelper.saveSession(email, getDriver());
        }
        else if (getDriver().getTitle().startsWith("Sign In"))
        {
            // if the logout page takes us to the sign-in page, then we may have a schema update to do:
            if (getDriver().getTitle().startsWith("Sign In"))
                simpleSignIn();

            performingUpgrade = isTextPresent(upgradeText);
        }

        if (bootstrapped || performingUpgrade)
        {
            RuntimeException redirectCheckError = null;

            try
            {
                verifyRedirectBehavior(upgradeText);
            }
            catch (IOException | AssertionError fail)
            {
                // Delay throwing failure so that upgrade can finish
                redirectCheckError = new RuntimeException(fail);
            }

            int waitMs = 10 * 60 * 1000; // we'll wait at most ten minutes
            long startTime = System.currentTimeMillis();
            long elapsed = 0;

            while (elapsed < waitMs && (!isElementPresent(Locator.lkButton("Next"))))
            {
                try
                {
                    // Pound the server aggressively with requests for the home page to test synchronization
                    // in the sql script runner.
                    for (int i = 0; i < 5; i++)
                    {
                        int responseCode = WebTestHelper.getHttpResponse(buildURL("project", "Home", "begin")).getResponseCode();
                        TestLogger.log("Home: " + responseCode);
                        sleep(200);
                    }
                    sleep(2000);
                    if (isTextPresent("error occurred") || isTextPresent("failure occurred"))
                        throw new RuntimeException("A startup failure occurred.");
                    Optional<WebElement> progressBar = Locator.id("status-progress-bar").findOptionalElement(getDriver());
                    log(bootstrapped ? "Bootstrapping" : "Upgrading" + (progressBar.map(webElement -> (": \"" + webElement.getText() + "\"")).orElse("")));
                }
                catch (WebDriverException ignore)
                {
                    // Do nothing -- this page will sometimes auto-navigate out from under selenium
                }
                finally
                {
                    elapsed = System.currentTimeMillis() - startTime;
                }
            }

            if (elapsed > waitMs)
                throw new TestTimeoutException("Script runner took more than 10 minutes to complete.");

            if (bootstrapped)
            {
                // admin-moduleStatus
                assertEquals("Progress bar text", "Module startup complete", getText(Locator.id("status-progress-bar")));
                clickAndWait(Locator.lkButton("Next"));
                // admin-newInstallSiteSettings
                assertElementPresent(Locator.id("rootPath"));
                clickAndWait(Locator.lkButton("Next"));
                // admin-installComplete
                clickAndWait(Locator.linkContainingText("Go to the server's Home page"));
                assertEquals("Landed on wrong project after bootstrapping", "home", getCurrentProject().toLowerCase());

                // Tests hit Home portal a lot. Make it load as fast as possible
                new PortalHelper(this).removeAllWebParts();
                _userHelper.setInjectionDisplayName(PasswordUtil.getUsername());

                if (!TestProperties.isDevModeEnabled())
                {
                    TestLogger.log("Disable mothership reporting when bootstrapping in production mode");
                    CustomizeSitePage customizeSitePage = CustomizeSitePage.beginAt(this);
                    customizeSitePage.setUsageReportingLevel(CustomizeSitePage.ReportingLevel.NONE); // Don't report usage to labkey.org
                    customizeSitePage.setExceptionReportingLevel(CustomizeSitePage.ReportingLevel.NONE); // Don't report exceptions to labkey.org
                    // Note: leave the self-report setting unchanged
                    customizeSitePage.save();
                }

                verifySiteGroups();

                /*
                    Waiting for search service to boot up
                    Issue 50601: PDF indexing is slow on first file after server startup on Windows
                */
                SearchAdminAPIHelper.waitForSearchServiceBootstrap(getRemoteApiConnection());
            }
            else // Just upgrading
            {
                Optional<WebElement> header = Locator.css(".labkey-nav-page-header").findOptionalElement(getDriver());
                if (header.isPresent() && Arrays.asList("Start Modules", "Upgrade Modules").contains(header.get().getText().trim()))
                {
                    waitForElement(Locator.id("status-progress-bar").withText("Module startup complete"), WAIT_FOR_PAGE);
                    clickAndWait(Locator.lkButton("Next"));
                    Locator.lkButton("Next")
                        .findOptionalElement(getDriver())
                        .ifPresent(button ->
                            doAndWaitForPageToLoad(() ->
                                shortWait().until(LabKeyExpectedConditions.clickUntilStale(button))
                            )
                        );
                }
                else
                {
                    goToHome();
                }
            }

            PipelineStatusTable.goToAllJobsPage(this);
            log("Wait for any upgrade/bootstrap pipeline jobs");
            waitForRunningPipelineJobs(false, 120000);

            checkErrors(); // Check for errors from bootstrap/upgrade

            if (redirectCheckError != null)
                throw redirectCheckError;
        }
    }

    private void verifyInitialUserError(@Nullable String email, @Nullable String password1, @Nullable String password2, @Nullable String expectedError)
    {
        SetPasswordForm setPasswordForm = new SetPasswordForm(getDriver());
        if (null != email)
            setPasswordForm.setEmail(email);

        if (null != password1)
            setPasswordForm.setPassword1(password1);

        if (null != password2)
            setPasswordForm.setPassword2(password2);

        if (null != expectedError)
        {
            setPasswordForm.clickSubmitExpectingError(expectedError);
        }
        else
        {
            setPasswordForm.clickSubmit(90_000); // Initial user creation blocks during upgrade script execution
        }
    }

    private void verifyInitialUserRedirects()
    {
        String initialText = "Welcome! We see that this is your first time logging in.";

        // These requests should redirect to the initial user page
        beginAt(WebTestHelper.buildURL("login", "resetPassword"));
        assertTextPresent(initialText);
        beginAt(WebTestHelper.buildURL("admin", "maintenance"));
        assertTextPresent(initialText);
    }

    @LogMethod
    private void verifyRedirectBehavior(String upgradeText) throws IOException
    {
        // Do these checks via direct http requests the primary upgrade window seems to interfere with this test, #15853

        CloseableHttpResponse response = null;
        HttpUriRequest method;
        int status;

        try (CloseableHttpClient client = WebTestHelper.getHttpClient())
        {
            // These requests should NOT redirect to the upgrade page

            method = new HttpGet(WebTestHelper.buildURL("login", "resetPassword"));
            response = client.execute(method, WebTestHelper.getBasicHttpContext());
            status = response.getCode();
            assertEquals("Unexpected response", HttpStatus.SC_OK, status);
            assertFalse("Upgrade text found", WebTestHelper.getHttpResponseBody(response).contains(upgradeText));
            EntityUtils.consume(response.getEntity());

            method = new HttpGet(WebTestHelper.buildURL("admin", "maintenance"));
            response = client.execute(method, WebTestHelper.getBasicHttpContext());
            status = response.getCode();
            assertEquals("Unexpected response", HttpStatus.SC_OK, status);
            assertFalse("Upgrade text found", WebTestHelper.getHttpResponseBody(response).contains(upgradeText));
            EntityUtils.consume(response.getEntity());


            // Check that sign out and sign in work properly during upgrade/install (once initial user is configured)

            DefaultRedirectStrategy redirectStrategy = new DefaultRedirectStrategy()
            {
                @Override
                public boolean isRedirected(HttpRequest httpRequest, HttpResponse httpResponse, HttpContext httpContext)
                {
                    boolean isRedirect = false;
                    try
                    {
                        isRedirect = super.isRedirected(httpRequest, httpResponse, httpContext);
                    }
                    catch (ProtocolException ignore)
                    {
                    }
                    if (!isRedirect)
                    {
                        int responseCode = httpResponse.getCode();
                        if (responseCode == 301 || responseCode == 302)
                            return true;
//                        if (WebTestHelper.getHttpResponseBody(httpResponse).contains("http-equiv=\"Refresh\""))
//                            return true;
                    }
                    return isRedirect;
                }

                //TODO: Generate HttpRequest for 'http-equiv' redirect
//                @Override
//                public HttpUriRequest getRedirect(HttpRequest httpRequest, HttpResponse httpResponse, HttpContext httpContext) throws ProtocolException
//                {
//                    HttpUriRequest redirectRequest = null;
//                    ProtocolException ex = null;
//                    try
//                    {
//                        return super.getRedirect(httpRequest, httpResponse, httpContext);
//                    }
//                    catch (ProtocolException e){ex = e;}
//                    redirectRequest = httpRequest.;
//
//                    if (redirectRequest == null)
//                        throw ex;
//                    else
//                        return redirectRequest;
//                }
            };
            try (CloseableHttpClient redirectClient = getHttpClientBuilder()
                    .setRedirectStrategy(redirectStrategy) /* Clear cookies so that we don't actually log out */
                    .setDefaultCookieStore(null).build())
            {
                List<NameValuePair> loginParams = new ArrayList<>();
                loginParams.add(new BasicNameValuePair("email", PasswordUtil.getUsername()));
                loginParams.add(new BasicNameValuePair("password", PasswordUtil.getPassword()));

                // Login to get CSRF token
                HttpPost loginMethod = new HttpPost(WebTestHelper.buildURL("login", "loginApi.api"));
                loginMethod.setEntity(new UrlEncodedFormEntity(loginParams));
                HttpClientContext httpContext = WebTestHelper.getBasicHttpContext();
                response = redirectClient.execute(loginMethod, httpContext);
                status = response.getCode();
                assertEquals("Unexpected response to login: \n" + TestFileUtils.getStreamContentsAsString(response.getEntity().getContent()), HttpStatus.SC_OK, status);
                EntityUtils.consume(response.getEntity());

                List<NameValuePair> logoutParams = new ArrayList<>();
                Optional<Cookie> csrfToken = httpContext.getCookieStore().getCookies().stream().filter(c -> c.getName().equals(Connection.X_LABKEY_CSRF)).findAny();
                csrfToken.ifPresent(cookie -> logoutParams.add(new BasicNameValuePair(Connection.X_LABKEY_CSRF, cookie.getValue())));
                // Logout to verify redirect
                HttpPost logoutMethod = new HttpPost(WebTestHelper.buildURL("login", "logout"));
                logoutMethod.setEntity(new UrlEncodedFormEntity(logoutParams));
                response = redirectClient.execute(logoutMethod, httpContext);
                status = response.getCode();
                assertEquals("Unexpected response to logout: \n" + TestFileUtils.getStreamContentsAsString(response.getEntity().getContent()), HttpStatus.SC_OK, status);
                // TODO: check login, once http-equiv redirect is sorted out
                assertFalse("Upgrade text found", WebTestHelper.getHttpResponseBody(response).contains(upgradeText));
                EntityUtils.consume(response.getEntity());
            }
        }
        finally
        {
            if (null != response)
                EntityUtils.consumeQuietly(response.getEntity());
        }
    }

    @LogMethod
    private void verifySiteGroups()
    {
        // Simple verification of the site groups created at bootstrap time, Issue #52166
        ApiPermissionsHelper helper = new ApiPermissionsHelper(this);
        // Site groups are returned in known order: alphabetical by name, except that "Users" is replaced with
        // "All Site Users" after sorting takes place
        List<ApiPermissionsHelper.Group> siteGroups = helper.getSiteGroups();
        assertEquals(2, siteGroups.size());
        ApiPermissionsHelper.Group guests = siteGroups.getFirst();
        assertEquals("Guests", guests.name());
        assertEquals(-3, guests.id());
        ApiPermissionsHelper.Group users = siteGroups.get(1);
        assertEquals("All Site Users", users.name());
        assertEquals(-2, users.id());
    }

    public static final Pattern ERROR_PATTERN = Pattern.compile("^(ERROR|FATAL)", Pattern.MULTILINE);

    public void checkErrors()
    {
        if (isGuestModeTest())
            return;

        ensureSignedInAsPrimaryTestUser();
        String errorLogContents = getServerErrors();
        if (!errorLogContents.isEmpty())
        {
            TestLogger.error("Server errors:");
            TestLogger.increaseIndent();
            final List<List<String>> serverErrors = new ArrayList<>();
            List<String> currentError = null;
            final Iterator<String> iterator = Arrays.stream(errorLogContents.split("\\n")).iterator();
            while (iterator.hasNext())
            {
                String line = iterator.next();
                if (currentError == null || ERROR_PATTERN.matcher(line).find() && !line.endsWith("Additional exception info:"))
                {
                    // New error has started
                    currentError = new ArrayList<>();
                    serverErrors.add(currentError);

                    TestLogger.error(line);
                }
                else if (currentError.size() == 1)
                {
                    // Line after the ERROR usually has the exception type and error message
                    TestLogger.error("    " + line);
                }
                else if (line.startsWith("Caused by:"))
                {
                    // Append all nested exception messages
                    TestLogger.error("  " + line);
                }
                currentError.add(line);
            }

            TestLogger.decreaseIndent();

            if (TestProperties.ignoreDatabaseNotSupportedException() &&
                    serverErrors.stream().allMatch(er -> er.size() > 1 && er.get(1).contains(DatabaseNotSupportedException.class.getName())))
            {
                TestLogger.warn("Ignoring module startup errors for unsupported database");
                resetErrors();
            }
            else
            {
                beginAt(buildURL("admin", "showErrorsSinceMark"));
                resetErrors();
                if (errorLogContents.toLowerCase().contains(CLIENT_SIDE_ERROR.toLowerCase()))
                    throw new ClientErrorAssertionError("There were client-side errors during the test run. Check labkey.log and/or labkey-errors.log for details.");
                else
                    throw new ServerErrorAssertionError("There were server-side errors during the test run. Check labkey.log and/or labkey-errors.log for details.");
            }
        }
        log("No new errors found.");
    }

    public String getServerErrors()
    {
        SimpleHttpResponse httpResponse = getHttpResponse(buildURL("admin", "showErrorsSinceMark"), PasswordUtil.getUsername(), PasswordUtil.getPassword());
        assertEquals("Failed to fetch server errors: " + httpResponse.getResponseMessage(), HttpStatus.SC_OK, httpResponse.getResponseCode());
        return httpResponse.getResponseBody();
    }

    @LogMethod
    public void checkExpectedErrors(@LoggedParam int expectedErrors)
    {
        int count = getServerErrorCount();

        if (expectedErrors != count)
        {
            beginAt(buildURL("admin", "showErrorsSinceMark"));
            resetErrors();
            assertEquals("Expected error count does not match actual count for this run.", expectedErrors, count);
        }

        // Clear expected errors to prevent the test from failing.
        resetErrors();
    }

    protected int getServerErrorCount()
    {
        String text = getServerErrors();
        Matcher errorMatcher = ERROR_PATTERN.matcher(text);
        int count = 0;
        while (errorMatcher.find())
        {
            count++;
        }
        return count;
    }

    public void resetErrors()
    {
        if (isGuestModeTest())
            return;

        invokeApiAction(null, "admin", "resetErrorMark", "Failed to reset server errors");
    }

      private static long smStart = 0;
    private static String smUrl = null;

    public void startSystemMaintenance()
    {
        startSystemMaintenance("");
    }

    public void startSystemMaintenance(String taskName)
    {
        Map<String, String> urlParams = new HashMap<>();
        urlParams.put("test", "true");
        if (!taskName.isEmpty())
            urlParams.put("taskName", taskName);
        String maintenanceTriggerUrl = buildURL("admin", "systemMaintenance", urlParams);

        smStart = System.currentTimeMillis();
        SimpleHttpRequest request = new SimpleHttpRequest(maintenanceTriggerUrl);
        request.setRequestMethod("POST");
        request.copySession(getDriver());
        try
        {
            SimpleHttpResponse response = request.getResponse();
            assertEquals("Failed to start system maintenance", HttpStatus.SC_OK, response.getResponseCode());
            smUrl = response.getResponseBody();
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    public void waitForSystemMaintenanceCompletion()
    {
        assertTrue("Must call startSystemMaintenance() before waiting for completion", smStart > 0);
        long elapsed = System.currentTimeMillis() - smStart;

        // Navigate to pipeline details page, then refresh page and check for system maintenance complete, up to 10 minutes from the start of the test
        beginAt(smUrl);
        int timeLeft = 10 * 60 * 1000 - ((Long)elapsed).intValue();
        waitForTextWithRefresh(Math.max(timeLeft, 0), "System maintenance complete");
    }

    public void goToProjectHome(String projectName)
    {
        beginAt(buildURL("project", projectName, "begin"));
    }

    public void goToProjectFolder(String projectName, String subfolder)
    {
        beginAt(buildURL("project", projectName + "/" + subfolder, "begin"));
    }

    /**
     * go to the project settings page of a project
     * @param project project name
     */
    public void goToProjectSettings(String project)
    {
        goToProjectHome(project);
        goToProjectSettings();
    }

    public UserDetailsPage goToMyAccount()
    {
        clickUserMenuItem("My Account");
        return new UserDetailsPage(getDriver());
    }

    public PipelineStatusTable goToDataPipeline()
    {
        goToModule("Pipeline");
        return new PipelineStatusTable(this);
    }

    public void goToExternalToolPage()
    {
        clickUserMenuItem("External Tool Access");
    }

    private static final String ALLOW_GUEST_ACCESS = "AllowGuestAccess";
    private static final String GUESTS_GROUP = "Guests";
    private static Boolean _originalAllowGuestAccess = null;
    private static final Set<String> _guestReadGrants = new LinkedHashSet<>();

    /**
     * Give guests Reader in folders that new servers keep private, such as /home, until {@link #resetGuestAccess()}.
     * For tests of the signed-out experience, which starts at the home page.
     */
    protected static void allowGuestsToRead(String... containerPaths)
    {
        String readerRole = PermissionsHelper.toRole(PermissionsHelper.READER_ROLE);
        for (String path : containerPaths)
        {
            ApiPermissionsHelper permissionsHelper = new ApiPermissionsHelper(path);
            if (!permissionsHelper.getGroupRoles(path, GUESTS_GROUP).contains(readerRole))
            {
                permissionsHelper.addMemberToRole(GUESTS_GROUP, PermissionsHelper.READER_ROLE, PermissionsHelper.MemberType.siteGroup, path);
                _guestReadGrants.add(path);
            }
        }
    }

    /**
     * Many tests assume guest access, which new servers turn off. Intended for use by base tests only.
     * Currently only {@link BaseWebDriverTest}, which calls {@link #resetGuestAccess()} after each test class.
     */
    protected void enableGuestAccess()
    {
        if (TestProperties.isPrimaryUserAppAdmin())
            return; // App admin lacks the permission to change authentication settings

        if (_originalAllowGuestAccess == null)
            _originalAllowGuestAccess = Boolean.TRUE.equals(AuthenticationAPIUtils.getGlobalSetting(ALLOW_GUEST_ACCESS, createDefaultConnection()));

        if (!_originalAllowGuestAccess)
        {
            TestLogger.log("Allowing guest access for the duration of the test");
            setGuestAccessAllowed(true);
        }
    }

    /**
     * Restore the guest access setting that {@link #enableGuestAccess()} found. Uses no browser, so it's safe after teardown.
     */
    protected void resetGuestAccess()
    {
        RuntimeException failure = null;
        try
        {
            if (Boolean.FALSE.equals(_originalAllowGuestAccess))
            {
                TestLogger.log("Restoring original guest access setting");
                setGuestAccessAllowed(false);
            }
        }
        catch (RuntimeException e)
        {
            failure = e;
        }
        _originalAllowGuestAccess = null;

        if (!_guestReadGrants.isEmpty())
        {
            TestLogger.log("Removing guest read access granted for the test");
            for (String path : _guestReadGrants)
            {
                try
                {
                    ApiPermissionsHelper permissionsHelper = new ApiPermissionsHelper(path);
                    permissionsHelper.removeRoleAssignment(permissionsHelper.getGroupId(GUESTS_GROUP), PermissionsHelper.toRole(PermissionsHelper.READER_ROLE), path);
                }
                catch (RuntimeException e)
                {
                    if (failure == null)
                        failure = e;
                    else
                        failure.addSuppressed(e);
                }
            }
            _guestReadGrants.clear();
        }

        if (failure != null)
            throw failure;
    }

    /** Fails if the server refuses the change; only a site admin can make it */
    protected void setGuestAccessAllowed(boolean allowed)
    {
        int status = setAuthenticationParameter(ALLOW_GUEST_ACCESS, allowed);
        if (status != HttpStatus.SC_OK)
            throw new IllegalStateException("Failed to " + (allowed ? "allow" : "disallow") + " guest access: HTTP " + status);
    }

    private static Map<String, Boolean> _originalFeatureFlags = new HashMap<>();

    /**
     * Enable/disable the optional features specified by the test properties. Intended for use by base tests only.
     * Currently only {@link BaseWebDriverTest}.
     */
    protected void setOptionalFlags()
    {
        Map<String, Boolean> flags = TestProperties.getOptionalFeatures();

        if (flags.isEmpty())
            return;

        TestLogger.log("Setting optional feature flags for duration of the test:");
        TestLogger.increaseIndent();

        Connection cn = createDefaultConnection();
        for (Map.Entry<String, Boolean> flag : flags.entrySet())
        {
            String feature = flag.getKey();
            Boolean value = flag.getValue();
            Boolean previouslyEnabled = OptionalFeatureHelper.setOptionalFeature(cn, feature, value);

            // When setting a feature flag the first time, remember the previous setting
            if (!_originalFeatureFlags.containsKey(feature))
            {
                _originalFeatureFlags.put(feature, previouslyEnabled);
            }
        }
        TestLogger.decreaseIndent();
    }

    /**
     * Reset the optional features specified by the test properties. Intended for use by base tests only.
     * Currently only {@link BaseWebDriverTest}.
     */
    protected void resetOptionalFlags()
    {
        if (_originalFeatureFlags.isEmpty() || TestProperties.isTestRunningOnTeamCity())
        {
            return;
        }

        TestLogger.log("Resetting optional feature flags to their original value:");

        TestLogger.increaseIndent();
        Connection cn = createDefaultConnection();
        for (Map.Entry<String, Boolean> features : _originalFeatureFlags.entrySet())
        {
            OptionalFeatureHelper.setOptionalFeature(cn, features.getKey(), features.getValue());
        }
        TestLogger.decreaseIndent();

        _originalFeatureFlags = new HashMap<>();
    }

    @LogMethod(quiet = true)
    public void enableEmailRecorder()
    {
        setEmailRecord(true);
    }

    @LogMethod(quiet = true)
    public void disableEmailRecorder()
    {
        setEmailRecord(false);
    }

    private void setEmailRecord(boolean record)
    {
        assumeTestModules();
        int responseCode = getHttpResponse(buildURL("dumbster", "setRecordEmail", Maps.of("record", String.valueOf(record))), "POST").getResponseCode();
        assertEquals("Failed to " + (record ? "enable" : "disable") + " email recording", HttpStatus.SC_OK, responseCode);
    }

    public EmailRecordTable goToEmailRecord()
    {
        beginAt(buildURL("dumbster", "begin"));
        return new EmailRecordTable(getDriver());
    }

    public void setAuthenticationProvider(String provider, boolean enabled)
    {
        setAuthenticationProvider(provider, enabled, createDefaultConnection());
    }

    @LogMethod(quiet = true)
    public void deleteAuthenticationConfiguration(@LoggedParam String id)
    {
        String url = buildURL("login", "deleteConfiguration", Maps.of("configuration", id));
        SimpleHttpRequest deleteRequest = new SimpleHttpRequest(url, "POST");
        deleteRequest.copySession(getDriver());

        try
        {
            SimpleHttpResponse response = deleteRequest.getResponse();
            assertEquals(HttpStatus.SC_OK, response.getResponseCode());
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    @LogMethod(quiet = true)
    public void setAuthenticationProvider(@LoggedParam String provider, @LoggedParam boolean enabled, Connection cn)
    {
        SimplePostCommand command = new SimplePostCommand("login", "setProviderEnabled");
        command.setParameters(Maps.of("provider", provider, "enabled", enabled));
        try
        {
            command.execute(cn, null);
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException("Failed to " + (enabled ? "enable" : "disable") + " login provider: " + provider, e);
        }
    }

    // Simple helper to invoke an API action that takes no parameters via POST
    @LogMethod(quiet = true)
    protected void invokeApiAction(@Nullable String folderPath, String controllerName, String actionName, String failureMessage)
    {
        SimplePostCommand command = new SimplePostCommand(controllerName, actionName);
        Connection connection = WebTestHelper.getRemoteApiConnection();

        try
        {
            command.execute(connection, folderPath);
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException(failureMessage, e);
        }
    }

    @LogMethod(quiet = true)
    public int setAuthenticationParameter(String parameter, boolean enabled)
    {
        return getHttpResponse(buildURL("login", "setAuthenticationParameter", Map.of("parameter", parameter, "enabled", String.valueOf(enabled))), "POST").getResponseCode();
    }

    public ProjectMenu projectMenu()
    {
        return new ProjectMenu(getDriver());
    }

    public SiteNavBar navBar()
    {
        return new SiteNavBar(getDriver());
    }

    /**
     * @deprecated Use {@link ProjectMenu#open}
     */
    @Deprecated
    public void openProjectMenu()
    {
        projectMenu().open();
    }

    public void clickProject(String project)
    {
        clickProject(project, true);
    }

    public void clickProject(String project, boolean assertDestination)
    {
        projectMenu().navigateToProject(project);
        // After clicking menu item mouse could be left in a position that would be over an element that could have a pop-up.
        mouseOut();
        if (assertDestination)
        {
            acceptTermsOfUse(null, true);
            assertEquals("In wrong project", project.toLowerCase(), getCurrentContainer().toLowerCase());
        }
    }

    public WebElement openFolderMenu()
    {
        return projectMenu().expandProjectFully(getCurrentProject());
    }

    public void clickFolder(String folder)
    {
        projectMenu().navigateToFolder(getCurrentProject(), folder);
    }

    public void navigateToFolder(String project, String folderName)
    {
        projectMenu().navigateToFolder(project, folderName);
    }

    public void impersonateGroup(String group, boolean isSiteGroup)
    {
        navBar().userMenu().impersonateGroup(group, isSiteGroup);
    }

    public void impersonateRole(String role)
    {
        impersonateRoles(role);
    }

    public void impersonateRoles(String oneRole, String... roles)
    {
        navBar().userMenu().impersonateRoles(oneRole, roles);
    }

    public void impersonate(String fakeUser)
    {
        navBar().userMenu().impersonate(fakeUser);
    }

    @Deprecated
    public void stopImpersonatingRole()
    {
        stopImpersonating();
    }

    @Deprecated
    public void stopImpersonatingGroup()
    {
        stopImpersonating();
    }

    public void stopImpersonating()
    {
        stopImpersonating(true);
    }

    /**
     * Stop impersonating user
     * @param goHome go to Server Home or return to page where impersonation started
     */
    public void stopImpersonating(boolean goHome)
    {
        navBar().stopImpersonating();
        if (goHome)
            goToHome();
    }

    /**
     * Stop impersonating user
     * @param goHome go to Server Home or return to page where impersonation started
     */
    public void stopImpersonatingWithUnloadAlert(boolean goHome)
    {
        navBar().stopImpersonatingWithUnloadAlert();
        if (goHome)
            goToHome();
    }

    /**
     * Impersonate a user and perform some action.
     * Stops impersonating and returns to initial page when complete.
     * @param email User to impersonate
     * @param action Runnable to invoke while impersonating
     */
    public void doAsUser(String email, Runnable action)
    {
        pushLocation();
        impersonate(email);
        action.run();
        stopImpersonating(false);
        popLocation();
    }

    public void goToHome()
    {
        beginAtAcceptingAlerts(buildURL("project", "home", "begin"));
        waitFor(this::onLabKeyPage, "Home project didn't seem to load. JavaScript 'LABKEY' namespace not found.", 10000);
    }

    public void clickPortalTab(String tabText)
    {
        new PortalHelper(this).activateTab(tabText);
    }

    /**
     * @deprecated Use {@link #clickButton(String)} or {@link #submit(Locator)}
     */
    @Deprecated
    public void submit()
    {
        WebElement form = Locators.bodyPanel().append("//form").findElement(getDriver());
        doAndWaitForPageToLoad(form::submit);
    }

    public void submit(Locator formLocator)
    {
        WebElement form = formLocator.findElement(getDriver());
        doAndWaitForPageToLoad(form::submit);
    }

    protected SelectRowsResponse executeSelectRowCommand(String schemaName, String queryName, ContainerFilter containerFilter, String path, @Nullable List<Filter> filters)
    {
        return executeSelectRowCommand(schemaName, queryName, containerFilter, path, filters, List.of("*"));
    }

    protected SelectRowsResponse executeSelectRowCommand(String schemaName, String queryName, ContainerFilter containerFilter,
                                                         String path, @Nullable List<Filter> filters, @Nullable List<String> requestedColumns)
    {
        SelectRowsCommand selectCmd = new SelectRowsCommand(schemaName, queryName);
        selectCmd.setMaxRows(-1);
        selectCmd.setContainerFilter(containerFilter);
        selectCmd.setColumns(requestedColumns);
        if (filters != null)
            selectCmd.setFilters(filters);

        return executeSelectRowCommand(path, selectCmd);
    }

    protected SelectRowsResponse executeSelectRowCommand(String containerPath, SelectRowsCommand command)
    {
        try
        {
            return command.execute(createDefaultConnection(), containerPath);
        }
        catch (CommandException | IOException e)
        {
            throw new RuntimeException(e);
        }
    }

    // Returns the text contents of every "Status" cell in the pipeline StatusFiles grid
    public List<String> getPipelineStatusValues()
    {
        PipelineStatusTable status = new PipelineStatusTable(this);
        try
        {
            return status.getColumnDataAsText("Status");
        }
        catch (StaleElementReferenceException retry) // Page auto-refreshes
        {
            return status.getColumnDataAsText("Status");
        }
    }

    // Returns count of "COMPLETE" and "ERROR"
    private int getFinishedCount(List<String> statusValues)
    {
        List<String> finishedStates = new ArrayList<>(Arrays.asList("COMPLETE", "ERROR", "CANCELLED"));
        if (statusValues.contains("ERROR"))
            finishedStates.add("SPLIT WAITING"); // Split jobs never "finish" if subjobs have errors
        return (int) statusValues.stream().filter(finishedStates::contains).count();
    }

    public void waitForPipelineJobsToComplete(final int finishedJobsExpected, final boolean expectError)
    {
        waitForPipelineJobsToComplete(finishedJobsExpected, null, expectError);
    }

    public void waitForPipelineJobsToComplete(final int finishedJobsExpected, final String description, final boolean expectError)
    {
        waitForPipelineJobsToComplete(finishedJobsExpected, description, expectError, BaseWebDriverTest.MAX_WAIT_SECONDS * 1000);
    }

    /**
     * Wait for all in-progress pipeline jobs to finish, then assert the quantity and lack of or presence of an error
     * @param finishedJobsExpected Exact number of jobs to expect
     * @param description "Description" field for at least one of the finished jobs (Not currently a strict check)
     * @param expectError If true, at least one job must have an ERROR state; otherwise all must be COMPLETE
     * @param timeoutMilliseconds Maximum time to wait for pipeline jobs to finish (default 10 minutes)
     */
    @LogMethod
    public void waitForPipelineJobsToComplete(@LoggedParam final int finishedJobsExpected, @LoggedParam final String description, final boolean expectError, long timeoutMilliseconds)
    {
        final List<String> statusValues = waitForPipelineJobsToFinish(finishedJobsExpected, Duration.ofMillis(timeoutMilliseconds));

        if (expectError)
            assertTrue("Did not find expected pipeline error.", statusValues.contains("ERROR"));
        else
            assertFalse("Found unexpected pipeline error.", statusValues.contains("ERROR"));

        if (description != null)
        {
            DataRegionTable status = new DataRegionTable("StatusFiles", getDriver());
            final List<String> actualDescriptions = status.getColumnDataAsText("Description");
            if (actualDescriptions.parallelStream().noneMatch(desc -> desc.contains(description)))
            {
                log("WARNING: Did not find a job with expected description: " + description); // TODO: change to fail state?
            }
        }
    }

    public List<String> waitForPipelineJobsToFinish(@LoggedParam int jobsExpected)
    {
        return waitForPipelineJobsToFinish(jobsExpected, Duration.ofSeconds(BaseWebDriverTest.MAX_WAIT_SECONDS));
    }

    /**
     * Wait until pipeline UI shows that all jobs have finished then assert the quantity
     * @param jobsExpected Exact number of jobs to expect
     * @param timeout {@link Duration} to wait for pipeline jobs to finish (default 10 minutes)
     * @return {@link List} of status values for all pipeline jobs
     */
    @LogMethod
    private List<String> waitForPipelineJobsToFinish(@LoggedParam int jobsExpected, @LoggedParam Duration timeout)
    {
        log("Waiting for " + jobsExpected + " pipeline jobs to finish");
        Timer timer = new Timer(timeout);
        List<String> statusValues = waitForRunningPipelineJobs(timeout.toMillis());
        while (statusValues.size() < jobsExpected && !timer.isTimedOut())
        {
            sleep(1000);
            refresh();
            statusValues = waitForRunningPipelineJobs(timer.timeRemaining().toMillis());
        }
        assertEquals("Did not find correct number of finished pipeline jobs.", jobsExpected, getFinishedCount(statusValues));
        return statusValues;
    }

    /**
     * Wait until pipeline UI shows that all jobs have finished
     * If the timeout is exceeded and one of the pipeline jobs is in a "WAIT" state, we show the pipeline status grid
     * filtered to ALL_FOLDERS and exclude and finished or waiting jobs to get more informative failure information
     * @param timeoutMilliseconds Maximum time to wait for pipeline jobs to finish (default 10 minutes)
     * @return {@link List} of status values for all pipeline jobs
     */
    @LogMethod
    public List<String> waitForRunningPipelineJobs(long timeoutMilliseconds)
    {
        List<String> statusValues = getPipelineStatusValues();
        long start = System.currentTimeMillis();
        while (statusValues.size() > getFinishedCount(statusValues) && System.currentTimeMillis() - start < timeoutMilliseconds)
        {
            log("[" + StringUtils.join(statusValues,",") + "]");
            log("Waiting for " + (statusValues.size() - getFinishedCount(statusValues)) + " job(s) to complete...");
            sleep(1000);
            refresh();
            statusValues = getPipelineStatusValues();
        }
        log("Final: [" + StringUtils.join(statusValues,",") + "]");

        boolean waitingJobs = statusValues.stream().anyMatch(status -> status.contains("WAIT"));
        if (waitingJobs)
        {
            log("WARNING: Pipeline appears stalled. Showing all unfinished jobs.");
            PipelineStatusTable pipelineStatusTable = new PipelineStatusTable(this);
            pipelineStatusTable.setContainerFilter(DataRegionTable.ContainerFilterType.ALL_FOLDERS);
            addUrlParameter(pipelineStatusTable.getDataRegionName() + ".Status~notin=COMPLETE;CANCELLED;ERROR&" +
                    pipelineStatusTable.getDataRegionName() + ".Status~doesnotcontain=WAIT");
            final List<String> descriptions = pipelineStatusTable.getColumnDataAsText("Description");
            fail("Timed out waiting for pipeline job to start. Waiting on " + (descriptions.isEmpty() ? "<unknown>" : descriptions));
        }
        assertEquals("Running pipeline jobs were found. Timeout: " + timeoutMilliseconds + "ms", 0, statusValues.size() - getFinishedCount(statusValues));

        return statusValues;
    }

    public List<String> waitForRunningPipelineJobs(boolean expectError, long timeoutMilliseconds)
    {
        List<String> statusValues = waitForRunningPipelineJobs(timeoutMilliseconds);
        if (expectError)
            assertTrue("Didn't find expected pipeline error", statusValues.contains("ERROR"));
        else
            assertFalse("Found unexpected pipeline error", statusValues.contains("ERROR"));
        return statusValues;
    }

    @LogMethod
    protected void deletePipelineJob(@LoggedParam String jobDescription, @LoggedParam boolean deleteRuns)
    {
        deletePipelineJob(jobDescription, deleteRuns, false);
    }

    protected void deleteAllPipelineJobs() {
        goToModule("Pipeline");
        PipelineStatusTable table = new PipelineStatusTable(this);
        table.deleteAllPipelineJobs();
    }

    @LogMethod
    protected void deletePipelineJob(@LoggedParam String jobDescription, @LoggedParam boolean deleteRuns, @LoggedParam boolean descriptionStartsWith)
    {
        goToModule("Pipeline");

        PipelineStatusTable table = new PipelineStatusTable(this);
        int tableJobRow = table.getJobRow(jobDescription, descriptionStartsWith);
        assertNotEquals("Failed to find job rowid", -1, tableJobRow);
        table.checkCheckbox(tableJobRow);
        table.clickHeaderButton("Delete");
        assertElementPresent(Locator.linkContainingText(jobDescription));
        if (deleteRuns && isElementPresent(Locator.id("deleteRuns")))
            checkCheckbox(Locator.id("deleteRuns"));
        clickButton("Confirm Delete");
    }

    public String getConversionErrorMessage(Object value, String fieldName, Class<?> targetClass)
    {
        return getConversionErrorMessage(value, fieldName, targetClass, true, false);
    }

    // Note: Keep in sync with ConvertHelper.getStandardConversionErrorMessage()
    // Example: "Could not convert value '2.34' (Double) for Boolean field 'Medical History.Dep Diagnosed in Last 18 Months'"
    public String getConversionErrorMessage(Object value, String fieldName, Class<?> targetClass, boolean useUSDateParsing, boolean withoutSingleQuotes)
    {
        String errorMessage;
        String fieldType = targetClass.getSimpleName();
        String quote = withoutSingleQuotes ? "" : "'";

        // Issue 50768: Need a better error message if date value is not in the expected format.
        if (fieldType.equalsIgnoreCase("date") || fieldType.equalsIgnoreCase("datetime") || fieldType.equalsIgnoreCase("timestamp"))
        {
            String parsingMode = useUSDateParsing ? "U.S. date parsing (MDY)" : "Non-U.S. date parsing (DMY)";
            errorMessage = quote + value + quote + " is not a valid " + fieldType + " for " + quote + fieldName + quote + " using " + parsingMode;
        }
        else
        {
            errorMessage = "Could not convert value " + quote + value + quote + " (" + value.getClass().getSimpleName() + ") for " + fieldType + " field " + quote + fieldName + quote;
        }

        return errorMessage;
    }

    protected ProductKey getProductConfiguration() throws IOException, CommandException
    {
        SimpleGetCommand command = new SimpleGetCommand("admin", "productFeature");
        var resp = command.execute(createDefaultConnection(), "/");
        String keyString = resp.getProperty("productKey");
        if (keyString == null)
            return null;

        return ProductKey.valueOf(keyString);
    }

    protected ProductKey setProductConfigurationViaApi(@Nullable ProductKey productKey) throws IOException, CommandException
    {
        ProductKey existing = getProductConfiguration();
        log("Setting product key to " + (productKey == null ? "null" : productKey));
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("productKey", productKey == null ? null : productKey.toString());

        SimplePostCommand command = new SimplePostCommand("admin", "productfeature");
        command.setParameters(parameters);
        var resp = command.execute(createDefaultConnection(), "/");
        if (resp.getStatusCode() == 200)
            log("Successfully updated product key.");
        else
            throw new CommandException("Failed to set product key.");
        return existing;
    }

    /**
     * Goes to the Admin / Product Configuration page and selects the designated product. Will navigate back to current URL.
     *
     */
    protected void setProductConfiguration(ProductKey productKey)
    {
        if (productKey == null)
            return;

        String currentUrl = getCurrentRelativeURL();

        goToAdminConsole();
        clickAndWait(Locator.linkWithText("product configuration"));
        RadioButton radioButton = new RadioButton.RadioButtonFinder().withValue(productKey.name()).find(getDriver());
        radioButton.check();

        beginAt(currentUrl);
    }
}
