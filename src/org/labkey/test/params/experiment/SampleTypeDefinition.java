/*
 * Copyright (c) 2019-2026 LabKey Corporation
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
package org.labkey.test.params.experiment;

import org.jetbrains.annotations.NotNull;
import org.labkey.remoteapi.domain.Domain;
import org.labkey.remoteapi.domain.PropertyDescriptor;
import org.labkey.test.components.ui.domainproperties.samples.SampleTypeDesigner;
import org.labkey.test.params.FieldDefinition;
import org.labkey.test.params.property.DomainProps;
import org.labkey.test.util.DomainUtils.DomainKind;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Defines a Sample Type. Suitable for use with UI and API helpers.
 * 'exp.materials'
 */
public class SampleTypeDefinition extends DomainProps
{
    private String _name;
    private String _nameExpression;
    private String _description;
    private String _autoLinkDataToStudy;
    private String _autoLinkedDatasetCategory;
    private List<FieldDefinition> _fields = new ArrayList<>();
    private Map<String, String> _parentAliases = new HashMap<>();
    // Indicates which parent aliases reference 'exp.dataInputs' instead of 'exp.materialInputs'
    private final Set<String> _dataParentAliases = new HashSet<>();
    private final Set<String> _requiredParentAliases = new HashSet<>();

    // Currently, these values are only used by the SampleManager module.
    private InventoryMetricUnit _inventoryMetricUnit;
    private String _labelColor;
    private String _aliquotNameExpression;
    private String _category;
    private List<String> _excludedContainerIds;

    public SampleTypeDefinition(String name)
    {
        _name = name;
    }

    public String getName()
    {
        return _name;
    }

    public SampleTypeDefinition setName(String name)
    {
        _name = name;
        return this;
    }

    public String getNameExpression()
    {
        return _nameExpression;
    }

    public SampleTypeDefinition setNameExpression(String nameExpression)
    {
        _nameExpression = nameExpression;
        return this;
    }

    public String getDescription()
    {
        return _description;
    }

    public SampleTypeDefinition setDescription(String description)
    {
        _description = description;
        return this;
    }

    public String getAutoLinkDataToStudy()
    {
        return _autoLinkDataToStudy;
    }

    public SampleTypeDefinition setAutoLinkDataToStudy(String value)
    {
        _autoLinkDataToStudy = value;
        return this;
    }

    public String getLinkedDatasetCategory()
    {
        return _autoLinkedDatasetCategory;
    }

    public SampleTypeDefinition setLinkedDatasetCategory(String value)
    {
        _autoLinkedDatasetCategory = value;
        return this;
    }

    /**
     * Pretty much limited to Sample Types in the apps.
     * @return an InventoryMetricUnit value
     */
    public InventoryMetricUnit getInventoryMetricUnit()
    {
        return _inventoryMetricUnit;
    }

    /**
     * Pretty much limited to Sample Types in the apps.
     * @param inventoryMetricUnit an InventoryMetricUnit value
     * @return This SampleTypeDefinition object
     */
    public SampleTypeDefinition setInventoryMetricUnit(InventoryMetricUnit inventoryMetricUnit)
    {
        _inventoryMetricUnit = inventoryMetricUnit;
        return this;
    }

    /**
     * Pretty much limited to Sample Types in the apps.
     * @return The hex value of the label color.
     */
    public String getLabelColor()
    {
        return _labelColor;
    }

    /**
     * Pretty much limited to Sample Types in the apps.
     * @param color Hex value of the label color.
     * @return This SampleTypeDefinition object
     */
    public SampleTypeDefinition setLabelColor(String color)
    {
        _labelColor = color;
        return this;
    }

    /**
     * Pretty much limited to Sample Types in the apps.
     * @return The name expression to use for aliquot creation.
     */
    public String getAliquotNameExpression()
    {
        return _aliquotNameExpression;
    }

    /**
     * Pretty much limited to Sample Types in the apps.
     * @param aliquotNameExpression The name expression to use for aliquot creation.
     * @return This SampleTypeDefinition object
     */
    public SampleTypeDefinition setAliquotNameExpression(String aliquotNameExpression)
    {
        _aliquotNameExpression = aliquotNameExpression;
        return this;
    }

    public String getCategory()
    {
        return _category;
    }

    /** @param category 'media' for a media sample type in LIMS */
    public SampleTypeDefinition setCategory(String category)
    {
        _category = category;
        return this;
    }

    public List<String> getExcludedContainerIds()
    {
        return _excludedContainerIds;
    }

    /** @param excludedContainerIds folders that exclude this sample type from their data types */
    public SampleTypeDefinition setExcludedContainerIds(List<String> excludedContainerIds)
    {
        _excludedContainerIds = excludedContainerIds;
        return this;
    }

    @NotNull
    public List<FieldDefinition> getFields()
    {
        return _fields;
    }

