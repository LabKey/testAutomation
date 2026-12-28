<%
/*
 * Copyright (c) 2008-2026 LabKey Corporation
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
%>
<%@ page import="com.dumbster.smtp.SmtpMessage" %>
<%@ page import="jakarta.mail.MessagingException" %>
<%@ page import="jakarta.mail.internet.MimeMessage" %>
<%@ page import="org.apache.commons.lang3.ArrayUtils" %>
<%@ page import="org.labkey.api.data.Container" %>
<%@ page import="org.labkey.api.util.HtmlString" %>
<%@ page import="org.labkey.api.util.HtmlStringBuilder" %>
<%@ page import="org.labkey.api.util.MailHelper" %>
<%@ page import="org.labkey.api.view.HttpView" %>
<%@ page import="org.labkey.api.view.JspView" %>
<%@ page import="org.labkey.api.view.template.ClientDependencies" %>
<%@ page import="org.labkey.dumbster.DumbsterController" %>
<%@ page import="org.labkey.dumbster.model.DumbsterManager" %>
<%@ page import="org.labkey.dumbster.view.MailPage" %>
<%@ page import="java.util.Iterator" %>
<%@ page import="java.util.Map" %>
<%@ page import="static org.labkey.api.util.DOM.A" %>
<%@ page import="static org.labkey.api.util.DOM.Attribute.href" %>
<%@ page import="static org.labkey.api.util.DOM.Attribute.target" %>
<%@ page import="static org.labkey.api.util.DOM.DIV" %>
<%@ page import="static org.labkey.api.util.DOM.LK.errorClass" %>
<%@ page import="static org.labkey.api.util.DOM.SPAN" %>
<%@ page import="static org.labkey.api.util.DOM.TD" %>
<%@ page import="static org.labkey.api.util.DOM.at" %>
<%@ page import="static org.labkey.api.util.DOM.cl" %>
<%@ page import="static org.labkey.api.util.DOM.createHtml" %>
<%@ page extends="org.labkey.api.jsp.JspBase" %>
<%@ taglib prefix="labkey" uri="http://www.labkey.org/taglib" %>
<%!
    @Override
    public void addClientDependencies(ClientDependencies dependencies)
    {
        dependencies.add("Ext4");
    }
%>
<%
    JspView<MailPage> me = HttpView.currentView();
    MailPage pageInfo = me.getModelBean();
    Container c = getContainer();
    SmtpMessage[] messages = pageInfo.getMessages();
    if ("true".equals(request.getParameter("reverse"))) ArrayUtils.reverse(messages);
    boolean recorder = pageInfo.isEnableRecorder();

    String tableId = makeId("EmailRecord");
    String renderId = makeId("emailRecordEmpty-");

    %><p id="emailRecordError" class="labkey-error" style="display: none;">&nbsp;</p><%

%>
<script type="text/javascript" nonce="<%=getScriptNonce()%>">
function toggleBody(id)
{
    var el = Ext4.get(id);
    if (el)
        el.setDisplayed(el.isDisplayed() ? "none" : "");
}

function toggleRecorder(checkbox)
{
    var checked = checkbox.checked;

    var showError = function(show, message)
    {
        var el = Ext4.get("emailRecordError");
        if (el)
        {
            if (message)
                el.update(message);
            el.setDisplayed(show ? "" : "none");
        }
    };

    var onUpdateFailure = function(response, error)
    {
        if (!error)
            error = "Failed to update email recorder status.";
        showError(true, error);

        // Reset to its initial value.
        checkbox.checked = !checked;
    };

    var onUpdateSuccess = function(response)
    {
        var json;
        var contentType = response.getResponseHeader('Content-Type');
        if (contentType && contentType.indexOf('application/json') >= 0)
            json = Ext4.decode(response.responseText);
        if (json && json.error)
            onUpdateFailure(response, json.error);
        else
        {
            showError(false);

            if (checked)
            {
                var t = document.getElementById(<%=q(tableId)%>);
                var len = t.rows.length;
                for (var i = len - 1; i > 1; i--)
                    t.deleteRow(i);
                Ext4.get(<%=q(renderId)%>).setDisplayed("");
            }
        }
    };

    Ext4.Ajax.request({
        url : LABKEY.ActionURL.buildURL('dumbster', 'setRecordEmail') + '?record=' + checked,
        method : 'POST',
        success: onUpdateSuccess,
        failure: onUpdateFailure
    });
}
</script>
<!--Fake data region for ease of testing.-->
<table id="<%=h(tableId)%>" class="labkey-data-region-legacy labkey-show-borders">
    <colgroup><col style="width: 120px"/><col style="width: 120px"/><col style="width: 125px"/><col style="width: 400px"></colgroup>
    <thead>
    <tr>
        <th class="labkey-column-header labkey-col-header-filter" style="text-align: left;"><div>To</div></th>
        <th class="labkey-column-header labkey-col-header-filter" style="text-align: left;"><div>From</div></th>
        <th class="labkey-column-header labkey-col-header-filter" style="text-align: left;"><div>Date/Time</div></th>
        <th class="labkey-column-header labkey-col-header-filter" style="text-align: left;"><div>Message</div></th>
        <th class="labkey-column-header labkey-col-header-filter" style="text-align: left;"><div>Headers</div></th>
        <th colspan="3" class="labkey-column-header labkey-col-header-filter" style="text-align: center;"><div>View</div></th>
    </tr>
    <tr id="<%=h(renderId)%>" style="display: <%=unsafe(messages.length > 0 ? "none" : "")%>;"><td colspan="6">No email recorded.</td></tr>
    </thead>
    <%
    if (messages.length > 0)
    {
        int rowIndex = 0;
        for (SmtpMessage m : messages)
        {
            if (rowIndex++ % 2 == 0)
            {    %><tr class="labkey-alternate-row"><% }
            else
            {    %><tr class="labkey-row"><% }


            HtmlStringBuilder headers = HtmlStringBuilder.of();
            Iterator<String> i = m.getHeaderNames();

            while (i.hasNext())
            {
                String header = i.next();
                headers.append(header)
                    .append(": ")
                    .append(m.getHeaderValue(header))
                    .append(HtmlString.BR)
                    .append("\n");
            }

            boolean hasHtml = false;
            boolean hasText = false;
            HtmlString body;
            try
            {
                MimeMessage mimeMessage = DumbsterManager.convertToMimeMessage(m);
                Map<String, String> map = MailHelper.getBodyParts(mimeMessage);

                hasHtml = map.get("text/html") != null;
                hasText = map.get("text/plain") != null;

                if (hasHtml)
                {
                    // Show captured HTML email as sent
                    body = HtmlString.unsafe(map.get("text/html"));
                }
                else if (hasText)
                {
                    body = h(map.get("text/plain"));
                }
                else
                {
                    body = createHtml(DIV(errorClass(), "No message body"));
                }
            }
            catch (MessagingException e)
            {
                body = createHtml(DIV(errorClass(), "Error parsing email: " + e.getMessage()));
            }
%>
            <td><%=h(m.getHeaderValue("To"))%></td>
            <td><%=h(m.getHeaderValue("From"))%></td>
            <td><%=formatDateTime(m.getCreatedTimestamp())%></td>
            <%
                var idSubject = "subject_" + rowIndex;
                var idHeaders = "headers_" + rowIndex;
                addHandler(idSubject, "click", "toggleBody('email_body_" + rowIndex + "'); return false;");
                addHandler(idHeaders, "click", "toggleBody('email_headers_" + rowIndex + "'); return false;");
            %>
            <td><a id="<%=h(idSubject)%>"><%=h(m.getHeaderValue("Subject"))%></a>
                <div id="email_body_<%=rowIndex%>" style="display: none;"><hr><%=body%></div></td>
            <td><a id="<%=h(idHeaders)%>">View headers</a>
                <div id="email_headers_<%=rowIndex%>" style="display: none;"><hr><%=headers%></div></td><%
            // The three "errors" highlighted below are false positives. IntelliJ is resolving the wrong at() method. %>
            <%=hasHtml ? createHtml(TD(A(at(href, DumbsterController.getViewMessageURL(c, rowIndex - 1, "html")).at(target, "_messageHtml"), "HTML"))) : createHtml(TD(SPAN(cl("text-muted"), "HTML")))%>
            <%=hasText ? createHtml(TD(A(at(href, DumbsterController.getViewMessageURL(c, rowIndex - 1, "text")).at(target, "_messageText"), "Text"))) : createHtml(TD(SPAN(cl("text-muted"), "Text")))%>
            <%=createHtml(TD(A(at(href, DumbsterController.getViewMessageURL(c, rowIndex - 1, "raw")).at(target, "_messageText"), "Raw")))%>
        </tr>
<%
        }
    }
%>
</table>
<%
    if (getUser().hasRootAdminPermission())
    {
        addHandler("emailRecordOn", "click", "toggleRecorder(this);");
%>
        <input id="emailRecordOn" name="emailRecordOn" type="checkbox" <%=checked(recorder)%>> Record email messages sent
<%
    }
%>
