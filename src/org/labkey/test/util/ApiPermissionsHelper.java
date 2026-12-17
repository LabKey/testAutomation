/*
 * Copyright (c) 2015-2026 LabKey Corporation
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
package org.labkey.test.util;

import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;
import org.junit.Assert;
import org.labkey.remoteapi.CommandException;
import org.labkey.remoteapi.CommandResponse;
import org.labkey.remoteapi.Connection;
import org.labkey.remoteapi.SimpleGetCommand;
import org.labkey.remoteapi.security.AddAssignmentCommand;
import org.labkey.remoteapi.security.AddGroupMembersCommand;
import org.labkey.remoteapi.security.BulkUpdateGroupCommand;
import org.labkey.remoteapi.security.CreateGroupCommand;
import org.labkey.remoteapi.security.DeleteGroupCommand;
import org.labkey.remoteapi.security.DeletePolicyCommand;
import org.labkey.remoteapi.security.GetContainersCommand;
import org.labkey.remoteapi.security.GetGroupPermsCommand;
import org.labkey.remoteapi.security.GetGroupPermsResponse;
import org.labkey.remoteapi.security.RemoveAssignmentCommand;
import org.labkey.test.BaseWebDriverTest;
import org.labkey.test.WebDriverWrapper;
import org.labkey.test.WebTestHelper;
import org.openqa.selenium.NotFoundException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public class ApiPermissionsHelper extends PermissionsHelper
{
    private final Supplier<Connection> _connectionSupplier;
    private final Supplier<String> _containerPathSupplier;

    private ApiPermissionsHelper(Supplier<Connection> connectionSupplier, Supplier<String> containerPathSupplier)
    {
        _connectionSupplier = connectionSupplier;
        _containerPathSupplier = containerPathSupplier;
    }

    public ApiPermissionsHelper(WebDriverWrapper driver, Supplier<Connection> connectionSupplier)
    {
        this(connectionSupplier, driver::getCurrentContainerPath);
    }

    public ApiPermissionsHelper(WebDriverWrapper test)
    {
        this(test, WebTestHelper::getRemoteApiConnection);
    }

    /**
     * For API-only operations against a specific container.
     */
    public ApiPermissionsHelper(String containerPath)
    {
        this(WebTestHelper::getRemoteApiConnection, () -> containerPath);
    }

    @Override
    protected Connection getConnection()
    {
        return _connectionSupplier.get();
    }

    private String getContainerPath()
    {
        return _containerPathSupplier.get();
    }

    private String getProject()
    {
        String project = StringUtils.stripStart(getContainerPath(), "/").split("/", 2)[0];
        return project.isBlank() ? "/" : project;
    }

    @Override
    public void assertNoPermission(String userOrGroupName, String permissionSetting)
    {
        String container = getContainerPath();
        List<String> roles = new ArrayList<>();
        if (userOrGroupName.contains("@"))
            roles.addAll(getUserRoles(container, userOrGroupName));
        else
            roles.addAll(getGroupRoles(container, userOrGroupName));

        Assert.assertFalse(String.format("%s had role: %s\nFound: %s", userOrGroupName, permissionSetting, StringUtils.join("\n", roles)),
                roles.contains(toRole(permissionSetting)));
    }

    @Override
    public void assertPermissionSetting(String userOrGroupName, String permissionSetting)
    {
        String container = getContainerPath();
        String expectedRole = toRole(permissionSetting);
        List<String> roles = new ArrayList<>();
        if (userOrGroupName.contains("@"))
            roles.addAll(getUserRoles(container, userOrGroupName));
        else
            roles.addAll(getGroupRoles(container, userOrGroupName));

        Assert.assertTrue(String.format("%s did not have role: %s\nFound: %s", userOrGroupName, expectedRole, StringUtils.join("\n", roles)),
                roles.contains(expectedRole) || "No Permissions".equals(permissionSetting) && roles.isEmpty());
    }

    public List<String> getGroupRoles(String container, String groupName)
    {
        List<Group> groups = getGroups(container);

        for (Group group : groups)
        {
            if (group.name().equals(groupName))
                return group.roles();
        }

        throw new NotFoundException("Group not found in '%s': %s. Found [%s]"
                .formatted(groupName, container, groups.stream().map(Group::name).collect(Collectors.joining(", "))));
    }

    @Override
    public boolean doesGroupExist(String groupName, String container)
    {
        return getProjectGroupId(groupName, container) != null;
    }

    @Override
    public boolean isUserInGroup(String memberToCheck, String groupName, String container, PrincipalType principalType)
    {
        List<String> inTheseGroups = new ArrayList<>();
        if (principalType == PrincipalType.USER)
        {
            try
            {
                getUserGroups(container, memberToCheck).forEach(group -> inTheseGroups.add((String) group.get("name")));
            }
            catch (CommandException ex)
            {
                return false;
            }
        }
        else if (principalType == PrincipalType.GROUP)
        {
            for (Group group : getGroups(container))
            {
                if (memberToCheck.equals(group.name()))
                {
                    inTheseGroups.addAll(group.memberOf());
                    break;
                }
            }
        }
        else
            throw new IllegalArgumentException(principalType.toString() + " not supported");

        return inTheseGroups.contains(groupName);
    }

    public boolean doesUserHaveRole(String userEmail, String roleName, String containerPath)
    {
        List<String> userRoles = getUserRoles(containerPath, userEmail);
        roleName = toRole(roleName);
        return userRoles.contains(roleName);
    }

    public record Group(int id, String name, boolean isProjectGroup, List<String> roles, List<String> memberOf)
    {
        @SuppressWarnings("unchecked")
        private static Group fromJson(Map<String, Object> json)
        {
            List<Map<String, Object>> memberOf = (List<Map<String, Object>>) json.get("groups");
            return new Group(
                    ((Number) json.get("id")).intValue(),
                    (String) json.get("name"),
                    (Boolean) json.get("isProjectGroup"),
                    List.copyOf((List<String>) json.get("roles")),
                    memberOf.stream().map(g -> (String) g.get("name")).toList());
        }
    }

    private List<Group> getGroups(String container)
    {
        Connection connection = getConnection();
        GetGroupPermsCommand command = new GetGroupPermsCommand();
        GetGroupPermsResponse response;
        try
        {
            response = command.execute(connection, container);
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException(e);
        }

        List<Map<String, Object>> groups = response.getProperty("container.groups");
        return groups.stream().map(Group::fromJson).toList();
    }

    private List<Group> getProjectGroups(String project)
    {
        List<Group> groups = getGroups(project);

        if (project.isEmpty() || project.equals("/"))
            return groups;

        return groups.stream().filter(Group::isProjectGroup).toList();
    }

    public List<Group> getSiteGroups()
    {
        return getGroups("/");
    }

    private Integer getProjectGroupId(String groupName, String project)
    {
        for (Group group : getProjectGroups(project))
        {
            if (groupName.equals(group.name()))
            {
                return group.id();
            }
        }
        return null;
    }

    private Integer getSiteGroupId(String groupName)
    {
        for (Group group : getSiteGroups())
        {
            if (groupName.equals(group.name()))
            {
                return group.id();
            }
        }
        return null;
    }

    public Integer getGroupId(String groupName)
    {
        Integer id = getSiteGroupId(groupName);
        if (id == null)
            id = getProjectGroupId(groupName, getProject());
        return id;
    }

    public Integer getUserId(@Nullable String user)
    {
        try
        {
            return ((Number)getUserPerms("/", user).getProperty("user.userId")).intValue();
        }
        catch (CommandException e)
        {
            return null;
        }
    }

    private List<Map<String, Object>> getUserGroups(String container, @Nullable String user) throws CommandException
    {
        return getUserPerms(container, user).getProperty("container.groups");
    }

    public List<String> getUserRoles(String container, @Nullable String user)
    {
        try
        {
            return getUserPerms(container, user).getProperty("container.roles");
        }
        catch (CommandException e)
        {
            throw new RuntimeException(e);
        }
    }

    public List<String> getUserPermissions(String container, @Nullable String user)
    {
        try
        {
            return getUserPerms(container, user).getProperty("container.effectivePermissions");
        }
        catch (CommandException e)
        {
            throw new RuntimeException(e);
        }
    }

    // Pass null for current user
    private CommandResponse getUserPerms(String container, @Nullable String user) throws CommandException
    {
        Connection connection = getConnection();
        SimpleGetCommand command = new SimpleGetCommand("security", "getUserPerms");
        if (user != null)
            command.setParameters(Map.of("userEmail", user));

        CommandResponse response;
        try
        {
            response = command.execute(connection, container);
        }
        catch (IOException e)
        {
            throw new RuntimeException(e);
        }

        return response;
    }

    @Override
    public void uncheckInheritedPermissions()
    {
        new UIPermissionsHelper(BaseWebDriverTest.getCurrentTest()).uncheckInheritedPermissions();
    }

    @Override
    public void checkInheritedPermissions()
    {
        inheritPermissions(getContainerPath());
    }

    public void inheritPermissions(String containerPath)
    {
        try
        {
            Connection connection = getConnection();

            String containerId = new GetContainersCommand()
                    .execute(connection, containerPath)
                    .getContainerId();

            new DeletePolicyCommand(containerId)
                    .execute(connection, "/");
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException(e);
        }
    }

    @Override
    public boolean isPermissionsInherited()
    {
        return isPermissionsInherited(getContainerPath());
    }

    public boolean isPermissionsInherited(String container)
    {
        Connection connection = getConnection();
        GetGroupPermsCommand command = new GetGroupPermsCommand();
        GetGroupPermsResponse response;
        try
        {
            response = command.execute(connection, container);
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException(e);
        }

        return response.getProperty("container.isInheritingPerms");
    }

    @Override
    protected void removeRoleAssignment(String userOrGroupName, String roleName, MemberType memberType)
    {
        String container = getContainerPath();
        if (memberType == MemberType.user)
            removeUserRoleAssignment(userOrGroupName, roleName, container);
        else
        {
            Integer principalId = getPrincipalId(userOrGroupName, memberType, container);
            removeRoleAssignment(principalId, roleName, container);
        }
    }

    public void removeUserRoleAssignment(String userEmail, String roleName, String container)
    {
        RemoveAssignmentCommand command = new RemoveAssignmentCommand();
        Connection connection = getConnection();

        command.setEmail(userEmail);
        String roleClassName = toRole(roleName);
        command.setRoleClassName(roleClassName);
        command.setConfirm(true);

        try
        {
            CommandResponse response = command.execute(connection, container);
            if (!Boolean.TRUE.equals(response.getProperty("success")))
            {
                throw new RuntimeException("Failed to remove user from role: " + response.getProperty("message") + "\n" +
                        String.format("User: %s\nRole: %s\nContainer: %s", userEmail, roleClassName, container));
            }
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException(e);
        }
    }

    public void removeRoleAssignment(Integer principalId, String roleClassName, String container)
    {
        RemoveAssignmentCommand command = new RemoveAssignmentCommand();
        Connection connection = getConnection();

        command.setPrincipalId(principalId);
        command.setRoleClassName(roleClassName);

        try
        {
            command.execute(connection, container);
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException(e);
        }
    }

    @Override
    public void addMemberToRole(String userOrGroupName, String roleName, MemberType memberType)
    {
        addMemberToRole(userOrGroupName, roleName, memberType, getContainerPath());
    }

    public void addMemberToRole(String userOrGroupName, String roleName, MemberType memberType, String container)
    {
        Integer principalId = getPrincipalId(userOrGroupName, memberType, container);
        addMemberToRole(principalId, roleName, container);
    }

    public void addMemberToRole(Integer principalId, String roleName, String container)
    {
        AddAssignmentCommand command = new AddAssignmentCommand();
        Connection connection = getConnection();

        command.setPrincipalId(principalId);
        command.setRoleClassName(toRole(roleName));

        try
        {
            command.execute(connection, container);
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException(e);
        }
    }

    public void addMemberToRoles(String userOrGroupName, List<String> roleNames, MemberType memberType)
    {
        roleNames.forEach(roleName -> addMemberToRole(userOrGroupName, roleName, memberType));
    }

    protected Integer getPrincipalId(String userOrGroupName, MemberType principalType, String project)
    {
        return switch (principalType)
        {
            case user -> getUserId(userOrGroupName);
            case group -> getProjectGroupId(userOrGroupName, project);
            case siteGroup -> getSiteGroupId(userOrGroupName);
        };
    }

    @Override
    public void setSiteRoleUserPermissions(@LoggedParam String userName, @LoggedParam String roleName)
    {
        addMemberToRole(userName, roleName, MemberType.user, "/");
    }

    @Override
    public void deleteGroup(String groupName, boolean failIfNotFound)
    {
        deleteGroup(groupName, "/", failIfNotFound);
    }

    public void deleteGroup(String groupName, String project, boolean failIfNotFound)
    {
        boolean isSiteGroup = "/".equals(project) || StringUtils.trimToEmpty(project).isEmpty();
        Integer groupId = isSiteGroup ? getSiteGroupId(groupName) : getProjectGroupId(groupName, project);

        if (groupId == null)
        {
            String result = isSiteGroup ?
                    String.format("Site group, '%s', does not exist.", groupName) :
                    String.format("Group, '%s', does not exist in project '%s'", groupName, project);
            if (failIfNotFound)
            {
                throw new IllegalStateException(result);
            }
            else
            {
                TestLogger.log(result);
                return;
            }
        }

        DeleteGroupCommand command = new DeleteGroupCommand(groupId);
        Connection connection = getConnection();
        try
        {
            command.execute(connection, project);
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException(e);
        }
    }

    @LogMethod (quiet = true)
    public Integer createProjectGroup(@LoggedParam String groupName, @LoggedParam String container)
    {
        CreateGroupCommand command = new CreateGroupCommand(groupName);

        try
        {
            Connection connection = getConnection();
            return command.execute(connection, container).getGroupId().intValue();
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException(e);
        }
    }

    @LogMethod (quiet = true)
    private Integer _createPermissionsGroup(@LoggedParam String groupName, @LoggedParam String container, @LoggedParam String... members)
    {
        BulkUpdateGroupCommand command = new BulkUpdateGroupCommand(groupName);
        command.setCreateGroup(true);
        command.setMethod(BulkUpdateGroupCommand.Method.add);
        addMembersToBulkUpdateCommand(command, members);

        try
        {
            Connection connection = getConnection();
            return command.execute(connection, container).getId().intValue();
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException(e);
        }
    }

    @Override
    public Integer createGlobalPermissionsGroup(String groupName, String... users)
    {
        return _createPermissionsGroup(groupName, "/", users);
    }

    @Override
    public Integer createPermissionsGroup(String groupName)
    {
        return  createProjectGroup(groupName, getProject());
    }

    @Override
    public Integer createPermissionsGroup(String groupName, String... users)
    {
        return _createPermissionsGroup(groupName, getProject(), users);
    }

    private void addMembersToGroup(String project, Integer groupId, String... members)
    {
        AddGroupMembersCommand command = new AddGroupMembersCommand(groupId);
        List<Integer> principalIds = new ArrayList<>();
        ArrayList<String> memberList = new ArrayList<>(Arrays.asList(members));
        Iterator<String> memberIter = memberList.iterator();
        while (memberIter.hasNext())
        {
            String member = memberIter.next();
            Integer principalId = getUserId(member);
            if (principalId == null)
            {
                principalId = getProjectGroupId(member, project);
            }
            if (principalId != null)
            {
                principalIds.add(principalId);
                memberIter.remove();
            }
        }
        if (!memberList.isEmpty())
            throw new IllegalArgumentException("Specified users/groups do not exist: " + memberList);
        command.addPrincipalId(principalIds);

        try
        {
            Connection connection = getConnection();
            command.execute(connection, project);
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException(e);
        }
    }

    private void addMembersToBulkUpdateCommand(BulkUpdateGroupCommand command, String... members)
    {
        for (String member : members)
        {
            if (member.contains("@"))
                command.addMemberUser(member);
            else
            {
                Integer memberId = getGroupId(member);
                if (memberId == null)
                    throw new RuntimeException("Group not found: " + member);
                command.addMemberGroup(memberId);
            }
        }
    }

    @Override
    public void addUserToProjGroup(String userName, String projectName, String groupName)
    {
        Integer groupId = getProjectGroupId(groupName, projectName);
        if (groupId == null)
            throw new IllegalArgumentException("Attempting to add user to non-existent group: " + groupName + ". Available: " + getGroupNames(projectName));
        addMembersToGroup(projectName, groupId, userName);
    }

    @Override
    public void addUserToSiteGroup(String userName, String groupName)
    {
        Integer groupId = getSiteGroupId(groupName);
        if (groupId == null)
            throw new IllegalArgumentException("Attempting to add user to non-existent site group: " + groupName + ". Available: " + getGroupNames("/"));
        addMembersToGroup("/", groupId, userName);
    }

    private List<String> getGroupNames(String project)
    {
        return getGroups(project).stream().map(Group::name).toList();
    }

    @Override
    public void removeUserFromGroup(String groupName, String userName, String projectPath)
    {
        Integer groupId = getGroupId(groupName);
        if (groupId == null)
            throw new IllegalArgumentException("Attempting to remove members from non-existent site group: " + groupName);
        removeMembersFromGroup(groupId, projectPath, userName);
    }

    @Override
    public void removeUserFromSiteGroup(String groupName, String userName)
    {
        Integer groupId = getSiteGroupId(groupName);
        if (groupId == null)
            throw new IllegalArgumentException("Attempting to remove members from non-existent group: " + groupName);
        removeMembersFromGroup(groupId, "/", userName);
    }

    private void removeMembersFromGroup(Integer groupId, String projectPath, String... members)
    {
        BulkUpdateGroupCommand command = new BulkUpdateGroupCommand(groupId);
        command.setCreateGroup(false);
        command.setMethod(BulkUpdateGroupCommand.Method.delete);
        addMembersToBulkUpdateCommand(command, members);

        try
        {
            Connection connection = getConnection();
            command.execute(connection, projectPath);
        }
        catch (IOException | CommandException e)
        {
            throw new RuntimeException(e);
        }
    }

    public void addUserAsAppAdmin(String userEmail)
    {
        if(!isUserAppAdmin(userEmail))
            addMemberToRole(userEmail, APP_ADMIN_ROLE, PermissionsHelper.MemberType.user, "/");
    }

    public void removeUserFromAppAdmin(String userEmail)
    {
        if (isUserAppAdmin(userEmail))
            removeUserRoleAssignment(userEmail, APP_ADMIN_ROLE, "/");
    }

    private boolean isUserAppAdmin(String userEmail)
    {
        return doesUserHaveRole(userEmail, APP_ADMIN_ROLE, "/");
    }

    private static final String GUESTS_GROUP = "Guests";

    /**
     * Give guests Reader in folders that new servers keep private, such as /home.
     * For tests of the signed-out experience, which starts at the home page.
     */
    public void allowGuestsToRead(String... containerPaths)
    {
        for (String path : containerPaths)
        {
            addMemberToRole(GUESTS_GROUP, PermissionsHelper.READER_ROLE, PermissionsHelper.MemberType.siteGroup, path);
        }
    }

}
