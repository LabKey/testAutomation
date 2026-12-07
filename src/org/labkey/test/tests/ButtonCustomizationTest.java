/*
 * Copyright (c) 2010-2026 LabKey Corporation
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

import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.labkey.test.BaseWebDriverTest;
import org.labkey.test.Locator;
import org.labkey.test.TestFileUtils;
import org.labkey.test.TestTimeoutException;
import org.labkey.test.WebTestHelper;
import org.labkey.test.categories.Daily;
import org.labkey.test.params.FieldDefinition;
import org.labkey.test.params.FieldDefinition.ColumnType;
import org.labkey.test.util.DataRegionTable;
import org.labkey.test.util.DataRegionTable.DataRegionFinder;
import org.labkey.test.util.PortalHelper;
import org.labkey.test.util.WikiHelper;
import org.labkey.test.pages.query.SourceQueryPage;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@Category({Daily.class})
@BaseWebDriverTest.ClassTimeout(minutes = 5)
public class ButtonCustomizationTest extends BaseWebDriverTest
{
    protected final static String PROJECT_NAME = "ButtonVerifyProject";
    private static final String LIST_NAME = "Cities"; // If changed, update in CUSTOMIZER_FILE as well.
    private static final String METADATA_OVERRIDE_BUTTON = "Metadata Button";
    private static final String METADATA_OVERRIDE_ON_CLICK_BUTTON = "On-click handler";
    private static final String METADATA_OVERRIDE_ON_CLICK_MSG = "Metadata Button Clicked!";
    private static final String METADATA_OVERRIDE_LINK_BUTTON = "Standard link";
    private static final String METADATA_OVERRIDE_LINK = "announcements/begin";
    private static final String METADATA_GET_BUTTON = "GET Button";
    private static final String METADATA_GET_URL = "project/begin";
    private static final String METADATA_LINK_BUTTON = "LINK Button";
    private static final String METADATA_LINK_URL = "project/begin";

    private static final String JAVASCRIPT_MENU_ONCLICK_ALERT_TEXT = "JavaScript OnClick Alert";
    private static final String JAVASCRIPT_MENU_HANDLER_ALERT1_TEXT = "JavaScript Handler Alert 1";
    private static final String JAVASCRIPT_MENU_HANDLER_ALERT2_TEXT = "JavaScript Handler Alert 2";
    private static final String JAVASCRIPT_MENU_HANDLER_ALERT3_TEXT = "JavaScript Handler Alert 3";

    private static final String PARAM_ECHO_CONTENT_FILE = "buttonCustomizationEcho.html";
    private static final String CUSTOMIZER_FILE = "buttonCustomizationCustomizer.html";

    private String getMetadataXML(boolean includeStandardButtons)
    {
        return "<tables xmlns=\"http://labkey.org/data/xml\">\n" +
        "  <table tableName=\"" + LIST_NAME + "\" tableDbType=\"NOT_IN_DB\">\n" +
        "    <columns></columns>\n" +
        "    <buttonBarOptions position=\"top\" includeStandardButtons=\"" + includeStandardButtons + "\">\n" +
        "        <item text=\"" + METADATA_OVERRIDE_BUTTON + "\">\n" +
        "            <item text=\"" + METADATA_OVERRIDE_ON_CLICK_BUTTON + "\">\n" +
        "                <onClick>alert('" + METADATA_OVERRIDE_ON_CLICK_MSG + "');</onClick>\n" +
        "            </item>\n" +
        "            <item text=\"" + METADATA_OVERRIDE_LINK_BUTTON + "\">\n" +
        "                <target>" + METADATA_OVERRIDE_LINK + "</target>\n" +
        "            </item>\n" +
        "        </item>\n" +
        "        <item requiresSelection=\"true\" text=\"" + METADATA_GET_BUTTON + "\">\n" +
        "            <target method=\"GET\">" + METADATA_GET_URL + "</target>\n" +
        "        </item>\n" +
        "        <item requiresSelection=\"true\" text=\"" + METADATA_LINK_BUTTON + "\">\n" +
        "            <target method=\"LINK\">" + METADATA_LINK_URL + "</target>\n" +
        "        </item>\n" +
        "    </buttonBarOptions>  \n" +
        "  </table>\n" +
        "</tables>";
    }

    @Override
    protected String getProjectName()
    {
        return PROJECT_NAME;
    }

    @Test
    public void testSteps()
    {
        _containerHelper.createProject(PROJECT_NAME, null);

        FieldDefinition[] columns = new FieldDefinition[] {
                new FieldDefinition("name", ColumnType.String).setLabel("Name")
        };

        _listHelper.createList(PROJECT_NAME, LIST_NAME, "Key", columns);
        goToManageLists();
        clickAndWait(Locator.linkWithText(LIST_NAME));
        assertButtonNotPresent(METADATA_OVERRIDE_BUTTON);
        new DataRegionFinder(getDriver()).find().clickInsertNewRow()
            .update(Map.of("name", "Seattle"));
        new DataRegionFinder(getDriver()).find().clickInsertNewRow()
            .update(Map.of("name", "Portland"));

        // assert custom buttons can be added to the standard set:
        beginAt(WebTestHelper.buildURL("query", PROJECT_NAME, "schema", Map.of("schemaName", "lists")));
        selectQuery("lists", "Cities");
        waitForText(10000, "edit metadata");
        clickAndWait(Locator.linkWithText("edit metadata"));
        // wait for the domain editor to appear:
        clickButton("Edit Source", defaultWaitForPage);
        new SourceQueryPage(getDriver()).viewMetadata();
        setCodeEditorValue("metadataText", getMetadataXML(true));
        clickButton("Save", 0);
        waitForText(WAIT_FOR_JAVASCRIPT, "Saved");
        SourceQueryPage sourcePage = new SourceQueryPage(getDriver()).viewSource();
        assertFalse("Metadata-only query should not be editable", sourcePage.isSourceEditable());
        clickButton("Execute", 0);
        waitForText(WAIT_FOR_JAVASCRIPT, "Seattle");
        assertButtonPresent(METADATA_OVERRIDE_BUTTON);
        beginAt(WebTestHelper.buildURL("query", PROJECT_NAME, "executeQuery",
                Map.of("schemaName", "lists", "query.queryName", "Cities")));
        assertButtonPresent(METADATA_OVERRIDE_BUTTON);

        assertElementPresent(Locator.tagWithAttribute("a", "data-original-title","Insert data"));

        // assert custom buttons can REPLACE the standard set:
        beginAt(WebTestHelper.buildURL("query", PROJECT_NAME, "schema", Map.of("schemaName", "lists")));
        selectQuery("lists", "Cities");
        waitForText(10000, "edit metadata");
        clickAndWait(Locator.linkWithText("edit metadata"));
        clickButton("Edit Source", defaultWaitForPage);
        new SourceQueryPage(getDriver()).viewMetadata();
        setCodeEditorValue("metadataText", getMetadataXML(false));
        clickButton("Save", 0);
        waitForElement(SourceQueryPage.Locators.savedAlert);
        sourcePage = new SourceQueryPage(getDriver()).viewSource();
        assertFalse("Metadata-only query should not be editable", sourcePage.isSourceEditable());
        beginAt(WebTestHelper.buildURL("query", PROJECT_NAME, "executeQuery",
                Map.of("schemaName", "lists", "query.queryName", "Cities")));
        verifyMetadataButtons();

        // Create a wiki page to hold a query webpart with JavaScript-based button customization:
        PortalHelper portalHelper = new PortalHelper(this);
        WikiHelper wikiHelper = new WikiHelper(this);
        clickProject(PROJECT_NAME);
        portalHelper.addWebPart("Wiki");
        wikiHelper.createNewWikiPage("HTML");
        setFormElement(Locator.name("name"), "buttonTest");
        setFormElement(Locator.name("title"), "buttonTest");
        wikiHelper.setWikiBody(TestFileUtils.getFileContents(TestFileUtils.getSampleData("api/" + CUSTOMIZER_FILE)));
        clickButton("Save & Close");

        portalHelper.addWebPart("Wiki");
        wikiHelper.createNewWikiPage("HTML");
        setFormElement(Locator.name("name"), "paramEcho");
        setFormElement(Locator.name("title"), "Parameter Echo");
        wikiHelper.setWikiBody(TestFileUtils.getFileContents(TestFileUtils.getSampleData("api/" + PARAM_ECHO_CONTENT_FILE)));
        clickButton("Save & Close");

        DataRegionTable buttonRegion = DataRegionTable.findDataRegionWithinWebpart(this, "buttonTest");
        clickButton("JavaScript Link Button");
        waitForText("No messages");
        assertTextPresent("No messages");
        clickProject(PROJECT_NAME);

        clickButton("JavaScript OnClick Button", 0);
        assertAlert(JAVASCRIPT_MENU_ONCLICK_ALERT_TEXT);

        clickButton("JavaScript Handler Button", 0);
        assertAlert(JAVASCRIPT_MENU_HANDLER_ALERT1_TEXT);

        buttonRegion.clickHeaderMenu("JavaScript Menu Button", false,"JavaScript Menu1");
        assertAlert(JAVASCRIPT_MENU_HANDLER_ALERT2_TEXT);

        buttonRegion.clickHeaderMenu("JavaScript Menu Button",false,  "JavaScript Menu2", "JavaScript Fly Out");
        assertAlert(JAVASCRIPT_MENU_HANDLER_ALERT3_TEXT);

        assertTrue("expect get button to be disabled",
                Locator.lkButton(METADATA_GET_BUTTON).waitForElement(getDriver(), WAIT_FOR_JAVASCRIPT)
                        .getAttribute("class").contains("labkey-disabled-button"));    // it's there, just not enabled
        assertTrue("expect link button to be disabled",
                Locator.lkButton(METADATA_LINK_BUTTON).waitForElement(getDriver(), WAIT_FOR_JAVASCRIPT)
                        .getAttribute("class").contains("labkey-disabled-button"));

        buttonRegion.checkCheckbox(buttonRegion.getRowIndex("Name", "Portland"));
        // wait for the button to enable:
        waitForElement(Locator.lkButton(METADATA_LINK_BUTTON), 10000);

        // Verify that link buttons don't send parameters at all:
        clickButton(METADATA_LINK_BUTTON);
        assertElementNotPresent(Locator.id("params").withText());

        // wait for the button to enable:
        waitForElement(Locator.lkButton(METADATA_GET_BUTTON), 10000);

        // Verify that GET buttons to send form values as GET parameters:
        clickButton(METADATA_GET_BUTTON);
        assertElementPresent(Locator.id("params").containing(".select: 2"));

        // Verify that the JavaScript button override added to the metadata-defined button bar, rather than replacing it:
        verifyMetadataButtons();
    }

    private void verifyMetadataButtons()
    {
        // The query view webpart populates asynchronously, so we may need to wait for it to appear:
        waitForElement(Locator.lkButton(METADATA_OVERRIDE_BUTTON), 10000);
        assertElementNotPresent(Locator.tagWithAttribute("a", "data-original-title","Insert data"));

        DataRegionTable dt;
        if (isTextPresent("My Query Web Part"))
            dt = DataRegionTable.findDataRegionWithinWebpart(this, "buttonTest");
        else
            dt = new DataRegionTable("query", getDriver());

        dt.clickHeaderMenu(METADATA_OVERRIDE_BUTTON, false, METADATA_OVERRIDE_ON_CLICK_BUTTON);
        assertAlert(METADATA_OVERRIDE_ON_CLICK_MSG);

        sleep(100); // Menu button sometimes isn't ready to open right away

        dt.clickHeaderMenu(METADATA_OVERRIDE_BUTTON, METADATA_OVERRIDE_LINK_BUTTON);
        assertTextPresent("No messages");
    }

    @Override
    protected void doCleanup(boolean afterTest) throws TestTimeoutException
    {
        _containerHelper.deleteProject(getProjectName(), afterTest);
    }

    @Override
    public List<String> getAssociatedModules()
    {
        return Arrays.asList("list");
    }
}
