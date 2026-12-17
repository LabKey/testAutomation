/*
 * Copyright (c) 2024-2026 LabKey Corporation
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

import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.entity.UrlEncodedFormEntity;
import org.apache.hc.core5.http.message.BasicNameValuePair;
import org.labkey.remoteapi.CommandException;
import org.labkey.remoteapi.CommandResponse;
import org.labkey.remoteapi.Connection;
import org.labkey.remoteapi.GuestCredentialsProvider;
import org.labkey.remoteapi.PostCommand;
import org.labkey.remoteapi.SimpleGetCommand;
import org.labkey.remoteapi.SimplePostCommand;
import org.labkey.test.LabKeySiteWrapper;
import org.labkey.test.TestProperties;
import org.labkey.test.WebDriverWrapper;
import org.labkey.test.WebTestHelper;
import org.labkey.test.util.login.AuthenticationAPIUtils;
import org.labkey.test.util.search.SearchAdminAPIHelper;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.labkey.test.WebTestHelper.getBaseURL;
import static org.labkey.test.WebTestHelper.getRemoteApiConnection;
import static org.labkey.test.util.PermissionsHelper.GUESTS_GROUP;
import static org.labkey.test.util.PermissionsHelper.MemberType.siteGroup;
import static org.labkey.test.util.PermissionsHelper.READER_ROLE;
import static org.labkey.test.util.login.AuthenticationAPIUtils.ALLOW_GUEST_ACCESS;

/**
 * Bootstrap a server without the initial user validation done by {@link LabKeySiteWrapper#signIn()}
 */
public class ApiBootstrapHelper
{
    public ApiBootstrapHelper() { }

    public void ensureBootstrapped()
    {
        waitForStartup();
        if (!isInitialUserCreated())
        {
            createInitialUser();
            waitForBootstrap();
            new APIUserHelper(this::createDefaultConnection).setInjectionDisplayName(PasswordUtil.getUsername());
            /*
                    Waiting for search service to boot up
                    Issue 50601: PDF indexing is slow on first file after server startup on Windows
            */
            SearchAdminAPIHelper.waitForSearchServiceBootstrap(createDefaultConnection());
            legacyGuestUserBootstrap();
        }
        else
        {
            TestLogger.log("Initial user is already created. Nothing to do.");
        }
    }

    /**
     * Conditionally enable legacy guest user; enabled and read permission for 'home' and 'home/support'
     * Only if 'webtest.legacyGuestUserBootstrap = true'
     */
    public void legacyGuestUserBootstrap()
    {
        if (TestProperties.getBooleanProperty("webtest.legacyGuestUserBootstrap", false))
        {
            AuthenticationAPIUtils.setAuthenticationParameter(ALLOW_GUEST_ACCESS, true, createDefaultConnection());
            ApiPermissionsHelper apiPermissionsHelper = new ApiPermissionsHelper("/");
            apiPermissionsHelper.addMemberToRole(GUESTS_GROUP, READER_ROLE, siteGroup, "home");
            apiPermissionsHelper.addMemberToRole(GUESTS_GROUP, READER_ROLE, siteGroup, "home/support");
        }
    }

    @LogMethod
    private void waitForStartup()
    {
        Connection cn = new Connection(getBaseURL(), new GuestCredentialsProvider());
        SimpleGetCommand command = new SimpleGetCommand("admin", "healthCheck");
        Exception lastException = null;

        Timer timer = new Timer(Duration.ofMinutes(5));
        Duration timeOfLastLog = null;
        do
        {
            if (timeOfLastLog == null || timer.elapsed().minus(timeOfLastLog).compareTo(Duration.ofSeconds(10)) > 0)
            {
                timeOfLastLog = timer.elapsed();
                StringBuilder msg = new StringBuilder("Waiting for server to finish starting up.");
                if (lastException != null)
                {
                    msg.append(" [").append(lastException.getMessage()).append("]");
                }
                TestLogger.log(msg.toString());
            }
            try
            {
                CommandResponse response = command.execute(cn, null);
                if ((Boolean) response.getParsedData().getOrDefault("healthy", false))
                {
                    return;
                }
            }
            catch (CommandException | IOException e)
            {
                lastException = e;
            }
            WebDriverWrapper.sleep(500);
        } while (!timer.isTimedOut());

        throw new RuntimeException("Server not done starting up.", lastException);
    }

    @LogMethod
    private boolean isInitialUserCreated()
    {
        Connection cn = new Connection(getBaseURL(), new GuestCredentialsProvider());
        SimplePostCommand command = new SimplePostCommand("admin", "configurationSummary");

        try
        {
            command.execute(cn, null);
            return false; // ConfigurationSummaryAction is accessible by guest only before initial user is created.
        }
        catch (IOException | CommandException e)
        {
            if (e instanceof CommandException && ((CommandException)e).getStatusCode() == 401)
            {
                return true;
            }
            else
            {
                throw new RuntimeException(e);
            }
        }
    }

    @LogMethod
    private void createInitialUser()
    {
        Connection cn = new Connection(getBaseURL(), new GuestCredentialsProvider());
        CreateInitialUserCommand initialUserCommand = new CreateInitialUserCommand();

        try
        {
            initialUserCommand.execute(cn, null);
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException("Failed to create initial user.", e);
        }
    }

    @LogMethod
    private void waitForBootstrap()
    {
        Connection cn = WebTestHelper.getRemoteApiConnection(false);
        SimpleGetCommand command = new SimpleGetCommand("admin", "startupStatus");
        Exception lastException = null;

        Timer timer = new Timer(Duration.ofMinutes(5));
        do
        {
            try
            {
                CommandResponse response = command.execute(cn, null);
                if ((Boolean) response.getParsedData().getOrDefault("startupComplete", false))
                {
                    return;
                }
            }
            catch (CommandException | IOException e)
            {
                lastException = e;
            }
        }
        while (!timer.isTimedOut());

        throw new RuntimeException("Server didn't finish starting.", lastException);
    }

    public Connection createDefaultConnection()
    {
        return getRemoteApiConnection(false);
    }
}

class CreateInitialUserCommand extends PostCommand<CommandResponse>
{
    public CreateInitialUserCommand()
    {
        super("login", "initialUser");
    }

    protected List<BasicNameValuePair> getPostData()
    {
        List<BasicNameValuePair> postData = new ArrayList<>();
        postData.add(new BasicNameValuePair("email", PasswordUtil.getUsername()));
        postData.add(new BasicNameValuePair("password", PasswordUtil.getPassword()));
        postData.add(new BasicNameValuePair("password2", PasswordUtil.getPassword()));

        return postData;
    }

    @Override
    protected HttpPost createRequest(URI uri)
    {
        // InitialUserAction is not a real API action, so we POST form data instead of JSON
        HttpPost request = new HttpPost(uri);
        request.setEntity(new UrlEncodedFormEntity(getPostData()));
        return request;
    }
}
