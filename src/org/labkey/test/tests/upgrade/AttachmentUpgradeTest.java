/*
 * Copyright (c) 2026 LabKey Corporation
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
package org.labkey.test.tests.upgrade;

import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpStatus;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.labkey.api.util.FileUtil;
import org.labkey.remoteapi.CommandResponse;
import org.labkey.remoteapi.Connection;
import org.labkey.remoteapi.PostCommand;
import org.labkey.remoteapi.SimplePostCommand;
import org.labkey.remoteapi.issues.IssueModel;
import org.labkey.remoteapi.issues.IssuesCommand;
import org.labkey.remoteapi.query.ContainerFilter;
import org.labkey.remoteapi.query.Filter;
import org.labkey.remoteapi.query.InsertRowsCommand;
import org.labkey.remoteapi.query.SelectRowsCommand;
import org.labkey.test.TestFileUtils;
import org.labkey.test.WebTestHelper;
import org.labkey.test.params.FieldDefinition;
import org.labkey.test.params.experiment.DataClassDefinition;
import org.labkey.test.params.list.IntListDefinition;
import org.labkey.test.util.EscapeUtil;
import org.labkey.test.util.TestUser;
import org.labkey.test.util.core.webdav.WebDavUploadHelper;
import org.labkey.test.util.core.webdav.WebDavUrlFactory;
import org.labkey.test.util.core.webdav.WebDavUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

/**
 * Validates attachment deduplication (core-26.017-26.018.sql). Setup attaches files of known content to each common
 * attachment parent type, putting identical bytes on several of them, and verification downloads each one.
 */
@Category({})
@BaseUpgradeTest.EarliestVersion("26.11")
public class AttachmentUpgradeTest extends BaseUpgradeTest
{
    private static final String PROJECT_NAME = "AttachmentUpgradeTest Project";
    private static final String WIKI_NAME = "attachmentUpgradeWiki";
    private static final String THREAD_TITLE = "Attachment upgrade message";
    private static final String ISSUE_LIST = "attachmentupgradeissues";
    private static final String ISSUE_TITLE = "Attachment upgrade issue";
    private static final String LIST_NAME = "AttachmentUpgradeList";
    private static final String DATA_CLASS = "AttachmentUpgradeDataClass";
    private static final String ATTACHMENT_FIELD = "File";
    private static final String REPORT_NAME = "Attachment Upgrade Report";
    private static final String FILE_SET = "attachmentUpgradeFileSet";
    private static final TestUser AVATAR_USER = new TestUser("attachment_upgrade_avatar@attachmentupgradetest.test");

    // Attached to every database parent below, so the upgrade has duplicates to collapse
    private static final String SHARED_FILE = "shared.txt";
    private static final byte[] SHARED_BYTES = text("attached to many parents");

    private static final String WIKI_FILE = "wiki.txt";
    private static final String MESSAGE_FILE = "message.txt";
    private static final String ISSUE_FILE = "issue.txt";
    private static final String LIST_FILE = "list.txt";
    private static final String DATA_CLASS_FILE = "dataclass.txt";
    private static final String FILE_SET_FILE = "fileset.txt";
    private static final byte[] LOGO_BYTES = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==");

    // Database parents that carry SHARED_FILE, by parent type
    private static final Set<String> SHARED_PARENT_TYPES = Set.of("Wiki", "Announcement", "IssueComment", "ListItem", "DataClass", "Report");

    @Override
    protected String getProjectName()
    {
        return PROJECT_NAME;
    }

    @Override
    protected void doCleanup(boolean afterTest)
    {
        _containerHelper.deleteProject(getProjectName(), afterTest);
        _userHelper.deleteUsers(afterTest, AVATAR_USER);
    }

