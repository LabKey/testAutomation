/*
 * Copyright (c) 2022-2026 LabKey Corporation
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

import org.labkey.remoteapi.CommandException;
import org.labkey.remoteapi.Connection;
import org.labkey.test.WebDriverWrapper;
import org.labkey.test.WebTestHelper;

import java.io.IOException;

import static org.labkey.test.util.TestLogger.log;

public class TestUser
{
    private WebDriverWrapper _test;
    private final String _email;
    private Integer _userId;
    private String _password;
    private APIUserHelper _apiUserHelper;
    private Connection _impersonationConnection;

    public TestUser(String email)
    {
        _email = email;
    }

    /**
     * Creates the user immediately via the API, and stores the createUserResponse to hang on to data like
     * the user's userId
     */
    public TestUser create(WebDriverWrapper test)
    {
        _test = test;
        _apiUserHelper = new APIUserHelper(_test);
        _userId = _apiUserHelper.createUser(_email).getUserId();
        _impersonationConnection = null;
        _password = null;
        return this;
    }

    /**
     * Gets info for an already existing user
     */
    public TestUser load(WebDriverWrapper test)
    {
        _test = test;
        _apiUserHelper = new APIUserHelper(_test);
        _userId = _apiUserHelper.getUserId(_email);
        _impersonationConnection = null;
        _password = PasswordUtil.getPassword();
        return this;
    }

    public void deleteUser()
    {
        getApiUserHelper().deleteUsers(false, _email);
    }

    public Integer getUserId()
    {
        if (_userId == null)
        {
            throw new IllegalStateException("User" + _email + " has not yet been created");
        }
        return _userId;
    }

    public String getEmail()
    {
        return _email;
    }

    public String getUserDisplayName()
    {
        return getApiUserHelper().getDisplayNameForEmail(getEmail());
    }

    /**
     * Set the initial password for a newly created user. Uses the reset link emailed to the user.
     * Stores the password in the bean for later use.
     *  Note: this can only be done once for a given user account
     * @return The current instance
     * @see #getPassword()
     */
    public TestUser setInitialPassword()
    {
        if (_password == null)  // if null, this is the initial password - we can use the UI to set it now
        {
            _password = _apiUserHelper.setInitialPassword(_userId);
        }
        else
        {
            throw new IllegalStateException("User " +_email+ "has already selected a password.");
        }
        return this;
    }

    /**
     * Uses the UI to reset the randomly-generated password a user gets when created, by following the reset link they'll
     * receive in mail. Also stores the provided password in the bean for later use.
     *  Note: this can only be done once for a given user account
     * @param password  The password (ignored)
     * @return  The current instance
     * @deprecated There is no need to specify a particular password for most test scenarios.
     *  Such scenarios should not use this class.
     * @see #setInitialPassword()
     */
    @Deprecated (since = "24.6")
    public TestUser setPassword(String password)
    {
        return setInitialPassword();
    }

    public String getPassword()
    {
        if (_password == null)
        {
            throw new IllegalStateException("Password has not been set for user: " + _email);
        }
        return _password;
    }

    /**
     * Create a non-impersonating API connection for the user.
     * @return new Connection
     */
    public Connection getUserConnection()
    {
        return new Connection(WebTestHelper.getBaseURL(), getEmail(), getPassword());
    }

    public TestUser addPermission(String role, String containerPath)
    {
        new ApiPermissionsHelper(getWrapper()).addMemberToRole(getEmail(), role, PermissionsHelper.MemberType.user, containerPath);

        return this;
    }

    public Connection impersonate() throws IOException, CommandException
    {
        return impersonate(false);
    }

    /**
     * Impersonate the given test user.
     *
     * @param refresh If the test is already within the App and isn't reloading the page via navigation, the LABKEY.user object will be out of sync with the newly impersonated user so a page refresh will help.
     * @return impersonation connection
     */
    public Connection impersonate(boolean refresh) throws IOException, CommandException
    {
        log("Begin impersonating as user: " + getEmail());
        _impersonationConnection = getWrapper().createDefaultConnection();
        _impersonationConnection.impersonate(getEmail());

        if (refresh)
            getWrapper().refresh();

        return _impersonationConnection;
    }

    public void stopImpersonating() throws IOException, CommandException
    {
        stopImpersonating(false);
    }

    /**
     * Stop impersonating the test user.
     * @param refresh If the test is already within the App and isn't reloading the page via navigation, the LABKEY.user object will be out of sync with the newly impersonated user so a page refresh will help
     */
    public void stopImpersonating(boolean refresh) throws IOException, CommandException
    {
        if (_impersonationConnection == null)
        {
            throw new IllegalStateException("User " + _email + " has no impersonating connection. Impersonate using 'TestUser.impersonate'");
        }

        log("Stop impersonating uer " + getEmail());
        _impersonationConnection.stopImpersonating();
        _impersonationConnection = null;

        if (refresh)
            getWrapper().refresh();
    }

    public void doWhileImpersonating(ThrowingConsumer<Connection> action) throws Exception
    {
        doWhileImpersonating(action, false);
    }

    public void doWhileImpersonating(ThrowingConsumer<Connection> action, boolean refresh) throws Exception
    {
        impersonate(refresh);
        action.accept(_impersonationConnection);
        stopImpersonating(refresh);
    }

    private APIUserHelper getApiUserHelper()
    {
        if (_apiUserHelper == null)
        {
            throw new IllegalStateException("create() must be called on this instance before attempting to reference _apiUserHelper");
        }
        return _apiUserHelper;
    }

    /**
     * checks _test for null and if so, throws
     */
    private WebDriverWrapper getWrapper()
    {
        if (_test == null)
        {
            throw new IllegalStateException("create() must be called on this instance before attempting to reference _test");
        }
        return _test;
    }

    @Override
    public String toString()
    {
        return getEmail();
    }
}
