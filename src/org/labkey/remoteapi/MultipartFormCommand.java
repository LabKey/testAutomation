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
package org.labkey.remoteapi;

import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.apache.hc.core5.http.ContentType;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A multipart form POST of text fields and file parts. Pass {@code viewAction} to post to a FormViewAction's .view URL;
 * those take the CSRF header the connection sends and redirect on success, but redisplay a rejected form with a 200.
 */
public class MultipartFormCommand extends PostCommand<CommandResponse>
{
    private final boolean _viewAction;
    private final Map<String, String> _fields = new LinkedHashMap<>();
    private final Map<String, FilePart> _files = new LinkedHashMap<>();

    public MultipartFormCommand(String controller, String action)
    {
        this(controller, action, false);
    }

    public MultipartFormCommand(String controller, String action, boolean viewAction)
    {
        super(controller, action);
        _viewAction = viewAction;
    }

    public MultipartFormCommand field(String name, String value)
    {
        _fields.put(name, value);
        return this;
    }

    public MultipartFormCommand file(String partName, String fileName, byte[] contents)
    {
        return file(partName, fileName, contents, ContentType.APPLICATION_OCTET_STREAM);
    }

    public MultipartFormCommand file(String partName, String fileName, byte[] contents, ContentType contentType)
    {
        _files.put(partName, new FilePart(fileName, contents, contentType));
        return this;
    }

    public MultipartFormCommand file(String partName, File file) throws IOException
    {
        return file(partName, file.getName(), Files.readAllBytes(file.toPath()));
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