    @Override
    protected void doSetup() throws Exception
    {
        _containerHelper.createProject(getProjectName(), "Collaboration");
        // Collaboration includes wiki and messages
        _containerHelper.enableModules(List.of("Issues", "List", "Experiment"));
        Connection cn = createDefaultConnection();

        SimplePostCommand saveWiki = new SimplePostCommand("wiki", "saveWiki");
        saveWiki.setJsonObject(new JSONObject().put("name", WIKI_NAME).put("title", WIKI_NAME).put("rendererType", "HTML").put("body", "<p>attachments</p>").put("pageVersionId", -1));
        String wikiEntityId = new JSONObject(saveWiki.execute(cn, getProjectName()).getParsedData()).getJSONObject("wikiProps").getString("entityId");
        new MultipartCommand("wiki", "attachFiles", false).field("entityId", wikiEntityId)
            .file("file1", SHARED_FILE, SHARED_BYTES).file("file2", WIKI_FILE, text(WIKI_FILE))
            .execute(cn, getProjectName());

        new MultipartCommand("announcements", "createThread", false).field("thread.title", THREAD_TITLE).field("thread.body", "attachments")
            .file("file1", SHARED_FILE, SHARED_BYTES).file("file2", MESSAGE_FILE, text(MESSAGE_FILE))
            .execute(cn, getProjectName());

        InsertRowsCommand insertIssueList = new InsertRowsCommand("issues", "IssueListDef");
        insertIssueList.addRow(Map.of("Label", ISSUE_LIST, "Kind", "IssueDefinition"));
        insertIssueList.execute(cn, getProjectName());
        IssueModel issue = new IssueModel().setTitle(ISSUE_TITLE).setComment("attachments").setAction(IssueModel.IssueAction.insert)
            .setAssignedTo(_userHelper.getUserId(getCurrentUser())).setIssueDefName(ISSUE_LIST).setPriority(3)
            .addAttachment(tempFile(SHARED_FILE, SHARED_BYTES)).addAttachment(tempFile(ISSUE_FILE, text(ISSUE_FILE)));
        IssuesCommand issuesCommand = new IssuesCommand();
        issuesCommand.setIssues(List.of(issue));
        issuesCommand.execute(cn, getProjectName());

        new IntListDefinition(LIST_NAME, "Key").addField(new FieldDefinition(ATTACHMENT_FIELD, FieldDefinition.ColumnType.Attachment)).create(cn, getProjectName());
        insertRowsWithFiles(cn, "lists", LIST_NAME, List.of(Map.of(), Map.of()), List.of(Map.entry(SHARED_FILE, SHARED_BYTES), Map.entry(LIST_FILE, text(LIST_FILE))));

        new DataClassDefinition(DATA_CLASS).addField(new FieldDefinition(ATTACHMENT_FIELD, FieldDefinition.ColumnType.Attachment)).create(cn, getProjectName());
        insertRowsWithFiles(cn, "exp.data", DATA_CLASS, List.of(Map.of("Name", "DC-1"), Map.of("Name", "DC-2")), List.of(Map.entry(SHARED_FILE, SHARED_BYTES), Map.entry(DATA_CLASS_FILE, text(DATA_CLASS_FILE))));

        new MultipartCommand("reports", "createAttachmentReport", true).field("viewName", REPORT_NAME).field("attachmentType", "local").field("shared", "true")
            .file("file", SHARED_FILE, SHARED_BYTES)
            .execute(cn, getProjectName());
        // View actions redisplay a rejected form with a 200, so confirm each one took effect
        assertEquals("Report attachments named " + SHARED_FILE, 1, selectRows("core", "Attachments", List.of("Parent"), new Filter("ParentType", "Report"), new Filter("Name", SHARED_FILE)).size());

        new MultipartCommand("admin", "resources", true).file("logoImage", "logo.png", LOGO_BYTES, ContentType.IMAGE_PNG).execute(cn, getProjectName());
        assertArrayEquals("Project logo", LOGO_BYTES, fetch(logoUrl()));

        AVATAR_USER.create(this);
        new MultipartCommand("user", "updateUserDetails", false).field("userId", String.valueOf(AVATAR_USER.getUserId())).field("merge", "true")
            .file("Avatar", "avatar.png", avatarBytes(), ContentType.IMAGE_PNG)
            .execute(cn, "/");

        // A named file set's directory must exist on the server, so create it in the project's file root
        new WebDavUploadHelper(getProjectName()).mkDir(FILE_SET);
        new MultipartCommand("filecontent", "addAttachmentDirectory", true).field("fileSetName", FILE_SET)
            .field("path", FileUtil.appendName(TestFileUtils.getDefaultFileRoot(getProjectName()), FILE_SET).getAbsolutePath())
            .execute(cn, getProjectName());
        fileSetHelper().putText(FILE_SET_FILE, FILE_SET_FILE);
    }