    public SampleTypeDefinition setFields(@NotNull List<FieldDefinition> fields)
    {
        _fields = new ArrayList<>(fields);
        return this;
    }

    public SampleTypeDefinition addField(@NotNull FieldDefinition field)
    {
        _fields.add(field);
        return this;
    }

    @NotNull
    public Map<String, String> getParentAliases()
    {
        return _parentAliases;
    }

    public SampleTypeDefinition setParentAliases(@NotNull Map<String, String> parentAliases)
    {
        _parentAliases = new HashMap<>(parentAliases);
        _dataParentAliases.clear();
        _requiredParentAliases.clear();
        return this;
    }

    /**
     * Add an import alias referencing the specified Data Class ('exp.dataInputs')
     */
    public SampleTypeDefinition addDataParentAlias(@NotNull String columnName, String dataClassName)
    {
        _parentAliases.put(columnName, dataClassName);
        _dataParentAliases.add(columnName);
        _requiredParentAliases.remove(columnName);
        return this;
    }

    /**
     * Add an import alias referencing the specified Sample Type ('exp.materialInputs')
     */
    public SampleTypeDefinition addParentAlias(@NotNull String columnName, String sampleTypeName)
    {
        return addParentAlias(columnName, sampleTypeName, false);
    }

    /**
     * Add an import alias referencing the specified Sample Type ('exp.materialInputs')
     * @param required whether every sample must have a parent of the specified type
     */
    public SampleTypeDefinition addParentAlias(@NotNull String columnName, String sampleTypeName, boolean required)
    {
        _parentAliases.put(columnName, sampleTypeName);
        _dataParentAliases.remove(columnName);
        if (required)
            _requiredParentAliases.add(columnName);
        else
            _requiredParentAliases.remove(columnName);
        return this;
    }

    public SampleTypeDefinition addParentAlias(@NotNull String columnName)
    {
        return addParentAlias(columnName, SampleTypeDesigner.CURRENT_SAMPLE_TYPE);
    }


    public FieldDefinition getFieldByNamePart(String namePart)
    {
        for (FieldDefinition field : _fields)
        {
            if (field.isNamePartMatch(namePart))
                return field;
        }
        throw new IllegalArgumentException("No field found with name part: " + namePart);
    }

    /*
    DomainProps
     */

    @NotNull
    @Override
    protected Domain getDomainDesign()
    {
        Domain domain = new Domain(getName());
        ArrayList<PropertyDescriptor> fields = new ArrayList<>(getFields());
        fields.addFirst(new FieldDefinition("Name", FieldDefinition.ColumnType.String));
        domain.setFields(fields);
        domain.setDescription(getDescription());
        return domain;
    }

    @NotNull
    @Override
    protected String getKind()
    {
        return DomainKind.SampleSet.name();
    }

    @NotNull
    @Override
    protected Map<String, Object> getOptions()
    {
        Map<String, Object> options = new HashMap<>();
        options.put("name", getName());
        options.put("nameExpression", getNameExpression());
        if (!getParentAliases().isEmpty())
        {
            Map<String, Object> importAliases = new HashMap<>();
            for (String columnName : getParentAliases().keySet())
            {
                String aliasTarget = getParentAliases().get(columnName);
                if (aliasTarget == null || aliasTarget.equals(SampleTypeDesigner.CURRENT_SAMPLE_TYPE))
                {
                    aliasTarget = getName();
                }
                String inputPrefix = _dataParentAliases.contains(columnName) ? "dataInputs/" : "materialInputs/";
                String aliasTable = inputPrefix + aliasTarget;
                if (_requiredParentAliases.contains(columnName))
                    importAliases.put(columnName, Map.of("inputType", aliasTable, "required", true));
                else
                    importAliases.put(columnName, aliasTable);
            }
            options.put("importAliases", importAliases);
        }
        if (getAutoLinkDataToStudy() != null)
        {
            options.put("autoLinkTargetContainerId", getAutoLinkDataToStudy());
        }
        if (getLinkedDatasetCategory() != null)
        {

            options.put("autoLinkCategory", getLinkedDatasetCategory());
        }
        if (getInventoryMetricUnit() != null)
        {
            options.put("metricUnit", getInventoryMetricUnit().getValue());
        }
        if (getLabelColor() != null)
        {
            options.put("labelColor", getLabelColor());
        }
        if(getAliquotNameExpression() != null)
        {
            options.put("aliquotNameExpression", getAliquotNameExpression());
        }
        if (getCategory() != null)
        {
            options.put("category", getCategory());
        }
        if (getExcludedContainerIds() != null)
        {
            options.put("excludedContainerIds", getExcludedContainerIds());
        }
        return options;
    }

    @Override
    protected @NotNull String getSchemaName()
    {
        return "exp.materials";
    }

    @Override
    protected @NotNull String getQueryName()
    {
        return getName();
    }
}
