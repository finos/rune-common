package com.regnosys.rosetta.common.serialisation;

/*-
 * ==============
 * Rune Common
 * ==============
 * Copyright (C) 2018 - 2024 REGnosys
 * ==============
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * ==============
 */

import com.rosetta.model.lib.RosettaModelObject;
import com.rosetta.model.lib.path.RosettaPath;
import com.rosetta.model.lib.process.AttributeMeta;
import com.rosetta.model.lib.process.Processor;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Reads a Rune type's attribute names in declaration order, inherited attributes first, from its generated
 * {@code process(RosettaPath, Processor)} visitor. {@code @RosettaAttribute} and {@code @RuneAttribute} carry only a
 * name, no index, so the visitor is the only source of this order.
 *
 * <p>A metadata-annotated attribute ({@code [metadata scheme]}, {@code [metadata id]}) is generated as a
 * {@code FieldWithMeta*} wrapper, which the visitor routes to {@code processRosetta} rather than
 * {@code processBasic}, so both are recorded. Nothing inside an attribute is visited: only its own position is
 * wanted.</p>
 */
final class DeclarationOrderReader implements Processor {

    private final List<String> attributeNames = new ArrayList<>();

    private DeclarationOrderReader() {
    }

    /**
     * An empty instance of the Rune type {@code type} is or implements, from the static {@code builder()} of its
     * generated interface: {@code type} itself, or the interface enclosing its implementation or builder. Empty when
     * there is no such interface.
     */
    static Optional<RosettaModelObject> newEmptyInstance(Class<?> type) throws ReflectiveOperationException {
        for (Class<?> candidate = type; candidate != null; candidate = candidate.getEnclosingClass()) {
            Method builder;
            try {
                builder = candidate.getMethod("builder");
            } catch (NoSuchMethodException e) {
                continue;
            }
            if (Modifier.isStatic(builder.getModifiers()) && candidate.isAssignableFrom(type)
                    && RosettaModelObject.class.isAssignableFrom(builder.getReturnType())) {
                return Optional.of((RosettaModelObject) builder.invoke(null));
            }
        }
        return Optional.empty();
    }

    static List<String> readAttributeNames(RosettaModelObject instance) {
        DeclarationOrderReader reader = new DeclarationOrderReader();
        instance.process(RosettaPath.valueOf(instance.getType().getSimpleName()), reader);
        return reader.attributeNames;
    }

    @Override
    public <R extends RosettaModelObject> boolean processRosetta(RosettaPath path, Class<? extends R> rosettaType,
            R instance, RosettaModelObject parent, AttributeMeta... metas) {
        attributeNames.add(path.getElement().getPath());
        return false;
    }

    @Override
    public <R extends RosettaModelObject> boolean processRosetta(RosettaPath path, Class<? extends R> rosettaType,
            List<? extends R> instance, RosettaModelObject parent, AttributeMeta... metas) {
        attributeNames.add(path.getElement().getPath());
        return false;
    }

    @Override
    public <T> void processBasic(RosettaPath path, Class<? extends T> rosettaType, T instance,
            RosettaModelObject parent, AttributeMeta... metas) {
        attributeNames.add(path.getElement().getPath());
    }

    @Override
    public <T> void processBasic(RosettaPath path, Class<? extends T> rosettaType, Collection<? extends T> instance,
            RosettaModelObject parent, AttributeMeta... metas) {
        attributeNames.add(path.getElement().getPath());
    }

    @Override
    public Report report() {
        return null;
    }
}
