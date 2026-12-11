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
package org.labkey.test.tests;

import org.jetbrains.annotations.Nullable;
import org.junit.Assert;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.labkey.test.BaseWebDriverTest;
import org.labkey.test.Locator;
import org.labkey.test.Locator.XPathLocator;
import org.labkey.test.TestTimeoutException;
import org.labkey.test.categories.Daily;
import org.labkey.test.pages.ConfigureReportsAndScriptsPage;
import org.labkey.test.pages.ConfigureReportsAndScriptsPage.EditEngineWindow;
import org.labkey.test.pages.ConfigureReportsAndScriptsPage.EngineConfig;
import org.labkey.test.pages.ConfigureReportsAndScriptsPage.EngineContext;
import org.labkey.test.pages.ConfigureReportsAndScriptsPage.EngineType;
import org.labkey.test.pages.admin.RConfigurationPage;
import org.labkey.test.util.RReportHelper;

import java.util.List;
import java.util.Map;

import static org.hamcrest.CoreMatchers.allOf;
import static org.hamcrest.CoreMatchers.hasItem;
import static org.hamcrest.CoreMatchers.hasItems;
import static org.hamcrest.CoreMatchers.not;

@Category({Daily.class})
public class RConfigTest extends BaseWebDriverTest
{
    private static final String DEFAULT_ENGINE_NAME = "R Scripting Engine";
    private static final String SECONDARY_ENGINE_NAME = "R Scripting Engine 2";
    private static final String DISABLED_ENGINE_NAME = "Disabled Engine";

    private final String FOLDER_NAME = "subfolder";

    private final RReportHelper _RReportHelper = new RReportHelper(this);

    @Override
    protected void doCleanup(boolean afterTest) throws TestTimeoutException
    {
        ConfigureReportsAndScriptsPage scripts = ConfigureReportsAndScriptsPage.beginAt(this);

        log("Clean up scripting engines");
        scripts.deleteAllREngines();

        log("Delete project");
        _containerHelper.deleteProject(getProjectName(), afterTest);
    }

    @BeforeClass
    public static void setup() throws Exception
    {
        RConfigTest init = getCurrentTest();
        init.doSetup();
    }

    protected void doSetup() throws Exception
    {
        _containerHelper.createProject(getProjectName(), "Custom");
        _containerHelper.createSubfolder(getProjectName(), FOLDER_NAME);
    }

    @Before
    public void configureEngines()
    {
        ConfigureReportsAndScriptsPage scripts = ConfigureReportsAndScriptsPage.beginAt(this);

        EngineConfig config = new EngineConfig(_RReportHelper.getRExecutable());

        _RReportHelper.ensureRConfig(false);

        if (!scripts.isEnginePresent(SECONDARY_ENGINE_NAME))
        {
            log("Configure secondary R engine");
            config.setName(SECONDARY_ENGINE_NAME);
            scripts.addEngine(EngineType.R, config);
        }

        if (!scripts.isEnginePresent(DISABLED_ENGINE_NAME))
        {
            log("Configure and disable R engine");
            config.setName(DISABLED_ENGINE_NAME);
            scripts.addEngine(EngineType.R, config);
            sleep(2000); //wait for store and view update
            scripts.editEngine(DISABLED_ENGINE_NAME);
            Assert.assertTrue(_ext4Helper.isChecked(XPathLocator.id("editEngine_enabled-inputEl")));
            _ext4Helper.uncheckCheckbox(XPathLocator.id("editEngine_enabled-inputEl"));
            sleep(2000); // wait for store update
            clickButton("Submit", -1);
        }
    }

    @Test
    public void testAddMultipleEngines()
    {
        ConfigureReportsAndScriptsPage scripts = ConfigureReportsAndScriptsPage.beginAt(this);

        log("Verify R engines exist");
        Assert.assertTrue("Default R engine does not exist", scripts.isEnginePresent(DEFAULT_ENGINE_NAME));
        Assert.assertTrue("Secondary R engine was not created properly", scripts.isEnginePresent(SECONDARY_ENGINE_NAME));
        Assert.assertTrue("Disabled R engine was not created properly", scripts.isEnginePresent(DISABLED_ENGINE_NAME));
    }

