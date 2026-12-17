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
package org.labkey.test.params.list;

import org.jetbrains.annotations.NotNull;
import org.labkey.remoteapi.domain.Domain;
import org.labkey.test.params.FieldDefinition;
import org.labkey.test.params.property.DomainProps;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A sample picklist. The Picklist domain kind provisions SampleID as storage but not as a query column, so the field
 * has to be declared here or nothing — the picklistsamples filter included — can read it.
 * Looks up exp.Materials rather than inventory.SampleItems so platform tests don't depend on limsModules.
 */
public class PicklistDefinition extends DomainProps
{
    public static final String SAMPLE_ID_FIELD = "SampleID";

    private final String _name;
    private final boolean _shared;

    public PicklistDefinition(String name, boolean shared)
    {
        _name = name;
        _shared = shared;
    }

    public String getName()
    {
        return _name;
    }

    @Override
    protected @NotNull String getKind()
    {
        return "Picklist";
    }

    @Override
    protected @NotNull Domain getDomainDesign()
    {
        Domain domain = new Domain(_name);
        domain.setFields(List.of(
                new FieldDefinition(SAMPLE_ID_FIELD, new FieldDefinition.IntLookup("exp", "Materials"))
                        .setRequired(true)));
        return domain;
    }

    @Override
    protected @NotNull Map<String, Object> getOptions()
    {
        Map<String, Object> options = new HashMap<>();
        options.put("category", _shared ? "PublicPicklist" : "PrivatePicklist");
        options.put("description", "");
        options.put("keyName", "id");
        options.put("keyType", "AutoIncrementInteger");
        return options;
    }

    @Override
    protected @NotNull String getSchemaName()
    {
        return "lists";
    }

    @Override
    protected @NotNull String getQueryName()
    {
        return _name;
    }
}
