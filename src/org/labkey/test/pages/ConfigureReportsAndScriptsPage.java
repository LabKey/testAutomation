/*
 * Copyright (c) 2014-2026 LabKey Corporation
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
package org.labkey.test.pages;

import org.jetbrains.annotations.Nullable;
import org.labkey.test.Locator;
import org.labkey.test.WebDriverWrapper;
import org.labkey.test.WebTestHelper;
import org.labkey.test.components.ext4.Checkbox;
import org.labkey.test.components.ext4.Window;
import org.labkey.test.components.html.Input;
import org.labkey.test.util.Ext4Helper;
import org.labkey.test.util.LogMethod;
import org.labkey.test.util.LoggedParam;
import org.labkey.test.util.TestLogger;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.labkey.test.components.ext4.Window.Window;

/**
 * org.labkey.query.reports.ReportsController.ConfigureReportsAndScriptsAction
 */
public class ConfigureReportsAndScriptsPage extends LabKeyPage
{
    private static final String DEFAULT_ENGINE = "Mozilla Rhino";
    private static final String EDIT_WINDOW_TITLE = "Edit Engine Configuration";

    public ConfigureReportsAndScriptsPage(WebDriver test)
    {
        super(test);
        waitForEnginesGrid();
    }

    public static ConfigureReportsAndScriptsPage beginAt(WebDriverWrapper driver)
    {
        driver.beginAt(WebTestHelper.buildURL("core", "configureReportsAndScripts"));
        return new ConfigureReportsAndScriptsPage(driver.getDriver());
    }

    public void waitForEnginesGrid()
    {
        waitForElement(Locators.enginesGridRowForName(DEFAULT_ENGINE));
    }

    public boolean isEnginePresentForLanguage(String language)
    {
        return isElementPresent(Locators.enginesGridRowForLanguage(language));
    }

    public boolean isEnginePresent(String engineName)
    {
        return isElementPresent(Locators.enginesGridRowForName(engineName));
    }

    /** Makes the engine the site default for every context it can run in. */
    public void setSiteDefault(String engineName)
    {
        setSiteDefault(engineName, EngineContext.values());
    }

    public void setSiteDefault(String engineName, EngineContext... contexts)
    {
        log("Ensure " + engineName + " is the site default engine for " + List.of(contexts));
        EditEngineWindow editEngineWindow = editEngine(engineName);
        boolean changed = false;
        for (EngineContext context : contexts)
        {
            if (editEngineWindow.isSiteDefaultEditable(context) && !editEngineWindow.isSiteDefault(context))
            {
                editEngineWindow.setSiteDefault(context, true);
                changed = true;
            }
        }
        if (!changed)
        {
            log(engineName + " is already the site default engine");
            click(Locator.linkWithText("Cancel"));
            _ext4Helper.waitForMaskToDisappear();
            return;
        }
        log("Change site default engine to " + engineName);
        editEngineWindow.clickButton("Submit", 0);
        // Taking a context over from another engine asks for confirmation
        if (getAlertIfPresent() != null)
            acceptAlert();
        editEngineWindow.waitForClose();
        _ext4Helper.waitForMaskToDisappear();
    }

    /** The Add menu's entries, keyed by label, with whether each can be chosen. */
    public Map<String, Boolean> getAddMenuItems()
    {
        clickButton("Add", 0);
        Locator.XPathLocator itemLoc = Locator.id("mainMenu").append(Locator.tagWithClass("div", "x4-menu-item"));
        waitForElement(itemLoc);
        Map<String, Boolean> items = new LinkedHashMap<>();
        for (WebElement item : itemLoc.findElements(getDriver()))
        {
            String label = item.getText().split("\n")[0].trim();
            items.put(label, !item.getAttribute("class").contains("x4-menu-item-disabled"));
        }
        clickButton("Add", 0); // close the menu
        return items;
    }

    @LogMethod
    public void addEngineWithDefaults(@LoggedParam EngineType type)
    {
        addEngine(type, new EngineConfig());
    }

    @LogMethod
    public void addEngine(@LoggedParam EngineType type, EngineConfig engineConfig)
    {
        EditEngineWindow configWindow = openNewEngine(type);
        engineConfig.configureEngine(configWindow);

        String language = getFormElement(Locator.id("editEngine_languageName-inputEl"));

        configWindow.submit();
        waitForElement(Locators.enginesGridRowForLanguage(language));
    }