    @Test
    public void testWiki() throws Exception
    {
        String entityId = getParent("Wiki", WIKI_FILE);
        verifyDownload(WebTestHelper.buildURL("wiki", getProjectName(), "download", Map.of("entityId", entityId, "name", SHARED_FILE)), SHARED_BYTES);
        verifyDownload(WebTestHelper.buildURL("wiki", getProjectName(), "download", Map.of("entityId", entityId, "name", WIKI_FILE)), text(WIKI_FILE));
    }

    @Test
    public void testMessage() throws Exception
    {
        String entityId = getParent("Announcement", MESSAGE_FILE);
        verifyDownload(WebTestHelper.buildURL("announcements", getProjectName(), "download", Map.of("entityId", entityId, "name", SHARED_FILE)), SHARED_BYTES);
        verifyDownload(WebTestHelper.buildURL("announcements", getProjectName(), "download", Map.of("entityId", entityId, "name", MESSAGE_FILE)), text(MESSAGE_FILE));
    }

    @Test
    public void testIssueComment() throws Exception
    {
        Object issueId = selectRow("issues", ISSUE_LIST, "Title", ISSUE_TITLE).get("IssueId");
        String entityId = getParent("IssueComment", ISSUE_FILE);
        for (Map.Entry<String, byte[]> file : Map.of(SHARED_FILE, SHARED_BYTES, ISSUE_FILE, text(ISSUE_FILE)).entrySet())
            verifyDownload(WebTestHelper.buildURL("issues", getProjectName(), "download", Map.of("issueId", issueId, "entityId", entityId, "name", file.getKey())), file.getValue());
    }

    @Test
    public void testListItems() throws Exception
    {
        Object listId = selectRow("ListManager", "ListManager", "Name", LIST_NAME).get("ListId");
        for (Map.Entry<String, byte[]> file : Map.of(SHARED_FILE, SHARED_BYTES, LIST_FILE, text(LIST_FILE)).entrySet())
        {
            Object entityId = selectRow("lists", LIST_NAME, ATTACHMENT_FIELD, file.getKey(), "EntityId").get("EntityId");
            verifyDownload(WebTestHelper.buildURL("list", getProjectName(), "download", Map.of("listId", listId, "entityId", entityId, "name", file.getKey())), file.getValue());
        }
    }

    @Test
    public void testDataClassRows() throws Exception
    {
        for (Map.Entry<String, byte[]> file : Map.of(SHARED_FILE, SHARED_BYTES, DATA_CLASS_FILE, text(DATA_CLASS_FILE)).entrySet())
        {
            Object lsid = selectRow("exp.data", DATA_CLASS, ATTACHMENT_FIELD, file.getKey(), "LSID").get("LSID");
            verifyDownload(WebTestHelper.buildURL("experiment", getProjectName(), "dataClassAttachmentDownload", Map.of("lsid", lsid, "name", file.getKey(), "inline", false)), file.getValue());
        }
    }

    @Test
    public void testReport() throws Exception
    {
        String entityId = getParent("Report", SHARED_FILE);
        verifyDownload(WebTestHelper.buildURL("reports", getProjectName(), "download", Map.of("entityId", entityId, "name", SHARED_FILE)), SHARED_BYTES);
    }

    @Test
    public void testProjectLogo()
    {
        verifyDownload(logoUrl(), LOGO_BYTES);
    }

    private String logoUrl()
    {
        return WebTestHelper.getBaseURL() + "/" + EscapeUtil.encodeUriPath(getProjectName()) + "/logo.image";
    }

