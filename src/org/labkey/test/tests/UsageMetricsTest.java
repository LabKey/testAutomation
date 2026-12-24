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
package org.labkey.test.tests;

import org.junit.Test;
import org.junit.experimental.categories.Category;
import org.labkey.test.BaseWebDriverTest;
import org.labkey.test.categories.BVT;
import org.labkey.test.categories.CustomModules;
import org.labkey.test.categories.Daily;
import org.labkey.test.categories.Git;
import org.labkey.test.util.Order;
import org.labkey.test.util.core.admin.ServerUsageUtils;

import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;

// GH Issue 476: runs late in the suite so metrics queries hit tables the suite has populated
@Category({BVT.class, Daily.class, Git.class, CustomModules.class})
@Order(1)
public class UsageMetricsTest extends BaseWebDriverTest
{
    private static final int METRICS_TIMEOUT = 180_000;

    @Test
    public void testUsageMetricsGenerateWithoutErrors() throws Exception
    {
        Map<String, Object> errors = ServerUsageUtils.getUsageMetricsErrors(createDefaultConnection().setTimeout(METRICS_TIMEOUT));
        assertEquals("Usage metrics providers failed for these modules", Map.of(), errors);
    }

    @Override
    protected String getProjectName()
    {
        return null;
    }

    @Override
    public List<String> getAssociatedModules()
    {
        return List.of("core");
    }
}