    /** Opens the edit dialog for a new engine of the type without saving it. */
    public EditEngineWindow openNewEngine(EngineType type)
    {
        String menuText = "New " + type + " Engine";
        _ext4Helper.clickExt4MenuButton(false, Locator.id("btn_addEngine"), false, menuText);
        WebElement menuItem = Locator.menuItem(menuText).findOptionalElement(getDriver()).orElse(null);
        if (menuItem != null)
        {
            mouseOver(menuItem);
            menuItem.click(); // Retry for unresponsive button
        }
        return new EditEngineWindow();
    }

    public void deleteEngine(String engineName)
    {
        WebElement engineRow = selectEngineNamed(engineName);

        deleteSelectedEngine(engineRow);
    }

    @LogMethod
    public void deleteEnginesFromList(@LoggedParam List<String> engineNames)
    {
        List<String> defaultNames = new ArrayList<>();
        for (String engineName : engineNames)
        {
            if (isEnginePresent(engineName)) {
                WebElement engineRow = selectEngineNamed(engineName);
                if (Locators.isSiteDefault(engineRow))
                {
                    defaultNames.add(engineName);
                }
                else
                {
                    deleteSelectedEngine(engineRow);
                }
            }
        }

        // A site default can only be deleted once no other engine of its language remains
        for (String defaultName : defaultNames)
            deleteSelectedEngine(selectEngineNamed(defaultName));
    }

    public void deleteAllDockerEngines()
    {
        List<String> dockerEngineNames = new ArrayList<>();
        String defaultDockerR = null;

        List<WebElement> engines = Locators.enginesGridRowForLanguageSandboxed("R").findElements(getDriver());
        for (WebElement engine : engines)
        {
            engine.click();
            clickButton("Edit", 0);
            Window(getDriver()).withTitle(EDIT_WINDOW_TITLE).waitFor();
            if (isElementPresent(Locator.id("dockerimage-imageName-labelEl")))
            {
                String engineName = Locator.id("editEngine_name-inputEl").findElement(getDriver()).getAttribute("value");
                if (_ext4Helper.isChecked(EngineContext.REPORT.getCheckbox()))
                {
                    defaultDockerR = engineName;
                }
                else
                {
                    dockerEngineNames.add(engineName);
                }
            }
            click(Locator.linkWithText("Cancel"));
        }

        deleteEnginesFromList(dockerEngineNames);
        if (defaultDockerR != null)
            deleteEngine(defaultDockerR);
    }

    @LogMethod
    public void deleteAllREngines()
    {
        WebElement engineRow;
        while ((engineRow = Locators.enginesGridRowForLanguage("R").findElements(getDriver()).stream()
                .filter(row -> !Locators.isSiteDefault(row)).findFirst().orElse(null)) != null)
        {
            deleteSelectedEngine(engineRow);
        }

        // A site default can only be deleted once no other engine of its language remains
        while ((engineRow = selectFirstREngine()) != null)
            deleteSelectedEngine(engineRow);
    }

    @LogMethod(quiet = true)
    public EditEngineWindow editEngine(@LoggedParam String engineName)
    {
        selectEngineNamed(engineName);

        clickButton("Edit", 0);

        return new EditEngineWindow();
    }

    @LogMethod(quiet = true)
    public void updateEngine(@LoggedParam EngineConfig engineConfig)
    {
        EditEngineWindow editEngineWindow = editEngine(engineConfig.getName());
        engineConfig.configureEngine(editEngineWindow);
        editEngineWindow.submit();
        _ext4Helper.waitForMaskToDisappear();
    }

    private void deleteSelectedEngine(WebElement selectedEngineRow)
    {
        selectedEngineRow.click();
        clickButton("Delete", 0);

        Window(getDriver()).withTitle("Delete Engine Configuration").waitFor();

        String confirmationMessage = Locator.byClass("x4-window-body").findElement(getDriver()).getText();

        String engineName = confirmationMessage.substring(confirmationMessage.indexOf(":") + 1).replace("?", "");
        TestLogger.log("Deleting: " + engineName);

        clickButton("Yes", 0);
        waitForElementToDisappear(Locators.enginesGridRowForName(engineName));
        waitForEnginesGrid();
        sleep(5000); //wait for store and view update
    }

