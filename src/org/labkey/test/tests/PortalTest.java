/*
 * Copyright (c) 2013-2026 LabKey Corporation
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

import org.jetbrains.annotations.Nullable;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.labkey.test.BaseWebDriverTest;
import org.labkey.test.Locator;
import org.labkey.test.categories.Daily;
import org.labkey.test.components.BodyWebPart;
import org.labkey.test.components.WebPart;
import org.labkey.test.components.html.BootstrapMenu;
import org.labkey.test.components.html.SiteNavBar;
import org.labkey.test.pages.search.SearchResultsPage;
import org.labkey.test.params.FieldKey;
import org.labkey.test.util.DataRegionTable;
import org.labkey.test.util.LogMethod;
import org.labkey.test.util.PortalHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

@Category({Daily.class})
@BaseWebDriverTest.ClassTimeout(minutes = 6)
public class PortalTest extends BaseWebDriverTest
{
    private static final String WIKI_WEBPART_TEXT = "The Wiki web part displays a single wiki page.";
    private static final String MESSAGES_WEBPART_TEXT = "all messages";
    private final PortalHelper portalHelper = new PortalHelper(this);

    @Nullable
    @Override
    protected String getProjectName()
    {
        return "PortalTest Project";
    }

    @BeforeClass
    public static void doSetup() throws Exception
    {
        PortalTest initTest = getCurrentTest();

        initTest._containerHelper.createProject(initTest.getProjectName(), null);
    }

    @Test
    public void doWebpartTest()
    {
        String folderName = "webpartTest";

        _containerHelper.createSubfolder(getProjectName(), folderName, new String[] {"Messages", "Wiki", "MS2"});
        portalHelper.addWebPart("Messages");
        assertElementPresent(Locator.linkWithText("Messages"));
        portalHelper.addWebPart("Wiki");
        assertElementPresent(Locator.linkWithText("Wiki"));
        assertElementPresent(Locator.linkWithText("Create a new wiki page"));
        portalHelper.addWebPart("Wiki Table of Contents");

        // move messages below wiki:
        assertTextBefore(MESSAGES_WEBPART_TEXT, WIKI_WEBPART_TEXT);
        portalHelper.moveWebPart("Messages", PortalHelper.Direction.DOWN);
        assertTextBefore(WIKI_WEBPART_TEXT, MESSAGES_WEBPART_TEXT);

        refresh();
        // Verify that the asynchronous save worked by refreshing:
        assertTextBefore(WIKI_WEBPART_TEXT, MESSAGES_WEBPART_TEXT);

        verifyWebPartsField(new Object[]{"Messages", "Wiki", "Wiki Table of Contents"});

        WebPart wikiWebPart = new BodyWebPart(getDriver(), "Wiki");
        wikiWebPart.remove();

        refresh();
        // verify that the web part removal was correctly saved:
        assertTextNotPresent(WIKI_WEBPART_TEXT);

        // verify that messages is still present:
        assertElementPresent(Locator.linkWithText("Messages"));
        portalHelper.addWebPart("MS2 Runs");
        assertElementPresent(Locator.linkWithText("MS2 Runs"));

        SiteNavBar siteNavBar = new SiteNavBar(getDriver());
        siteNavBar.enterPageAdminMode();
        portalHelper.clickWebpartMenuItem("Messages", "Admin");
        assertTextPresent("Customize");
        clickButton("Cancel");
        siteNavBar.exitPageAdminMode();

        verifyWebPartsField(new Object[]{"Messages", "MS2 Runs", "Wiki Table of Contents"});
    }

    @Test
    public void testMoveToTopAndBottom()
    {
        _containerHelper.createSubfolder(getProjectName(), "moveTest", new String[] {"Messages", "Wiki", "Search"});
        portalHelper.addBodyWebPart("Messages");
        portalHelper.addBodyWebPart("Wiki");
        portalHelper.addBodyWebPart("Search");
        assertBodyWebPartOrder("Messages", "Wiki", "Search");

        // No reloads between moves, so items rendered disabled must be re-enabled client-side for the later moves to work
        portalHelper.doInAdminMode(ph -> {
            new BodyWebPart<>(getDriver(), "Messages").moveToBottom();
            assertBodyWebPartOrder("Wiki", "Search", "Messages");

            new BodyWebPart<>(getDriver(), "Search").moveDown();
            assertBodyWebPartOrder("Wiki", "Messages", "Search");

            new BodyWebPart<>(getDriver(), "Search").moveToTop();
            assertBodyWebPartOrder("Search", "Wiki", "Messages");

            BodyWebPart<?> wiki = new BodyWebPart<>(getDriver(), "Wiki");
            wiki.moveToTop();
            assertBodyWebPartOrder("Wiki", "Search", "Messages");

            assertTrue("Move To Top should be disabled for the first web part", wiki.isMoveItemDisabled(WebPart.MOVE_TO_TOP));
            assertTrue("Move Up should be disabled for the first web part", wiki.isMoveItemDisabled(WebPart.MOVE_UP));
            assertFalse("Move To Bottom should be enabled for the first web part", wiki.isMoveItemDisabled(WebPart.MOVE_TO_BOTTOM));

            BodyWebPart<?> messages = new BodyWebPart<>(getDriver(), "Messages");
            assertTrue("Move To Bottom should be disabled for the last web part", messages.isMoveItemDisabled(WebPart.MOVE_TO_BOTTOM));
            assertTrue("Move Down should be disabled for the last web part", messages.isMoveItemDisabled(WebPart.MOVE_DOWN));
            assertFalse("Move To Top should be enabled for the last web part", messages.isMoveItemDisabled(WebPart.MOVE_TO_TOP));
        });

        // Leaving admin mode reloads the page, so this verifies the saved order
        assertBodyWebPartOrder("Wiki", "Search", "Messages");
    }

    private void assertBodyWebPartOrder(String... expectedTitles)
    {
        assertEquals("Body web part order", List.of(expectedTitles), portalHelper.getBodyWebParts().stream().map(WebPart::getTitle).toList());
    }

    /**
     * Validate the value of the WebParts field in the core.containers table
     */
    private void verifyWebPartsField(Object[] expectedWebParts)
    {
        pushLocation();
        // verify webParts field in core.containers table
        goToSchemaBrowser();
        viewQueryData("core", "Containers");
        _customizeViewsHelper.openCustomizeViewPanel();
        _customizeViewsHelper.addColumn(FieldKey.fromParts("WebParts"));
        _customizeViewsHelper.clickViewGrid();

        DataRegionTable containersTable = new DataRegionTable("query", this);
        assertEquals(1, containersTable.getDataRowCount());
        String value = containersTable.getDataAsText(0, "WebParts");
        String[] webParts = value.split(", ");
        assertArrayEquals(expectedWebParts, webParts);
        popLocation();
    }

    @LogMethod
    public void assertWebparts(List<String> requiredWebparts, List<String> preferredWebparts)
    {
        log(!requiredWebparts.isEmpty() ? "Assert that required webparts can't be removed" : "No required webparts");
        SiteNavBar navBar = new SiteNavBar(getDriver());
        navBar.enterPageAdminMode();
        for (String webpartTitle : requiredWebparts)
        {
            log("Check required webpart: " + webpartTitle);
            BodyWebPart webPart = new BodyWebPart(getDriver(), webpartTitle);
            BootstrapMenu titleMenu = webPart.getTitleMenu();
            titleMenu.expand();
            waitFor(()-> Locator.linkContainingText("Permissions").findElementOrNull(titleMenu.getComponentElement()) != null, 2000);
            assertNull("WebPart should not be removable", Locator.linkContainingText("Remove From Page").findElementOrNull(titleMenu.getComponentElement()));
            titleMenu.collapse();
        }

        log(!preferredWebparts.isEmpty() ? "Assert that preferred webparts can be removed" : "No preferred webparts");
        for (String webpartTitle : preferredWebparts)
        {
            log("Check preferred webpart: " + webpartTitle);
            BodyWebPart webPart = new BodyWebPart(getDriver(), webpartTitle);
            BootstrapMenu titleMenu = webPart.getTitleMenu();
            titleMenu.expand();
            waitFor(()-> Locator.linkContainingText("Permissions").findElementOrNull(titleMenu.getComponentElement()) != null, 2000);
            assertNotNull("WebPart should be removable", Locator.linkContainingText("Remove From Page")
                    .notHidden().
                    findElementOrNull(titleMenu.getComponentElement()));

            titleMenu.collapse();
         }

        List<WebPart> webparts = new ArrayList<>();
        webparts.addAll(portalHelper.getBodyWebParts());
        webparts.addAll(portalHelper.getSideWebParts());

        if (requiredWebparts.size() + preferredWebparts.size() != webparts.size())
        {
            List<String> webpartTitles = new ArrayList<>();

            for (WebPart el : webparts)
            {
                webpartTitles.add(el.getTitle());
            }

            List<String> allExpectedWebparts = new ArrayList<>(requiredWebparts);
            allExpectedWebparts.addAll(preferredWebparts);

            for (String title : webpartTitles)
            {
                if (!allExpectedWebparts.contains(title))
                    fail("Found unexpected webpart: " + title);
            }

            fail("Should be unreachable. Something went wrong in the test. Make sure you are looking for the correct webparts.");
        }
        navBar.exitPageAdminMode();
    }

    @Override
    public List<String> getAssociatedModules()
    {
        return Arrays.asList("core");
    }

    @Override
    protected BrowserType bestBrowser()
    {
        return BrowserType.CHROME;
    }

    @Test
    public void testSearch()
    {
        SearchResultsPage resultsPage = new SiteNavBar(getDriver()).search("labkey");
        assertTrue("At least one searchresult is expected", resultsPage.getResultCount() > -1); // just make sure we get to the results page
    }
}