    @Test
    public void testEngineIsInherited()
    {
        log("Navigate to 'R Config' tab in folder management page");
        goToProjectHome();
        RConfigurationPage rConfigurationPage = goToFolderManagement().goToRConfigTab();

        checker().verifyFalse("Save button should be initially disabled", rConfigurationPage.isSaveEnabled());
        log("Verify folder is inheriting the correct parent R configuration");
        checker().verifyEquals("Folder is not inheriting the correct parent R configuration",
            new RConfigurationPage.FolderRConfig(true, DEFAULT_ENGINE_NAME, DEFAULT_ENGINE_NAME, DEFAULT_ENGINE_NAME),
            rConfigurationPage.getRConfig());

        log("Verify only enabled engines are listed in override dropdown");
        checker().verifyThat("Report engine options.", rConfigurationPage.getReportEngineOptions(), allOf(not(hasItems(DISABLED_ENGINE_NAME)), hasItems(SECONDARY_ENGINE_NAME)));
        checker().verifyThat("Transform engine options.", rConfigurationPage.getTransformEngineOptions(), allOf(not(hasItems(DISABLED_ENGINE_NAME)), hasItems(SECONDARY_ENGINE_NAME)));
        checker().verifyThat("Pipeline engine options.", rConfigurationPage.getPipelineEngineOptions(), allOf(not(hasItems(DISABLED_ENGINE_NAME)), hasItems(SECONDARY_ENGINE_NAME)));

        checker().screenShotIfNewError("initial_r_engine_config");

        log("Set folder level R configuration override");
        rConfigurationPage.setEngineOverrides(SECONDARY_ENGINE_NAME, SECONDARY_ENGINE_NAME);
        rConfigurationPage.save();

        log("Verify subfolder is inheriting the correct parent R configuration");
        navigateToFolder(getProjectName(), FOLDER_NAME);
        rConfigurationPage = goToFolderManagement().goToRConfigTab();
        Assert.assertEquals("Sub-folder is not inheriting the correct parent R configuration",
            new RConfigurationPage.FolderRConfig(true, SECONDARY_ENGINE_NAME, SECONDARY_ENGINE_NAME, SECONDARY_ENGINE_NAME),
            rConfigurationPage.getRConfig());
    }

    @Test
    public void testSwitchDefaultEngine()
    {
        ConfigureReportsAndScriptsPage scripts = ConfigureReportsAndScriptsPage.beginAt(this);

        log("Verify site default checkboxes are checked and disabled");
        EditEngineWindow window = scripts.editEngine(DEFAULT_ENGINE_NAME);
        checker().verifyEquals("Runs on", "This server", window.getRunsOn());
        for (EngineContext context : EngineContext.values())
        {
            Assert.assertTrue("Not the site default for " + context, window.isSiteDefault(context));
            Assert.assertFalse("Site default for " + context + " should not be editable", window.isSiteDefaultEditable(context));
        }

        log("Disabling site default should be prevented");
        Assert.assertTrue(_ext4Helper.isChecked(XPathLocator.id("editEngine_enabled-inputEl")));
        _ext4Helper.uncheckCheckbox(XPathLocator.id("editEngine_enabled-inputEl"));
        clickButton("Submit", -1);
        assertExt4MsgBox("Engine must be enabled to set defaults.", "OK");
        clickButton("Cancel", -1);

        log("Switch site default");
        scripts.setSiteDefault(SECONDARY_ENGINE_NAME);

        log("Verify site default has switched in admin console page");
        window = scripts.editEngine(DEFAULT_ENGINE_NAME);
        for (EngineContext context : EngineContext.values())
            Assert.assertFalse("Still the site default for " + context, window.isSiteDefault(context));
        clickButton("Cancel", -1);
        window = scripts.editEngine(SECONDARY_ENGINE_NAME);
        for (EngineContext context : EngineContext.values())
            Assert.assertTrue("Not the site default for " + context, window.isSiteDefault(context));
        clickButton("Cancel", -1);

        log("Verify site default has switched in folder management page");
        goToProjectHome();
        RConfigurationPage rConfigurationPage = goToFolderManagement().goToRConfigTab();
        Assert.assertEquals("Folder is not inheriting the correct parent R configuration",
            new RConfigurationPage.FolderRConfig(true, SECONDARY_ENGINE_NAME, SECONDARY_ENGINE_NAME, SECONDARY_ENGINE_NAME),
            rConfigurationPage.getRConfig());
    }