    private WebElement selectEngineNamed(String engineName)
    {
        Locator engineRowLoc = Locators.enginesGridRowForName(engineName);
        waitForElement(engineRowLoc);
        WebElement engineRow = engineRowLoc.findElement(getDriver());
        engineRow.click();
        return engineRow;
    }

    @Nullable
    private WebElement selectFirstREngine()
    {
        Locator engineLoc = Locators.enginesGridRowForLanguage("R");
        WebElement engineRow = engineLoc.findElementOrNull(getDriver());
        if (engineRow != null)
            engineRow.click();
        return engineRow;
    }

    public EditEngineWindow editDefaultEngine(String engineLanguage)
    {
        Locator engineLoc = Locators.defaultEnginesGridRowForLanguage(engineLanguage);
        WebElement engineRow = engineLoc.findElement(getDriver());
        doubleClick(engineRow);
        return new EditEngineWindow();
    }

    public class EditEngineWindow extends Window
    {
        private final Input _nameInput =
            Input.Input(Locator.id("editEngine_name-inputEl"), getDriver()).findWhenNeeded(this);
        private final Input _languageNameInput =
            Input.Input(Locator.id("editEngine_languageName-inputEl"), getDriver()).findWhenNeeded(this);
        private final Input _languageVersionInput =
            Input.Input(Locator.id("editEngine_languageVersion-inputEl"), getDriver()).findWhenNeeded(this);
        private final Input _extensionsInput =
            Input.Input(Locator.id("editEngine_extensions-inputEl"), getDriver()).findWhenNeeded(this);
        private final Input _exePathInput =
            Input.Input(Locator.id("editEngine_exePath-inputEl"), getDriver()).findWhenNeeded(this);
        private final Input _exeCommandInput =
            Input.Input(Locator.id("editEngine_exeCommand-inputEl"), getDriver()).findWhenNeeded(this);
        private final Input _outputFileNameInput =
            Input.Input(Locator.id("editEngine_outputFileName-inputEl"), getDriver()).findWhenNeeded(this);

        public EditEngineWindow()
        {
            super(EDIT_WINDOW_TITLE, ConfigureReportsAndScriptsPage.this.getDriver());
        }

        public String getName()
        {
            return _nameInput.get();
        }

        public void setName(String name)
        {
            _nameInput.set(name);
        }

        public String getLanguageName()
        {
            return _languageNameInput.get();
        }

        public void setLanguage(String language)
        {
            _languageNameInput.set(language);
        }

        public String getLanguageVersion()
        {
            return _languageVersionInput.get();
        }

        public void setVersion(String version)
        {
            _languageVersionInput.set(version);
        }

        public String getExtensions()
        {
            return _extensionsInput.get();
        }

        public void setExtensions(String extensions)
        {
            _extensionsInput.set(extensions);
        }

        public String getPath()
        {
            return _exePathInput.get();
        }

        public void setPath(String path)
        {
            _exePathInput.set(path);
        }

        public String getCommand()
        {
            return _exeCommandInput.get();
        }

        public void setCommand(String command)
        {
            _exeCommandInput.set(command);
        }

        public String getOutputFileName()
        {
            return _outputFileNameInput.get();
        }

        public String getRunsOn()
        {
            return Locator.id("editEngine_runsOn-inputEl").findElement(this).getText();
        }

        public boolean isSiteDefault(EngineContext context)
        {
            return _ext4Helper.isChecked(context.getCheckbox());
        }

        /** False for a context the engine can't run, or one it is the protected site default for. */
        public boolean isSiteDefaultEditable(EngineContext context)
        {
            return context.getCheckbox().findElement(this).getAttribute("disabled") == null;
        }

        public void setSiteDefault(EngineContext context, boolean checked)
        {
            new Checkbox(context.getCheckbox().findElement(this)).set(checked);
        }

        public void setOutputFileName(String outputFileName)
        {
            _outputFileNameInput.set(outputFileName);
        }

        public void submit()
        {
            clickButton("Submit", true);
        }
    }

