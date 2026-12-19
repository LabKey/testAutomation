/*
 * Copyright (c) 2018-2026 LabKey Corporation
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
package org.labkey.test.util.core.webdav;

import com.github.sardine.Sardine;
import com.github.sardine.SardineFactory;
import org.apache.commons.lang3.RandomStringUtils;
import org.apache.commons.lang3.StringUtils;
import org.labkey.remoteapi.CommandException;
import org.labkey.remoteapi.Connection;
import org.labkey.test.TestProperties;
import org.labkey.test.WebTestHelper;
import org.labkey.test.util.EscapeUtil;
import org.labkey.test.util.LogMethod;
import org.labkey.test.util.LoggedParam;
import org.labkey.test.util.PasswordUtil;
import org.labkey.test.util.TestLogger;
import org.labkey.test.util.TestUser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Random;

public class WebDavUtils
{
    private static final Random random = new Random();

    private WebDavUtils()
    {
        /* Utility class */
    }

    /**
     * Create a Sardine WebDav connection. Use a session key while impersonating
     * @param user TestUser to impersonate
     */
    public static Sardine beginSardineImpersonating(TestUser user) throws IOException, CommandException
    {
        // Impersonation clears the session; impersonate before creating session key
        Connection impersonated = user.impersonate();
        String sessionKey = WebTestHelper.createSessionKey(impersonated);
        return SardineFactory.begin(WebTestHelper.API_KEY, sessionKey);
    }

    /**
     * Create a Sardine WebDav connection. Use a session key
     * @param user User email
     */
    public static Sardine beginSardine(String user)
    {
        if (TestProperties.isTrialServer())
        {
            String sessionKey = WebTestHelper.createSessionKey(user);
            return SardineFactory.begin(WebTestHelper.API_KEY, sessionKey);
        }
        else
        {
            return SardineFactory.begin(user, PasswordUtil.getPassword());
        }
    }

    /**
     * @param containerPath e.g. "Test Project/subfolder"
     * @param webDavDir e.g. "@files" or "@pipeline"
     * @return https://localhost:8080/labkey/_webdav/Test%20Project/subfolder/@files/
     */
    public static String buildBaseWebDavUrl(String containerPath, String webDavDir)
    {
        return WebTestHelper.getBaseURL() + "/_webdav/"
                + EscapeUtil.encodeUriPath(StringUtils.strip(containerPath, "/")) + "/"
                + StringUtils.strip(webDavDir, "/") + "/";
    }

    public static String buildBaseWebDavUrl(String containerPath)
    {
        return buildBaseWebDavUrl(containerPath, "@files");
    }

    public static String buildBaseWebfilesUrl(String containerPath)
    {
        return WebTestHelper.getBaseURL() + "/_webfiles/"
                + EscapeUtil.encodeUriPath(StringUtils.strip(containerPath, "/")) + "/";
    }

    @LogMethod
    public static void putRandomBytes(Sardine sardine, @LoggedParam String davUrlPrefix, @LoggedParam int fileCount, int fileSize) throws IOException
    {
        TestLogger.log("Uploading files to: " + davUrlPrefix);
        int progressFrequency = Math.max(10, fileCount / 10);
        for (int i = 1; i <= fileCount; i++)
        {
            String fileName = "random_" + i + ".bin";
            if (i % progressFrequency == 0 || i == fileCount)
                TestLogger.log("Upload progress: " + i + "/" + fileCount);
            putRandomBytes(sardine, davUrlPrefix + fileName, fileSize);
        }
    }

    @LogMethod
    public static void putRandomBytes(Sardine sardine, @LoggedParam String fullDavUrl, int fileSize) throws IOException
    {
        byte[] fileBytes = new byte[fileSize];
        random.nextBytes(fileBytes);
        sardine.put(fullDavUrl, fileBytes);
    }

    @LogMethod
    public static void putRandomAlphanumeric(Sardine sardine, @LoggedParam String fullDavUrl, int fileSize) throws IOException
    {
        String random = RandomStringUtils.randomAlphanumeric(fileSize);
        sardine.put(fullDavUrl, random.getBytes(StandardCharsets.UTF_8));
    }
}