    @Test
    public void testSiteDefaultPerContext()
    {
        ConfigureReportsAndScriptsPage scripts = ConfigureReportsAndScriptsPage.beginAt(this);

        log("Make the secondary engine the site default for transform scripts only");
        scripts.setSiteDefault(SECONDARY_ENGINE_NAME, EngineContext.TRANSFORM);

        EditEngineWindow window = scripts.editEngine(DEFAULT_ENGINE_NAME);
        checker().verifyTrue("Lost the report site default", window.isSiteDefault(EngineContext.REPORT));
        checker().verifyTrue("Lost the pipeline site default", window.isSiteDefault(EngineContext.PIPELINE));
        checker().verifyFalse("Kept the transform site default", window.isSiteDefault(EngineContext.TRANSFORM));
        checker().verifyTrue("Transform site default should be editable", window.isSiteDefaultEditable(EngineContext.TRANSFORM));
        clickButton("Cancel", -1);

        log("Verify the project inherits each context's site default");
        goToProjectHome();
        RConfigurationPage rConfigurationPage = goToFolderManagement().goToRConfigTab();
        if (!rConfigurationPage.isConfigInherited())
        {
            rConfigurationPage.setInheritConfiguration().save();
            goToProjectHome();
            rConfigurationPage = goToFolderManagement().goToRConfigTab();
        }
        checker().verifyEquals("Project is not inheriting each context's site default",
            new RConfigurationPage.FolderRConfig(true, DEFAULT_ENGINE_NAME, SECONDARY_ENGINE_NAME, DEFAULT_ENGINE_NAME),
            rConfigurationPage.getRConfig());

        log("Override each context in the subfolder");
        navigateToFolder(getProjectName(), FOLDER_NAME);
        goToFolderManagement().goToRConfigTab()
            .setEngineOverrides(SECONDARY_ENGINE_NAME, DEFAULT_ENGINE_NAME, SECONDARY_ENGINE_NAME)
            .save();
        navigateToFolder(getProjectName(), FOLDER_NAME);
        rConfigurationPage = goToFolderManagement().goToRConfigTab();
        checker().verifyEquals("Subfolder overrides were not saved per context",
            new RConfigurationPage.FolderRConfig(false, SECONDARY_ENGINE_NAME, DEFAULT_ENGINE_NAME, SECONDARY_ENGINE_NAME),
            rConfigurationPage.getRConfig());

        log("Restore the subfolder to inherit");
        rConfigurationPage.setInheritConfiguration().save();
    }

    @Test
    public void testAddMenuAndSaveError()
    {
        ConfigureReportsAndScriptsPage scripts = ConfigureReportsAndScriptsPage.beginAt(this);

        log("Verify the Add menu lists the engine kinds from the server");
        Map<String, Boolean> items = scripts.getAddMenuItems();
        for (EngineType type : List.of(EngineType.R, EngineType.REMOTE_R, EngineType.R_DOCKER, EngineType.PYTHON, EngineType.PERL, EngineType.EXTERNAL, EngineType.JUPYTER_REPORT))
            checker().verifyThat("Add menu entries", items.keySet(), hasItem("New " + type + " Engine"));
        checker().verifyEquals("New R Engine should be available", Boolean.TRUE, items.get("New R Engine"));

        log("Verify a rejected save shows the server's error");
        EditEngineWindow window = scripts.openNewEngine(EngineType.R);
        checker().verifyEquals("Runs on", "This server", window.getRunsOn());
        window.setName(DEFAULT_ENGINE_NAME);
        window.setPath(_RReportHelper.getRExecutable().getAbsolutePath());
        window.clickButton("Submit", 0);
        assertExt4MsgBox("Unable to save duplicate engine name: " + DEFAULT_ENGINE_NAME, "OK");
        clickButton("Cancel", -1);
    }

    @Test
    public void testNoEngines()
    {
        ConfigureReportsAndScriptsPage scripts = ConfigureReportsAndScriptsPage.beginAt(this);

        log("Delete all R engine definitions");
        scripts.deleteAllREngines();

        log("Verify user is notified of lack of engines in folder management page");
        goToProjectHome();
        goToFolderManagement().goToRConfigTab();
        assertElementPresent(Locator.tagWithText("h4", "No Available R Configurations"));
    }

    @Override
    protected @Nullable String getProjectName()
    {
        return "RConfigTestProject";
    }

    @Override
    public List<String> getAssociatedModules()
    {
        return null;
    }
}