    /** Engine kinds by their "New ... Engine" Add menu label */
    public enum EngineType
    {
        PERL("Perl"),
        JUPYTER_REPORT("Jupyter Report"), // IPYNB
        REMOTE_R("Rserve"),
        REMOTE_R_RUNNER("Remote R"),
        R("R"),
        EXTERNAL("External"),
        R_DOCKER("R Docker"),
        PYTHON("Python"),
        ;

        private final String _label;

        EngineType(String label)
        {
            _label = label;
        }

        @Override
        public String toString()
        {
            return _label;
        }
    }

    public enum EngineContext
    {
        REPORT("report", "Reports"),
        TRANSFORM("transform", "Transform scripts"),
        PIPELINE("pipeline", "Pipelines"),
        ;

        private final String _name;
        private final String _label;

        EngineContext(String name, String label)
        {
            _name = name;
            _label = label;
        }

        /** As shown in the engines grid's 'Site Default For' column */
        public String getLabel()
        {
            return _label;
        }

        public Locator.XPathLocator getCheckbox()
        {
            return Locator.id("editEngine_default_" + _name + "-inputEl");
        }
    }

    public static class EngineConfig
    {
        private String _name;
        private String _language;
        private String _version;
        private String _extensions;
        private File _path;
        private String _command;
        private String _outputFileName;

        public EngineConfig() { }

        public EngineConfig(File path)
        {
            _path = path;
        }

        public Map<Locator, String> getConfigMap()
        {
            Map<Locator, String> configMap = new HashMap<>();
            configMap.put(Locator.id("editEngine_name-inputEl"), getName());
            configMap.put(Locator.id("editEngine_languageName-inputEl"), getLanguageName());
            configMap.put(Locator.id("editEngine_languageVersion-inputEl"), getLanguageVersion());
            configMap.put(Locator.id("editEngine_extensions-inputEl"), getExtensions());
            String value = getPath() != null ? getPath().getAbsolutePath() : null;
            configMap.put(Locator.id("editEngine_exePath-inputEl"), value);
            configMap.put(Locator.id("editEngine_exeCommand-inputEl"), getCommand());
            configMap.put(Locator.id("editEngine_outputFileName-inputEl"), getOutputFileName());

            return configMap;
        }

        public String getName()
        {
            return _name;
        }

        public EngineConfig setName(String name)
        {
            _name = name;
            return this;
        }

        public String getLanguageName()
        {
            return _language;
        }

        public EngineConfig setLanguage(String language)
        {
            _language = language;
            return this;
        }

        public String getLanguageVersion()
        {
            return _version;
        }

        public EngineConfig setVersion(String version)
        {
            _version = version;
            return this;
        }

        public String getExtensions()
        {
            return _extensions;
        }

        public EngineConfig setExtensions(String extensions)
        {
            _extensions = extensions;
            return this;
        }

        public File getPath()
        {
            return _path;
        }

        public EngineConfig setPath(File path)
        {
            _path = path;
            return this;
        }

        public String getCommand()
        {
            return _command;
        }

        public EngineConfig setCommand(String command)
        {
            _command = command;
            return this;
        }

        public String getOutputFileName()
        {
            return _outputFileName;
        }

        public EngineConfig setOutputFileName(String outputFileName)
        {
            _outputFileName = outputFileName;
            return this;
        }

        public void configureEngine(EditEngineWindow configWindow)
        {
            for (Map.Entry<Locator, String> entry : getConfigMap().entrySet())
            {
                if (entry.getValue() != null)
                {
                    configWindow.getWrapper().setFormElement(entry.getKey(), entry.getValue());
                }
            }
        }

        @Override
        public String toString()
        {
            return getName() != null ? getName() : getClass().getSimpleName();
        }
    }

    public static class RServeEngineConfig extends EngineConfig
    {
        private final String _remoteReportsTemp;
        private final String _remoteData;
        private String _userName;
        private String _password;
        private String _portNumber;
        private String _machine;

        public RServeEngineConfig(String remoteReportsTemp, String remoteData)
        {
            _remoteReportsTemp = remoteReportsTemp;
            _remoteData = remoteData;
        }

        public RServeEngineConfig()
        {
            this(null, null);
        }

        @Override
        public File getPath()
        {
            return null;
        }

