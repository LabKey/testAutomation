/*
 * Copyright (c) 2012-2026 LabKey Corporation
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

package org.labkey.test.tests;

import com.github.sardine.DavResource;
import com.github.sardine.Sardine;
import com.github.sardine.impl.SardineException;
import org.apache.hc.core5.http.HttpStatus;
import org.junit.Assume;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.junit.function.ThrowingRunnable;
import org.labkey.test.BaseWebDriverTest;
import org.labkey.test.Locator;
import org.labkey.test.TestProperties;
import org.labkey.test.TestTimeoutException;
import org.labkey.test.WebTestHelper;
import org.labkey.test.categories.Daily;
import org.labkey.test.pages.core.admin.ConfigureFileSystemAccessPage;
import org.labkey.test.pages.files.WebDavPage;
import org.labkey.test.pages.files.WebFilesHtmlViewPage;
import org.labkey.test.util.LogMethod;
import org.labkey.test.util.LoggedParam;
import org.labkey.test.util.PasswordUtil;
import org.labkey.test.util.SimpleHttpRequest;
import org.labkey.test.util.SimpleHttpResponse;
import org.labkey.test.util.SiteSettingsHelper;
import org.labkey.test.util.TestUser;
import org.labkey.test.util.core.webdav.WebDavUploadHelper;
import org.labkey.test.util.core.webdav.WebDavUrlFactory;
import org.labkey.test.util.core.webdav.WebDavUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.labkey.test.util.SiteSettingsHelper.ALLOW_SESSION_KEYS;

@Category(Daily.class)
@BaseWebDriverTest.ClassTimeout(minutes = 4)
public class WebDavTest extends BaseWebDriverTest
{
    private static final String TEXT = """
        Four score and seven years ago our fathers brought forth on this continent a new nation, conceived in liberty, and dedicated to the proposition that all men are created equal.
        Now we are engaged in a great civil war, testing whether that nation, or any nation, so conceived and so dedicated, can long endure. We are met on a great battle-field of that war. We have come to dedicate a portion of that field, as a final resting place for those who here gave their lives that that nation might live. It is altogether fitting and proper that we should do this.
        But, in a larger sense, we can not dedicate, we can not consecrate, we can not hallow this ground. The brave men, living and dead, who struggled here, have consecrated it, far above our poor power to add or detract. The world will little note, nor long remember what we say here, but it can never forget what they did here. It is for us the living, rather, to be dedicated here to the unfinished work which they who fought here have thus far so nobly advanced. It is rather for us to be here dedicated to the great task remaining before us-that from these honored dead we take increased devotion to that cause for which they gave the last full measure of devotion-that we here highly resolve that these dead shall not have died in vain-that this nation, under God, shall have a new birth of freedom-and that government of the people, by the people, for the people, shall not perish from the earth.""";

    private static final String SCRIPT_SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>";
    private static final String CLEAN_SVG = "<svg xmlns=\"http://www.w3.org/2000/svg\"><rect width=\"1\" height=\"1\"/></svg>";
    private static final String SCRIPT_HTML = "<html><body><p onclick=\"alert(1)\">x</p></body></html>";
    private static final String CLEAN_HTML = "<html><body><p>x</p></body></html>";
    private static final TestUser EDITOR = new TestUser("editor@webdavtest.test");

    private final String OTHER_PROJECT = "WebFileCache Project";
    private final String baseWebDavUrl = WebDavUtils.buildBaseWebDavUrl(getProjectName(), "@files/");
    private final String baseWebFilesUrl = WebDavUtils.buildBaseWebfilesUrl(getProjectName());

    // Static so a setting changed in one test method is restored by doCleanup on a later instance
    private static final SiteSettingsHelper SITE_SETTINGS = new SiteSettingsHelper();

    @Override
    protected String getProjectName()
    {
        return "WebDavTest Project" + TRICKY_CHARACTERS_FOR_PROJECT_NAMES;
    }

    @BeforeClass
    public static void setupProject()
    {
        WebDavTest init = getCurrentTest();
        init.doSetup();
    }

    private void doSetup()
    {
        _containerHelper.createProject(getProjectName(), null);
        EDITOR.create(this)
            .addPermission("Editor", getProjectName());

        // Session keys are already enabled on trial servers but attempting to enable them throws a 403
        if (!TestProperties.isTrialServer())
        {
            SITE_SETTINGS.setSetting(ALLOW_SESSION_KEYS, true);
        }
    }

    protected String getFirstExpectedFile()
    {
        return "@files";
    }

    protected boolean isCloudTest()
    {
        return false;
    }

    @Before
    public void cleanFiles()
    {
        goToProjectHome();
        goToModule("FileContent");
        _fileBrowserHelper.deleteAll();
    }

    @Test
    public void testWebDav() throws Exception
    {
        final String testURL = baseWebDavUrl;
        final String fileName = "testfile_wd.txt";

        Set<String> expectedFiles = new HashSet<>();
        expectedFiles.add(getFirstExpectedFile());

        beginAt(testURL + "?listing=html");
        assertTextNotPresent("testfile");
        assertElementPresent(Locator.linkWithText("_webdav/"));

        Sardine sardine = WebDavUtils.beginSardine(PasswordUtil.getUsername());
        List<String> names = _listNames(sardine, testURL);
        assertEquals("Initial webdav listing", expectedFiles, new HashSet<>(names));

        sardine.put(testURL + fileName, TEXT.getBytes(StandardCharsets.UTF_8));
        expectedFiles.add(fileName);
        refresh();
        assertTextPresent(fileName);
        names = _listNames(sardine,testURL);
        assertEquals("Webdav listing after upload", expectedFiles, new HashSet<>(names));

        // TODO test search

        waitForIdle();
        deleteFile(sardine, testURL + fileName);
        expectedFiles.remove(fileName);

        refresh();
        assertTextNotPresent(fileName);
        names = _listNames(sardine,testURL);
        assertEquals("Webdav listing after deleting file", expectedFiles, new HashSet<>(names));

        verifyExpected404(sardine, testURL);
    }

    /**
     * Regression Test -- 21936: return SC_BAD_REQUEST instead of IllegalArgumentException for bad request
     */
    @Test
    public void testBadUrlResponse() throws Exception
    {
        SimpleHttpRequest request = new SimpleHttpRequest(baseWebDavUrl + "?uf=%uf");
        SimpleHttpResponse response = request.getResponse();
        assertEquals("Wrong response for unparsable parameter", HttpStatus.SC_BAD_REQUEST, response.getResponseCode());
    }

    // GH Issue 1972
    @Test
    public void testScriptCheck() throws Exception
    {
        Sardine editor = WebDavUtils.beginSardineImpersonating(EDITOR);
        WebDavUploadHelper dav = new WebDavUploadHelper(WebDavUrlFactory.webDavUrlFactory(getProjectName()), editor);

        log("Verify HTML and SVG containing script can't be uploaded");
        assertForbidden(dav, "script.svg", () -> dav.putText("script.svg", SCRIPT_SVG));
        assertForbidden(dav, "script.html", () -> dav.putText("script.html", SCRIPT_HTML));

        log("Verify HTML and SVG without script can be uploaded");
        dav.putText("clean.svg", CLEAN_SVG);
        dav.putText("clean.html", CLEAN_HTML);

        log("Verify move and copy can't turn a file into HTML or SVG");
        dav.putText("script.txt", SCRIPT_SVG);
        assertForbidden(dav, "moved.svg", () -> editor.move(dav.getUrl("script.txt"), dav.getUrl("moved.svg")));
        assertForbidden(dav, "copied.svg", () -> editor.copy(dav.getUrl("script.txt"), dav.getUrl("copied.svg")));
        assertForbidden(dav, "copied.html", () -> editor.copy(dav.getUrl("script.txt"), dav.getUrl("copied.html")));
        assertTrue("Source of refused move should remain", dav.fileExists("script.txt"));

        log("Verify move and copy that keep the file type are allowed");
        editor.copy(dav.getUrl("clean.svg"), dav.getUrl("copied.svg"));
        editor.move(dav.getUrl("clean.html"), dav.getUrl("moved.html"));
        assertTrue("Copied SVG should exist", dav.fileExists("copied.svg"));
        assertTrue("Moved HTML should exist", dav.fileExists("moved.html"));

        EDITOR.stopImpersonating();
    }

    // GH Issue 1972
    @Test
    public void testInlineDisposition() throws Exception
    {
        WebDavUploadHelper dav = new WebDavUploadHelper(WebDavUrlFactory.webDavUrlFactory(getProjectName()),
                WebDavUtils.beginSardineImpersonating(EDITOR));

        log("Verify XML isn't checked for script, since it always downloads");
        dav.putText("disposition.xml", "<data><x:script xmlns:x=\"http://www.w3.org/1999/xhtml\">alert(1)</x:script></data>");
        assertTrue("XML should download", getContentDisposition("disposition.xml").startsWith("attachment"));
        assertTrue("XML should download even when asked for inline", getContentDisposition("disposition.xml?contentDisposition=inline").startsWith("attachment"));

        log("Verify inline-safe types can still open in the browser");
        dav.putText("disposition.svg", CLEAN_SVG);
        dav.putText("disposition.txt", TEXT);
        assertFalse("SVG shouldn't be forced to download", getContentDisposition("disposition.svg").startsWith("attachment"));
        assertEquals("Text should open inline when asked", "inline", getContentDisposition("disposition.txt?contentDisposition=inline"));

        EDITOR.stopImpersonating();
    }

    private String getContentDisposition(String fileAndQuery) throws IOException
    {
        SimpleHttpRequest request = new SimpleHttpRequest(baseWebDavUrl + fileAndQuery);
        request.copySession(getDriver());
        SimpleHttpResponse response = request.getResponse();
        assertEquals("Wrong response for " + fileAndQuery, HttpStatus.SC_OK, response.getResponseCode());
        return response.getResponseHeaderFields().entrySet().stream()
            .filter(e -> "Content-Disposition".equalsIgnoreCase(e.getKey()))
            .map(e -> String.join(",", e.getValue()))
            .findFirst().orElse("");
    }

    private void assertForbidden(WebDavUploadHelper dav, String targetFile, ThrowingRunnable action)
    {
        SardineException e = assertThrows("Expected 403 creating " + targetFile, SardineException.class, action);
        assertEquals("Wrong response creating " + targetFile, HttpStatus.SC_FORBIDDEN, e.getStatusCode());
        assertFalse(targetFile + " should not exist", dav.fileExists(targetFile));
    }

    @Test
    public void testWebfiles() throws Exception
    {
        Assume.assumeFalse("App admin is unable to enable WebFiles", TestProperties.isPrimaryUserAppAdmin());
        Assume.assumeFalse("Don't test webfiles for S3", isCloudTest());

        setEnableWebfiles(true);

        Set<String> expectedWebFiles = new HashSet<>();
        expectedWebFiles.add(getProjectName());

        String testURL = baseWebFilesUrl;

        WebFilesHtmlViewPage.beginAt(this, getProjectName());
        assertElementPresent(Locator.linkWithText("_webfiles/"));

        Sardine sardine = WebDavUtils.beginSardine(PasswordUtil.getUsername());
        Set<String> names = new HashSet<>(_listNames(sardine, testURL));
        assertEquals("_webfiles for project should be empty (with just a self-reference)", expectedWebFiles, names);

        String projectFileName = "testfile_wf1.txt";
        log("Verify creating file under project");
        sardine.put(testURL + projectFileName, TEXT.getBytes(StandardCharsets.UTF_8));
        expectedWebFiles.add(projectFileName);
        refresh();
        names = new HashSet<>(_listNames(sardine, testURL));
        assertEquals("Content for _webfiles is not as expected", expectedWebFiles, names);
        assertTrue(projectFileName + " file is not present in _webfiles", names.contains(projectFileName));

        String filesRootName = getFirstExpectedFile();
        String conflictFolderName = "childContainerAndDirectory";
        log("Create a subdirectory: \"" + conflictFolderName + "\" under project (which maps to " + filesRootName + ")");
        sardine.createDirectory(testURL + conflictFolderName);
        String childFileName = "testfile_wf2.txt";
        log("Create a file: \"" + childFileName + "\" under subdirectory: \"" + conflictFolderName + "\"");
        sardine.put(testURL + conflictFolderName + "/" + childFileName, TEXT.getBytes(StandardCharsets.UTF_8));
        log("Verify file under subdirectory");
        beginAt(testURL + conflictFolderName + "?listing=html");
        assertTextPresent(childFileName);

        log("Create a child container: \"" + conflictFolderName + "\" under project");
        _containerHelper.createSubfolder(getProjectName(), conflictFolderName);

        log("Verify that subdirectory name that conflicts with child container is decorated correctly for _webfiles");
        beginAt(testURL + "?listing=html");
        String expectedConflictingDirectoryName = conflictFolderName + " (files)";
        expectedWebFiles.add(expectedConflictingDirectoryName);
        expectedWebFiles.add(conflictFolderName);

        names = new HashSet<>(_listNames(sardine, testURL));
        assertEquals("Content for _webfiles is not as expected", expectedWebFiles, new HashSet<>(names));

        log("Verify file and sub directories uploaded to project from _webfiles is present at " + filesRootName + " _webdav node");
        beginAt(baseWebDavUrl + "?listing=html");
        names = new HashSet<>(_listNames(sardine, baseWebDavUrl));
        assertEquals("Content for _webdav/" + filesRootName + " is not as expected", new HashSet<>(Arrays.asList(filesRootName, conflictFolderName, projectFileName)), names);

        goToProjectHome();
        _containerHelper.deleteFolder(getProjectName(), conflictFolderName, WAIT_FOR_PAGE * 3);

        waitForIdle();
        log("Verify deleting file from _webfiles");
        deleteFile(sardine, testURL + projectFileName);
        deleteFile(sardine, testURL + conflictFolderName + "/" + childFileName);
        deleteFile(sardine, testURL + conflictFolderName);
        beginAt(baseWebDavUrl + "?listing=html");
        if (!isCloudTest())
        {
            // In Cloud webdav, for perf we maintain chilren list in all folders, so "outside" delete
            // doesn't appear until cache is refreshed (every 5 minutes)
            assertTextNotPresent(projectFileName);
            names = new HashSet<>(_listNames(sardine, testURL));
            assertEquals(new HashSet<>(Arrays.asList(getProjectName())), names);
        }

        verifyExpected404(sardine, testURL);

        log("Verify _webfiles is not available after disabling it from site settings");
        setEnableWebfiles(false);
        verifyExpected404(sardine, testURL, false);
    }

    @Test // 35730: WebDav: newly created project not showing up in _webfiles
    public void testWebfilesCaching()
    {
        Assume.assumeFalse("App admin is unable to enable WebFiles", TestProperties.isPrimaryUserAppAdmin());

        setEnableWebfiles(true);

        log("Visit WebDav and WebFiles to initialize cache");
        WebDavPage.beginAt(this, "");
        assertTextNotPresent(OTHER_PROJECT);
        WebFilesHtmlViewPage.beginAt(this, "");
        assertTextNotPresent(OTHER_PROJECT);

        _containerHelper.createProject(OTHER_PROJECT, null);

        log("Visit WebDav and WebFiles after project creation");
        WebDavPage.beginAt(this, "");
        _fileBrowserHelper.waitForFileGridReady();
        assertTextPresent(OTHER_PROJECT);
        WebFilesHtmlViewPage.beginAt(this, "");
        assertTextPresent(OTHER_PROJECT);
    }

    private void verifyExpected404(Sardine sardine, String testURL)
    {
        verifyExpected404(sardine, testURL, true);
    }

    private void verifyExpected404(Sardine sardine, String testURL, boolean useExtra)
    {
        try
        {
            sardine.list(testURL + (useExtra ? "nonexistent/" : ""));
            fail("Expected 404");
        }
        catch (IOException x)
        {
            assertTrue(x.toString().contains("404"));
        }
    }

    private void deleteFile(Sardine sardine, String fileURL)
    {
        for (int retry=0 ; retry<3 ; retry++)
        {
            try
            {
                // give search indexer time to index and release lock
                sleep(100);
                sardine.delete(fileURL);
                break;
            }
            catch (IOException _)
            {
            }
        }
    }

    @LogMethod (quiet = true)
    private void setEnableWebfiles(@LoggedParam boolean enable)
    {
        ConfigureFileSystemAccessPage.beginAt(this)
            .setEnableWebFiles(enable)
            .save();
    }

    private void waitForIdle()
    {
        WebTestHelper.getHttpResponse(WebTestHelper.buildURL("search", "waitForIdle"));
    }

    private List<String> _listNames(Sardine s, String path) throws IOException
    {
        log("Fetching file list: " + path);
        ArrayList<String> names = new ArrayList<>();
        for (DavResource r : s.list(path))
        {
            // ignore .deleted and .upload.log
            if (r.getName().startsWith("."))
                continue;
            names.add(r.getName());
        }
        return names;
    }


    @Override
    protected void doCleanup(boolean afterTest) throws TestTimeoutException
    {
        _containerHelper.deleteProject(getProjectName(), afterTest);
        _containerHelper.deleteProject(OTHER_PROJECT, false);       // Don't fail if not all tests were requested
        _userHelper.deleteUsers(afterTest, EDITOR);
        SITE_SETTINGS.restoreSettings();
    }

    @Override
    public List<String> getAssociatedModules()
    {
        return null;
    }

    @Override
    public BrowserType bestBrowser()
    {
        return BrowserType.CHROME;
    }
}
