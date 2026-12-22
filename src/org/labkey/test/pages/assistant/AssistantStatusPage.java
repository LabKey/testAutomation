package org.labkey.test.pages.assistant;

import org.labkey.test.Locator;
import org.labkey.test.WebDriverWrapper;
import org.labkey.test.WebTestHelper;
import org.labkey.test.components.html.Table;
import org.labkey.test.pages.LabKeyPage;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import java.util.List;

/**
 * Wraps admin-AssistantStatus, rendered by {@code McpServiceImpl.getAssistantStatusView()}
 */
public class AssistantStatusPage extends LabKeyPage<AssistantStatusPage.ElementCache>
{
    public AssistantStatusPage(WebDriver driver)
    {
        super(driver);
    }

    public static AssistantStatusPage beginAt(WebDriverWrapper webDriverWrapper)
    {
        webDriverWrapper.beginAt(WebTestHelper.buildURL("admin", "AssistantStatus"));
        return new AssistantStatusPage(webDriverWrapper.getDriver());
    }

    public String getMcpServerStatus()
    {
        return Locator.tag("span").findElement(elementCache().statusValueCell("mcpStatus")).getText();
    }

    public String getLlmModel()
    {
        return getStatusValue("model");
    }

    public String getGuardrailStatus()
    {
        return getStatusValue("guardrailStatus");
    }

    public String getEmbedding()
    {
        return getStatusValue("embedding");
    }

    public String getVectorStore()
    {
        return getStatusValue("vectorStore");
    }

    public int getMcpSessionCount()
    {
        return Integer.parseInt(getStatusValue("sessionCount"));
    }

    public String getOptionalFeaturesHref()
    {
        return Locator.tag("a").findElement(elementCache().statusValueCell("mcpStatus")).getAttribute("href");
    }

    public String getSecretsPageHref()
    {
        return Locator.tag("a").findElement(elementCache().statusValueCell("apiKeys")).getAttribute("href");
    }

    /**
     * @param statusRow the row's {@code data-status-row} value
     */
    public String getStatusValue(String statusRow)
    {
        return elementCache().statusValueCell(statusRow).getText();
    }

    /**
     * @return rows of the MCP sessions table, in page order (most idle first); empty when there are no sessions
     */
    public List<McpSession> getMcpSessions()
    {
        return elementCache().sessionTableLoc.findOptionalElement(getDriver())
                .map(el -> new Table(getDriver(), el).getTableData())
                .orElse(List.of())
                .stream()
                .map(row -> new McpSession(row.get("Session"), row.get("User"), row.get("Client"), row.get("Remote address"), row.get("Age"), row.get("Idle")))
                .toList();
    }

    @Override
    protected ElementCache newElementCache()
    {
        return new ElementCache();
    }

    protected class ElementCache extends LabKeyPage<ElementCache>.ElementCache
    {
        final WebElement statusTable = Locator.tagWithName("table", "status-table").findWhenNeeded(this);
        final Locator sessionTableLoc = Locator.tagWithText("h4", "MCP sessions").followingSibling("table");

        WebElement statusValueCell(String statusRow)
        {
            return Locator.tag("tr").withAttribute("data-status-row", statusRow).childTag("td").index(1)
                    .findElement(statusTable);
        }
    }

    /**
     * @param sessionId truncated session ID prefix, as displayed
     * @param age formatted duration since session start
     * @param idle formatted duration since last activity
     */
    public record McpSession(String sessionId, String user, String client, String remoteAddress, String age, String idle) { }
}