    // The server stores a re-rendered thumbnail, not the uploaded bytes
    @Test
    public void testAvatar() throws Exception
    {
        AVATAR_USER.load(this);
        byte[] thumbnail = download(WebTestHelper.buildURL("user", "/", "attachmentDownload", Map.of("userId", AVATAR_USER.getUserId(), "name", "Thumbnail")));
        if (thumbnail != null)
        {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(thumbnail));
            checker().verifyNotNull("Avatar thumbnail should be an image", image);
            if (image != null)
                checker().verifyEquals("Avatar thumbnail width", 256, image.getWidth());
        }
    }

    @Test
    public void testFileSet()
    {
        verifyDownload(WebTestHelper.buildURL("filecontent", getProjectName(), "sendFile", Map.of("fileSet", FILE_SET, "fileName", FILE_SET_FILE, "renderAs", "ATTACHMENT")), text(FILE_SET_FILE));
    }

    // Holds on every server that has run core-26.017-26.018.sql, including the leg that validates a build against itself
    @Test
    public void testSharedContentStoredOnce() throws Exception
    {
        List<Map<String, Object>> pointers = selectRows("core", "Attachments", List.of("ParentType", "AttachmentId"), new Filter("Name", SHARED_FILE));

        Set<Object> parentTypes = new HashSet<>();
        Set<Object> attachmentIds = new HashSet<>();
        pointers.forEach(row -> {
            parentTypes.add(row.get("ParentType"));
            attachmentIds.add(row.get("AttachmentId"));
        });

        checker().verifyEquals("Parent types carrying " + SHARED_FILE, SHARED_PARENT_TYPES, parentTypes);
        checker().verifyEquals("Attachments behind " + SHARED_FILE, 1, attachmentIds.size());
    }

    @Test
    public void testAttachAfterUpgrade() throws Exception
    {
        Connection cn = createDefaultConnection();
        String entityId = getParent("Wiki", WIKI_FILE);
        String name = "post-upgrade-" + System.currentTimeMillis() + ".txt";

        new MultipartCommand("wiki", "attachFiles", false).field("entityId", entityId).file("file1", name, SHARED_BYTES).execute(cn, getProjectName());
        verifyDownload(WebTestHelper.buildURL("wiki", getProjectName(), "download", Map.of("entityId", entityId, "name", name)), SHARED_BYTES);

        Set<Object> attachmentIds = new HashSet<>();
        for (String file : List.of(SHARED_FILE, name))
            attachmentIds.add(selectRows("core", "Attachments", List.of("AttachmentId"), new Filter("Parent", entityId), new Filter("Name", file)).getFirst().get("AttachmentId"));
        checker().verifyEquals("A new upload of existing content should reuse its attachment", 1, attachmentIds.size());
    }

    private static byte[] text(String contents)
    {
        return contents.getBytes(StandardCharsets.UTF_8);
    }

    private static File tempFile(String name, byte[] contents) throws IOException
    {
        return TestFileUtils.writeTempFile(name, new ByteArrayInputStream(contents));
    }

    // Avatars must be at least 256 pixels square
    private static byte[] avatarBytes() throws IOException
    {
        BufferedImage image = new BufferedImage(300, 300, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < image.getWidth(); x++)
            for (int y = 0; y < image.getHeight(); y++)
                image.setRGB(x, y, (x * 255 / image.getWidth()) << 16 | (y * 255 / image.getHeight()) << 8);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private WebDavUploadHelper fileSetHelper()
    {
        return new WebDavUploadHelper(WebDavUrlFactory.fromDirectoryUrl(WebDavUtils.buildBaseWebDavUrl(getProjectName(), "@filesets/" + FILE_SET)), WebDavUtils.beginSardine(getCurrentUser()));
    }

    /** One file per row, in the attachment field */
    private static void insertRowsWithFiles(Connection cn, String schemaName, String queryName, List<Map<String, Object>> rows, List<Map.Entry<String, byte[]>> files) throws Exception
    {
        MultipartCommand command = new MultipartCommand("query", "insertRows", false)
            .field("json", new JSONObject().put("schemaName", schemaName).put("queryName", queryName).put("rows", new JSONArray(rows)).toString());
        for (int i = 0; i < files.size(); i++)
            command.file(ATTACHMENT_FIELD + "::" + i, files.get(i).getKey(), files.get(i).getValue());
        command.execute(cn, "/" + PROJECT_NAME);
    }

    private List<Map<String, Object>> selectRows(String schemaName, String queryName, List<String> columns, Filter... filters) throws Exception
    {
        SelectRowsCommand command = new SelectRowsCommand(schemaName, queryName);
        if (!columns.isEmpty())
            command.setColumns(columns);
        for (Filter filter : filters)
            command.addFilter(filter);
        command.setContainerFilter(ContainerFilter.Current);
        return command.execute(createDefaultConnection(), getProjectName()).getRows();
    }

    private Map<String, Object> selectRow(String schemaName, String queryName, String column, Object value, String... columns) throws Exception
    {
        List<Map<String, Object>> rows = selectRows(schemaName, queryName, List.of(columns), new Filter(column, value));
        checker().fatal().verifyEquals("Rows in " + schemaName + "." + queryName + " where " + column + " = " + value, 1, rows.size());
        return rows.getFirst();
    }

    /** The EntityId of the parent of this type that holds the named attachment */
    private String getParent(String parentType, String name) throws Exception
    {
        List<Map<String, Object>> rows = selectRows("core", "Attachments", List.of("Parent"), new Filter("ParentType", parentType), new Filter("Name", name));
        checker().fatal().verifyEquals(parentType + " attachments named " + name, 1, rows.size());
        return (String) rows.getFirst().get("Parent");
    }

    private void verifyDownload(String url, byte[] expected)
    {
        byte[] actual = download(url);
        if (actual != null)
            checker().wrapAssertion(() -> assertArrayEquals("Downloaded contents of " + url, expected, actual));
    }

    private byte[] download(String url)
    {
        try
        {
            return fetch(url);
        }
        catch (Exception e)
        {
            checker().recordError(e);
            return null;
        }
    }

    private static byte[] fetch(String url) throws IOException
    {
        String absoluteUrl = url.startsWith("/") ? WebTestHelper.getBaseUrlWithoutContextPath() + url : url;
        try (CloseableHttpClient client = WebTestHelper.getHttpClient())
        {
            return client.execute(new HttpGet(absoluteUrl), response -> {
                if (response.getCode() != HttpStatus.SC_OK)
                    throw new IOException("Download status for " + absoluteUrl + ": " + response.getCode());
                return response.getEntity().getContent().readAllBytes();
            });
        }
    }

    /** A multipart POST; view actions take the CSRF header the connection sends and redirect on success */
    private static class MultipartCommand extends PostCommand<CommandResponse>
    {
        private final boolean _viewAction;
        private final Map<String, String> _fields = new LinkedHashMap<>();
        private final Map<String, FilePart> _files = new LinkedHashMap<>();

        MultipartCommand(String controller, String action, boolean viewAction)
        {
            super(controller, action);
            _viewAction = viewAction;
        }

        MultipartCommand field(String name, String value)
        {
            _fields.put(name, value);
            return this;
        }

        MultipartCommand file(String partName, String fileName, byte[] contents)
        {
            return file(partName, fileName, contents, ContentType.APPLICATION_OCTET_STREAM);
        }

        MultipartCommand file(String partName, String fileName, byte[] contents, ContentType contentType)
        {
            _files.put(partName, new FilePart(fileName, contents, contentType));
            return this;
        }

        @Override
        protected HttpPost createRequest(URI uri)
        {
            MultipartEntityBuilder builder = MultipartEntityBuilder.create();
            _fields.forEach((name, value) -> builder.addTextBody(name, value, ContentType.TEXT_PLAIN.withCharset(StandardCharsets.UTF_8)));
            _files.forEach((part, file) -> builder.addBinaryBody(part, file.contents(), file.contentType(), file.fileName()));

            HttpPost post = new HttpPost(_viewAction ? toViewUri(uri) : uri);
            post.setEntity(builder.build());
            return post;
        }

        private record FilePart(String fileName, byte[] contents, ContentType contentType) {}

        // Command always builds an .api URL
        private static URI toViewUri(URI uri)
        {
            try
            {
                return new URI(uri.getScheme(), uri.getAuthority(), uri.getPath().replaceFirst("\\.api$", ".view"), uri.getQuery(), null);
            }
            catch (URISyntaxException e)
            {
                throw new IllegalArgumentException(e);
            }
        }
    }
}