        @Override
        public EngineConfig setPath(File path)
        {
            throw new UnsupportedOperationException();
        }

        public String getUserName()
        {
            return _userName;
        }

        public EngineConfig setUserName(String userName)
        {
            _userName = userName;
            return this;
        }

        public String getPassword()
        {
            return _password;
        }

        public EngineConfig setPassword(String password)
        {
            _password = password;
            return this;
        }

        public String getPortNumber()
        {
            return _portNumber;
        }

        public EngineConfig setPortNumber(String portNumber)
        {
            _portNumber = portNumber;
            return this;
        }

        public String getMachine()
        {
            return _machine;
        }

        public EngineConfig setMachine(String machine)
        {
            _machine = machine;
            return this;
        }

        @Override
        public Map<Locator, String> getConfigMap()
        {
            Map<Locator, String> configMap = super.getConfigMap();

            configMap.put(Locator.id("editEngine_user-inputEl"), getUserName());
            configMap.put(Locator.id("editEngine_password-inputEl"), getPassword());
            configMap.put(Locator.id("editEngine_port-inputEl"), getPortNumber());
            configMap.put(Locator.id("editEngine_machine-inputEl"), getMachine());

            return configMap;
        }

        @Override
        public void configureEngine(EditEngineWindow configWindow)
        {
            // Might need to set the change password checkbox
            new Checkbox(Locator.id("editEngine_changePassword-inputEl").findElement(configWindow))
                    .set(getUserName() != null || getPassword() != null);
            super.configureEngine(configWindow);

            if (_remoteReportsTemp != null)
            {
                Locator.tag("input").withLabel("Mapped").findElement(configWindow).click();
                TestLogger.debug("Configuring the path mapping");
                configWindow.getWrapper().click(Locator.tagWithClassContaining("td", "remoteURI").index(0));
                Locator.name("remoteURI").findElement(configWindow.getWrapper().getDriver()).sendKeys(_remoteReportsTemp);

                configWindow.getWrapper().click(Locator.tagWithClassContaining("td", "remoteURI").index(1));
                Locator.name("remoteURI").findElement(configWindow.getWrapper().getDriver()).sendKeys(_remoteData);
            }
            else
            {
                Locator.tag("input").withLabel("Auto").findElement(configWindow).click();
            }
        }
    }

    public static class Locators
    {
        private static final int nameColumnIndex = 0;
        private static final int languageColumnIndex = 1;
        private static final int siteDefaultColumnIndex = 5;

        public static Locator.XPathLocator enginesGrid = Locator.id("enginesGrid");

        public static boolean isSiteDefault(WebElement engineRow)
        {
            return !Locator.xpath("./td[" + (siteDefaultColumnIndex + 1) + "]").findElement(engineRow).getText().isBlank();
        }

        public static Locator enginesGridRowForName(String engineName)
        {
            return enginesGrid.append(Locator.tagWithClass("tr", "x4-grid-row").withDescendant(Locator.tagWithText("b", engineName)));
        }

        public static Locator.XPathLocator enginesGridRowForLanguage(String engineLanguage)
        {
            return enginesGrid.append(Locator.tagWithClass("tr", "x4-grid-row").withDescendant(Locator.tag("td").position(languageColumnIndex + 1).withText(engineLanguage)));
        }

        public static Locator defaultEnginesGridRowForLanguage(String engineLanguage)
        {
            return enginesGridRowForLanguage(engineLanguage).withDescendant(Locator.tag("td").position(siteDefaultColumnIndex + 1).containing(EngineContext.REPORT.getLabel()));
        }

        public static Locator enginesGridRowForLanguageSandboxed(String engineLanguage)
        {
            return enginesGridRowForLanguage(engineLanguage).withDescendant(Locator.tag("td").position(nameColumnIndex + 1).containing("sandboxed : true"));
        }

        public static Locator enginesGridRowForLanguageNotSandboxed(String engineLanguage)
        {
            return enginesGridRowForLanguage(engineLanguage).withDescendant(Locator.tag("td").position(nameColumnIndex + 1).containing("sandboxed : false"));
        }

        public static Locator editEngineWindow = Ext4Helper.Locators.window("Edit Engine Configuration");
    }
}
